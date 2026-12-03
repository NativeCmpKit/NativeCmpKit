#!/usr/bin/env python3
"""Static consistency checks for the functional flow tables.

No device is needed: this verifies that every flow in functional.py is mapped to
coverage rows (and vice versa), that row IDs exist, and that the named groups
partition the suite.
"""

from __future__ import annotations

import json
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
sys.path.insert(0, str(HERE.parent))

import functional  # noqa: E402
import record_functional  # noqa: E402


def main() -> int:
    coverage = json.loads((HERE.parent / "coverage.json").read_text(encoding="utf-8"))
    rows = {row["id"]: row for row in coverage["rows"]}
    flow_ids = [flow[0] for flow in functional.FLOWS]
    grouped_ids = [flow for group in functional.FLOW_GROUPS.values() for flow in group]
    mapped = record_functional.FLOW_ROWS
    problems: list[str] = []

    for duplicate in {item for item in flow_ids if flow_ids.count(item) > 1}:
        problems.append(f"duplicate flow id: {duplicate}")
    if sorted(grouped_ids) != sorted(flow_ids):
        problems.append("groups must contain every flow exactly once")
    for flow, platform in functional.PLATFORM_ONLY.items():
        if flow not in flow_ids or platform not in record_functional.DEVICES:
            problems.append(f"invalid platform restriction: {flow} ({platform})")

    for flow in flow_ids:
        if flow not in mapped:
            problems.append(f"flow without a coverage mapping: {flow}")

    for flow, row_ids in mapped.items():
        if flow not in flow_ids:
            problems.append(f"mapping for an unknown flow: {flow}")
        for row_id in row_ids:
            if row_id not in rows:
                problems.append(f"{flow}: unknown row {row_id}")

    for row_id, row in rows.items():
        for platform in ("android", "ios"):
            if row["execution"][platform]["status"] == "passed" and not any(
                entry.get("platform") == platform and entry.get("status") == "passed"
                for entry in row.get("functional", [])
            ):
                problems.append(f"{row_id}: {platform} passed without functional evidence")
        for platform in ("android", "ios"):
            status = row["execution"][platform]["status"]
            path = row.get("screenshot", {}).get(platform)
            if status in ("captured", "passed", "failed") and path and not Path(path).exists():
                problems.append(f"{row_id}: {platform} {status} screenshot missing: {path}")

    print(f"flows: {len(flow_ids)}, groups: {len(functional.FLOW_GROUPS)}, mapped flows: {len(mapped)}")
    for problem in problems:
        print(f"ERROR {problem}")
    return 1 if problems else 0


if __name__ == "__main__":
    raise SystemExit(main())
