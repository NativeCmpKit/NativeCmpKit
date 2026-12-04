#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Offline source checks for the platform acceptance workflow."""
import contextlib
import io
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import textwrap
import unittest
from unittest.mock import call, patch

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
    "macos-ios26-focused": "macos-26",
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

    def test_ios26_library_lane_excludes_uikit_application_suites(self):
        with patch.object(runner, "gradle", return_value=0) as gradle:
            self.assertEqual(0, runner.ios_lane("macos-ios26-libraries", "owned-udid"))
        gradle.assert_called_once()
        option, *tasks = gradle.call_args.args
        self.assertEqual("-PnativecmpkitSimulatorDevice=owned-udid", option)
        self.assertIn(":nativecmpkit-permissions:nativecmpkit-permissions-location:iosSimulatorArm64Test", tasks)
        self.assertIn(":nativecmpkit-permissions:nativecmpkit-permissions-background-location:iosSimulatorArm64Test", tasks)
        for module in ("share", "camera-picker", "webview", "file-picker"):
            self.assertNotIn(f":nativecmpkit-{module}:iosSimulatorArm64Test", tasks)

    def test_ios26_focused_lane_runs_every_target_even_if_an_earlier_target_fails(self):
        option = "-PnativecmpkitSimulatorDevice=owned-udid"
        expected_gradle = [
            (option, ":nativecmpkit-ui:iosSimulatorArm64ApplicationTest"),
            (option, ":nativecmpkit-webview:iosSimulatorArm64Test", "--tests", "*CookieManagerMainThreadTest*"),
            (":nativecmpkit-share:desktopTest", "--tests",
             "io.github.apdelrahman1911.nativecmpkit.share.MacOsShareCoroutineLifecycleTest."
             "realNativeTimeoutReportsOnceWithoutFallbackAndAllowsFreshRequestAfterMainCleanup"),
        ]
        for g_statuses, e_statuses, want in (
            ((0, 0, 0), (0, 0), 0),
            ((1, 2, 3), (4, 5), 1),
            ((0, 2, 3), (4, 5), 4),
            ((0, 0, 3), (0, 0), 3),
        ):
            with self.subTest(g_statuses=g_statuses, e_statuses=e_statuses), \
                    patch.object(runner, "gradle", side_effect=g_statuses) as gradle, \
                    patch.object(runner, "execute", side_effect=e_statuses) as execute:
                self.assertEqual(want, runner.ios_lane("macos-ios26-focused", "owned-udid"))
                self.assertEqual(expected_gradle, [c.args for c in gradle.call_args_list])
                self.assertEqual("true", gradle.call_args_list[-1].kwargs["env"]["NATIVECMPKIT_NATIVE_UI_TESTS"])
                self.assertEqual(2, execute.call_count)
                self.assertIn("ios-native-image-memory", execute.call_args_list[0].args)
                self.assertIn("picker-ios-native-ownership", execute.call_args_list[1].args)

    def test_uikit_launch_uses_the_exact_registered_camera_request(self):
        with patch.object(runner, "gradle", side_effect=(1, 0, 0)) as gradle:
            self.assertEqual(1, runner.ios_lane("macos-ios26-uikit-apps", "owned-udid"))
        ordinary, camera, camera_extra = [call.args for call in gradle.call_args_list]
        self.assertEqual(
            ("-PnativecmpkitSimulatorDevice=owned-udid", ":nativecmpkit-webview:iosSimulatorArm64ApplicationTest",
             ":nativecmpkit-share:iosSimulatorArm64ApplicationTest", ":nativecmpkit-ui:iosSimulatorArm64ApplicationTest",
             ":nativecmpkit-file-picker:iosSimulatorArm64ApplicationTest"),
            ordinary,
        )
        self.assertIn("-PnativecmpkitSimulatorDevice=owned-udid", camera)
        self.assertIn("-PnativecmpkitCameraIosFocus=ios-camera-ownership-memory-callback", camera)
        self.assertIn(":nativecmpkit-camera-picker:iosSimulatorArm64ApplicationTest", camera)
        self.assertEqual(5, camera.count("--tests"))
        self.assertIn("-PnativecmpkitCameraApplication=true", camera_extra)
        self.assertIn(":nativecmpkit-camera-picker:iosSimulatorArm64ApplicationTest", camera_extra)

    def test_desktop_lanes_select_standalone_cookie_classes_and_share_toolchain_environment(self):
        cookie_classes = [
            "DesktopCookieManagerTest", "DesktopCookieRequestParityTest",
            "DesktopCookieExpiryParityTest", "DesktopCookieLoopbackParityTest",
            "JavaFxCookieIntegrationTest",
        ]
        host_env = {"PATH": "/tools", "CARGO_HOME": "/rust"}
        for lane in runner.DESKTOP_LANES:
            macos = lane == "macos-desktop-and-appkit"
            with self.subTest(lane=lane), patch.dict(os.environ, host_env, clear=True), \
                    patch.object(runner, "gradle", return_value=0) as gradle, \
                    patch.object(runner, "execute", return_value=0) as execute, \
                    patch.object(runner.subprocess, "check_output", return_value="/selected-xcode\n") as selected:
                self.assertEqual(0, runner.desktop_lane(lane))
                self.assertEqual(host_env, os.environ)

            args, kwargs = gradle.call_args
            selectors = ["*StartupTest", *cookie_classes, *(["*State*", "*Content*"] if macos else [])]
            self.assertEqual((":nativecmpkit-file-picker:desktopTest", ":nativecmpkit-share:desktopTest",
                              ":nativecmpkit-webview:desktopTest"), args[:3])
            self.assertEqual(tuple(runner.test_options(selectors)), args[3:])
            env = kwargs["env"]
            self.assertEqual([str(Path("/rust/bin")), "/tools"], env["PATH"].split(os.pathsep))
            self.assertTrue(all(call.kwargs["env"] == env for call in execute.call_args_list))
            self.assertEqual(("cargo", "test", "--locked"), execute.call_args_list[-2].args)
            self.assertEqual(
                ("cargo", "test", "--locked", *(("--test", "appkit_stress_post_task65") if macos else ())),
                execute.call_args.args,
            )
            if macos:
                selected.assert_called_once()
                self.assertEqual("/selected-xcode", env["DEVELOPER_DIR"])
                self.assertEqual("true", env["NATIVECMPKIT_NATIVE_UI_TESTS"])
                self.assertEqual(("xcrun", "--sdk", "macosx", "--find", "clang"), execute.call_args_list[0].args)
                self.assertEqual(("cc", "--version"), execute.call_args_list[1].args)
                self.assertEqual(("rustc", "--version"), execute.call_args_list[2].args[-2:])
                link = execute.call_args_list[3].args
                self.assertEqual(execute.call_args_list[2].args[:-1], link[:4])
                self.assertEqual("--crate-type=cdylib", link[4])
                self.assertEqual(".dylib", link[-1].suffix)
            else:
                selected.assert_not_called()
                self.assertNotIn("DEVELOPER_DIR", env)
                self.assertEqual(2, execute.call_count)


if __name__ == "__main__":
    unittest.main()
