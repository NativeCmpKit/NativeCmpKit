#!/usr/bin/env python3
"""Prepare private OpenJFX distribution artifacts. This tool cannot publish or sign."""
from __future__ import annotations

import argparse
import gzip
import hashlib
import io
import json
from pathlib import Path
import shutil
import subprocess
import tarfile
from tempfile import TemporaryDirectory
from zipfile import ZipFile

import fallback_repository as fx
from probe_runner import need
from verify_source_sdk import HERE, LOCK, sha256

HOSTS = ("linux", "linux-aarch64", "mac", "mac-aarch64", "win")
RECEIPTS = {
    "linux": (47327881356, 145023653498, 15851189467, "12691a1e31fe39fa7073cfa577d42d2e08891133792cbf94d8082b0cb342ea51"),
    "linux-aarch64": (47333015357, 145041216192, 15859790143, "fea0409d52b32f336ccf81934df793104c36e39011d58889f9d8a7c136c876e2"),
    "mac": (47476760691, 145537939697, 15922540347, "3349a734dfeeadc32997be213c9c12679a6a691d39cf3543ac3e13d82b9aa02a"),
    "mac-aarch64": (47463535489, 145494629733, 15914058461, "721051634bf226c2edff46f30128c605920240f4d80d7cd3707599e6d2b87987"),
    "win": (47463540406, 145494642155, 15915610179, "c22446f964cd392768bae53c2e2627f7025cb1fbbb915989fd81abf611a1d9ed"),
}
PATCHES = {"cancel-response-future.patch": "patch_sha256",
           "macos-media-xcode26.patch": "macos_media_backport",
           "windows-webkit-build.patch": "windows_webkit_build_patch"}
# Source presence is distinct from inclusion in every host's native image. Unknown
# versions are deliberately omitted, never guessed from a system installation.
COMPONENTS = (
    ("WebKit", "625.1", "web", "webkit.md", "LGPL-2.1-only AND BSD-2-Clause AND BSD-3-Clause", "bundled; mixed licenses, see full notice"),
    ("libxml2", "2.15.4", "web", "libxml2.md", "MIT", "bundled"),
    ("libxslt", "1.1.45", "web", "libxslt.md", "MIT", "bundled"),
    ("SQLite", "3.49.1", "web", "webkit.md", None, "bundled source pinned by sqlite3.h; upstream modifications retained"),
    ("GStreamer", "1.28.3", "media", "gstreamer.md", "LGPL-2.1-only", "bundled gstreamer-lite; plugin reachability requires triage"),
    ("GLib", "2.84.3", "media", "glib.md", "LGPL-2.1-only", "bundled"),
    ("libffi", "3.4.4", "media", "libffi.md", "MIT", "bundled"),
    ("HarfBuzz", None, "graphics", None, None, "host/system dependency; binary inclusion and version unresolved"),
    ("FreeType", None, "graphics", None, None, "host/system dependency; binary inclusion and version unresolved"),
    ("libjpeg", "10", "graphics", "jpeg_fx.md", "IJG", "bundled"),
    ("libpng", None, "web", "webkit.md", None, "source inventory; binary inclusion and version unresolved"),
    ("zlib", None, "web", "webkit.md", "Zlib", "source/host dependency; binary inclusion and version unresolved"),
    ("ICU", "77.1", "web", "icu_web.md", "Unicode-3.0", "bundled; external source archive is locked"),
)


def dump(path, value):
    path.write_text(json.dumps(value, indent=2, sort_keys=True) + "\n", encoding="utf-8")


def patch_pins():
    lock = json.loads(LOCK.read_text())
    result = {}
    for name, key in PATCHES.items():
        digest = lock[key] if key == "patch_sha256" else lock[key]["patch_sha256"]
        need(sha256(HERE / name) == digest, f"Changed source patch: {name}")
        result[name] = digest
    return result


def archive_files(output, files):
    """Deterministic gzip/tar: stable order, no host ownership, clock or absolute paths."""
    with output.open("xb") as stream, gzip.GzipFile(fileobj=stream, filename="", mode="wb", mtime=0) as compressed:
        with tarfile.open(fileobj=compressed, mode="w|", format=tarfile.PAX_FORMAT) as archive:
            for name, path in sorted(files.items()):
                need(not Path(name).is_absolute() and ".." not in Path(name).parts, "Unsafe archive name")
                need(path.is_file() and not path.is_symlink(), f"Missing or linked archive input: {name}")
                info = tarfile.TarInfo(name)
                info.size = path.stat().st_size
                info.mode = 0o755 if name.endswith((".sh", "gradlew")) else 0o644
                with path.open("rb") as source:
                    archive.addfile(info, source)


def corresponding_source(source, materials, output):
    """Archive Git objects at the lock, not a potentially patched/dirty working tree."""
    need(not output.exists(), "Use a new source output directory")
    lock = json.loads(LOCK.read_text())
    patch_pins()
    git = lambda *args: subprocess.check_output(["git", "-C", str(source), *args], timeout=120)
    need(git("rev-parse", lock["revision"] + "^{tree}").decode().strip() == lock["tree"], "Source tree differs")
    tree = git("ls-tree", "-r", lock["revision"])
    need(b"160000 commit" not in tree, "Unarchived submodule source")
    for prefix in (b"modules/javafx.web/src/main/native/", b"modules/javafx.media/src/main/native/"):
        need(prefix in tree, "Missing full native corresponding source")
    output.parent.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(prefix="javafx-source-", dir=output.parent) as temp:
        scratch = Path(temp)
        original = scratch / "openjfx.tar"
        with original.open("wb") as stream:
            subprocess.run(["git", "-C", str(source), "archive", "--format=tar", "--prefix=openjfx/", lock["revision"]],
                           stdout=stream, timeout=180, check=True)
        manifest = scratch / "source-tree.tsv"
        manifest.write_bytes(tree)
        commit = scratch / "commit.raw"
        commit.write_bytes(git("cat-file", "commit", lock["revision"]))
        tag = scratch / "tag.raw"
        tag.write_bytes(git("cat-file", "tag", lock["tag_object"]))
        need(git_object("commit", commit.read_bytes()) == lock["revision"]
             and git_object("tag", tag.read_bytes()) == lock["tag_object"], "Source Git objects differ")
        files = {"upstream/openjfx.tar": original, "upstream/source-tree.tsv": manifest,
                 "upstream/commit.raw": commit, "upstream/tag.raw": tag}
        # Include the entire explicitly owned test/build tool directory so imports,
        # platform patches, materials locks, install instructions and probes travel together.
        for path in HERE.iterdir():
            if path.is_file() and path.suffix not in (".pyc",):
                files["tests/dependency/javafx-http2-cancellation/" + path.name] = path
        files["tests/dependency/javafx-http2-cancellation/source-sdk-lock.json"] = LOCK
        files["BUILD-INSTALL.md"] = HERE / "DISTRIBUTION.md"
        repository_root = HERE.parents[2]
        files[".github/workflows/javafx-distribution.yml"] = repository_root / ".github/workflows/javafx-distribution.yml"
        files["docs/testing/openjfx-source-qualification.md"] = repository_root / "docs/testing/openjfx-source-qualification.md"
        files["tests/consumer/jvm_abi.py"] = repository_root / "tests/consumer/jvm_abi.py"
        # Include corresponding sources for externally acquired native code. Build
        # tools/binary test materials remain URL + digest pinned in source-sdk-lock.json.
        for row in lock["materials"]:
            if row["file"].startswith(("v9.", "v11.", "v12.", "ffmpeg-", "icu4c-77_1-src")):
                material = fx.checked_file(materials, row["file"], row["sha256"])
                files["materials/" + row["file"]] = material
        with original.open("rb") as stream:
            verify_upstream_tar(stream, tree, lock["tree"])
        hashes = {name: sha256(path) for name, path in files.items()}
        source_manifest = scratch / "corresponding-source.json"
        dump(source_manifest, {"revision": lock["revision"], "tree": lock["tree"], "patches": patch_pins(),
                               "files": hashes, "source_archive_scope": "complete Git tree including Java, WebKit and Media"})
        files["corresponding-source.json"] = source_manifest
        bundle = scratch / "corresponding-source.tar.gz"
        archive_files(bundle, files)
        output.mkdir()
        shutil.copyfile(source_manifest, output / source_manifest.name)
        shutil.copyfile(bundle, output / bundle.name)
        dump(output / "source-artifact.json", {"name": bundle.name, "sha256": sha256(bundle)})


def git_object(kind, data):
    return hashlib.sha1(kind.encode() + b" " + str(len(data)).encode() + b"\0" + data).hexdigest()


def source_tree(rows):
    root = {}
    entries = {}
    for row in rows.decode("utf-8").splitlines():
        header, path = row.split("\t")
        mode, kind, digest = header.split()
        need(kind == "blob" and mode in ("100644", "100755", "120000")
             and not path.startswith(("/", '"')) and ".." not in path.split("/"), "Unsafe source tree entry")
        need(path not in entries, "Duplicate source tree entry")
        entries[path] = (mode, digest)
        directory = root
        for part in path.split("/")[:-1]:
            directory = directory.setdefault(part, {})
        directory[path.split("/")[-1]] = (mode, digest)
    def tree(directory):
        data = bytearray()
        for name, value in sorted(directory.items(), key=lambda row: row[0] + ("/" if isinstance(row[1], dict) else "")):
            mode, digest = ("40000", tree(value)) if isinstance(value, dict) else value
            data.extend(mode.encode() + b" " + name.encode() + b"\0" + bytes.fromhex(digest))
        return git_object("tree", data)
    return tree(root), entries


def verify_upstream_tar(stream, rows, expected_tree):
    tree, entries = source_tree(rows)
    need(tree == expected_tree, "Corresponding source Git tree identity differs")
    seen = set()
    with tarfile.open(fileobj=stream, mode="r|") as archive:
        for item in archive:
            if item.isdir():
                continue
            need(item.name.startswith("openjfx/"), "Unexpected source archive prefix")
            path = item.name.removeprefix("openjfx/")
            need(path in entries and path not in seen, "Unexpected source archive entry")
            seen.add(path)
            mode, digest = entries[path]
            if mode == "120000":
                need(item.issym(), "Source symlink type differs")
                data = item.linkname.encode()
                actual = git_object("blob", data)
            else:
                need(item.isfile() and bool(item.mode & 0o111) == (mode == "100755"), "Source file mode differs")
                sha = hashlib.sha1(b"blob " + str(item.size).encode() + b"\0")
                source = archive.extractfile(item)
                while chunk := source.read(64 * 1024):
                    sha.update(chunk)
                actual = sha.hexdigest()
            need(actual == digest, "Corresponding source blob differs")
    need(seen == entries.keys(), "Incomplete corresponding source Git archive")


def verify_source_bundle(folder):
    manifest = json.loads((folder / "corresponding-source.json").read_text())
    lock = json.loads(LOCK.read_text())
    need(manifest["revision"] == lock["revision"] and manifest["tree"] == lock["tree"]
         and manifest["patches"] == patch_pins(), "Source identity differs")
    expected = manifest["files"]
    required = {"upstream/openjfx.tar", "upstream/source-tree.tsv", "upstream/commit.raw", "upstream/tag.raw", "BUILD-INSTALL.md", "tests/dependency/javafx-http2-cancellation/source-sdk-lock.json"}
    required.update("tests/dependency/javafx-http2-cancellation/" + name for name in PATCHES)
    required.update(("tests/dependency/javafx-http2-cancellation/build_linux_x64.sh", "tests/dependency/javafx-http2-cancellation/verify_source_sdk.py"))
    need(required <= expected.keys(), "Incomplete corresponding source package")
    tool_prefix = "tests/dependency/javafx-http2-cancellation/"
    for name in (*PATCHES, "build_linux_x64.sh", "verify_source_sdk.py"):
        need(expected.get(tool_prefix + name) == sha256(HERE / name), "Corresponding source build input differs")
    need(expected.get(tool_prefix + "source-sdk-lock.json") == sha256(LOCK), "Corresponding source lock differs")
    for row in lock["materials"]:
        if row["file"].startswith(("v9.", "v11.", "v12.", "ffmpeg-", "icu4c-77_1-src")):
            need(expected.get("materials/" + row["file"]) == row["sha256"], "Missing or changed external corresponding source")
    seen = set()
    with tarfile.open(folder / "corresponding-source.tar.gz", "r:gz") as archive:
        for item in archive:
            need(item.isfile() and item.name not in seen, "Duplicate or non-file source archive entry")
            seen.add(item.name)
            if item.name == "corresponding-source.json":
                need(archive.extractfile(item).read() == (folder / item.name).read_bytes(), "Source manifests differ")
            else:
                need(item.name in expected and hashlib.file_digest(archive.extractfile(item), "sha256").hexdigest()
                     == expected[item.name], "Source archive SHA-256 mismatch")
    need(seen == expected.keys() | {"corresponding-source.json"}, "Incomplete source archive")
    with tarfile.open(folder / "corresponding-source.tar.gz", "r:gz") as archive:
        rows = archive.extractfile("upstream/source-tree.tsv").read()
        commit = archive.extractfile("upstream/commit.raw").read()
        tag = archive.extractfile("upstream/tag.raw").read()
        need(git_object("commit", commit) == lock["revision"] and commit.startswith(("tree " + lock["tree"] + "\n").encode()), "Source commit differs")
        need(git_object("tag", tag) == lock["tag_object"] and tag.startswith(("object " + lock["revision"] + "\n").encode()), "Source tag differs")
        verify_upstream_tar(archive.extractfile("upstream/openjfx.tar"), rows, lock["tree"])
    receipt = json.loads((folder / "source-artifact.json").read_text())
    need(receipt == {"name": "corresponding-source.tar.gz", "sha256": sha256(folder / "corresponding-source.tar.gz")},
         "Source artifact SHA-256 mismatch")
    return receipt


def sbom(expected, repository=None):
    components, dependencies = [], []
    root = f"pkg:maven/{fx.GROUP}/openjfx@{fx.VERSION}"
    for module in fx.CONSUMER_MODULES:
        for host in HOSTS:
            ref = f"pkg:maven/{fx.GROUP}/javafx-{module}@{fx.VERSION}?classifier={host}"
            components.append({"type": "library", "bom-ref": ref, "group": fx.GROUP, "name": "javafx-" + module,
                               "version": fx.VERSION, "purl": ref, "hashes": [{"alg": "SHA-256", "content": expected[fx.maven_path(module, f'-{host}.jar')]}],
                               "licenses": [{"expression": "GPL-2.0-only WITH Classpath-exception-2.0"}]})
            dependencies.append({"ref": ref, "dependsOn": ["native:" + row[0] for row in COMPONENTS if row[2] == module]})
    for name, version, module, notice, license_id, scope in COMPONENTS:
        component = {"type": "library", "bom-ref": "native:" + name, "name": name,
                     "properties": [{"name": "nativecmpkit:inventory-status", "value": scope},
                                    {"name": "nativecmpkit:advisory-review", "value": "pending platform reachability and current CVE triage; not a clean bill of health"}]}
        if version:
            component["version"] = version
        if name == "WebKit":
            component["licenses"] = [{"license": {"name": "Multiple licenses; complete pinned WebKit notice is authoritative"}}]
        elif license_id:
            component["licenses"] = [{"expression": license_id}]
        if notice:
            component["externalReferences"] = [{"type": "license", "url": f"https://github.com/openjdk/jfx21u/blob/{json.loads(LOCK.read_text())['revision']}/modules/javafx.{module}/src/main/legal/{notice}"}]
        components.append(component)
    if repository is not None:
        for module in fx.CONSUMER_MODULES:
            for host in HOSTS:
                owner = f"pkg:maven/{fx.GROUP}/javafx-{module}@{fx.VERSION}?classifier={host}"
                dependency = next(d for d in dependencies if d["ref"] == owner)
                with ZipFile(repository / fx.maven_path(module, f"-{host}.jar")) as archive:
                    need(len(archive.namelist()) == len(set(archive.namelist())), "Duplicate JAR entries")
                    for entry in archive.infolist():
                        if entry.filename.endswith((".so", ".dylib", ".dll")) or ".so." in entry.filename:
                            ref = f"native-binary:{host}:{module}:{entry.filename}"
                            with archive.open(entry) as stream:
                                digest = hashlib.file_digest(stream, "sha256").hexdigest()
                            components.append({"type": "file", "bom-ref": ref, "name": entry.filename,
                                "hashes": [{"alg": "SHA-256", "content": digest}],
                                "properties": [{"name": "nativecmpkit:classifier", "value": host}]})
                            dependency["dependsOn"].append(ref)
    return {"bomFormat": "CycloneDX", "specVersion": "1.5", "version": 1,
            "metadata": {"component": {"type": "framework", "bom-ref": root, "group": fx.GROUP, "name": "openjfx", "version": fx.VERSION}},
            "components": components, "dependencies": [{"ref": root, "dependsOn": [c["bom-ref"] for c in components if c["bom-ref"].startswith("pkg:")]}] + dependencies,
            "compositions": [{"aggregate": "incomplete", "assemblies": [root]}]}


def provenance(expected, source_artifact=None):
    lock = json.loads(LOCK.read_text())
    receipts = [{"classifier": host, "run": run, "attempt": 1, "job": job, "artifact": artifact,
                 "url": f"https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/{run}/artifacts/{artifact}",
                 "sha256": digest} for host, (run, job, artifact, digest) in RECEIPTS.items()]
    return {"_type": "https://in-toto.io/Statement/v1", "subject": [{"name": name, "digest": {"sha256": digest}} for name, digest in sorted(expected.items())],
            "predicateType": "https://slsa.dev/provenance/v1", "predicate": {
                "buildDefinition": {"buildType": "https://github.com/NativeCmpKit/NativeCmpKit/openjfx-receipt-assembly/v1",
                    "externalParameters": {"coordinates": fx.GROUP + ":javafx-*:" + fx.VERSION, "classifiers": list(HOSTS)},
                    "internalParameters": {"publication": "DEFERRED", "signed": False, "slsaLevel": "not claimed", "binaryReproducibility": "not established"},
                    "resolvedDependencies": [{"uri": lock["repository"], "digest": {"gitCommit": lock["revision"], "gitTree": lock["tree"]}},
                        {"uri": "source-sdk-lock.json", "digest": {"sha256": sha256(LOCK)}},
                        *[{"uri": name, "digest": {"sha256": digest}} for name, digest in patch_pins().items()],
                        *[{"uri": row["url"], "digest": {"sha256": row["sha256"]}} for row in lock["materials"]]]},
                "runDetails": {"builder": {"id": "https://github.com/NativeCmpKit/NativeCmpKit/private-distribution-packager"},
                    "metadata": {"invocationId": "receipt-assembly-not-a-build-attestation"}, "byproducts": []}},
            "nativecmpkitEvidence": {"historicalReceipts": receipts, "sourceArchive": source_artifact,
                "trust": "Unsigned assembly statement tying reviewed pins to historical receipts; does not authenticate the hosted builder"}}


def combine(repositories, output):
    need(len(repositories) == len(HOSTS) and not output.exists(), "Supply exactly five stages and a new output")
    expected = fx.all_pins()
    output.parent.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(prefix="javafx-combine-", dir=output.parent) as temp:
        root = Path(temp) / "repository"
        for host, repository in zip(HOSTS, repositories):
            fx.verify(repository, host)
            for name, digest in fx.pins(host).items():
                destination = root / name
                destination.parent.mkdir(parents=True, exist_ok=True)
                shutil.copyfile(fx.checked_file(repository, name, digest), destination)
        need(fx.verify(root, "linux") == expected, "Incomplete combined distribution")
        root.rename(output)


def bundle(repository, source_folder, receipts, output):
    need(not output.exists(), "Use a new bundle path")
    expected = fx.verify(repository, "linux")
    need(expected == fx.all_pins(), "All five classifiers are required")
    source_artifact = verify_source_bundle(source_folder)
    for host, (_, _, _, digest) in RECEIPTS.items():
        fx.checked_file(receipts, host + ".zip", digest)
    with TemporaryDirectory(prefix="javafx-distribution-", dir=output.parent) as temp:
        scratch = Path(temp)
        files = {"repository/" + name: repository / name for name in expected}
        for name in ("LICENSE-GPLv2-Classpath.txt", "ADDITIONAL_LICENSE_INFO", "ASSEMBLY_EXCEPTION", "NOTICE.md", "DISTRIBUTION.md", "fallback-sha256.tsv"):
            files[name] = HERE / name
        files.update({"source/" + p.name: p for p in source_folder.iterdir() if p.is_file()})
        files.update({"receipts/" + host + ".zip": receipts / (host + ".zip") for host in HOSTS})
        dump(scratch / "sbom.cdx.json", sbom(expected, repository))
        dump(scratch / "provenance.intoto.json", provenance(expected, source_artifact))
        for name in ("sbom.cdx.json", "provenance.intoto.json"):
            files[name] = scratch / name
        dump(scratch / "distribution-manifest.json", {"publication": "DEFERRED", "files": {name: sha256(path) for name, path in files.items()}})
        files["distribution-manifest.json"] = scratch / "distribution-manifest.json"
        archive_files(output, files)
        verify_bundle(output)


def verify_bundle(path):
    """Check the outer artifact without extracting paths supplied by an archive."""
    with tarfile.open(path, "r:gz") as archive:
        members = archive.getmembers()
        names = {m.name for m in members}
        need(len(names) == len(members) and all(m.isfile() and not Path(m.name).is_absolute()
             and ".." not in Path(m.name).parts for m in members), "Unsafe distribution entries")
        manifest = json.load(archive.extractfile("distribution-manifest.json"))
        need(manifest["publication"] == "DEFERRED", "Unexpected release status")
        expected = manifest["files"]
        need(names == expected.keys() | {"distribution-manifest.json"}, "Distribution manifest differs")
        pinned = {"repository/" + name: digest for name, digest in fx.all_pins().items()}
        need(all(expected.get(name) == digest for name, digest in pinned.items()), "Distribution artifact pin differs")
        required = {"source/corresponding-source.tar.gz", "source/corresponding-source.json", "source/source-artifact.json",
                    "sbom.cdx.json", "provenance.intoto.json", "LICENSE-GPLv2-Classpath.txt", "ADDITIONAL_LICENSE_INFO", "ASSEMBLY_EXCEPTION", "NOTICE.md"}
        need(required <= names, "Incomplete distribution")
        for host, (_, _, _, digest) in RECEIPTS.items():
            need(expected.get("receipts/" + host + ".zip") == digest, "Distribution receipt differs")
        for name, digest in expected.items():
            need(hashlib.file_digest(archive.extractfile(name), "sha256").hexdigest() == digest, "Distribution SHA-256 mismatch")
        # Reuse full source Git/blob verification in an owned temporary directory;
        # only fixed names are copied, no extraction of archive-supplied paths.
        with TemporaryDirectory(prefix="javafx-source-check-", dir=path.parent) as temp:
            source = Path(temp)
            for name in ("corresponding-source.tar.gz", "corresponding-source.json", "source-artifact.json"):
                with (source / name).open("wb") as output:
                    shutil.copyfileobj(archive.extractfile("source/" + name), output)
            verify_source_bundle(source)
    return len(expected)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="operation", required=True)
    source = sub.add_parser("source")
    source.add_argument("--source", type=Path, required=True)
    source.add_argument("--materials", type=Path, required=True)
    source.add_argument("--output", type=Path, required=True)
    merge = sub.add_parser("combine")
    merge.add_argument("--repositories", type=Path, nargs=5, required=True, metavar="REPO", help="linux linux-aarch64 mac mac-aarch64 win, in that order")
    merge.add_argument("--output", type=Path, required=True)
    package = sub.add_parser("bundle")
    for option in ("repository", "source-folder", "receipts", "output"):
        package.add_argument("--" + option, type=Path, required=True)
    check = sub.add_parser("verify-bundle")
    check.add_argument("--archive", type=Path, required=True)
    manifests = sub.add_parser("manifests", help="Pin-based inventory, not proof that binaries are present")
    manifests.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    if args.operation == "source":
        corresponding_source(args.source, args.materials, args.output)
    elif args.operation == "combine":
        combine([p.resolve() for p in args.repositories], args.output)
    elif args.operation == "bundle":
        bundle(args.repository.resolve(), args.source_folder, args.receipts.resolve(), args.output)
    elif args.operation == "verify-bundle":
        print(f"Verified {verify_bundle(args.archive)} distribution members")
    else:
        args.output.mkdir(parents=True, exist_ok=True)
        dump(args.output / "sbom.cdx.json", sbom(fx.all_pins()))
        dump(args.output / "provenance.intoto.json", provenance(fx.all_pins()))


if __name__ == "__main__":
    main()
