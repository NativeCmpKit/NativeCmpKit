#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Offline source checks for the platform acceptance workflow."""
import contextlib
import io
import json
from pathlib import Path
import re
import subprocess
import sys
import textwrap
import unittest
from unittest.mock import patch

import run_platform_acceptance_lane as runner

ROOT = runner.ROOT
sys.path.insert(0, str(ROOT / "scripts/migration"))
from verify_migration import read_only_verification_workflow, workflow_action_references

WORKFLOWS = ROOT / ".github/workflows"
WORKFLOW = WORKFLOWS / "platform-acceptance-verify.yml"
LANES = {
    "macos-ios26-libraries": "macos-26",
    "macos-desktop-and-appkit": "macos-26",
    "macos-ios26-uikit-apps": "macos-26",
    "macos15-pre26-ios": "macos-15",
    "android-emulator-acceptance": "ubuntu-latest",
    "windows-webview-and-desktop": "windows-2025",
    "build006-api-and-inventory": "macos-26",
}
ACTION_NAMES = {
    "actions/checkout", "actions/setup-python", "actions/setup-java",
    "gradle/actions/wrapper-validation", "gradle/actions/setup-gradle",
    "android-actions/setup-android", "actions/upload-artifact",
}


class PlatformAcceptanceWorkflowTests(unittest.TestCase):
    def setUp(self):
        self.source = WORKFLOW.read_text(encoding="utf-8")

    def test_manual_dispatch_and_contents_read_are_the_only_trigger_and_scope(self):
        self.assertTrue(read_only_verification_workflow(self.source))
        self.assertEqual(["name", "on", "permissions", "concurrency", "env", "jobs"],
                         re.findall(r"(?m)^([\w-]+):", self.source))
        trigger = self.source.split("\non:\n", 1)[1].split("\npermissions:", 1)[0]
        self.assertEqual(
            "  workflow_dispatch:\n    inputs:\n      lane:\n"
            "        description: Platform acceptance lane to run\n"
            "        required: true\n        type: choice\n        options:\n"
            + "".join(f"          - {lane}\n" for lane in LANES),
            trigger.rstrip() + "\n",
        )
        self.assertEqual(["permissions:\n  contents: read"],
                         re.findall(r"(?m)^ *permissions:[^\n]*(?:\n  contents: read)?", self.source))
        self.assertEqual("  contents: read", self.source.split("\npermissions:\n", 1)[1].split("\n\n", 1)[0])
        self.assertIn("persist-credentials: false", self.source)

    def test_runner_map_and_helper_cover_each_dispatch_choice(self):
        mapping, = re.findall(r"runs-on: \$\{\{ fromJSON\('(\{[^'\n]+\})'\)\[inputs\.lane\] \}\}", self.source)
        self.assertEqual(LANES, json.loads(mapping))
        self.assertEqual(set(LANES), {*runner.IOS_LANES, *runner.DESKTOP_LANES, runner.ANDROID_LANE, runner.BUILD_LANE})

    def test_action_pins_match_existing_verification_workflows(self):
        references = workflow_action_references(self.source)
        existing = {
            action
            for name in ("build-native-libs.yml", "cross-browser-verify.yml")
            for action in workflow_action_references((WORKFLOWS / name).read_text(encoding="utf-8"))
        }
        self.assertEqual(len(ACTION_NAMES), len(references))
        self.assertEqual(ACTION_NAMES, {action.split("@")[0] for action in references})
        for action in references:
            with self.subTest(action=action):
                self.assertRegex(action, r"@[0-9a-f]{40}$")
                self.assertIn(action, existing)

    def test_shell_blocks_parse(self):
        blocks = re.findall(r"(?m)^        run: \|\n((?:^ {10}[^\n]*\n)+)", self.source)
        self.assertEqual(self.source.count("run: |\n"), len(blocks))
        self.assertGreater(len(blocks), 0)
        for block in blocks:
            result = subprocess.run(["bash", "-n"], input=textwrap.dedent(block), text=True, capture_output=True)
            self.assertEqual(0, result.returncode, result.stderr)

    def test_simulator_selection_requires_the_requested_runtime_family(self):
        runtime_prefix = "com.apple.CoreSimulator.SimRuntime.iOS-"
        device_type = "com.apple.CoreSimulator.SimDeviceType.iPhone-16"
        runtimes = []
        devices = {}
        for index, version in enumerate(("18.6", "26.5", "26.6")):
            runtime = runtime_prefix + version.replace(".", "-")
            runtimes.append(dict(identifier=runtime, name=f"iOS {version}", version=version, isAvailable=True))
            devices[runtime] = [dict(udid=f"{index:08d}-0000-0000-0000-000000000000", isAvailable=True,
                                     deviceTypeIdentifier=device_type)]
        for family, runtime in (("pre26", "18-6"), ("26.5", "26-5")):
            with self.subTest(family=family), patch.object(runner.subprocess, "check_output", side_effect=[
                json.dumps({"runtimes": runtimes}), json.dumps({"devices": devices}),
            ]), contextlib.redirect_stdout(io.StringIO()) as output:
                runner.select_template(family)
                self.assertEqual(f"{device_type} {runtime_prefix}{runtime}\n", output.getvalue())

    def test_uikit_launch_uses_the_exact_registered_camera_request(self):
        with patch.object(runner, "gradle", side_effect=(1, 0, 0)) as gradle:
            self.assertEqual(1, runner.ios_lane("macos-ios26-uikit-apps", "owned-udid"))
        ordinary, camera, camera_extra = [call.args for call in gradle.call_args_list]
        self.assertEqual(
            ("-PnativecmpkitSimulatorDevice=owned-udid", ":nativecmpkit-webview:iosSimulatorArm64ApplicationTest",
             ":nativecmpkit-share:iosSimulatorArm64ApplicationTest", ":nativecmpkit-ui:iosSimulatorArm64ApplicationTest"),
            ordinary,
        )
        self.assertIn("-PnativecmpkitSimulatorDevice=owned-udid", camera)
        self.assertIn("-PnativecmpkitCameraIosFocus=ios-camera-ownership-memory-callback", camera)
        self.assertIn(":nativecmpkit-camera-picker:iosSimulatorArm64ApplicationTest", camera)
        self.assertEqual(5, camera.count("--tests"))
        self.assertIn("-PnativecmpkitCameraApplication=true", camera_extra)
        self.assertIn(":nativecmpkit-camera-picker:iosSimulatorArm64ApplicationTest", camera_extra)


if __name__ == "__main__":
    unittest.main()
