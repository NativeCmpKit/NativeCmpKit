#!/usr/bin/env python3
"""Stage and verify the supported source-built OpenJFX distribution (publication deferred)."""
from __future__ import annotations

import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory
from zipfile import ZipFile, ZipInfo, ZIP_STORED
import io
from urllib.parse import urlsplit
from urllib.request import build_opener, HTTPRedirectHandler, Request

from probe_runner import CASES, HERE, case_results, classifier as host_classifier, document, need
from verify_source_sdk import (
    CLASSIFIERS, CONSUMER_MODULES, CONSUMER_VERSION, LOCK, lifecycle_result, material_path, run_probe, sha256, verify_http2, write_json,
)

GROUP = "io.github.apdelrahman1911.nativecmpkit.openjfx"
VERSION = "21.0.13.1-nativecmpkit.1"
PINS = HERE / "fallback-sha256.tsv"
MAVEN_ROOT = GROUP.replace(".", "/")
NOTICE_FILES = ("LICENSE", "ADDITIONAL_LICENSE_INFO", "ASSEMBLY_EXCEPTION", "NOTICE.md")
EDGES = {
    "base": (), "graphics": ("base",), "controls": ("graphics",), "media": ("graphics",),
    "web": ("controls", "media"), "swing": ("graphics",),
}
# A canonical empty ZIP for the metadata-only unclassified artifact. The native
# classifier supplies all code and resources. These bytes are identical on every host.
EMPTY_JAR = bytes.fromhex("504b0506000000000000000000000000000000000000")


def maven_path(module, suffix):
    artifact = f"javafx-{module}"
    return f"{MAVEN_ROOT}/{artifact}/{VERSION}/{artifact}-{VERSION}{suffix}"


def pom(module):
    dependencies = "".join(
        f"<dependency><groupId>{GROUP}</groupId><artifactId>javafx-{edge}</artifactId>"
        f"<version>{VERSION}</version></dependency>\n" for edge in EDGES[module]
    )
    return (
        '<project xmlns="http://maven.apache.org/POM/4.0.0">\n'
        f"<modelVersion>4.0.0</modelVersion><groupId>{GROUP}</groupId>\n"
        f"<artifactId>javafx-{module}</artifactId><version>{VERSION}</version>\n"
        "<licenses><license><name>GNU General Public License, version 2, with the Classpath Exception</name>"
        "<url>https://openjdk.org/legal/gplv2+ce.html</url></license></licenses>\n"
        f"<dependencies>\n{dependencies}</dependencies>\n</project>\n"
    ).encode("ascii")


def notices_zip(module, contents):
    stream = io.BytesIO()
    with ZipFile(stream, "w", compression=ZIP_STORED) as archive:
        for name, data in sorted(contents.items()):
            info = ZipInfo(name, date_time=(1980, 1, 1, 0, 0, 0))
            info.create_system = 3  # Portable Unix header across Linux, macOS, and Windows.
            info.external_attr = 0o100644 << 16
            archive.writestr(info, data)
    return stream.getvalue()


def pins(classifier):
    valid_classifiers = {pair[1] for pair in CLASSIFIERS.values()}
    need(classifier in valid_classifiers, "Unsupported fallback classifier")
    selected = {}
    for line in PINS.read_text(encoding="ascii").splitlines():
        if line.startswith("#"):
            continue
        scope, digest, relative = line.split("\t")
        need(scope in valid_classifiers | {"all"} and re.fullmatch(r"[a-f0-9]{64}", digest)
             and all(re.fullmatch(r"[A-Za-z0-9._+-]+", part) and part not in (".", "..")
                     for part in relative.split("/")), "Invalid fallback SHA-256 pin")
        if scope in ("all", classifier):
            need(relative not in selected, f"Duplicate fallback pin: {relative}")
            selected[relative] = digest
    for module in CONSUMER_MODULES:
        required = {maven_path(module, suffix) for suffix in (".pom", ".jar", f"-{classifier}.jar", "-notices.zip")}
        required.update(f"legal/javafx.{module}/{name}" for name in NOTICE_FILES)
        need(required <= selected.keys(), f"Incomplete fallback pins: javafx-{module} ({classifier})")
    return selected


def checked_file(root, relative, digest):
    path = (root / relative).absolute()
    need(path.is_file() and path.resolve() == path and sha256(path) == digest,
         f"Missing, linked or changed fallback input: {relative}")
    return path


def all_pins():
    result = {}
    for classifier in sorted({pair[1] for pair in CLASSIFIERS.values()}):
        for relative, digest in pins(classifier).items():
            need(relative not in result or result[relative] == digest, "Conflicting host pin")
            result[relative] = digest
    return result


def verify(repository, classifier):
    repository = repository.absolute()
    need(repository.resolve() == repository, "Linked repository root")
    # Accept either an exact single-host stage or the complete five-host distribution.
    single = pins(classifier)
    full = all_pins()
    need(not any(p.is_symlink() for p in repository.rglob("*")), "Unexpected linked repository entry")
    actual = {p.relative_to(repository).as_posix() for p in repository.rglob("*") if not p.is_dir()}
    expected = full if actual == full.keys() else single
    need(actual == expected.keys(), "Unexpected artifacts or incomplete fallback repository")
    for relative, digest in expected.items():
        checked_file(repository, relative, digest)
    for module in CONSUMER_MODULES:
        path = repository / maven_path(module, ".pom")
        need(path.read_bytes() == pom(module), f"Unexpected dependency edges: {path.name}")

    return expected


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        raise ValueError("Repository redirects are not allowed")


def repository_url(url):
    parsed = urlsplit(url)
    need(parsed.scheme == "https" and parsed.hostname and parsed.username is None and parsed.password is None
         and not parsed.query and not parsed.fragment, "Expected HTTPS Maven repository URL without credentials")
    return url.rstrip("/") + "/"


def fetch(repository, url, classifier, *, opener=None):
    """Download into a new, verified stage; TLS verification stays enabled. Never downgrade."""
    base = repository_url(url)
    need(not repository.exists(), "Use a new fallback repository path")
    expected = all_pins() if classifier == "all" else pins(classifier)
    repository.parent.mkdir(parents=True, exist_ok=True)
    opener = opener or build_opener(NoRedirect())
    with TemporaryDirectory(prefix="javafx-download-", dir=repository.parent) as scratch:
        root = Path(scratch) / "repository"
        for relative, digest in expected.items():
            if relative.startswith("legal/"):
                continue
            output = root / relative
            output.parent.mkdir(parents=True, exist_ok=True)
            with opener.open(Request(base + relative), timeout=60) as response, output.open("xb") as stream:
                need(response.status == 200 and response.url == base + relative, "Unexpected Maven response")
                total = 0
                while data := response.read(64 * 1024):
                    total += len(data)
                    need(total <= 256 * 1024 * 1024, "Oversized Maven artifact")
                    stream.write(data)
            checked_file(root, relative, digest)
        for relative, digest in expected.items():
            if not relative.startswith("legal/"):
                continue
            path = Path(relative)
            module = path.parts[1].removeprefix("javafx.")
            with ZipFile(root / maven_path(module, "-notices.zip")) as archive:
                need(len(archive.namelist()) == len(set(archive.namelist())), "Duplicate notice ZIP entries")
                info = archive.getinfo(path.name)
                need(info.file_size <= 8 * 1024 * 1024, "Oversized JavaFX notice")
                destination = root / relative
                destination.parent.mkdir(parents=True, exist_ok=True)
                destination.write_bytes(archive.read(info))
            checked_file(root, relative, digest)
        verify(root, "linux" if classifier == "all" else classifier)
        root.rename(repository)


def stage(repository, source_stage, sdk_legal, classifier):
    expected = pins(classifier)
    need(not repository.exists(), "Use a new fallback repository path")
    repository.parent.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(prefix="javafx-fallback-", dir=repository.parent) as scratch:
        output = Path(scratch) / "repository"
        for relative, digest in expected.items():
            destination = output / relative
            destination.parent.mkdir(parents=True, exist_ok=True)
            if relative.startswith("legal/"):
                path = Path(relative)
                name = path.name
                if name == "NOTICE.md":
                    source = checked_file(HERE, name, digest)
                elif name in ("LICENSE", "ASSEMBLY_EXCEPTION", "ADDITIONAL_LICENSE_INFO"):
                    source = checked_file(HERE, "LICENSE-GPLv2-Classpath.txt" if name == "LICENSE" else name, digest)
                else:
                    source = checked_file(sdk_legal, path.relative_to("legal"), digest)
                shutil.copyfile(source, destination)
            elif relative.endswith("-notices.zip"):
                continue  # Produced after all pinned legal sidecars have been copied.
            elif relative.endswith(".pom"):
                destination.write_bytes(pom(destination.parents[1].name.removeprefix("javafx-")))
            elif relative.endswith(f"-{classifier}.jar"):
                artifact = destination.parents[1].name
                upstream = f"org/openjfx/{artifact}/{CONSUMER_VERSION}/{artifact}-{CONSUMER_VERSION}-{classifier}.jar"
                shutil.copyfile(checked_file(source_stage, upstream, digest), destination)
            else:
                destination.write_bytes(EMPTY_JAR)
        for module in CONSUMER_MODULES:
            relative = maven_path(module, "-notices.zip")
            if relative in expected:
                folder = output / f"legal/javafx.{module}"
                destination = output / relative
                destination.write_bytes(notices_zip(module, {p.name: p.read_bytes() for p in folder.iterdir()}))
        verify(output, classifier)
        output.rename(repository)


def probe(repository, classifier, output, materials=None):
    need(host_classifier() == classifier, "Runtime probe requires a matching native host")
    expected = verify(repository, classifier)
    need(not any(key in os.environ for key in
                 ("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "JDK_JAVAC_OPTIONS")),
         "Remove inherited JVM and compiler options before probing the fallback")
    java_major = subprocess.check_output(["javac", "-version"], text=True, timeout=15).strip()
    java = subprocess.check_output(["java", "-XshowSettings:properties", "-version"], text=True,
                                   stderr=subprocess.STDOUT, timeout=15)
    need(re.fullmatch(r"javac 17(?:\..*)?", java_major)
         and re.search(r"^\s*java.specification.version = 17$", java, re.MULTILINE), "Expected JDK 17 java and javac")
    output.mkdir(parents=True)
    modules, classes = output / "modules", output / "classes"
    modules.mkdir()
    classes.mkdir()
    copied = {}
    for module in CONSUMER_MODULES:
        jar = repository / maven_path(module, f"-{classifier}.jar")
        with ZipFile(jar) as archive:
            need(len(archive.namelist()) == len(set(archive.namelist())) and "module-info.class" in archive.namelist(),
                 f"Invalid modular runtime JAR: {jar.name}")
        local = modules / jar.name
        shutil.copyfile(jar, local)
        copied[local] = expected[jar.relative_to(repository).as_posix()]
        need(sha256(local) == copied[local], "Copied JavaFX JAR differs from its pin")
    subprocess.run(["javac", "--module-path", str(modules), "--add-modules", "javafx.controls,javafx.web,jdk.management",
                    "-d", str(classes), str(HERE / "JavaFxPublicCancellationProbe.java"),
                    str(HERE / "JavaFxCancellationLifecycleProbe.java"),
                    str(HERE / "JavaFxHttp2CancellationProbe.java")], timeout=60, check=True)
    stdout = run_probe(modules, classes, output, "http1", "JavaFxPublicCancellationProbe", ",".join(CASES))
    write_json(output / "case-results.json", case_results(stdout, list(CASES)))
    stdout = run_probe(modules, classes, output, "lifecycle", "JavaFxCancellationLifecycleProbe")
    write_json(output / "lifecycle-results.json", lifecycle_result(stdout, "windows" if classifier == "win" else "unix"))

    lock = document(LOCK.read_bytes())
    lock["materials"] = [row for row in lock["materials"] if row.get("python_test_input") is True]
    (output / "sources").mkdir()
    for row in lock["materials"]:
        destination = material_path(output, row)
        if materials:
            shutil.copyfile(materials / row["file"], destination)
        else:
            subprocess.run(["curl", "--fail", "--silent", "--show-error", "--location", "--proto", "=https",
                            "--proto-redir", "=https", "--max-time", "60", "--max-filesize", str(row["bytes"]),
                            "--output", str(destination), row["url"]], timeout=65, check=True)
        need(destination.stat().st_size == row["bytes"] and sha256(destination) == row["sha256"],
             f"HTTP/2 fixture material differs: {destination.name}")
    verify_http2(modules, classes, output, lock)
    need(all(sha256(file) == digest for file, digest in copied.items()), "Probed JavaFX JAR changed")
    verify(repository, classifier)
    write_json(output / "fallback-result.json", {"classifier": classifier, "version": VERSION, "sha256": expected,
                                                  "http1_cases": len(CASES), "http2_cases": 1, "repeat_peer_eofs": 16})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("operation", choices=("stage", "verify", "probe", "fetch"))
    parser.add_argument("--repository", type=Path, required=True)
    parser.add_argument("--classifier", choices=sorted(pair[1] for pair in CLASSIFIERS.values()), required=True)
    parser.add_argument("--repository-url", help="HTTPS Maven repository, with pinned legal sidecars")
    parser.add_argument("--source-stage", type=Path, help="javafx-maven directory from verify_source_sdk.py")
    parser.add_argument("--sdk-legal", type=Path, help="build/sdk/legal directory from the pinned SDK")
    parser.add_argument("--materials", type=Path, help="Directory of pre-fetched pinned HTTP/2 fixture wheels")
    parser.add_argument("--output", type=Path, help="New directory for runtime probe evidence")
    args = parser.parse_args()
    repository = args.repository.absolute()
    if args.operation == "fetch":
        if not args.repository_url:
            parser.error("fetch requires --repository-url")
        fetch(repository, args.repository_url, args.classifier)
    elif args.operation == "stage":
        if not args.source_stage or not args.sdk_legal:
            parser.error("stage requires --source-stage and --sdk-legal")
        stage(repository, args.source_stage.resolve(strict=True), args.sdk_legal.resolve(strict=True), args.classifier)
    elif args.operation == "probe":
        if not args.output:
            parser.error("probe requires --output")
        probe(repository, args.classifier, args.output.absolute(), args.materials)
    else:
        print(f"Verified {len(verify(repository, args.classifier))} pinned files for {args.classifier}")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, subprocess.SubprocessError) as error:
        sys.exit(str(error))
