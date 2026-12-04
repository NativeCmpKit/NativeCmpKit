# SPDX-License-Identifier: Apache-2.0
import copy
import importlib.util
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest


SCRIPT = Path(__file__).with_name("check_module_test_inventory.py")
SPEC = importlib.util.spec_from_file_location("check_module_test_inventory", SCRIPT)
gate = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(gate)


class ModuleTestInventoryTest(unittest.TestCase):
    def setUp(self):
        reports = [
            dict(path=f"{module}/build/test-results/{task}/TEST-example.xml",
                 module=module, task=task, tests=minimum, failures=0, errors=0, skipped=0)
            for task, minima in gate.CONTRACT.values()
            for module, minimum in minima.items()
        ]
        self.summary = dict(reports=reports, report_files=len(reports), parse_errors=[])

    def test_all_four_lanes_have_independent_library_coverage(self):
        self.assertEqual([], gate.check_inventory(self.summary, gate.CONTRACT))
        for lane, (task, _) in gate.CONTRACT.items():
            with self.subTest(lane=lane):
                summary = copy.deepcopy(self.summary)
                reports = summary["reports"]
                reports.remove(next(r for r in reports if r["task"] == task))
                summary["report_files"] -= 1
                self.assertIn(f"{lane}: nativecmpkit-camera-picker missing JUnit reports",
                              gate.check_inventory(summary, gate.CONTRACT))

    def test_skips_and_empty_suites_each_fail_while_other_modules_pass(self):
        self.summary["reports"][0]["skipped"] = 1
        self.summary["reports"][1]["tests"] = 0
        self.assertEqual([
            "desktop: nativecmpkit-camera-picker executed 0, requires 1",
            "desktop: nativecmpkit-file-picker executed 0, requires 1",
        ], gate.check_inventory(self.summary, ["desktop"]))

    def test_test_failures_and_errors_are_rejected(self):
        self.summary["reports"][0]["failures"] = 1
        self.summary["reports"][1]["errors"] = 1
        self.assertEqual(2, len(gate.check_inventory(self.summary, ["desktop"])))

    def test_duplicate_and_misattributed_reports_are_rejected(self):
        extra = self.summary["reports"][0].copy()
        extra["path"] = extra["path"].replace("/", "\\")
        self.summary["reports"].append(extra)
        self.summary["report_files"] += 1
        with self.assertRaisesRegex(ValueError, "duplicate"):
            gate.check_inventory(self.summary, ["desktop"])
        extra["module"] = "nativecmpkit-io"
        with self.assertRaisesRegex(ValueError, "invalid"):
            gate.check_inventory(self.summary, ["desktop"])

    def test_malformed_counts_and_parse_errors_are_rejected(self):
        for value in (True, -1, "1"):
            with self.subTest(value=value):
                self.summary["reports"][0]["tests"] = value
                with self.assertRaisesRegex(ValueError, "invalid JUnit counts"):
                    gate.check_inventory(self.summary, ["desktop"])
        self.summary["reports"][0].update(tests=1, skipped=2)
        with self.assertRaisesRegex(ValueError, "inconsistent"):
            gate.check_inventory(self.summary, ["desktop"])
        self.summary["parse_errors"] = [{"path": "broken.xml", "error": "ParseError"}]
        with self.assertRaisesRegex(ValueError, "parse errors"):
            gate.check_inventory(self.summary, ["desktop"])

    def test_cli_can_require_one_lane_and_refuses_duplicate_json_keys(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "summary.json"
            reports = [r for r in self.summary["reports"] if r["task"] == "jsBrowserTest"]
            path.write_text(json.dumps(dict(reports=reports, report_files=len(reports), parse_errors=[])))
            command = [sys.executable, str(SCRIPT), str(path)]
            result = subprocess.run([*command, "--lane", "jsBrowserTest"], capture_output=True, text=True)
            self.assertEqual(0, result.returncode, result.stderr)
            result = subprocess.run(command, capture_output=True, text=True)
            self.assertEqual(1, result.returncode, result.stderr)
            self.assertIn("wasmJsBrowserTest", result.stderr)
            path.write_text('{"reports": [], "reports": [], "parse_errors": []}')
            result = subprocess.run(command, capture_output=True, text=True)
            self.assertEqual(1, result.returncode, result.stderr)
            self.assertIn("duplicate JSON key", result.stderr)
