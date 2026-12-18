#!/usr/bin/env python3
"""Physical iPhone multi-issue and limitation verification runner over Tailscale.

Drives the live ui-test-actions session (ios_backend=native via RemotePhysicalIosDriver)
against an already-installed Nativra Debug build on a real iPhone.
"""

from __future__ import annotations

import argparse
from datetime import datetime, timezone
import json
from pathlib import Path
import sys
import time

REPO_ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(REPO_ROOT / "showcase" / "automation"))
import tour  # noqa: E402


def snapshot_tree(ui) -> dict:
    try:
        result = ui.action("tree.snapshot", {"include_hidden": False, "limit": 600}).get("result", {})
    except Exception as exc:  # noqa: BLE001
        return {"error": repr(exc), "node_count": 0, "visible_labeled": 0, "labels": []}
    nodes = result.get("nodes", [])
    labels = []
    for node in nodes:
        if node.get("visible") is False or node.get("occluded"):
            continue
        text = (node.get("label") or node.get("text") or node.get("name") or "").strip()
        if text:
            labels.append({
                "role": node.get("role"),
                "text": text[:300],
                "bounds": node.get("bounds"),
                "id": node.get("accessibility_id"),
            })
    return {"node_count": len(nodes), "visible_labeled": len(labels), "labels": labels[:150]}


def capture(ui, out_dir: Path, name: str, record: dict) -> dict:
    time.sleep(0.8)
    png_path = out_dir / f"{name}.png"
    tree_path = out_dir / f"{name}.tree.json"
    png_path.parent.mkdir(parents=True, exist_ok=True)
    png = ui.screenshot()
    png_path.write_bytes(png)
    tree = snapshot_tree(ui)
    tree_path.write_text(json.dumps(tree, indent=2) + "\n", encoding="utf-8")
    record["captures"].append({
        "name": name,
        "png": png_path.name,
        "bytes": len(png),
        "visible_labeled": tree.get("visible_labeled", 0),
    })
    print(f"captured {name} ({len(png)} bytes, {tree.get('visible_labeled', 0)} labeled nodes)", flush=True)
    return tree


def visible_texts(tree: dict) -> list[str]:
    return [item.get("text", "") for item in tree.get("labels", []) if item.get("text")]


def tap_ios27_location_allow(ui) -> None:
    """Tap 'Allow While Using App' on the iOS 27 3-button CoreLocation SpringBoard alert."""
    w, h = tour.screen_size(ui)
    # Verified directly from 03b-geo-tracking-live.png on iPhone18,3 (402x874, iOS 27.0.1):
    # Allow While Using App pill sits horizontally centered at y ≈ 0.738 * height.
    ui.action("pointer.click", {"x": int(w * 0.50), "y": int(h * 0.738)})
    time.sleep(1.5)


def tap_ios27_standard_allow(ui) -> None:
    """Tap 'Allow' / 'OK' on standard 2-button iOS 27 SpringBoard permission alert if present."""
    w, h = tour.screen_size(ui)
    # Standard iOS 27 Liquid Glass 2-button alert has Don't Allow (left) / Allow (right) near y ≈ 0.56 * h.
    ui.action("pointer.click", {"x": int(w * 0.68), "y": int(h * 0.555)})
    time.sleep(1.2)


def click_scenario_run(ui, scenario_title: str, max_scrolls: int = 16) -> bool:
    """Scroll to and tap the 'Run: <scenario_title>' button inside PhysicalDeviceHarness."""
    button_label = f"Run: {scenario_title}"
    try:
        tour.click_text_scroll(ui, button_label, scrolls=max_scrolls)
        return True
    except Exception as exc:  # noqa: BLE001
        print(f"click_scenario_run({button_label!r}) fallback after: {exc}", flush=True)
    # Scroll back to top and retry once in case we passed it
    for _ in range(6):
        tour.scroll_list(ui, -30)
        time.sleep(0.35)
    try:
        tour.click_text_scroll(ui, button_label, scrolls=max_scrolls)
        return True
    except Exception:
        return False


def scroll_to_diagnostic_log(ui, max_scrolls: int = 12) -> dict:
    for _ in range(max_scrolls):
        tree = snapshot_tree(ui)
        texts = visible_texts(tree)
        if any("Diagnostic Log" in t or "observed-status" in t or "[request]" in t or "[callback]" in t for t in texts):
            return tree
        tour.scroll_list(ui, 35)
        time.sleep(0.45)
    return snapshot_tree(ui)


def safe_back_home(ui) -> None:
    try:
        tour.back(ui, "ios")
        if tour.home_visible(ui):
            tour.scroll_to_top(ui)
            return
    except Exception:
        pass
    ui.action("app.restart", {"id": tour.APP_ID})
    tour.find(ui, {"text_contains": "component screens"}, timeout_ms=15000)
    tour.scroll_to_top(ui)


def open_from_top(ui, title: str) -> None:
    if not tour.home_visible(ui):
        safe_back_home(ui)
    tour.scroll_to_top(ui)
    tour.open_screen(ui, title, use_search=False)


def run_suite(name: str, issues: list[int], record: dict, fn) -> None:
    print(f"=== Physical iPhone Suite: {name} ===", flush=True)
    entry = {"suite": name, "issues": issues, "status": "passed", "details": {}}
    try:
        fn(entry["details"])
    except Exception as exc:  # noqa: BLE001
        entry["status"] = "failed"
        entry["error"] = repr(exc)
        print(f"FAILED {name}: {exc}", file=sys.stderr, flush=True)
    record["suites"].append(entry)


def verify_geo_live_tracking(ui, out_dir: Path, record: dict, details: dict) -> None:
    open_from_top(ui, "Geo Maths")
    tree0 = capture(ui, out_dir, "03a-geo-initial", record)
    texts0 = visible_texts(tree0)
    details["initial_texts"] = texts0[:25]
    if not any("Capability: Foreground" in t for t in texts0):
        raise AssertionError(f"Expected iOS Foreground location capability, got {texts0[:15]}")
    try:
        tour.click_first(ui, ["Request & Track", "Start Tracking"])
    except Exception:
        tour.scroll_list(ui, 30)
        tour.click_first(ui, ["Request & Track", "Start Tracking"])
    time.sleep(2.0)
    # Tap Allow While Using App on iOS 27 Location prompt if shown
    t_prompt = snapshot_tree(ui)
    if not any("Phase: Tracking" in s for s in visible_texts(t_prompt)):
        tap_ios27_location_allow(ui)
    # Wait up to 8s for live GPS fix
    for _ in range(8):
        time.sleep(1.0)
        tx = visible_texts(snapshot_tree(ui))
        if any("Fix:" in s for s in tx):
            break
        if any("Start Tracking" in s for s in tx) and not any("Phase: Tracking" in s for s in tx):
            try:
                tour.click_text(ui, "Start Tracking")
            except Exception:
                pass
    tree1 = capture(ui, out_dir, "03b-geo-tracking-live", record)
    # Redact exact lat/lon from summary JSON while proving fix presence + accuracy/phase
    live_texts = visible_texts(tree1)
    details["has_live_fix"] = any("Fix:" in s for s in live_texts)
    details["phase_and_accuracy"] = [
        s for s in live_texts
        if any(k in s for k in ("Capability:", "Start result:", "Accuracy:", "Error:"))
    ]
    try:
        tour.click_text(ui, "Stop Tracking")
        time.sleep(1.0)
        tree2 = capture(ui, out_dir, "03c-geo-stopped", record)
        details["stopped_phase"] = [s for s in visible_texts(tree2) if "Capability:" in s or "Phase:" in s]
    except Exception as exc:  # noqa: BLE001
        details["stop_note"] = repr(exc)
    safe_back_home(ui)


def verify_physical_wifi(ui, out_dir: Path, record: dict, details: dict) -> None:
    open_from_top(ui, "Physical Wi-Fi & Local Network")
    tree0 = capture(ui, out_dir, "04a-wifi-passive", record)
    details["passive_texts"] = visible_texts(tree0)[:25]
    details["ran_passive"] = click_scenario_run(ui, "Passive Status Check")
    time.sleep(1.2)
    details["ran_request"] = click_scenario_run(ui, "Explicit Wi-Fi Permission Request")
    time.sleep(2.0)
    capture(ui, out_dir, "04b1-wifi-prompt-or-result", record)
    tap_ios27_standard_allow(ui)
    time.sleep(2.5)
    tree1 = capture(ui, out_dir, "04b2-wifi-after-request", record)
    details["after_request_texts"] = visible_texts(tree1)[:25]
    details["ran_overlap"] = click_scenario_run(ui, "Alias Overlap Test — simultaneous")
    time.sleep(2.5)
    details["ran_dispose"] = click_scenario_run(ui, "Disposal / Remount Owner Test")
    time.sleep(3.5)
    scroll_to_diagnostic_log(ui)
    tree_log = capture(ui, out_dir, "04e-wifi-diagnostics", record)
    details["diagnostic_log_lines"] = visible_texts(tree_log)[:60]
    safe_back_home(ui)


def verify_physical_bluetooth(ui, out_dir: Path, record: dict, details: dict) -> None:
    open_from_top(ui, "Physical Bluetooth Verification")
    tree0 = capture(ui, out_dir, "05a-ble-passive", record)
    details["passive_texts"] = visible_texts(tree0)[:25]
    details["ran_passive"] = click_scenario_run(ui, "Passive Status Check")
    time.sleep(1.2)
    details["ran_request"] = click_scenario_run(ui, "Explicit BLE Request")
    time.sleep(2.0)
    capture(ui, out_dir, "05b1-ble-prompt-or-result", record)
    tap_ios27_standard_allow(ui)
    time.sleep(2.5)
    tree1 = capture(ui, out_dir, "05b2-ble-after-request", record)
    details["after_request_texts"] = visible_texts(tree1)[:25]
    details["ran_reentrant"] = click_scenario_run(ui, "Reentrant / Repeated Request Guard")
    time.sleep(2.5)
    details["ran_aliases"] = click_scenario_run(ui, "BluetoothConnect / BluetoothScan")
    time.sleep(2.0)
    details["ran_dispose"] = click_scenario_run(ui, "Disposal & Remount Lifecycle Test")
    time.sleep(3.5)
    scroll_to_diagnostic_log(ui)
    tree_log = capture(ui, out_dir, "05e-ble-diagnostics", record)
    details["diagnostic_log_lines"] = visible_texts(tree_log)[:60]
    safe_back_home(ui)


def verify_physical_apns(ui, out_dir: Path, record: dict, details: dict) -> None:
    open_from_top(ui, "Physical APNs Verification")
    tree0 = capture(ui, out_dir, "06a-apns-initial", record)
    details["initial_texts"] = visible_texts(tree0)[:25]
    variant = "Unentitled Control Build"
    for text in visible_texts(tree0):
        if "Entitled Build" in text and "Configured native build:" in text:
            variant = "Entitled Build"
            break
    details["selected_variant"] = variant
    tour.click_text_scroll(ui, variant, scrolls=6)
    time.sleep(0.8)
    details["ran_local"] = click_scenario_run(ui, "Local Notification → Remote Upgrade: local step")
    time.sleep(2.0)
    capture(ui, out_dir, "06b1-apns-local-prompt-or-result", record)
    tap_ios27_standard_allow(ui)
    time.sleep(2.5)
    details["ran_upgrade"] = click_scenario_run(ui, "Local Notification → Remote Upgrade: remote step")
    time.sleep(4.0)
    details["ran_rerequest"] = click_scenario_run(ui, "Already-Authorized Remote Re-request")
    time.sleep(4.0)
    scroll_to_diagnostic_log(ui)
    tree_log = capture(ui, out_dir, "06e-apns-diagnostics", record)
    details["diagnostic_log_lines"] = visible_texts(tree_log)[:80]
    safe_back_home(ui)


def verify_physical_webview_w1(ui, out_dir: Path, record: dict, details: dict) -> None:
    open_from_top(ui, "Web View")
    time.sleep(3.0)
    tree0 = capture(ui, out_dir, "08a-webview-inline-html", record)
    details["initial_texts"] = visible_texts(tree0)[:20]
    try:
        tour.click_text(ui, "Load second HTML page")
        time.sleep(2.0)
        tree1 = capture(ui, out_dir, "08b-webview-second-html", record)
        details["second_html_texts"] = visible_texts(tree1)[:20]
    except Exception as exc:  # noqa: BLE001
        details["second_html_note"] = repr(exc)
    # Tap Load URL (globe icon) on the bottom Liquid Glass toolbar to load real remote HTTPS
    try:
        tour.click_first(ui, ["Load URL", "Globe", "Remote URL"])
        time.sleep(4.0)
        tree2 = capture(ui, out_dir, "08c-webview-remote-https", record)
        details["remote_https_texts"] = visible_texts(tree2)[:20]
    except Exception as exc:  # noqa: BLE001
        details["remote_https_note"] = repr(exc)
    safe_back_home(ui)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--client-dir", type=Path, required=True)
    parser.add_argument("--connection", type=Path, required=True)
    parser.add_argument("--token-file", type=Path, required=True)
    parser.add_argument("--output-dir", type=Path, required=True)
    args = parser.parse_args()

    LiveUI = tour.load_client(args.client_dir)
    args.output_dir.mkdir(parents=True, exist_ok=True)
    record: dict = {
        "captured_at": datetime.now(timezone.utc).isoformat(),
        "app_id": tour.APP_ID,
        "captures": [],
        "suites": [],
    }
    with LiveUI.open(args.connection, args.token_file) as ui:
        record["capabilities"] = ui.capabilities()
        record["device_info"] = ui.action("device.info", {}).get("result", {})
        safe_back_home(ui)

        run_suite("geo-live-tracking", [], record, lambda d: verify_geo_live_tracking(ui, args.output_dir, record, d))
        run_suite("physical-wifi-23", [23], record, lambda d: verify_physical_wifi(ui, args.output_dir, record, d))
        run_suite("physical-bluetooth-111", [111], record, lambda d: verify_physical_bluetooth(ui, args.output_dir, record, d))
        run_suite("physical-apns-112", [112], record, lambda d: verify_physical_apns(ui, args.output_dir, record, d))
        run_suite("physical-webview-w1-64", [64, 68, 74], record, lambda d: verify_physical_webview_w1(ui, args.output_dir, record, d))

    summary_path = args.output_dir / "physical-verify-summary.json"
    summary_path.write_text(json.dumps(record, indent=2) + "\n", encoding="utf-8")
    passed = sum(1 for s in record["suites"] if s["status"] == "passed")
    total = len(record["suites"])
    print(f"Physical iPhone verification complete: {len(record['captures'])} captures, {passed}/{total} suites passed", flush=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
