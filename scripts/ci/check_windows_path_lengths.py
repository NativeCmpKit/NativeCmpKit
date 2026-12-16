#!/usr/bin/env python3
"""Verify that all Git-tracked repository paths stay within Windows-safe length limits.

Ensures out-of-the-box `git clone` on Windows (default `core.longpaths = false`,
MAX_PATH = 260) succeeds cleanly with room for typical clone root directories.
"""

from __future__ import annotations

import argparse
import json
from pathlib import Path
import subprocess
import sys

DEFAULT_MAX_LENGTH = 180


def find_long_paths(paths: list[str], max_length: int = DEFAULT_MAX_LENGTH) -> list[tuple[int, str]]:
    return sorted(
        ((len(path), path) for path in paths if len(path) > max_length),
        key=lambda item: (-item[0], item[1]),
    )


def tracked_paths(repo_root: Path) -> list[str]:
    output = subprocess.check_output(["git", "ls-files", "-z"], cwd=repo_root)
    return [entry.decode("utf-8", errors="surrogateescape") for entry in output.split(b"\0") if entry]


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[2])
    parser.add_argument("--max-length", type=int, default=DEFAULT_MAX_LENGTH)
    args = parser.parse_args()

    paths = tracked_paths(args.root.resolve())
    offenders = find_long_paths(paths, max_length=args.max_length)
    max_observed = max((len(p) for p in paths), default=0)
    summary = {
        "passed": len(offenders) == 0,
        "tracked_files": len(paths),
        "max_allowed": args.max_length,
        "max_observed": max_observed,
        "offender_count": len(offenders),
        "longest_offenders": [{"length": length, "path": path} for length, path in offenders[:20]],
    }
    print(json.dumps(summary, indent=2))
    return 0 if summary["passed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
