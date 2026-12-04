#!/usr/bin/env python3
"""Generate an offline, deterministic CycloneDX 1.5 dependency inventory.

Python 3.11+ and its standard library only. This inventories accepted inputs,
not a resolved release graph or independent publisher attestation. Maven file
hashes belong to nested artifact components; they are not interchangeable
hashes of the parent coordinate. Cargo/Yarn lock edges are retained, including
optional/platform entries, without inventing Maven/Python dependency edges.
"""
from __future__ import annotations

import argparse
import base64
import hashlib
import json
from pathlib import Path
import re
import shlex
import sys
import tomllib
from urllib.parse import quote

from check_metadata import check_metadata, parse_metadata

ROOT = Path(__file__).resolve().parents[2]
MAVEN = ("gradle/verification-metadata.xml",
         "convention-plugins/gradle/verification-metadata.xml")
CARGO = ("nativecmpkit-file-picker/native/Cargo.lock",
         "nativecmpkit-share/native/Cargo.lock")
YARN = ("kotlin-js-store/yarn.lock", "kotlin-js-store/wasm/yarn.lock")
PYTHON = ("requirements/docs-linux-py312.lock", "requirements/docs-build.lock")
INPUTS = MAVEN + CARGO + YARN + PYTHON
PREFIX = "nativecmpkit:"


def require(condition: bool, message: str) -> None:
    if not condition:
        raise ValueError(message)


def purl(ecosystem: str, name: str, version: str, group: str = "") -> str:
    namespace = quote(group, safe="") + "/" if group else ""
    return f"pkg:{ecosystem}/{namespace}{quote(name, safe='')}@{quote(version, safe='')}"


def properties(**values: str) -> list[dict]:
    return [{"name": PREFIX + name.replace("_", "-"), "value": value}
            for name, value in sorted(values.items())]


def hash_value(algorithm: str, value: str) -> dict:
    length = {"SHA-256": 64, "SHA-512": 128}[algorithm]
    require(re.fullmatch(r"[0-9a-f]{%d}" % length, value) is not None,
            "Invalid " + algorithm + " digest")
    return {"alg": algorithm, "content": value}


class Inventory:
    def __init__(self) -> None:
        self.components: dict[str, dict] = {}
        self.edges: dict[str, set[str]] = {}

    def add(self, component: dict) -> str:
        ref = component["bom-ref"]
        if ref not in self.components:
            self.components[ref] = component
            return ref
        current = self.components[ref]
        for key in ("type", "name", "version", "group", "purl", "hashes"):
            require(current.get(key) == component.get(key), "Conflicting component: " + ref)
        for key in ("properties", "externalReferences"):
            values = current.get(key, []) + component.get(key, [])
            if values:
                current[key] = sorted({json.dumps(v, sort_keys=True): v for v in values}.values(),
                                      key=lambda v: json.dumps(v, sort_keys=True))
        return ref

    def library(self, ecosystem: str, name: str, version: str, source: str,
                scope: str, *, group: str = "", hashes: list | None = None,
                **extra: str) -> str:
        ref = purl(ecosystem, name, version, group)
        component = {"type": "library", "bom-ref": ref, "name": name,
                     "version": version, "purl": ref,
                     "properties": properties(ecosystem=ecosystem, source=source,
                                              usage=scope, **extra)}
        if group:
            component["group"] = group
        if hashes:
            component["hashes"] = sorted(hashes, key=lambda h: (h["alg"], h["content"]))
        return self.add(component)

    def link(self, parent: str, children: list[str]) -> None:
        self.edges.setdefault(parent, set()).update(children)


def add_maven(inventory: Inventory, source: str, data: bytes) -> None:
    for (group, name, version, filename), checksum in sorted(parse_metadata(data).items()):
        ref = inventory.library("maven", name, version, source,
                                "verification inventory; selected scope not inferred", group=group)
        artifact_ref = ref + "?file_name=" + quote(filename, safe="")
        artifact = {"type": "file", "bom-ref": artifact_ref, "name": filename,
                    "version": version, "purl": artifact_ref,
                    "hashes": [hash_value("SHA-256", checksum)],
                    "properties": properties(source=source, artifact_of=ref)}
        # Keep each filename/hash binding, including multiple classifiers and
        # Gradle module/POM metadata, separate from coordinate-level identity.
        inventory.add(artifact)


def add_cargo(inventory: Inventory, source: str, data: bytes) -> None:
    lock = tomllib.loads(data.decode("utf-8"))
    require(lock.get("version") in (3, 4), "Unsupported Cargo lock format")
    packages = lock.get("package", [])
    require(bool(packages), "Empty Cargo lock")
    refs = {}
    for package in packages:
        name, version = package["name"], package["version"]
        origin = package.get("source")
        require(origin in (None, "registry+https://github.com/rust-lang/crates.io-index"),
                "Unmodeled Cargo origin: " + str(origin))
        require((name, version) not in refs, "Duplicate Cargo package")
        hashes = [hash_value("SHA-256", package["checksum"])] if origin else None
        refs[name, version] = inventory.library(
            "cargo" if origin else "generic", name, version, source,
            "native JNI; lock includes all target and development dependencies",
            hashes=hashes, cargo_source=origin or "unpublished local root")
    for package in packages:
        children = []
        for dependency in package.get("dependencies", []):
            parts = dependency.split()
            candidates = [ref for (name, version), ref in refs.items()
                          if name == parts[0] and (len(parts) == 1 or version == parts[1])]
            require(len(candidates) == 1, "Missing/ambiguous Cargo dependency: " + dependency)
            if len(parts) > 2:
                require(" ".join(parts[2:]) == "(registry+https://github.com/rust-lang/crates.io-index)",
                        "Unmodeled Cargo dependency source")
            children += candidates
        inventory.link(refs[package["name"], package["version"]], children)


def yarn_blocks(data: bytes) -> list[dict]:
    """Parse Yarn Classic's pinned scalar/block format; reject unknown syntax."""
    text = data.decode("utf-8")
    require("# yarn lockfile v1" in text, "Expected Yarn Classic v1 lock")
    blocks: list[dict] = []
    block = None
    section = None
    for line in text.splitlines():
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        if not line.startswith(" "):
            require(line.endswith(":"), "Invalid Yarn selector")
            lexer = shlex.shlex(line[:-1], posix=True)
            lexer.whitespace = ","
            lexer.whitespace_split = True
            lexer.commenters = ""
            selectors = [x.strip() for x in lexer]
            require(all(selectors), "Empty Yarn selector")
            block = {"selectors": selectors, "dependencies": [], "optionalDependencies": []}
            blocks.append(block)
            section = None
        else:
            require(block is not None, "Yarn field before selector")
            if line.startswith("    "):
                require(section is not None and not line.startswith("     "), "Invalid Yarn nesting")
                tokens = shlex.split(line.strip(), comments=False)
                require(len(tokens) == 2, "Invalid Yarn dependency")
                block[section].append(tokens[0] + "@" + tokens[1])
            elif line.startswith("  ") and not line.startswith("   "):
                if line.strip().endswith(":"):
                    section = line.strip()[:-1]
                    require(section in ("dependencies", "optionalDependencies"), "Unknown Yarn section")
                else:
                    section = None
                    tokens = shlex.split(line.strip(), comments=False)
                    require(len(tokens) >= 2 and tokens[0] in ("version", "resolved", "integrity"),
                            "Unknown Yarn scalar")
                    require(tokens[0] not in block, "Duplicate Yarn scalar")
                    require(tokens[0] == "integrity" or len(tokens) == 2, "Invalid Yarn scalar")
                    block[tokens[0]] = " ".join(tokens[1:])
            else:
                raise ValueError("Invalid Yarn indentation")
    require(bool(blocks), "Empty Yarn lock")
    return blocks


def npm_name(selector: str) -> str:
    if "@npm:" in selector:
        selector = selector.split("@npm:", 1)[1]
    index = selector.find("@", 1)
    require(index > 0, "Unversioned npm selector: " + selector)
    return selector[:index]


def add_yarn(inventory: Inventory, source: str, data: bytes) -> None:
    blocks = yarn_blocks(data)
    selectors = {}
    for block in blocks:
        names = {npm_name(selector) for selector in block["selectors"]}
        require(len(names) == 1, "Conflicting npm alias targets")
        name = names.pop()
        resolved = block["resolved"]
        git = re.fullmatch(r"https://codeload.github.com/([^/]+)/([^/]+)/tar.gz/([0-9a-f]{40})", resolved)
        if git:
            ref = inventory.library("github", git[2].lower(), git[3], source,
                                    "JS browser-test tooling fork", group=git[1].lower(),
                                    manifest_version=block["version"],
                                    integrity="commit pinned; archive digest absent from lock")
        else:
            require(resolved.startswith(("https://registry.yarnpkg.com/", "https://registry.npmjs.org/")),
                    "Unmodeled npm origin: " + resolved)
            hashes = []
            for sri in block.get("integrity", "").split():
                algorithm, encoded = sri.split("-", 1)
                require(algorithm in ("sha256", "sha512"), "Unsupported Yarn hash algorithm")
                raw = base64.b64decode(encoded, validate=True)
                hashes.append(hash_value("SHA-" + algorithm[3:], raw.hex()))
            require(bool(hashes), "Registry Yarn entry lacks a strong integrity hash")
            group, package = name.split("/", 1) if name.startswith("@") else ("", name)
            ref = inventory.library("npm", package, block["version"], source,
                                    "JS/Wasm build, test and sample inventory", group=group, hashes=hashes)
        inventory.add({**inventory.components[ref], "properties": properties(
            yarn_selectors=json.dumps(sorted(block["selectors"]), separators=(",", ":"))),
            "externalReferences": [{"type": "distribution", "url": resolved}]})
        for selector in block["selectors"]:
            require(selector not in selectors, "Duplicate Yarn selector: " + selector)
            selectors[selector] = ref
        block["ref"] = ref
    for block in blocks:
        children = []
        for selector in block["dependencies"] + block["optionalDependencies"]:
            require(selector in selectors, "Unresolved Yarn dependency: " + selector)
            children.append(selectors[selector])
        inventory.link(block["ref"], children)
        if block["optionalDependencies"]:
            component = inventory.components[block["ref"]]
            inventory.add({**component, "properties": properties(optional_dependencies=json.dumps(
                sorted(block["optionalDependencies"]), separators=(",", ":")))})


def add_python(inventory: Inventory, source: str, data: bytes) -> None:
    pattern = re.compile(r"([a-zA-Z0-9][a-zA-Z0-9._-]*)==([0-9][a-zA-Z0-9_.+!-]*) "
                         r"--hash=sha256:([0-9a-f]{64})")
    seen = set()
    for line in data.decode("utf-8").splitlines():
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        match = pattern.fullmatch(line.strip())
        require(match is not None, "Expected exact Python pin and one SHA-256")
        name = re.sub(r"[-_.]+", "-", match[1]).lower()
        require(name not in seen, "Duplicate Python pin")
        seen.add(name)
        inventory.library("pypi", name, match[2], source,
                          "documentation build; Linux x64 CPython 3.12",
                          hashes=[hash_value("SHA-256", match[3])])
    require(bool(seen), "Empty Python lock")


def generate(source: Path) -> dict:
    check_metadata(source)
    inventory = Inventory()
    inputs = []
    for paths, reader in ((MAVEN, add_maven), (CARGO, add_cargo), (YARN, add_yarn), (PYTHON, add_python)):
        for relative in paths:
            data = (source / relative).read_bytes()
            inputs.append({"path": relative, "sha256": hashlib.sha256(data).hexdigest()})
            reader(inventory, relative, data)
    inputs.sort(key=lambda item: item["path"])
    components = []
    for ref, component in sorted(inventory.components.items()):
        component["properties"] = sorted(component["properties"], key=lambda p: (p["name"], p["value"]))
        if component["type"] == "file":
            parent = next(p["value"] for p in component["properties"] if p["name"] == PREFIX + "artifact-of")
            inventory.components[parent].setdefault("components", []).append(component)
        else:
            components.append(component)
    for component in components:
        if "components" in component:
            component["components"].sort(key=lambda item: item["bom-ref"])
    ref = "urn:nativecmpkit:dependency-inventory"
    return {
        "$schema": "http://cyclonedx.org/schema/bom-1.5.schema.json",
        "bomFormat": "CycloneDX", "specVersion": "1.5", "version": 1,
        "metadata": {
            "component": {"type": "application", "name": "NativeCmpKit dependency inventory", "bom-ref": ref},
            "tools": [{"vendor": "NativeCmpKit", "name": "generate_sbom.py", "version": "1"}],
            "properties": properties(
                input_sha256=json.dumps(inputs, sort_keys=True, separators=(",", ":")),
                scope="Accepted dependency inventory, not a packaged release SBOM",
                graph_coverage="Cargo and Yarn lock edges; Maven artifact nesting; Maven/Python edges unavailable",
                exclusions="SDK/tool distributions and KGP embedded Wasm tooling are not standalone lock inputs"),
        },
        "components": components,
        "dependencies": [{"ref": parent, "dependsOn": sorted(children)}
                         for parent, children in sorted(inventory.edges.items())],
        "compositions": [{"aggregate": "incomplete", "assemblies": [ref]}],
    }


def serialize(document: dict) -> bytes:
    return (json.dumps(document, indent=2, sort_keys=True, ensure_ascii=False) + "\n").encode("utf-8")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=ROOT)
    parser.add_argument("--output", type=Path, default=Path("docs/development/sbom-20261204.cdx.json"))
    parser.add_argument("--check", action="store_true", help="Compare bytes without modifying the output")
    args = parser.parse_args(argv)
    try:
        document = generate(args.source)
        content = serialize(document)
        if args.check:
            require(args.output.read_bytes() == content, "SBOM is stale; regenerate from reviewed inputs")
        else:
            args.output.parent.mkdir(parents=True, exist_ok=True)
            args.output.write_bytes(content)
        print(json.dumps({"operation": "check" if args.check else "generate",
                          "components": len(document["components"]),
                          "maven_artifacts": sum(len(c.get("components", [])) for c in document["components"]),
                          "dependency_records": len(document["dependencies"]),
                          "sha256": hashlib.sha256(content).hexdigest()}, sort_keys=True))
        return 0
    except (OSError, ValueError, KeyError) as error:
        print("SBOM error: " + str(error), file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
