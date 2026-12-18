"""Offline unit tests for scripts/ci/cross_browser_verify.py using a local mock W3C WebDriver."""

from __future__ import annotations

import http.server
import http.cookiejar
import io
import itertools
import json
import sys
import tempfile
import threading
import unittest
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent))
import cross_browser_verify as cbv  # noqa: E402

INSECURE_BASE_URL = "http://10.1.2.3:9998"


def sample_state(level: float, width: int, height: int, resize_count: int, action: str | None = None) -> dict:
    return {
        "readyState": "complete", "hasCanvas": True,
        "canvasWidth": width, "canvasHeight": height,
        "layoutWidth": round(width / level), "layoutHeight": round(height / level),
        "backingWidth": round(2 * width / level), "backingHeight": round(2 * height / level),
        "devicePixelRatio": 2, "visualViewportScale": 1,
        "viewportWidth": width, "viewportHeight": height,
        "resizeCount": resize_count,
        "hasHomeButtonNode": action is None,
        "homeButtonCenter": {"x": 200, "y": 300} if action is None else None,
        "targetAligned": action is None,
        "navigatedToButtons": action is not None,
        "pointerDowns": int(action == "pointer"),
        "canvasPointerDowns": int(action == "pointer"),
        "keyDowns": ["Enter"] if action == "key" else [],
        "errors": [],
    }


def successful_zoom_reads(resized: dict) -> list[dict]:
    width, height = resized["viewportWidth"], resized["viewportHeight"]
    return [
        state
        for level in cbv.SAMPLE_ZOOM_LEVELS
        for state in (
            sample_state(level, width, height, 1), sample_state(level, width, height, 1, "pointer"), resized,
        )
    ]


class MockCompiledProbe:
    def __init__(self, native_picker: bool = False) -> None:
        self.native_picker = native_picker
        self.log = []
        self.saver_overrides = {}
        self.late_saver_overrides = {}
        self.cookie_step_overrides = {}
        self.picker_overrides = {}
        self.insecure_picker_state_overrides = {}
        self.lingering_http_only = False
        self.foreign_on_server = True

    def navigate(self, url: str) -> None:
        self.url = url
        self.log.append(("navigate", url))
        self.button = None
        self.clicked = None
        self.http_only = False
        self.foreign_cookie = False
        self.launches = {}
        self.launch_id = 0

    def perform_actions(self, source: dict) -> None:
        assert source["type"] == "pointer" and source["parameters"] == {"pointerType": "mouse"}
        move, down, up = source["actions"]
        assert (move["type"], move["origin"], move["x"], move["y"]) == ("pointerMove", "viewport", 100, 50)
        assert type(move["x"]) is int and type(move["y"]) is int
        assert down == {"type": "pointerDown", "button": 0} and up == {"type": "pointerUp", "button": 0}
        self.clicked = self.button
        self.log.append(("click", self.clicked))
        self.running = True
        if self.clicked.startswith("probe-saver-"):
            self.launch_id += 1
            self.terminal_reads = 0

    def execute_sync(self, script: str, args: list | None = None):
        if script == cbv.PROBE_BUTTON_CENTER:
            self.button = args[0]
            return {"x": 100, "y": 50}
        if script == cbv.SETUP_SAVER_PICKER:
            scenario = args[0]
            self.picker_active = scenario.startswith("chooser-") or (scenario == "download" and self.native_picker)
            self.log.append(("picker", scenario))
            return self.picker_active
        if script == cbv.SAVER_PICKER_STATE:
            insecure = self.url.startswith(INSECURE_BASE_URL)
            return {
                "isSecureContext": not insecure,
                "pickerCallable": insecure or self.picker_active,
                "pickerSpyCalls": 0 if insecure else None,
                **(self.insecure_picker_state_overrides if insecure else {}),
            }
        if script == "return window.__ncProbePicker;":
            return {
                "calls": 1, "activated": True, "bytes": list(b"Nativra-CrossBrowser-Verify-Payload"),
                "writes": 0 if self.clicked == "probe-saver-chooser-cancel" else 1,
                "closed": self.clicked in ("probe-saver-download", "probe-saver-chooser-success"),
                **self.picker_overrides,
            }
        if script == cbv.PROBE_RESULT:
            if not self.clicked:
                return {"status": "ready", "scenario": None}
            field = args[0]
            prefix = field.removesuffix("-result") + "-"
            assert self.clicked.startswith(prefix), (self.clicked, field)
            scenario = self.clicked.removeprefix(prefix)
            if self.running:
                self.running = False
                return {"status": "running", "scenario": scenario}
            if field == "probe-saver-result":
                return self.saver_result(scenario)
            assert field == "probe-cookies-result"
            return self.cookie_result(scenario)
        if "Max-Age=0" in script:
            assert args == ["nativra_probe_scoped", ["/scoped/path-a/", "/scoped/path-b/"]]
            return None
        raise AssertionError(f"Unexpected sync script: {script}")

    def execute_async(self, script: str, args: list | None = None) -> dict:
        assert script == cbv.FETCH_COOKIE_ENDPOINT
        endpoint = args[0]
        self.log.append(("fetch", endpoint))
        current = {"srv_httponly": "opaque"} if self.http_only else {}
        if self.foreign_cookie:
            current["nc_foreign"] = "keep_me"
        if getattr(self, "domain_cookie", False):
            current["nc_domain"] = "domain_shared"
        if endpoint == "/set-httponly":
            self.http_only = True
        elif endpoint == "/logout-httponly":
            self.http_only = self.lingering_http_only
        else:
            assert endpoint == "/echo-cookies"
        return {"cookies": current, "cookieHeader": "; ".join(f"{k}={v}" for k, v in current.items())}

    def saver_result(self, scenario: str) -> dict:
        if scenario == "chooser-cancel":
            event = {"type": "Cancelled"}
        elif scenario == "chooser-error":
            event = {"type": "Failed", "errorType": "FilePickerException", "errorMessage": "Could not write"}
        elif self.picker_active:
            event = {"type": "Saved", "fileName": "nativra-probe.txt", "mimeType": "text/plain", "size": len(cbv.SAVER_PAYLOAD)}
        else:
            event = {"type": "DownloadStarted", "fileName": "nativra-probe.txt"}
        self.terminal_reads += 1
        receipt = {
            "status": "error" if scenario == "chooser-error" else "done", "scenario": scenario,
            "launchId": self.launch_id,
            "capability": "SaveDestination" if self.picker_active else "DownloadOnly",
            "events": [event], "callbackCount": 1, **self.saver_overrides.get(scenario, {}),
        }
        if self.terminal_reads > 1:
            receipt.update(self.late_saver_overrides.get(scenario, {}))
        self.launches[self.launch_id] = receipt
        return {**receipt, "launches": list(self.launches.values())}

    def cookie_result(self, scenario: str) -> dict:
        def snapshot(cookies: dict) -> dict:
            return {"status": "ok", "value": {
                "url": self.url, "cookies": [{"name": name, "value": value} for name, value in cookies.items()],
                "documentCookie": "; ".join(f"{name}={value}" for name, value in cookies.items()),
            }}

        ok = {"status": "ok"}
        unsupported = {"status": "error", "errorType": "UnsupportedCookieOperationException"}
        owned = {"nc_session": "nativra_round_trip"}
        both_owned = {**owned, "nc_future": "nativra_round_trip"}
        foreign = {"nc_foreign": "keep_me"}
        if scenario == "run":
            self.foreign_cookie = self.foreign_on_server
            steps = {
                "beforeSet": snapshot({}),
                "setValid": {"status": "ok", "value": {"name": "nc_session", "expiresDate": None}},
                "setFutureExpiry": {"status": "ok", "value": {"name": "nc_future", "expiresDate": 1_900_000_000_000}},
                "afterSet": snapshot(both_owned),
                "setPastExpiry": ok, "afterPastExpiry": snapshot(owned),
                "setMalformed": {"status": "error", "errorType": "IllegalArgumentException"},
                "setMalformedValue": {"status": "error", "errorType": "IllegalArgumentException"},
                "afterMalformedValue": snapshot(owned),
                "setHttpOnly": unsupported, "removeAllCookies": unsupported, "afterRemoveAll": snapshot(owned),
                "foreignSeed": ok, "restoreFutureExpiry": ok, "beforeRemoveOwned": snapshot({**both_owned, **foreign}),
                "removeCookiesSetByThisManager": ok, "afterRemoveOwned": snapshot(foreign),
            }
        elif scenario == "clean-foreign":
            self.foreign_cookie = False
            steps = {"cleanForeign": ok}
        elif scenario == "seed-paths":
            steps = {"setPathA": ok, "setPathB": ok}
        elif scenario == "domain-seed":
            self.domain_cookie = True
            host = urllib.parse.urlsplit(self.url).hostname or ""
            steps = {
                "setExplicitDomain": {"status": "ok", "value": {"name": "nc_domain", "domain": host, "expiresDate": None}},
                "setForeignDomain": {"status": "error", "errorType": "IllegalArgumentException"},
                "afterDomainSet": snapshot({"nc_domain": "domain_shared"}),
            }
        elif scenario == "domain-read":
            steps = {"subdomainSnapshot": snapshot({"nc_domain": "domain_shared"} if getattr(self, "domain_cookie", False) else {})}
        elif scenario == "domain-remove":
            self.domain_cookie = False
            steps = {
                "retrackDomain": ok,
                "removeDomainOwned": ok,
                "afterDomainRemove": snapshot({}),
            }
        else:
            assert scenario == "read-path"
            path = urllib.parse.urlsplit(self.url).path
            assert path in ("/scoped/path-a/", "/scoped/path-b/")
            steps = {
                "currentPath": snapshot({"nativra_probe_scoped": path.strip("/").split("/")[-1]}),
                "otherPath": unsupported, "otherOrigin": unsupported,
            }
        steps.update(self.cookie_step_overrides.get(scenario, {}))
        return {"status": "done", "scenario": scenario, "url": self.url, "steps": steps}


class MockWebDriverHandler(http.server.BaseHTTPRequestHandler):
    def log_message(self, format: str, *args):  # noqa: ANN001, A002
        pass

    def _send(self, payload: dict) -> None:
        raw = json.dumps(payload).encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)

    def do_GET(self) -> None:
        if self.path == "/status":
            self._send({"value": {"ready": True}})
        else:
            self._send({"value": None})

    def do_DELETE(self) -> None:
        self._send({"value": None})

    def do_POST(self) -> None:
        length = int(self.headers.get("Content-Length", "0"))
        body = json.loads(self.rfile.read(length).decode("utf-8")) if length else {}
        if self.path == "/session":
            self._send({"value": {"sessionId": "mock-sid", "capabilities": {"browserName": "firefox", "browserVersion": "135.0"}}})
            return
        if self.path.endswith("/window/rect"):
            self.server.window_size = body["width"], body["height"]
            self.server.resize_count += 1
            self.server.events.append(("window", self.server.window_size))
        if self.path.endswith("/url"):
            requested = urllib.parse.urlsplit(body["url"])
            query = urllib.parse.parse_qs(requested.query)
            self.server.zoom = float(query.get("nc_verify_zoom", ["1"])[0])
            self.server.resize_count = 0
            self.server.action = None
            self.server.page = requested.path
            self.server.probing = query.get("nativra_probe") == ["1"]
            self.server.events.append(("navigate", requested.path, requested.query))
            if self.server.probing:
                self.server.probe.navigate(body["url"])
        if self.path.endswith("/actions"):
            if self.server.probing:
                self.server.probe.perform_actions(body["actions"][0])
            else:
                self.server.actions.append((self.server.page, self.server.zoom, body))
                self.server.action = body["actions"][0]["type"]
                self.server.events.append(("action", self.server.action))
        if self.path.endswith("/execute/sync"):
            script = body.get("script", "")
            args = body.get("args", [])
            if self.server.probing:
                self._send({"value": self.server.probe.execute_sync(script, args)})
            elif "navigator.userAgent" in script:
                self._send({"value": "Mozilla/5.0 MockFirefox/135.0"})
            elif "__runZoomCheck" in script:
                lvl = args[0]
                self._send({"value": {
                    "level": lvl, "dpr": 1.0, "aligned": True,
                    "hitMatchesIframe": True, "focusHeld": True, "focusReturnedToCanvas": True,
                }})
            elif "__runIframeDisposalCheck" in script:
                self._send({"value": {"detached": True, "remaining": 0}})
            elif "__errors" in script:
                self._send({"value": []})
            elif script == cbv.SAMPLE_STATE:
                state = sample_state(
                    self.server.zoom, *self.server.window_size, self.server.resize_count, self.server.action
                )
                if self.server.action == "pointer" and self.server.zoom == self.server.misrouted_zoom:
                    state.update(hasHomeButtonNode=True, navigatedToButtons=False)
                self._send({"value": state})
            elif "homeButton.focus(" in script:
                self._send({"value": True})
            elif "frame-input" in script:
                self._send({"value": True})
            else:
                self._send({"value": None})
            return
        if self.path.endswith("/execute/async"):
            script = body.get("script", "")
            if self.server.probing:
                self._send({"value": self.server.probe.execute_async(script, body.get("args", []))})
            elif script == cbv.SET_SAMPLE_ZOOM:
                if self.server.action == "pointer" and self.server.zoom == self.server.misrouted_zoom:
                    self.server.action = None
                self.server.zoom, = body["args"]
                self.server.events.append(("zoom", self.server.zoom))
                self._send({"value": None})
            elif "__runBlobDownloadCheck" in script:
                self._send({"value": {"clickDispatched": True, "immediateReadMatches": True, "revokedAfterDelay": True}})
            elif "__runCookieCheck" in script:
                self._send({"value": {
                    "hasSession": True, "hasFuture": True, "createdBeforeDelete": True,
                    "deletedAfterZeroMaxAge": True, "subPathHiddenAtRoot": True,
                    "serverSawHttpOnly": True, "jsSawHttpOnly": False,
                }})
            else:
                self._send({"value": {}})
            return
        self._send({"value": None})


class CrossBrowserVerifyTests(unittest.TestCase):
    def setUp(self) -> None:
        # The dedicated BlobLifecycleTests below execute this verifier with disk/URL witnesses.
        # Keep the existing scenario/server mock focused on its original protocol boundaries.
        self.blob_verifier = self.enterContext(mock.patch.object(cbv, "verify_compiled_blob_lifecycle", return_value={"passed": True}))

    def test_blob_lifecycle_failure_is_required_for_compiled_saver_acceptance(self) -> None:
        self.blob_verifier.return_value = {"passed": False}
        driver = MockCompiledProbe()
        with mock.patch.object(cbv.time, "sleep"):
            result = cbv.verify_compiled_saver(driver, "http://127.0.0.1:9999/probe", "sample:web-js", "firefox",
                                              insecure_base_url=INSECURE_BASE_URL)
        self.assertFalse(result["passed"])
        self.assertTrue(all(detail["passed"] for detail in result["scenarios"].values()))

    def fixture_url(self, *, js_dist=None, wasm_dist=None) -> str:
        server, port = cbv.start_fixture_server(js_dist, wasm_dist)
        self.addCleanup(server.server_close)
        self.addCleanup(server.shutdown)
        return f"http://127.0.0.1:{port}"

    def test_fixture_server_serves_harness_httponly_and_wasm_mime(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            wasm_dir = Path(tmp)
            (wasm_dir / "app.wasm").write_bytes(b"\x00asm\x01\x00\x00\x00")
            url = self.fixture_url(wasm_dist=wasm_dir)
            with urllib.request.urlopen(f"{url}/harness.html") as resp:
                self.assertEqual(resp.status, 200)
                self.assertIn("HttpOnly", resp.headers.get("Set-Cookie", ""))
            with urllib.request.urlopen(f"{url}/sample-wasm/app.wasm") as resp:
                self.assertEqual(resp.status, 200)
                self.assertEqual(resp.headers.get("Content-Type"), "application/wasm")

    def test_sample_http_handler_confines_served_files_to_distribution_root(self) -> None:
        root = Path(self.enterContext(tempfile.TemporaryDirectory()))
        dist = root / "dist"
        dist.mkdir()
        (dist / "app.txt").write_bytes(b"public contents")
        sibling = root / "dist-secret"
        sibling.mkdir()
        (sibling / "leak.txt").write_bytes(b"sibling contents")
        (root / "private.txt").write_bytes(b"private contents")
        (dist / "external.txt").symlink_to(root / "private.txt")
        url = self.fixture_url(js_dist=dist)
        with urllib.request.urlopen(f"{url}/sample-js/app.txt") as resp:
            self.assertEqual(resp.status, 200)
            self.assertEqual(resp.read(), b"public contents")
        for mount in ("/sample-js/", "/scoped/path-a/sample-js/", "/scoped/path-b/sample-js/"):
            for path, secret in (
                ("../dist-secret/leak.txt", b"sibling contents"),
                ("%2e%2e/dist-secret/leak.txt", b"sibling contents"),
                ("external.txt", b"private contents"),
            ):
                with self.subTest(mount=mount, path=path):
                    with self.assertRaises(urllib.error.HTTPError) as failure:
                        urllib.request.urlopen(f"{url}{mount}{path}")
                    with failure.exception as resp:
                        self.assertIn(resp.code, (403, 404))
                        self.assertNotIn(secret, resp.read())

    def test_scoped_probe_document_serves_each_bundles_relative_assets(self) -> None:
        root = Path(self.enterContext(tempfile.TemporaryDirectory()))
        mounts = ("sample-js", "sample-wasm")
        for mount in mounts:
            dist = root / mount
            (dist / "assets").mkdir(parents=True)
            (dist / "index.html").write_text('<!doctype html><html><head><script src="assets/app.js"></script></head></html>')
            (dist / "assets" / "app.js").write_bytes(mount.encode())
        url = self.fixture_url(js_dist=root / "sample-js", wasm_dist=root / "sample-wasm")
        for scope in ("/scoped/path-a/", "/scoped/path-b/"):
            for mount in mounts:
                with self.subTest(scope=scope, mount=mount):
                    document = f"{url}{scope}?nativra_probe=1&bundle={mount}"
                    with urllib.request.urlopen(document) as resp:
                        html = resp.read()
                        self.assertEqual(resp.geturl(), document)
                        self.assertLess(html.index(f'<base href="{scope}{mount}/">'.encode()), html.index(b"<script"))
                    asset = urllib.parse.urljoin(document, f"{scope}{mount}/assets/app.js")
                    with urllib.request.urlopen(asset) as resp:
                        self.assertEqual(resp.headers.get_content_type(), "application/javascript")
                        self.assertEqual(resp.read(), mount.encode())
            with self.assertRaises(urllib.error.HTTPError) as failure:
                urllib.request.urlopen(f"{url}{scope}?nativra_probe=1&bundle=../sample-js")
            with failure.exception as resp:
                self.assertEqual(resp.code, 404)

    def test_sample_zoom_bootstrap_runs_before_bundle_only_on_zoomed_index_requests(self) -> None:
        dist = Path(self.enterContext(tempfile.TemporaryDirectory()))
        html = b'<!doctype html><html><head><script src="app.js"></script></head></html>'
        (dist / "index.html").write_bytes(html)
        url = self.fixture_url(js_dist=dist, wasm_dist=dist)
        for mount in ("sample-js", "sample-wasm"):
            with self.subTest(mount=mount):
                with urllib.request.urlopen(f"{url}/{mount}/index.html") as resp:
                    self.assertEqual(resp.read(), html)
                with urllib.request.urlopen(f"{url}/{mount}/index.html?nc_verify_zoom=1.5") as resp:
                    instrumented = resp.read()
                self.assertTrue(instrumented.startswith(b"<!doctype html>"))
                self.assertLess(instrumented.index(b"style.zoom = String(1.5)"), instrumented.index(b'app.js"'))

    def test_cookie_endpoints_echo_scope_and_apply_http_only_logout(self) -> None:
        url = self.fixture_url()
        jar = http.cookiejar.CookieJar()
        browser = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))
        with browser.open(f"{url}/set-httponly") as resp:
            self.assertEqual(resp.headers["Set-Cookie"], "srv_httponly=opaque; HttpOnly; Path=/")
            self.assertEqual(json.load(resp), {"cookieHeader": "", "cookies": {}})
        scoped = urllib.request.Request(f"{url}/scoped/path-a/", headers={"Cookie": "scoped=a=b; srv_httponly=opaque"})
        with browser.open(scoped) as resp:
            self.assertEqual(json.load(resp), {
                "cookieHeader": "scoped=a=b; srv_httponly=opaque",
                "cookies": {"scoped": "a=b", "srv_httponly": "opaque"},
            })
        with browser.open(f"{url}/scoped/path-b/") as resp:
            self.assertEqual(json.load(resp)["cookies"], {"srv_httponly": "opaque"})
        with browser.open(f"{url}/logout-httponly") as resp:
            self.assertEqual(resp.headers["Set-Cookie"], "srv_httponly=; HttpOnly; Path=/; Max-Age=0")
            self.assertEqual(json.load(resp)["cookieHeader"], "srv_httponly=opaque")
        with browser.open(f"{url}/echo-cookies") as resp:
            self.assertEqual(json.load(resp), {"cookieHeader": "", "cookies": {}})

    def test_compiled_saver_clicks_all_chromium_scenarios_and_only_fallback_elsewhere(self) -> None:
        url = "http://127.0.0.1:9999/sample-js/index.html?nativra_probe=1"
        for browser in ("chromium", "chrome", "firefox", "safari"):
            with self.subTest(browser=browser):
                chromium = browser in ("chrome", "chromium")
                driver = MockCompiledProbe(native_picker=chromium)
                with mock.patch.object(cbv.time, "sleep") as wait:
                    verdict = cbv.verify_compiled_saver(
                        driver, url, "sample:web-js", browser, insecure_base_url=INSECURE_BASE_URL
                    )
                scenarios = ["download", "missing-picker-fallback"]
                if chromium:
                    scenarios.extend(["chooser-success", "chooser-cancel", "chooser-error"])
                self.assertTrue(verdict["passed"], verdict)
                self.assertEqual(list(verdict["scenarios"]), [*scenarios, "insecure-context-fallback"])
                self.assertEqual(driver.log, [("navigate", url)] + [
                    event for scenario in scenarios
                    for event in (("picker", scenario), ("click", f"probe-saver-{scenario}"))
                ] + [
                    ("navigate", f"{INSECURE_BASE_URL}/sample-js/index.html?{cbv.PROBE_QUERY}"),
                    ("picker", "insecure-context-fallback"), ("click", "probe-saver-insecure-context-fallback"),
                ])
                self.assertEqual(wait.call_count, 2 * (len(scenarios) + 1))
                if chromium:
                    self.assertTrue(verdict["scenarios"]["chooser-success"]["checks"]["written_bytes"])
                    self.assertEqual(verdict["scenarios"]["chooser-error"]["result"]["status"], "error")

    def test_compiled_saver_rejects_missing_event_or_wrong_callback_count(self) -> None:
        for override, check in (({"events": []}, "event"), ({"callbackCount": 2}, "callback_count")):
            with self.subTest(override=override), mock.patch.object(cbv.time, "sleep"):
                driver = MockCompiledProbe()
                driver.saver_overrides["missing-picker-fallback"] = override
                verdict = cbv.verify_compiled_saver(driver, "http://127.0.0.1:9999/probe", "sample:web-js", "firefox")
                fallback = verdict["scenarios"]["missing-picker-fallback"]
                self.assertFalse(verdict["passed"])
                self.assertFalse(fallback["passed"])
                self.assertFalse(fallback["checks"][check])

    def test_compiled_saver_rejects_incorrect_bytes_and_missing_activation(self) -> None:
        driver = MockCompiledProbe(native_picker=True)
        driver.picker_overrides = {"bytes": [0] * 40, "activated": False}
        with mock.patch.object(cbv.time, "sleep"):
            verdict = cbv.verify_compiled_saver(driver, "http://127.0.0.1:9999/probe", "sample:web-js", "chrome")
        self.assertFalse(verdict["passed"])
        checks = verdict["scenarios"]["chooser-success"]["checks"]
        self.assertFalse(checks["written_bytes"])
        self.assertFalse(checks["picker_called_in_user_activation"])

    def test_compiled_saver_rejects_insecure_fixture_without_the_required_picker_guard_conditions(self) -> None:
        for field, value, check in (
            ("isSecureContext", True, "secure_context"),
            ("pickerCallable", False, "picker_callable"),
            ("pickerSpyCalls", 1, "picker_spy_unused"),
        ):
            with self.subTest(field=field), mock.patch.object(cbv.time, "sleep"):
                driver = MockCompiledProbe()
                driver.insecure_picker_state_overrides[field] = value
                verdict = cbv.verify_compiled_saver(
                    driver, "http://127.0.0.1:9999/probe", "sample:web-js", "firefox",
                    insecure_base_url=INSECURE_BASE_URL,
                )
                self.assertFalse(verdict["passed"])
                self.assertFalse(verdict["scenarios"]["insecure-context-fallback"]["checks"][check])

    def test_compiled_saver_rejects_duplicate_callback_on_post_settle_read(self) -> None:
        driver = MockCompiledProbe()
        event = {"type": "DownloadStarted", "fileName": cbv.SAVER_FILE_NAME}
        driver.late_saver_overrides["download"] = {"callbackCount": 2, "events": [event, event]}
        with mock.patch.object(cbv.time, "sleep") as wait:
            verdict = cbv.verify_compiled_saver(
                driver, "http://127.0.0.1:9999/probe", "sample:web-js", "firefox",
                insecure_base_url=INSECURE_BASE_URL,
            )
        wait.assert_any_call(0.15)
        self.assertFalse(verdict["passed"])
        download = verdict["scenarios"]["download"]
        self.assertFalse(download["passed"])
        self.assertFalse(download["checks"]["callback_count"])
        self.assertEqual(verdict["launch_history"]["secure"][0]["callbackCount"], 2)
        self.assertTrue(verdict["scenarios"]["missing-picker-fallback"]["passed"])

    def test_compiled_cookies_follow_server_logout_and_real_path_navigation(self) -> None:
        base = "http://127.0.0.1:9999"
        driver = MockCompiledProbe()
        with mock.patch.object(cbv.time, "sleep") as wait:
            verdict = cbv.verify_compiled_cookies(driver, base, "sample-wasm", "sample:web-wasm")
        self.assertTrue(verdict["passed"], verdict)
        self.assertEqual(wait.call_count, 5)
        self.assertEqual(driver.log, [
            ("navigate", f"{base}/sample-wasm/index.html?nativra_probe=1"),
            ("fetch", "/set-httponly"), ("click", "probe-cookies-run"),
            ("fetch", "/echo-cookies"), ("click", "probe-cookies-clean-foreign"),
            ("fetch", "/logout-httponly"), ("fetch", "/echo-cookies"),
            ("click", "probe-cookies-seed-paths"),
            ("navigate", f"{base}/scoped/path-a/?nativra_probe=1&bundle=sample-wasm"),
            ("click", "probe-cookies-read-path"),
            ("navigate", f"{base}/scoped/path-b/?nativra_probe=1&bundle=sample-wasm"),
            ("click", "probe-cookies-read-path"),
        ])

    def test_compiled_cookies_reject_lost_validations_or_lingering_http_only_cookie(self) -> None:
        base = "http://127.0.0.1:9999"
        for check in ("setMalformed", "setMalformedValue", "afterMalformedValue", "setHttpOnly", "removeAllCookies", "http_only_removed_by_server_logout"):
            with self.subTest(check=check), mock.patch.object(cbv.time, "sleep"):
                driver = MockCompiledProbe()
                if check == "http_only_removed_by_server_logout":
                    driver.lingering_http_only = True
                else:
                    driver.cookie_step_overrides["run"] = {check: {"status": "ok"}}
                verdict = cbv.verify_compiled_cookies(driver, base, "sample-js", "sample:web-js")
                self.assertFalse(verdict["passed"])
                self.assertFalse(verdict["checks"][check])

    def test_malformed_value_rejection_must_not_leave_a_cookie_in_either_bundle(self) -> None:
        for bundle in ("sample-js", "sample-wasm"):
            driver = MockCompiledProbe()
            driver.cookie_step_overrides = {"run": {"afterMalformedValue": {"status": "ok", "value": {
                "cookies": [{"name": "nc_session", "value": "nativra_round_trip"},
                            {"name": "nc_bad_val", "value": "value"}],
                "documentCookie": "nc_session=nativra_round_trip; nc_bad_val=value",
            }}}}
            with self.subTest(bundle=bundle), mock.patch.object(cbv.time, "sleep"):
                result = cbv.verify_compiled_cookies(driver, "http://127.0.0.1:9", bundle, bundle)
                self.assertTrue(result["checks"]["setMalformedValue"])
                self.assertFalse(result["checks"]["afterMalformedValue"])
                self.assertFalse(result["passed"])

    def test_compiled_cookies_reject_http_only_visibility_and_wrong_path_reads(self) -> None:
        driver = MockCompiledProbe()
        driver.cookie_step_overrides = {
            "run": {"beforeSet": {"status": "ok", "value": {"cookies": [], "documentCookie": "srv_httponly=opaque"}}},
            "read-path": {"otherPath": {"status": "ok", "value": {"cookies": [], "documentCookie": ""}}},
        }
        with mock.patch.object(cbv.time, "sleep"):
            verdict = cbv.verify_compiled_cookies(driver, "http://127.0.0.1:9999", "sample-js", "sample:web-js")
        self.assertFalse(verdict["passed"])
        self.assertFalse(verdict["checks"]["beforeSet"])
        self.assertFalse(verdict["checks"]["path-a"])
        self.assertFalse(verdict["checks"]["path-b"])

    def test_compiled_cookies_require_foreign_cookie_in_both_snapshot_views_and_server_echo(self) -> None:
        survivor = {"name": "nc_foreign", "value": "keep_me"}
        for cookies, document_cookie, server_survivor in (
            ([], "nc_foreign=keep_me", True),
            ([survivor], "", True),
            ([survivor], "nc_foreign=keep_me", False),
        ):
            with self.subTest(cookies=cookies, document_cookie=document_cookie, server_survivor=server_survivor):
                driver = MockCompiledProbe()
                driver.foreign_on_server = server_survivor
                driver.cookie_step_overrides["run"] = {
                    "afterRemoveOwned": {"status": "ok", "value": {"cookies": cookies, "documentCookie": document_cookie}}
                }
                with mock.patch.object(cbv.time, "sleep"):
                    verdict = cbv.verify_compiled_cookies(
                        driver, "http://127.0.0.1:9999", "sample-js", "sample:web-js"
                    )
                self.assertFalse(verdict["passed"])
                self.assertEqual(verdict["checks"]["afterRemoveOwned"], bool(cookies and document_cookie))
                self.assertEqual(verdict["checks"]["foreign_cookie_survives_on_server"], server_survivor)
                self.assertTrue(verdict["checks"]["foreign_cookie_cleaned_up"])

    def test_run_suite_against_mock_webdriver_passes_all_checks(self) -> None:
        port = cbv.find_free_port()
        wd_server = cbv.ReusableTCPServer(("127.0.0.1", port), MockWebDriverHandler)
        wd_server.resize_count = 0
        wd_server.actions = []
        wd_server.events = []
        wd_server.probe = MockCompiledProbe()
        wd_server.misrouted_zoom = None
        thread = threading.Thread(target=wd_server.serve_forever, daemon=True)
        thread.start()
        try:
            client = cbv.WebDriverClient(f"http://127.0.0.1:{port}")
            client.wait_ready(deadline_seconds=5.0)
            caps = client.start_session({"alwaysMatch": {"browserName": "firefox"}})
            self.assertEqual(caps["browserName"], "firefox")
            with mock.patch.object(cbv.time, "sleep"):
                report = cbv.run_suite(
                    client, "http://127.0.0.1:9999", "firefox", True, True, insecure_base_url=INSECURE_BASE_URL
                )
            self.assertTrue(report["overall_passed"])
            self.assertEqual(len(report["checks"]["issue_170_zoom_focus"]["levels"]), 4)
            self.assertTrue(report["checks"]["issue_170_zoom_focus"]["passed"])
            self.assertTrue(report["checks"]["issues_48_49_blob_saver"]["passed"])
            self.assertTrue(report["checks"]["issue_69_cookie_manager"]["passed"])
            for name in ("compiled_saver", "compiled_cookies"):
                probe = report["checks"][name]
                self.assertTrue(probe["all_passed"])
                self.assertEqual([bundle["label"] for bundle in probe["bundles"]], ["sample:web-js", "sample:web-wasm"])
            bundles = report["checks"]["showcase_samples"]["bundles"]
            self.assertEqual(len(bundles), 2)
            requested_actions = []
            expected_sample_events = []
            for mount, bundle in zip(("sample-js", "sample-wasm"), bundles):
                path = f"/{mount}/index.html"
                navigation = ("navigate", path, "nc_verify_zoom=1.0")
                expected_sample_events.extend([
                    ("window", (1280, 960)), navigation, ("window", (1360, 1020)),
                    *[event for level in cbv.SAMPLE_ZOOM_LEVELS[:-1]
                      for event in (("zoom", level), ("action", "pointer"), navigation)],
                    ("zoom", 2.0), ("action", "pointer"), ("zoom", 1.0), navigation,
                    ("window", (1280, 960)), ("action", "pointer"), navigation, ("action", "key"),
                ])
                self.assertTrue(bundle["consistent_backing"])
                self.assertTrue(bundle["resize_verified"])
                self.assertTrue(bundle["interaction_verified"])
                self.assertTrue(bundle["keyboard_verified"])
                self.assertGreater(bundle["resized"]["backingWidth"], bundle["mounted"]["backingWidth"])
                self.assertEqual([entry["level"] for entry in bundle["sample_zoom_levels"]], [0.5, 1.0, 1.5, 2.0])
                for entry in bundle["sample_zoom_levels"]:
                    self.assertTrue(entry["passed"])
                    self.assertEqual(entry["errors"], [])
                    self.assertEqual(entry["devicePixelRatio"], 2)
                    self.assertEqual(entry["visualViewportScale"], 1)
                    self.assertGreater(entry["backingHeight"], 0)
                self.assertFalse(bundle["sample_zoom_levels"][-1]["homeStillThere"])
                self.assertTrue(bundle["neutral_recovery_passed"])
                self.assertEqual(bundle["zoom_reset"]["level"], 1.0)
                self.assertTrue(bundle["zoom_reset"]["targetAligned"])
                requested_actions.extend((path, level, "pointer") for level in cbv.SAMPLE_ZOOM_LEVELS)
                requested_actions.extend((path, 1.0, kind) for kind in ("pointer", "key"))
            first_sample = wd_server.events.index(expected_sample_events[0])
            self.assertEqual(wd_server.events[first_sample:], expected_sample_events)
            probe_navigations = [
                (path, query) for event, path, query in wd_server.events[:first_sample] if event == "navigate"
            ]
            for mount in ("sample-js", "sample-wasm"):
                self.assertIn((f"/{mount}/index.html", cbv.PROBE_QUERY), probe_navigations)
                self.assertIn(("/scoped/path-b/", f"{cbv.PROBE_QUERY}&bundle={mount}"), probe_navigations)
            self.assertEqual(
                [(page, level, body["actions"][0]["type"]) for page, level, body in wd_server.actions],
                requested_actions,
            )
            for _, _, body in wd_server.actions:
                source = body["actions"][0]
                actions = source["actions"]
                if source["type"] == "pointer":
                    self.assertEqual([action["type"] for action in actions], ["pointerMove", "pointerDown", "pointerUp"])
                    self.assertEqual(actions[0]["origin"], "viewport")
                    self.assertEqual((actions[0]["x"], actions[0]["y"]), (200, 300))
                    self.assertIs(type(actions[0]["x"]), int)
                    self.assertIs(type(actions[0]["y"]), int)
                else:
                    self.assertEqual(actions, [{"type": "keyDown", "value": "\ue007"}, {"type": "keyUp", "value": "\ue007"}])
            for name, issue, state in (
                ("compiled_saver", "issues_48_49_blob_saver", {"saver_overrides": {"download": {"events": []}}}),
                ("compiled_cookies", "issue_69_cookie_manager", {"lingering_http_only": True}),
            ):
                with self.subTest(name=name), mock.patch.multiple(wd_server.probe, **state), mock.patch.object(cbv.time, "sleep"):
                    failed = cbv.run_suite(
                        client, "http://127.0.0.1:9999", "firefox", True, False, insecure_base_url=INSECURE_BASE_URL
                    )
                self.assertFalse(failed["overall_passed"])
                self.assertFalse(failed["checks"][name]["all_passed"])
                self.assertFalse(failed["checks"][issue]["passed"])
                self.assertTrue(failed["checks"][issue]["harness_passed"])
                self.assertTrue(failed["checks"]["showcase_samples"]["passed"])

            fixture_only = cbv.run_suite(client, "http://127.0.0.1:9999", "firefox", False, False)
            self.assertTrue(fixture_only["overall_passed"])
            for name in ("compiled_saver", "compiled_cookies", "showcase_samples"):
                self.assertEqual(fixture_only["checks"][name]["status"], "skipped")
                self.assertEqual(fixture_only["checks"][name]["executed_bundles"], 0)
                self.assertIsNone(fixture_only["checks"][name]["all_passed"])
                self.assertIsNone(fixture_only["checks"][name]["passed"])
            for issue in ("issue_170_zoom_focus", "issues_48_49_blob_saver", "issue_69_cookie_manager"):
                self.assertTrue(fixture_only["checks"][issue]["harness_only"])
                self.assertEqual(fixture_only["checks"][issue]["compiled_status"], "skipped")

            wd_server.misrouted_zoom = 0.5
            with mock.patch.object(cbv.time, "sleep"), mock.patch.object(cbv.time, "monotonic", side_effect=itertools.count()):
                misrouted = cbv.run_suite(
                    client, "http://127.0.0.1:9999", "firefox", True, False, insecure_base_url=INSECURE_BASE_URL
                )
            self.assertTrue(misrouted["overall_passed"])
            zoom_focus = misrouted["checks"]["issue_170_zoom_focus"]
            self.assertTrue(zoom_focus["passed"])
            self.assertFalse(zoom_focus["samples_zoomed_pointer_passed"])
            self.assertTrue(zoom_focus["samples_css_zoom_guard_passed"])
            self.assertTrue(zoom_focus["samples_geometry_passed"])
            self.assertTrue(zoom_focus["neutral_recovery_passed"])
            self.assertTrue(zoom_focus["known_upstream_compose_css_zoom_limitation_observed"])
            first = misrouted["checks"]["showcase_samples"]["bundles"][0]["sample_zoom_levels"][0]
            self.assertTrue(first["pointer_click_attempted"])
            self.assertTrue(first["homeStillThere"])
            self.assertEqual(first["trustedPointerDowns"], 1)
            self.assertFalse(first["pointer_target_reached"])
            self.assertFalse(first["passed"])
            self.assertTrue(first["css_zoom_guard_passed"])
            for name in ("compiled_saver", "compiled_cookies"):
                self.assertTrue(misrouted["checks"][name]["passed"])
            client.close()
        finally:
            wd_server.shutdown()
            wd_server.server_close()

    def test_safari_command_uses_safaridriver_port(self) -> None:
        with mock.patch("pathlib.Path.exists", return_value=True):
            cmd, caps = cbv.build_driver_command_and_caps("safari", 4444, driver_bin="/usr/bin/safaridriver")
        self.assertEqual(cmd, ["/usr/bin/safaridriver", "-p", "4444"])
        self.assertEqual(caps["alwaysMatch"]["browserName"], "safari")

    def test_safari_suite_sets_window_rectangle_and_enables_focus_for_js(self) -> None:
        client = cbv.WebDriverClient("http://127.0.0.1:9")
        client.session_id = "sid"
        with mock.patch.object(client, "_req", return_value={"value": True}) as request, \
                mock.patch.object(cbv, "verify_sample_bundle", return_value={"passed": True}) as sample, \
                mock.patch.object(cbv, "verify_compiled_saver", return_value={"passed": True}), \
                mock.patch.object(cbv, "verify_compiled_cookies", return_value={"passed": True}):
            responses = [True, "Safari", *([{"aligned": True}] * 4), {"detached": True}, []]
            with mock.patch.object(client, "execute_sync", side_effect=responses), \
                    mock.patch.object(client, "execute_async", return_value={}):
                cbv.run_suite(client, "http://127.0.0.1:9", "safari", True, False)
        request.assert_any_call("POST", "/session/sid/window/rect", {"width": 1280, "height": 900})
        self.assertEqual(request.call_args_list[1].args[1], "/session/sid/window/rect")
        sample.assert_called_once_with(
            client, "http://127.0.0.1:9/sample-js/index.html", "sample:web-js", browser="safari", focus_canvas=True
        )

    def test_safari_focuses_canvas_and_scrolls_once_when_home_is_below_the_fold(self) -> None:
        client = mock.Mock(spec=cbv.WebDriverClient)
        mounted = sample_state(1.0, 1120, 760, 0)
        waiting = {**mounted, "targetAligned": False, "hasHomeButtonNode": False, "homeButtonCenter": None}
        resized = sample_state(1.0, 1240, 760, 1)
        recovery = sample_state(1.0, 1120, 760, 2)
        pointer = sample_state(1.0, 1120, 760, 2, "pointer")
        keyboard = sample_state(1.0, 1120, 760, 0, "key")
        states = iter([waiting] * 6 + [mounted, resized, *successful_zoom_reads(resized), recovery, pointer, recovery, keyboard])

        def execute(script: str):
            if script == cbv.SAMPLE_STATE:
                return next(states)
            if script == cbv.SCROLL_SAMPLE_HOME:
                self.assertIn("canvas.dispatchEvent(new WheelEvent('wheel'", script)
            return "homeButton.focus(" in script

        client.execute_sync.side_effect = execute
        with mock.patch("time.sleep"), mock.patch("time.monotonic", side_effect=iter(range(60))):
            result = cbv.verify_sample_bundle(
                client, "http://127.0.0.1:9/sample-js/", "sample:web-js", browser="safari", focus_canvas=True
            )
        scripts = [call.args[0] for call in client.execute_sync.call_args_list]
        self.assertEqual(1, sum("canvas.focus(" in script for script in scripts))
        self.assertEqual(scripts.count(cbv.SCROLL_SAMPLE_HOME), 1)
        self.assertTrue(result["canvas_focus_attempted"])
        self.assertEqual(result["home_scroll_attempts"], 1)
        self.assertTrue(result["resize_verified"])
        self.assertTrue(result["passed"])

    def test_sample_bundle_rejects_stale_backing_and_missing_resize(self) -> None:
        mounted = sample_state(1.0, 1280, 960, 0)
        resized = sample_state(1.0, 1360, 1020, 1)
        for stale in (
            {**resized, "backingWidth": mounted["backingWidth"]},
            {**mounted, "resizeCount": 1},
        ):
            with self.subTest(state=stale):
                client = mock.Mock(spec=cbv.WebDriverClient)
                client.execute_sync.side_effect = [mounted, stale]
                result = cbv.verify_sample_bundle(
                    client, "http://127.0.0.1:9/sample-js/", "sample:web-js", 0, browser="chrome"
                )
                self.assertFalse(result["passed"])
                self.assertFalse(result["resize_verified"])
                client.perform_actions.assert_not_called()

    def test_sample_bundle_requires_destination_trusted_input_and_clean_console(self) -> None:
        mounted = sample_state(1.0, 1280, 960, 0)
        resized = sample_state(1.0, 1360, 1020, 1)
        swept = successful_zoom_reads(resized)
        recovery = sample_state(1.0, 1280, 960, 2)
        pointer = sample_state(1.0, 1280, 960, 2, "pointer")
        keyboard = sample_state(1.0, 1280, 960, 0, "key")
        for state, key_state, pointer_passed, keyboard_passed, errors in (
            ({**pointer, "navigatedToButtons": False}, keyboard, False, True, []),
            ({**pointer, "hasHomeButtonNode": True}, keyboard, False, True, []),
            ({**pointer, "pointerDowns": 0}, keyboard, False, True, []),
            ({**pointer, "errors": ["pointer error"]}, keyboard, True, True, ["pointer error"]),
            (pointer, {**keyboard, "navigatedToButtons": False}, True, False, []),
            (pointer, {**keyboard, "keyDowns": []}, True, False, []),
            (pointer, {**keyboard, "errors": ["console.error: keyboard error"]}, True, True,
             ["console.error: keyboard error"]),
        ):
            with self.subTest(pointer_state=state, keyboard_state=key_state):
                client = mock.Mock(spec=cbv.WebDriverClient)
                client.execute_sync.side_effect = [mounted, resized, *swept, recovery, state, recovery, True, key_state]
                result = cbv.verify_sample_bundle(
                    client, "http://127.0.0.1:9/sample-js/", "sample:web-js", 0, browser="chrome"
                )
                self.assertFalse(result["passed"])
                self.assertEqual(result["interaction_verified"], pointer_passed)
                self.assertEqual(result["keyboard_verified"], keyboard_passed)
                self.assertEqual(result["errors"], errors)

    def test_sample_bundle_requires_aligned_pointer_target_after_zoom_reset(self) -> None:
        client = mock.Mock(spec=cbv.WebDriverClient)
        mounted = sample_state(1.0, 1280, 960, 0)
        resized = sample_state(1.0, 1360, 1020, 1)
        swept = successful_zoom_reads(resized)
        reset = {**resized, "targetAligned": False}
        keyboard = sample_state(1.0, 1360, 1020, 0, "key")
        client.execute_sync.side_effect = [mounted, resized, *swept[:-1], reset, resized, True, keyboard]

        result = cbv.verify_sample_bundle(
            client, "http://127.0.0.1:9/sample-js/", "sample:web-js", 0, browser="chrome"
        )

        self.assertFalse(result["passed"])
        self.assertFalse(result["zoom_reset"]["passed"])
        self.assertFalse(result["interaction_detail"]["attempted"])
        self.assertTrue(result["keyboard_verified"])
        self.assertEqual(
            [call.args[0]["type"] for call in client.perform_actions.call_args_list],
            ["pointer"] * len(cbv.SAMPLE_ZOOM_LEVELS) + ["key"],
        )

    def test_sample_bundle_rejects_invalid_zoom_measurements(self) -> None:
        mounted = sample_state(1.0, 1280, 960, 0)
        resized = sample_state(1.0, 1360, 1020, 1)
        zoomed, *rest = successful_zoom_reads(resized)
        recovery = sample_state(1.0, 1280, 960, 2)
        pointer = sample_state(1.0, 1280, 960, 2, "pointer")
        keyboard = sample_state(1.0, 1280, 960, 0, "key")
        for invalid, consistent_backing in (
            ({"backingWidth": 0}, False),
            ({"backingWidth": zoomed["backingWidth"] // 3}, False),
            ({"errors": ["zoom error"]}, True),
        ):
            with self.subTest(invalid=invalid):
                client = mock.Mock(spec=cbv.WebDriverClient)
                client.execute_sync.side_effect = [
                    mounted, resized, {**zoomed, **invalid}, *(rest[2:] if "errors" in invalid else rest),
                    recovery, pointer, recovery, True, keyboard,
                ]
                result = cbv.verify_sample_bundle(
                    client, "http://127.0.0.1:9/sample-js/", "sample:web-js", 0, browser="firefox"
                )
                self.assertFalse(result["passed"])
                self.assertFalse(result["sample_zoom_levels"][0]["passed"])
                self.assertEqual(result["consistent_backing"], consistent_backing)
                self.assertEqual(result["errors"], invalid.get("errors", []))

    def test_compiled_cookies_verifies_session_and_explicit_domain_subdomain(self) -> None:
        state = MockCompiledProbe()
        result = cbv.verify_compiled_cookies(
            state,
            "http://127.0.0.1:9",
            "sample-js",
            "sample:web-js",
            domain_base_url="http://probe.nativra.test:9",
            subdomain_base_url="http://sub.probe.nativra.test:9",
        )
        self.assertTrue(result["passed"], result["checks"])
        self.assertTrue(result["checks"]["setValidIsSessionCookie"])
        self.assertTrue(result["checks"]["setFutureExpiryHasDate"])
        self.assertTrue(result["checks"]["domain_seed"])
        self.assertTrue(result["checks"]["subdomain_observes_explicit_domain_cookie"])
        self.assertTrue(result["checks"]["domain_remove_on_parent"])
        self.assertTrue(result["checks"]["subdomain_observes_domain_cookie_removed"])

        bad_session = MockCompiledProbe()
        bad_session.cookie_step_overrides = {
            "run": {"setValid": {"status": "ok", "value": {"name": "nc_session", "expiresDate": 12345}}}
        }
        bad_result = cbv.verify_compiled_cookies(bad_session, "http://127.0.0.1:9", "sample-js", "sample:web-js")
        self.assertFalse(bad_result["passed"])
        self.assertFalse(bad_result["checks"]["setValidIsSessionCookie"])

    def test_main_writes_json_when_driver_cannot_start(self) -> None:
        output = Path(self.enterContext(tempfile.TemporaryDirectory())) / "report.json"
        with mock.patch.object(cbv, "build_driver_command_and_caps", side_effect=RuntimeError("missing driver")), \
                mock.patch("sys.stdout", new_callable=io.StringIO):
            status = cbv.main(["--browser", "safari", "--output", str(output)])
        self.assertEqual(status, 1)
        report = json.loads(output.read_text())
        self.assertEqual(report["browser"], "safari")
        self.assertFalse(report["overall_passed"])
        self.assertEqual(report["error"], "missing driver")


class MockBlobProbe(MockCompiledProbe):
    """Offline protocol witness, not native browser acceptance evidence."""
    def __init__(self, directory: Path):
        super().__init__()
        self.download_directory = directory
        self.audit_overrides = {}
        self.fetch_overrides = {}
        self.corrupt_download = False
        self.releases = []
        self.closed = []

    def execute_sync(self, script, args=None):
        if script == cbv.SETUP_BLOB_AUDIT:
            self.mode, self.base_name = args
            self.picker_active = False
            self.stage = "before"
            return True
        if script == cbv.BLOB_AUDIT_STATE:
            count = 32 if self.mode == "capacity-fill" else 1
            revoked = 1 if self.mode == "anchor-failure" else 0
            if self.stage == "released":
                revoked = 1
            if self.stage in ("recovered", "after") and self.mode == "capacity-fill":
                count = 33
                revoked = 1
            if self.stage == "after":
                revoked = count
            name = self.base_name + ".bin" if self.mode == "large-download" else cbv.SAVER_FILE_NAME
            return {"created": count, "revoked": revoked, "uniqueRevoked": revoked, "live": count - revoked,
                    "oldestRevoked": revoked > 0, "clicks": count, "connected": True, "activated": True,
                    "names": [name] * count, "timers": count, "delays": [40000] * count, "anchors": 0,
                    **self.audit_overrides.get((self.mode, self.stage), {})}
        if script == cbv.RELEASE_BLOB_URLS:
            self.releases.append((self.mode, args[0]))
            self.stage = "after" if args[0] is None else "released"
            return True
        if script == cbv.CLOSE_BLOB_AUDIT:
            self.closed.append(self.mode)
            return True
        return super().execute_sync(script, args)

    def execute_async(self, script, args=None):
        assert script == cbv.CHECK_REVOKED_BLOB_URLS
        return {"count": 33 if self.mode == "capacity-fill" else 1, "allUnavailable": True, **self.fetch_overrides}

    def perform_actions(self, source):
        super().perform_actions(source)
        if self.clicked == "probe-saver-large-download":
            payload = bytes((i * 37 + 11) % 251 for i in range(cbv.LARGE_DOWNLOAD_SIZE))
            if self.corrupt_download:
                payload = b"X" + payload[1:]
            (self.download_directory / (self.base_name + ".bin")).write_bytes(payload)
        elif self.clicked == "probe-saver-capacity-recovery":
            self.stage = "recovered"

    def saver_result(self, scenario):
        started = {"type": "DownloadStarted", "fileName": self.base_name + ".bin" if scenario == "large-download" else cbv.SAVER_FILE_NAME}
        failed = {"type": "Failed", "errorType": "FilePickerException", "errorMessage": "Owned expected failure"}
        events = [started] * 32 + [failed] if scenario == "capacity-fill" else [failed] if scenario == "anchor-failure" else [started]
        receipt = {"status": "error" if events[-1] is failed else "done", "scenario": scenario,
                   "launchId": self.launch_id, "capability": "DownloadOnly", "events": events, "callbackCount": len(events),
                   **self.saver_overrides.get(scenario, {})}
        self.launches[self.launch_id] = receipt
        return {**receipt, "launches": list(self.launches.values())}


class BlobLifecycleTests(unittest.TestCase):
    def setUp(self):
        self.directory = Path(self.enterContext(tempfile.TemporaryDirectory()))
        self.driver = MockBlobProbe(self.directory)
        self.enterContext(mock.patch.object(cbv.time, "sleep"))

    def verify(self, mount="sample-js"):
        return cbv.verify_compiled_blob_lifecycle(self.driver, f"http://127.0.0.1:9/{mount}/?{cbv.PROBE_QUERY}", 1)

    def test_both_compiled_bundles_require_disk_integrity_capacity_and_anchor_failure(self):
        for mount in ("sample-js", "sample-wasm"):
            with self.subTest(mount=mount):
                result = self.verify(mount)
                self.assertTrue(result["passed"], result)
                self.assertEqual(len(result["scenarios"]), 3)
                download = result["scenarios"]["large-download"]["download"]
                self.assertEqual(download["bytes"], 3 * 1024 * 1024 + 17)
                self.assertEqual(download["sha256"], cbv.LARGE_DOWNLOAD_SHA256)
                self.assertEqual(list(self.directory.iterdir()), [])
                self.assertIn(("capacity-fill", 0), self.driver.releases)
                self.assertEqual(self.driver.closed[-3:], ["large-download", "capacity-fill", "anchor-failure"])

    def test_completed_file_is_read_only_after_production_release_callback(self):
        real_integrity = cbv.download_integrity
        def observe(path):
            self.assertEqual(self.driver.stage, "after")
            self.assertEqual(self.driver.releases[-1], ("large-download", None))
            return real_integrity(path)
        with mock.patch.object(cbv, "download_integrity", side_effect=observe) as read:
            self.assertTrue(self.verify()["passed"])
            read.assert_called_once()

    def test_same_length_corrupt_download_fails_sha256_acceptance(self):
        self.driver.corrupt_download = True
        result = self.verify()
        self.assertFalse(result["passed"])
        detail = result["scenarios"]["large-download"]
        self.assertEqual(detail["download"]["bytes"], cbv.LARGE_DOWNLOAD_SIZE)
        self.assertFalse(detail["checks"]["completed_file_length_and_sha256_after_revocation"])

    def test_missing_partial_and_truncated_downloads_are_not_complete(self):
        name = "nativra-large-owned.bin"
        path = self.directory / name
        for payload, partial in ((None, None), (b"short", None), (b"x" * cbv.LARGE_DOWNLOAD_SIZE, ".part"),
                                 (b"x" * cbv.LARGE_DOWNLOAD_SIZE, ".crdownload")):
            with self.subTest(partial=partial, size=len(payload) if payload else 0):
                if payload is not None:
                    path.write_bytes(payload)
                marker = path.with_suffix(path.suffix + partial) if partial else None
                if marker:
                    marker.touch()
                with self.assertRaises(TimeoutError):
                    cbv.completed_download_path(self.driver, name, 0)
                if marker:
                    marker.unlink()
                path.unlink(missing_ok=True)
        with self.assertRaises(ValueError):
            cbv.completed_download_path(self.driver, "../foreign.bin", 0)

    def test_cap_eviction_leaks_double_revoke_and_anchor_failure_are_fail_closed(self):
        cases = [
            ("capacity-fill", "before", {"created": 33}, "cap_rejects_33_without_evicting_active_urls"),
            ("capacity-fill", "before", {"revoked": 1, "live": 31}, "cap_rejects_33_without_evicting_active_urls"),
            ("capacity-fill", "released", {"revoked": 2}, "one_release_is_idempotent"),
            ("capacity-fill", "recovered", {"live": 31}, "released_capacity_reused"),
            ("capacity-fill", "after", {"live": 1}, "all_urls_revoked_once"),
            ("anchor-failure", "before", {"revoked": 0, "live": 1}, "failed_anchor_immediately_releases_url"),
            ("anchor-failure", "before", {"anchors": 1}, "anchor_removed"),
            ("anchor-failure", "after", {"revoked": 2}, "all_urls_revoked_once"),
            ("large-download", "before", {"activated": False}, "native_download_requested"),
        ]
        for scenario, stage, override, check in cases:
            with self.subTest(scenario=scenario, stage=stage, override=override):
                self.driver.audit_overrides = {(scenario, stage): override}
                result = self.verify()
                self.assertFalse(result["passed"])
                self.assertFalse(result["scenarios"][scenario]["checks"][check])

    def test_missing_compiled_callbacks_and_still_fetchable_urls_fail(self):
        self.driver.saver_overrides = {"capacity-fill": {"callbackCount": 32}, "anchor-failure": {"events": []}}
        self.driver.fetch_overrides = {"allUnavailable": False}
        result = self.verify()
        self.assertFalse(result["passed"])
        for scenario in ("capacity-fill", "anchor-failure"):
            self.assertFalse(result["scenarios"][scenario]["checks"]["compiled_receipt"])
        self.assertFalse(result["scenarios"]["large-download"]["checks"]["native_urls_unavailable"])

    def test_download_preferences_are_explicit_for_chromium_and_firefox(self):
        for browser, key in (("chrome", "goog:chromeOptions"), ("firefox", "moz:firefoxOptions")):
            with self.subTest(browser=browser):
                _, caps = cbv.build_driver_command_and_caps(browser, 4444, driver_bin="owned-driver",
                                                           download_directory=self.directory)
                prefs = caps["alwaysMatch"][key]["prefs"]
                self.assertEqual(prefs["download.default_directory" if browser == "chrome" else "browser.download.dir"], str(self.directory))


if __name__ == "__main__":
    unittest.main()
