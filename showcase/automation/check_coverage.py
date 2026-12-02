#!/usr/bin/env python3
"""Validate the committed coverage contract against its evidence.

Checks that a `passed` row is backed by a functional assertion and a hosted run,
that `captured` rows have an existing screenshot, that failure/blocked rows carry
a reason, and that every row is consistent across platforms. Exit status is
non-zero on any inconsistency.

    python3 showcase/automation/check_coverage.py
"""

from __future__ import annotations

import argparse
import json
import re
from pathlib import Path

STATUSES = {"passed", "failed", "captured", "blocked", "not-applicable", "not-run"}
PLATFORMS = ("android", "ios", "desktop", "web")
ROOT = Path(__file__).resolve().parents[2]


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--coverage", type=Path, default=ROOT / "showcase/coverage.json")
    parser.add_argument("--root", type=Path, default=ROOT)
    args = parser.parse_args()

    document = json.loads(args.coverage.read_text(encoding="utf-8"))
    rows = document.get("rows", [])
    errors: list[str] = []

    if document.get("schemaVersion") != 1 or not rows:
        errors.append("expected schema version 1 and coverage rows")
    entry_point = args.root / document["app"]["entryPoint"]
    if not entry_point.is_file():
        errors.append(f"missing entry point: {entry_point}")
        routes = set()
    else:
        screen_source = entry_point.with_name("navigation") / "Screen.kt"
        routes = set(re.findall(r"^    (\w+)\(\n +title =", screen_source.read_text(encoding="utf-8"), re.M))
    ids = [row.get("id") for row in rows]
    if len(set(ids)) != len(ids):
        errors.append("duplicate row ids")
    tablet = [row for row in rows if row.get("windowClass") == "tablet"]
    if len(tablet) != 4:
        errors.append(f"expected 4 tablet rows, found {len(tablet)}")

    for row in rows:
        row_id = row.get("id")
        if row.get("route") not in routes:
            errors.append(f"{row_id}: unknown sample route {row.get('route')!r}")
        functional = row.get("functional") or []
        for platform in PLATFORMS:
            execution = row.get("execution", {}).get(platform) or {}
            status = execution.get("status")
            if status not in STATUSES:
                errors.append(f"{row_id}/{platform}: invalid status {status!r}")
                continue
            supported = row.get("support", {}).get(platform)
            if supported not in ("supported", "unsupported") or (supported == "unsupported") != (status == "not-applicable"):
                errors.append(f"{row_id}/{platform}: support and execution disagree")
            if status in ("passed", "captured", "failed", "blocked") and not all(
                execution.get(field) for field in ("run", "attempt", "job")
            ):
                errors.append(f"{row_id}/{platform}: {status} without run/attempt/job")
            if status == "passed":
                if not any(
                    item.get("platform") == platform and item.get("status") == "passed"
                    and all(item.get(key) == execution.get(key) for key in ("run", "attempt", "job"))
                    for item in functional
                ):
                    errors.append(
                        f"{row_id}/{platform}: passed without a functional assertion"
                    )
                path = (row.get("screenshot") or {}).get(platform)
                if not path or not (args.root / path).is_file():
                    errors.append(f"{row_id}/{platform}: missing screenshot {path}")
            if status == "failed" and not (
                any(
                    item.get("platform") == platform and item.get("status") == "failed"
                    for item in functional
                )
                or (row.get("defect") or {}).get("platform") == platform
            ):
                errors.append(f"{row_id}/{platform}: failed without recorded evidence")
            if status == "blocked" and not (
                row.get("defect") or row.get("limitations") or functional
            ):
                errors.append(f"{row_id}/{platform}: blocked without a reason")
            if status == "captured":
                path = (row.get("screenshot") or {}).get(platform)
                if not path or not (args.root / path).is_file():
                    errors.append(f"{row_id}/{platform}: missing screenshot {path}")

    for message in errors:
        print(f"FAIL {message}")
    print(f"coverage rows: {len(rows)}, tablet rows: {len(tablet)}, errors: {len(errors)}")
    raise SystemExit(1 if errors else 0)


if __name__ == "__main__":
    main()
