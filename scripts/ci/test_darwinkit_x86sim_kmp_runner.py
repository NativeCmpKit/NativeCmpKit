#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Pure-Python unit tests for darwinkit_x86sim_kmp_runner (no native execution)."""
from pathlib import Path
import json
import subprocess
import sys
import tempfile
import unittest
from unittest import mock
import xml.etree.ElementTree as ET

sys.path.insert(0, str(Path(__file__).resolve().parent))
import darwinkit_x86sim_kmp_runner as runner


SAMPLE_TC_OUTPUT = """\
NATIVRA_TEST_SIMULATOR starting
##teamcity[testSuiteStarted name='io.github.nativra.io.KmpFileTest']
##teamcity[testStarted name='readsBytesCorrectly']
##teamcity[testFinished name='readsBytesCorrectly' duration='14']
##teamcity[testStarted name='handlesEscapedQuotes']
##teamcity[testFailed name='handlesEscapedQuotes' message='expected |'ok|' got |'bad|'' details='line1|nline2']
##teamcity[testFinished name='handlesEscapedQuotes' duration='7']
##teamcity[testStarted name='skippedCase']
##teamcity[testIgnored name='skippedCase' message='not applicable']
##teamcity[testFinished name='skippedCase' duration='0']
##teamcity[testSuiteFinished name='io.github.nativra.io.KmpFileTest']
"""


class DarwinKitX86SimKmpRunnerTests(unittest.TestCase):
    def test_unescape_teamcity_handles_standard_escapes(self):
        self.assertEqual(
            runner.unescape_teamcity("a|'b|nc|rd|[e|]f||g"),
            "a'b\nc\rd[e]f|g",
        )

    def test_parse_teamcity_output_tracks_passed_failed_and_skipped(self):
        parsed = runner.parse_teamcity_output(SAMPLE_TC_OUTPUT, default_suite="fallback")
        self.assertEqual(parsed.total, 3)
        self.assertEqual(parsed.passed, 1)
        self.assertEqual(parsed.failed, 1)
        self.assertEqual(parsed.skipped, 1)
        failed = next(c for c in parsed.cases if c.name == "handlesEscapedQuotes")
        self.assertEqual(failed.classname, "io.github.nativra.io.KmpFileTest")
        self.assertEqual(failed.message, "expected 'ok' got 'bad'")
        self.assertEqual(failed.details, "line1\nline2")

    def test_write_junit_xmls_emits_valid_dtd_free_reports(self):
        parsed = runner.parse_teamcity_output(SAMPLE_TC_OUTPUT, default_suite="fallback")
        with tempfile.TemporaryDirectory() as tmp:
            out_dir = Path(tmp)
            files = runner.write_junit_xmls(parsed, out_dir, fallback_suite="fallback")
            self.assertEqual(len(files), 1)
            root = ET.fromstring(files[0].read_text(encoding="utf-8"))
            self.assertEqual(root.tag, "testsuite")
            self.assertEqual(root.attrib["tests"], "3")
            self.assertEqual(root.attrib["failures"], "1")
            self.assertEqual(root.attrib["skipped"], "1")
            self.assertEqual(len(root.findall("testcase")), 3)

    def test_parse_target_spec_with_and_without_filter(self):
        mod, kexe, filt = runner.parse_target_spec("nativra-io=nativra-io/build/bin/iosSimulatorArm64/debugTest/test.kexe")
        self.assertEqual(mod, "nativra-io")
        self.assertEqual(kexe, Path("nativra-io/build/bin/iosSimulatorArm64/debugTest/test.kexe"))
        self.assertIsNone(filt)

        mod2, kexe2, filt2 = runner.parse_target_spec("nativra-webview=bin/test.kexe::*CookieManagerMainThreadTest*")
        self.assertEqual(mod2, "nativra-webview")
        self.assertEqual(kexe2, Path("bin/test.kexe"))
        self.assertEqual(filt2, "*CookieManagerMainThreadTest*")

    def test_main_fails_closed_on_missing_binary_and_stops_simulator(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            receipt = root / "receipt.json"
            with mock.patch.object(runner, "boot_x86sim") as boot, \
                    mock.patch.object(runner, "stop_x86sim") as stop:
                rc = runner.main([
                    "--root", str(root),
                    "--receipt", str(receipt),
                    "--target", "nativra-io=nativra-io/build/bin/iosSimulatorArm64/debugTest/test.kexe",
                ])
            self.assertEqual(rc, 1)
            boot.assert_called_once()
            stop.assert_called_once()
            data = json.loads(receipt.read_text(encoding="utf-8"))
            self.assertFalse(data["overall_passed"])
            self.assertFalse(data["results"][0]["exists"])

    def test_main_passes_and_writes_junit_on_passing_spawn(self):
        tc_pass = (
            "##teamcity[testSuiteStarted name='io.github.nativra.io.OkTest']\n"
            "##teamcity[testStarted name='works']\n"
            "##teamcity[testFinished name='works' duration='5']\n"
            "##teamcity[testSuiteFinished name='io.github.nativra.io.OkTest']\n"
        )
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            kexe = root / "nativra-io/build/bin/iosSimulatorArm64/debugTest/test.kexe"
            kexe.parent.mkdir(parents=True)
            kexe.write_bytes(b"\xcf\xfa\xed\xfe")
            receipt = root / "receipt.json"
            fake_proc = subprocess.CompletedProcess([], 0, stdout=tc_pass, stderr="")
            with mock.patch.object(runner, "boot_x86sim"), \
                    mock.patch.object(runner, "stop_x86sim"), \
                    mock.patch.object(runner.subprocess, "run", return_value=fake_proc) as run_mock:
                rc = runner.main([
                    "--root", str(root),
                    "--receipt", str(receipt),
                    "--target", "nativra-io=nativra-io/build/bin/iosSimulatorArm64/debugTest/test.kexe::*OkTest*",
                ])
            self.assertEqual(rc, 0)
            spawn_cmd = run_mock.call_args.args[0]
            self.assertIn("--ktest_logger=TEAMCITY", spawn_cmd)
            self.assertIn("--ktest_gradle_filter=*OkTest*", spawn_cmd)
            data = json.loads(receipt.read_text(encoding="utf-8"))
            self.assertTrue(data["overall_passed"])
            self.assertEqual(data["totals"]["executed"], 1)
            self.assertEqual(data["totals"]["passed"], 1)
            junit_file = root / data["results"][0]["junit_files"][0]
            self.assertTrue(junit_file.is_file())


if __name__ == "__main__":
    unittest.main()
