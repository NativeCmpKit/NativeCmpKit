"""Offline checks for migrated routes and evidence handling."""

import argparse
from contextlib import redirect_stderr
from io import StringIO
import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import Mock, call, patch

ROOT = Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT / "automation"))

import desktop as desktop_automation
import functional
import tour
from functional import BlockedFlow, check_share_sheet, dismiss_modal, save_result
from record_functional import validate_device
from tour import _entry_node, find


class ShowcaseContractTest(unittest.TestCase):
    def test_manifest_has_active_app_entry_point(self):
        manifest = json.loads((ROOT / "coverage.json").read_text())
        app = manifest["app"]
        self.assertEqual("io.github.apdelrahman1911.nativecmpkit.sample", app["androidApplicationId"])
        self.assertEqual(app["androidApplicationId"], app["iosBundleId"])
        self.assertTrue((ROOT.parent / app["entryPoint"]).is_file())

    def test_home_lookup_matches_only_the_title(self):
        ui = Mock()
        bounds = {"x": 0, "y": 0, "height": 80, "width": 280}
        expected = {"label": "Liquid Glass, iOS 26 demo", "role": "button", "bounds": bounds}
        ui.action.return_value = {"result": {"nodes": [
            {"label": "Adaptive Slider, Slider with Liquid Glass", "role": "button", "bounds": bounds},
            {"label": "Liquid Glass", "role": "button", "visible": False, "bounds": bounds},
            expected,
        ]}}
        self.assertEqual(expected, _entry_node(ui, "Liquid Glass"))

    def test_required_wait_fails_on_unsatisfied_sdk_response(self):
        ui = Mock()
        ui.action.return_value = {"result": {"satisfied": False, "nodes": []}}
        with self.assertRaisesRegex(RuntimeError, "did not become present"):
            find(ui, {"text": "Expected readout"})

    def test_popover_dismissal_requires_bounds_for_an_outside_tap(self):
        ui = Mock()
        ui.capabilities.return_value = {"screen": {"width": 800, "height": 1000}}
        ui.action.return_value = {"result": {"present": True, "type": "popover", "bounds": None}}
        with self.assertRaisesRegex(BlockedFlow, "no usable bounds"):
            dismiss_modal(ui)
        ui.action.assert_called_once_with("alert.present")

    def test_device_is_validated_before_either_runner_loads_ui(self):
        for main in (tour.main, functional.main):
            for device in ("", ".", "..", "nested/name", r"nested\name", "bad name", "bogusé"):
                with self.subTest(runner=main.__module__, device=device), patch.object(
                    sys, "argv", [
                        main.__module__, "--client-dir", "client", "--connection", "connection",
                        "--token-file", "token", "--platform", "ios", "--device", device,
                    ]
                ), patch.object(tour, "load_client") as load, redirect_stderr(StringIO()) as stderr:
                    with self.assertRaises(SystemExit) as error:
                        main()
                    self.assertEqual(2, error.exception.code)
                    self.assertIn("single filename-safe identifier", stderr.getvalue())
                    load.assert_not_called()
        self.assertEqual("iPad_OS-26.1", tour.device_identifier("iPad_OS-26.1"))

    def test_output_containment_blocks_escaped_directories_and_files(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp) / "evidence"
            root.mkdir()
            outside = Path(temp) / "outside"
            outside.mkdir()
            (root / "ios").symlink_to(outside, target_is_directory=True)
            with self.assertRaisesRegex(ValueError, "escapes --output-root"):
                tour.output_path(root, "ios", "share", "ipad.png")
            (root / "android").mkdir()
            report = root / "android/functional-phone.json"
            external_report = outside / "report.json"
            external_report.write_text("existing report")
            report.symlink_to(external_report)
            args = argparse.Namespace(output_root=root, platform="android", no_merge=True)
            with self.assertRaisesRegex(ValueError, "escapes --output-root"):
                save_result({"flows": []}, args, "phone")
            self.assertEqual("existing report", external_report.read_text())
            self.assertEqual(root / "android/phone.png", tour.output_path(root, "android", "phone.png"))

    def test_ios_share_requires_native_modal_even_when_the_editable_text_is_visible(self):
        ui = Mock()
        ui.action.return_value = {"result": {"present": False}}
        with patch.object(tour, "click_text"), patch.object(functional, "assert_absent"), patch.object(
            functional, "assert_text_scroll"
        ) as result, patch.object(functional.time, "monotonic", side_effect=[0, 0, 13]):
            with self.assertRaisesRegex(AssertionError, "share surface did not appear"):
                check_share_sheet(ui, "ios")
        self.assertEqual([call("alert.present"), call("alert.present"), call("ui.windows")], ui.action.call_args_list)
        result.assert_not_called()

    def test_ios_share_detects_the_active_remote_window_when_alert_is_absent(self):
        ui = Mock()
        window = {"id": "window", "owner_app": "com.apple.ShareSheet", "type": "sheet", "active": True}
        ui.action.side_effect = [
            {"result": {"present": False}},
            {"result": {"windows": [{**window, "active": False}, window]}},
            {"result": {"nodes": [{"label": "Copy", "role": "button"}]}},
        ]
        surface = functional.ios_share_surface(ui)
        self.assertEqual("window", surface["window_id"])
        self.assertEqual("Copy", surface["buttons"][0]["label"])
        self.assertTrue(surface["from_window"])
        ui.action.assert_called_with("tree.snapshot", {"include_hidden": False, "limit": 600, "window_id": "window"})

    def test_ios_double_tap_retries_with_explicit_touch_events_after_a_miss(self):
        ui = Mock()
        ui.action.side_effect = [
            {"result": {"method": "xctest_double_tap"}},
            {"result": {"method": "axe_serve_double_tap"}},
        ]
        bounds = {"x": 10, "y": 20, "width": 100, "height": 40}
        with patch.object(functional, "tap_target", return_value=bounds), patch.object(
            functional, "assert_text", side_effect=[AssertionError("no double tap"), []]
        ) as asserted:
            functional.assert_double_tap(ui, "ios")
        self.assertEqual(2, asserted.call_count)
        self.assertEqual([
            call("pointer.double_tap", {"x": 60, "y": 40}),
            call("pointer.double_tap", {"x": 60, "y": 40, "hold_ms": 40, "interval_ms": 100}),
        ], ui.action.call_args_list)

    def test_ios_share_rejects_stale_dismissal_before_launching(self):
        ui = Mock()
        ui.action.return_value = {"result": {"present": False}}
        with patch.object(tour, "click_text") as click, patch.object(
            functional, "assert_absent", side_effect=AssertionError("stale result")
        ) as absent:
            with self.assertRaisesRegex(AssertionError, "stale result"):
                check_share_sheet(ui, "ios")
        absent.assert_called_once_with(ui, "Last result: Dismissed", timeout_ms=2000)
        click.assert_not_called()

    def test_ios_share_checks_fresh_result_after_native_popover_disappears(self):
        ui = Mock()
        closed = {"present": False}
        popover = {
            "present": True, "type": "popover", "window_id": "sharing",
            "buttons": [
                {"label": "Save to Files", "bounds": {"x": 10, "y": 900, "width": 90, "height": 30}},
                {"label": "Cancel"},
            ],
            "bounds": {"x": 100, "y": 250, "width": 500, "height": 500},
            "outside_tap_point": {"x": 120, "y": 300},  # Inside: must be ignored.
        }
        ui.action.side_effect = [{"result": item} for item in (closed, popover, {}, closed, closed)]
        with patch.object(tour, "click_text") as launch, patch.object(functional, "assert_absent") as absent, patch.object(
            functional, "assert_text_scroll"
        ) as result, patch.object(tour, "screen_size", return_value=(800, 1000)), patch.object(functional.time, "sleep"):
            check_share_sheet(ui, "ios")
        launch.assert_called_once_with(ui, "Share Text")
        absent.assert_called_once_with(ui, "Last result: Dismissed", timeout_ms=2000)
        result.assert_called_once_with(ui, "Last result: Dismissed")
        self.assertEqual([
            call("alert.present"), call("alert.present"), call("pointer.click", {"x": 784, "y": 910}),
            call("alert.present"), call("alert.present"),
        ], ui.action.call_args_list)

    def test_ios_share_targets_the_named_close_button_on_a_sheet(self):
        ui = Mock()
        closed = {"present": False}
        sheet = {
            "present": True, "type": "sheet", "owner_app": "com.apple.ShareSheet",
            "buttons": [{"label": "Close"}],
        }
        ui.action.side_effect = [{"result": item} for item in (closed, sheet, {}, closed)]
        with patch.object(tour, "click_text"), patch.object(functional, "assert_absent"), patch.object(
            functional, "assert_text_scroll"
        ) as result:
            check_share_sheet(ui, "ios")
        self.assertEqual(call("alert.deny", {"label": "Close", "timeout_ms": 3000}), ui.action.call_args_list[2])
        result.assert_called_once_with(ui, "Last result: Dismissed")

    def test_ios_share_has_no_generic_dismiss_fallback_after_outside_taps(self):
        ui = Mock()
        popover = {
            "present": True, "type": "popover", "window_id": "sharing",
            "buttons": [{"label": "Copy"}, {"label": "Cancel"}],
            "bounds": {"x": 100, "y": 250, "width": 500, "height": 500},
        }
        ui.action.side_effect = [
            {"result": {"present": False}}, {"result": popover},
            *[{"result": item} for _ in range(3) for item in ({}, popover)],
        ]
        with patch.object(tour, "click_text"), patch.object(functional, "assert_absent"), patch.object(
            functional, "assert_text_scroll"
        ) as result, patch.object(tour, "screen_size", return_value=(800, 1000)), patch.object(functional.time, "sleep"):
            with self.assertRaisesRegex(BlockedFlow, "outside taps could not dismiss"):
                check_share_sheet(ui, "ios")
        self.assertEqual(
            ["alert.present", "alert.present"] + ["pointer.click", "alert.present"] * 3,
            [entry.args[0] for entry in ui.action.call_args_list],
        )
        result.assert_not_called()

    def test_recorder_requires_matching_platform_and_window_class(self):
        result = {"platform": "ios", "device": "ipad-simulator"}
        validate_device(result, "ios", tablet=True)
        with self.assertRaisesRegex(SystemExit, "Expected iphone-simulator"):
            validate_device(result, "ios", tablet=False, allow_device=True)
        with self.assertRaisesRegex(SystemExit, "Expected android results"):
            validate_device(result, "android", tablet=True)

    def test_functional_results_are_merged_only_within_one_session(self):
        with tempfile.TemporaryDirectory() as temp:
            args = argparse.Namespace(output_root=Path(temp), platform="android", no_merge=False)
            device = "api35-phone"
            save_result({"session": "one", "device": device, "flows": [
                {"id": "buttons", "status": "passed"},
            ]}, args, device)
            same = {"session": "one", "device": device, "flows": [
                {"id": "switch", "status": "passed"},
            ]}
            save_result(same, args, device)
            self.assertEqual({"buttons", "switch"}, {flow["id"] for flow in same["flows"]})
            new = {"session": "two", "device": device, "flows": [
                {"id": "slider", "status": "passed"},
            ]}
            save_result(new, args, device)
            self.assertEqual(["slider"], [flow["id"] for flow in new["flows"]])

    def test_flow_selection_can_resume_inclusively_within_a_subset(self):
        chosen = functional.select_flows("system", "share-sheet, camera, file-saver", "camera")
        self.assertEqual(["camera", "share-sheet"], chosen)
        with self.assertRaisesRegex(ValueError, "outside the selected"):
            functional.select_flows("system", None, "buttons")
        with self.assertRaisesRegex(ValueError, "outside the 'system' group"):
            functional.select_flows("system", "buttons", None)
        with self.assertRaisesRegex(ValueError, "unknown flow"):
            functional.select_flows(None, "camera,", None)

    def test_session_disconnect_escapes_soft_lookup_and_checkpoints_completed_flows(self):
        ui = Mock()
        ui.identify.return_value = {"id": "session", "target": "ios"}
        error = RuntimeError("HTTP 530")
        error.status = 530
        ui.action.side_effect = error

        def perform(live, args, device, flow):
            if flow[0] == "buttons":
                return {"id": "buttons", "status": "passed"}
            tour.soft_find(live, {"label": "Tap me"})
            self.fail("a lost session must escape soft lookup")

        with tempfile.TemporaryDirectory() as temp, patch.object(
            functional, "run_flow", side_effect=perform
        ) as executed, redirect_stderr(StringIO()), patch("builtins.print"):
            args = argparse.Namespace(output_root=Path(temp), platform="ios", no_merge=False)
            status = functional.run_session(ui, args, "iphone-simulator", ["buttons", "clickable", "switch"])
            self.assertEqual(2, status)
            self.assertEqual(2, executed.call_count)
            checkpoint = json.loads((Path(temp) / "ios/functional-iphone-simulator.json").read_text())
            self.assertEqual([{"id": "buttons", "status": "passed"}], checkpoint["flows"])
            self.assertEqual("clickable", checkpoint["interruption"]["resume_from"])

    def test_desktop_verified_tests_accepts_kmp_target_suffix(self):
        with tempfile.TemporaryDirectory() as temp:
            report = Path(temp) / f"TEST-{desktop_automation.TEST_CLASS}.xml"
            cls = desktop_automation.TEST_CLASS
            report.write_text(
                f'<testsuite name="{cls}" tests="2" failures="0" errors="0" skipped="0">'
                f'<testcase classname="{cls}" name="homeSearchOpensKnownLimitations[desktop]" time="0.1"/>'
                f'<testcase classname="{cls}" name="progressDialogExposesIndeterminateProgressAndDismissal[desktop]" time="0.1"/>'
                '</testsuite>'
            )
            self.assertEqual(
                ["homeSearchOpensKnownLimitations", "progressDialogExposesIndeterminateProgressAndDismissal"],
                desktop_automation.verified_tests(report, None),
            )


if __name__ == "__main__":
    unittest.main()
