#!/usr/bin/env python3
"""Reproduce current Kotlin catalogues from pinned, reviewed source snapshots.

Default/--check compares bytes without writing. --write updates the three named
outputs after validating hashes, identifiers, assignments and actual font glyphs.
SF Symbols import reads CoreGlyphs metadata on a Mac without copying Apple assets.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import plistlib
import re
import struct
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]
INPUTS = Path("tools/icon-catalogues")
CUPERTINO = Path("nativecmpkit-cupertino-icons/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/cupertino/icons/CupertinoIcons.kt")
SAMPLE = Path("sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/CupertinoIconsCatalogData.kt")
SF = Path("nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/sf/symbols/SFSymbol.kt")
IDENTIFIER = re.compile(r"(?:[A-Za-z_]\w*|`[A-Za-z_]\w*`)", re.ASCII)
SYSTEM_NAME = re.compile(r"[a-zA-Z0-9_.]+")
IOS_VERSION = re.compile(r"(?:0|[1-9][0-9]{0,8})\.(?:0|[1-9][0-9]{0,8})")
RELEASE = re.compile(r"[0-9]{4}(?:\.[0-9]+)?")
DIGEST = re.compile(r"[0-9a-f]{64}")
AVAILABILITY_FILE = "name_availability.plist"
ALIAS_FILES = ("name_aliases.strings", "legacy_aliases.strings")
SYSTEM_COREGLYPHS = Path("/System/Library/CoreServices/CoreGlyphs.bundle")
SIMULATOR_INSTALLATION = Path("/Library/Developer/CoreSimulator")
HOST_COMMANDS = {
    "macos_version": ["sw_vers", "-productVersion"],
    "macos_build": ["sw_vers", "-buildVersion"],
    "xcode": ["xcodebuild", "-version"],
    "macos_sdk": ["xcrun", "--sdk", "macosx", "--show-sdk-version"],
    "ios_simulator_sdk": ["xcrun", "--sdk", "iphonesimulator", "--show-sdk-version"],
}
SF_METADATA_FIELDS = ("introduced_ios", "aliases", "deprecated_aliases", "fallback_name")
# Preserve the reviewed historical notice; regeneration must not replace its date.
MODIFICATION_NOTICE = (
    "// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.\n"
)


def sha256(raw: bytes) -> str:
    return hashlib.sha256(raw).hexdigest()


def json_bytes(value, *, sort_keys: bool = False) -> bytes:
    return (json.dumps(value, indent=2, sort_keys=sort_keys) + "\n").encode()


def matches(pattern: re.Pattern, value) -> bool:
    return isinstance(value, str) and pattern.fullmatch(value) is not None


def ios_version(value: str) -> tuple[int, ...]:
    return tuple(map(int, value.split(".")))


class DuplicatePlistKey(ValueError):
    pass


class UniquePlistDict(dict):
    def __setitem__(self, key, value):
        if key in self:
            raise DuplicatePlistKey(f"Duplicate CoreGlyphs plist key: {key!r}")
        super().__setitem__(key, value)


def load_plist(raw: bytes):
    try:
        return plistlib.loads(raw, dict_type=UniquePlistDict)
    except plistlib.InvalidFileException as error:
        # The binary plist parser wraps ValueError subclasses.
        if isinstance(error.__context__, DuplicatePlistKey):
            raise error.__context__ from None
        raise


def parse_availability(raw: bytes) -> tuple[dict[str, str], dict[str, str]]:
    plist = load_plist(raw)
    if not isinstance(plist, dict) or not all(
        isinstance(plist.get(field), dict) for field in ("year_to_release", "symbols")
    ):
        raise ValueError("Invalid CoreGlyphs availability dictionary")
    releases = {}
    for release, platforms in plist["year_to_release"].items():
        if not isinstance(platforms, dict):
            raise ValueError(f"Invalid CoreGlyphs platform dictionary for release {release!r}")
        version = platforms.get("iOS")
        if not matches(RELEASE, release) or not matches(IOS_VERSION, version) or ios_version(version) < (13, 0):
            raise ValueError(f"Unsupported CoreGlyphs iOS release: {release!r} = {version!r}")
        releases[release] = version
    availability = {}
    for name, release in plist["symbols"].items():
        if not matches(SYSTEM_NAME, name) or not isinstance(release, str) or release not in releases:
            raise ValueError(f"Invalid CoreGlyphs symbol or unmapped release: {name!r} = {release!r}")
        availability[name] = releases[release]
    if not availability:
        raise ValueError("Empty CoreGlyphs availability")
    return availability, dict(sorted(releases.items()))


def parse_aliases(raw: bytes) -> dict[str, str]:
    try:
        aliases = load_plist(raw)
    except plistlib.InvalidFileException:
        # OpenStep .strings uses quoted names and may include comments or a BOM.
        encoding = "utf-16" if raw.startswith((b"\xff\xfe", b"\xfe\xff")) else "utf-8-sig"
        source = raw.decode(encoding)
        source = re.sub(r"/\*.*?\*/|//[^\r\n]*", "", source, flags=re.DOTALL)
        pairs = re.compile(r'\s*"([a-zA-Z0-9_.]+)"\s*=\s*"([a-zA-Z0-9_.]+)"\s*;')
        aliases = {}
        offset = 0
        while source[offset:].strip():
            match = pairs.match(source, offset)
            if not match or match[1] in aliases:
                raise ValueError(f"Invalid or duplicate CoreGlyphs alias at offset {offset}")
            aliases[match[1]] = match[2]
            offset = match.end()
    if not isinstance(aliases, dict) or not all(
        matches(SYSTEM_NAME, old) and matches(SYSTEM_NAME, new) for old, new in aliases.items()
    ):
        raise ValueError("Invalid CoreGlyphs alias dictionary")
    return aliases


def reachable(name: str, edges: dict[str, set[str]]) -> set[str]:
    visited = {name}
    pending = [name]
    while pending:
        for neighbour in edges.get(pending.pop(), ()):
            if neighbour not in visited:
                visited.add(neighbour)
                pending.append(neighbour)
    return visited - {name}


def enrich_symbols(symbols: list[dict], availability: dict[str, str], alias_maps: list[dict]) -> list[dict]:
    public_names = set(availability) | {entry["system_name"] for entry in symbols}
    related = {}
    predecessors = {}
    for alias_map in alias_maps:
        for old, new in alias_map.items():
            related.setdefault(old, set()).add(new)
            related.setdefault(new, set()).add(old)
            predecessors.setdefault(new, set()).add(old)

    def alias_order(name: str):
        version = availability.get(name)
        return (version is None, ios_version(version) if version else (), name)

    enriched = []
    for entry in symbols:
        name = entry["system_name"]
        version = availability.get(name)
        connected = sorted(reachable(name, related) & public_names, key=alias_order)
        predecessors_of_name = reachable(name, predecessors)
        fallback = next((alias for alias in connected if version is not None and alias in availability
                         and ios_version(availability[alias]) < ios_version(version)), None)
        enriched.append({
            "identifier": entry["identifier"],
            "system_name": name,
            "introduced_ios": version,
            "aliases": [alias for alias in connected if alias not in predecessors_of_name],
            "deprecated_aliases": [alias for alias in connected if alias in predecessors_of_name],
            "fallback_name": fallback,
        })
    return enriched


def matches_simulator_bundle(bundle: Path, runtime_root: Path) -> bool:
    return (runtime_root.is_absolute() and ".." not in runtime_root.parts
            and bundle == runtime_root / SYSTEM_COREGLYPHS.relative_to("/"))


def installed_simulator_root(bundle: Path) -> Path | None:
    if bundle.name != SYSTEM_COREGLYPHS.name or ".." in bundle.parts:
        return None
    # Ask the system-selected Xcode. Caller overrides and PATH shims must not be
    # able to supply the runtime list used to authorize an import.
    env = {"PATH": os.defpath}
    selected = Path(subprocess.check_output(
        ["/usr/bin/xcode-select", "-p"], env=env, text=True, timeout=30,
    ).strip())
    if not selected.is_absolute() or ".." in selected.parts:
        raise ValueError("Invalid developer directory from xcode-select")
    if not bundle.is_relative_to(selected) and not bundle.is_relative_to(SIMULATOR_INSTALLATION):
        return None
    env["DEVELOPER_DIR"] = str(selected)
    runtimes = json.loads(subprocess.check_output(
        ["/usr/bin/xcrun", "--no-cache", "simctl", "list", "runtimes", "-j"], env=env, text=True, timeout=30,
    ))["runtimes"]
    for runtime in runtimes:
        root = runtime.get("runtimeRoot")
        if (runtime.get("isAvailable") is True
                and str(runtime.get("identifier", "")).startswith("com.apple.CoreSimulator.SimRuntime.iOS-")
                and isinstance(root, str)):
            path = Path(root)
            if ((path.is_relative_to(selected) or path.is_relative_to(SIMULATOR_INSTALLATION))
                    and matches_simulator_bundle(bundle, path)):
                return path
    return None


def reject_bundle_links(*paths: Path) -> None:
    for path in paths:
        if path.is_symlink():
            raise ValueError(f"Symlinked CoreGlyphs path: {path}")


def resolve_confined_apple_path(path: Path, trusted_root: Path) -> Path:
    try:
        resolved = path.resolve(strict=True)
    except OSError as error:
        raise ValueError(f"Unresolvable CoreGlyphs path: {path}") from error
    if not resolved.is_relative_to(trusted_root):
        raise ValueError(f"Symlinked CoreGlyphs path escapes {trusted_root}: {path} -> {resolved}")
    return resolved


def extract_sf_availability(bundle: Path, symbols: list[dict], *,
                            trusted_root: Path | None = None) -> tuple[list[dict], dict]:
    if bundle.name != SYSTEM_COREGLYPHS.name or ".." in bundle.parts:
        raise ValueError("Provide the CoreGlyphs.bundle directory")
    if trusted_root is None:
        reject_bundle_links(bundle, *bundle.parents)
        resolved_bundle = bundle
    else:
        reject_bundle_links(trusted_root, *trusted_root.parents)
        resolved_bundle = resolve_confined_apple_path(bundle, trusted_root)
    # macOS uses Contents/Resources. iOS simulator runtimes may use a flat bundle.
    resources = resolved_bundle / "Contents" / "Resources"
    if trusted_root is None:
        reject_bundle_links(resources.parent, resources)
        if not resources.is_dir():
            resources = resolved_bundle
        info = resources.parent / "Info.plist" if resources != resolved_bundle else resolved_bundle / "Info.plist"
        reject_bundle_links(info, resources / AVAILABILITY_FILE, *(resources / name for name in ALIAS_FILES))
        availability_file = resources / AVAILABILITY_FILE
    else:
        if resources.exists() or resources.is_symlink():
            resources = resolve_confined_apple_path(resources, trusted_root)
            info = resolve_confined_apple_path(resolved_bundle / "Contents" / "Info.plist", trusted_root)
        else:
            resources = resolved_bundle
            info = resolve_confined_apple_path(resolved_bundle / "Info.plist", trusted_root)
        availability_file = resolve_confined_apple_path(resources / AVAILABILITY_FILE, trusted_root)
    raw_info = info.read_bytes()
    bundle_info = load_plist(raw_info)
    if (not isinstance(bundle_info, dict)
            or bundle_info.get("CFBundleIdentifier") != "com.apple.CoreGlyphs"
            or not isinstance(bundle_info.get("CFBundleVersion"), str)
            or not bundle_info["CFBundleVersion"].strip()
            or ("CFBundleShortVersionString" in bundle_info
                and not isinstance(bundle_info["CFBundleShortVersionString"], str))):
        raise ValueError("Invalid CoreGlyphs bundle information")
    sources = {AVAILABILITY_FILE: availability_file.read_bytes()}
    for filename in ALIAS_FILES:
        path = resources / filename
        if path.is_symlink() or path.exists():
            if trusted_root is not None:
                path = resolve_confined_apple_path(path, trusted_root)
            if path.is_file():
                sources[filename] = path.read_bytes()
    availability, releases = parse_availability(sources[AVAILABILITY_FILE])
    enriched = enrich_symbols(symbols, availability, [
        parse_aliases(sources[filename]) for filename in ALIAS_FILES if filename in sources
    ])
    receipt = {
        "bundle_identifier": bundle_info["CFBundleIdentifier"],
        "bundle_version": bundle_info["CFBundleVersion"],
        "bundle_short_version": bundle_info.get("CFBundleShortVersionString"),
        "bundle_info_sha256": sha256(raw_info),
        "files_sha256": {filename: sha256(raw) for filename, raw in sources.items()},
        "source_symbol_count": len(availability),
        "known_catalogue_count": sum(entry["introduced_ios"] is not None for entry in enriched),
        "release_to_ios_version": releases,
        "derived_sha256": sha256(json_bytes(enriched, sort_keys=True)),
    }
    if resolved_bundle != bundle:
        receipt["resolved_bundle_path"] = str(resolved_bundle)
    return enriched, receipt


def observe_sf_source(bundle: Path, symbols: list[dict], allow_fixture: bool) -> tuple[list[dict], dict]:
    bundle = bundle.absolute()
    runtime_root = None
    trusted_root = None
    if not allow_fixture:
        if sys.platform != "darwin":
            raise ValueError("CoreGlyphs provenance requires an Apple macOS/Xcode host")
        if bundle == SYSTEM_COREGLYPHS:
            system_library = Path("/System/Library")
            if bundle.is_relative_to(system_library):
                trusted_root = system_library
        else:
            runtime_root = installed_simulator_root(bundle)
            if runtime_root is None:
                raise ValueError(f"CoreGlyphs bundle is outside an Apple installation: {bundle}")
            trusted_root = runtime_root / "System" / "Library"
    enriched, receipt = extract_sf_availability(bundle, symbols, trusted_root=trusted_root)
    host = {} if allow_fixture else {
        key: subprocess.check_output(command, text=True).strip()
        for key, command in HOST_COMMANDS.items()
    }
    source = {"schema": 1, "bundle_path": str(bundle), "host": host, **receipt}
    if runtime_root is not None:
        source["simulator_runtime_root"] = str(runtime_root)
    return enriched, source


def import_sf_availability(bundle: Path, symbols: list[dict], manifest: dict, destination: Path,
                           *, allow_fixture: bool = False) -> None:
    enriched, source = observe_sf_source(bundle, symbols, allow_fixture)
    provenance = manifest["sf_availability"]
    if allow_fixture:
        provenance.update(status="coreglyphs-fixture", authoritative_source=None, fixture_source=source)
    else:
        provenance.update(status="coreglyphs", authoritative_source=source)
    validate_sf_metadata(enriched, provenance, allow_fixture=allow_fixture)
    data = json_bytes(enriched)
    manifest["inputs"]["sf-symbols.json"] = sha256(data)
    destination.mkdir(parents=True, exist_ok=not allow_fixture)
    (destination / "sf-symbols.json").write_bytes(data)
    (destination / "manifest.json").write_bytes(json_bytes(manifest))
    print(json_bytes(source).decode(), end="")


def verify_sf_source(bundle: Path, symbols: list[dict], provenance: dict, *, allow_fixture: bool = False) -> None:
    enriched, observed = observe_sf_source(bundle, symbols, allow_fixture)
    source = provenance.get("fixture_source" if allow_fixture else "authoritative_source")
    if not isinstance(source, dict) or any(
        source.get(key) != observed[key] for key in ("bundle_path", "host")
    ):
        raise ValueError("CoreGlyphs bundle path or host differs from recorded provenance")
    if observed != source or enriched != symbols:
        raise ValueError("CoreGlyphs source bytes or derived availability differ from recorded provenance")


def validate_sf_metadata(symbols: list[dict], provenance: dict | None, *, allow_fixture: bool = False) -> None:
    provenance = provenance or {}
    fixture = allow_fixture and provenance.get("status") == "coreglyphs-fixture"
    source = provenance.get("fixture_source" if fixture else "authoritative_source")
    if source is None:
        if any(entry["introduced_ios"] is not None or any(key in entry for key in SF_METADATA_FIELDS[1:])
               for entry in symbols):
            raise ValueError("SF availability and aliases require authoritative CoreGlyphs provenance")
        if provenance and provenance.get("status") != "not-authoritatively-verified":
            raise ValueError("Invalid unverified SF availability status")
        return

    if not isinstance(source, dict):
        raise ValueError("Invalid CoreGlyphs provenance")
    files = source.get("files_sha256", {})
    releases = source.get("release_to_ios_version", {})
    host = source.get("host", {})
    runtime_root = source.get("simulator_runtime_root")
    bundle_path = source.get("bundle_path")
    recorded_apple_path = isinstance(bundle_path, str) and (
        (runtime_root is None and bundle_path == str(SYSTEM_COREGLYPHS))
        or (isinstance(runtime_root, str) and matches_simulator_bundle(Path(bundle_path), Path(runtime_root)))
    )
    if (
        provenance.get("status") != ("coreglyphs-fixture" if fixture else "coreglyphs") or source.get("schema") != 1
        or source.get("bundle_identifier") != "com.apple.CoreGlyphs"
        or not all(isinstance(source.get(key), str) and source[key].strip()
                   for key in ("bundle_path", "bundle_version"))
        or (fixture and (host != {} or runtime_root is not None or provenance.get("authoritative_source") is not None))
        or (not fixture and (not recorded_apple_path or not isinstance(host, dict)
                             or set(host) != set(HOST_COMMANDS)
                             or not all(isinstance(value, str) and value.strip() for value in host.values())))
        or not isinstance(files, dict) or not isinstance(releases, dict)
        or AVAILABILITY_FILE not in files or set(files) - {AVAILABILITY_FILE, *ALIAS_FILES}
        or not all(matches(DIGEST, digest) for digest in files.values())
        or not matches(DIGEST, source.get("bundle_info_sha256"))
        or not releases or not all(matches(RELEASE, key) and matches(IOS_VERSION, version)
                                   and ios_version(version) >= (13, 0) for key, version in releases.items())
        or type(source.get("source_symbol_count")) is not int or source["source_symbol_count"] < 1
        or source.get("derived_sha256") != sha256(json_bytes(symbols, sort_keys=True))
    ):
        raise ValueError("Invalid or mismatched CoreGlyphs provenance digest")
    versions = set(releases.values())
    known = 0
    for entry in symbols:
        introduced = entry["introduced_ios"]
        if introduced is not None:
            if not isinstance(introduced, str) or introduced not in versions:
                raise ValueError("SF symbol version is missing from the CoreGlyphs release mapping")
            known += 1
        aliases = entry.get("aliases")
        deprecated = entry.get("deprecated_aliases")
        fallback = entry.get("fallback_name")
        if not isinstance(aliases, list) or not isinstance(deprecated, list):
            raise ValueError("Missing SF alias lists")
        names = [*aliases, *deprecated]
        if (not all(matches(SYSTEM_NAME, name) for name in names)
                or len(names) != len(set(names)) or entry["system_name"] in names
                or (fallback is not None and (fallback not in names or introduced is None))
                or (names and not set(files).intersection(ALIAS_FILES))):
            raise ValueError("Invalid or unbacked SF fallback names")
    if source.get("known_catalogue_count") != known or known > source["source_symbol_count"]:
        raise ValueError("SF availability counts differ from recorded provenance")


def unicode_glyphs(data: bytes) -> set[int]:
    """Inspect the current font's Unicode cmap, never Mac Roman tables."""
    def u16(offset):
        return struct.unpack_from(">H", data, offset)[0]
    tables = {struct.unpack_from(">4sIII", data, 12 + 16 * i)[0]:
              struct.unpack_from(">4sIII", data, 12 + 16 * i)[2:]
              for i in range(u16(4))}
    start, _ = tables[b"cmap"]
    mappings = set()
    for i in range(u16(start + 2)):
        platform, _, offset = struct.unpack_from(">HHI", data, start + 4 + 8 * i)
        if platform not in (0, 3):
            continue
        offset += start
        fmt = u16(offset)
        if fmt == 4:
            count = u16(offset + 6) // 2
            endoff = offset + 14
            startoff = endoff + count * 2 + 2
            deltaoff = startoff + count * 2
            rangeoff = deltaoff + count * 2
            for j in range(count):
                end, begin = u16(endoff + 2 * j), u16(startoff + 2 * j)
                delta = struct.unpack_from(">h", data, deltaoff + 2 * j)[0]
                roff = u16(rangeoff + 2 * j)
                for code in range(begin, min(end, 0xfffe) + 1):
                    glyph = (code + delta) & 0xffff if not roff else u16(rangeoff + 2 * j + roff + 2 * (code - begin))
                    if roff and glyph:
                        glyph = (glyph + delta) & 0xffff
                    if glyph:
                        mappings.add(code)
        elif fmt == 6:
            first, count = u16(offset + 6), u16(offset + 8)
            mappings.update(first + j for j in range(count) if u16(offset + 10 + 2 * j))
        elif fmt == 12:
            groups = struct.unpack_from(">I", data, offset + 12)[0]
            for j in range(groups):
                first, last, glyph = struct.unpack_from(">III", data, offset + 16 + 12 * j)
                if last > 0x10ffff or last < first:
                    raise ValueError("Invalid Unicode cmap range")
                mappings.update(code for code in range(first, last + 1) if glyph + code - first)
        else:
            raise ValueError(f"Unsupported Unicode cmap format {fmt}; review before adding a new font")
    return mappings


def validate_records(cupertino: list[dict], symbols: list[dict], glyphs: set[int],
                     sf_provenance: dict | None = None, *, allow_fixture: bool = False) -> None:
    for entries in (cupertino, symbols):
        identifiers = [entry["identifier"] for entry in entries]
        if len(identifiers) != len(set(identifiers)) or not all(IDENTIFIER.fullmatch(v) for v in identifiers):
            raise ValueError("Duplicate or invalid Kotlin identifier")
    if len({entry["catalogue_name"] for entry in cupertino}) != len(cupertino):
        raise ValueError("Duplicate Cupertino catalogue name")
    if sorted(entry["catalogue_index"] for entry in cupertino) != list(range(len(cupertino))):
        raise ValueError("Catalogue ordering must be a complete permutation")
    for entry in cupertino:
        if entry["codepoint"] not in glyphs or not 0 <= entry["codepoint"] <= 0xffff:
            raise ValueError(f"Missing/BMP-incompatible font glyph: {entry['identifier']}")
        if not re.fullmatch(r"[a-z0-9_]+", entry["catalogue_name"]):
            raise ValueError("Unexpected Cupertino display name")
        if not re.fullmatch(r"[A-Za-z ]+", entry["category"]):
            raise ValueError("Unexpected Cupertino category")
    names = [entry["system_name"] for entry in symbols]
    if len(names) != len(set(names)) or not all(matches(SYSTEM_NAME, n) for n in names):
        raise ValueError("Duplicate or invalid SF system name")
    validate_sf_metadata(symbols, sf_provenance, allow_fixture=allow_fixture)


def load_inputs(root: Path = ROOT, *, availability_directory: Path | None = None,
                allow_fixture: bool = False) -> tuple[dict, list[dict], list[dict]]:
    availability_directory = availability_directory or root / INPUTS
    manifest = json.loads((availability_directory / "manifest.json").read_text())
    if manifest["schema"] != 1:
        raise ValueError("Unsupported catalogue manifest")
    data = {}
    for directory, name in ((root / INPUTS, "cupertino.json"), (availability_directory, "sf-symbols.json")):
        raw = (directory / name).read_bytes()
        if sha256(raw) != manifest["inputs"][name]:
            raise ValueError(f"Input hash mismatch: {name}")
        data[name] = json.loads(raw)
    font = (root / manifest["font"]["path"]).read_bytes()
    if sha256(font) != manifest["font"]["sha256"]:
        raise ValueError("Font hash mismatch; update provenance before changing the font")
    validate_records(data["cupertino.json"], data["sf-symbols.json"], unicode_glyphs(font),
                     manifest["sf_availability"], allow_fixture=allow_fixture)
    return manifest, data["cupertino.json"], data["sf-symbols.json"]


def render_sf_metadata(symbols: list[dict]) -> str:
    rows = []
    for entry in symbols:
        version = entry["introduced_ios"]
        aliases = entry.get("aliases", [])
        deprecated = entry.get("deprecated_aliases", [])
        fallback = entry.get("fallback_name")
        if version is None and not aliases and not deprecated:
            continue
        introduced = ("SFSymbolAvailability.Unknown" if version is None
                      else f"SFSymbolAvailability.Known({', '.join(version.split('.'))})")
        names = [fallback] if fallback else []
        names.extend(name for name in deprecated + aliases if name != fallback)
        fallbacks = "listOf(" + ", ".join(f'"{name}"' for name in names) + ")" if names else "emptyList()"
        rows.append(f'    put("{entry["system_name"]}", SFSymbolMetadata({introduced}, {fallbacks}))\n')
    if not rows:
        return "\nprivate fun loadSFSymbolMetadata(): Map<String, SFSymbolMetadata> = emptyMap()\n"

    # Keep generated JVM methods small even when every catalogue name has metadata.
    chunks = [rows[start:start + 128] for start in range(0, len(rows), 128)]
    result = "\nprivate fun loadSFSymbolMetadata(): Map<String, SFSymbolMetadata> = buildMap {\n"
    result += "".join(f"    loadSFSymbolMetadata{number}()\n" for number in range(len(chunks))) + "}\n"
    for number, chunk in enumerate(chunks):
        result += f"\nprivate fun MutableMap<String, SFSymbolMetadata>.loadSFSymbolMetadata{number}() {{\n"
        result += "".join(chunk) + "}\n"
    return result


def render(cupertino: list[dict], symbols: list[dict]) -> dict[Path, str]:
    icons = '''@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package io.github.apdelrahman1911.nativecmpkit.cupertino.icons

/**
 * Codepoints for the bundled MIT-licensed Flutter CupertinoIcons font (not Apple SF Symbols).
 *
 * Generated by scripts/development/generate_icon_catalogues.py from the pinned
 * tools/icon-catalogues manifest. Do not edit manually. See THIRD_PARTY_NOTICES.md.
 */
object CupertinoIcons {
'''
    icons += "".join(f"    const val {e['identifier']}: Int = 0x{e['codepoint']:04X}\n" for e in cupertino)
    icons += "}\n"
    sample = '''@file:Suppress("unused")

package io.github.apdelrahman1911.nativecmpkit.sample.screens

import io.github.apdelrahman1911.nativecmpkit.cupertino.icons.CupertinoIcons

internal data class IconEntry(
    val name: String,
    val codepoint: Int,
    val category: String,
)

/** Generated from tools/icon-catalogues by generate_icon_catalogues.py; do not edit manually. */
internal val AllCupertinoIcons: List<IconEntry> = listOf(
'''
    sample += "".join(f'    IconEntry("{e["catalogue_name"]}", CupertinoIcons.{e["identifier"]}, "{e["category"]}"),\n'
                      for e in sorted(cupertino, key=lambda e: e["catalogue_index"]))
    sample += ")\n"
    # The catalogue screen consumes this original internal declaration too.
    # Derive it from the same pinned entries rather than silently dropping it
    # or maintaining a second, potentially stale list in the screen.
    sample += "\ninternal val IconCategories: List<String> = listOf(\n"
    sample += "".join(f'    "{category}",\n' for category in sorted({e["category"] for e in cupertino}))
    sample += ")\n"
    sf = '''@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package io.github.apdelrahman1911.nativecmpkit.sf.symbols

/**
 * System names for UIImage.systemImageNamed. Use [metadata] for the recorded minimum
 * iOS version and fallback names, and query UIKit to determine runtime availability.
 *
 * Generated by scripts/development/generate_icon_catalogues.py from the imported
 * source-name snapshot in tools/icon-catalogues. Original generator/source-version
 * provenance remains incomplete; do not invent availability annotations.
 *
 * These system names are separate from the bundled Flutter CupertinoIcons font.
 */
object SFSymbol {
'''
    sf += "".join(f'    const val {e["identifier"]} = "{e["system_name"]}"\n' for e in symbols)
    sf += '''
    /** Recorded metadata for a system name, including names supplied as string literals. */
    fun metadata(name: String): SFSymbolMetadata = metadataByName[name] ?: unknownSFSymbolMetadata
}

private val metadataByName by lazy { loadSFSymbolMetadata() }
'''
    sf += render_sf_metadata(symbols)
    return {path: MODIFICATION_NOTICE + text
            for path, text in ((CUPERTINO, icons), (SAMPLE, sample), (SF, sf))}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--check", action="store_true", help="compare generated bytes (default)")
    mode.add_argument("--write", action="store_true", help="write only the three fixed generated outputs")
    mode.add_argument("--import-sf-availability", type=Path, metavar="CoreGlyphs.bundle",
                      help="record availability and provenance from an Apple host")
    mode.add_argument("--verify-sf-availability", type=Path, metavar="CoreGlyphs.bundle",
                      help="replay extraction and verify original source bytes")
    parser.add_argument("--sf-availability-directory", type=Path,
                        help="write or read the manifest and SF symbol snapshot in this directory")
    parser.add_argument("--allow-fixture-bundle", action="store_true",
                        help="allow offline fixture provenance in a separate SF availability directory")
    args = parser.parse_args()
    if (args.sf_availability_directory is not None or args.allow_fixture_bundle) and not (
        args.import_sf_availability or args.verify_sf_availability
    ):
        parser.error("SF availability options require import or verification mode")
    availability_directory = args.sf_availability_directory or ROOT / INPUTS
    if args.allow_fixture_bundle and availability_directory.resolve() == (ROOT / INPUTS).resolve():
        parser.error("--allow-fixture-bundle requires a separate --sf-availability-directory")
    manifest, cupertino, symbols = load_inputs(
        ROOT,
        availability_directory=availability_directory if args.verify_sf_availability else None,
        allow_fixture=args.allow_fixture_bundle,
    )
    if args.import_sf_availability:
        import_sf_availability(args.import_sf_availability, symbols, manifest, availability_directory,
                               allow_fixture=args.allow_fixture_bundle)
        return 0
    if args.verify_sf_availability:
        verify_sf_source(args.verify_sf_availability, symbols, manifest["sf_availability"],
                         allow_fixture=args.allow_fixture_bundle)
        print("CoreGlyphs source bytes and derived SF symbol availability match the manifest")
        return 0
    outputs = render(cupertino, symbols)
    mismatch = []
    for path, contents in outputs.items():
        encoded = contents.encode()
        destination = ROOT / path
        if not destination.is_file() or destination.read_bytes() != encoded:
            if args.write:
                destination.write_bytes(encoded)
            else:
                mismatch.append(str(path))
    print(json.dumps({"mode": "write" if args.write else "check", "cupertino_constants": len(cupertino),
                      "cupertino_codepoints": len({e['codepoint'] for e in cupertino}),
                      "sf_names": len(symbols), "font_sha256": manifest["font"]["sha256"],
                      "unknown_sf_availability": sum(e["introduced_ios"] is None for e in symbols),
                      "mismatched_outputs": mismatch}, indent=2))
    return bool(mismatch)


if __name__ == "__main__":
    raise SystemExit(main())
