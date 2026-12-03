"""Offline unit tests for scripts/ci/cross_browser_verify.py using a local mock W3C WebDriver."""

from __future__ import annotations

import http.server
import http.cookiejar
import io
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
        "keyDowns": ["Enter"] if action == "key" else [],
        "errors": [],
    }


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
        if self.path.endswith("/url"):
            requested = urllib.parse.urlsplit(body["url"])
            query = urllib.parse.parse_qs(requested.query)
            self.server.zoom = float(query.get("nc_verify_zoom", ["1"])[0])
            self.server.resize_count = 0
            self.server.action = None
            self.server.page = requested.path
        if self.path.endswith("/actions"):
            self.server.actions.append((self.server.page, self.server.zoom, body))
            self.server.action = body["actions"][0]["type"]
        if self.path.endswith("/execute/sync"):
            script = body.get("script", "")
            args = body.get("args", [])
            if "navigator.userAgent" in script:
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
                self._send({"value": sample_state(
                    self.server.zoom, *self.server.window_size, self.server.resize_count, self.server.action
                )})
            elif "homeButton.focus(" in script:
                self._send({"value": True})
            elif "frame-input" in script:
                self._send({"value": True})
            else:
                self._send({"value": None})
            return
        if self.path.endswith("/execute/async"):
            script = body.get("script", "")
            if "__runBlobDownloadCheck" in script:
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
        for path, secret in (("../dist-secret/leak.txt", b"sibling contents"), ("external.txt", b"private contents")):
            with self.subTest(path=path):
                with self.assertRaises(urllib.error.HTTPError) as failure:
                    urllib.request.urlopen(f"{url}/sample-js/{path}")
                with failure.exception as resp:
                    self.assertIn(resp.code, (403, 404))
                    self.assertNotIn(secret, resp.read())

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

    def test_run_suite_against_mock_webdriver_passes_all_checks(self) -> None:
        port = cbv.find_free_port()
        wd_server = cbv.ReusableTCPServer(("127.0.0.1", port), MockWebDriverHandler)
        wd_server.resize_count = 0
        wd_server.actions = []
        thread = threading.Thread(target=wd_server.serve_forever, daemon=True)
        thread.start()
        try:
            client = cbv.WebDriverClient(f"http://127.0.0.1:{port}")
            client.wait_ready(deadline_seconds=5.0)
            caps = client.start_session({"alwaysMatch": {"browserName": "firefox"}})
            self.assertEqual(caps["browserName"], "firefox")
            report = cbv.run_suite(
                client=client,
                base_url="http://127.0.0.1:9999",
                browser="firefox",
                check_js_sample=True,
                check_wasm_sample=True,
            )
            self.assertTrue(report["overall_passed"])
            self.assertEqual(len(report["checks"]["issue_170_zoom_focus"]["levels"]), 4)
            self.assertTrue(report["checks"]["issues_48_49_blob_saver"]["passed"])
            self.assertTrue(report["checks"]["issue_69_cookie_manager"]["passed"])
            bundles = report["checks"]["showcase_samples"]["bundles"]
            self.assertEqual(len(bundles), 2)
            requested_actions = []
            for mount, bundle in zip(("sample-js", "sample-wasm"), bundles):
                self.assertTrue(bundle["consistent_backing"])
                self.assertEqual([entry["level"] for entry in bundle["sample_zoom_levels"]], [0.5, 1.0, 1.5, 2.0])
                for entry in bundle["sample_zoom_levels"]:
                    self.assertTrue(entry["interaction_verified"])
                    self.assertTrue(entry["keyboard_verified"])
                    self.assertTrue(entry["resize_verified"])
                    self.assertGreater(entry["resized"]["backingWidth"], entry["mounted"]["backingWidth"])
                    requested_actions.extend((f"/{mount}/index.html", entry["level"], kind) for kind in ("pointer", "key"))
                self.assertEqual(bundle["zoom_reset"]["level"], 1.0)
                self.assertTrue(bundle["zoom_reset"]["resize_verified"])
                requested_actions.append((f"/{mount}/index.html", 1.0, "pointer"))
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
                    self.assertIs(type(actions[0]["x"]), int)
                    self.assertIs(type(actions[0]["y"]), int)
                else:
                    self.assertEqual(actions, [{"type": "keyDown", "value": "\ue007"}, {"type": "keyUp", "value": "\ue007"}])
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
                mock.patch.object(cbv, "verify_sample_bundle", return_value={"passed": True}) as sample:
            responses = [True, "Safari", *([{"aligned": True}] * 4), {"detached": True}, []]
            with mock.patch.object(client, "execute_sync", side_effect=responses), \
                    mock.patch.object(client, "execute_async", return_value={}):
                cbv.run_suite(client, "http://127.0.0.1:9", "safari", True, False)
        request.assert_any_call("POST", "/session/sid/window/rect", {"width": 1280, "height": 900})
        self.assertEqual(request.call_args_list[1].args[1], "/session/sid/window/rect")
        sample.assert_called_once_with(
            client, "http://127.0.0.1:9/sample-js/index.html", "sample:web-js", focus_canvas=True
        )

    def test_safari_focuses_canvas_once_while_waiting_for_home(self) -> None:
        client = mock.Mock(spec=cbv.WebDriverClient)
        ready = sample_state(1.0, 1180, 800, 0)
        waiting = {**ready, "targetAligned": False}
        resized = sample_state(1.0, 1280, 900, 1)
        after_click = sample_state(1.0, 1280, 900, 1, "pointer")
        states = iter([waiting] * 5 + [ready, resized, after_click])
        client.execute_sync.side_effect = lambda script: next(states) if script == cbv.SAMPLE_STATE else None
        with mock.patch("time.sleep"), mock.patch("time.monotonic", side_effect=iter(range(30))):
            result = cbv.verify_sample_level(
                client, "http://127.0.0.1:9/sample-js/", 1.0, 30, focus_canvas=True, verify_keyboard=False
            )
        scripts = [call.args[0] for call in client.execute_sync.call_args_list]
        self.assertEqual(1, sum("canvas.focus(" in script for script in scripts))
        self.assertTrue(result["canvas_focus_attempted"])
        self.assertTrue(result["interaction_verified"])
        self.assertTrue(result["passed"])

    def test_sample_level_rejects_stale_backing_and_misaligned_target(self) -> None:
        mounted = sample_state(1.0, 1180, 800, 0)
        resized = sample_state(1.0, 1280, 900, 1)
        for stale in (
            {**resized, "backingWidth": mounted["backingWidth"]},
            {**resized, "targetAligned": False},
        ):
            with self.subTest(state=stale):
                client = mock.Mock(spec=cbv.WebDriverClient)
                client.execute_sync.side_effect = [mounted, stale]
                result = cbv.verify_sample_level(
                    client, "http://127.0.0.1:9/sample-js/", 1.0, 0, focus_canvas=False, verify_keyboard=False
                )
                self.assertFalse(result["passed"])
                self.assertFalse(result["resize_verified"])
                client.perform_actions.assert_not_called()

    def test_sample_level_requires_destination_trusted_input_and_clean_console(self) -> None:
        mounted = sample_state(1.0, 1180, 800, 0)
        resized = sample_state(1.0, 1280, 900, 1)
        pointer = sample_state(1.0, 1280, 900, 1, "pointer")
        keyboard = sample_state(1.0, 1280, 900, 1, "key")
        for state, key_state, pointer_passed, keyboard_passed, errors in (
            ({**pointer, "navigatedToButtons": False}, keyboard, False, False, []),
            ({**pointer, "pointerDowns": 0}, keyboard, False, False, []),
            ({**pointer, "errors": ["pointer error"]}, keyboard, True, False, ["pointer error"]),
            (pointer, {**keyboard, "keyDowns": []}, True, False, []),
            (pointer, {**keyboard, "errors": ["console.error: keyboard error"]}, True, True,
             ["console.error: keyboard error"]),
        ):
            with self.subTest(pointer_state=state, keyboard_state=key_state):
                client = mock.Mock(spec=cbv.WebDriverClient)
                client.execute_sync.side_effect = [mounted, resized, state, mounted, resized, True, key_state]
                result = cbv.verify_sample_level(
                    client, "http://127.0.0.1:9/sample-js/", 1.0, 0, focus_canvas=False, verify_keyboard=True
                )
                self.assertFalse(result["passed"])
                self.assertEqual(result["interaction_verified"], pointer_passed)
                self.assertEqual(result["keyboard_verified"], keyboard_passed)
                self.assertEqual(result["errors"], errors)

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


if __name__ == "__main__":
    unittest.main()
