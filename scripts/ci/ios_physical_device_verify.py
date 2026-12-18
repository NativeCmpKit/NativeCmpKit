#!/usr/bin/env python3
"""Physical iPhone multi-issue and limitation verification runner over Tailscale.

Drives the live ui-test-actions session (ios_backend=native via RemotePhysicalIosDriver)
against an already-installed Nativra Debug build on a real iPhone. Exercises:
  - Promoted public AdaptiveExpandableFAB (expanded/collapsed/item selection)
  - Updated Known Limitations screen
  - Live iOS CoreLocation foreground tracking in Geo Maths
  - Physical Wi-Fi & Local Network (#23)
  - Physical Bluetooth LE (#111)
  - Physical APNs & Remote Notifications (#112)
  - Real iPhone Camera Hardware (#77, #79, #80)
  - Physical WKWebView Camera (#168) & WKWebView W1 (#64, #68, #74)

Records screenshots, full remoteAXService accessibility trees, and structured JSON
evidence without fabricating any hardware result.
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
                "text": text[:240],
                "bounds": node.get("bounds"),
                "id": node.get("accessibility_id"),
            })
    return {"node_count": len(nodes), "visible_labeled": len(labels), "labels": labels[:120]}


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


def accept_system_alert(ui, preferred_labels: tuple[str, ...] = ("Allow While Using App", "Allow", "OK", "Allow Once", "Continue")) -> str | None:
    """Accept an iOS system permission/alert dialog if present; returns accepted label or None."""
    time.sleep(1.0)
    for label in preferred_labels:
        try:
            res = ui.action("alert.accept", {"label": label, "timeout_ms": 1500})
            if res.get("ok") or res.get("result", {}).get("accepted"):
                print(f"accepted system alert via alert.accept: {label}", flush=True)
                time.sleep(1.0)
                return label
        except Exception:
            pass
    # Fallback: check accessibility tree for native SpringBoard alert button
    tree = snapshot_tree(ui)
    for label in preferred_labels:
        for item in tree.get("labels", []):
            text = (item.get("text") or "").strip()
            bounds = item.get("bounds")
            if bounds and text == label:
                ui.action("pointer.click", {
                    "x": int(bounds["x"] + bounds["width"] / 2),
                    "y": int(bounds["y"] + bounds["height"] / 2),
                })
                print(f"accepted system alert via pointer.click: {label}", flush=True)
                time.sleep(1.0)
                return label
    return None


def click_scenario_run(ui, scenario_title: str, max_scrolls: int = 12) -> bool:
    """Scroll until a VerificationScenario card with scenario_title is visible, then tap its Run button."""
    _, height = tour.screen_size(ui)
    for _ in range(max_scrolls):
        tree = snapshot_tree(ui)
        title_node = None
        run_buttons = []
        for item in tree.get("labels", []):
            text = item.get("text", "")
            bounds = item.get("bounds")
            if not bounds:
                continue
            if scenario_title in text:
                title_node = item
            if text.strip() in ("Run", "Run scenario", "Run again"):
                run_buttons.append(item)
        if title_node is not None:
            ty = title_node["bounds"]["y"]
            # Find the first Run button positioned below the scenario title (within 320pt)
            candidates = [
                b for b in run_buttons
                if b["bounds"]["y"] >= ty - 10 and b["bounds"]["y"] <= ty + 360 and b["bounds"]["y"] + b["bounds"]["height"] < height - 40
            ]
            if candidates:
                candidates.sort(key=lambda b: b["bounds"]["y"])
                target = candidates[0]["bounds"]
                ui.action("pointer.click", {
                    "x": int(target["x"] + target["width"] / 2),
                    "y": int(target["y"] + target["height"] / 2),
                })
                return True
        tour.scroll_list(ui, 30)
        time.sleep(0.6)
    return False


def safe_back_home(ui) -> None:
    try:
        tour.back(ui, "ios")
        if tour.home_visible(ui):
            return
    except Exception:
        pass
    ui.action("app.restart", {"id": tour.APP_ID})
    tour.find(ui, {"text_contains": "component screens"}, timeout_ms=15000)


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


def verify_expandable_fab(ui, out_dir: Path, record: dict, details: dict) -> None:
    tour.open_screen(ui, "Adaptive Expandable FAB", use_search=False)
    tree0 = capture(ui, out_dir, "01a-fab-collapsed", record)
    details["collapsed_texts"] = visible_texts(tree0)[:20]
    tour.click_text(ui, "Actions")
    time.sleep(0.8)
    tree1 = capture(ui, out_dir, "01b-fab-expanded", record)
    details["expanded_texts"] = visible_texts(tree1)[:20]
    tour.click_text(ui, "Edit")
    time.sleep(0.6)
    tree2 = capture(ui, out_dir, "01c-fab-selected", record)
    texts = visible_texts(tree2)
    details["selected_texts"] = texts[:20]
    if not any("Edit tapped" in t for t in texts):
        raise AssertionError(f"Expected 'Edit tapped' after selecting FAB item, got {texts[:12]}")
    safe_back_home(ui)


def verify_known_limitations(ui, out_dir: Path, record: dict, details: dict) -> None:
    tour.open_screen(ui, "Known Limitations", use_search=False)
    tree = capture(ui, out_dir, "02-known-limitations", record)
    texts = visible_texts(tree)
    details["limitations_visible"] = texts[:30]
    if any("Expandable FAB is internal" in t for t in texts):
        raise AssertionError("Stale limitation 'Expandable FAB is internal' is still present")
    if any("Time format on iOS" in t for t in texts):
        raise AssertionError("Stale limitation 'Time format on iOS' is still present")
    safe_back_home(ui)


def verify_geo_live_tracking(ui, out_dir: Path, record: dict, details: dict) -> None:
    tour.open_screen(ui, "Geo Maths", use_search=False)
    tree0 = capture(ui, out_dir, "03a-geo-initial", record)
    texts0 = visible_texts(tree0)
    details["initial_texts"] = texts0[:25]
    if not any("Capability: Foreground" in t for t in texts0):
        raise AssertionError(f"Expected iOS Foreground location capability, got {texts0[:15]}")
    # Tap Request & Track or Start Tracking
    try:
        tour.click_first(ui, ["Request & Track", "Start Tracking"])
    except Exception:
        tour.scroll_list(ui, 30)
        tour.click_first(ui, ["Request & Track", "Start Tracking"])
    accepted = accept_system_alert(ui, ("Allow While Using App", "Allow Once", "Allow"))
    details["alert_accepted"] = accepted
    # Wait up to 8 seconds for live CoreLocation tracking / fix
    for _ in range(8):
        time.sleep(1.0)
        t = snapshot_tree(ui)
        tx = visible_texts(t)
        if any("Fix:" in s for s in tx):
            break
    # If permission was just granted and tracker needs Start Tracking tap
    t_mid = snapshot_tree(ui)
    if any("Start Tracking" in s for s in visible_texts(t_mid)) and not any("Phase: Tracking" in s for s in visible_texts(t_mid)):
        try:
            tour.click_text(ui, "Start Tracking")
            time.sleep(4.0)
        except Exception:
            pass
    tree1 = capture(ui, out_dir, "03b-geo-tracking-live", record)
    details["live_texts"] = visible_texts(tree1)[:30]
    try:
        tour.click_text(ui, "Stop Tracking")
        time.sleep(1.0)
        tree2 = capture(ui, out_dir, "03c-geo-stopped", record)
        details["stopped_texts"] = visible_texts(tree2)[:20]
    except Exception as exc:  # noqa: BLE001
        details["stop_note"] = repr(exc)
    safe_back_home(ui)


def verify_physical_wifi(ui, out_dir: Path, record: dict, details: dict) -> None:
    tour.open_screen(ui, "Physical Wi-Fi & Local Network", use_search=False)
    tree0 = capture(ui, out_dir, "04a-wifi-passive", record)
    details["passive_texts"] = visible_texts(tree0)[:30]
    details["ran_request"] = click_scenario_run(ui, "Explicit Wi-Fi Permission Request")
    details["alert_accepted"] = accept_system_alert(ui, ("Allow", "OK"))
    time.sleep(2.5)
    tree1 = capture(ui, out_dir, "04b-wifi-after-request", record)
    details["after_request_texts"] = visible_texts(tree1)[:30]
    details["ran_overlap"] = click_scenario_run(ui, "Alias Overlap Test — simultaneous")
    time.sleep(2.0)
    capture(ui, out_dir, "04c-wifi-overlap", record)
    details["ran_dispose"] = click_scenario_run(ui, "Disposal / Remount Owner Test")
    time.sleep(3.5)
    tree3 = capture(ui, out_dir, "04d-wifi-dispose-remount", record)
    details["after_dispose_texts"] = visible_texts(tree3)[:30]
    safe_back_home(ui)


def verify_physical_bluetooth(ui, out_dir: Path, record: dict, details: dict) -> None:
    tour.open_screen(ui, "Physical Bluetooth Verification", use_search=False)
    tree0 = capture(ui, out_dir, "05a-ble-passive", record)
    details["passive_texts"] = visible_texts(tree0)[:30]
    details["ran_request"] = click_scenario_run(ui, "Explicit BLE Request")
    details["alert_accepted"] = accept_system_alert(ui, ("Allow", "OK"))
    time.sleep(2.5)
    tree1 = capture(ui, out_dir, "05b-ble-after-request", record)
    details["after_request_texts"] = visible_texts(tree1)[:30]
    details["ran_reentrant"] = click_scenario_run(ui, "Reentrant / Repeated Request Guard")
    time.sleep(2.0)
    capture(ui, out_dir, "05c-ble-reentrant", record)
    details["ran_dispose"] = click_scenario_run(ui, "Disposal & Remount Lifecycle Test")
    time.sleep(3.5)
    tree3 = capture(ui, out_dir, "05d-ble-dispose-remount", record)
    details["after_dispose_texts"] = visible_texts(tree3)[:30]
    safe_back_home(ui)


def verify_physical_apns(ui, out_dir: Path, record: dict, details: dict) -> None:
    tour.open_screen(ui, "Physical APNs Verification", use_search=False)
    tree0 = capture(ui, out_dir, "06a-apns-initial", record)
    details["initial_texts"] = visible_texts(tree0)[:30]
    # Select matching build variant chip so scenario buttons enable
    variant = "Unentitled Control Build"
    for text in visible_texts(tree0):
        if "Entitled Build" in text and "Configured native build:" in text:
            variant = "Entitled Build"
            break
    details["selected_variant"] = variant
    try:
        tour.click_text_scroll(ui, variant, scrolls=6)
        time.sleep(0.8)
    except Exception as exc:  # noqa: BLE001
        details["variant_select_error"] = repr(exc)
    details["ran_local"] = click_scenario_run(ui, "Local Notification → Remote Upgrade: local step")
    details["alert_accepted"] = accept_system_alert(ui, ("Allow", "OK"))
    time.sleep(2.5)
    tree1 = capture(ui, out_dir, "06b-apns-after-local", record)
    details["after_local_texts"] = visible_texts(tree1)[:30]
    details["ran_upgrade"] = click_scenario_run(ui, "Local Notification → Remote Upgrade: remote step")
    time.sleep(4.0)
    tree2 = capture(ui, out_dir, "06c-apns-after-remote-upgrade", record)
    details["after_upgrade_texts"] = visible_texts(tree2)[:35]
    details["ran_rerequest"] = click_scenario_run(ui, "Already-Authorized Remote Re-request")
    time.sleep(3.0)
    tree3 = capture(ui, out_dir, "06d-apns-rerequest", record)
    details["after_rerequest_texts"] = visible_texts(tree3)[:35]
    safe_back_home(ui)


def verify_physical_camera(ui, out_dir: Path, record: dict, details: dict) -> None:
    tour.open_screen(ui, "Camera Picker", use_search=False)
    tree0 = capture(ui, out_dir, "07a-camera-initial", record)
    details["initial_texts"] = visible_texts(tree0)[:20]
    tour.click_text(ui, "Open Camera")
    details["alert_accepted"] = accept_system_alert(ui, ("Allow", "OK"))
    time.sleep(3.0)
    tree_vf = capture(ui, out_dir, "07b-camera-viewfinder", record)
    details["viewfinder_texts"] = visible_texts(tree_vf)[:25]
    # Try taking a real hardware photo via native UIImagePickerController shutter
    took_photo = False
    for label in ("Take Picture", "PhotoCapture", "Shutter", "Capture"):
        try:
            tour.click_text(ui, label)
            took_photo = True
            break
        except Exception:
            pass
    if not took_photo:
        # Tap standard iOS UIImagePickerController bottom-center shutter button
        w, h = tour.screen_size(ui)
        ui.action("pointer.click", {"x": int(w / 2), "y": int(h * 0.855)})
        took_photo = True
    time.sleep(2.5)
    tree_prev = capture(ui, out_dir, "07c-camera-preview", record)
    details["preview_texts"] = visible_texts(tree_prev)[:25]
    try:
        tour.click_first(ui, ["Use Photo", "Use", "Done"])
        time.sleep(3.0)
        tree_res = capture(ui, out_dir, "07d-camera-captured-result", record)
        details["captured_texts"] = visible_texts(tree_res)[:25]
        # Release temporary capture file if present
        try:
            tour.click_text(ui, "Release File")
            time.sleep(0.8)
            details["released_temp_file"] = True
        except Exception:
            details["released_temp_file"] = False
    except Exception as exc:  # noqa: BLE001
        details["use_photo_note"] = repr(exc)
        try:
            tour.click_first(ui, ["Cancel", "Retake"])
        except Exception:
            pass
    # Also test camera cancel path cleanly
    try:
        tour.click_text(ui, "Open Camera")
        time.sleep(2.0)
        tour.click_first(ui, ["Cancel"])
        time.sleep(1.5)
        tree_cancel = capture(ui, out_dir, "07e-camera-cancelled", record)
        details["cancelled_texts"] = visible_texts(tree_cancel)[:20]
    except Exception as exc:  # noqa: BLE001
        details["cancel_note"] = repr(exc)
    safe_back_home(ui)


def verify_physical_webview_and_camera(ui, out_dir: Path, record: dict, details: dict) -> None:
    tour.open_screen(ui, "Physical WebView Camera Verification", use_search=False)
    time.sleep(2.5)
    tree0 = capture(ui, out_dir, "08a-webview-camera-builtin", record)
    details["builtin_texts"] = visible_texts(tree0)[:30]
    try:
        tour.click_text_scroll(ui, "Read JS status / errors now", scrolls=8)
        time.sleep(1.5)
        tree_js = capture(ui, out_dir, "08b-webview-camera-js-status", record)
        details["js_status_texts"] = visible_texts(tree_js)[:30]
    except Exception as exc:  # noqa: BLE001
        details["js_status_note"] = repr(exc)
    try:
        tour.click_text_scroll(ui, "Dismiss WebView", scrolls=6)
        time.sleep(1.2)
        tree_dis = capture(ui, out_dir, "08c-webview-camera-dismissed", record)
        details["dismissed_texts"] = visible_texts(tree_dis)[:25]
    except Exception as exc:  # noqa: BLE001
        details["dismiss_note"] = repr(exc)
    safe_back_home(ui)

    # Also verify general WKWebView screen on physical iPhone (W1 #64 / #68 / #74)
    tour.open_screen(ui, "Web View", use_search=False)
    time.sleep(4.0)
    tree_wv = capture(ui, out_dir, "08d-webview-w1-physical", record)
    details["webview_w1_texts"] = visible_texts(tree_wv)[:30]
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
    with LiveUI.from_connection(args.connection, token_file=args.token_file) as ui:
        record["capabilities"] = ui.capabilities()
        record["device_info"] = ui.action("device.info", {}).get("result", {})
        if not tour.home_visible(ui):
            tour.restart_to_home(ui)
        tour.scroll_to_top(ui)
        capture(ui, args.output_dir, "00-home-physical", record)

        run_suite("expandable-fab", [], record, lambda d: verify_expandable_fab(ui, args.output_dir, record, d))
        run_suite("known-limitations", [], record, lambda d: verify_known_limitations(ui, args.output_dir, record, d))
        run_suite("geo-live-tracking", [], record, lambda d: verify_geo_live_tracking(ui, args.output_dir, record, d))
        run_suite("physical-wifi-23", [23], record, lambda d: verify_physical_wifi(ui, args.output_dir, record, d))
        run_suite("physical-bluetooth-111", [111], record, lambda d: verify_physical_bluetooth(ui, args.output_dir, record, d))
        run_suite("physical-apns-112", [112], record, lambda d: verify_physical_apns(ui, args.output_dir, record, d))
        run_suite("physical-camera-77-79-80", [77, 79, 80], record, lambda d: verify_physical_camera(ui, args.output_dir, record, d))
        run_suite("physical-webview-168-64", [168, 64, 68, 74], record, lambda d: verify_physical_webview_and_camera(ui, args.output_dir, record, d))

    summary_path = args.output_dir / "physical-verify-summary.json"
    summary_path.write_text(json.dumps(record, indent=2) + "\n", encoding="utf-8")
    passed = sum(1 for s in record["suites"] if s["status"] == "passed")
    total = len(record["suites"])
    print(f"Physical iPhone verification complete: {len(record['captures'])} captures, {passed}/{total} suites passed", flush=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
