#!/usr/bin/env python3
"""Real cross-browser W3C WebDriver verification for NativeCmpKit (Chromium, Firefox, Safari).

Uses Python's standard library only (no pip installs, no external dependencies) to drive:
- Firefox via geckodriver (Linux/macOS)
- Chrome / Chromium via chromedriver (Linux/macOS)
- Safari via macOS built-in safaridriver (macOS)

Verifies:
1. #170 Browser zoom (80%, 100%, 125%, 200%) & iframe alignment/hit-testing/focus/disposal
2. #48 (IO-011) & #49 (IO-012) Compiled saver outcomes and harness Blob URL retention
3. #69 (NATIVE-011) Compiled CookieManager behavior and server-observed HttpOnly logout
4. Live Showcase Web JS & WasmJS bundle load, canvas mount, zero uncaught errors, and input
"""

from __future__ import annotations

import argparse
import http.server
import json
import mimetypes
import os
import re
import shutil
import socket
import socketserver
import subprocess
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from collections.abc import Callable
from pathlib import Path
from typing import Any

ZOOM_LEVELS = (0.8, 1.0, 1.25, 2.0)
SAMPLE_ZOOM_LEVELS = (0.5, 1.0, 1.5, 2.0)
HTTP_ONLY_COOKIE = "srv_httponly=opaque; HttpOnly; Path=/"
COOKIE_SCOPE_PATHS = ("/scoped/path-a/", "/scoped/path-b/")
PROBE_QUERY = "nativecmpkit_probe=1"
SAVER_FILE_NAME = "nativecmpkit-probe.txt"
SAVER_PAYLOAD = b"NativeCmpKit-CrossBrowser-Verify-Payload"
SAMPLE_BOOTSTRAP = """
<script>
(() => {
  document.documentElement.style.zoom = String(ZOOM_LEVEL);
  const sample = {errors: [], resizeCount: 0, pointerDowns: 0, keyDowns: []};
  window.__ncSample = sample;
  window.addEventListener('error', (event) => {
    sample.errors.push(event.message || 'resource error: ' + (event.target.src || event.target.href));
  }, true);
  window.addEventListener('unhandledrejection', (event) => sample.errors.push(String(event.reason)));
  const consoleError = console.error;
  console.error = function(...args) {
    sample.errors.push('console.error: ' + args.map(String).join(' '));
    return consoleError.apply(console, args);
  };
  window.addEventListener('resize', () => sample.resizeCount++);
  window.addEventListener('pointerdown', (event) => {
    if (event.isTrusted) sample.pointerDowns++;
  }, true);
  window.addEventListener('keydown', (event) => {
    if (event.isTrusted) sample.keyDowns.push(event.key);
  }, true);
})();
</script>
"""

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
    distributions = {"sample-js": js_dist, "sample-wasm": wasm_dist}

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

        def _serve_dir(
            self, root: Path, rel_path: str, zoom: str | None, *, base_href: str = ""
        ) -> None:
            clean = rel_path.lstrip("/") or "index.html"
            target = (root / clean).resolve()
            root_resolved = root.resolve()
            if not target.is_relative_to(root_resolved) or not target.is_file():
                self._send_bytes(404, "text/plain; charset=utf-8", b"Not Found")
                return
            if target.suffix == ".wasm":
                mime = "application/wasm"
            elif target.suffix == ".mjs" or target.suffix == ".js":
                mime = "application/javascript; charset=utf-8"
            else:
                mime, _ = mimetypes.guess_type(target.name)
                mime = mime or "application/octet-stream"
            data = target.read_bytes()
            prefix_html = f'<base href="{base_href}">' if base_href else ""
            if clean == "index.html" and zoom in {str(level) for level in SAMPLE_ZOOM_LEVELS}:
                prefix_html += SAMPLE_BOOTSTRAP.replace("ZOOM_LEVEL", zoom)
            if prefix_html:
                # Start collecting errors before the sample's first script runs.
                head = re.search(rb"<head(?:\s[^>]*)?>", data, re.IGNORECASE)
                doctype = re.match(rb"\s*<!doctype[^>]*>", data, re.IGNORECASE)
                prefix = head or doctype
                offset = prefix.end() if prefix else 0
                data = data[:offset] + prefix_html.encode("utf-8") + data[offset:]
            self._send_bytes(200, mime, data)

        def _echo_cookies(self, set_cookie: str | None = None) -> None:
            cookie_header = self.headers.get("Cookie", "")
            cookies = {}
            for entry in cookie_header.split(";"):
                name, separator, value = entry.strip().partition("=")
                if name and separator:
                    cookies.setdefault(name, value)
            payload = json.dumps({"cookieHeader": cookie_header, "cookies": cookies}).encode("utf-8")
            headers = {"Set-Cookie": set_cookie} if set_cookie else None
            self._send_bytes(200, "application/json; charset=utf-8", payload, headers)

        def do_GET(self) -> None:
            path, _, query = self.path.partition("?")
            params = urllib.parse.parse_qs(query)
            zoom = params.get("nc_verify_zoom", [None])[0]
            if path == "/harness.html":
                self._send_bytes(
                    200,
                    "text/html; charset=utf-8",
                    HARNESS_HTML.encode("utf-8"),
                    extra_headers={"Set-Cookie": HTTP_ONLY_COOKIE},
                )
            elif path == "/frame.html":
                self._send_bytes(200, "text/html; charset=utf-8", FRAME_HTML.encode("utf-8"))
            elif path in COOKIE_SCOPE_PATHS and params.get("nativecmpkit_probe") == ["1"]:
                bundle = params.get("bundle", [""])[0]
                if (root := distributions.get(bundle)) is not None:
                    # Keep the document at the exact cookie path and namespace its relative assets.
                    self._serve_dir(root, "index.html", None, base_href=f"{path}{bundle}/")
                else:
                    self._send_bytes(404, "text/plain; charset=utf-8", b"Not Found")
            elif path == "/echo-cookies" or path in COOKIE_SCOPE_PATHS:
                self._echo_cookies()
            elif path == "/set-httponly":
                self._echo_cookies(HTTP_ONLY_COOKIE)
            elif path == "/logout-httponly":
                self._echo_cookies("srv_httponly=; HttpOnly; Path=/; Max-Age=0")
            else:
                scope = next((scope for scope in COOKIE_SCOPE_PATHS if path.startswith(scope)), "/")
                bundle, _, asset = path[len(scope):].partition("/")
                if (root := distributions.get(bundle)) is not None:
                    self._serve_dir(root, asset, zoom)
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

    def perform_actions(self, source: dict[str, Any]) -> None:
        assert self.session_id is not None
        self._req("POST", f"/session/{self.session_id}/actions", {"actions": [source]})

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


def perform_trusted_click(client: WebDriverClient, x: int, y: int) -> None:
    client.perform_actions({
        "type": "pointer", "id": "mouse", "parameters": {"pointerType": "mouse"},
        "actions": [
            {"type": "pointerMove", "origin": "viewport", "duration": 0, "x": int(x), "y": int(y)},
            {"type": "pointerDown", "button": 0},
            {"type": "pointerUp", "button": 0},
        ],
    })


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


SAMPLE_DOM = """
function deepQuery(root, selector) {
  const direct = root.querySelector(selector);
  if (direct) return direct;
  for (const element of root.querySelectorAll('*')) {
    if (element.shadowRoot) {
      const match = deepQuery(element.shadowRoot, selector);
      if (match) return match;
    }
  }
  return null;
}
const canvas = deepQuery(document, 'canvas');
const homeButton = deepQuery(document, '[id="home.entry.Button"]');
"""

SAMPLE_STATE = SAMPLE_DOM + """
const sample = window.__ncSample;
if (!sample) return {errors: ['Sample verification bootstrap did not run']};
const rect = canvas && canvas.getBoundingClientRect();
const target = homeButton && homeButton.getBoundingClientRect();
const center = target && target.width > 0 && target.height > 0
  ? {x: Math.round(target.left + target.width / 2), y: Math.round(target.top + target.height / 2)}
  : null;
const root = deepQuery(document, '#cmp_a11y_root');
return {
  readyState: document.readyState,
  webgl2: canvas ? (sample.webgl2 ??= Boolean(document.createElement('canvas').getContext('webgl2'))) : false,
  hasCanvas: Boolean(canvas),
  canvasWidth: rect ? rect.width : 0,
  canvasHeight: rect ? rect.height : 0,
  layoutWidth: canvas ? canvas.clientWidth : 0,
  layoutHeight: canvas ? canvas.clientHeight : 0,
  backingWidth: canvas ? canvas.width : 0,
  backingHeight: canvas ? canvas.height : 0,
  devicePixelRatio: window.devicePixelRatio,
  visualViewportScale: window.visualViewport ? window.visualViewport.scale : null,
  viewportWidth: window.innerWidth,
  viewportHeight: window.innerHeight,
  resizeCount: sample.resizeCount,
  hasHomeButtonNode: Boolean(center),
  homeButtonCenter: center,
  targetAligned: Boolean(center && rect &&
    center.x >= Math.max(0, rect.left) && center.x < Math.min(innerWidth, rect.right) &&
    center.y >= Math.max(0, rect.top) && center.y < Math.min(innerHeight, rect.bottom)),
  navigatedToButtons: Boolean(root && (root.textContent || '').includes('Clicked 0 times')),
  pointerDowns: sample.pointerDowns,
  keyDowns: sample.keyDowns,
  errors: sample.errors
};
"""


def wait_for_sample_state(
    client: WebDriverClient, deadline: float, ready: Callable[[dict[str, Any]], bool]
) -> dict[str, Any]:
    while True:
        state = client.execute_sync(SAMPLE_STATE)
        if state["errors"] or ready(state) or time.monotonic() >= deadline:
            return state
        time.sleep(0.2)


def canvas_is_scaled(state: dict[str, Any], level: float) -> bool:
    return (
        state.get("devicePixelRatio", 0) > 0
        and all(
            state.get(f"layout{axis}", 0) > 0
            and state.get(f"backing{axis}", 0) > 0
            and abs(state[f"canvas{axis}"] - level * state[f"layout{axis}"]) <= 2
            for axis in ("Width", "Height")
        )
    )


def canvas_tracks_resize(before: dict[str, Any], after: dict[str, Any], level: float) -> bool:
    if after.get("resizeCount", 0) <= before["resizeCount"] or not canvas_is_scaled(after, level):
        return False
    for axis in ("Width", "Height"):
        viewport_delta = after[f"viewport{axis}"] - before[f"viewport{axis}"]
        canvas_delta = after[f"canvas{axis}"] - before[f"canvas{axis}"]
        expected_backing = before[f"backing{axis}"] * after[f"layout{axis}"] / before[f"layout{axis}"]
        if (viewport_delta <= 0 or abs(canvas_delta - viewport_delta) > 2
                or after[f"backing{axis}"] <= before[f"backing{axis}"]
                or abs(after[f"backing{axis}"] - expected_backing) > 3):
            return False
    return True


def verify_sample_level(
    client: WebDriverClient, url: str, level: float, wait_seconds: float, *,
    focus_canvas: bool, verify_keyboard: bool
) -> dict[str, Any]:
    started = time.monotonic()
    deadline = started + wait_seconds
    zoom_url = url + "?" + urllib.parse.urlencode({"nc_verify_zoom": level})
    detail: dict[str, Any] = {"attempted": False}
    result: dict[str, Any] = {
        "level": level, "interaction_detail": detail, "canvas_focus_attempted": False,
        "interaction_verified": False, "keyboard_verified": False, "resize_verified": False,
        "passed": False, "errors": [],
    }

    def mount_and_resize(prefix: str = "") -> dict[str, Any] | None:
        mount_started = time.monotonic()
        focus_attempted = False

        def home_ready(state: dict[str, Any]) -> bool:
            nonlocal focus_attempted
            if state.get("targetAligned") and canvas_is_scaled(state, level):
                return True
            if (focus_canvas and not focus_attempted and state.get("hasCanvas")
                    and time.monotonic() - mount_started >= 5):
                client.execute_sync(SAMPLE_DOM + "if (canvas) canvas.focus({preventScroll: true});")
                focus_attempted = True
                result["canvas_focus_attempted"] = True
            return False

        client.set_window_rect(width=1180, height=800)
        client.navigate(zoom_url)
        mounted = wait_for_sample_state(client, deadline, home_ready)
        result[prefix + "mounted"] = mounted
        if not prefix:
            result.update(mounted)
        if mounted["errors"] or not (mounted.get("targetAligned") and canvas_is_scaled(mounted, level)):
            result["errors"] = mounted["errors"]
            return None

        def resize_ready(state: dict[str, Any]) -> bool:
            return bool(state.get("targetAligned") and canvas_tracks_resize(mounted, state, level))

        client.set_window_rect(width=1280, height=900)
        resized = wait_for_sample_state(client, deadline, resize_ready)
        result[prefix + "resized"] = resized
        if not prefix:
            result.update(resized)
        result["errors"] = resized["errors"]
        return resized if not resized["errors"] and resize_ready(resized) else None

    def buttons_open(state: dict[str, Any]) -> bool:
        return state.get("navigatedToButtons", False) and not state.get("hasHomeButtonNode", False)

    try:
        resized = mount_and_resize()
        result["resize_verified"] = resized is not None
        if resized is None:
            return result

        center = resized["homeButtonCenter"]
        detail["attempted"] = True
        perform_trusted_click(client, center["x"], center["y"])
        pointer = wait_for_sample_state(client, min(deadline, time.monotonic() + 8), buttons_open)
        detail["navState"] = {
            "homeStillThere": pointer.get("hasHomeButtonNode", False),
            "navigatedToButtons": pointer.get("navigatedToButtons", False),
            "trustedPointerDowns": pointer.get("pointerDowns", 0),
        }
        result["interaction_verified"] = bool(
            buttons_open(pointer) and pointer.get("pointerDowns", 0) > resized["pointerDowns"]
        )
        result["errors"] = list(pointer["errors"])
        if result["errors"] or not result["interaction_verified"]:
            return result

        if verify_keyboard:
            # Start from Home again and verify keyboard activation after a fresh resize.
            keyboard_home = mount_and_resize("keyboard_")
            if keyboard_home is None:
                return result
            detail["keyboardTargetFocused"] = client.execute_sync(SAMPLE_DOM + """
                if (!homeButton) return false;
                homeButton.focus({preventScroll: true});
                return homeButton.getRootNode().activeElement === homeButton;
            """)
            if not detail["keyboardTargetFocused"]:
                return result
            client.perform_actions({
                "type": "key", "id": "keyboard",
                "actions": [{"type": "keyDown", "value": "\ue007"}, {"type": "keyUp", "value": "\ue007"}],
            })
            keyboard = wait_for_sample_state(client, min(deadline, time.monotonic() + 8), buttons_open)
            detail["keyboardNavState"] = {
                "homeStillThere": keyboard.get("hasHomeButtonNode", False),
                "navigatedToButtons": keyboard.get("navigatedToButtons", False),
                "trustedKeys": keyboard.get("keyDowns", []),
            }
            result["keyboard_verified"] = bool(
                buttons_open(keyboard)
                and detail["keyboardNavState"]["trustedKeys"].count("Enter") > keyboard_home["keyDowns"].count("Enter")
            )
            result["errors"].extend(keyboard["errors"])
        result["passed"] = not result["errors"] and (not verify_keyboard or result["keyboard_verified"])
    except Exception as exc:  # Preserve partial evidence on a WebDriver command failure.
        detail["error"] = str(exc)
    return result


def verify_sample_bundle(
    client: WebDriverClient, url: str, label: str, wait_seconds: float = 30.0, *, focus_canvas: bool = False
) -> dict[str, Any]:
    started = time.monotonic()
    levels = [
        verify_sample_level(client, url, level, wait_seconds, focus_canvas=focus_canvas, verify_keyboard=True)
        for level in SAMPLE_ZOOM_LEVELS
    ]
    reset = verify_sample_level(client, url, 1.0, wait_seconds, focus_canvas=focus_canvas, verify_keyboard=False)
    base = levels[SAMPLE_ZOOM_LEVELS.index(1.0)]
    # At a fixed window size, normalize for DPR and check the backing density against
    # the neutral sample. Engines can include CSS zoom in effective pixel density.
    measurements = [level.get("resized", {}) for level in [*levels, reset]]
    measured_levels = (*SAMPLE_ZOOM_LEVELS, 1.0)

    def backing_density(state: dict[str, Any], axis: str) -> float:
        return state[f"backing{axis}"] / (state[f"layout{axis}"] * state["devicePixelRatio"])

    consistent_backing = all(
        canvas_is_scaled(state, level) for state, level in zip(measurements, measured_levels)
    ) and any(
        all(
            abs(backing_density(state, axis) - backing_density(base, axis) * scale) <= 0.03
            for axis in ("Width", "Height")
            for state, scale in zip(measurements, scales)
        )
        for scales in ((1.0,) * len(measured_levels), measured_levels)
    )
    return {
        **base,
        "label": label,
        "url": url,
        "elapsed_ms": round((time.monotonic() - started) * 1000, 1),
        "passed": consistent_backing and reset["passed"] and all(level["passed"] for level in levels),
        "sample_zoom_levels": levels,
        "consistent_backing": consistent_backing,
        "zoom_reset": reset,
        "errors": [error for level in [*levels, reset] for error in level["errors"]],
    }


PROBE_RESULT = """
const result = document.getElementById(arguments[0]);
return result && result.textContent ? JSON.parse(result.textContent) : null;
"""

PROBE_BUTTON_CENTER = """
const button = document.getElementById(arguments[0]);
if (!button || button.disabled) return null;
button.scrollIntoView({block: 'center', inline: 'center'});
const rect = button.getBoundingClientRect();
const x = Math.floor(rect.left + rect.width / 2);
const y = Math.floor(rect.top + rect.height / 2);
return button.contains(document.elementFromPoint(x, y)) ? {x, y} : null;
"""


def wait_for_probe_result(
    client: WebDriverClient, probe: str, scenario: str | None, wait_seconds: float
) -> dict[str, Any]:
    result_id = f"probe-{probe}-result"
    statuses = {"ready"} if scenario is None else {"done", "error"}
    deadline = time.monotonic() + wait_seconds
    while True:
        result = client.execute_sync(PROBE_RESULT, [result_id])
        if isinstance(result, dict) and result.get("scenario") == scenario and result.get("status") in statuses:
            return result
        if time.monotonic() >= deadline:
            raise RuntimeError(f"Timed out waiting for #{result_id} ({scenario or 'ready'}); last result: {result!r}")
        time.sleep(0.2)


def click_probe(
    client: WebDriverClient, probe: str, scenario: str, wait_seconds: float
) -> dict[str, Any]:
    button_id = f"probe-{probe}-{scenario}"
    center = client.execute_sync(PROBE_BUTTON_CENTER, [button_id])
    if not center:
        raise RuntimeError(f"#{button_id} is missing, disabled, or outside the clickable viewport")
    perform_trusted_click(client, center["x"], center["y"])
    return wait_for_probe_result(client, probe, scenario, wait_seconds)


SETUP_SAVER_PICKER = """
const scenario = arguments[0];
const picker = window.__ncProbePicker = {calls: 0, activated: false, writes: 0, bytes: [], closed: false};
const available = typeof window.showSaveFilePicker === 'function' && window.isSecureContext;
if (scenario === 'insecure-fallback') {
  if (typeof window.showSaveFilePicker === 'function') {
    Object.defineProperty(window, 'showSaveFilePicker', {configurable: true, value: undefined});
  }
  return false;
}
// Preserve the default capability without opening an unattended OS dialog.
if (scenario === 'download' && !available) return false;
const mock = async ({suggestedName}) => {
  picker.calls++;
  picker.activated = navigator.userActivation?.isActive === true;
  if (scenario === 'chooser-cancel') throw new DOMException('Aborted', 'AbortError');
  const chunks = [];
  return {
    createWritable: async () => ({
      write: async (chunk) => {
        picker.writes++;
        if (scenario === 'chooser-error') throw new Error('probe write failed');
        chunks.push(chunk);
        picker.bytes.push(...new Uint8Array(await chunk.arrayBuffer()));
      },
      close: async () => { picker.closed = true; },
      abort: async () => {},
    }),
    getFile: async () => new File(chunks, suggestedName, {type: chunks[0].type}),
  };
};
Object.defineProperty(window, 'showSaveFilePicker', {configurable: true, value: mock});
return true;
"""


def verify_compiled_saver(
    client: WebDriverClient, url: str, label: str, browser: str, wait_seconds: float = 30.0
) -> dict[str, Any]:
    scenarios = ["download", "insecure-fallback"]
    if browser in {"chrome", "chromium"}:
        scenarios.extend(["chooser-success", "chooser-cancel", "chooser-error"])
    evidence: dict[str, Any] = {"label": label, "url": url, "passed": False, "scenarios": {}}
    try:
        client.navigate(url)
        wait_for_probe_result(client, "saver", None, wait_seconds)
    except Exception as exc:
        evidence["error"] = str(exc)
        return evidence

    for scenario in scenarios:
        detail: dict[str, Any] = {"passed": False}
        evidence["scenarios"][scenario] = detail
        try:
            picker_active = client.execute_sync(SETUP_SAVER_PICKER, [scenario])
            detail["result"] = result = click_probe(client, "saver", scenario, wait_seconds)
            expected_event = {
                "insecure-fallback": "DownloadStarted", "chooser-success": "Saved",
                "chooser-cancel": "Cancelled", "chooser-error": "Failed",
            }.get(scenario, "Saved" if picker_active else "DownloadStarted")
            expected_status = "error" if expected_event == "Failed" else "done"
            expected_capability = "SaveDestination" if picker_active else "DownloadOnly"
            events = result.get("events", [])
            event = events[0] if len(events) == 1 else {}
            checks = {
                "status": result.get("status") == expected_status,
                "capability": result.get("capability") == expected_capability,
                "callback_count": type(result.get("callbackCount")) is int and result["callbackCount"] == 1,
                "event": event.get("type") == expected_event,
            }
            if expected_event in {"Saved", "DownloadStarted"}:
                checks["file_name"] = event.get("fileName") == SAVER_FILE_NAME
            if expected_event == "Failed":
                checks["error_metadata"] = bool(event.get("errorType") and event.get("errorMessage"))
            if picker_active or scenario.startswith("chooser-"):
                detail["picker"] = picker = client.execute_sync("return window.__ncProbePicker;")
                checks["picker_called_in_user_activation"] = (
                    picker.get("calls") == 1 and picker.get("activated") is True
                )
            if expected_event == "Saved":
                checks["file_metadata"] = event.get("size") == len(SAVER_PAYLOAD) and event.get("mimeType") == "text/plain"
                checks["written_bytes"] = picker.get("closed") is True and picker.get("bytes") == list(SAVER_PAYLOAD)
            if scenario == "chooser-error":
                checks["write_attempted"] = picker.get("writes") == 1 and picker.get("closed") is False
            detail["checks"] = checks
            detail["passed"] = all(checks.values())
        except Exception as exc:
            detail["error"] = str(exc)
    evidence["passed"] = all(detail["passed"] for detail in evidence["scenarios"].values())
    return evidence


FETCH_COOKIE_ENDPOINT = """
const done = arguments[arguments.length - 1];
fetch(arguments[0], {credentials: 'include'}).then(response => {
  if (!response.ok) throw new Error('HTTP ' + response.status);
  return response.json();
}).then(done, error => done({error: String(error)}));
"""


def fetch_cookie_endpoint(client: WebDriverClient, endpoint: str) -> dict[str, Any]:
    result = client.execute_async(FETCH_COOKIE_ENDPOINT, [endpoint])
    if not isinstance(result, dict) or not isinstance(result.get("cookies"), dict):
        raise RuntimeError(f"{endpoint} did not return a cookie receipt: {result!r}")
    return result


def cookie_snapshot_matches(steps: dict[str, Any], step: str, expected: dict[str, list[str]]) -> bool:
    snapshot = steps.get(step, {})
    if snapshot.get("status") != "ok" or not isinstance(snapshot.get("value"), dict):
        return False
    value = snapshot["value"]
    cookies, document_cookie = value.get("cookies"), value.get("documentCookie")
    if not isinstance(cookies, list) or not isinstance(document_cookie, str):
        return False
    document_entries = [entry.strip().partition("=") for entry in document_cookie.split(";")]
    return all(
        [cookie.get("value") for cookie in cookies if cookie.get("name") == name] == values
        and [value for key, sep, value in document_entries if sep and key == name] == values
        for name, values in expected.items()
    )


def cookie_step_failed(steps: dict[str, Any], step: str, error_type: str) -> bool:
    result = steps.get(step, {})
    return result.get("status") == "error" and result.get("errorType") == error_type


def verify_compiled_cookies(
    client: WebDriverClient, base_url: str, bundle: str, label: str, wait_seconds: float = 30.0
) -> dict[str, Any]:
    url = f"{base_url}/{bundle}/index.html?{PROBE_QUERY}"
    evidence: dict[str, Any] = {"label": label, "url": url, "passed": False, "checks": {}, "paths": {}}
    checks = evidence["checks"]
    server: dict[str, Any] = {}
    evidence["server"] = server
    client_cookie = "nativecmpkit_probe_client"
    expiry_cookie = "nativecmpkit_probe_expiry"
    scoped_cookie = "nativecmpkit_probe_scoped"
    http_only = "srv_httponly"
    round_trip = ["nativecmpkit_round_trip"]
    unsupported = "UnsupportedCookieOperationException"
    stage = "round trip"
    try:
        client.navigate(url)
        wait_for_probe_result(client, "cookies", None, wait_seconds)
        server["set"] = fetch_cookie_endpoint(client, "/set-httponly")
        evidence["run"] = run = click_probe(client, "cookies", "run", wait_seconds)
        server["before_logout"] = fetch_cookie_endpoint(client, "/echo-cookies")
        server["logout"] = fetch_cookie_endpoint(client, "/logout-httponly")
        server["after_logout"] = fetch_cookie_endpoint(client, "/echo-cookies")
        checks["http_only_survives_client_removal"] = server["before_logout"]["cookies"].get(http_only) == "opaque"
        checks["http_only_removed_by_server_logout"] = http_only not in server["after_logout"]["cookies"]
        steps = run.get("steps", {})
        checks.update({
            "run_completed": run.get("status") == "done",
            "beforeSet": cookie_snapshot_matches(steps, "beforeSet", {http_only: [], client_cookie: [], expiry_cookie: []}),
            "setValid": steps.get("setValid", {}).get("status") == "ok",
            "setFutureExpiry": steps.get("setFutureExpiry", {}).get("status") == "ok",
            "afterSet": cookie_snapshot_matches(steps, "afterSet", {client_cookie: round_trip, expiry_cookie: round_trip}),
            "setPastExpiry": steps.get("setPastExpiry", {}).get("status") == "ok",
            "afterPastExpiry": cookie_snapshot_matches(steps, "afterPastExpiry", {client_cookie: round_trip, expiry_cookie: []}),
            "setMalformed": cookie_step_failed(steps, "setMalformed", "IllegalArgumentException"),
            "setHttpOnly": cookie_step_failed(steps, "setHttpOnly", unsupported),
            "removeAllCookies": cookie_step_failed(steps, "removeAllCookies", unsupported),
            "afterRemoveAll": cookie_snapshot_matches(steps, "afterRemoveAll", {client_cookie: round_trip, expiry_cookie: []}),
            "removeCookiesSetByThisManager": steps.get("removeCookiesSetByThisManager", {}).get("status") == "ok",
            "afterRemoveOwned": cookie_snapshot_matches(steps, "afterRemoveOwned", {client_cookie: [], expiry_cookie: [], http_only: []}),
        })

        stage = "seed path cookies"
        # The two bundle runs share a cookie jar. Clear earlier path fixtures before seeding.
        client.execute_sync("""
            for (const path of arguments[1]) {
              document.cookie = arguments[0] + '=; Path=' + path + '; Max-Age=0';
            }
        """, [scoped_cookie, list(COOKIE_SCOPE_PATHS)])
        evidence["seed"] = seed = click_probe(client, "cookies", "seed-paths", wait_seconds)
        checks["seed_paths"] = seed.get("status") == "done" and all(
            seed.get("steps", {}).get(step, {}).get("status") == "ok" for step in ("setPathA", "setPathB")
        )
        for path in COOKIE_SCOPE_PATHS:
            stage = path
            name = path.strip("/").rsplit("/", 1)[-1]
            path_url = f"{base_url}{path}?{PROBE_QUERY}&bundle={bundle}"
            client.navigate(path_url)
            wait_for_probe_result(client, "cookies", None, wait_seconds)
            evidence["paths"][name] = read = click_probe(client, "cookies", "read-path", wait_seconds)
            steps = read.get("steps", {})
            checks[name] = (
                read.get("status") == "done"
                and urllib.parse.urlsplit(read.get("url", "")).path == path
                and cookie_snapshot_matches(steps, "currentPath", {scoped_cookie: [name]})
                and cookie_step_failed(steps, "otherPath", unsupported)
                and cookie_step_failed(steps, "otherOrigin", unsupported)
            )
    except Exception as exc:
        evidence["error"] = f"{stage}: {exc}"
        return evidence
    evidence["passed"] = all(checks.values())
    return evidence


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

    # 4. Showcase and compiled verification probes in the supplied bundles.
    samples: list[dict[str, Any]] = []
    compiled_saver: list[dict[str, Any]] = []
    compiled_cookies: list[dict[str, Any]] = []
    for enabled, bundle, label, focus_canvas in (
        (check_js_sample, "sample-js", "sample:web-js", browser == "safari"),
        (check_wasm_sample, "sample-wasm", "sample:web-wasm", False),
    ):
        if not enabled:
            continue
        url = f"{base_url}/{bundle}/index.html"
        samples.append(verify_sample_bundle(
            client, url, label, focus_canvas=focus_canvas
        ))
        compiled_saver.append(verify_compiled_saver(client, f"{url}?{PROBE_QUERY}", label, browser))
        compiled_cookies.append(verify_compiled_cookies(client, base_url, bundle, label))

    harness_zoom_ok = all(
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
    compiled_saver_ok = all(s["passed"] for s in compiled_saver)
    compiled_cookies_ok = all(c["passed"] for c in compiled_cookies)
    overall_passed = all((
        harness_zoom_ok, blob_ok, cookie_ok, samples_ok, compiled_saver_ok, compiled_cookies_ok, not harness_errors,
    ))

    return {
        "browser": browser,
        "user_agent": user_agent,
        "overall_passed": overall_passed,
        "checks": {
            "issue_170_zoom_focus": {
                "passed": harness_zoom_ok and samples_ok, "levels": zoom_results, "disposal": disposal,
                "harness_passed": harness_zoom_ok, "samples_passed": samples_ok if samples else None,
            },
            "issues_48_49_blob_saver": {"passed": blob_ok, "result": blob_check},
            "issue_69_cookie_manager": {"passed": cookie_ok, "result": cookie_check},
            "showcase_samples": {"passed": samples_ok, "bundles": samples},
            "compiled_saver": {"all_passed": compiled_saver_ok, "bundles": compiled_saver},
            "compiled_cookies": {"all_passed": compiled_cookies_ok, "bundles": compiled_cookies},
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

    server: ReusableTCPServer | None = None
    driver_proc: subprocess.Popen[str] | None = None
    client: WebDriverClient | None = None
    session_caps: dict[str, Any] = {}
    try:
        server, http_port = start_fixture_server(args.js_dist, args.wasm_dist)
        driver_port = find_free_port()
        cmd, caps = build_driver_command_and_caps(args.browser, driver_port, args.driver_bin, args.browser_bin)
        driver_proc = subprocess.Popen(cmd, text=True)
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
    except Exception as exc:
        report = {"browser": args.browser, "overall_passed": False, "error": str(exc)}
    finally:
        if client is not None:
            client.close()
        if driver_proc is not None:
            driver_proc.terminate()
            try:
                driver_proc.wait(timeout=5)
            except subprocess.TimeoutExpired:
                driver_proc.kill()
                driver_proc.wait()
        if server is not None:
            server.shutdown()
            server.server_close()
    report["session_capabilities"] = {
        "browserName": session_caps.get("browserName"),
        "browserVersion": session_caps.get("browserVersion"),
        "platformName": session_caps.get("platformName"),
    }
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, indent=2))
    return 0 if report["overall_passed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
