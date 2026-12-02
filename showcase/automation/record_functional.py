#!/usr/bin/env python3
"""Record functional flow results into the coverage manifest."""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from generate_coverage import render  # noqa: E402

FLOW_ROWS = {
    "buttons": ["UI-BUTTON-001"],
    "switch": ["UI-SWITCH-001"],
    "clickable": ["UI-CLICK-001"],
    "slider": ["UI-SLIDER-001"],
    "dropdown": ["UI-MENU-001"],
    "alert-cancel": ["UI-ALERT-001"],
    "alert-confirm": ["UI-ALERT-001"],
    "alert-progress": ["UI-ALERT-PROGRESS"],
    "alert-text-field": ["UI-ALERT-003", "UI-ALERT-005"],
    "action-sheet": ["UI-ALERT-004", "UI-ALERT-006"],
    "sheet": ["UI-SHEET-001", "UI-SHEET-003"],
    "sheet-veto": ["UI-SHEET-002"],
    "date-display": ["UI-DATE-006"],
    "webview-js": ["WEB-006"],
    "topbar": ["UI-BAR-002"],
    "toolbar": ["UI-BAR-004"],
    "navbar": ["UI-BAR-003"],
    "scaffold-tab": ["UI-BAR-001", "UI-BAR-008"],
    "icons-category": ["UI-ICON-004"],
    "geo-math": ["GEO-001"],
    "nav-restore": ["NAV-003", "NAV-004"],
    "liquidglass": ["UI-LIQUID-001", "UI-LIQUID-002", "UI-LIQUID-003", "UI-LIQUID-004"],
    "webview": ["WEB-001", "WEB-002", "WEB-003", "WEB-004", "WEB-005"],
    "permissions-bulk-deny": ["PERM-BULK-001"],
    "file-picker": ["IO-PICK-001"],
    "image-picker": ["IO-COIL-001"],
    "share-sheet": ["SHARE-001"],
    "camera": ["IO-CAMERA-001"],
    "file-saver": ["IO-SAVE-002"],
    "permission-camera": ["PERM-SINGLE-001"],
    "time-24h": ["UI-TIME-002"],
    "date-bounds": ["UI-DATE-004"],
    "limitations": ["UI-PROGRESS-003", "UI-FAB-001", "PERM-STUB-001", "NAV-002",
                    "GEO-002", "EXCL-MAPS-001", "EXCL-MEDIA-001", "EXCL-NOTIF-001"],
}


DEVICES = {
    "android": ("api35-phone", "api35-tablet"),
    "ios": ("iphone-simulator", "ipad-simulator"),
}


def validate_device(result, platform, tablet, allow_device=False):
    if result.get("platform") != platform:
        raise SystemExit(f"Expected {platform} results, found {result.get('platform')!r}")
    device = result.get("device")
    expected = DEVICES[platform][tablet]
    if device == expected:
        return
    known_devices = {name for classes in DEVICES.values() for name in classes}
    if not allow_device or not device or device in known_devices:
        raise SystemExit(f"Expected {expected} results, found {device!r}")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--coverage", type=Path, default=Path("showcase/coverage.json"))
    parser.add_argument("--functional", type=Path, required=True)
    parser.add_argument("--platform", choices=("android", "ios"), required=True)
    parser.add_argument("--run", required=True)
    parser.add_argument("--attempt", default="1")
    parser.add_argument("--job", required=True)
    parser.add_argument("--allow-device", action="store_true")
    parser.add_argument("--tablet-rows", action="store_true")
    parser.add_argument("--flows", default="")
    args = parser.parse_args()

    result = json.loads(args.functional.read_text(encoding="utf-8"))
    validate_device(result, args.platform, args.tablet_rows, args.allow_device)
    document = json.loads(args.coverage.read_text(encoding="utf-8"))
    rows = {row["id"]: row for row in document["rows"]}
    only_flows = {item.strip() for item in args.flows.split(",") if item.strip()}
    for flow in result.get("flows", []):
        if only_flows and flow["id"] not in only_flows:
            continue
        if flow["status"] not in ("passed", "failed", "blocked"):
            continue
        for row_id in FLOW_ROWS.get(flow["id"], []):
            row = rows[row_id]
            if args.tablet_rows and row.get("windowClass") != "tablet":
                continue
            if not args.tablet_rows and row.get("windowClass") == "tablet":
                continue
            execution = row["execution"][args.platform]
            if execution["status"] == "not-applicable":
                continue
            execution["status"] = flow["status"]
            if flow["status"] == "passed" and (row.get("defect") or {}).get("platform") == args.platform:
                row["defect"] = None
            execution["run"] = args.run
            execution["attempt"] = args.attempt
            execution["job"] = args.job
            execution["device"] = result.get("device")
            if flow.get("after"):
                row["screenshot"][args.platform] = flow["after"]
            entries = [
                item for item in row.setdefault("functional", [])
                if (item.get("flow"), item.get("platform"), item.get("run"),
                    item.get("attempt"), item.get("job"))
                != (flow["id"], args.platform, args.run, args.attempt, args.job)
            ]
            entries.append({
                "flow": flow["id"],
                "platform": args.platform,
                "status": flow["status"],
                "run": args.run,
                "attempt": args.attempt,
                "job": args.job,
                "before": flow.get("before"),
                "after": flow.get("after"),
                "error": flow.get("error"),
                "reason": flow.get("reason"),
            })
            row["functional"] = entries
    args.coverage.write_text(json.dumps(document, indent=2) + "\n", encoding="utf-8")
    render(document, args.coverage.with_name("COVERAGE.md"))
    print(f"recorded {len(result.get('flows', []))} functional flows")


if __name__ == "__main__":
    main()
