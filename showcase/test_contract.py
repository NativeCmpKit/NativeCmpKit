"""Offline checks for migrated routes and evidence handling."""

import argparse
import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import Mock

ROOT = Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT / "automation"))

from functional import BlockedFlow, dismiss_modal, save_result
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
        ui.action.return_value = {"result": {"present": True, "type": "popover", "bounds": None}}
        with self.assertRaisesRegex(BlockedFlow, "no usable bounds"):
            dismiss_modal(ui)
        ui.action.assert_called_once_with("alert.present")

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


if __name__ == "__main__":
    unittest.main()
