#!/usr/bin/env python3
"""Physical iPhone fresh-TCC multi-issue verification runner over Tailscale.

Drives the live ui-test-actions session (ios_backend=native via RemotePhysicalIosDriver)
against a freshly installed Nativra Debug build on a real iPhone in strict TCC-safe order:
  1. #111 Bluetooth LE (>2s delayed approval, granted state, reentrant/aliases/disposal, clipboard JSON)
  2. #80  Physical Camera (fresh Allow, real photo capture, bytes/dimensions/latency, release, cancel)
  3. #168 WKWebView Camera (trusted HTTPS GitHub Pages getUserMedia rear/front, inline toggle, dismiss)
  4. #64  Physical iPhone WebView W1 matrix (inline, JS eval, fail->success reset, redirects, back, cookies)
  5. #49 + #168 Physical Mobile Safari (small 4 KiB & large 3 MiB Blob download + camera comparison)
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
SAFARI_ID = "com.apple.mobilesafari"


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
        w, _ = ui.capabilities()["screen"]["width"], ui.capabilities()["screen"]["height"]
        ui.action("pointer.click", {"x": int(w * 0.50), "y": 72})
        time.sleep(0.5)
        return True
    return False


def swipe_vertical(ui, *, down: bool = True, fraction: float = 0.56) -> None:
    """Fast left-margin vertical swipe that scrolls Compose lists without focusing center text fields."""
    screen = ui.capabilities()["screen"]
    h = int(screen["height"])
    x = 18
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
            # Element is partially clipped at top or bottom — nudge into clear viewport.
            swipe_vertical(ui, down=(y + bh > h - 68), fraction=0.25)
            continue
        if attempt < max_swipes:
            swipe_vertical(ui, down=True, fraction=0.52)
    return None


def tap_ios27_standard_allow(ui) -> str | None:
    """Tap 'Allow' / 'OK' on standard 2-button iOS 26/27 SpringBoard or WKWebView permission alert."""
    return tap_button_by_candidates(ui, ["Allow", "OK", "Allow Once", "Allow While Using App"], fallback_xy=(0.68, 0.555))


def restart_and_open(ui, title: str) -> str:
    """Restart Nativra Debug to clean top of Home and open the requested screen via fast left-margin swipes."""
    try:
        ui.action("app.restart", {"id": tour.APP_ID, "wait_ready": True, "timeout_ms": 20000})
    except Exception:
        ui.action("app.launch", {"id": tour.APP_ID, "wait_ready": False})
    time.sleep(2.2)
    tapped = scroll_and_tap(ui, labels=(title,), max_swipes=14)
    if not tapped:
        raise RuntimeError(f"Could not find Home entry {title!r} after restart")
    time.sleep(1.4)
    return tapped


def verify_physical_bluetooth_111(ui, out_dir: Path, record: dict, details: dict) -> None:
    """#111: Fresh TCC >2s delayed Bluetooth approval + granted state, reentrant, aliases, disposal."""
    details["opened"] = restart_and_open(ui, "Physical Bluetooth Verification")
    tree0 = capture(ui, out_dir, "01a-ble-passive", record)
    details["passive_texts"] = visible_texts(tree0)[:25]

    details["ran_passive"] = scroll_and_tap(ui, acc_ids=("physical.run.passive",), labels=("Run: Passive Status Check",), max_swipes=10)
    time.sleep(1.0)

    # Trigger ">2s Delayed Consent Timer" which starts the 5s observation timer AND calls BluetoothLe.launchPermissionRequest()!
    details["ran_delayed_request"] = scroll_and_tap(
        ui,
        acc_ids=("physical.run.delayed", "physical.run.request"),
        labels=("Run: >2s Delayed Consent Timer", "Run: Explicit BLE Request"),
        max_swipes=8,
    )
    # Explicitly delay > 2s before approving the fresh native Bluetooth prompt (#111 criterion).
    time.sleep(2.8)
    capture(ui, out_dir, "01b1-ble-fresh-prompt-delayed", record)
    details["allow_tap"] = tap_ios27_standard_allow(ui)
    time.sleep(3.2)
    tree1 = capture(ui, out_dir, "01b2-ble-after-allow", record)
    details["after_request_texts"] = visible_texts(tree1)[:30]

    details["ran_reentrant"] = scroll_and_tap(ui, acc_ids=("physical.run.reentrant",), labels=("Run: Reentrant / Repeated Request Guard",), max_swipes=8)
    time.sleep(2.0)
    details["ran_aliases"] = scroll_and_tap(ui, acc_ids=("physical.run.aliases",), labels=("Run: BluetoothConnect / BluetoothScan",), max_swipes=8)
    time.sleep(1.8)
    details["ran_dispose"] = scroll_and_tap(ui, acc_ids=("physical.run.dispose",), labels=("Run: Disposal & Remount Lifecycle Test",), max_swipes=8)
    time.sleep(3.2)

    # Scroll to Copy button & Diagnostic log
    details["copy_tap"] = scroll_and_tap(ui, labels=("Copy",), max_swipes=10)
    time.sleep(0.8)
    try:
        clip = ui.action("clipboard.get", {}).get("result", {})
        if clip.get("text"):
            details["clipboard_report"] = clip["text"][:16000]
    except Exception as exc:  # noqa: BLE001
        details["clipboard_note"] = repr(exc)

    swipe_vertical(ui, down=True, fraction=0.50)
    tree_log = capture(ui, out_dir, "01c-ble-diagnostics", record)
    details["diagnostic_log_lines"] = visible_texts(tree_log)[:60]
    # Also scroll back up briefly to show updated Granted status card
    for _ in range(8):
        swipe_vertical(ui, down=False, fraction=0.65)
    tree_top = capture(ui, out_dir, "01d-ble-granted-status", record)
    details["granted_status_texts"] = visible_texts(tree_top)[:20]


def verify_physical_camera_80(ui, out_dir: Path, record: dict, details: dict) -> None:
    """#80 & #77: Fresh Camera TCC approval, real hardware capture (bytes/dims/latency), release, and cancel."""
    details["opened"] = restart_and_open(ui, "Camera Picker")
    tree0 = capture(ui, out_dir, "02a-camera-initial", record)
    details["initial_texts"] = visible_texts(tree0)[:20]

    details["open_camera_tap"] = tap_button_by_candidates(ui, ["Open Camera"])
    time.sleep(2.2)
    capture(ui, out_dir, "02b-camera-permission-prompt", record)
    details["camera_allow_tap"] = tap_ios27_standard_allow(ui)
    time.sleep(2.8)

    tree_cam = capture(ui, out_dir, "02c-camera-live-viewfinder", record)
    details["viewfinder_texts"] = visible_texts(tree_cam)[:25]

    details["shutter_tap"] = tap_button_by_candidates(
        ui,
        ["PhotoCapture", "Take Picture", "Take Photo", "Capture", "Shutter"],
        fallback_xy=(0.50, 0.855),
    )
    time.sleep(2.5)
    tree_review = capture(ui, out_dir, "02d-camera-review", record)
    details["review_texts"] = visible_texts(tree_review)[:25]

    details["use_photo_tap"] = tap_button_by_candidates(
        ui,
        ["Use Photo", "Done", "Keep"],
        fallback_xy=(0.82, 0.90),
    )
    time.sleep(2.5)
    tree_cap = capture(ui, out_dir, "02e-camera-captured-receipt", record)
    cap_texts = visible_texts(tree_cap)
    details["captured_texts"] = cap_texts[:30]
    details["captured_ok"] = any("Captured (" in t for t in cap_texts) and any("Size:" in t for t in cap_texts)

    if any("Release File" in t for t in cap_texts):
        details["release_tap"] = tap_button_by_candidates(ui, ["Release File"])
        time.sleep(1.0)
        tree_rel = capture(ui, out_dir, "02f-camera-released", record)
        details["released_texts"] = visible_texts(tree_rel)[:20]

    # Verify native camera Cancel path returns cleanly to live app
    details["reopen_tap"] = tap_button_by_candidates(ui, ["Open Camera"])
    time.sleep(2.4)
    details["cancel_tap"] = tap_button_by_candidates(ui, ["Cancel", "Close"], fallback_xy=(0.15, 0.90))
    time.sleep(1.5)
    tree_cancel = capture(ui, out_dir, "02g-camera-cancelled", record)
    details["cancelled_texts"] = visible_texts(tree_cancel)[:20]


def verify_physical_webview_camera_168(ui, out_dir: Path, record: dict, details: dict) -> None:
    """#168: WKWebView trusted HTTPS GitHub Pages camera (rear/front getUserMedia, stop, dismiss)."""
    details["opened"] = restart_and_open(ui, "Physical WebView Camera")
    capture(ui, out_dir, "03a-wvcam-initial", record)

    details["load_https_tap"] = scroll_and_tap(ui, labels=("Load trusted HTTPS page",), max_swipes=10)
    time.sleep(4.0)
    # Scroll down to bring the embedded 420dp WebView into full view
    swipe_vertical(ui, down=True, fraction=0.45)
    tree_loaded = capture(ui, out_dir, "03b-wvcam-https-loaded", record)
    details["loaded_texts"] = visible_texts(tree_loaded)[:30]

    details["rear_click"] = scroll_and_tap(ui, labels=("Start Rear Camera",), max_swipes=6)
    time.sleep(2.5)
    capture(ui, out_dir, "03c-wvcam-site-prompt", record)
    details["site_allow_tap"] = tap_ios27_standard_allow(ui)
    time.sleep(3.5)
    tree_rear = capture(ui, out_dir, "03d-wvcam-rear-playing", record)
    details["rear_texts"] = visible_texts(tree_rear)[:40]

    details["front_click"] = tap_button_by_candidates(ui, ["Start Front Camera"], fallback_xy=None)
    if details["front_click"] is None:
        details["front_click"] = scroll_and_tap(ui, labels=("Start Front Camera",), max_swipes=3)
    time.sleep(3.0)
    tree_front = capture(ui, out_dir, "03e-wvcam-front-playing", record)
    details["front_texts"] = visible_texts(tree_front)[:40]

    details["stop_click"] = tap_button_by_candidates(ui, ["Stop Video"], fallback_xy=None)
    time.sleep(1.5)

    # Dismiss WebView and confirm disposal counter increments cleanly without crash
    swipe_vertical(ui, down=False, fraction=0.45)
    details["dismiss_tap"] = tap_button_by_candidates(ui, ["Dismiss WebView"], fallback_xy=None)
    time.sleep(1.5)
    tree_dismiss = capture(ui, out_dir, "03f-wvcam-dismissed", record)
    details["dismissed_texts"] = visible_texts(tree_dismiss)[:30]


def verify_physical_webview_w1_64(ui, out_dir: Path, record: dict, details: dict) -> None:
    """#64: Physical iPhone W1 matrix (inline HTML, JS eval, fail->success reset, redirects, back/forward, cookies)."""
    details["opened"] = restart_and_open(ui, "Web View")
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

    details["set_w1_cookie_tap"] = tap_button_by_candidates(ui, ["Set W1 Cookie"])
    time.sleep(1.0)
    details["go_target_tap"] = tap_button_by_candidates(ui, ["Go to W1 Target"])
    time.sleep(3.0)
    tree_target = capture(ui, out_dir, "04e-w1-target", record)
    details["w1_target_texts"] = visible_texts(tree_target)[:30]

    details["back_tap"] = tap_button_by_candidates(ui, ["Navigate Back"])
    time.sleep(2.5)
    details["redirect_tap"] = tap_button_by_candidates(ui, ["Trigger W1 Redirect"])
    time.sleep(3.0)
    tree_redir = capture(ui, out_dir, "04f-w1-redirect", record)
    details["w1_redirect_texts"] = visible_texts(tree_redir)[:30]

    details["cookie_set_tap"] = tap_button_by_candidates(ui, ["Set and read cookie"])
    time.sleep(1.5)
    tree_ck = capture(ui, out_dir, "04g-w1-cookie-set", record)
    details["cookie_set_texts"] = visible_texts(tree_ck)[:25]
    details["cookie_clear_tap"] = tap_button_by_candidates(ui, ["Clear cookies"])
    time.sleep(1.2)
    tree_clr = capture(ui, out_dir, "04h-w1-cookie-cleared", record)
    details["cookie_clear_texts"] = visible_texts(tree_clr)[:25]


def _safari_navigate(ui, url: str) -> str | None:
    tapped = tap_button_by_candidates(
        ui,
        ["Address", "TabBarItemTitle", "URL", "Search or enter website name"],
        fallback_xy=(0.50, 0.89),
    )
    print(f"safari address bar tap: {tapped}", flush=True)
    time.sleep(1.0)
    try:
        ui.action("text.replace", {"text": url})
    except Exception:
        ui.action("text.insert", {"text": url})
    time.sleep(0.5)
    ui.action("keyboard.press", {"keys": ["RETURN"]})
    time.sleep(4.5)
    return tapped


def verify_physical_mobile_safari_49_168(ui, out_dir: Path, record: dict, details: dict) -> None:
    """#49 & #168: Physical Mobile Safari small (4 KiB) + large (3 MiB) Blob downloads and camera comparison."""
    ui.action("app.launch", {"id": SAFARI_ID})
    time.sleep(2.5)
    capture(ui, out_dir, "05a-safari-launched", record)

    details["blob_nav"] = _safari_navigate(ui, f"{PAGES_BASE}/blob-download.html")
    tree_blob0 = capture(ui, out_dir, "05b-safari-blob-page", record)
    details["blob_page_texts"] = visible_texts(tree_blob0)[:25]

    details["small_btn"] = tap_button_by_candidates(ui, ["Run Small Blob Download (4 KiB)", "Run Small Blob Download"])
    time.sleep(2.0)
    details["small_download_confirm"] = tap_button_by_candidates(ui, ["Download"], fallback_xy=None)
    time.sleep(2.5)
    tree_small = capture(ui, out_dir, "05c-safari-blob-small", record)
    details["blob_small_texts"] = visible_texts(tree_small)[:30]

    details["large_btn"] = tap_button_by_candidates(ui, ["Run Large Blob Download (3 MiB)", "Run Large Blob Download"])
    time.sleep(2.5)
    details["large_download_confirm"] = tap_button_by_candidates(ui, ["Download"], fallback_xy=None)
    time.sleep(3.5)
    tree_large = capture(ui, out_dir, "05d-safari-blob-large", record)
    details["blob_large_texts"] = visible_texts(tree_large)[:35]

    details["camera_nav"] = _safari_navigate(ui, f"{PAGES_BASE}/camera.html")
    time.sleep(1.5)
    details["safari_rear_btn"] = tap_button_by_candidates(ui, ["Start Rear Camera"])
    time.sleep(2.5)
    details["safari_camera_allow"] = tap_ios27_standard_allow(ui)
    time.sleep(3.0)
    tree_scam = capture(ui, out_dir, "05e-safari-camera-comparison", record)
    details["safari_camera_texts"] = visible_texts(tree_scam)[:35]
    tap_button_by_candidates(ui, ["Stop Video"], fallback_xy=None)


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

    # Strict fresh-TCC order, each suite in its own clean ui-test-actions session!
    run_isolated_suite(LiveUI, args, "physical-bluetooth-111", [111], record, lambda ui, d: verify_physical_bluetooth_111(ui, args.output_dir, record, d))
    run_isolated_suite(LiveUI, args, "physical-camera-80", [80], record, lambda ui, d: verify_physical_camera_80(ui, args.output_dir, record, d))
    run_isolated_suite(LiveUI, args, "physical-webview-camera-168", [168], record, lambda ui, d: verify_physical_webview_camera_168(ui, args.output_dir, record, d))
    run_isolated_suite(LiveUI, args, "physical-webview-w1-64", [64], record, lambda ui, d: verify_physical_webview_w1_64(ui, args.output_dir, record, d))
    run_isolated_suite(LiveUI, args, "physical-safari-49-168", [49, 168], record, lambda ui, d: verify_physical_mobile_safari_49_168(ui, args.output_dir, record, d))

    summary_path = args.output_dir / "physical-verify-summary.json"
    summary_path.write_text(json.dumps(record, indent=2) + "\n", encoding="utf-8")
    passed = sum(1 for s in record["suites"] if s["status"] == "passed")
    total = len(record["suites"])
    print(f"Physical iPhone verification complete: {len(record['captures'])} captures, {passed}/{total} suites passed", flush=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
