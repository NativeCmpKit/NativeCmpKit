#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Host controls for ios_webview_xcui_runner; never substitutes for real iOS XCTest execution."""
from __future__ import annotations

from pathlib import Path
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parent))
import ios_ui_application as transport
import ios_webview_xcui_runner as runner


class WebViewXcuiRunnerTests(unittest.TestCase):
    def test_prepare_xctestrun_selects_exact_method_and_rejects_app_launch(self):
        doc = {"TestConfigurations": [{"TestTargets": [{
            "IsUITestBundle": True,
            "BlueprintName": "NativeCmpKitInputTests",
        }]}]}
        prepared = runner.prepare_webview_xctestrun(doc, "testHistoryEdgeSwipes")
        self.assertEqual(
            ["NativeCmpKitWebViewTouchDriver/testHistoryEdgeSwipes"],
            prepared["TestConfigurations"][0]["TestTargets"][0]["OnlyTestIdentifiers"],
        )
        with self.assertRaises(ValueError):
            runner.prepare_webview_xctestrun({"TestConfigurations": [{"TestTargets": [{
                "IsUITestBundle": True,
                "BlueprintName": "NativeCmpKitInputTests",
                "UITargetAppBundleIdentifier": "foreign.app",
            }]}]}, "testHistoryEdgeSwipes")
        with self.assertRaises(ValueError):
            runner.prepare_webview_xctestrun(doc, "testUnknownMethod")

    def test_protocol_requires_pid_active_completed_and_exact_testcase(self):
        bundle = "io.github.apdelrahman1911.nativecmpkit.verification.ui.r" + "a" * 12 + ".t" + "b" * 32
        proto = runner.WebViewXcuiProtocol(
            scenario="edge-swipes", bundle_id=bundle, parse_teamcity=transport.teamcity_fields
        )
        method = runner.SCENARIOS["edge-swipes"].kotlin_method
        for line in (
            f"{bundle}: 4242",
            "NATIVECMPKIT_UIKIT_ACTIVE mainWorker=1 ownedWorker=2",
            f"##teamcity[testSuiteStarted name='{runner.WEBVIEW_CLASS}']",
            f"##teamcity[testStarted name='{method}']",
            f"##teamcity[testFinished name='{method}']",
            f"##teamcity[testSuiteFinished name='{runner.WEBVIEW_CLASS}']",
            "NATIVECMPKIT_UIKIT_COMPLETED runnerExit=0 workerTerminated=true",
        ):
            proto.feed(line)
        self.assertEqual(
            {"classname": runner.WEBVIEW_CLASS, "name": method, "status": "passed"},
            proto.finish(0),
        )
        with self.assertRaises(ValueError):
            proto.finish(1)

    def test_protocol_rejects_ignored_or_failed_or_wrong_case(self):
        bundle = "io.github.apdelrahman1911.nativecmpkit.verification.ui.r" + "a" * 12 + ".t" + "b" * 32
        proto = runner.WebViewXcuiProtocol(
            scenario="inline-media", bundle_id=bundle, parse_teamcity=transport.teamcity_fields
        )
        proto.feed(f"##teamcity[testSuiteStarted name='{runner.WEBVIEW_CLASS}']")
        with self.assertRaises(ValueError):
            proto.feed("##teamcity[testStarted name='wrongMethod']")
        with self.assertRaises(ValueError):
            proto.feed("##teamcity[testIgnored name='playsinlineVideoPlaysInlineOrFullscreenAndFreshOwnerAppliesChangedConfiguration']")

    def test_build_xcui_project_replaces_tokens_and_emits_touch_driver(self):
        token = "c" * 32
        bundle = f"io.github.apdelrahman1911.nativecmpkit.verification.ui.r{'a' * 12}.t{token}"
        with tempfile.TemporaryDirectory() as tmp:
            project_root, hashes = runner.build_xcui_project(runner.ROOT, Path(tmp), bundle, token)
            pbx = (project_root / "NativeCmpKitInput.xcodeproj/project.pbxproj").read_text(encoding="utf-8")
            swift = (project_root / "NativeCmpKitInputTests.swift").read_text(encoding="utf-8")
            self.assertNotIn("NCK_RUN_TOKEN", pbx)
            self.assertEqual(2, pbx.count(token))
            self.assertIn(bundle, swift)
            self.assertIn("func testHistoryEdgeSwipes()", swift)
            self.assertIn("func testInlineAndFullscreenVideo()", swift)
            self.assertIn("generated:NativeCmpKitWebViewTouchDriver.swift", hashes)


if __name__ == "__main__":
    unittest.main()
