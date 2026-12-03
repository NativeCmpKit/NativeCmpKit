"""Offline unit tests for scripts/ci/cross_browser_verify.py using a local mock W3C WebDriver."""

from __future__ import annotations

import http.server
import json
import sys
import tempfile
import threading
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent))
import cross_browser_verify as cbv  # noqa: E402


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
            elif "deepQuery(document, 'canvas')" in script:
                self._send({"value": {
                    "readyState": "complete", "hasCanvas": True,
                    "canvasWidth": 1280, "canvasHeight": 720,
                    "backingWidth": 1280, "backingHeight": 720,
                    "hasHomeButtonNode": True,
                    "homeButtonCenter": {"x": 200, "y": 300},
                    "errors": [],
                }})
            elif "navigatedToButtons" in script:
                self._send({"value": {"homeStillThere": False, "navigatedToButtons": True}})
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
    def test_fixture_server_serves_harness_httponly_and_wasm_mime(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            wasm_dir = Path(tmp)
            (wasm_dir / "app.wasm").write_bytes(b"\x00asm\x01\x00\x00\x00")
            server, port = cbv.start_fixture_server(js_dist=None, wasm_dist=wasm_dir)
            try:
                import urllib.request

                with urllib.request.urlopen(f"http://127.0.0.1:{port}/harness.html") as resp:
                    self.assertEqual(resp.status, 200)
                    self.assertIn("HttpOnly", resp.headers.get("Set-Cookie", ""))
                with urllib.request.urlopen(f"http://127.0.0.1:{port}/sample-wasm/app.wasm") as resp:
                    self.assertEqual(resp.status, 200)
                    self.assertEqual(resp.headers.get("Content-Type"), "application/wasm")
            finally:
                server.shutdown()
                server.server_close()

    def test_run_suite_against_mock_webdriver_passes_all_checks(self) -> None:
        port = cbv.find_free_port()
        wd_server = cbv.ReusableTCPServer(("127.0.0.1", port), MockWebDriverHandler)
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
            self.assertEqual(len(report["checks"]["showcase_samples"]["bundles"]), 2)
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

    def test_safari_focuses_canvas_once_before_checking_destination_and_errors(self) -> None:
        client = mock.Mock(spec=cbv.WebDriverClient)
        client.session_id = "sid"
        canvas = {"hasCanvas": True, "canvasWidth": 1200, "canvasHeight": 800, "errors": []}
        waiting = {**canvas, "hasHomeButtonNode": False}
        ready = {**canvas, "hasHomeButtonNode": True, "homeButtonCenter": {"x": 200, "y": 300}}
        client.execute_sync.side_effect = [
            None, waiting, waiting, True, waiting, ready, {"navigatedToButtons": True}, ["post-click error"]
        ]
        with mock.patch("time.sleep"), mock.patch(
            "time.monotonic", side_effect=[0, 1, 1, 10, 10, 11, 12, 12, 12, 12]
        ):
            result = cbv.verify_sample_bundle(client, "http://127.0.0.1:9/", "sample:web-js", focus_canvas=True)
        scripts = [call.args[0] for call in client.execute_sync.call_args_list]
        self.assertIn("canvas.focus(", scripts[3])
        self.assertEqual(1, sum("canvas.focus(" in script for script in scripts))
        self.assertTrue(result["canvas_focus_attempted"])
        self.assertTrue(result["interaction_verified"])
        self.assertFalse(result["passed"])
        self.assertEqual(["post-click error"], result["errors"])

    def test_verify_sample_bundle_fails_when_ui_disappears_or_post_click_errors_occur(self) -> None:
        base_canvas = {
            "readyState": "complete",
            "hasCanvas": True,
            "canvasWidth": 1280,
            "canvasHeight": 720,
            "backingWidth": 1280,
            "backingHeight": 720,
            "hasHomeButtonNode": True,
            "homeButtonCenter": {"x": 200, "y": 300},
            "errors": [],
        }

        class FakeClient:
            session_id = "sid"

            def __init__(self, nav_state: dict, post_errors: list) -> None:
                self.nav_state = nav_state
                self.post_errors = post_errors

            def navigate(self, url: str) -> None:
                pass

            def _req(self, method: str, path: str, body: dict | None = None) -> dict:
                return {"value": None}

            def execute_sync(self, script: str, args=None):  # noqa: ANN001
                if "deepQuery(document, 'canvas')" in script:
                    return dict(base_canvas)
                if "navigatedToButtons" in script:
                    return dict(self.nav_state)
                if "__ncSampleErrors" in script:
                    return list(self.post_errors)
                return None

        with mock.patch("time.sleep"):
            # Disappearing Home node without reaching destination must FAIL
            disappeared_client = FakeClient({"homeStillThere": False, "navigatedToButtons": False}, [])
            with mock.patch("time.monotonic", side_effect=[0.0, 0.1, 0.2, 10.0, 10.1]):
                res = cbv.verify_sample_bundle(disappeared_client, "http://127.0.0.1:9/sample-js/", "sample-web-js")
            self.assertFalse(res["passed"])
            self.assertFalse(res["interaction_verified"])

            # Post-click error must FAIL even if destination appeared
            errored_client = FakeClient({"homeStillThere": False, "navigatedToButtons": True}, ["Uncaught TypeError: boom"])
            res_err = cbv.verify_sample_bundle(errored_client, "http://127.0.0.1:9/sample-js/", "sample-web-js")
            self.assertFalse(res_err["passed"])
            self.assertIn("Uncaught TypeError: boom", res_err["errors"])


if __name__ == "__main__":
    unittest.main()
