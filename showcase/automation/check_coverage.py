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
from pathlib import Path

STATUSES = {"passed", "failed", "captured", "blocked", "not-applicable", "not-run"}
PLATFORMS = ("android", "ios")
ROOT = Path(__file__).resolve().parents[2]


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--coverage", type=Path, default=ROOT / "showcase/coverage.json")
    parser.add_argument("--root", type=Path, default=ROOT)
    args = parser.parse_args()

    document = json.loads(args.coverage.read_text(encoding="utf-8"))
    rows = document.get("rows", [])
    errors: list[str] = []

    if len(rows) != 88:
        errors.append(f"expected 88 rows, found {len(rows)}")
    ids = [row.get("id") for row in rows]
    if len(set(ids)) != len(ids):
        errors.append("duplicate row ids")
    tablet = [row for row in rows if row.get("windowClass") == "tablet"]
    if len(tablet) != 4:
        errors.append(f"expected 4 tablet rows, found {len(tablet)}")

    for row in rows:
        row_id = row.get("id")
        functional = row.get("functional") or []
        for platform in PLATFORMS:
            execution = row.get("execution", {}).get(platform) or {}
            status = execution.get("status")
            if status not in STATUSES:
                errors.append(f"{row_id}/{platform}: invalid status {status!r}")
                continue
            if status == "passed":
                if not execution.get("run") or not execution.get("job"):
                    errors.append(f"{row_id}/{platform}: passed without run/job")
                if not any(
                    item.get("platform") == platform and item.get("status") == "passed"
                    for item in functional
                ):
                    errors.append(
                        f"{row_id}/{platform}: passed without a functional assertion"
                    )
                path = (row.get("screenshot") or {}).get(platform)
                if path and not (args.root / path).exists():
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
                if path and not (args.root / path).exists():
                    errors.append(f"{row_id}/{platform}: missing screenshot {path}")

    for message in errors:
        print(f"FAIL {message}")
    print(f"coverage rows: {len(rows)}, tablet rows: {len(tablet)}, errors: {len(errors)}")
    raise SystemExit(1 if errors else 0)


if __name__ == "__main__":
    main()
