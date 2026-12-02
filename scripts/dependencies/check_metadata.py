#!/usr/bin/env python3
"""Check installed Gradle SHA256 policies without invoking Gradle."""
import argparse
import json
from pathlib import Path
import sys

import integrity_model as m


def parse_metadata(content: bytes) -> dict:
    # A UTF-16 document can hide a DTD from the fixture parser's byte scan.
    # Require UTF-8 before using that parser for installed trust policy.
    try:
        source = content.decode("utf-8-sig")
    except UnicodeDecodeError as failure:
        raise m.IntegrityError("Verification XML must be UTF-8") from failure
    m.require("\0" not in source, "Verification XML must be UTF-8")
    return m.parse_metadata(content)


def check_metadata(source: Path) -> dict:
    """Check installed checksum policy files, without resolving or downloading dependencies."""
    paths = {build_root: m.metadata_path(build_root) for build_root in (".", "convention-plugins")}
    missing_files = [relative for relative in paths.values() if not m.confined(source, relative).exists()]
    m.require(not missing_files, f"Required integrity paths are missing: {', '.join(missing_files)}")
    entries = {}
    files = {}
    for build_root, relative in paths.items():
        content = m.read_regular(m.confined(source, relative, must_exist=True), m.MAX_XML)
        policy = parse_metadata(content)
        m.require(policy, f"Verification metadata contains no artifact hashes: {relative}")
        entries[build_root] = policy
        files[relative] = {"artifacts": len(policy), "sha256": m.sha256_bytes(content)}
    root, convention = entries["."], entries["convention-plugins"]
    missing = convention.keys() - root.keys()
    m.require(not missing, f"Composite verification metadata is missing {len(missing)} standalone convention artifact(s)")
    m.merge_metadata([root, convention])
    return {"operation": "check-metadata", "files": files,
            "standalone_is_subset": True, "dependency_graph_verified": False,
            "independent_trust_reviewed": False}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, required=True)
    args = parser.parse_args()
    try:
        print(json.dumps(check_metadata(args.source), indent=2, sort_keys=True))
        return 0
    except (m.IntegrityError, OSError) as failure:
        message = str(failure) if isinstance(failure, m.IntegrityError) else "Local filesystem failure"
        print(json.dumps({"operation": "check-metadata", "error": message}), file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
