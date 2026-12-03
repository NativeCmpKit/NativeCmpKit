#!/usr/bin/env python3
"""Prepare the pinned full-source SDK and test its unmodified runtime classpath."""
from __future__ import annotations

import argparse
import hashlib
import json
import mmap
import os
from pathlib import Path
import platform
import re
import shutil
import stat
from statistics import median
import subprocess
import sys
from tempfile import TemporaryDirectory
import time
from urllib.error import HTTPError
from urllib.request import urlopen
from zipfile import ZipFile

from probe_runner import CASES, HERE, MODULES, case_results, checked_artifact, compare_patch, document, need, patch_source


LOCK = HERE / "source-sdk-lock.json"
LOADER = "modules/javafx.web/src/main/java/com/sun/webkit/network/HTTP2Loader.java"
BYTECODE_VERSION = "modules/javafx.web/src/main/native/Source/JavaScriptCore/runtime/JSCBytecodeCacheVersion.cpp"
PATCH = HERE / "cancel-response-future.patch"
PLATFORM_SOURCE_PATCHES = {
    "macos": ("macos_media_backport", HERE / "macos-media-xcode26.patch"),
    "windows": ("windows_webkit_build_patch", HERE / "windows-webkit-build.patch"),
}
WRAPPER = "gradle/wrapper/gradle-wrapper.properties"
WINDOWS_PREFLIGHT = "windows-brepro-preflight.json"
WINDOWS_PREFLIGHT_HASHES = (
    "clang_cl_dll_sha256", "clang_cl_second_sha256", "msvc_deterministic_compat_sha256",
)
WINDOWS_PREFLIGHT_FIELDS = {*WINDOWS_PREFLIGHT_HASHES, "clang_cl_identical", "clang_version", "flags"}
CONSUMER_VERSION = "21.0.13.1-nativecmpkit-verification.1"
CONSUMER_MODULES = ("base", "graphics", "controls", "media", "web", "swing")
CLASSIFIERS = {
    ("linux", "x64"): ("linux", "linux"), ("linux", "arm64"): ("linux", "linux-aarch64"),
    ("macos", "x64"): ("mac", "mac"), ("macos", "arm64"): ("mac", "mac-aarch64"),
    ("windows", "x64"): ("win", "win"),
}
STOCK_SWING_SHA256 = {
    "linux": "5fa772cdc68b784be6c86eac8139ada2fc14aa8d2733687aa7cbe20687b77257",
    "linux-aarch64": "2b02d394bb4ee9b4bf5806d72ca51b86e63aa2b0061ac89006a29019f954dd20",
    "mac": "953a87ff204ca5716140792be9b5ba814769f7eef232992f0b77a53754aff7f9",
    "mac-aarch64": "22f148f2f13fbd6142dfa419dc6418a7d7b49b9563bcc764e0a57f53555c5f2c",
    "win": "0bd501377314fba3dfc41085a901e7866efa6cb0dec11dafe877e03df53cf892",
}
LINUX_MEDIA_PLUGINS = {f"libavplugin{family}-{major}.so" for family, majors in
                       (("", (54, 56, 57)), ("-ffmpeg", (56, 57, 58, 59, 60))) for major in majors}
LINUX_STUB_PREFIXES = ("libavcodec.so", "libavdevice.so", "libavfilter.so", "libavformat.so", "libavresample.so",
                       "libavutil.so", "libswresample.so", "libswscale.so", "libpostproc.so")
STOCK_ABI_FLOORS = {
    ("linux", "x64"): (2, 17), ("linux", "arm64"): (2, 38),
    ("macos", "x64"): (11, 0), ("macos", "arm64"): (11, 0),
    ("windows", "x64"): (10, 0),
}


def sha256(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def write_json(path, data):
    with path.open("x", encoding="utf-8") as file:
        json.dump(data, file, indent=2, sort_keys=True)
        file.write("\n")


def parse_windows_preflight(raw):
    receipt = document(raw.decode("utf-8-sig"))
    need(isinstance(receipt, dict) and receipt.keys() == WINDOWS_PREFLIGHT_FIELDS,
         f"{WINDOWS_PREFLIGHT}: unexpected field set")
    for key in WINDOWS_PREFLIGHT_HASHES:
        value = receipt[key]
        need(isinstance(value, str) and re.fullmatch(r"[a-f0-9]{64}", value),
             f"{WINDOWS_PREFLIGHT}: invalid {key}")
    need(receipt["clang_cl_identical"] is True
         and receipt["clang_cl_dll_sha256"] == receipt["clang_cl_second_sha256"],
         f"{WINDOWS_PREFLIGHT}: invalid clang_cl_identical or inconsistent clang hashes")
    version = receipt["clang_version"]
    need(isinstance(version, str) and version.strip(), f"{WINDOWS_PREFLIGHT}: invalid clang_version")
    need(receipt["flags"] == {"webkit_compiler": "/Brepro", "webkit_linker": "/Brepro"},
         f"{WINDOWS_PREFLIGHT}: invalid flags")
    return receipt


MAX_WINDOWS_PREFLIGHT_BYTES = 64 * 1024


def read_windows_preflight_bytes(directory):
    """Read an owned regular non-symlink preflight receipt within a strict size bound."""
    need(not directory.is_symlink() and directory.is_dir(),
         f"{WINDOWS_PREFLIGHT}: expected a regular non-symlink directory")
    path = directory / WINDOWS_PREFLIGHT
    try:
        before = path.lstat()
    except OSError as failure:
        raise ValueError(f"{WINDOWS_PREFLIGHT}: missing or unreadable receipt") from failure
    reparse = getattr(before, "st_file_attributes", 0) & getattr(stat, "FILE_ATTRIBUTE_REPARSE_POINT", 0)
    need(stat.S_ISREG(before.st_mode) and not reparse,
         f"{WINDOWS_PREFLIGHT}: expected a regular non-symlink file")
    need(before.st_size <= MAX_WINDOWS_PREFLIGHT_BYTES,
         f"{WINDOWS_PREFLIGHT}: receipt exceeds {MAX_WINDOWS_PREFLIGHT_BYTES} byte limit")
    with path.open("rb") as stream:
        raw = stream.read(MAX_WINDOWS_PREFLIGHT_BYTES + 1)
    after = path.lstat()
    need(len(raw) <= MAX_WINDOWS_PREFLIGHT_BYTES and
         (before.st_ino, before.st_size, before.st_mtime_ns) == (after.st_ino, after.st_size, after.st_mtime_ns),
         f"{WINDOWS_PREFLIGHT}: receipt changed or exceeded size limit while reading")
    return raw


def compare_windows_preflight(reference, repeat):
    """Compare the decoded preflights and bind the result to each original byte sequence."""
    reference_raw = read_windows_preflight_bytes(reference)
    repeat_raw = read_windows_preflight_bytes(repeat)
    before = parse_windows_preflight(reference_raw)
    after = parse_windows_preflight(repeat_raw)
    differences = sorted(key for key in WINDOWS_PREFLIGHT_FIELDS if before[key] != after[key])
    return {
        "file": WINDOWS_PREFLIGHT,
        "reference_sha256": hashlib.sha256(reference_raw).hexdigest(),
        "repeat_sha256": hashlib.sha256(repeat_raw).hexdigest(),
        "semantic_equal": not differences,
        "mismatched_fields": differences,
    }


def git(source, *args):
    return subprocess.check_output(["git", "-C", str(source), *args], timeout=120)


def source_identity(source, lock, target, *, patched):
    for ref, expected in (("HEAD", lock["revision"]), ("HEAD^{tree}", lock["tree"]),
                          (f"refs/tags/{lock['tag']}", lock["tag_object"]),
                          (f"refs/tags/{lock['tag']}^{{commit}}", lock["revision"])):
        need(git(source, "rev-parse", "--verify", ref).decode().strip() == expected, f"Unexpected source {ref}")
    changed_files = {LOADER}
    if target in PLATFORM_SOURCE_PATCHES:
        key, patch = PLATFORM_SOURCE_PATCHES[target]
        pin = lock[key]
        need(sha256(patch) == pin["patch_sha256"], f"{target} source build patch differs")
        changed_files.update(pin["files"])
        for relative, fingerprints in pin["files"].items():
            original_digest = hashlib.sha256(git(source, "show", f"HEAD:{relative}")).hexdigest()
            need(original_digest == fingerprints["original_sha256"], f"Pinned upstream source differs: {relative}")
            state = "patched_sha256" if patched else "original_sha256"
            need(sha256(source / relative) == fingerprints[state], f"Working source differs: {relative}")
    status = git(source, "status", "--porcelain", "--untracked-files=no").decode().splitlines()
    need(status == (sorted(f" M {name}" for name in changed_files) if patched else []),
         "Unexpected OpenJFX source changes")
    need(sha256(source / WRAPPER) == lock["gradle_wrapper_properties_sha256"], "Wrapper properties differ")
    need(sha256(PATCH) == lock["patch_sha256"], "Cancellation patch differs")
    original = git(source, "show", f"HEAD:{LOADER}")
    need(hashlib.sha256(original).hexdigest() == lock["loader_sha256"], "Pinned upstream loader differs")
    changed = patch_source(original)
    compare_patch(original, changed)
    need((source / LOADER).read_bytes() == (changed if patched else original), "Working loader differs")


def material_path(output, row):
    return output / ("ivy" if row["ivy_input"] else "sources") / row["file"]


def verify_materials(output, lock):
    for row in lock["materials"]:
        file = material_path(output, row)
        need(file.stat().st_size == row["bytes"] and sha256(file) == row["sha256"],
             f"Source build material differs: {file.name}")


def bind_webkit_source_clock(source, output, *, prepare=False):
    # The Java port uses __TIMESTAMP__ here. GCC reads the source mtime, which
    # is set at checkout and unaffected by the SOURCE_DATE_EPOCH environment.
    path = source / BYTECODE_VERSION
    epoch = int(git(source, "log", "-1", "--format=%ct"))
    mtime = epoch * 1_000_000_000
    before = path.lstat()
    pinned = git(source, "show", f"HEAD:{BYTECODE_VERSION}")
    reparse = getattr(before, "st_file_attributes", 0) & stat.FILE_ATTRIBUTE_REPARSE_POINT
    need(stat.S_ISREG(before.st_mode) and not reparse and path.read_bytes() == pinned,
         "WebKit bytecode cache version source changed")
    receipt = output / "webkit-source-clock.json"
    record = {"source": BYTECODE_VERSION, "sha256": hashlib.sha256(pinned).hexdigest(), "commit_epoch": epoch}
    if prepare:
        times = (before.st_atime_ns, mtime)
        if os.utime in os.supports_follow_symlinks:
            os.utime(path, ns=times, follow_symlinks=False)
        else:
            # Windows Python accepts the regular checkout path without the no-follow keyword.
            os.utime(path, ns=times)
        write_json(receipt, record)
    after = path.lstat()
    need(os.path.samestat(before, after) and after.st_mtime_ns == mtime
         and document(receipt.read_text(encoding="utf-8")) == record,
         "WebKit bytecode cache version has an unpinned source timestamp")


def prepare(source, output, lock, materials, target):
    source_identity(source, lock, target, patched=False)
    output.mkdir(parents=True)
    for folder in ("ivy", "sources"):
        (output / folder).mkdir()
    for row in lock["materials"]:
        file = material_path(output, row)
        if materials:
            shutil.copyfile(materials / file.name, file)
        else:
            subprocess.run(["curl", "--fail", "--silent", "--show-error", "--location",
                            "--proto", "=https", "--proto-redir", "=https", "--retry", "2",
                            "--max-time", "100", "--max-filesize", str(row["bytes"]),
                            "--output", str(file), row["url"]], check=True, timeout=240)
    verify_materials(output, lock)
    patches = [str(PATCH)]
    if target in PLATFORM_SOURCE_PATCHES:
        patches.append(str(PLATFORM_SOURCE_PATCHES[target][1]))
    subprocess.run(["git", "-C", str(source), "apply", "--check", "--", *patches], check=True)
    subprocess.run(["git", "-C", str(source), "apply", "--", *patches], check=True)
    source_identity(source, lock, target, patched=True)
    bind_webkit_source_clock(source, output, prepare=True)

    # A Git tree inventory holds every byte via its blob ID, including legal and build sources.
    full_manifest = git(source, "ls-tree", "-r", "HEAD")
    rows = full_manifest.splitlines()
    native_counts = {}
    for module in ("web", "media", "graphics"):
        prefix = f"modules/javafx.{module}/src/main/native".encode()
        native_counts[module] = sum(row.split(b"\t", 1)[1].startswith(prefix) for row in rows)
    need(all(native_counts.values()), "Upstream native source trees are incomplete")
    (output / "source-tree.tsv").write_bytes(full_manifest)
    legal = {"LICENSE", "ASSEMBLY_EXCEPTION", "ADDITIONAL_LICENSE_INFO"}
    legal_dirs = tuple(f"modules/javafx.{module}/src/main/legal/" for module in CONSUMER_MODULES)
    legal_inputs = {}
    for raw in rows:
        entry = raw.split(b"\t", 1)[1].decode()
        if entry in legal or entry.startswith(legal_dirs):
            legal_inputs[entry] = sha256(source / entry)
    need(legal.issubset(legal_inputs) and "modules/javafx.web/src/main/legal/webkit.md" in legal_inputs,
         "The pinned source is missing its license or WebKit notice")
    write_json(output / "legal-source-inventory.json", legal_inputs)
    record = {
        "repository": lock["repository"], "tag": lock["tag"], "tag_object": lock["tag_object"],
        "revision": lock["revision"], "tree": lock["tree"], "native_source_entries": native_counts,
        "tree_entries": len(rows), "manifest_sha256": sha256(output / "source-tree.tsv"),
        "patch_sha256": lock["patch_sha256"], "loader_sha256": sha256(source / LOADER),
        "materials": lock["materials"], "check": "full Git tree identity and pinned source patches",
        "production_qualified": False,
    }
    if target in PLATFORM_SOURCE_PATCHES:
        key, _ = PLATFORM_SOURCE_PATCHES[target]
        record[key] = lock[key]
    write_json(output / "source.json", record)


def verify_windows_gperf(source, output, gperf):
    webcore = source / "modules/javafx.web/src/main/native/Source/WebCore"
    css = webcore / "css"
    network = webcore / "platform/network"
    css_options = ("--defines", "", "--gperf-executable", str(gperf))
    rows = (
        (css / "scripts/process-css-properties.py",
         (*css_options, "--properties", str(css / "CSSProperties.json")), ("CSSPropertyNames",)),
        (css / "scripts/process-css-values.py",
         (*css_options, "--values", "CSSValueKeywords.in"), ("CSSValueKeywords",)),
        (css / "scripts/process-css-pseudo-selectors.py",
         (*css_options, "--selectors", str(css / "CSSPseudoSelectors.json")),
         ("SelectorPseudoClassAndCompatibilityElementMap", "SelectorPseudoElementMap")),
        (network / "create-http-header-name-table",
         (str(network / "HTTPHeaderNames.in"), str(gperf)), ("HTTPHeaderNames",)),
    )
    version = subprocess.check_output([str(gperf), "--version"], text=True, timeout=15).splitlines()[0]
    env = dict(os.environ)
    env.pop("GPERF", None)
    files = {}
    with TemporaryDirectory(prefix="openjfx-webkit-gperf-") as directory:
        scratch = Path(directory)
        # CMake combines the regular and SVG keyword lists before invoking the generator.
        (scratch / "CSSValueKeywords.in").write_bytes(
            (css / "CSSValueKeywords.in").read_bytes() + (css / "SVGCSSValueKeywords.in").read_bytes())
        for generator, arguments, stems in rows:
            subprocess.run([sys.executable, "-B", str(generator), *arguments],
                           cwd=scratch, env=env, check=True, timeout=30)
            for stem in stems:
                gperf_input = scratch / f"{stem}.gperf"
                content = gperf_input.read_bytes()
                cpp = scratch / f"{stem}.cpp"
                need(content and b"\r" not in content and cpp.stat().st_size > 0,
                     f"Incomplete or non-LF WebKit gperf generation: {stem}")
                files[stem] = {"input_sha256": sha256(gperf_input), "generated_cpp_sha256": sha256(cpp)}
    write_json(output / "windows-gperf-generators.json", {
        "python": sys.version.split()[0], "platform": sys.platform, "gperf": version, "files": files,
    })


def run_probe(sdk, classes, output, evidence_name, class_name, *options, java_options=(), benchmark=None):
    java = "java"
    if benchmark:
        image, home = benchmark
        need(platform.system() == "Linux" and platform.machine() == "aarch64" and
             re.fullmatch(r"sha256:[a-f0-9]{64}", image), "Invalid Linux ARM64 benchmark environment")
        jdk = Path(os.environ["JAVA_HOME"]).resolve(strict=True)
        java = str(jdk / "bin/java")
    command = [java, *java_options, "--module-path", str(sdk),
               "--add-modules", "javafx.controls,javafx.web,jdk.management", "-cp", str(classes), class_name, *options]
    container = None
    if platform.system() == "Linux":
        command = ["timeout", "--kill-after=5s", "120s", "xvfb-run", "-a", *command]
    if benchmark:
        container = f"nativecmpkit-openjfx-{evidence_name}-{os.getpid()}"
        docker = ["docker", "run", "--rm", "--pull", "never", "--name", container,
                  "--network", "none", "--cap-drop", "ALL", "--security-opt", "no-new-privileges",
                  "--read-only", "--tmpfs", "/tmp:exec,mode=1777", "--shm-size", "256m",
                  "--user", f"{os.getuid()}:{os.getgid()}", "--env", f"HOME={home}",
                  "--env", "LC_ALL=C.UTF-8", "--env", "TZ=UTC", "--workdir", str(home)]
        for path in (jdk, sdk, classes):
            docker.extend(("--mount", f"type=bind,source={path},target={path},readonly"))
        docker.extend(("--mount", f"type=bind,source={home},target={home}"))
        command = [*docker, image, *command]
    started = time.monotonic()
    stdout_file = output / f"{evidence_name}.stdout"
    status, timed_out = None, False
    with stdout_file.open("xb") as stdout, (output / f"{evidence_name}.stderr").open("xb") as stderr:
        try:
            result = subprocess.run(command, cwd=output, stdout=stdout, stderr=stderr, timeout=130)
            status = result.returncode
            timed_out = platform.system() == "Linux" and status == 124
            result.check_returncode()
        except subprocess.TimeoutExpired:
            timed_out = True
            if container:
                subprocess.run(["docker", "rm", "-f", container], stdout=subprocess.DEVNULL,
                               stderr=subprocess.DEVNULL, timeout=10, check=False)
            raise
        finally:
            write_json(output / f"{evidence_name}-execution.json", {
                "argv": command, "exit_code": status, "timed_out": timed_out,
                "elapsed_seconds": time.monotonic() - started,
                "repository_revision": os.environ.get("GITHUB_SHA"),
            })
    return stdout_file.read_text(encoding="utf-8")


def verify_http2(module_path, classes, output, lock):
    wheels = [str(material_path(output, row)) for row in lock["materials"] if row.get("python_test_input") is True]
    need(len(wheels) == 3, "Expected the three exact pure-Python HTTP/2 test dependencies")
    with TemporaryDirectory(prefix="http2-fixture-", dir=output) as scratch:
        directory = Path(scratch)
        key, certificate, trust = (directory / name for name in ("key.pem", "cert.pem", "trust.p12"))
        probe_password = "nativecmpkit-fixture"
        subprocess.run(["openssl", "req", "-x509", "-nodes", "-newkey", "rsa:2048", "-sha256",
                        "-subj", "/CN=127.0.0.1", "-addext", "subjectAltName=IP:127.0.0.1", "-days", "1",
                        "-keyout", str(key), "-out", str(certificate)], check=True, timeout=30, stderr=subprocess.DEVNULL)
        subprocess.run(["keytool", "-importcert", "-noprompt", "-storetype", "PKCS12", "-storepass", probe_password,
                        "-keystore", str(trust), "-file", str(certificate), "-alias", "nativecmpkit-loopback"],
                       check=True, timeout=30, stderr=subprocess.DEVNULL)
        environment = {**os.environ, "PYTHONPATH": os.pathsep.join(wheels), "PYTHONNOUSERSITE": "1"}
        arguments = [sys.executable, "-B", str(HERE / "http2_peer.py"), str(directory), str(certificate), str(key)]
        with (output / "http2-peer.stderr").open("xb") as errors:
            peer = subprocess.Popen(arguments, cwd=directory, env=environment, stderr=errors)
            try:
                deadline = time.monotonic() + 15
                port_file = directory / "port.json"
                while not port_file.is_file():
                    need(peer.poll() is None and time.monotonic() < deadline, "HTTP/2 test peer startup failed")
                    time.sleep(0.05)
                port = json.loads(port_file.read_text(encoding="utf-8"))
                need(type(port) is int and 0 < port <= 65535, "Invalid owned loopback fixture port")
                run_probe(module_path, classes, output, "http2-probe", "JavaFxHttp2CancellationProbe", str(port), str(directory),
                          java_options=(f"-Djavax.net.ssl.trustStore={trust}", "-Djavax.net.ssl.trustStoreType=PKCS12",
                                        f"-Djavax.net.ssl.trustStorePassword={probe_password}"))
                need(peer.wait(timeout=5) == 0, "HTTP/2 peer verification failed independently of the browser")
                report = document((directory / "peer.json").read_text(encoding="utf-8"))
                streams = [report[key] for key in ("cancelled_stream", "other_stream", "recovery_stream")]
                need(report["alpn"] == "h2" and report["single_connection"] is True and report["reset_code"] == 8 and
                     report["response_started_before_cancel"] is False and sorted(set(streams)) == streams and
                     all(type(stream) is int and stream > 0 and stream % 2 for stream in streams),
                     "Missing exact multiplexed HTTP/2 reset and recovery witness")
                write_json(output / "http2-results.json", report)
            finally:
                if peer.poll() is None:
                    peer.terminate()
                    try:
                        peer.wait(timeout=5)
                    except subprocess.TimeoutExpired:
                        peer.kill()
                        peer.wait(timeout=5)


def stage_stock_runtime_jar(directory, row, *, modules=MODULES):
    try:
        checked_artifact(directory, row, download=True, modules=modules)
        return row["url"]
    except HTTPError as error:
        if error.code not in {429, 503}:
            raise
        error.close()

    mirror = row["url"].replace("https://repo.maven.apache.org/maven2/",
                                "https://maven-central.storage-download.googleapis.com/maven2/", 1)
    with urlopen(mirror, timeout=120) as response:
        need(response.geturl() == mirror, "OpenJFX baseline mirror redirect refused")
        payload = response.read(row["bytes"] + 1)
    need(len(payload) == row["bytes"] and hashlib.sha256(payload).hexdigest() == row["sha256"],
         "OpenJFX baseline mirror bytes differ from the exact Central artifact pin")
    with (directory / row["file"]).open("xb") as artifact:
        artifact.write(payload)
    return mirror


def stock_navigation_runtime(output, target, architecture, benchmark_image=None, *, reuse=False):
    _, classifier = CLASSIFIERS[target, architecture]
    stock = output / "ordinary-runtime"
    expected = document((HERE / "artifacts.json").read_text(encoding="utf-8"))["platforms"][classifier]
    need(len(expected) == 5, "Expected five exact aligned baseline runtime modules")
    receipt = output / "ordinary-runtime-inputs.json"
    if reuse:
        inputs = document(receipt.read_text(encoding="utf-8"))
        need(inputs["artifacts"] == expected and inputs["benchmark_container"] == benchmark_image,
             "Baseline inputs changed since the ARM64 preflight")
        observed_urls = inputs["artifact_sources"]
        for row in expected:
            checked_artifact(stock, row, download=False)
    else:
        stock.mkdir()
        observed_urls = {row["file"]: stage_stock_runtime_jar(stock, row) for row in expected}
        write_json(receipt, {"artifacts": expected, "artifact_sources": observed_urls,
                             "benchmark_container": benchmark_image})
    return classifier, stock, expected, observed_urls


def navigation_sample(module_dir, classes, output, name, benchmark_image):
    home = output / f"{name}-home"
    home.mkdir()
    scene = run_probe(module_dir, classes, output, name, "JavaFxNavigationPerformanceProbe",
                      benchmark=(benchmark_image, home) if benchmark_image else None,
                      java_options=(f"-Duser.home={home}", "-Xms64m", "-Xmx512m"))
    summaries = [line for line in scene.splitlines() if line.startswith('{"startupNanos":')]
    need(len(summaries) == 1, "Missing comparable WebView performance samples")
    sample = document(summaries[0])
    need(type(sample["startupNanos"]) is int and sample["startupNanos"] > 0 and
         type(sample["processCpuNanos"]) is int and sample["processCpuNanos"] >= 0 and
         len(sample["samplesNanos"]) == 20 and all(type(value) is int and value > 0 for value in sample["samplesNanos"]),
         "Invalid timed WebView workload")
    return sample


def qualify_arm64_baseline(output, target, architecture):
    image = os.environ.get("OPENJFX_ARM64_BENCHMARK_IMAGE")
    need((target, architecture) == ("linux", "arm64") and image,
         "The stock runtime preflight requires the Linux ARM64 benchmark container")
    _, stock, _, _ = stock_navigation_runtime(output, target, architecture, image)
    classes = output / "ordinary-probe-classes"
    classes.mkdir()
    subprocess.run(["javac", "--module-path", str(stock), "--add-modules", "javafx.controls,javafx.web,jdk.management",
                    "-d", str(classes), str(HERE / "JavaFxPublicCancellationProbe.java"),
                    str(HERE / "JavaFxNavigationPerformanceProbe.java")], check=True, timeout=60)
    navigation_sample(stock, classes, output, "navigation-0-arm64-preflight", image)


def compare_navigation_performance(module_path, classes, output, target, architecture):
    use_container = (target, architecture) == ("linux", "arm64")
    environment = os.environ.get("OPENJFX_ARM64_BENCHMARK_IMAGE") if use_container else None
    need(not use_container or environment, "The Linux ARM64 benchmark requires the prequalified userspace")
    classifier, stock, expected, observed_urls = stock_navigation_runtime(output, target, architecture, environment,
                                                                        reuse=use_container)

    records = {"ordinary": [], "source": []}
    for number, (runtime, module_dir) in enumerate((
        ("ordinary", stock), ("source", module_path), ("source", module_path), ("ordinary", stock),
    ), start=1):
        records[runtime].append(navigation_sample(module_dir, classes, output, f"navigation-{number}-{runtime}", environment))

    metrics = {}
    for runtime, observations in records.items():
        durations = sorted(value for sample in observations for value in sample["samplesNanos"])
        metrics[runtime] = {"startup_nanos": median(sample["startupNanos"] for sample in observations),
                            "steady_state_median_nanos": median(durations), "steady_state_p95_nanos": durations[37],
                            "median_process_cpu_nanos": median(sample["processCpuNanos"] for sample in observations)}
    thresholds = {"startup_nanos": 300_000_000, "steady_state_median_nanos": 20_000_000,
                  "steady_state_p95_nanos": 50_000_000}
    regressions = [metric for metric, floor in thresholds.items()
                   if metrics["source"][metric] > max(metrics["ordinary"][metric] * 1.5, metrics["ordinary"][metric] + floor)]
    write_json(output / "navigation-performance.json", {
        "ordinary_artifacts": expected, "ordinary_artifact_sources": observed_urls,
        "classifier": classifier, "process_order": ["ordinary", "source", "source", "ordinary"],
        "absolute_threshold_nanos": thresholds, "relative_threshold": 1.5, "suspect_regressions": regressions,
        "metrics": metrics, "observations": records,
        "benchmark_container": environment,
        "scope": "Matched small local WebView navigations on this exact runner and JDK",
    })
    need(not regressions, "Source OpenJFX has a material regression in the matched navigation workload")


def linux_binary_inventory(sdk, binaries, architecture):
    expected_cpu, elf_machine = {"x64": ("x86_64", "Advanced Micro Devices X86-64"),
                                 "arm64": ("aarch64", "AArch64")}[architecture]
    need(platform.system() == "Linux" and platform.machine() == expected_cpu, "Linux runtime architecture differs")
    need((sdk / "libjfxwebkit.so").is_file(), "The upstream build emitted no native WebKit library")
    emitted_plugins = {path.name for path in binaries if path.name.startswith("libavplugin")}
    need(emitted_plugins == LINUX_MEDIA_PLUGINS, "The Linux SDK must retain the upstream media plugin set")
    need(not any(path.name.startswith(LINUX_STUB_PREFIXES) for path in sdk.iterdir()),
         "A build-time media stub appeared in the Linux SDK runtime")
    native_files = [str(path) for path in binaries if path.suffix == ".so"]
    inventory = subprocess.check_output(["readelf", "-h", "-d", "--version-info", *native_files],
                                        timeout=60, text=True)
    rows = [line for line in inventory.splitlines() if line.strip().startswith("Machine:")]
    need(len(rows) == len(native_files) and all(elf_machine in line for line in rows),
         "An SDK native library uses the wrong architecture")
    return inventory


def webkit_elf_sections(path):
    listing = subprocess.check_output(["readelf", "--sections", "--wide", path], timeout=30, text=True)
    count = re.search(r"(?m)^There are (\d+) section headers,", listing)
    rows = [line.split("]", 1)[1].split() for line in listing.splitlines() if re.match(r"\s+\[\s*\d+\]", line)]
    need(count and len(rows) == int(count[1]) and rows[0][0] == "NULL", "Incomplete WebKit ELF section inventory")
    sections = []
    with path.open("rb") as stream, mmap.mmap(stream.fileno(), 0, access=mmap.ACCESS_READ) as binary:
        for row in rows[1:]:
            name, kind, address, raw_offset, raw_size = row[:5]
            offset, size = int(raw_offset, 16), int(raw_size, 16)
            digest = None
            if kind != "NOBITS":
                need(offset + size <= len(binary), "WebKit ELF section extends beyond the native file")
                digest = hashlib.sha256(memoryview(binary)[offset:offset + size]).hexdigest()
            sections.append({"name": name, "type": kind, "address": int(address, 16), "offset": offset,
                             "bytes": size, "sha256": digest})
    return sections


def macos_binary_inventory(sdk, binaries, architecture):
    expected_cpu = {"x64": "x86_64", "arm64": "arm64"}[architecture]
    need(platform.system() == "Darwin" and platform.machine() == expected_cpu, "macOS runtime architecture differs")
    need((sdk / "libjfxwebkit.dylib").is_file(), "The upstream build emitted no native WebKit library")
    native_files = [str(path) for path in binaries if path.suffix == ".dylib"]
    for path in native_files:
        cpu = subprocess.check_output(["xcrun", "lipo", "-archs", path], timeout=15, text=True).strip()
        need(cpu == expected_cpu, "An SDK native library uses the wrong architecture")
    return subprocess.check_output(["xcrun", "otool", "-l", "-L", *native_files], timeout=60, text=True)


def windows_binary_inventory(sdk, binaries, architecture):
    need(platform.system() == "Windows" and platform.machine().lower() == "amd64" and architecture == "x64",
         "Windows runtime architecture differs")
    need((sdk / "bin/jfxwebkit.dll").is_file(), "The upstream build emitted no native WebKit library")
    native_files = [str(path) for path in binaries if path.suffix == ".dll"]
    inventory = subprocess.check_output(["llvm-readobj", "--file-headers", "--coff-imports", *native_files],
                                        timeout=60, text=True)
    rows = [line for line in inventory.splitlines() if line.strip().startswith("Machine:")]
    need(len(rows) == len(native_files) and all("IMAGE_FILE_MACHINE_AMD64" in line for line in rows),
         "An SDK native library uses the wrong architecture")
    return inventory


def native_abi_floor(inventory, target, architecture):
    if target == "linux":
        versions = re.findall(r"\bName: GLIBC_(\d+(?:\.\d+)+)\b", inventory)
        kind = "GLIBC symbol versions"
    elif target == "macos":
        versions = re.findall(r"(?m)^[ \t]+minos (\d+(?:\.\d+)+)[ \t]*$", inventory)
        kind = "Mach-O deployment version"
    else:
        versions = [f"{major}.{minor}" for major, minor in re.findall(
            r"MajorSubsystemVersion:\s+(\d+)\s+MinorSubsystemVersion:\s+(\d+)", inventory
        )]
        kind = "PE subsystem version"
    need(versions, f"Could not read {kind} from the emitted SDK")

    def version_tuple(value):
        return tuple(map(int, value.split(".")))

    current = max(map(version_tuple, versions))
    ordinary = STOCK_ABI_FLOORS[target, architecture]
    # A zero patch component does not increase the compatibility floor.
    padded_ordinary = ordinary + (0,) * max(0, len(current) - len(ordinary))
    result = {"measurement": kind, "target": target, "architecture": architecture,
              "ordinary_openjfx_version": "21.0.13", "ordinary_maximum": list(ordinary), "source_maximum": list(current),
              "source_within_ordinary_floor": current <= padded_ordinary}
    if target == "linux":
        # The stock Linux classifiers require no shared GCC or C++ runtime.
        compiler_libraries = sorted(set(re.findall(
            r"\(NEEDED\).*Shared library: \[((?:libstdc\+\+|libgcc_s)\.so(?:\.\d+)*)\]", inventory,
        )))
        compiler_versions = sorted(set(re.findall(r"\bName: ((?:GLIBCXX|CXXABI|GCC)_[A-Za-z0-9_.]+)\b", inventory)))
        result["source_compiler_runtime_libraries"] = compiler_libraries
        result["source_compiler_runtime_versions"] = compiler_versions
        result["source_within_ordinary_floor"] &= not (compiler_libraries or compiler_versions)
    return result


def verify_sdk_notices(sdk_legal, output):
    source_notices = document((output / "legal-source-inventory.json").read_text(encoding="utf-8"))
    common = {name: source_notices[name] for name in ("LICENSE", "ASSEMBLY_EXCEPTION", "ADDITIONAL_LICENSE_INFO")}
    observed = {}
    for module in CONSUMER_MODULES:
        name = f"javafx.{module}"
        prefix = f"modules/{name}/src/main/legal/"
        expected = common | {path.removeprefix(prefix): digest for path, digest in source_notices.items()
                             if path.startswith(prefix)}
        folder = sdk_legal / name
        notices = {path.relative_to(folder).as_posix(): sha256(path) for path in folder.rglob("*") if path.is_file()}
        need(notices == expected, f"SDK notices differ from the pinned source for {name}")
        observed[name] = notices
    write_json(output / "sdk-legal-inventory.json", observed)


def stage_consumer_jars(source, output, target, architecture, sdk_hashes):
    """Stage upstream Gradle's exact modular JARs for an isolated artifact-only consumer."""
    upstream_classifier, consumer_classifier = CLASSIFIERS[target, architecture]
    publications = source / "build/publications"
    webkit = {"linux": "libjfxwebkit.so", "macos": "libjfxwebkit.dylib", "windows": "jfxwebkit.dll"}[target]
    rows = []
    for module in CONSUMER_MODULES:
        artifact = f"javafx-{module}"
        original = publications / f"javafx.{module}-{upstream_classifier}.jar"
        original_empty = publications / f"javafx.{module}.jar"
        sdk_jar = source / f"build/sdk/lib/javafx.{module}.jar"
        with ZipFile(original) as jar, ZipFile(sdk_jar) as sdk:
            leaves = [entry for entry in jar.infolist() if not entry.is_dir()]
            need(len({entry.filename for entry in leaves}) == len(leaves), "Repeated entry in generated OpenJFX JAR")
            need(not any(Path(entry.filename).name.startswith(LINUX_STUB_PREFIXES) for entry in leaves),
                 "A build-time media stub appeared in a staged OpenJFX JAR")
            need("module-info.class" in jar.namelist(), f"Missing module descriptor: {original.name}")
            if module == "web":
                loader = "com/sun/webkit/network/HTTP2Loader.class"
                need(jar.read(loader) == sdk.read(loader), "Maven WebView uses different cancellation code from the SDK")
            natives = [entry for entry in leaves if Path(entry.filename).suffix in {".dll", ".dylib", ".so"}]
            if module == "web":
                need([Path(entry.filename).name for entry in natives] == [webkit], "Expected the host WebKit in the Maven JAR")
            for entry in natives:
                with jar.open(entry) as native_file:
                    digest = hashlib.file_digest(native_file, "sha256").hexdigest()
                need(sdk_hashes.get(Path(entry.filename).name) == digest,
                     f"Generated native JAR payload differs from the tested SDK: {entry.filename}")
        relative = Path("org/openjfx") / artifact / CONSUMER_VERSION
        stage = output / "javafx-maven" / relative
        stage.mkdir(parents=True)
        for jar, suffix in ((original_empty, ""), (original, f"-{consumer_classifier}")):
            name = f"{artifact}-{CONSUMER_VERSION}{suffix}.jar"
            destination = stage / name
            shutil.copyfile(jar, destination)
            digest = sha256(destination)
            need(digest == sha256(jar), "Staging changed the OpenJFX modular JAR")
            rows.append({"file": (relative / name).as_posix(), "sha256": digest, "bytes": destination.stat().st_size})
    write_json(output / "javafx-consumer-jars.json", {
        "version": CONSUMER_VERSION, "classifier": consumer_classifier, "source_classifier": upstream_classifier,
        "artifacts": rows, "artifact_only_consumer": True, "production_qualified": False,
    })


def exported_jar_surface(path, module):
    from jvm_abi import inspect_jar_classes

    descriptor = subprocess.check_output(["jar", "--describe-module", "--file", path], timeout=30, text=True).strip().splitlines()
    need(descriptor and descriptor[0].split()[0].split("@")[0] == module, f"Unexpected modular JAR identity: {path.name}")
    exports = {line.split()[1].replace(".", "/") for line in descriptor if line.startswith("exports ")}
    transitive = sorted(line for line in descriptor if line.startswith("requires ") and "transitive" in line.split())
    inspected, classes = inspect_jar_classes(path, lambda name: name.rpartition("/")[0] in exports)
    need(exports and classes, f"Empty public JavaFX API: {path.name}")
    return {"exports": sorted(exports), "transitive_requires": transitive,
            "classes_inspected": inspected, "classes": classes, "sha256": sha256(path)}


def compare_packaged_api(output, target, architecture):
    sys.path.insert(0, str(HERE.parents[1] / "consumer"))
    from jvm_abi import compare

    image = os.environ.get("OPENJFX_ARM64_BENCHMARK_IMAGE") if (target, architecture) == ("linux", "arm64") else None
    classifier, stock, pins, origins = stock_navigation_runtime(output, target, architecture, image, reuse=True)
    swing = f"javafx-swing-21.0.13-{classifier}.jar"
    swing_dir = output / "ordinary-swing"
    swing_dir.mkdir()
    swing_pin = {"file": swing, "bytes": 89706, "sha256": STOCK_SWING_SHA256[classifier],
                 "url": f"https://repo.maven.apache.org/maven2/org/openjfx/javafx-swing/21.0.13/{swing}"}
    origins[swing] = stage_stock_runtime_jar(swing_dir, swing_pin, modules=("swing",))
    ordinary = {item["file"]: stock / item["file"] for item in pins}
    ordinary[swing] = swing_dir / swing

    stage = document((output / "javafx-consumer-jars.json").read_text(encoding="utf-8"))
    need(stage["classifier"] == classifier and stage["version"] == CONSUMER_VERSION, "Unexpected staged SDK identity")
    held = {entry["file"]: entry for entry in stage["artifacts"]}
    results = {}
    for module in CONSUMER_MODULES:
        artifact = f"javafx-{module}"
        relative = f"org/openjfx/{artifact}/{CONSUMER_VERSION}/{artifact}-{CONSUMER_VERSION}-{classifier}.jar"
        candidate = output / "javafx-maven" / relative
        need(sha256(candidate) == held[relative]["sha256"], f"Staged JavaFX API input changed: {artifact}")
        a = exported_jar_surface(ordinary[f"{artifact}-21.0.13-{classifier}.jar"], f"javafx.{module}")
        b = exported_jar_surface(candidate, f"javafx.{module}")
        delta = compare({"artifacts": {artifact: a}}, {"artifacts": {artifact: b}})
        removals = {key: sorted(set(a[key]) - set(b[key])) for key in ("exports", "transitive_requires")}
        for item in (a, b):
            classes = item.pop("classes")
            payload = json.dumps(classes, separators=(",", ":"), sort_keys=True).encode("utf-8")
            item.update({"public_or_protected_classes": len(classes), "declarations_sha256": hashlib.sha256(payload).hexdigest()})
        results[module] = {"ordinary": a, "staged": b, "java_delta": delta, "module_removals": removals,
                           "passed": delta["no_removed_or_changed_exported_surface"] and not any(removals.values())}
    write_json(output / "javafx-public-api.json", {"classifier": classifier, "ordinary_version": "21.0.13",
        "staged_version": CONSUMER_VERSION, "ordinary_artifact_sources": origins,
        "scope": "JVM declarations and JPMS exports of the six staged desktop classifier JARs", "modules": results})
    need(all(result["passed"] for result in results.values()), "Staged OpenJFX removed or changed the ordinary public surface")


def lifecycle_result(stdout, target):
    summaries = [line for line in stdout.splitlines() if line.startswith('{"replacementNavigation":')]
    need(len(summaries) == 1, "Expected one lifecycle summary")
    lifecycle = document(summaries[0])
    need(lifecycle["replacementNavigation"] is True and lifecycle["detachAfterCancel"] is True
         and lifecycle["repeatPeerEofs"] == 16 and lifecycle["worstCancelNanos"] > 0
         and lifecycle["resourceMetric"] == ("win32-process-handles" if target == "windows" else "unix-file-descriptors")
         and 0 < lifecycle["openResourcesAfter"] <= lifecycle["openResourcesBefore"] + 4,
         "Incomplete lifecycle or socket resource observations")
    return lifecycle


def verify_sdk(source, output, lock, target, architecture):
    source_identity(source, lock, target, patched=True)
    bind_webkit_source_clock(source, output)
    verify_materials(output, lock)
    sdk = source / "build/sdk"
    module_path = sdk / "lib"
    modules = ["javafx.base", "javafx.controls", "javafx.graphics", "javafx.media", "javafx.web"]
    binaries = sorted([path for path in module_path.iterdir() if path.suffix in {".jar", ".so", ".dylib"}]
                      + (list((sdk / "bin").glob("*.dll")) if target == "windows" else []))
    need(all((module_path / f"{module}.jar").is_file() for module in modules), "SDK modules missing")
    need(all(path.name.startswith("javafx") for path in binaries if path.suffix == ".jar"),
         "A build-only dependency appeared in the SDK runtime")
    inspector, native_root = {
        "linux": (linux_binary_inventory, module_path), "macos": (macos_binary_inventory, module_path),
        "windows": (windows_binary_inventory, sdk),
    }[target]
    native_inventory = inspector(native_root, binaries, architecture)
    bytecode = subprocess.check_output(["javap", "-p", "-c", "-classpath", str(module_path / "javafx.web.jar"),
                                        "com.sun.webkit.network.HTTP2Loader"], timeout=15, text=True)
    cancel_method = bytecode.split("public void fwkCancel();", 1)[1].split("private void callBackIfNotCanceled", 1)[0]
    need("java/util/concurrent/CompletableFuture.cancel:(Z)Z" in cancel_method, "Source change absent from SDK")
    before = {path.name: sha256(path) for path in binaries}
    write_json(output / "sdk-binaries.json", before)
    if target == "linux":
        write_json(output / "webkit-elf-sections.json", webkit_elf_sections(module_path / "libjfxwebkit.so"))
    (output / "native-binary-inventory.txt").write_text(native_inventory, encoding="utf-8")
    write_json(output / "native-abi-floor.json", native_abi_floor(native_inventory, target, architecture))
    (output / "loader-cancellation.txt").write_text(cancel_method, encoding="utf-8")
    verify_sdk_notices(sdk / "legal", output)

    classes = output / "probe-classes"
    classes.mkdir()
    subprocess.run(["javac", "--module-path", str(module_path), "--add-modules", "javafx.controls,javafx.web,jdk.management",
                    "-d", str(classes), str(HERE / "JavaFxPublicCancellationProbe.java"),
                    str(HERE / "JavaFxCancellationLifecycleProbe.java"),
                    str(HERE / "JavaFxHttp2CancellationProbe.java"),
                    str(HERE / "JavaFxNavigationPerformanceProbe.java")], check=True, timeout=60)
    stdout = run_probe(module_path, classes, output, "probe", "JavaFxPublicCancellationProbe", ",".join(CASES))
    write_json(output / "case-results.json", case_results(stdout, list(CASES)))
    stdout = run_probe(module_path, classes, output, "lifecycle", "JavaFxCancellationLifecycleProbe")
    write_json(output / "lifecycle-results.json", lifecycle_result(stdout, target))
    verify_http2(module_path, classes, output, lock)
    compare_navigation_performance(module_path, classes, output, target, architecture)
    need(before == {path.name: sha256(path) for path in binaries}, "SDK binaries changed during execution")
    source_identity(source, lock, target, patched=True)
    verify_materials(output, lock)
    stage_consumer_jars(source, output, target, architecture, before)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("operation", choices=["prepare", "baseline", "verify", "compare-api", "check-windows-gperf",
                                              "compare-windows-preflight"])
    parser.add_argument("--source", type=Path)
    parser.add_argument("--output", type=Path, required=True,
                        help="Evidence directory, or repeat evidence directory for compare-windows-preflight")
    parser.add_argument("--reference", type=Path, help="Reference evidence directory for compare-windows-preflight")
    parser.add_argument("--arch", choices=["x64", "arm64"], default="x64")
    parser.add_argument("--platform", choices=["linux", "macos", "windows"], default="linux")
    parser.add_argument("--materials", type=Path, help="Verify pre-fetched copies of the pinned build materials")
    parser.add_argument("--gperf", type=Path, help="Use the verified Cygwin gperf for the Windows generator check")
    options = parser.parse_args()
    if options.operation == "compare-windows-preflight":
        if options.reference is None:
            parser.error("--reference is required for compare-windows-preflight")
        try:
            report = compare_windows_preflight(options.reference, options.output)
        except (OSError, ValueError) as error:
            sys.exit(str(error))
        print(json.dumps(report, indent=2, sort_keys=True))
        sys.exit(0 if report["semantic_equal"] else 1)
    if options.source is None:
        parser.error("--source is required")
    checkout, evidence = options.source.resolve(strict=True), options.output.absolute()
    pin = json.loads(LOCK.read_text(encoding="utf-8"))
    pin["materials"] = [item for item in pin["materials"]
                        if item.get("platform", options.platform) == options.platform
                        and item.get("architecture", options.arch) == options.arch]
    if options.operation == "prepare":
        prepare(checkout, evidence, pin, options.materials, options.platform)
    elif options.operation == "baseline":
        qualify_arm64_baseline(evidence, options.platform, options.arch)
    elif options.operation == "compare-api":
        compare_packaged_api(evidence, options.platform, options.arch)
    elif options.operation == "check-windows-gperf":
        need(options.gperf and options.platform == "windows" and sys.platform == "win32",
             "The Windows generator check requires native Python and the Cygwin gperf executable")
        source_identity(checkout, pin, options.platform, patched=True)
        verify_windows_gperf(checkout, evidence, options.gperf.resolve(strict=True))
    else:
        verify_sdk(checkout, evidence, pin, options.platform, options.arch)
