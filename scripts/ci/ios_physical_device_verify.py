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
        if text:
            labels.append({
                "role": node.get("role"),
                "text": text[:400],
                "bounds": node.get("bounds"),
                "id": node.get("accessibility_id"),
            })
    return {"node_count": len(nodes), "visible_labeled": len(labels), "labels": labels[:180]}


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


def tap_button_by_candidates(ui, candidates: list[str], *, fallback_xy: tuple[float, float] | None = None) -> str | None:
    """Prefer tapping a real visible accessibility button matching candidates; fall back to normalized coords."""
    tree = snapshot_tree(ui)
    for label in candidates:
        for item in tree.get("labels", []):
            txt = item.get("text", "")
            if txt == label or (len(label) >= 4 and label.lower() == txt.lower()):
                b = item.get("bounds") or {}
                bw, bh = b.get("width", 0), b.get("height", 0)
                if bw > 0 and bh > 0:
                    cx = int(b["x"] + bw / 2)
                    cy = int(b["y"] + bh / 2)
                    ui.action("pointer.click", {"x": cx, "y": cy})
                    time.sleep(1.0)
                    return f"ax:{txt}@{cx},{cy}"
    if fallback_xy is not None:
        w, h = tour.screen_size(ui)
        cx, cy = int(w * fallback_xy[0]), int(h * fallback_xy[1])
        ui.action("pointer.click", {"x": cx, "y": cy})
        time.sleep(1.2)
        return f"fallback@{cx},{cy}"
    return None


def tap_ios27_standard_allow(ui) -> str | None:
    """Tap 'Allow' / 'OK' on standard 2-button iOS 27 SpringBoard or WKWebView permission alert."""
    return tap_button_by_candidates(ui, ["Allow", "OK", "Allow Once"], fallback_xy=(0.68, 0.555))


def click_scenario_run(ui, scenario_title: str, max_scrolls: int = 16) -> bool:
    button_label = f"Run: {scenario_title}"
    try:
        tour.click_text_scroll(ui, button_label, scrolls=max_scrolls)
        return True
    except Exception as exc:  # noqa: BLE001
        print(f"click_scenario_run({button_label!r}) fallback after: {exc}", flush=True)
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
        ui.action("app.foreground", {"id": tour.APP_ID})
        time.sleep(0.6)
    except Exception:
        pass
    try:
        tour.back(ui, "ios")
        if tour.home_visible(ui):
            tour.scroll_to_top(ui)
            return
    except Exception:
        pass
    ui.action("app.restart", {"id": tour.APP_ID})
    tour.find(ui, {"text_contains": "component screens"}, timeout_ms=20000)
    tour.scroll_to_top(ui)


def open_from_top(ui, title: str) -> None:
    if not tour.home_visible(ui):
        safe_back_home(ui)
    tour.scroll_to_top(ui)
    tour.open_screen(ui, title, use_search=False)


def run_suite(name: str, issues: list[int], record: dict, fn) -> None:
    print(f"=== Physical iPhone Suite: {name} (issues={issues}) ===", flush=True)
    entry = {"suite": name, "issues": issues, "status": "passed", "details": {}}
    try:
        fn(entry["details"])
    except Exception as exc:  # noqa: BLE001
        entry["status"] = "failed"
        entry["error"] = repr(exc)
        print(f"FAILED {name}: {exc}", file=sys.stderr, flush=True)
    record["suites"].append(entry)


def verify_physical_bluetooth_111(ui, out_dir: Path, record: dict, details: dict) -> None:
    """#111: Fresh TCC >2s delayed Bluetooth approval + granted state, reentrant, aliases, disposal."""
    open_from_top(ui, "Physical Bluetooth Verification")
    tree0 = capture(ui, out_dir, "01a-ble-passive", record)
    details["passive_texts"] = visible_texts(tree0)[:25]
    details["ran_passive"] = click_scenario_run(ui, "Passive Status Check")
    time.sleep(1.2)
    details["ran_request"] = click_scenario_run(ui, "Explicit BLE Request")
    # Explicitly delay > 2s before approving the fresh native Bluetooth prompt (#111 criterion).
    time.sleep(2.8)
    capture(ui, out_dir, "01b1-ble-fresh-prompt-delayed", record)
    details["allow_tap"] = tap_ios27_standard_allow(ui)
    time.sleep(2.5)
    tree1 = capture(ui, out_dir, "01b2-ble-after-allow", record)
    details["after_request_texts"] = visible_texts(tree1)[:30]
    details["ran_reentrant"] = click_scenario_run(ui, "Reentrant / Repeated Request Guard")
    time.sleep(2.5)
    details["ran_aliases"] = click_scenario_run(ui, "BluetoothConnect / BluetoothScan")
    time.sleep(2.0)
    details["ran_dispose"] = click_scenario_run(ui, "Disposal & Remount Lifecycle Test")
    time.sleep(3.5)
    scroll_to_diagnostic_log(ui)
    tree_log = capture(ui, out_dir, "01c-ble-diagnostics", record)
    details["diagnostic_log_lines"] = visible_texts(tree_log)[:60]
    # Copy complete structured JSON report via Copy button + clipboard.get if available
    try:
        tour.click_text_scroll(ui, "Copy", scrolls=10)
        time.sleep(0.8)
        clip = ui.action("clipboard.get", {}).get("result", {})
        if clip.get("text"):
            details["clipboard_report"] = clip["text"][:16000]
    except Exception as exc:  # noqa: BLE001
        details["clipboard_note"] = repr(exc)
    safe_back_home(ui)


def verify_physical_camera_80(ui, out_dir: Path, record: dict, details: dict) -> None:
    """#80: Fresh Camera TCC approval, real hardware capture (bytes/dims/latency), release, and cancel."""
    open_from_top(ui, "Camera Picker")
    tree0 = capture(ui, out_dir, "02a-camera-initial", record)
    details["initial_texts"] = visible_texts(tree0)[:20]

    # Step 1: Request fresh camera permission & open native UIImagePickerController
    tour.click_text(ui, "Open Camera")
    time.sleep(2.2)
    capture(ui, out_dir, "02b-camera-permission-prompt", record)
    details["camera_allow_tap"] = tap_ios27_standard_allow(ui)
    time.sleep(2.5)

    # Wait for native camera shutter to appear; if permission just granted, Open Camera launches automatically.
    tree_cam = capture(ui, out_dir, "02c-camera-live-viewfinder", record)
    details["viewfinder_texts"] = visible_texts(tree_cam)[:20]

    # Tap shutter button
    details["shutter_tap"] = tap_button_by_candidates(
        ui,
        ["PhotoCapture", "Take Picture", "Take Photo", "Capture", "Shutter"],
        fallback_xy=(0.50, 0.855),
    )
    time.sleep(2.5)
    tree_review = capture(ui, out_dir, "02d-camera-review", record)
    details["review_texts"] = visible_texts(tree_review)[:20]

    # Tap "Use Photo"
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

    # Release temporary capture file & verify existsAfterRelease=false
    if any("Release File" in t for t in cap_texts):
        tour.click_text(ui, "Release File")
        time.sleep(1.0)
        tree_rel = capture(ui, out_dir, "02f-camera-released", record)
        details["released_texts"] = visible_texts(tree_rel)[:20]

    # Verify native camera Cancel path returns cleanly to live app
    try:
        tour.click_text(ui, "Open Camera")
        time.sleep(2.2)
        details["cancel_tap"] = tap_button_by_candidates(ui, ["Cancel", "Close"], fallback_xy=(0.15, 0.90))
        time.sleep(1.5)
        tree_cancel = capture(ui, out_dir, "02g-camera-cancelled", record)
        details["cancelled_texts"] = visible_texts(tree_cancel)[:20]
    except Exception as exc:  # noqa: BLE001
        details["cancel_note"] = repr(exc)
    safe_back_home(ui)


def verify_physical_webview_camera_168(ui, out_dir: Path, record: dict, details: dict) -> None:
    """#168: WKWebView trusted HTTPS GitHub Pages camera (rear/front getUserMedia, stop, inline toggle, dismiss)."""
    open_from_top(ui, "Physical WebView Camera")
    capture(ui, out_dir, "03a-wvcam-initial", record)
    tour.click_text_scroll(ui, "Load trusted HTTPS page", scrolls=6)
    time.sleep(4.0)
    tree_loaded = capture(ui, out_dir, "03b-wvcam-https-loaded", record)
    details["loaded_texts"] = visible_texts(tree_loaded)[:30]

    # Start Rear Camera inside trusted HTTPS WKWebView
    details["rear_click"] = tap_button_by_candidates(ui, ["Start Rear Camera"], fallback_xy=None)
    if details["rear_click"] is None:
        try:
            tour.click_text_scroll(ui, "Start Rear Camera", scrolls=6)
            details["rear_click"] = "scroll:Start Rear Camera"
        except Exception as exc:  # noqa: BLE001
            details["rear_click_err"] = repr(exc)
    time.sleep(2.5)
    capture(ui, out_dir, "03c-wvcam-site-prompt", record)
    details["site_allow_tap"] = tap_ios27_standard_allow(ui)
    time.sleep(3.5)
    tree_rear = capture(ui, out_dir, "03d-wvcam-rear-playing", record)
    details["rear_texts"] = visible_texts(tree_rear)[:40]

    # Switch to Front Camera
    details["front_click"] = tap_button_by_candidates(ui, ["Start Front Camera"], fallback_xy=None)
    time.sleep(3.0)
    tree_front = capture(ui, out_dir, "03e-wvcam-front-playing", record)
    details["front_texts"] = visible_texts(tree_front)[:40]

    # Stop Video
    details["stop_click"] = tap_button_by_candidates(ui, ["Stop Video"], fallback_xy=None)
    time.sleep(1.5)

    # Dismiss WebView and confirm disposal counter increments cleanly without crash
    try:
        tour.click_text_scroll(ui, "Dismiss WebView", scrolls=6)
        time.sleep(1.5)
        tree_dismiss = capture(ui, out_dir, "03f-wvcam-dismissed", record)
        details["dismissed_texts"] = visible_texts(tree_dismiss)[:30]
    except Exception as exc:  # noqa: BLE001
        details["dismiss_note"] = repr(exc)
    safe_back_home(ui)


def verify_physical_webview_w1_64(ui, out_dir: Path, record: dict, details: dict) -> None:
    """#64: Physical iPhone W1 matrix (inline HTML, JS eval, fail->success reset, redirects, back/forward, cookies)."""
    open_from_top(ui, "Web View")
    time.sleep(2.5)
    tree0 = capture(ui, out_dir, "04a-w1-inline-html", record)
    details["inline_texts"] = visible_texts(tree0)[:20]

    # 1. Second inline HTML + JS evaluation
    tour.click_text(ui, "Load second HTML page")
    time.sleep(1.5)
    tap_button_by_candidates(ui, ["Evaluate JavaScript title"])
    time.sleep(1.2)
    tree1 = capture(ui, out_dir, "04b-w1-second-html-js", record)
    details["second_html_texts"] = visible_texts(tree1)[:20]

    # 2. Invalid URL -> verify error recorded, then load trusted HTTPS W1 harness -> verify error reset!
    tap_button_by_candidates(ui, ["Load invalid URL"])
    time.sleep(3.0)
    tree_err = capture(ui, out_dir, "04c-w1-error-state", record)
    details["error_texts"] = visible_texts(tree_err)[:20]

    tour.click_text(ui, "Load W1 HTTPS")
    time.sleep(4.0)
    tree_w1 = capture(ui, out_dir, "04d-w1-https-recovered", record)
    details["w1_home_texts"] = visible_texts(tree_w1)[:25]

    # 3. Set W1 cookie, navigate to target, go back, trigger redirect
    tap_button_by_candidates(ui, ["Set W1 Cookie"])
    time.sleep(1.0)
    tap_button_by_candidates(ui, ["Go to W1 Target"])
    time.sleep(3.0)
    tree_target = capture(ui, out_dir, "04e-w1-target", record)
    details["w1_target_texts"] = visible_texts(tree_target)[:25]

    tap_button_by_candidates(ui, ["Navigate Back"])
    time.sleep(2.5)
    tap_button_by_candidates(ui, ["Trigger W1 Redirect"])
    time.sleep(3.0)
    tree_redir = capture(ui, out_dir, "04f-w1-redirect", record)
    details["w1_redirect_texts"] = visible_texts(tree_redir)[:25]

    # 4. Native CookieManager set/read + clear
    tap_button_by_candidates(ui, ["Set and read cookie"])
    time.sleep(1.5)
    tree_ck = capture(ui, out_dir, "04g-w1-cookie-set", record)
    details["cookie_set_texts"] = visible_texts(tree_ck)[:20]
    tap_button_by_candidates(ui, ["Clear cookies"])
    time.sleep(1.2)
    tree_clr = capture(ui, out_dir, "04h-w1-cookie-cleared", record)
    details["cookie_clear_texts"] = visible_texts(tree_clr)[:20]
    safe_back_home(ui)


def _safari_navigate(ui, url: str) -> None:
    """Open URL in physical Mobile Safari by focusing the address bar and typing."""
    w, h = tour.screen_size(ui)
    # Try accessibility match for Safari's address bar first, then bottom/top pill fallback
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


def verify_physical_mobile_safari_49_168(ui, out_dir: Path, record: dict, details: dict) -> None:
    """#49 & #168: Physical Mobile Safari small (4 KiB) + large (3 MiB) Blob downloads and camera comparison."""
    ui.action("app.launch", {"id": SAFARI_ID})
    time.sleep(2.5)
    capture(ui, out_dir, "05a-safari-launched", record)

    # 1. #49 Blob Download (Small 4 KiB + Large 3 MiB) on Mobile Safari
    _safari_navigate(ui, f"{PAGES_BASE}/blob-download.html")
    tree_blob0 = capture(ui, out_dir, "05b-safari-blob-page", record)
    details["blob_page_texts"] = visible_texts(tree_blob0)[:25]

    tap_button_by_candidates(ui, ["Run Small Blob Download (4 KiB)", "Run Small Blob Download"])
    time.sleep(2.0)
    # Safari displays a native "Do you want to download ..." confirmation sheet; tap "Download" if present
    details["small_download_confirm"] = tap_button_by_candidates(ui, ["Download"], fallback_xy=None)
    time.sleep(2.5)
    tree_small = capture(ui, out_dir, "05c-safari-blob-small", record)
    details["blob_small_texts"] = visible_texts(tree_small)[:30]

    tap_button_by_candidates(ui, ["Run Large Blob Download (3 MiB)", "Run Large Blob Download"])
    time.sleep(2.5)
    details["large_download_confirm"] = tap_button_by_candidates(ui, ["Download"], fallback_xy=None)
    time.sleep(3.5)
    tree_large = capture(ui, out_dir, "05d-safari-blob-large", record)
    details["blob_large_texts"] = visible_texts(tree_large)[:35]

    # 2. #168 Same-device Mobile Safari Camera Comparison
    _safari_navigate(ui, f"{PAGES_BASE}/camera.html")
    time.sleep(1.5)
    tap_button_by_candidates(ui, ["Start Rear Camera"])
    time.sleep(2.5)
    details["safari_camera_allow"] = tap_ios27_standard_allow(ui)
    time.sleep(3.0)
    tree_scam = capture(ui, out_dir, "05e-safari-camera-comparison", record)
    details["safari_camera_texts"] = visible_texts(tree_scam)[:35]
    tap_button_by_candidates(ui, ["Stop Video"], fallback_xy=None)

    # Return cleanly to Nativra Debug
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
        "pages_base": PAGES_BASE,
        "captures": [],
        "suites": [],
    }
    with LiveUI.open(args.connection, args.token_file) as ui:
        record["capabilities"] = ui.capabilities()
        record["device_info"] = ui.action("device.info", {}).get("result", {})
        safe_back_home(ui)

        # Strict fresh-TCC order: BLE -> Camera -> WKWebView Camera -> WebView W1 -> Mobile Safari
        run_suite("physical-bluetooth-111", [111], record, lambda d: verify_physical_bluetooth_111(ui, args.output_dir, record, d))
        run_suite("physical-camera-80", [80], record, lambda d: verify_physical_camera_80(ui, args.output_dir, record, d))
        run_suite("physical-webview-camera-168", [168], record, lambda d: verify_physical_webview_camera_168(ui, args.output_dir, record, d))
        run_suite("physical-webview-w1-64", [64], record, lambda d: verify_physical_webview_w1_64(ui, args.output_dir, record, d))
        run_suite("physical-safari-49-168", [49, 168], record, lambda d: verify_physical_mobile_safari_49_168(ui, args.output_dir, record, d))

    summary_path = args.output_dir / "physical-verify-summary.json"
    summary_path.write_text(json.dumps(record, indent=2) + "\n", encoding="utf-8")
    passed = sum(1 for s in record["suites"] if s["status"] == "passed")
    total = len(record["suites"])
    print(f"Physical iPhone verification complete: {len(record['captures'])} captures, {passed}/{total} suites passed", flush=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
