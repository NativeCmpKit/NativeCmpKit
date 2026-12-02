import hashlib
import json
from pathlib import Path
from subprocess import CompletedProcess, TimeoutExpired
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import Mock, patch

from mobile_alert_journey import APP, exercise, wait_for_axe_tree


PNG = b"\x89PNG\r\n\x1a\n"


class MobileAlertJourneyTests(unittest.TestCase):
    def setUp(self):
        self.ui = Mock(spec=["capabilities", "device_info", "wait_ready", "settle", "click", "wait",
                             "assert_element", "inspect", "screenshot", "action", "batch"])
        self.ui.capabilities.return_value = {"commands": {
            "app.restart", "app.wait_ready", "device.info", "element.assert", "element.click", "element.wait",
            "screenshot.capture", "tree.diff", "tree.snapshot", "ui.settle",
        }}
        self.ui.device_info.return_value = {"ok": True, "result": {
            "platform": "android", "device_id": "emulator-5554", "form_factor_hardware": "emulator",
        }}
        self.ui.click.return_value = {"ok": True, "result": {"method": "daemon_inject", "diff": {}}}
        self.ui.batch.return_value = {"ok": True, "completed": 3, "total": 3}
        self.ui.inspect.side_effect = [
            {"ok": True, "result": {"nodes": [{"ref": "@e3", "label": "Adaptive Alert Dialog · Native alert"}]}},
            {"ok": True, "result": {"performance": {"engine": "a11y_daemon"}}},
            {"ok": True, "result": {"nodes": [{"ref": "@e7", "label": "Adaptive Alert Dialog · Native alert"}]}},
        ]
        self.ui.screenshot.return_value = {"png": PNG, "snapshot_id": "alert-snapshot",
                                           "sha256": hashlib.sha256(PNG).hexdigest(), "viewport": [420, 912]}

    def test_bound_screenshot_and_fresh_menu_references_follow_the_sdk_contract(self):
        with TemporaryDirectory() as folder:
            output = Path(folder)
            result = exercise(self.ui, output, "android", "emulator-5554")
            self.assertEqual((output / "alert.png").read_bytes(), PNG)
        self.assertEqual(result["screenshot"]["snapshot_id"], "alert-snapshot")
        self.assertNotIn("png", result["screenshot"])
        self.assertEqual(len(result["cases_passed"]), 4)
        clicks = self.ui.click.call_args_list
        self.assertEqual([call.kwargs["ref"] for call in clicks if "ref" in call.kwargs], ["@e3", "@e7"])
        self.assertTrue(all(call.kwargs["return_diff"] for call in clicks))
        self.assertTrue(all(call.kwargs["settle"] == "normal" for call in clicks))
        self.assertEqual(self.ui.batch.call_count, 3)
        for batch in self.ui.batch.call_args_list:
            self.assertEqual(batch.kwargs["policy"], "stop_on_error")
            steps = batch.args[0]
            self.assertEqual([step["command"] for step in steps], ["ui.settle", "element.wait", "element.wait"])
            self.assertEqual([step["params"]["state"] for step in steps[1:]], ["actionable", "absent"])

    def test_incomplete_dismissal_batch_stops_before_reopening(self):
        self.ui.batch.return_value = {"ok": False, "completed": 2, "total": 3}
        with TemporaryDirectory() as folder:
            with self.assertRaisesRegex(ValueError, "did not pass all dismissal checks"):
                exercise(self.ui, Path(folder), "android", "emulator-5554")
        self.assertEqual(self.ui.click.call_count, 3)

    def test_failed_http_batch_retains_the_failing_step_without_retrying_cancel(self):
        error = RuntimeError("HTTP 404 (http_error)")
        error.status = 404
        error.payload = {"steps": [
            {"command": "ui.settle", "ok": True, "result": {"label": "private text"}},
            {"command": "element.wait", "ok": False,
             "error": {"code": "element_not_found", "message": "private text"}},
        ]}
        self.ui.batch.side_effect = error
        with TemporaryDirectory() as folder:
            output = Path(folder)
            with self.assertRaises(RuntimeError) as caught:
                exercise(self.ui, output, "android", "emulator-5554")
            result = json.loads((output / "dismissal-batch-failure.json").read_text())
        self.assertIs(caught.exception, error)
        self.assertEqual(result, {"http_status": 404, "steps": [
            {"command": "ui.settle", "ok": True},
            {"command": "element.wait", "ok": False, "error_code": "element_not_found"},
        ]})
        self.assertEqual(self.ui.click.call_count, 3)

    def test_post_action_error_is_preserved_without_repeating_the_applied_tap(self):
        observation = {"method": "daemon_inject", "mutation_applied": True,
                       "post_action_errors": {"diff": {"phase": "diff", "code": "post_action_observation_failed"}}}
        self.ui.click.return_value = {"ok": True, "result": observation}
        with TemporaryDirectory() as folder:
            output = Path(folder)
            with self.assertRaisesRegex(ValueError, "did not complete the observation"):
                exercise(self.ui, output, "android", "emulator-5554")
            recorded = (output / "actions.jsonl").read_text(encoding="utf-8").splitlines()
        self.assertEqual([json.loads(event)["observation"] for event in recorded], [observation])
        self.ui.click.assert_called_once()

    def test_android_fallback_taps_do_not_count_as_native_driver_acceptance(self):
        self.ui.click.return_value = {"ok": True, "result": {"diff": {}}}
        with TemporaryDirectory() as folder:
            with self.assertRaisesRegex(ValueError, "accessibility daemon to inject taps"):
                exercise(self.ui, Path(folder), "android", "emulator-5554")

    def test_unbound_screenshot_does_not_pass_the_journey(self):
        del self.ui.screenshot.return_value["snapshot_id"]
        with TemporaryDirectory() as folder:
            with self.assertRaisesRegex(ValueError, "bound alert screenshot metadata"):
                exercise(self.ui, Path(folder), "android", "emulator-5554")
            self.assertFalse((Path(folder) / "alert-evidence.json").exists())

    def test_iphone_menu_uses_the_composite_button_label_and_fresh_references(self):
        label = "Adaptive Alert Dialog, Navigate, Native alert dialogs with iOS UIAlertController and Material3 AlertDialog"
        self.ui.device_info.return_value["result"] = {
            "platform": "ios", "device_id": "iphone-test-id", "form_factor_hardware": "simulator",
        }
        self.ui.inspect.side_effect = [
            {"result": {"nodes": [{"ref": "@e3", "label": label}, {"ref": None, "label": "Adaptive Alert Dialog"}]}},
            {"result": {"performance": {"engine": "ios_sim_bridge"}}},
            {"result": {"nodes": [{"ref": "@e9", "label": label}]}},
        ]
        with TemporaryDirectory() as folder:
            exercise(self.ui, Path(folder), "ios", "iphone-test-id")
        refs = [call.kwargs["ref"] for call in self.ui.click.call_args_list if "ref" in call.kwargs]
        self.assertEqual(refs, ["@e3", "@e9"])

    def test_standalone_iphone_route_requires_xctest_observations(self):
        self.ui.device_info.return_value["result"] = {
            "platform": "ios", "device_id": "iphone-test-id", "form_factor_hardware": "simulator",
        }
        menu = {"result": {"nodes": [{"ref": "@e3", "label": "Adaptive Alert Dialog"}]}}
        with TemporaryDirectory() as folder:
            self.ui.inspect.side_effect = [menu, {"result": {"performance": {"engine": "axe_serve"}}}]
            with self.assertRaisesRegex(ValueError, "ios_xctest"):
                exercise(self.ui, Path(folder), "ios", "iphone-test-id", xctest=True)
            self.ui.inspect.side_effect = [menu, {"result": {"performance": {"engine": "ios_xctest"}}}, menu]
            result = exercise(self.ui, Path(folder), "ios", "iphone-test-id", xctest=True)
        self.assertEqual(len(result["cases_passed"]), 4)

    def test_combined_iphone_route_accepts_the_persistent_tree_and_xctest_overlay(self):
        self.ui.device_info.return_value["result"] = {
            "platform": "ios", "device_id": "iphone-test-id", "form_factor_hardware": "simulator",
        }
        menu = {"result": {"nodes": [{"ref": "@e3", "label": "Adaptive Alert Dialog"}]}}
        screenshot = self.ui.screenshot.return_value.copy()
        for engine in ("axe_serve", "ios_xctest"):
            with self.subTest(engine=engine), TemporaryDirectory() as folder:
                self.ui.inspect.side_effect = [menu, {"result": {"performance": {"engine": engine}}}, menu]
                self.ui.screenshot.return_value = screenshot.copy()
                result = exercise(self.ui, Path(folder), "ios", "iphone-test-id", xctest=True, axe=True)
                self.assertEqual(len(result["cases_passed"]), 4)

    def test_modal_fix_requires_one_semantic_cancel_on_the_owned_app(self):
        self.ui.device_info.return_value["result"] = {
            "platform": "ios", "device_id": "iphone-test-id", "form_factor_hardware": "simulator",
        }
        menu = {"result": {"nodes": [{"ref": "@e3", "label": "Adaptive Alert Dialog"}]}}
        alert = {"result": {"performance": {"engine": "ios_xctest"}}}
        ordinary_tap = {"result": {"diff": {}, "dispatch_method": "xcui_springboard_coordinate_tap",
                                   "injected_touch_sequences": 1, "target_bundle_id": "com.apple.springboard"}}
        modal_tap = {"result": {"diff": {}, "dispatch_method": "xcui_modal_element_tap",
                                "injected_touch_sequences": 1, "target_bundle_id": APP,
                                "matched_modal": {"container": "alert", "label": "Cancel"}}}
        screenshot = self.ui.screenshot.return_value
        for reply in (ordinary_tap, modal_tap):
            with self.subTest(reply=reply), TemporaryDirectory() as folder:
                output = Path(folder)
                self.ui.inspect.side_effect = [menu, alert, menu]
                self.ui.screenshot.side_effect = [screenshot.copy(), {**screenshot, "snapshot_id": "after-cancel"}]
                self.ui.click.side_effect = [ordinary_tap, ordinary_tap, reply] + [ordinary_tap] * 5
                self.ui.click.reset_mock()
                if reply is ordinary_tap:
                    with self.assertRaisesRegex(ValueError, "one semantic XCTest activation"):
                        exercise(self.ui, output, "ios", "iphone-test-id", xctest=True, verify_modal_activation=True)
                    self.assertEqual(self.ui.click.call_count, 3)
                else:
                    result = exercise(
                        self.ui, output, "ios", "iphone-test-id", xctest=True, verify_modal_activation=True,
                    )
                    self.assertEqual(result["cases_passed"][0], "cancel")
                    self.assertEqual(result["after_cancel_screenshot"]["snapshot_id"], "after-cancel")
                    self.assertEqual(json.loads((output / "after-cancel.json").read_text())["sha256"],
                                     hashlib.sha256((output / "after-cancel.png").read_bytes()).hexdigest())
                    self.ui.assert_element.assert_any_call({"label": "Enter Name", "visible": True}, state="absent")

    def test_xctest_retest_rejects_app_relative_non_modal_tap_without_replaying_it(self):
        self.ui.device_info.return_value["result"] = {
            "platform": "ios", "device_id": "iphone-test-id", "form_factor_hardware": "simulator",
        }
        self.ui.inspect.side_effect = [
            {"result": {"nodes": [{"ref": "@e3", "label": "Adaptive Alert Dialog"}]}},
        ]
        observation = {"diff": {}, "dispatch_method": "xcui_app_coordinate_tap",
                       "injected_touch_sequences": 1, "target_bundle_id": APP}
        self.ui.click.return_value = {"result": observation}
        with TemporaryDirectory() as folder:
            output = Path(folder)
            with self.assertRaisesRegex(ValueError, "one SpringBoard coordinate tap"):
                exercise(self.ui, output, "ios", "iphone-test-id", xctest=True, verify_modal_activation=True)
            recorded = json.loads((output / "actions.jsonl").read_text(encoding="utf-8"))
        self.assertEqual(recorded["observation"], observation)
        self.ui.click.assert_called_once()
        self.ui.wait.assert_not_called()

    def test_modal_retest_preserves_upstream_readiness_failure_without_retrying(self):
        self.ui.device_info.return_value["result"] = {
            "platform": "ios", "device_id": "iphone-test-id", "form_factor_hardware": "simulator",
        }
        timeout = RuntimeError("retryable readiness timeout")
        timeout.status, timeout.code, timeout.retryable = 504, "driver_timeout", True
        self.ui.wait_ready.side_effect = timeout
        with TemporaryDirectory() as folder:
            output = Path(folder)
            with self.assertRaises(RuntimeError) as caught:
                exercise(self.ui, output, "ios", "iphone-test-id", xctest=True, verify_modal_activation=True)
        self.assertIs(caught.exception, timeout)
        self.ui.wait_ready.assert_called_once_with(APP, timeout_ms=20000)
        self.ui.click.assert_not_called()

    def test_legacy_standalone_xctest_viewport_refuses_the_tap_and_retains_the_screenshot(self):
        self.ui.device_info.return_value["result"] = {
            "platform": "ios", "device_id": "iphone-test-id", "form_factor_hardware": "simulator",
        }
        menu = {"result": {"nodes": [{"ref": "@e3", "label": "Adaptive Alert Dialog"}]}}
        self.ui.inspect.side_effect = [menu, {"result": {"performance": {"engine": "ios_xctest"}}}]
        self.ui.screenshot.return_value["viewport"] = [320, 480]
        with TemporaryDirectory() as folder:
            output = Path(folder)
            with self.assertRaisesRegex(ValueError, "invalid iPhone viewport"):
                exercise(self.ui, output, "ios", "iphone-test-id", xctest=True)
            evidence = json.loads((output / "alert-evidence.json").read_text(encoding="utf-8"))
            self.assertEqual(evidence["screenshot"]["viewport"], [320, 480])
            self.assertEqual((output / "alert.png").read_bytes(), PNG)
        self.assertEqual(self.ui.click.call_count, 2)

    def test_axe_startup_waits_for_an_accessibility_tree_on_the_selected_device(self):
        command = ["/tools/axe", "describe-ui", "--udid", "owned-iphone"]
        environment = {"PATH": "/tools"}
        calls = [TimeoutExpired(command, 5), CompletedProcess(command, 0, '[{"children": []}]'),
                 CompletedProcess(command, 0, '[{"children": [{"AXLabel": "NativeCmpKit"}]}]')]
        with patch("mobile_alert_journey.subprocess.run", side_effect=calls) as run, \
             patch("mobile_alert_journey.time.sleep"):
            wait_for_axe_tree(Path("/tools/axe"), "owned-iphone", environment)
        self.assertEqual(run.call_count, 3)
        for call in run.call_args_list:
            self.assertEqual(call.args[0], command)
            self.assertEqual(call.kwargs["env"], environment)
            self.assertLessEqual(call.kwargs["timeout"], 5)

    def test_evidence_survives_a_later_interaction_failure(self):
        reply = self.ui.click.return_value
        self.ui.click.side_effect = [reply, reply, RuntimeError("Cancel failed")]
        with TemporaryDirectory() as folder:
            output = Path(folder)
            with self.assertRaisesRegex(RuntimeError, "Cancel failed"):
                exercise(self.ui, output, "android", "emulator-5554")
            evidence = json.loads((output / "alert-evidence.json").read_text(encoding="utf-8"))
            captured = (output / "alert.png").read_bytes()
            actions = [json.loads(line)["action"] for line in (output / "actions.jsonl").read_text().splitlines()]
        self.assertEqual(evidence["screenshot"]["sha256"], hashlib.sha256(captured).hexdigest())
        self.assertEqual(evidence["screenshot"]["snapshot_id"], "alert-snapshot")
        self.assertEqual(actions, ["Adaptive Alert Dialog", "Show Alert Dialog"])

    def test_an_unexpected_device_is_refused_before_mutation(self):
        self.ui.device_info.return_value["result"]["form_factor_hardware"] = "physical"
        with TemporaryDirectory() as folder:
            with self.assertRaisesRegex(ValueError, "owned hosted device"):
                exercise(self.ui, Path(folder), "android", "emulator-5554")
        self.ui.click.assert_not_called()
