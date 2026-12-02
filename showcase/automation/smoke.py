#!/usr/bin/env python3
"""Drive one deterministic NativeCmpKit showcase smoke flow on a live session.

This is the first end-to-end proof used before the wider tour. It uses the
pinned ui-test-actions Python client from the same commit as the runner.

    python3 showcase/automation/smoke.py \
      --client-dir /path/to/ui-test-actions \
      --connection live/connection.json \
      --token-file /private/token \
      --output screenshots/_smoke/android

The token file is private and must never be committed.
"""

from __future__ import annotations

import argparse
import json
from datetime import datetime, timezone
from pathlib import Path

import tour


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--client-dir", type=Path, required=True)
    parser.add_argument("--connection", type=Path, required=True)
    parser.add_argument("--token-file", type=Path, required=True)
    parser.add_argument("--access-file", type=Path, help="Private access file if required by the session")
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--platform", choices=("android", "ios"), required=True)
    args = parser.parse_args()

    LiveUI = tour.load_client(args.client_dir)
    ui = LiveUI.open(args.connection, args.token_file, args.access_file)
    identity = ui.identify()
    capabilities = ui.capabilities()
    args.output.mkdir(parents=True, exist_ok=True)

    record = {
        "captured_at": datetime.now(timezone.utc).isoformat(),
        "target": identity.get("target"),
        "session": identity.get("id"),
        "commands": sorted(capabilities.get("commands", [])),
        "screenshots": [],
    }

    def shot(name: str) -> None:
        path = args.output / name
        path.write_bytes(ui.screenshot())
        record["screenshots"].append({"name": name, "bytes": path.stat().st_size})
        print(f"captured {path}")

    if not tour.home_visible(ui):
        ui.action("app.restart", {"id": tour.APP_ID})
    tour.find(ui, {"text_contains": "component screens"}, timeout_ms=10000)
    shot("01-home.png")
    tour.open_screen(ui, "Adaptive Buttons", use_search=args.platform == "android")
    shot("02-buttons.png")

    # Interact with the production button and confirm the visible counter changes.
    tour.click_text(ui, "Clicked 0 times")
    shot("03-buttons-after-tap.png")
    tour.find(ui, {"text_contains": "Clicked 1 times"}, timeout_ms=5000)

    tour.back(ui, args.platform)
    tour.find(ui, {"text_contains": "component screens"})
    shot("04-home-after-back.png")

    (args.output / "smoke.json").write_text(json.dumps(record, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"ok": True, "screenshots": len(record["screenshots"])}))


if __name__ == "__main__":
    main()
