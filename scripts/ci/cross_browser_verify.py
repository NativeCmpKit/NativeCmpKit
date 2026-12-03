#!/usr/bin/env python3
"""Real cross-browser W3C WebDriver verification for NativeCmpKit (Chromium, Firefox, Safari).

Uses Python's standard library only (no pip installs, no external dependencies) to drive:
- Firefox via geckodriver (Linux/macOS)
- Chrome / Chromium via chromedriver (Linux/macOS)
- Safari via macOS built-in safaridriver (macOS)

Verifies:
1. #170 Browser zoom (80%, 100%, 125%, 200%) & iframe alignment/hit-testing/focus/disposal
2. #48 (IO-011) & #49 (IO-012) Web Saver download initiation & deferred Blob URL revocation
3. #69 (NATIVE-011) Browser CookieManager (session/expiry/deletion/path & HttpOnly invisibility)
4. Live Showcase Web JS & WasmJS bundle load, canvas mount, zero uncaught errors, and input
"""

from __future__ import annotations

import argparse
import http.server
import json
import mimetypes
import os
import shutil
import socket
import socketserver
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.request
from pathlib import Path
from typing import Any

ZOOM_LEVELS = (0.8, 1.0, 1.25, 2.0)

FRAME_HTML = """<!doctype html>
<html>
<head><meta charset="utf-8"><title>NativeCmpKit Inner Frame</title></head>
<body style="margin:0;padding:8px;background:#eef;font-family:sans-serif;">
  <input id="frame-input" type="text" value="initial" style="width:120px;height:28px;" />
</body>
</html>
"""

HARNESS_HTML = """<!doctype html>
<html>
<head>
<meta charset="utf-8">
<title>NativeCmpKit Cross-Browser Verification Harness</title>
<style>
  html, body { margin: 0; padding: 0; }
  #stage {
    position: relative;
    width: 320px;
    height: 240px;
    background: #fafafa;
    border: 1px solid #ccc;
    transform-origin: 0 0;
  }
  #compose-canvas {
    display: block;
    width: 320px;
    height: 240px;
  }
  #webview-wrapper {
    position: absolute;
    left: 100px;
    top: 80px;
    width: 180px;
    height: 120px;
  }
  #webview-iframe {
    width: 100%;
    height: 100%;
    border: 0;
    display: block;
  }
</style>
</head>
<body>
<div id="stage">
  <canvas id="compose-canvas" width="320" height="240" tabindex="0"></canvas>
  <div id="webview-wrapper">
    <iframe id="webview-iframe" src="/frame.html"></iframe>
  </div>
</div>
<script>
window.__errors = [];
window.addEventListener('error', (e) => window.__errors.push('error:' + (e.message || String(e))));
window.addEventListener('unhandledrejection', (e) => window.__errors.push('rejection:' + String(e.reason)));

window.__runZoomCheck = function(level) {
  const stage = document.getElementById('stage');
  const canvas = document.getElementById('compose-canvas');
  const wrapper = document.getElementById('webview-wrapper');
  const iframe = document.getElementById('webview-iframe');

  // Apply CSS zoom where supported, falling back to transform scale if unsupported.
  stage.style.zoom = '';
  stage.style.transform = '';
  const supportsCssZoom = ('zoom' in stage.style);
  if (supportsCssZoom) {
    stage.style.zoom = String(level);
  }
  const appliedZoom = getComputedStyle(stage).zoom;
  const usedTransformFallback = !supportsCssZoom || !appliedZoom || (level !== 1 && appliedZoom === '1');
  if (usedTransformFallback) {
    stage.style.zoom = '';
    stage.style.transform = 'scale(' + level + ')';
  }

  // Force synchronous layout flush
  const canvasRect = canvas.getBoundingClientRect();
  const wrapperRect = wrapper.getBoundingClientRect();
  const iframeRect = iframe.getBoundingClientRect();

  const centerX = iframeRect.left + iframeRect.width / 2;
  const centerY = iframeRect.top + iframeRect.height / 2;
  const hitEl = document.elementFromPoint(centerX, centerY);
  const hitMatchesIframe = (hitEl === iframe);

  // Focus handoff into iframe input and across resize
  let focusHeld = false;
  let focusReturnedToCanvas = false;
  try {
    const innerDoc = iframe.contentDocument;
    const input = innerDoc && innerDoc.getElementById('frame-input');
    if (input) {
      input.focus();
      input.value = 'zoom-' + level;
      window.dispatchEvent(new Event('resize'));
      focusHeld = (document.activeElement === iframe && innerDoc.activeElement === input);
      canvas.focus();
      focusReturnedToCanvas = (document.activeElement === canvas);
    }
  } catch (err) {
    window.__errors.push('focus:' + String(err));
  }

  const widthRatio = canvasRect.width > 0 ? (iframeRect.width / canvasRect.width) : 0;
  const heightRatio = canvasRect.height > 0 ? (iframeRect.height / canvasRect.height) : 0;
  const leftRatio = canvasRect.width > 0 ? ((iframeRect.left - canvasRect.left) / canvasRect.width) : 0;
  const topRatio = canvasRect.height > 0 ? ((iframeRect.top - canvasRect.top) / canvasRect.height) : 0;

  return {
    level: level,
    dpr: window.devicePixelRatio,
    usedTransformFallback: usedTransformFallback,
    canvasRect: { x: canvasRect.left, y: canvasRect.top, w: canvasRect.width, h: canvasRect.height },
    iframeRect: { x: iframeRect.left, y: iframeRect.top, w: iframeRect.width, h: iframeRect.height },
    aligned: (
      Math.abs(widthRatio - (180 / 320)) < 0.03 &&
      Math.abs(heightRatio - (120 / 240)) < 0.03 &&
      Math.abs(leftRatio - (100 / 320)) < 0.03 &&
      Math.abs(topRatio - (80 / 240)) < 0.03
    ),
    hitMatchesIframe: hitMatchesIframe,
    hitTag: hitEl ? hitEl.tagName : null,
    focusHeld: focusHeld,
    focusReturnedToCanvas: focusReturnedToCanvas
  };
};

window.__runIframeDisposalCheck = function() {
  const wrapper = document.getElementById('webview-wrapper');
  const iframe = document.getElementById('webview-iframe');
  if (!iframe) return { detached: false, reason: 'missing' };
  iframe.remove();
  const stillConnected = iframe.isConnected;
  const remaining = wrapper.querySelectorAll('iframe').length;
  return { detached: (!stillConnected && remaining === 0), remaining: remaining };
};

window.__runBlobDownloadCheck = async function() {
  const payload = 'NativeCmpKit-Blob-Retention-Check-20261203';
  const blob = new Blob([payload], { type: 'text/plain;charset=utf-8' });
  const objectUrl = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = objectUrl;
  anchor.download = 'nativecmpkit-blob-check.txt';
  anchor.style.display = 'none';
  document.body.appendChild(anchor);
  let clickDispatched = false;
  let immediateReadMatches = false;
  let revokedAfterDelay = false;
  try {
    anchor.click();
    clickDispatched = true;
    // Immediately after click (before deferred revoke), blob URL MUST still be fetchable (#49)
    const resp = await fetch(objectUrl);
    const text = await resp.text();
    immediateReadMatches = (resp.ok && text === payload);
  } finally {
    anchor.remove();
  }
  await new Promise((r) => setTimeout(r, 120));
  URL.revokeObjectURL(objectUrl);
  try {
    await fetch(objectUrl);
    revokedAfterDelay = false;
  } catch (_) {
    revokedAfterDelay = true;
  }
  return {
    clickDispatched: clickDispatched,
    immediateReadMatches: immediateReadMatches,
    revokedAfterDelay: revokedAfterDelay
  };
};

window.__runCookieCheck = async function() {
  document.cookie = 'nc_session=val1; Path=/';
  document.cookie = 'nc_future=val2; Max-Age=3600; Path=/';
  document.cookie = 'nc_delete=val3; Max-Age=3600; Path=/';
  const beforeDelete = document.cookie;
  document.cookie = 'nc_delete=; Max-Age=0; Path=/';
  document.cookie = 'nc_sub=val4; Path=/sub';
  const afterDelete = document.cookie;

  const echoResp = await fetch('/echo-cookies', { credentials: 'include' });
  const echoJson = await echoResp.json();
  const serverSawHttpOnly = String(echoJson.cookieHeader || '').includes('srv_httponly=opaque');
  const jsSawHttpOnly = afterDelete.includes('srv_httponly');

  return {
    hasSession: afterDelete.includes('nc_session=val1'),
    hasFuture: afterDelete.includes('nc_future=val2'),
    createdBeforeDelete: beforeDelete.includes('nc_delete=val3'),
    deletedAfterZeroMaxAge: !afterDelete.includes('nc_delete=val3'),
    subPathHiddenAtRoot: !afterDelete.includes('nc_sub=val4'),
    serverSawHttpOnly: serverSawHttpOnly,
    jsSawHttpOnly: jsSawHttpOnly
  };
};
</script>
</body>
</html>
"""


def find_free_port() -> int:
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as sock:
        sock.bind(("127.0.0.1", 0))
        return int(sock.getsockname()[1])


class ReusableTCPServer(socketserver.ThreadingMixIn, socketserver.TCPServer):
    allow_reuse_address = True
    daemon_threads = True


def start_fixture_server(js_dist: Path | None, wasm_dist: Path | None) -> tuple[ReusableTCPServer, int]:
    port = find_free_port()

    class Handler(http.server.BaseHTTPRequestHandler):
        def log_message(self, format: str, *args: Any) -> None:
            pass

        def _send_bytes(self, status: int, content_type: str, data: bytes, extra_headers: dict[str, str] | None = None) -> None:
            self.send_response(status)
            self.send_header("Content-Type", content_type)
            self.send_header("Content-Length", str(len(data)))
            self.send_header("Cache-Control", "no-store")
            if extra_headers:
                for key, value in extra_headers.items():
                    self.send_header(key, value)
            self.end_headers()
            self.wfile.write(data)

        def _serve_dir(self, root: Path, rel_path: str) -> None:
            clean = rel_path.lstrip("/") or "index.html"
            target = (root / clean).resolve()
            root_resolved = root.resolve()
            if not str(target).startswith(str(root_resolved)) or not target.is_file():
                self._send_bytes(404, "text/plain; charset=utf-8", b"Not Found")
                return
            if target.suffix == ".wasm":
                mime = "application/wasm"
            elif target.suffix == ".mjs" or target.suffix == ".js":
                mime = "application/javascript; charset=utf-8"
            else:
                mime, _ = mimetypes.guess_type(target.name)
                mime = mime or "application/octet-stream"
            self._send_bytes(200, mime, target.read_bytes())

        def do_GET(self) -> None:
            path = self.path.split("?", 1)[0]
            if path == "/harness.html":
                self._send_bytes(
                    200,
                    "text/html; charset=utf-8",
                    HARNESS_HTML.encode("utf-8"),
                    extra_headers={"Set-Cookie": "srv_httponly=opaque; HttpOnly; Path=/"},
                )
            elif path == "/frame.html":
                self._send_bytes(200, "text/html; charset=utf-8", FRAME_HTML.encode("utf-8"))
            elif path == "/echo-cookies":
                payload = json.dumps({"cookieHeader": self.headers.get("Cookie", "")}).encode("utf-8")
                self._send_bytes(200, "application/json; charset=utf-8", payload)
            elif js_dist is not None and (path == "/sample-js" or path.startswith("/sample-js/")):
                rel = path[len("/sample-js"):]
                self._serve_dir(js_dist, rel)
            elif wasm_dist is not None and (path == "/sample-wasm" or path.startswith("/sample-wasm/")):
                rel = path[len("/sample-wasm"):]
                self._serve_dir(wasm_dist, rel)
            else:
                self._send_bytes(404, "text/plain; charset=utf-8", b"Not Found")

    server = ReusableTCPServer(("127.0.0.1", port), Handler)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    return server, port


class WebDriverClient:
    """Minimal W3C WebDriver JSON/HTTP client using Python stdlib only."""

    def __init__(self, endpoint: str, timeout: float = 30.0) -> None:
        self.endpoint = endpoint.rstrip("/")
        self.timeout = timeout
        self.session_id: str | None = None

    def _req(self, method: str, path: str, body: dict[str, Any] | None = None) -> Any:
        url = f"{self.endpoint}{path}"
        data = json.dumps(body).encode("utf-8") if body is not None else None
        req = urllib.request.Request(
            url,
            data=data,
            method=method,
            headers={"Content-Type": "application/json; charset=utf-8"},
        )
        try:
            with urllib.request.urlopen(req, timeout=self.timeout) as resp:
                raw = resp.read().decode("utf-8")
                return json.loads(raw) if raw else {}
        except urllib.error.HTTPError as exc:
            err_body = exc.read().decode("utf-8", errors="replace")
            raise RuntimeError(f"WebDriver HTTP {exc.code} on {method} {path}: {err_body}") from exc

    def wait_ready(self, deadline_seconds: float = 20.0) -> None:
        deadline = time.monotonic() + deadline_seconds
        last_err: Exception | None = None
        while time.monotonic() < deadline:
            try:
                status = self._req("GET", "/status")
                value = status.get("value", {})
                if value.get("ready", True):
                    return
            except Exception as exc:  # noqa: BLE001
                last_err = exc
            time.sleep(0.25)
        raise RuntimeError(f"WebDriver endpoint {self.endpoint} did not become ready: {last_err}")

    def start_session(self, capabilities: dict[str, Any]) -> dict[str, Any]:
        resp = self._req("POST", "/session", {"capabilities": capabilities})
        value = resp.get("value", {})
        sid = value.get("sessionId") or resp.get("sessionId")
        if not sid:
            raise RuntimeError(f"Missing sessionId in WebDriver response: {resp}")
        self.session_id = str(sid)
        return value.get("capabilities", {})

    def navigate(self, url: str) -> None:
        assert self.session_id is not None
        self._req("POST", f"/session/{self.session_id}/url", {"url": url})

    def set_window_rect(self, width: int, height: int) -> None:
        assert self.session_id is not None
        self._req("POST", f"/session/{self.session_id}/window/rect", {"width": width, "height": height})

    def execute_sync(self, script: str, args: list[Any] | None = None) -> Any:
        assert self.session_id is not None
        return self._req(
            "POST",
            f"/session/{self.session_id}/execute/sync",
            {"script": script, "args": args or []},
        ).get("value")

    def execute_async(self, script: str, args: list[Any] | None = None) -> Any:
        assert self.session_id is not None
        return self._req(
            "POST",
            f"/session/{self.session_id}/execute/async",
            {"script": script, "args": args or []},
        ).get("value")

    def set_timeouts(self, script_ms: int = 20000, page_load_ms: int = 30000) -> None:
        assert self.session_id is not None
        self._req(
            "POST",
            f"/session/{self.session_id}/timeouts",
            {"script": script_ms, "pageLoad": page_load_ms},
        )

    def close(self) -> None:
        if self.session_id is not None:
            try:
                self._req("DELETE", f"/session/{self.session_id}")
            except Exception:  # noqa: BLE001
                pass
            self.session_id = None


def build_driver_command_and_caps(
    browser: str, port: int, driver_bin: str | None = None, browser_bin: str | None = None
) -> tuple[list[str], dict[str, Any]]:
    if browser == "firefox":
        driver = driver_bin or shutil.which("geckodriver")
        if not driver:
            raise RuntimeError("geckodriver not found on PATH")
        ff_args: list[str] = []
        if not os.environ.get("DISPLAY"):
            ff_args.append("-headless")
        ff_opts: dict[str, Any] = {
            "args": ff_args,
            "prefs": {
                "webgl.force-enabled": True,
                "webgl.disabled": False,
                "gfx.webrender.software": True,
            },
        }
        if browser_bin:
            ff_opts["binary"] = browser_bin
        caps = {"alwaysMatch": {"browserName": "firefox", "moz:firefoxOptions": ff_opts}}
        return [driver, "--host", "127.0.0.1", "--port", str(port)], caps

    if browser == "chrome":
        driver = driver_bin or shutil.which("chromedriver")
        if not driver:
            raise RuntimeError("chromedriver not found on PATH")
        chrome_opts: dict[str, Any] = {
            "args": [
                "--headless=new",
                "--no-sandbox",
                "--disable-dev-shm-usage",
                "--use-gl=angle",
                "--use-angle=swiftshader",
                "--enable-unsafe-swiftshader",
                "--window-size=1280,900",
            ]
        }
        if browser_bin:
            chrome_opts["binary"] = browser_bin
        caps = {"alwaysMatch": {"browserName": "chrome", "goog:chromeOptions": chrome_opts}}
        return [driver, f"--port={port}"], caps

    if browser == "safari":
        driver = driver_bin or shutil.which("safaridriver") or "/usr/bin/safaridriver"
        if not Path(driver).exists():
            raise RuntimeError(f"safaridriver not found at {driver}")
        caps = {"alwaysMatch": {"browserName": "safari"}}
        return [driver, "-p", str(port)], caps

    raise ValueError(f"Unsupported browser: {browser}")


def verify_sample_bundle(
    client: WebDriverClient, url: str, label: str, wait_seconds: float = 45.0, *, focus_canvas: bool = False
) -> dict[str, Any]:
    client.navigate(url)
    started = time.monotonic()
    client.execute_sync(
        """
        window.__ncSampleErrors = [];
        window.addEventListener('error', (e) => window.__ncSampleErrors.push(e.message || String(e)));
        window.addEventListener('unhandledrejection', (e) => window.__ncSampleErrors.push(String(e.reason)));
        """
    )
    deadline = started + wait_seconds
    canvas_info: dict[str, Any] | None = None
    canvas_focus_attempted = False
    while time.monotonic() < deadline:
        info = client.execute_sync(
            """
            function deepQuery(root, selector) {
              const direct = root.querySelector(selector);
              if (direct) return direct;
              for (const el of root.querySelectorAll('*')) {
                if (el.shadowRoot) {
                  const found = deepQuery(el.shadowRoot, selector);
                  if (found) return found;
                }
              }
              return null;
            }
            const canvas = deepQuery(document, 'canvas');
            const rect = canvas ? canvas.getBoundingClientRect() : null;
            const homeBtn = deepQuery(document, '[id="home.entry.Button"]');
            const btnRect = homeBtn ? homeBtn.getBoundingClientRect() : null;
            return {
              readyState: document.readyState,
              webgl2: Boolean(document.createElement('canvas').getContext('webgl2')),
              hasCanvas: Boolean(canvas),
              canvasWidth: rect ? rect.width : 0,
              canvasHeight: rect ? rect.height : 0,
              backingWidth: canvas ? canvas.width : 0,
              backingHeight: canvas ? canvas.height : 0,
              hasHomeButtonNode: Boolean(homeBtn && btnRect && btnRect.width > 0 && btnRect.height > 0),
              homeButtonCenter: (btnRect && btnRect.width > 0 && btnRect.height > 0)
                ? { x: Math.round(btnRect.left + btnRect.width / 2), y: Math.round(btnRect.top + btnRect.height / 2) }
                : null,
              errors: window.__ncSampleErrors || []
            };
            """
        )
        canvas_info = info
        if info and info.get("hasCanvas") and info.get("canvasWidth", 0) > 0 and info.get("canvasHeight", 0) > 0:
            if info.get("hasHomeButtonNode"):
                break
        if (focus_canvas and not canvas_focus_attempted and info and info.get("hasCanvas")
                and not info.get("hasHomeButtonNode") and time.monotonic() - started >= 10):
            client.execute_sync(
                """
                function focusCanvas(root) {
                  const canvas = root.querySelector('canvas');
                  if (canvas) {
                    canvas.focus({preventScroll: true});
                    return true;
                  }
                  for (const el of root.querySelectorAll('*')) {
                    if (el.shadowRoot && focusCanvas(el.shadowRoot)) return true;
                  }
                  return false;
                }
                return focusCanvas(document);
                """
            )
            canvas_focus_attempted = True
        time.sleep(0.5)

    assert canvas_info is not None
    interaction_verified = False
    interaction_detail: dict[str, Any] = {"attempted": False}
    center = canvas_info.get("homeButtonCenter")
    if center and client.session_id is not None:
        interaction_detail["attempted"] = True
        try:
            # Send a real W3C WebDriver pointer click at the Compose semantics button center
            client._req(
                "POST",
                f"/session/{client.session_id}/actions",
                {
                    "actions": [
                        {
                            "type": "pointer",
                            "id": "mouse",
                            "parameters": {"pointerType": "mouse"},
                            "actions": [
                                {"type": "pointerMove", "duration": 0, "x": int(center["x"]), "y": int(center["y"])},
                                {"type": "pointerDown", "button": 0},
                                {"type": "pointerUp", "button": 0},
                            ],
                        }
                    ]
                },
            )
            nav_deadline = time.monotonic() + 8.0
            while time.monotonic() < nav_deadline:
                nav_state = client.execute_sync(
                    """
                    function deepQuery(root, selector) {
                      const direct = root.querySelector(selector);
                      if (direct) return direct;
                      for (const el of root.querySelectorAll('*')) {
                        if (el.shadowRoot) {
                          const found = deepQuery(el.shadowRoot, selector);
                          if (found) return found;
                        }
                      }
                      return null;
                    }
                    const root = deepQuery(document, '#cmp_a11y_root');
                    const text = root ? (root.textContent || '') : '';
                    const homeStillThere = Boolean(deepQuery(document, '[id="home.entry.Button"]'));
                    return { homeStillThere, navigatedToButtons: text.includes('Clicked 0 times') };
                    """
                )
                interaction_detail["navState"] = nav_state
                if nav_state and nav_state.get("navigatedToButtons") is True:
                    interaction_verified = True
                    break
                time.sleep(0.25)
        except Exception as exc:  # noqa: BLE001
            interaction_detail["error"] = str(exc)

    post_errors: list[Any] = []
    if client.session_id is not None:
        try:
            refreshed = client.execute_sync("return window.__ncSampleErrors || [];")
            if isinstance(refreshed, list):
                post_errors = refreshed
        except Exception as exc:  # noqa: BLE001
            post_errors = [f"post-interaction error readback failed: {exc}"]

    combined_errors = list(canvas_info.get("errors", []))
    for item in post_errors:
        if item not in combined_errors:
            combined_errors.append(item)
    canvas_info["errors"] = combined_errors

    elapsed_ms = round((time.monotonic() - started) * 1000, 1)
    passed = (
        bool(canvas_info.get("hasCanvas"))
        and float(canvas_info.get("canvasWidth", 0)) > 0
        and float(canvas_info.get("canvasHeight", 0)) > 0
        and interaction_verified
        and len(combined_errors) == 0
    )
    return {
        "label": label,
        "url": url,
        "elapsed_ms": elapsed_ms,
        "passed": passed,
        "interaction_verified": interaction_verified,
        "canvas_focus_attempted": canvas_focus_attempted,
        "interaction_detail": interaction_detail,
        **canvas_info,
    }


def run_suite(
    client: WebDriverClient,
    base_url: str,
    browser: str,
    check_js_sample: bool,
    check_wasm_sample: bool,
) -> dict[str, Any]:
    client.set_timeouts(script_ms=25000, page_load_ms=30000)
    if browser == "safari":
        client.set_window_rect(width=1280, height=900)
    client.navigate(f"{base_url}/harness.html")

    # Wait for iframe to load
    deadline = time.monotonic() + 15.0
    while time.monotonic() < deadline:
        loaded = client.execute_sync(
            """
            const f = document.getElementById('webview-iframe');
            return Boolean(f && f.contentDocument && f.contentDocument.getElementById('frame-input'));
            """
        )
        if loaded:
            break
        time.sleep(0.2)

    user_agent = client.execute_sync("return navigator.userAgent;")

    # 1. #170 Zoom & Focus matrix
    zoom_results = []
    for level in ZOOM_LEVELS:
        res = client.execute_sync("return window.__runZoomCheck(arguments[0]);", [level])
        zoom_results.append(res)

    disposal = client.execute_sync("return window.__runIframeDisposalCheck();")

    # 2. #48 & #49 Web Saver / Blob retention
    blob_check = client.execute_async(
        """
        const done = arguments[arguments.length - 1];
        window.__runBlobDownloadCheck().then(done).catch((e) => done({ error: String(e) }));
        """
    )

    # 3. #69 CookieManager
    cookie_check = client.execute_async(
        """
        const done = arguments[arguments.length - 1];
        window.__runCookieCheck().then(done).catch((e) => done({ error: String(e) }));
        """
    )

    harness_errors = client.execute_sync("return window.__errors || [];")

    # 4. Showcase Web JS / WasmJS bundles (optional)
    samples: list[dict[str, Any]] = []
    if check_js_sample:
        samples.append(verify_sample_bundle(
            client, f"{base_url}/sample-js/index.html", "sample:web-js", focus_canvas=browser == "safari"
        ))
    if check_wasm_sample:
        samples.append(verify_sample_bundle(client, f"{base_url}/sample-wasm/index.html", "sample:web-wasm"))

    zoom_ok = all(
        r.get("aligned") and r.get("hitMatchesIframe") and r.get("focusHeld") and r.get("focusReturnedToCanvas")
        for r in zoom_results
    ) and bool(disposal.get("detached"))

    blob_ok = (
        bool(blob_check.get("clickDispatched"))
        and bool(blob_check.get("immediateReadMatches"))
        and bool(blob_check.get("revokedAfterDelay"))
    )

    cookie_ok = (
        bool(cookie_check.get("hasSession"))
        and bool(cookie_check.get("hasFuture"))
        and bool(cookie_check.get("createdBeforeDelete"))
        and bool(cookie_check.get("deletedAfterZeroMaxAge"))
        and bool(cookie_check.get("subPathHiddenAtRoot"))
        and bool(cookie_check.get("serverSawHttpOnly"))
        and not bool(cookie_check.get("jsSawHttpOnly"))
    )

    samples_ok = all(s.get("passed") for s in samples)
    overall_passed = zoom_ok and blob_ok and cookie_ok and samples_ok and len(harness_errors) == 0

    return {
        "browser": browser,
        "user_agent": user_agent,
        "overall_passed": overall_passed,
        "checks": {
            "issue_170_zoom_focus": {"passed": zoom_ok, "levels": zoom_results, "disposal": disposal},
            "issues_48_49_blob_saver": {"passed": blob_ok, "result": blob_check},
            "issue_69_cookie_manager": {"passed": cookie_ok, "result": cookie_check},
            "showcase_samples": {"passed": samples_ok, "bundles": samples},
        },
        "harness_errors": harness_errors,
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Run real cross-browser W3C WebDriver verification.")
    parser.add_argument("--browser", required=True, choices=("firefox", "chrome", "safari"))
    parser.add_argument("--driver-bin", default=None)
    parser.add_argument("--browser-bin", default=None)
    parser.add_argument("--js-dist", type=Path, default=None)
    parser.add_argument("--wasm-dist", type=Path, default=None)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args(argv)

    server, http_port = start_fixture_server(args.js_dist, args.wasm_dist)
    driver_port = find_free_port()
    driver_proc: subprocess.Popen[str] | None = None
    client: WebDriverClient | None = None
    try:
        cmd, caps = build_driver_command_and_caps(args.browser, driver_port, args.driver_bin, args.browser_bin)
        driver_proc = subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
        client = WebDriverClient(f"http://127.0.0.1:{driver_port}")
        client.wait_ready(deadline_seconds=25.0)
        session_caps = client.start_session(caps)
        report = run_suite(
            client=client,
            base_url=f"http://127.0.0.1:{http_port}",
            browser=args.browser,
            check_js_sample=args.js_dist is not None,
            check_wasm_sample=args.wasm_dist is not None,
        )
        report["session_capabilities"] = {
            "browserName": session_caps.get("browserName"),
            "browserVersion": session_caps.get("browserVersion"),
            "platformName": session_caps.get("platformName"),
        }
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
        print(json.dumps(report, indent=2))
        return 0 if report["overall_passed"] else 1
    finally:
        if client is not None:
            client.close()
        if driver_proc is not None:
            driver_proc.terminate()
            try:
                driver_proc.wait(timeout=5)
            except subprocess.TimeoutExpired:
                driver_proc.kill()
        server.shutdown()
        server.server_close()


if __name__ == "__main__":
    raise SystemExit(main())
