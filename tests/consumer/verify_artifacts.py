#!/usr/bin/env python3
"""Inspect staged Maven artifacts, not producer classes/build-directory substitutes.

Pure standard-library, read-only (apart from the requested JSON receipt). No network,
publication, ZIP extraction or Gradle execution. A successful result certifies these
static checks ONLY, never native GUI/device behavior, ABI compatibility or release readiness.
"""
from __future__ import annotations

import argparse
from collections import Counter
from datetime import datetime, timezone
import hashlib
import importlib.util
from io import BytesIO
import json
from pathlib import Path, PurePosixPath
import re
import stat
import struct
import sys
import tomllib
from typing import Any
from urllib.parse import unquote, urlsplit
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[2]
GROUP = "io.github.nativecmpkit"
UPSTREAM_GROUP = "com.mohamedrejeb.calf"
SUPERSEDED_PREVIEW_GROUP = "io.github.apdelrahman1911.kira"
SUPERSEDED_GROUPS = (UPSTREAM_GROUP, SUPERSEDED_PREVIEW_GROUP)
DESTINATION = "https://github.com/NativeCmpKit/NativeCmpKit"
TARGET_SUFFIXES = {
    "metadata": "", "android": "-android", "desktop": "-desktop", "js": "-js",
    "wasmJs": "-wasm-js", "iosArm64": "-iosarm64", "iosSimulatorArm64": "-iossimulatorarm64",
}
NATIVE_PLATFORMS = ("linux-x64", "linux-arm64", "macos-x64", "macos-arm64", "windows-x64")
NATIVE_MODULES = {"nativecmpkit-file-picker": "nativecmpkit-file-picker", "nativecmpkit-share": "nativecmpkit-share"}
NATIVE_NAMES = {"nativecmpkit-file-picker": "nativecmpkit_filepicker_native", "nativecmpkit-share": "nativecmpkit_share_native"}
NOTICE_PREFIX = "META-INF/nativecmpkit/"
# The inherited source adaptations covered by NAV-018. Paths are explicit source-set
# entries, not a basename scan or producer-controlled list. Metadata source archives
# include all inherited source sets; non-Apple target archives do not include iosMain.
DERIVED_APACHE_SOURCE_PATHS = {
    "nativecmpkit-navigation": {
        "commonMain/io.github.apdelrahman1911.nativecmpkit/navigation/" + name + ".kt":
            "nativecmpkit-navigation/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/navigation/" + name + ".kt"
        for name in ("NavArgument", "AdaptiveNavType", "AdaptiveBaseBundle", "AdaptiveBundle")
    },
    "nativecmpkit-ui": {
        "commonMain/io/github/apdelrahman1911/nativecmpkit/ui/slider/CupertinoSlider.kt":
            "nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/slider/CupertinoSlider.kt",
        **{"iosMain/io/github/apdelrahman1911/nativecmpkit/ui/" + relative:
            "nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/" + relative
            for relative in ("button/LiquidGlassButton.kt", "slider/LiquidGlassSlider.kt",
                "utils/DragGestureInspector.kt", "utils/DampedDragAnimation.kt", "utils/InteractiveHighlight.kt")},
    },
}
DERIVED_APACHE_ALL_SOURCE_TARGETS = {"metadata", "iosArm64", "iosSimulatorArm64"}
CUPERTINO_RESOURCE_PREFIX = "composeResources/io.github.apdelrahman1911.nativecmpkit.nativecmpkit_cupertino_icons.generated.resources/"
CUPERTINO_FONT_SHA256 = "67c44fe9183b002e79dde7f6977e2988661c9a3e4a3c5fce968787efdbed823c"
CUPERTINO_MIT_SHA256 = "310d6ab6483280280c9db122bded0a63c09558bc5743720f61dbcbb494db370a"
MAX_METADATA = 8 * 1024 * 1024
MAX_ARCHIVE_ENTRIES = 100_000
MAX_ARCHIVE_TOTAL = 1024 * 1024 * 1024
MAX_ARCHIVE_ENTRY = 256 * 1024 * 1024
SAFE_VERSION = re.compile(r"[0-9]+\.[0-9]+\.[0-9]+(?:-[A-Za-z0-9]+(?:[.-][A-Za-z0-9]+)*)?\Z")
CRATE_NAME = re.compile(r"[A-Za-z0-9_-]+\Z")
CRATE_VERSION = re.compile(r"[0-9]+\.[0-9]+\.[0-9]+(?:-[A-Za-z0-9.-]+)?(?:\+[A-Za-z0-9.-]+)?\Z")
CHECKSUM = re.compile(r"[0-9a-f]{64}\Z")
GIT_REVISION = re.compile(r"[0-9a-f]{40}\Z")
NATIVE_CRATE_NAMES = {"nativecmpkit-file-picker": "nativecmpkit-filepicker-native", "nativecmpkit-share": "nativecmpkit-share-native"}
NATIVE_METADATA_SCOPE = "Conservative unfiltered locked Cargo union; no compile or license certification"
NATIVE_LICENSE_NAME = re.compile(r"(?:LICEN[CS]E|COPYING|NOTICE|COPYRIGHT|UNLICENSE)(?:[._ -].*)?\Z", re.I)
SOURCE_EXTENSIONS = {".rs", ".kt", ".kts", ".java", ".c", ".cc", ".cpp", ".h", ".hh", ".hpp",
                     ".m", ".mm", ".go", ".js", ".ts", ".jsx", ".tsx", ".py", ".rb", ".swift",
                     ".cs", ".php", ".sh", ".bat", ".ps1"}


class InvalidArtifact(ValueError):
    pass


def sha256(path: Path) -> str:
    result = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            result.update(block)
    return result.hexdigest()


def unique_pairs(pairs: list[tuple[str, Any]]) -> dict[str, Any]:
    result = {}
    for key, value in pairs:
        if key in result:
            raise InvalidArtifact(f"Duplicate JSON key: {key}")
        result[key] = value
    return result


def load_json_bytes(data: bytes) -> Any:
    if len(data) > MAX_METADATA:
        raise InvalidArtifact("JSON metadata exceeds size limit")
    try:
        return json.loads(data, object_pairs_hook=unique_pairs)
    except (ValueError, UnicodeDecodeError) as exc:
        raise InvalidArtifact(f"Invalid JSON: {exc}") from exc


def cupertino_font_resources(archive: zipfile.ZipFile, names: set[str],
                            expected_provenance: bytes, required_font: str | None = None) -> list[dict]:
    """Read actual font-bearing distributions without extracting or changing them.

    Compiler KLIBs use companion notices; copied Compose font bundles must also
    carry their own verbatim MIT permission/copyright and reviewed provenance.
    """
    fonts = sorted(name for name in names if name.endswith("/sf_symbols.ttf"))
    if required_font is not None and fonts != [required_font]:
        raise InvalidArtifact("Exactly the retained generated-resource font path must be packaged")
    records = []
    for font in fonts:
        if not font.endswith("/font/sf_symbols.ttf"):
            raise InvalidArtifact("Unexpected Cupertino font resource layout")
        prefix = font.removesuffix("font/sf_symbols.ttf")
        license_path = prefix + "files/nativecmpkit/cupertino-icons-MIT.txt"
        provenance_path = prefix + "files/nativecmpkit/cupertino-icons-provenance.json"
        if license_path not in names or provenance_path not in names:
            raise InvalidArtifact("The distributed font must carry its complete MIT notice and provenance")
        data = {name: archive.read(name) for name in (font, license_path, provenance_path)}
        if hashlib.sha256(data[font]).hexdigest() != CUPERTINO_FONT_SHA256:
            raise InvalidArtifact("Cupertino font differs from its pinned Flutter source")
        if hashlib.sha256(data[license_path]).hexdigest() != CUPERTINO_MIT_SHA256:
            raise InvalidArtifact("Cupertino MIT copyright/permission text is missing, modified or truncated")
        if data[provenance_path] != expected_provenance:
            raise InvalidArtifact("Distributed font provenance differs from the canonical reviewed record")
        records.append({
            "font": font, "license": license_path, "provenance": provenance_path,
            "font_sha256": CUPERTINO_FONT_SHA256, "license_sha256": CUPERTINO_MIT_SHA256,
            "provenance_sha256": hashlib.sha256(expected_provenance).hexdigest(),
        })
    return records


def relative_notice_path(value: Any) -> str:
    if not isinstance(value, str) or not value or value.startswith("/") or any(c in value for c in ("\\", ":", "\x00")):
        raise InvalidArtifact("Notice path must be a canonical relative path")
    path = PurePosixPath(value)
    if ".." in path.parts or path.as_posix() != value or not path.parts:
        raise InvalidArtifact("Notice path must be a canonical relative path")
    return value


def autodiscovered_license_path(value: str) -> bool:
    path = PurePosixPath(value)
    # E.g. objc2-foundation/src/copying.rs implements object copying; it is NOT
    # permission text. An explicitly declared license_file is handled separately.
    return bool(NATIVE_LICENSE_NAME.fullmatch(path.name)) and path.suffix.lower() not in SOURCE_EXTENSIONS


def validate_native_metadata(data: Any, module: str) -> dict[str, dict[str, Any]]:
    """Refuse raw Cargo/machine metadata before copying it into distributable notices.

    This validates the build helper's *sanitized* schema, not registry authenticity
    or SPDX obligations. Do not accept unknown fields and accidentally redistribute
    manifest paths, source URLs, environment fields or arbitrary tool output.
    """
    keys = {"schema_version", "module", "target_filter", "scope", "cargo_toml_sha256",
            "cargo_lock_sha256", "packages", "resolve"}
    if not isinstance(data, dict) or set(data) != keys or module not in NATIVE_CRATE_NAMES:
        raise InvalidArtifact("Expected exact sanitized native metadata schema")
    if type(data["schema_version"]) is not int or data["schema_version"] != 1 or data["module"] != module:
        raise InvalidArtifact("Unsupported native metadata module/schema")
    if data["target_filter"] is not None or data["scope"] != NATIVE_METADATA_SCOPE:
        raise InvalidArtifact("Expected explicitly unfiltered sanitized locked target union")
    if any(not isinstance(data[key], str) or not CHECKSUM.fullmatch(data[key])
           for key in ("cargo_toml_sha256", "cargo_lock_sha256")):
        raise InvalidArtifact("Missing exact locked input hashes")
    packages, nodes = data["packages"], data["resolve"]
    if not isinstance(packages, list) or not 1 <= len(packages) <= 10_000 or not isinstance(nodes, list):
        raise InvalidArtifact("Expected bounded sanitized package/resolve records")
    result, local_roots = {}, 0
    package_keys = {"id", "name", "version", "source_kind", "checksum", "license", "license_file"}
    for package in packages:
        if not isinstance(package, dict) or set(package) != package_keys:
            raise InvalidArtifact("Unexpected package metadata fields")
        name, version = package["name"], package["version"]
        if not isinstance(name, str) or not CRATE_NAME.fullmatch(name) or not isinstance(version, str) or not CRATE_VERSION.fullmatch(version):
            raise InvalidArtifact("Invalid sanitized package identity")
        identity = name + "@" + version
        if package["id"] != identity or identity in result:
            raise InvalidArtifact("Duplicate or ambiguous sanitized package identity")
        if package["source_kind"] == "local-root":
            local_roots += 1
            if name != NATIVE_CRATE_NAMES[module] or package["checksum"] is not None:
                raise InvalidArtifact("Unexpected native path/local dependency")
        elif package["source_kind"] == "crates.io":
            if not isinstance(package["checksum"], str) or not CHECKSUM.fullmatch(package["checksum"]):
                raise InvalidArtifact("Registry package lacks locked checksum")
        else:
            raise InvalidArtifact("Unreviewed dependency source kind")
        license_expression = package["license"]
        if license_expression is not None and (not isinstance(license_expression, str)
                or len(license_expression) > 1024 or any(c in license_expression for c in ("\x00", "\n", "\r"))):
            raise InvalidArtifact("Invalid declared license expression")
        if package["license_file"] is not None:
            relative_notice_path(package["license_file"])
        result[identity] = package
    if local_roots != 1:
        raise InvalidArtifact("Exactly the owning native crate must be the local root")
    node_ids = set()
    for node in nodes:
        if not isinstance(node, dict) or set(node) != {"id", "dependencies"}:
            raise InvalidArtifact("Unexpected sanitized dependency graph fields")
        identity, dependencies = node["id"], node["dependencies"]
        if not isinstance(identity, str) or identity not in result or identity in node_ids:
            raise InvalidArtifact("Unknown/duplicate sanitized dependency node")
        if (not isinstance(dependencies, list) or any(not isinstance(dep, str) or dep not in result for dep in dependencies)
                or len(set(dependencies)) != len(dependencies)):
            raise InvalidArtifact("Invalid/unresolved sanitized dependency edge")
        node_ids.add(identity)
    if node_ids != set(result):
        raise InvalidArtifact("Incomplete sanitized dependency node inventory")
    return result


def load_xml(data: bytes) -> ET.Element:
    if len(data) > MAX_METADATA:
        raise InvalidArtifact("XML metadata exceeds size limit")
    # Accept UTF-8 only: encoded declarations must not bypass the DTD/entity rejection.
    try:
        text = data.decode("utf-8-sig")
    except UnicodeDecodeError as exc:
        raise InvalidArtifact("Only UTF-8 XML metadata is accepted") from exc
    if "\x00" in text or re.search(r"<!\s*(?:DOCTYPE|ENTITY)\b", text, re.I):
        raise InvalidArtifact("DTD/entity declarations are forbidden")
    try:
        return ET.fromstring(text)
    except ET.ParseError as exc:
        raise InvalidArtifact(f"Invalid XML: {exc}") from exc


def local_file(repository: Path, base: Path, url: str) -> Path:
    """Allow Maven's ../ sibling URLs, but never remote URLs, credentials or escapes."""
    if not isinstance(url, str) or not url or "\\" in url:
        raise InvalidArtifact("Invalid local artifact URL")
    parsed = urlsplit(url)
    if parsed.scheme or parsed.netloc or parsed.query or parsed.fragment:
        raise InvalidArtifact("Non-local or parameterized artifact URL")
    decoded = unquote(parsed.path)
    if decoded.startswith("/") or "\x00" in decoded or "\\" in decoded or ":" in decoded:
        raise InvalidArtifact("Absolute/invalid artifact URL")
    # Do not allow a second decoder to reinterpret an encoded escape differently.
    if re.search(r"%[0-9a-fA-F]{2}", decoded):
        raise InvalidArtifact("Multiply encoded artifact URL")
    candidate = base / decoded
    resolved = candidate.resolve()
    try:
        resolved.relative_to(repository.resolve())
    except ValueError as exc:
        raise InvalidArtifact("Artifact URL escapes candidate repository") from exc
    # Reject symlinks even if they currently point inside the repository.
    current = candidate
    while current != current.parent and current != repository:
        if current.is_symlink():
            raise InvalidArtifact("Symlinked artifact path")
        current = current.parent
    if not resolved.is_file():
        raise InvalidArtifact("Referenced artifact does not exist")
    return resolved


def archive_names(archive: zipfile.ZipFile) -> set[str]:
    infos = archive.infolist()
    if len(infos) > MAX_ARCHIVE_ENTRIES:
        raise InvalidArtifact("Archive entry limit exceeded")
    if sum(entry.file_size for entry in infos) > MAX_ARCHIVE_TOTAL:
        raise InvalidArtifact("Archive uncompressed size limit exceeded")
    names = set()
    for entry in infos:
        name = entry.filename
        parts = PurePosixPath(name).parts
        if not name or name.startswith("/") or "\\" in name or ":" in name or "\x00" in name or ".." in parts:
            raise InvalidArtifact("Unsafe archive entry path")
        if name in names:
            raise InvalidArtifact("Duplicate archive entry path")
        names.add(name)
        if entry.file_size > MAX_ARCHIVE_ENTRY:
            raise InvalidArtifact("Archive entry size limit exceeded")
        if stat.S_ISLNK(entry.external_attr >> 16):
            raise InvalidArtifact("Symlink archive entry")
    return names


def legacy_archive_entries(archive: zipfile.ZipFile, names: set[str]) -> list[str]:
    legacy_spellings = tuple(group.replace(".", separator)
                             for group in SUPERSEDED_GROUPS
                             for separator in (".", "/", "_"))
    legacy_bytes = tuple(spelling.encode(encoding) for spelling in legacy_spellings
                         for encoding in ("utf-8", "utf-16-le"))
    compiled_metadata_suffixes = (".class", ".kotlin_module", ".kotlin_metadata", ".kotlin_builtins",
                                  ".knm", ".knt", ".knf", ".knd")
    entries = []
    for name in sorted(names):
        if any(spelling in name for spelling in legacy_spellings):
            entries.append(name)
        elif (name.endswith(compiled_metadata_suffixes) or name == "AndroidManifest.xml" or
              name.endswith(("/manifest", "/linkdata/module"))):
            data = archive.read(name)
            if any(marker in data for marker in legacy_bytes):
                entries.append(name)
    return entries


def native_filename(module: str, platform: str) -> str:
    name = NATIVE_NAMES[module]
    if platform.startswith("windows-"):
        return name + ".dll"
    return "lib" + name + (".dylib" if platform.startswith("macos-") else ".so")


def binary_platform(data: bytes, platform: str) -> bool:
    """Verify thin object header OS/CPU, not ABI/glibc/SDK compatibility or authenticity."""
    if platform.startswith("linux-"):
        if len(data) < 20 or data[:4] != b"\x7fELF" or data[4] != 2 or data[5] not in (1, 2):
            return False
        machine = struct.unpack_from("<H" if data[5] == 1 else ">H", data, 18)[0]
        return machine == (183 if platform.endswith("arm64") else 62)
    if platform.startswith("macos-"):
        if len(data) < 8 or data[:4] not in (b"\xcf\xfa\xed\xfe", b"\xfe\xed\xfa\xcf"):
            return False
        machine = struct.unpack_from("<I" if data[:4] == b"\xcf\xfa\xed\xfe" else ">I", data, 4)[0]
        return machine == (0x0100000C if platform.endswith("arm64") else 0x01000007)
    if platform.startswith("windows-"):
        if len(data) < 64 or data[:2] != b"MZ":
            return False
        offset = struct.unpack_from("<I", data, 0x3C)[0]
        if offset + 6 > len(data) or data[offset:offset + 4] != b"PE\0\0":
            return False
        machine = struct.unpack_from("<H", data, offset + 4)[0]
        return machine == (0xAA64 if platform.endswith("arm64") else 0x8664)
    return False


def source_digest(files: dict[str, str]) -> str:
    return hashlib.sha256("".join(f"{files[path]}  {path}\n" for path in sorted(files)).encode()).hexdigest()


class ArtifactVerifier:
    def __init__(self, source_root: Path, repository: Path, version: str,
                 modules: list[str] | None = None, targets: list[str] | None = None,
                 native_platforms: list[str] | None = None, *,
                 expected_native_revision: str | None = None,
                 allow_dirty_native_diagnostic: bool = False):
        self.root = source_root.resolve()
        self.repository = repository.resolve()
        if not self.repository.is_dir():
            raise InvalidArtifact("Candidate Maven repository is not a directory")
        if not SAFE_VERSION.fullmatch(version) or version.endswith("-SNAPSHOT"):
            raise InvalidArtifact("Use an exact non-SNAPSHOT local candidate version; timestamped snapshot repos are not this release gate")
        self.version = version
        identity = load_json_bytes((self.root / "docs/migration/current-identity.json").read_bytes())
        self.all_modules = sorted(item["new_artifact"] for item in identity["modules"])
        if len(set(self.all_modules)) != len(self.all_modules):
            raise InvalidArtifact("Duplicate identity artifact")
        self.modules = sorted(set(modules or self.all_modules))
        self.targets = list(dict.fromkeys(["metadata", *(targets or TARGET_SUFFIXES)]))
        self.native_platforms = list(dict.fromkeys(native_platforms or NATIVE_PLATFORMS))
        if not set(self.modules).issubset(self.all_modules):
            raise InvalidArtifact("Unknown selected module")
        if not set(self.targets).issubset(TARGET_SUFFIXES):
            raise InvalidArtifact("Unknown selected target")
        if not set(self.native_platforms).issubset(NATIVE_PLATFORMS):
            raise InvalidArtifact("Unsupported selected native platform")
        if expected_native_revision is not None and (
                not isinstance(expected_native_revision, str) or not GIT_REVISION.fullmatch(expected_native_revision)):
            raise InvalidArtifact("Expected native producer revision must be a full Git commit SHA")
        if type(allow_dirty_native_diagnostic) is not bool:
            raise InvalidArtifact("Dirty native diagnostic selection must be an explicit boolean")
        if allow_dirty_native_diagnostic and set(self.native_platforms) == set(NATIVE_PLATFORMS):
            raise InvalidArtifact("Dirty native diagnostics require an explicit partial native-platform scope")
        if "desktop" in self.targets and set(self.modules).intersection(NATIVE_MODULES) and expected_native_revision is None:
            raise InvalidArtifact("Native desktop inspection requires an independently supplied expected producer revision")
        self.expected_native_revision = expected_native_revision
        self.allow_dirty_native_diagnostic = allow_dirty_native_diagnostic
        self.expected_coordinates = {
            module + TARGET_SUFFIXES[target]
            for module in self.modules for target in self.targets
        }
        self.all_coordinates = {
            module + suffix for module in self.all_modules for suffix in TARGET_SUFFIXES.values()
        }
        self.checks: list[dict[str, Any]] = []
        self.files: dict[str, dict[str, Any]] = {}
        self.native_receipts: list[dict[str, Any]] = []
        self.class_owners: dict[str, set[str]] = {}
        self.checked_archives: set[str] = set()
        self.expected_notices = {
            name: (self.root / name).read_bytes()
            for name in ("LICENSE", "NOTICE", "THIRD_PARTY_NOTICES.md")
        }
        for path in sorted((self.root / "licenses").rglob("*")):
            if path.is_file():
                relative = path.relative_to(self.root).as_posix()
                # Historical research/correspondence JSON archives stay in Git; never bloat published JARs.
                if relative.startswith("licenses/native-dependency-supplements/"):
                    continue
                self.expected_notices[relative] = path.read_bytes()
        # Snapshot owning source bytes once with notices, not once per archive.
        self.expected_derived_apache_sources = {
            module: {entry: (self.root / source).read_bytes() for entry, source
                in DERIVED_APACHE_SOURCE_PATHS[module].items()}
            for module in self.modules if module in DERIVED_APACHE_SOURCE_PATHS
        }

    def check(self, name: str, passed: bool, detail: str) -> bool:
        self.checks.append({"name": name, "passed": bool(passed), "detail": detail})
        return bool(passed)

    def record(self, path: Path) -> None:
        relative = path.relative_to(self.repository).as_posix()
        self.files[relative] = {"path": relative, "bytes": path.stat().st_size, "sha256": sha256(path)}

    def file(self, directory: Path, name: str, label: str) -> Path | None:
        try:
            path = local_file(self.repository, directory, name)
            self.record(path)
            return path
        except InvalidArtifact as exc:
            self.check(label, False, str(exc))
            return None

    def dependency(self, group: str | None, artifact: str | None, version: str | None, label: str) -> None:
        self.check(label + ":upstream-independent", group not in SUPERSEDED_GROUPS,
                   "No dependency on artifacts using a superseded publication identity")
        if group == GROUP:
            self.check(label + ":candidate-identity", artifact in self.all_coordinates and version == self.version,
                       "Internal dependency uses a known independently named artifact and exact candidate version")

    def pom(self, path: Path, coordinate: str) -> None:
        try:
            root = load_xml(path.read_bytes())
            ns = {"m": "http://maven.apache.org/POM/4.0.0"}
            value = lambda field: root.findtext("m:" + field, namespaces=ns)
            self.check(coordinate + ":pom-identity", (value("groupId"), value("artifactId"), value("version")) == (GROUP, coordinate, self.version),
                       "POM group/artifact/version exactly match candidate coordinate")
            # Target POMs use their library root's display name, not a changed
            # Maven artifact ID or retained Gradle project/resource filename.
            roots = [module for module in self.all_modules
                     if coordinate in {module + suffix for suffix in TARGET_SUFFIXES.values()}]
            expected_name = "NativeCmpKit - " + roots[0].removeprefix("nativecmpkit-") if len(roots) == 1 else None
            self.check(coordinate + ":pom-display-name", expected_name is not None and value("name") == expected_name,
                       "Current NativeCmpKit display name and exact owning module; lowercase coordinates remain stable")
            self.check(coordinate + ":pom-license", root.findtext("m:licenses/m:license/m:name", namespaces=ns) == "Apache-2.0", "Apache-2.0 POM declaration")
            self.check(coordinate + ":pom-url", value("url") == DESTINATION, "Independent project URL")
            self.check(coordinate + ":pom-scm", root.findtext("m:scm/m:url", namespaces=ns) == DESTINATION, "Independent SCM URL")
            self.check(coordinate + ":pom-issues", root.findtext("m:issueManagement/m:url", namespaces=ns) == DESTINATION + "/issues",
                       "Current project issue tracker")
            developers = {node.text for node in root.findall("m:developers/m:developer/m:id", ns)}
            self.check(coordinate + ":pom-attribution", {"Apdelrahman1911", "MohamedRejeb"}.issubset(developers), "Maintainer and upstream author attribution")
            for index, dependency in enumerate(root.findall("m:dependencies/m:dependency", ns)):
                group, artifact, version = (dependency.findtext("m:" + key, namespaces=ns) for key in ("groupId", "artifactId", "version"))
                self.dependency(group, artifact, version, f"{coordinate}:pom-dependency-{index}")
                if group == "org.openjfx":
                    classifier = dependency.findtext("m:classifier", namespaces=ns)
                    self.check(f"{coordinate}:pom-javafx-host-neutral-{index}", classifier is None,
                               "No publisher-selected JavaFX classifier in generic published POM")
        except InvalidArtifact as exc:
            self.check(coordinate + ":pom-parse", False, str(exc))

    def notices(self, archive: zipfile.ZipFile, names: set[str], label: str, prefix: str = NOTICE_PREFIX) -> None:
        for name, data in self.expected_notices.items():
            entry = prefix + name
            self.check(label + ":notice:" + name, entry in names and archive.read(entry) == data,
                       "Complete source notice bytes accompany this coordinate")

    def derived_apache_sources(self, archive: zipfile.ZipFile, names: set[str],
                               module: str, target: str, label: str) -> None:
        """Require exact applicable inherited source bytes, including retained headers.

        This is static source-distribution retention, not authorship reconstruction,
        compiler/API compatibility, native dependency clearance or release approval.
        """
        for entry, data in self.expected_derived_apache_sources[module].items():
            if entry.startswith("iosMain/") and target not in DERIVED_APACHE_ALL_SOURCE_TARGETS:
                continue
            self.check(label + ":derived-apache-source:" + entry,
                       entry in names and archive.read(entry) == data,
                       "Exact source/header bytes retained for this publication's inherited source sets")

    def native(self, archive: zipfile.ZipFile, names: set[str], module: str, platform: str, label: str) -> None:
        filename = native_filename(module, platform)
        payload_path = f"native/{platform}/{filename}"
        manifest_path = f"META-INF/nativecmpkit/native/{module}/{platform}.json"
        if not self.check(label + ":native-present:" + platform, payload_path in names and manifest_path in names,
                          "Exact module native payload and per-platform provenance manifest present"):
            return
        try:
            payload = archive.read(payload_path)
            manifest = load_json_bytes(archive.read(manifest_path))
            self.check(label + ":native-machine:" + platform, binary_platform(payload, platform), "Thin native object OS/CPU header matches slot")
            self.check(label + ":native-manifest-identity:" + platform,
                       type(manifest.get("schemaVersion")) is int and manifest.get("schemaVersion") == 1
                       and manifest.get("module") == module and manifest.get("platform") == platform
                       and type(manifest.get("abiVersion")) is int and manifest.get("abiVersion") == 1
                       and manifest.get("filename") == filename and manifest.get("libraryVersion") == self.version,
                       "Manifest format/module/platform/JNI ABI/filename match expected contract")
            self.check(label + ":native-bytes:" + platform,
                       manifest.get("sha256") == hashlib.sha256(payload).hexdigest()
                       and type(manifest.get("size")) is int and manifest.get("size") == len(payload),
                       "Native payload SHA256 and size equal manifest")
            files = manifest.get("sourceFiles")
            valid_source_map = isinstance(files, dict) and bool(files) and all(isinstance(k, str) and isinstance(v, str) and re.fullmatch("[0-9a-f]{64}", v) for k, v in files.items())
            if self.check(label + ":native-source-map:" + platform, valid_source_map, "Native source inventory is nonempty and hash-addressed"):
                self.check(label + ":native-source-digest:" + platform, manifest.get("sourceSha256") == source_digest(files), "Deterministic source inventory digest matches")
                # Import the repository's pure stdlib inventory oracle; never code from the package.
                contract_path = self.root / "scripts/native/artifacts.py"
                if contract_path.is_file():
                    spec = importlib.util.spec_from_file_location("nativecmpkit_native_artifact_contract", contract_path)
                    contract = importlib.util.module_from_spec(spec)
                    sys.modules[spec.name] = contract
                    spec.loader.exec_module(contract)
                    expected = contract.expected_source_files(self.root, module)
                    self.check(label + ":native-source-complete:" + platform, files == expected,
                               "Native source inventory equals the complete current contract, not a selected subset")
                    props = contract.SUPPORTED_PLATFORMS[platform]
                    rust_target = props.get("rustTarget", props.get("target")) if isinstance(props, dict) else None
                    if rust_target:
                        self.check(label + ":native-rust-target:" + platform, manifest.get("rustTarget") == rust_target, "Rust target matches platform")
                    pinned = contract.toolchain(self.root)
                    self.check(label + ":native-toolchain:" + platform,
                               manifest.get("rustToolchain") == pinned
                               and str(manifest.get("rustcVersion", "")).startswith(f"rustc {pinned} ")
                               and str(manifest.get("cargoVersion", "")).startswith(f"cargo {pinned} ")
                               and manifest.get("crateVersion") == contract.crate_version(self.root, module),
                               "Actual compiler/Cargo/crate versions match independently configured source contract")
                else:
                    self.check(label + ":native-source-complete:" + platform, False, "Native source completeness oracle missing")
            self.check(label + ":native-release-profile:" + platform, manifest.get("cargoProfile") == "release" and manifest.get("rustFlags") == [], "Unmodified release profile payload")
            self.check(label + ":native-revision:" + platform,
                       isinstance(manifest.get("sourceRevision"), str)
                       and bool(GIT_REVISION.fullmatch(manifest["sourceRevision"]))
                       and self.expected_native_revision is not None
                       and manifest["sourceRevision"] == self.expected_native_revision,
                       "Native revision equals the independently supplied producer revision; not builder attestation")
            self.check(label + ":native-dirty-flag:" + platform, isinstance(manifest.get("sourceTreeDirty"), bool), "Source dirtiness explicitly recorded")
            self.check(label + ":native-clean-producer:" + platform,
                       manifest.get("sourceTreeDirty") is False
                       or (self.allow_dirty_native_diagnostic and manifest.get("sourceTreeDirty") is True),
                       "Clean producer required unless this is an explicitly partial dirty-native diagnostic")
            self.native_receipts.append({"module": module, "platform": platform, "sourceRevision": manifest.get("sourceRevision"),
                                         "sourceTreeDirty": manifest.get("sourceTreeDirty"), "sha256": manifest.get("sha256"),
                                         "expectedSourceRevision": self.expected_native_revision,
                                         "dirtyDiagnosticAllowed": self.allow_dirty_native_diagnostic})
        except (ValueError, AttributeError, KeyError, TypeError, OSError, ImportError) as exc:
            self.check(label + ":native-manifest-parse:" + platform, False, str(exc))

    def native_notices(self, archive: zipfile.ZipFile, names: set[str], module: str, label: str) -> None:
        prefix = f"META-INF/nativecmpkit/native-dependencies/{module}/"
        report_path, metadata_path = prefix + "licenses-report.json", prefix + "metadata.json"
        if not self.check(label + ":native-license-report", report_path in names and metadata_path in names,
                          "Owning native module includes exact dependency notice report and sanitized locked metadata"):
            return
        try:
            report = load_json_bytes(archive.read(report_path))
            metadata_bytes = archive.read(metadata_path)
            metadata = load_json_bytes(metadata_bytes)
            sanitized_packages = validate_native_metadata(metadata, module)
            if not isinstance(report, dict) or type(report.get("schema_version")) is not int:
                raise InvalidArtifact("Expected a native dependency notice report")
            self.check(label + ":native-license-metadata-hash", report.get("metadata_sha256") == hashlib.sha256(metadata_bytes).hexdigest(),
                       "Dependency notice report binds the accompanying sanitized metadata")
            self.check(label + ":native-license-collection-complete",
                       report.get("schema_version") == 1 and report.get("module") == module
                       and report.get("complete_material_collection") is True and report.get("gaps") == [],
                       "No missing dependency license material; legal clearance still requires separate review")
            self.check(label + ":native-license-metadata-scope", metadata.get("module") == module and metadata.get("target_filter", "absent") is None,
                       "Conservative unfiltered locked native graph, not only publisher host dependencies")
            manifest = self.root / module / "native/Cargo.toml"
            lockfile = self.root / module / "native/Cargo.lock"
            self.check(label + ":native-license-inputs",
                       manifest.is_file() and lockfile.is_file()
                       and report.get("cargo_toml_sha256") == metadata.get("cargo_toml_sha256") == sha256(manifest)
                       and report.get("cargo_lock_sha256") == metadata.get("cargo_lock_sha256") == sha256(lockfile),
                       "Native license graph belongs to the candidate's exact manifest/lockfile")
            lock = tomllib.loads(lockfile.read_text())
            if any(package.get("source") not in (None, "registry+https://github.com/rust-lang/crates.io-index")
                   for package in lock["package"]):
                raise InvalidArtifact("Unreviewed locked native dependency source")
            expected = {(package["name"], package["version"]): package["checksum"] for package in lock["package"]
                        if package.get("source") == "registry+https://github.com/rust-lang/crates.io-index"}
            packages = report.get("packages", [])
            if not isinstance(packages, list) or any(not isinstance(package, dict) for package in packages):
                raise InvalidArtifact("Expected dependency notice package records")
            keys = ("name", "version", "source_kind", "license", "checksum")
            represented = {}
            for package in packages:
                name, version = package.get("name"), package.get("version")
                if not isinstance(name, str) or not CRATE_NAME.fullmatch(name) or not isinstance(version, str) or not CRATE_VERSION.fullmatch(version):
                    raise InvalidArtifact("Invalid dependency license package identity")
                identity = name + "@" + version
                if identity in represented:
                    raise InvalidArtifact("Duplicate dependency notice package record")
                represented[identity] = {key: package.get(key) for key in keys}
                if package.get("source_kind") == "local-root" and package.get("files") != []:
                    raise InvalidArtifact("Root notices are separate; unexpected root dependency license files")
            declared = {identity: {key: package[key] for key in keys} for identity, package in sanitized_packages.items()}
            self.check(label + ":native-license-metadata-packages", represented == declared,
                       "Notice records and sanitized dependency graph contain exactly the same packages/checksums/license declarations")
            actual = {(package.get("name"), package.get("version")): package.get("checksum") for package in packages if package.get("source_kind") == "crates.io"}
            registry_packages = [package for package in packages if package.get("source_kind") == "crates.io"]
            metadata_actual = {(package["name"], package["version"]): package["checksum"]
                               for package in sanitized_packages.values() if package["source_kind"] == "crates.io"}
            self.check(label + ":native-license-lock-coverage", bool(expected) and actual == expected and len(actual) == len(registry_packages),
                       "Every locked registry crate has a distinct same-checksum notice record")
            self.check(label + ":native-license-metadata-lock-coverage", metadata_actual == expected,
                       "Sanitized graph contains the entire conservative locked registry union")
            expected_entries = {report_path, metadata_path}
            from native_license_supplements import CATALOG_RELATIVE, load_supplements
            reviewed_supplements = load_supplements(self.root / CATALOG_RELATIVE,
                list(sanitized_packages.values()), source_root=self.root)
            held_external_proofs = {}
            for package in registry_packages:
                name, version = package.get("name"), package.get("version")
                package_label = label + ":crate-license:" + str(name) + "@" + str(version)
                # External bytes must match source-reviewed origin/proof/texts,
                # not merely a producer report hash or "complete" boolean.
                approved = reviewed_supplements.get(name + "@" + version)
                package_prefix = prefix + name + "-" + version + "/"
                external = package.get("external_vcs_material")
                if approved is not None:
                    self.check(package_label + ":external-origin",
                               external == approved.material_record(package_prefix),
                               "Exact reviewed catalog, crate checksum, VCS commit/path and complete provenance records")
                    self.check(package_label + ":external-license-records",
                               package.get("files") == approved.license_entries(package_prefix),
                               "All approved external texts and their immutable origins retained, no reclassification as archive material")
                    for path, payload in approved.provenance_payloads(package_prefix).items():
                        expected_entries.add(path)
                        if path not in held_external_proofs:
                            held_external_proofs[path] = archive.read(path) if path in names else None
                        self.check(package_label + ":external-proof:" + path,
                                   held_external_proofs[path] == payload,
                                   "Exact complete crate/VCS/catalog proof bytes, independently compared with reviewed source inputs")
                    for path, payload in approved.license_payloads(package_prefix).items():
                        self.check(package_label + ":external-text:" + path,
                                   path in names and archive.read(path) == payload,
                                   "Exact pinned source license/copyright bytes, not a self-rehashed substitute")
                elif external is not None or any(isinstance(entry, dict) and "origin" in entry for entry in package.get("files", []) or []):
                    raise InvalidArtifact("Unreviewed external native license material/origin")
                entries = package.get("files")
                if not self.check(package_label + ":text-present", isinstance(entries, list) and bool(entries), "SPDX string alone is not permission/copyright text"):
                    continue
                for entry in entries:
                    path = relative_notice_path(entry.get("path", ""))
                    safe = path.startswith(package_prefix) and path not in expected_entries
                    if not self.check(package_label + ":entry-path:" + str(path), safe and path in names,
                                      "Unique complete license file at the owning crate's scoped path"):
                        continue
                    expected_entries.add(path)
                    declared_license_file = sanitized_packages[name + "@" + version]["license_file"]
                    self.check(package_label + ":entry-kind:" + path,
                               autodiscovered_license_path(path) or path[len(package_prefix):] == declared_license_file,
                               "License/notice material or explicit author-declared license_file, not a similarly named source implementation")
                    content = archive.read(path)
                    self.check(package_label + ":entry-bytes:" + path,
                               type(entry.get("bytes")) is int and 0 < len(content) <= 1024 * 1024
                               and len(content) == entry["bytes"] and hashlib.sha256(content).hexdigest() == entry.get("sha256"),
                               "Exact complete collected license text bytes/hash, not a truncated summary")
                    try:
                        content.decode("utf-8-sig")
                        readable = b"\x00" not in content
                    except UnicodeDecodeError:
                        readable = False
                    self.check(package_label + ":entry-text:" + path, readable, "Readable complete license text, not binary material")
            actual_entries = {name for name in names if name.startswith(prefix) and not name.endswith("/")}
            self.check(label + ":native-license-no-stale-material", actual_entries == expected_entries,
                       "No missing/unrecorded stale native dependency notice files")
        except (ValueError, KeyError, TypeError, AttributeError, OSError) as exc:
            self.check(label + ":native-license-parse", False, str(exc))

    def archive(self, path: Path, coordinate: str, module: str, target: str, companion: bool = False) -> None:
        relative = path.relative_to(self.repository).as_posix()
        if relative in self.checked_archives:
            return
        self.checked_archives.add(relative)
        companion = companion or path.name == f"{coordinate}-{self.version}-notices.zip"
        label = coordinate + ":archive:" + path.name
        try:
            with zipfile.ZipFile(path) as archive:
                names = archive_names(archive)
                self.check(label + ":crc", archive.testzip() is None, "Archive CRC check; no extraction")
                primary = path.name == f"{coordinate}-{self.version}.jar" or path.name == f"{coordinate}-{self.version}.aar"
                legacy = legacy_archive_entries(archive, names)
                if target == "android" and primary:
                    if self.check(label + ":android-classes", "classes.jar" in names, "AAR contains its JVM classes archive"):
                        with zipfile.ZipFile(BytesIO(archive.read("classes.jar"))) as classes:
                            legacy.extend(legacy_archive_entries(classes, archive_names(classes)))
                self.check(label + ":no-legacy-namespace", not legacy, json.dumps(legacy))
                is_sources = path.name == f"{coordinate}-{self.version}-sources.jar"
                derived_sources = module in DERIVED_APACHE_SOURCE_PATHS and is_sources
                if companion:
                    self.notices(archive, names, label)
                    if module in NATIVE_MODULES:
                        self.native_notices(archive, names, NATIVE_MODULES[module], label)
                elif primary or is_sources:
                    retained_module = "nativecmpkit-" + module.removeprefix("nativecmpkit-")
                    self.notices(archive, names, label, NOTICE_PREFIX + retained_module + "/")
                    if target == "desktop" and primary and module in NATIVE_MODULES:
                        self.native_notices(archive, names, NATIVE_MODULES[module], label)
                if derived_sources:
                    self.derived_apache_sources(archive, names, module, target, label)
                # KLIBs are not mutated to insert legal text; the verified same-coordinate ZIP accompanies them.
                native_entries = {name for name in names if name.startswith("native/") and not name.endswith("/")}
                native_manifests = {name for name in names if name.startswith("META-INF/nativecmpkit/native/")
                                    and not name.endswith("/")}
                if target == "desktop" and primary and module in NATIVE_MODULES:
                    native_module = NATIVE_MODULES[module]
                    permitted = {f"native/{platform}/{native_filename(native_module, platform)}" for platform in NATIVE_PLATFORMS}
                    self.check(label + ":native-module-isolation", native_entries.issubset(permitted), "No foreign module/unknown-platform native payload")
                    permitted_manifests = {f"META-INF/nativecmpkit/native/{native_module}/{platform}.json"
                                           for platform in NATIVE_PLATFORMS}
                    self.check(label + ":native-manifest-module-isolation", native_manifests.issubset(permitted_manifests),
                               "No foreign module/unknown-platform native provenance manifest")
                    for platform in self.native_platforms:
                        self.native(archive, names, native_module, platform, label)
                elif target == "desktop" and primary:
                    self.check(label + ":no-unrelated-native", not native_entries and not native_manifests,
                               "Only owning modules package native JNI payloads or provenance manifests")
                if target == "desktop" and primary:
                    for name in names:
                        if name.endswith(".class") and not name.startswith("META-INF/"):
                            self.class_owners.setdefault(name, set()).add(coordinate)
                fonts = [name for name in names if name.endswith("/sf_symbols.ttf")]
                if target in {"desktop", "android"} and primary and module == "nativecmpkit-cupertino-icons":
                    self.check(label + ":retained-font-resource", fonts == [
                        ("assets/" if target == "android" else "") + CUPERTINO_RESOURCE_PREFIX + "font/sf_symbols.ttf"],
                        "Exactly the retained generated-resource font path is packaged")
                for font in fonts:
                    self.check(label + ":font-provenance", hashlib.sha256(archive.read(font)).hexdigest() == "67c44fe9183b002e79dde7f6977e2988661c9a3e4a3c5fce968787efdbed823c",
                               "Retained Cupertino font bytes match pinned MIT source (not Apple SF Symbols)")
                if module == "nativecmpkit-cupertino-icons" and (fonts or path.name.endswith(".kotlin_resources.zip")):
                    required_font = (CUPERTINO_RESOURCE_PREFIX + "font/sf_symbols.ttf"
                                     if path.name.endswith(".kotlin_resources.zip") else None)
                    cupertino_font_resources(archive, names,
                        self.expected_notices["licenses/cupertino-icons-provenance.json"], required_font)
                    self.check(label + ":font-resource-notice-provenance", True,
                               "Every actual font copy carries its exact pinned MIT notice and canonical provenance")
        except (InvalidArtifact, zipfile.BadZipFile, RuntimeError, OSError) as exc:
            self.check(label + ":valid-archive", False, str(exc))

    @staticmethod
    def metadata_variants(data: dict[str, Any]) -> dict[str, dict[str, Any]] | None:
        variants = data.get("variants")
        if not isinstance(variants, list) or not 1 <= len(variants) <= 10_000:
            return None
        result = {}
        for variant in variants:
            if not isinstance(variant, dict) or not isinstance(variant.get("name"), str) or not variant["name"]:
                return None
            if variant["name"] in result or not isinstance(variant.get("attributes", {}), dict):
                return None
            result[variant["name"]] = variant
        return result

    def module_identity(self, data: Any, path: Path, coordinate: str, module: str, target: str) -> bool:
        """GMM may describe the owning KMP component, not this file's coordinate.

        Gradle9.7.1 writes the owner's coordinates and relative URL into child
        metadata. Admit only an exact same-version canonical root back-pointer
        with reciprocal names/attributes/target redirects; never arbitrary URLs,
        sibling modules, recursive owners or a value-only identity shortcut.
        """
        if not isinstance(data, dict) or data.get("formatVersion") != "1.1":
            return False
        component = data.get("component")
        if not isinstance(component, dict) or not isinstance(component.get("attributes", {}), dict):
            return False
        identity = (component.get("group"), component.get("module"), component.get("version"))
        if identity == (GROUP, coordinate, self.version):
            return "url" not in component and self.metadata_variants(data) is not None
        if target == "metadata" or identity != (GROUP, module, self.version):
            return False
        owner_url = f"../../{module}/{self.version}/{module}-{self.version}.module"
        if component.get("url") != owner_url:
            return False
        owner_path = self.file(path.parent, owner_url, coordinate + ":owning-root-metadata")
        if owner_path is None:
            return False
        owner = load_json_bytes(owner_path.read_bytes())
        if not isinstance(owner, dict) or owner.get("formatVersion") != "1.1":
            return False
        owner_component = owner.get("component")
        if not isinstance(owner_component, dict) or "url" in owner_component:
            return False
        if (owner_component.get("group"), owner_component.get("module"), owner_component.get("version")) != (GROUP, module, self.version):
            return False
        if owner_component.get("attributes", {}) != component.get("attributes", {}):
            return False
        owner_variants, target_variants = self.metadata_variants(owner), self.metadata_variants(data)
        if owner_variants is None or target_variants is None:
            return False
        expected_redirect = {
            "group": GROUP, "module": coordinate, "version": self.version,
            "url": f"../../{coordinate}/{self.version}/{coordinate}-{self.version}.module",
        }
        redirects = {
            name: variant for name, variant in owner_variants.items()
            if isinstance(variant.get("available-at"), dict)
            and variant["available-at"].get("module") == coordinate
        }
        return set(redirects) == set(target_variants) and all(
            redirects[name]["available-at"] == expected_redirect
            and redirects[name].get("attributes", {}) == variant.get("attributes", {})
            for name, variant in target_variants.items()
        )

    def metadata(self, path: Path, coordinate: str, module: str, target: str) -> None:
        try:
            data = load_json_bytes(path.read_bytes())
            if not self.check(coordinate + ":module-identity", self.module_identity(data, path, coordinate, module, target),
                              "Exact direct coordinate, or canonical same-version KMP owner with reciprocal target variants"):
                return
            variants = data.get("variants")
            if not self.check(coordinate + ":module-variants", isinstance(variants, list) and bool(variants), "Nonempty Gradle variant metadata"):
                return
            available = set()
            referenced_primary = False
            extension = ".jar" if target in ("metadata", "desktop") else ".aar" if target == "android" else ".klib"
            primary_name = f"{coordinate}-{self.version}{extension}"
            for index, variant in enumerate(variants):
                label = f"{coordinate}:variant-{index}"
                redirect = variant.get("available-at")
                if redirect:
                    self.dependency(redirect.get("group"), redirect.get("module"), redirect.get("version"), label + ":available-at")
                    available.add(redirect.get("module"))
                    if redirect.get("module") in self.expected_coordinates:
                        self.file(path.parent, redirect.get("url", ""), label + ":redirect-file")
                for dep_index, dependency in enumerate(variant.get("dependencies", [])):
                    version = dependency.get("version", {})
                    self.dependency(dependency.get("group"), dependency.get("module"), version.get("strictly", version.get("requires")), f"{label}:dependency-{dep_index}")
                    if dependency.get("group") == "org.openjfx":
                        selector = dependency.get("thirdPartyCompatibility", {}).get("artifactSelector", {})
                        self.check(f"{label}:javafx-host-neutral-{dep_index}", not selector.get("classifier"), "Generic published module has no producer OS classifier")
                for file_index, entry in enumerate(variant.get("files", [])):
                    file_label = f"{label}:file-{file_index}"
                    artifact_path = self.file(path.parent, entry.get("url", ""), file_label + ":present")
                    if artifact_path is None:
                        continue
                    if artifact_path.parent == path.parent and artifact_path.name == primary_name:
                        referenced_primary = True
                    self.check(file_label + ":size", entry.get("size") == artifact_path.stat().st_size, "Module metadata size matches emitted file")
                    self.check(file_label + ":sha256", entry.get("sha256") == sha256(artifact_path), "Module metadata SHA256 matches emitted file")
                    for algorithm in ("sha512", "sha1", "md5"):
                        if algorithm in entry:
                            digest = hashlib.new(algorithm, artifact_path.read_bytes()).hexdigest()
                            self.check(file_label + ":" + algorithm, entry[algorithm] == digest, "Additional declared checksum matches")
                    if artifact_path.suffix in (".jar", ".aar", ".klib", ".zip"):
                        self.archive(artifact_path, coordinate, module, target)
            self.check(coordinate + ":primary-artifact", referenced_primary,
                       "Variant metadata references this coordinate's real primary library artifact, not only sources/notices or redirects")
            if target == "metadata":
                expected = {module + TARGET_SUFFIXES[name] for name in self.targets if name != "metadata"}
                self.check(coordinate + ":target-redirects", expected.issubset(available), "KMP root points at every requested target publication")
        except (InvalidArtifact, AttributeError, TypeError, OSError) as exc:
            self.check(coordinate + ":metadata-parse", False, str(exc))

    def run(self) -> dict[str, Any]:
        group_path = self.repository / GROUP.replace(".", "/")
        for module in self.modules:
            for target in self.targets:
                coordinate = module + TARGET_SUFFIXES[target]
                directory = group_path / coordinate / self.version
                prefix = f"{coordinate}-{self.version}"
                pom = self.file(directory, prefix + ".pom", coordinate + ":pom-present")
                if pom:
                    self.pom(pom, coordinate)
                metadata = self.file(directory, prefix + ".module", coordinate + ":module-present")
                if metadata:
                    self.metadata(metadata, coordinate, module, target)
                sources_path = directory / (prefix + "-sources.jar")
                companion_path = directory / (prefix + "-notices.zip")
                if module in DERIVED_APACHE_SOURCE_PATHS:
                    sources = self.file(directory, prefix + "-sources.jar", coordinate + ":derived-apache-sources-present")
                    if sources:
                        self.archive(sources, coordinate, module, target)
                elif sources_path.is_file():
                    self.record(sources_path)
                    self.archive(sources_path, coordinate, module, target)
                if companion_path.is_file():
                    self.record(companion_path)
                    self.archive(companion_path, coordinate, module, target, companion=True)
                self.check(
                    coordinate + ":notice-archive-present",
                    sources_path.is_file() or companion_path.is_file(),
                    "Same-coordinate -sources.jar (with embedded notices) or -notices.zip must accompany every publication",
                )
                javadoc = directory / (prefix + "-javadoc.jar")
                if javadoc.is_file():
                    self.record(javadoc)
        duplicates = {name: sorted(owners) for name, owners in self.class_owners.items() if len(owners) > 1}
        self.check("desktop-no-duplicate-classes", not duplicates, json.dumps(duplicates, sort_keys=True))
        base_files = [
            item for item in self.files.values()
            if not item["path"].endswith((".asc", ".md5", ".sha1", ".sha256", ".sha512"))
        ]
        by_category: dict[str, dict[str, int]] = {}
        for item in base_files:
            name = item["path"].rsplit("/", 1)[-1]
            if name.endswith("-javadoc.jar"):
                cat = "javadoc.jar"
            elif name.endswith("-sources.jar"):
                cat = "sources.jar"
            elif name.endswith("-notices.zip"):
                cat = "notices.zip"
            elif name.endswith(".klib"):
                cat = ".klib"
            elif name.endswith(".aar"):
                cat = ".aar"
            elif name.endswith(".jar"):
                cat = ".jar"
            elif name.endswith(".pom"):
                cat = ".pom"
            elif name.endswith(".module"):
                cat = ".module"
            else:
                cat = "other"
            bucket = by_category.setdefault(cat, {"files": 0, "bytes": 0})
            bucket["files"] += 1
            bucket["bytes"] += int(item["bytes"])
        total_base_bytes = sum(int(item["bytes"]) for item in base_files)
        bundle_metrics = {
            "base_artifact_files": len(base_files),
            "estimated_central_upload_files": len(base_files) * 4,
            "total_base_bytes": total_base_bytes,
            "total_base_mib": round(total_base_bytes / (1024 * 1024), 2),
            "by_category": by_category,
        }
        return {
            "schema_version": 1,
            "observed_utc": datetime.now(timezone.utc).isoformat(),
            "scope": "Static staged Maven package inspection; not runtime, ABI or release certification",
            "group": GROUP, "version": self.version, "modules": self.modules, "targets": self.targets,
            "native_platforms_requested": self.native_platforms,
            "expected_native_revision": self.expected_native_revision,
            "dirty_native_diagnostic_requested": self.allow_dirty_native_diagnostic,
            "complete_declared_artifact_matrix_requested": set(self.modules) == set(self.all_modules)
                and set(self.targets) == set(TARGET_SUFFIXES) and set(self.native_platforms) == set(NATIVE_PLATFORMS),
            "success": bool(self.checks) and all(check["passed"] for check in self.checks),
            "release_readiness_certified": False,
            "check_count": len(self.checks), "failed_check_count": sum(not check["passed"] for check in self.checks),
            "bundle_metrics": bundle_metrics,
            "checks": self.checks, "artifact_files": sorted(self.files.values(), key=lambda item: item["path"]),
            "native_provenance_observed": self.native_receipts,
        }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repository", type=Path, required=True)
    parser.add_argument("--version", required=True)
    parser.add_argument("--source-root", type=Path, default=ROOT)
    parser.add_argument("--module", action="append", help="Explicit partial scope; defaults to all publication roots in the identity manifest")
    parser.add_argument("--target", action="append", choices=list(TARGET_SUFFIXES), help="Explicit partial scope; metadata always included")
    parser.add_argument("--native-platform", action="append", choices=NATIVE_PLATFORMS, help="Explicit partial scope; defaults to all five intended slots")
    parser.add_argument("--expected-native-revision", help="Independent reviewed producer commit, required for native desktop inspection; never read from a candidate manifest")
    parser.add_argument("--allow-dirty-native-diagnostic", action="store_true", help="Explicit partial-slot local diagnostic only; never full-matrix/release verification")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    try:
        result = ArtifactVerifier(args.source_root, args.repository, args.version, args.module, args.target, args.native_platform,
                                  expected_native_revision=args.expected_native_revision,
                                  allow_dirty_native_diagnostic=args.allow_dirty_native_diagnostic).run()
    except (InvalidArtifact, OSError, KeyError, TypeError) as exc:
        result = {"schema_version": 1, "success": False, "release_readiness_certified": False, "error": str(exc)}
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, indent=2, sort_keys=True) + "\n")
    summary = {key: result[key] for key in ("success", "check_count", "failed_check_count", "release_readiness_certified", "error") if key in result}
    if not result.get("success") and "checks" in result:
        summary["failed_checks_sample"] = [
            {"name": row["name"], "detail": row["detail"]}
            for row in result["checks"]
            if not row["passed"]
        ][:15]
    print(json.dumps(summary))
    return 0 if result["success"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
