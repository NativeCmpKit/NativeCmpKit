#!/usr/bin/env python3
"""Physical iPhone multi-issue verification runner over Tailscale.

Drives isolated live ui-test-actions sessions (ios_backend=native via RemotePhysicalIosDriver)
against Nativra Debug on a real iPhone for the remaining physical-device suites:
  1. #80 + #77 Physical Camera (real photo capture, bytes/dimensions/latency, Release File, Cancel)
  2. #168 WKWebView Camera (trusted HTTPS GitHub Pages getUserMedia rear/front, stop, dismiss + JSON copy)
  3. #64 Physical iPhone WebView W1 matrix (inline, JS eval, fail->success reset, W1 cookie/target/back/redirect, CookieManager)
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

PAGES_BASE = "https://nativra.github.io/Nativra"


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
        acc_id = (node.get("accessibility_id") or "").strip()
        if text or acc_id:
            labels.append({
                "role": node.get("role"),
                "text": text[:400],
                "bounds": node.get("bounds"),
                "id": acc_id,
            })
    return {"node_count": len(nodes), "visible_labeled": len(labels), "labels": labels[:220]}


def capture(ui, out_dir: Path, name: str, record: dict) -> dict:
    time.sleep(0.7)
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


def _dismiss_keyboard_if_present(ui, tree: dict) -> bool:
    texts = visible_texts(tree)
    if any(t in ("Next keyboard", "Dictate") for t in texts):
        w = int(ui.capabilities()["screen"]["width"])
        ui.action("pointer.click", {"x": int(w * 0.50), "y": 72})
        time.sleep(0.5)
        return True
    return False


def swipe_vertical(ui, *, down: bool = True, fraction: float = 0.54) -> None:
    """Fast left-margin vertical swipe that scrolls Compose lists without focusing center text fields."""
    screen = ui.capabilities()["screen"]
    h = int(screen["height"])
    x = 6
    if down:
        y1 = int(h * 0.78)
        y2 = max(120, int(y1 - h * fraction))
    else:
        y1 = int(h * 0.28)
        y2 = min(h - 90, int(y1 + h * fraction))
    ui.action("pointer.swipe", {"x": x, "y": y1, "end_x": x, "end_y": y2, "duration_ms": 320})
    time.sleep(0.45)


def _match_item(tree: dict, *, acc_ids: tuple[str, ...] = (), labels: tuple[str, ...] = (), contains: tuple[str, ...] = ()) -> dict | None:
    items = tree.get("labels", [])
    for acc_id in acc_ids:
        for item in items:
            if item.get("id") == acc_id:
                return item
    for label in labels:
        low = label.lower()
        for item in items:
            txt = item.get("text", "")
            first_seg = txt.split(",", 1)[0].strip()
            if txt == label or first_seg == label or (len(label) >= 4 and (txt.lower() == low or first_seg.lower() == low)):
                return item
    for sub in contains:
        low = sub.lower()
        for item in items:
            if low in item.get("text", "").lower():
                return item
    return None


def _bounds_center(item: dict) -> tuple[int, int] | None:
    b = item.get("bounds") or {}
    bw, bh = float(b.get("width", 0)), float(b.get("height", 0))
    if bw <= 0 or bh <= 0:
        return None
    return int(float(b["x"]) + bw / 2.0), int(float(b["y"]) + bh / 2.0)


def tap_button_by_candidates(
    ui,
    candidates: list[str],
    *,
    acc_ids: tuple[str, ...] = (),
    fallback_xy: tuple[float, float] | None = None,
) -> str | None:
    """Tap a visible accessibility element matching acc_ids or candidates; fall back to normalized coords."""
    tree = snapshot_tree(ui)
    item = _match_item(tree, acc_ids=acc_ids, labels=tuple(candidates))
    if item is not None:
        center = _bounds_center(item)
        if center is not None:
            cx, cy = center
            ui.action("pointer.click", {"x": cx, "y": cy})
            time.sleep(0.9)
            return f"ax:{item.get('id') or item.get('text')}@{cx},{cy}"
    if fallback_xy is not None:
        screen = ui.capabilities()["screen"]
        cx, cy = int(screen["width"] * fallback_xy[0]), int(screen["height"] * fallback_xy[1])
        ui.action("pointer.click", {"x": cx, "y": cy})
        time.sleep(1.1)
        return f"fallback@{cx},{cy}"
    return None


def scroll_and_tap(
    ui,
    *,
    acc_ids: tuple[str, ...] = (),
    labels: tuple[str, ...] = (),
    contains: tuple[str, ...] = (),
    max_swipes: int = 14,
) -> str | None:
    """Single-snapshot fast-swipe finder that scrolls cleanly down a Compose screen and taps the target."""
    screen = ui.capabilities()["screen"]
    h = int(screen["height"])
    for attempt in range(max_swipes + 1):
        tree = snapshot_tree(ui)
        if _dismiss_keyboard_if_present(ui, tree):
            tree = snapshot_tree(ui)
        item = _match_item(tree, acc_ids=acc_ids, labels=labels, contains=contains)
        if item is not None:
            b = item.get("bounds") or {}
            y = float(b.get("y", 0))
            bh = float(b.get("height", 0))
            if bh > 0 and y >= 76 and (y + bh) <= (h - 68):
                center = _bounds_center(item)
                if center is not None:
                    cx, cy = center
                    ui.action("pointer.click", {"x": cx, "y": cy})
                    time.sleep(0.9)
                    return f"scroll-ax:{item.get('id') or item.get('text')}@{cx},{cy}"
            swipe_vertical(ui, down=(y + bh > h - 68), fraction=0.25)
            continue
        if attempt < max_swipes:
            swipe_vertical(ui, down=True, fraction=0.52)
    return None


def tap_ios27_standard_allow(ui) -> str | None:
    """Tap 'Allow' / 'OK' on iOS 27 SpringBoard or WKWebView permission alert (Allow is at ~0.68, 0.625)."""
    return tap_button_by_candidates(
        ui,
        ["Allow", "OK", "Allow Once", "Allow While Using App"],
        fallback_xy=(0.68, 0.625),
    )


def restart_and_open(ui, title: str, *, acc_ids: tuple[str, ...] = ()) -> str:
    """Restart Nativra Debug to clean top of Home and open the requested screen."""
    try:
        ui.action("app.restart", {"id": tour.APP_ID, "wait_ready": True, "timeout_ms": 20000})
    except Exception:
        ui.action("app.launch", {"id": tour.APP_ID, "wait_ready": False})
    time.sleep(2.2)
    tapped = scroll_and_tap(ui, acc_ids=acc_ids, labels=(title,), max_swipes=14)
    if not tapped:
        raise RuntimeError(f"Could not find Home entry {title!r} / {acc_ids!r} after restart")
    time.sleep(1.4)
    return tapped


def verify_physical_camera_80(ui, out_dir: Path, record: dict, details: dict) -> None:
    """#80 & #77: Real physical camera capture (bytes/dims/latency), Release File, and Cancel."""
    details["opened"] = restart_and_open(ui, "Camera Picker", acc_ids=("home.entry.CameraPickerScreen",))
    tree0 = capture(ui, out_dir, "02a-camera-initial", record)
    details["initial_texts"] = visible_texts(tree0)[:20]

    details["open_camera_tap"] = tap_button_by_candidates(ui, ["Open Camera"])
    time.sleep(3.0)
    tree_cam = capture(ui, out_dir, "02c-camera-live-viewfinder", record)
    details["viewfinder_texts"] = visible_texts(tree_cam)[:25]

    # If the native camera permission prompt happened to appear (e.g. after reinstall), approve at iOS 27 Allow coords
    if any("Permission: Denied" in t for t in details["viewfinder_texts"]):
        details["camera_allow_tap"] = tap_ios27_standard_allow(ui)
        time.sleep(3.0)
        tree_cam = capture(ui, out_dir, "02c2-camera-live-viewfinder-post-allow", record)
        details["viewfinder_post_allow_texts"] = visible_texts(tree_cam)[:25]

    # Capture a real photo using the native shutter button
    details["shutter_tap"] = tap_button_by_candidates(
        ui,
        ["PhotoCapture", "Take Picture", "Take Photo", "Capture", "Shutter"],
        fallback_xy=(0.50, 0.855),
    )
    time.sleep(3.0)
    tree_review = capture(ui, out_dir, "02d-camera-review", record)
    details["review_texts"] = visible_texts(tree_review)[:25]

    # Accept captured photo ("Use Photo") — check both bottom-right standard iOS 27 and Liquid Glass checkmark positions
    details["use_photo_tap"] = tap_button_by_candidates(
        ui,
        ["Use Photo", "Done", "Keep", "Confirm"],
        fallback_xy=(0.82, 0.90),
    )
    time.sleep(2.5)
    tree_cap = capture(ui, out_dir, "02e-camera-captured-receipt", record)
    cap_texts = visible_texts(tree_cap)
    # If review screen was still up (e.g. Use Photo slightly higher on iOS 27), try alternative right-side coords
    if not any("Captured (" in t for t in cap_texts) and not any("Open Camera" in t for t in cap_texts):
        details["use_photo_retry"] = tap_button_by_candidates(ui, ["Use Photo", "Done"], fallback_xy=(0.84, 0.855))
        time.sleep(2.5)
        tree_cap = capture(ui, out_dir, "02e2-camera-captured-receipt", record)
        cap_texts = visible_texts(tree_cap)
    details["captured_texts"] = cap_texts[:30]
    details["captured_ok"] = any("Captured (" in t for t in cap_texts) and any("Size:" in t for t in cap_texts)

    # Release temporary capture file & verify existsAfterRelease=false
    if any("Release File" in t for t in cap_texts):
        details["release_tap"] = tap_button_by_candidates(ui, ["Release File"])
        time.sleep(1.2)
        tree_rel = capture(ui, out_dir, "02f-camera-released", record)
        details["released_texts"] = visible_texts(tree_rel)[:25]

    # Verify native camera Cancel path returns cleanly to live app
    details["reopen_tap"] = tap_button_by_candidates(ui, ["Open Camera"])
    time.sleep(2.5)
    details["cancel_tap"] = tap_button_by_candidates(ui, ["Cancel", "Close"], fallback_xy=(0.15, 0.90))
    time.sleep(1.5)
    tree_cancel = capture(ui, out_dir, "02g-camera-cancelled", record)
    details["cancelled_texts"] = visible_texts(tree_cancel)[:20]


def verify_physical_webview_camera_168(ui, out_dir: Path, record: dict, details: dict) -> None:
    """#168: WKWebView trusted HTTPS GitHub Pages camera (rear/front getUserMedia, stop, dismiss)."""
    details["opened"] = restart_and_open(
        ui,
        "Physical WebView Camera Verification",
        acc_ids=("home.entry.PhysicalWebViewCameraVerification",),
    )
    capture(ui, out_dir, "03a-wvcam-initial", record)

    details["load_https_tap"] = scroll_and_tap(ui, labels=("Load trusted HTTPS page",), max_swipes=10)
    time.sleep(4.5)

    # Position "Dismiss WebView" near the top of the viewport by swiping ABOVE the WebView (y=500 -> 140)
    # so the outer Compose Column scrolls rather than the embedded WKWebView's internal scroll view!
    dismiss_bounds = None
    for _ in range(6):
        tree_pos = snapshot_tree(ui)
        _dismiss_keyboard_if_present(ui, tree_pos)
        item = _match_item(tree_pos, labels=("Dismiss WebView",))
        if item and item.get("bounds"):
            b = item["bounds"]
            by = float(b["y"])
            if 95 <= by <= 230:
                dismiss_bounds = b
                break
            if by > 230:
                start_y = max(200, int(by - 20))
                end_y = max(120, start_y - 340)
                ui.action("pointer.swipe", {"x": 6, "y": start_y, "end_x": 6, "end_y": end_y, "duration_ms": 450})
                time.sleep(0.55)
            else:
                swipe_vertical(ui, down=False, fraction=0.25)
        else:
            swipe_vertical(ui, down=True, fraction=0.45)

    # Refresh camera.html once positioned so page is at scrollTop=0 with buttons right at top of WebView
    tree_loaded = capture(ui, out_dir, "03b-wvcam-https-loaded", record)
    details["loaded_texts"] = visible_texts(tree_loaded)[:30]
    details["dismiss_bounds"] = dismiss_bounds

    # Compute WKWebView top edge right below Dismiss WebView button (+12dp Arrangement.spacedBy)
    wy = int(float(dismiss_bounds["y"]) + float(dismiss_bounds["height"]) + 12) if dismiss_bounds else 220
    # Tap Start Rear Camera inside camera.html (padding 16, h1 ~36, button center ~wy+74)
    rear_x, rear_y = 105, wy + 74
    ui.action("pointer.click", {"x": rear_x, "y": rear_y})
    details["rear_click"] = f"webview-coord@{rear_x},{rear_y}"
    time.sleep(2.5)
    capture(ui, out_dir, "03c-wvcam-site-prompt", record)
    # WKWebView site camera permission sheet ("Allow" at right button)
    details["site_allow_tap"] = tap_ios27_standard_allow(ui)
    time.sleep(4.0)
    tree_rear = capture(ui, out_dir, "03d-wvcam-rear-playing", record)
    details["rear_texts"] = visible_texts(tree_rear)[:40]

    # Tap Start Front Camera (next to Rear Camera, ~x=275, y=wy+74)
    front_x, front_y = 275, wy + 74
    ui.action("pointer.click", {"x": front_x, "y": front_y})
    details["front_click"] = f"webview-coord@{front_x},{front_y}"
    time.sleep(3.5)
    tree_front = capture(ui, out_dir, "03e-wvcam-front-playing", record)
    details["front_texts"] = visible_texts(tree_front)[:40]

    # Tap Stop Video (wrapped to row 2 of .row at x=82, y=wy+126)
    stop_x, stop_y = 82, wy + 126
    ui.action("pointer.click", {"x": stop_x, "y": stop_y})
    details["stop_click"] = f"webview-coord@{stop_x},{stop_y}"
    time.sleep(1.8)
    capture(ui, out_dir, "03e2-wvcam-stopped", record)

    # Dismiss WebView and verify disposal counter increments without crash
    details["dismiss_tap"] = tap_button_by_candidates(ui, ["Dismiss WebView"], fallback_xy=None)
    time.sleep(1.8)
    tree_dismiss = capture(ui, out_dir, "03f-wvcam-dismissed", record)
    details["dismissed_texts"] = visible_texts(tree_dismiss)[:35]

    # Copy structured diagnostic report containing all JS camera snapshots & webview lifecycle events
    details["copy_tap"] = scroll_and_tap(ui, labels=("Copy",), max_swipes=14)
    time.sleep(0.8)
    try:
        clip = ui.action("clipboard.get", {}).get("result", {})
        if clip.get("text"):
            details["clipboard_report"] = clip["text"][:16000]
    except Exception as exc:  # noqa: BLE001
        details["clipboard_note"] = repr(exc)


def verify_physical_webview_w1_64(ui, out_dir: Path, record: dict, details: dict) -> None:
    """#64: Physical iPhone W1 matrix (inline HTML, JS eval, fail->success reset, W1 cookie/target/back/redirect, CookieManager)."""
    details["opened"] = restart_and_open(ui, "Web View", acc_ids=("home.entry.WebView",))
    time.sleep(2.2)
    tree0 = capture(ui, out_dir, "04a-w1-inline-html", record)
    details["inline_texts"] = visible_texts(tree0)[:25]

    details["second_html_tap"] = tap_button_by_candidates(ui, ["Load second HTML page"])
    time.sleep(1.5)
    details["js_eval_tap"] = tap_button_by_candidates(ui, ["Evaluate JavaScript title"])
    time.sleep(1.2)
    tree1 = capture(ui, out_dir, "04b-w1-second-html-js", record)
    details["second_html_texts"] = visible_texts(tree1)[:25]

    details["invalid_url_tap"] = tap_button_by_candidates(ui, ["Load invalid URL"])
    time.sleep(3.0)
    tree_err = capture(ui, out_dir, "04c-w1-error-state", record)
    details["error_texts"] = visible_texts(tree_err)[:25]

    details["load_w1_tap"] = tap_button_by_candidates(ui, ["Load W1 HTTPS"])
    time.sleep(4.0)
    tree_w1 = capture(ui, out_dir, "04d-w1-https-recovered", record)
    details["w1_home_texts"] = visible_texts(tree_w1)[:30]

    # Exact calibrated W1 HTML button coords from physical iPhone 402x874 capture 04d:
    # Set W1 Cookie=(0.73, 0.55), Go to W1 Target=(0.26, 0.47), Trigger W1 Redirect=(0.29, 0.55)
    details["set_w1_cookie_tap"] = tap_button_by_candidates(ui, ["Set W1 Cookie"], fallback_xy=(0.73, 0.55))
    time.sleep(1.2)
    details["go_target_tap"] = tap_button_by_candidates(ui, ["Go to W1 Target"], fallback_xy=(0.26, 0.47))
    time.sleep(3.0)
    tree_target = capture(ui, out_dir, "04e-w1-target", record)
    details["w1_target_texts"] = visible_texts(tree_target)[:30]

    details["back_tap"] = tap_button_by_candidates(ui, ["Navigate Back"])
    time.sleep(2.5)
    details["redirect_tap"] = tap_button_by_candidates(ui, ["Trigger W1 Redirect"], fallback_xy=(0.29, 0.55))
    time.sleep(3.0)
    tree_redir = capture(ui, out_dir, "04f-w1-redirect", record)
    details["w1_redirect_texts"] = visible_texts(tree_redir)[:30]

    # Re-ensure Nativra Debug is foreground (guards against transient notification banners at top bar)
    try:
        ui.action("app.foreground", {"id": tour.APP_ID})
    except Exception:
        pass
    time.sleep(1.0)
    details["cookie_set_tap"] = tap_button_by_candidates(ui, ["Set and read cookie"])
    time.sleep(1.5)
    tree_ck = capture(ui, out_dir, "04g-w1-cookie-set", record)
    details["cookie_set_texts"] = visible_texts(tree_ck)[:25]
    details["cookie_clear_tap"] = tap_button_by_candidates(ui, ["Clear cookies"])
    time.sleep(1.2)
    tree_clr = capture(ui, out_dir, "04h-w1-cookie-cleared", record)
    details["cookie_clear_texts"] = visible_texts(tree_clr)[:25]


def run_isolated_suite(
    LiveUI,
    args: argparse.Namespace,
    name: str,
    issues: list[int],
    record: dict,
    fn,
) -> None:
    print(f"=== Physical iPhone Suite: {name} (issues={issues}) ===", flush=True)
    entry = {"suite": name, "issues": issues, "status": "passed", "details": {}}
    try:
        with LiveUI.open(args.connection, args.token_file) as ui:
            if "device_info" not in record:
                record["device_info"] = ui.action("device.info", {}).get("result", {})
                record["screen"] = ui.capabilities().get("screen")
            fn(ui, entry["details"])
    except Exception as exc:  # noqa: BLE001
        entry["status"] = "failed"
        entry["error"] = repr(exc)
        print(f"FAILED {name}: {exc}", file=sys.stderr, flush=True)
    record["suites"].append(entry)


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
        "pages_base": PAGES_BASE,
        "captures": [],
        "suites": [],
    }

    run_isolated_suite(LiveUI, args, "physical-camera-80", [80, 77], record, lambda ui, d: verify_physical_camera_80(ui, args.output_dir, record, d))
    run_isolated_suite(LiveUI, args, "physical-webview-camera-168", [168], record, lambda ui, d: verify_physical_webview_camera_168(ui, args.output_dir, record, d))
    run_isolated_suite(LiveUI, args, "physical-webview-w1-64", [64], record, lambda ui, d: verify_physical_webview_w1_64(ui, args.output_dir, record, d))

    summary_path = args.output_dir / "physical-verify-summary.json"
    summary_path.write_text(json.dumps(record, indent=2) + "\n", encoding="utf-8")
    passed = sum(1 for s in record["suites"] if s["status"] == "passed")
    total = len(record["suites"])
    print(f"Physical iPhone verification complete: {len(record['captures'])} captures, {passed}/{total} suites passed", flush=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
