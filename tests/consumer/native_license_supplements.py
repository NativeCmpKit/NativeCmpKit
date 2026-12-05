"""Explicit reviewed public VCS material; never fetch, extract, execute or clear legal gates.

The source-controlled catalog is an input to review, not an authenticity attestation.
Collection separately binds its proof bytes to the locked .crate. Artifact inspection
compares the complete external-origin record and proof/text bytes to that same reviewed
catalog, rather than trusting a report boolean or substituting an SPDX template.
"""
from __future__ import annotations

from dataclasses import dataclass
import hashlib
import io
import os
from pathlib import Path
import re
import stat
import tarfile
import tomllib

from verify_artifacts import (CHECKSUM, InvalidArtifact, autodiscovered_license_path,
                              load_json_bytes, relative_notice_path)

CATALOG_RELATIVE = "licenses/native-dependency-supplements"
SCOPE = "Pinned public VCS license material with checksum-bound crate correspondence; not legal clearance"
MAX_FILE_BYTES = 1024 * 1024
MAX_MANIFEST_BYTES = 64 * 1024
MAX_CATALOG_BYTES = 8 * 1024 * 1024
MAX_CRATE_BYTES = 16 * 1024 * 1024
MAX_CRATE_MEMBERS = 50_000
MAX_CRATE_UNCOMPRESSED = 64 * 1024 * 1024
GIT_OID = re.compile(r"[0-9a-f]{40}\Z")
PUBLIC_REPOSITORY = re.compile(r"https://github\.com/[A-Za-z0-9][A-Za-z0-9-]*/[A-Za-z0-9][A-Za-z0-9_.-]*\Z")


def digest(payload: bytes) -> str:
    return hashlib.sha256(payload).hexdigest()


def canonical_path(value) -> str:
    value = relative_notice_path(value)
    if any(ord(character) < 32 for character in value) or ".git" in Path(value).parts:
        raise InvalidArtifact("Invalid public supplement path")
    return value


def reparse_point(value: os.stat_result) -> bool:
    return bool(getattr(value, "st_file_attributes", 0) & stat.FILE_ATTRIBUTE_REPARSE_POINT)


def file_fields(value: os.stat_result, *, compare_birthtime: bool = False) -> tuple[int, ...]:
    timestamp = getattr(value, "st_birthtime_ns", value.st_ctime_ns) if compare_birthtime else value.st_ctime_ns
    return value.st_dev, value.st_ino, value.st_size, value.st_mtime_ns, timestamp, value.st_nlink, value.st_mode


def regular_bytes(root: Path, relative: str, maximum: int = MAX_FILE_BYTES) -> bytes:
    """Hold bounded regular bytes and reject observed links/replacement/mutation.

    This is not a filesystem sandbox against an independently malicious same-UID
    writer. Source/catalog/cache roots must be explicitly public and held by the
    caller; directory identities and the opened file are checked before/after.
    """
    canonical_path(relative)
    root = root.absolute()
    parents = [*reversed(root.parents), root]
    child = root
    for part in Path(relative).parts[:-1]:
        child /= part
        parents.append(child)
    identities = []
    try:
        for parent in parents:
            value = parent.lstat()
            if not stat.S_ISDIR(value.st_mode) or reparse_point(value):
                raise InvalidArtifact("Supplement root/parent is not an unlinked directory")
            identities.append((parent, value.st_dev, value.st_ino))
        path = root / relative
        before = path.lstat()
        if (not stat.S_ISREG(before.st_mode) or reparse_point(before) or before.st_nlink != 1 or
                not 0 < before.st_size <= maximum):
            raise InvalidArtifact("Supplement input must be bounded, nonempty and an unshared regular file")
        descriptor = os.open(path, os.O_RDONLY | getattr(os, "O_NOFOLLOW", 0) | getattr(os, "O_NONBLOCK", 0))
        try:
            stream = os.fdopen(descriptor, "rb")
        except BaseException:
            # No stream received ownership, so its context manager cannot close
            # this descriptor. Construction failure must not leak the raw open.
            os.close(descriptor)
            raise
        with stream:
            opened = os.fstat(stream.fileno())
            # Windows CPython 3.12 can report creation time from lstat and
            # change time from fstat. Compare their common creation timestamp
            # only across APIs. Each same-API comparison keeps its full tuple.
            windows = os.name == "nt"
            if (reparse_point(opened) or
                    file_fields(before, compare_birthtime=windows) != file_fields(opened, compare_birthtime=windows)):
                raise InvalidArtifact("Supplement input was replaced before opening")
            payload = stream.read(maximum + 1)
            after_read = os.fstat(stream.fileno())
            if len(payload) != before.st_size or reparse_point(after_read) or file_fields(opened) != file_fields(after_read):
                raise InvalidArtifact("Supplement input changed or exceeded its bound")
        after = path.lstat()
        if reparse_point(after) or file_fields(before) != file_fields(after):
            raise InvalidArtifact("Supplement input was replaced while reading")
        for parent, device, inode in identities:
            value = parent.lstat()
            if not stat.S_ISDIR(value.st_mode) or reparse_point(value) or (value.st_dev, value.st_ino) != (device, inode):
                raise InvalidArtifact("Supplement input directory changed while reading")
        return payload
    except OSError as error:
        raise InvalidArtifact("Required public supplement input is unavailable") from error


def text_bytes(payload: bytes) -> None:
    try:
        payload.decode("utf-8-sig")
    except UnicodeDecodeError as error:
        raise InvalidArtifact("Supplement text has an unreviewed encoding") from error
    if b"\x00" in payload:
        raise InvalidArtifact("Supplement license material is binary")


def git_blob_oid(payload: bytes) -> str:
    return hashlib.sha1(b"blob " + str(len(payload)).encode("ascii") + b"\0" + payload).hexdigest()


@dataclass(frozen=True)
class Supplement:
    identity: str
    manifest: dict
    contents: dict[str, bytes]

    def license_entries(self, prefix: str) -> list[dict]:
        return [{"path": prefix + record.get("output_path", record["path"]), "bytes": record["bytes"], "sha256": record["sha256"],
                 "origin": {"kind": "pinned-vcs", "repository": self.manifest["repository"],
                            "revision": self.manifest["revision"], "path": record["path"],
                            "git_blob_oid": record["git_blob_oid"]}}
                for record in self.manifest["license_files"]]

    def license_payloads(self, prefix: str) -> dict[str, bytes]:
        return {prefix + record.get("output_path", record["path"]): self.contents[record["catalog_path"]]
                for record in self.manifest["license_files"]}

    def provenance_payloads(self, prefix: str) -> dict[str, bytes]:
        paths = {"manifest.json", *(record["catalog_path"] for record in
                                   self.manifest["crate_files"] + self.manifest["vcs_files"])}
        return {prefix + "provenance/" + path: self.contents[path] for path in sorted(paths)}

    def material_record(self, prefix: str) -> dict:
        return {"kind": "pinned-vcs", "catalog_entry": self.identity,
                "manifest_sha256": digest(self.contents["manifest.json"]),
                "repository": self.manifest["repository"], "revision": self.manifest["revision"],
                "path_in_vcs": self.manifest["path_in_vcs"],
                "provenance_files": [{"path": path, "bytes": len(payload), "sha256": digest(payload)}
                                     for path, payload in self.provenance_payloads(prefix).items()]}


PINNED_ROOT_AUTHORS_MANIFESTS = {
    "r-efi-5.3.0": "5f69329aa9d5c4a459b45bfeb979fe4df6de3b0897b96a28ec47e81012e467d9",
}


def _load_pinned_root_authors_supplement(entry: Path, package: dict, data: dict, raw: bytes) -> Supplement:
    """Strictly pinned root-crate AUTHORS-license supplement; never a general waiver."""
    identity = package["name"] + "-" + package["version"]
    expected_manifest = PINNED_ROOT_AUTHORS_MANIFESTS.get(identity)
    if expected_manifest is None or digest(raw) != expected_manifest:
        raise InvalidArtifact("Unreviewed or modified root-crate AUTHORS supplement")
    keys = {"schema_version", "kind", "package", "repository", "revision", "path_in_vcs",
            "crate_files", "vcs_files", "license_files", "scope", "license_obligations_reviewed"}
    expected_package = {key: package[key] for key in ("name", "version", "checksum", "license")}
    if (not isinstance(data, dict) or set(data) != keys or data["schema_version"] != 5
            or data["kind"] != "root-crate-authors-license-text"
            or data["package"] != expected_package or package["source_kind"] != "crates.io"
            or package["license_file"] is not None or data["path_in_vcs"] != ""
            or data["scope"] != SCOPE or data["license_obligations_reviewed"] is not False
            or not isinstance(data["repository"], str) or not PUBLIC_REPOSITORY.fullmatch(data["repository"])
            or not isinstance(data["revision"], str) or not GIT_OID.fullmatch(data["revision"])):
        raise InvalidArtifact("Pinned root-crate AUTHORS supplement failed contract validation")
    contents, seen_paths = {"manifest.json": raw}, set()
    for kind in ("crate_files", "vcs_files", "license_files"):
        records = data[kind]
        if not isinstance(records, list) or not 1 <= len(records) <= 8:
            raise InvalidArtifact("Supplement proof/text records must be complete and bounded")
        seen_kind = set()
        for record in records:
            fields = {"path", "catalog_path", "bytes", "sha256"}
            if kind != "crate_files":
                fields |= {"git_blob_oid"}
            if kind == "license_files":
                fields |= {"output_path"}
            if not isinstance(record, dict) or set(record) != fields:
                raise InvalidArtifact("Unexpected root-crate supplement record fields")
            path, local = canonical_path(record["path"]), canonical_path(record["catalog_path"])
            if path in seen_kind or local in seen_paths or local == "manifest.json":
                raise InvalidArtifact("Duplicate/overlapping supplement proof/text record")
            seen_kind.add(path)
            seen_paths.add(local)
            payload = regular_bytes(entry, local)
            if len(payload) != record["bytes"] or digest(payload) != record["sha256"]:
                raise InvalidArtifact("Supplement file bytes do not match their reviewed binding")
            if kind != "crate_files" and (not isinstance(record["git_blob_oid"], str)
                    or not GIT_OID.fullmatch(record["git_blob_oid"]) or git_blob_oid(payload) != record["git_blob_oid"]):
                raise InvalidArtifact("Supplement file differs from its immutable Git blob")
            if kind == "license_files":
                output_path = canonical_path(record["output_path"])
                if not autodiscovered_license_path(output_path) or output_path.startswith("provenance/"):
                    raise InvalidArtifact("Supplement output_path is not a license/notice text path")
                text_bytes(payload)
            contents[local] = payload
        if kind == "crate_files" and seen_kind != {".cargo_vcs_info.json", "Cargo.toml", "Cargo.toml.orig"}:
            raise InvalidArtifact("Supplement needs exact crate VCS and both manifest proofs")
        if kind == "vcs_files" and seen_kind != {"Cargo.toml"}:
            raise InvalidArtifact("Root-crate supplement needs exact root VCS manifest")
    crate = {record["path"]: contents[record["catalog_path"]] for record in data["crate_files"]}
    vcs = {record["path"]: contents[record["catalog_path"]] for record in data["vcs_files"]}
    info = load_json_bytes(crate[".cargo_vcs_info.json"])
    if info != {"git": {"sha1": data["revision"]}, "path_in_vcs": ""}:
        raise InvalidArtifact("Crate VCS proof differs from the reviewed commit/path")
    if crate["Cargo.toml.orig"] != vcs["Cargo.toml"]:
        raise InvalidArtifact("Crate original manifest is not the exact VCS root manifest")
    for payload in (crate["Cargo.toml"], crate["Cargo.toml.orig"]):
        original = tomllib.loads(payload.decode("utf-8"))["package"]
        if any(original[key] != expected_package[key] for key in ("name", "version", "license")) or original["repository"] != data["repository"]:
            raise InvalidArtifact("Crate manifest identity/license/origin differs from catalog")
    return Supplement(identity, data, contents)


def load_supplement(catalog: Path, package: dict, *, source_root: Path | None = None) -> Supplement | None:
    """Only the exact requested catalog entry is read; never scan/export other roots."""
    from native_license_objc2_material import SELECTED_NAMES, load_adopted_set
    if package["name"] in SELECTED_NAMES:
        adopted = load_adopted_set(catalog, source_root)
        if adopted:
            selected = adopted.get(package["id"])
            if selected is None or dict(selected.manifest["package"]) != package:
                raise InvalidArtifact("Schema4 supplement differs from the exact requested registry package")
            return selected
    identity = package["name"] + "-" + package["version"]
    canonical_path(identity)
    entry = catalog / identity
    if not entry.exists() and not entry.is_symlink():
        return None
    raw = regular_bytes(entry, "manifest.json", MAX_MANIFEST_BYTES)
    data = load_json_bytes(raw)
    if isinstance(data, dict) and type(data.get("schema_version")) is int and data["schema_version"] == 3:
        # Explicit legacy format, not relaxation of v1's three Cargo VCS proofs.
        from native_license_legacy_winapi import load_legacy
        return load_legacy(entry, package, data, raw)
    if isinstance(data, dict) and type(data.get("schema_version")) is int and data["schema_version"] == 5:
        return _load_pinned_root_authors_supplement(entry, package, data, raw)
    keys = {"schema_version", "package", "repository", "revision", "path_in_vcs", "crate_files",
            "vcs_files", "license_files", "scope", "license_obligations_reviewed"}
    expected_package = {key: package[key] for key in ("name", "version", "checksum", "license")}
    if not isinstance(data, dict) or set(data) != keys or type(data["schema_version"]) is not int or data["schema_version"] != 1:
        raise InvalidArtifact("Expected exact public VCS supplement schema")
    if data["package"] != expected_package or package["source_kind"] != "crates.io" or package["license_file"] is not None:
        raise InvalidArtifact("Supplement does not match the exact registry package/checksum/license contract")
    if data["scope"] != SCOPE or data["license_obligations_reviewed"] is not False:
        raise InvalidArtifact("Supplement cannot assert legal clearance")
    if not isinstance(data["repository"], str) or not PUBLIC_REPOSITORY.fullmatch(data["repository"]):
        raise InvalidArtifact("Supplement origin must be a canonical public GitHub repository")
    if not isinstance(data["revision"], str) or not GIT_OID.fullmatch(data["revision"]):
        raise InvalidArtifact("Supplement requires an immutable VCS commit")
    path_in_vcs = canonical_path(data["path_in_vcs"])
    contents, seen_paths = {"manifest.json": raw}, set()
    for kind in ("crate_files", "vcs_files", "license_files"):
        records = data[kind]
        if not isinstance(records, list) or not 1 <= len(records) <= 8:
            raise InvalidArtifact("Supplement proof/text records must be complete and bounded")
        seen_kind = set()
        for record in records:
            fields = {"path", "catalog_path", "bytes", "sha256"} | ({"git_blob_oid"} if kind != "crate_files" else set())
            if not isinstance(record, dict) or set(record) != fields:
                raise InvalidArtifact("Unexpected supplement file record fields")
            path, local = canonical_path(record["path"]), canonical_path(record["catalog_path"])
            if path in seen_kind or local in seen_paths or local == "manifest.json":
                raise InvalidArtifact("Duplicate/overlapping supplement proof/text record")
            seen_kind.add(path)
            seen_paths.add(local)
            if type(record["bytes"]) is not int or not 0 < record["bytes"] <= MAX_FILE_BYTES:
                raise InvalidArtifact("Invalid supplement text/proof byte count")
            if not isinstance(record["sha256"], str) or not CHECKSUM.fullmatch(record["sha256"]):
                raise InvalidArtifact("Supplement requires complete SHA256 file bindings")
            payload = regular_bytes(entry, local)
            if len(payload) != record["bytes"] or digest(payload) != record["sha256"]:
                raise InvalidArtifact("Supplement file bytes do not match their reviewed binding")
            if kind != "crate_files" and (not isinstance(record["git_blob_oid"], str)
                    or not GIT_OID.fullmatch(record["git_blob_oid"]) or git_blob_oid(payload) != record["git_blob_oid"]):
                raise InvalidArtifact("Supplement file differs from its immutable Git blob")
            if kind == "license_files":
                if not autodiscovered_license_path(path) or path.startswith("provenance/"):
                    raise InvalidArtifact("Supplement is not a license/notice text path")
                text_bytes(payload)
            contents[local] = payload
        if kind == "crate_files" and seen_kind != {".cargo_vcs_info.json", "Cargo.toml", "Cargo.toml.orig"}:
            raise InvalidArtifact("Supplement needs exact crate VCS and both manifest proofs")
        if kind == "vcs_files" and seen_kind != {"Cargo.toml", path_in_vcs + "/Cargo.toml"}:
            raise InvalidArtifact("Supplement needs exact root and package VCS manifests")
    if sum(map(len, contents.values())) > MAX_CATALOG_BYTES:
        raise InvalidArtifact("Supplement material exceeds its aggregate bound")
    crate = {record["path"]: contents[record["catalog_path"]] for record in data["crate_files"]}
    vcs = {record["path"]: contents[record["catalog_path"]] for record in data["vcs_files"]}
    info = load_json_bytes(crate[".cargo_vcs_info.json"])
    if info != {"git": {"sha1": data["revision"]}, "path_in_vcs": path_in_vcs}:
        raise InvalidArtifact("Crate VCS proof differs from the reviewed commit/path")
    if crate["Cargo.toml.orig"] != vcs[path_in_vcs + "/Cargo.toml"]:
        raise InvalidArtifact("Crate original manifest is not the exact VCS package manifest")
    try:
        for payload in (crate["Cargo.toml"], crate["Cargo.toml.orig"]):
            original = tomllib.loads(payload.decode("utf-8"))["package"]
            if any(original[key] != expected_package[key] for key in ("name", "version", "license")) or original["repository"] != data["repository"]:
                raise InvalidArtifact("Crate manifest identity/license/origin differs from catalog")
        root_package = tomllib.loads(vcs["Cargo.toml"].decode("utf-8"))["package"]
        if root_package["license"] != expected_package["license"] or root_package["repository"] != data["repository"]:
            raise InvalidArtifact("Shared root license/origin differs from the explicit package contract")
    except (UnicodeDecodeError, tomllib.TOMLDecodeError, KeyError, TypeError) as error:
        raise InvalidArtifact("Supplement manifests need a separately reviewed inheritance/format decision") from error
    return Supplement(identity, data, contents)


def load_supplements(catalog: Path, packages: list[dict], *, source_root: Path | None = None) -> dict[str, Supplement]:
    """Hold the finite active index once; old v1/schema3 entries stay unchanged."""
    from native_license_objc2_material import SELECTED_NAMES, load_adopted_set
    registry = [package for package in packages if package["source_kind"] == "crates.io"]
    adopted = load_adopted_set(catalog, source_root) if any(package["name"] in SELECTED_NAMES for package in registry) else {}
    result = {}
    for package in registry:
        if adopted and package["name"] in SELECTED_NAMES:
            selected = adopted.get(package["id"])
            if selected is None or dict(selected.manifest["package"]) != package:
                raise InvalidArtifact("Schema4 supplement differs from the exact requested registry package")
        else:
            selected = load_supplement(catalog, package, source_root=source_root)
        if selected is not None:
            if package["id"] in result:
                raise InvalidArtifact("Duplicate requested supplement identity")
            result[package["id"]] = selected
    return result


def verify_crate_correspondence(path: Path, supplement: Supplement) -> None:
    """Recheck captured exact .crate bytes; fallback cannot hide checksum/link/path errors."""
    if supplement.manifest.get("schema_version") == 4:
        from native_license_objc2_material import AdoptedObjc2Supplement, verify_archive
        if not isinstance(supplement, AdoptedObjc2Supplement):
            raise InvalidArtifact("Unreviewed active schema4 implementation")
        verify_archive(path, supplement)
        return
    if supplement.manifest.get("schema_version") == 3:
        from native_license_legacy_winapi import LegacyWinapiSupplement, verify_archive
        if not isinstance(supplement, LegacyWinapiSupplement):
            raise InvalidArtifact("Unreviewed legacy supplement implementation")
        verify_archive(path, supplement)
        return
    raw = regular_bytes(path.parent, path.name, MAX_CRATE_BYTES)
    if digest(raw) != supplement.manifest["package"]["checksum"]:
        raise InvalidArtifact("Supplement crate differs from its locked checksum")
    expected = {record["path"]: supplement.contents[record["catalog_path"]]
                for record in supplement.manifest["crate_files"]}
    seen, found, total = set(), set(), 0
    with tarfile.open(fileobj=io.BytesIO(raw), mode="r:gz") as archive:
        for index, member in enumerate(archive):
            total += member.size
            if index >= MAX_CRATE_MEMBERS or total > MAX_CRATE_UNCOMPRESSED or member.size < 0:
                raise InvalidArtifact("Supplement crate exceeds entry/uncompressed bound")
            canonical_path(member.name)
            parts = Path(member.name).parts
            if not parts or parts[0] != supplement.identity:
                raise InvalidArtifact("Supplement crate member has a foreign package prefix")
            if member.isdir():
                continue
            if len(parts) < 2 or not member.isfile():
                raise InvalidArtifact("Supplement crate includes a nonregular member")
            relative = Path(*parts[1:]).as_posix()
            if relative in seen:
                raise InvalidArtifact("Duplicate supplement crate member")
            seen.add(relative)
            if relative in expected:
                if member.size != len(expected[relative]) or member.size > MAX_FILE_BYTES:
                    raise InvalidArtifact("Supplement crate proof has different byte counts")
                stream = archive.extractfile(member)  # Bounded read only; never extract to disk.
                if stream is None:
                    raise InvalidArtifact("Supplement crate proof is unreadable")
                with stream:
                    payload = stream.read(MAX_FILE_BYTES + 1)
                if payload != expected[relative]:
                    raise InvalidArtifact("Supplement proof differs from the locked .crate bytes")
                found.add(relative)
    if found != set(expected):
        raise InvalidArtifact("Supplement crate correspondence proof is incomplete")
