#!/usr/bin/env python3
"""Focused lane selection/lifecycle controls, never native acceptance."""
import os
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import Mock, patch

sys.path.insert(0, str(Path(__file__).resolve().parent))
import run_platform_acceptance_lane as lane
import android_device_tests as device
import library_tests as lt
import webview_content_policy_fixture as content


class IosLaneTests(unittest.TestCase):
    def test_focused_lane_links_before_fixture_execution_and_requests_cookie_wire(self):
        events = []
        with patch.object(lane, "gradle", side_effect=lambda *args, **kw: events.append(("gradle", args)) or 0), \
                patch.object(lane, "execute", side_effect=lambda *args, **kw: events.append(("execute", args)) or 0):
            self.assertEqual(0, lane.ios_lane("macos-ios26-focused", "owned-simulator"))
        link = next(i for i, (_, args) in enumerate(events) if lane.task("webview", "linkApplicationDebugTestIosSimulatorArm64") in args)
        content_filter = lt.ui_application_focus_filter(lt.content_policy.IOS_FOCUS).split(",")[0]
        run = next(i for i, (_, args) in enumerate(events) if content_filter in args)
        self.assertLess(link, run)
        self.assertTrue(any("-PnativecmpkitCookieWireAcceptance=true" in args for _, args in events))
        self.assertTrue(any(lt.ui_application_focus_filter(lt.IOS_WEBVIEW_CROSS_ORIGIN_FOCUS) in args for _, args in events))

    def test_failed_link_does_not_launch_webview_fixtures(self):
        def gradle(*args, **kw):
            return 7 if lane.task("webview", "linkApplicationDebugTestIosSimulatorArm64") in args else 0
        with patch.object(lane, "gradle", side_effect=gradle), patch.object(lane, "execute", return_value=0) as execute:
            self.assertEqual(7, lane.ios_lane("macos-ios26-focused", "owned"))
        self.assertFalse(any("verify_cross_origin_authorization.py" in str(call.args) for call in execute.call_args_list))

    def test_uikit_population_excludes_all_other_runner_and_wire_classes(self):
        with patch.object(lane, "gradle", return_value=0) as gradle, \
                patch.object(lane, "execute", return_value=0) as execute:
            self.assertEqual(0, lane.ios_lane("macos-ios26-uikit-apps", "owned"))
        webview = [call.args for call in gradle.call_args_list if lane.task("webview", "iosSimulatorArm64ApplicationTest") in call.args]
        self.assertEqual(1, len(webview))
        joined = " ".join(webview[0])
        for excluded in ("CookieManagerMainThreadTest", "IosWebViewContentPolicyAcceptanceTest", "IosCrossOriginAuthorizationTest", "IosCookieWireAcceptanceTest"):
            self.assertNotIn(excluded, joined)
        for included in ("IosWebViewLifecycleAcceptanceTest", "IosWebViewRequestAcceptanceTest", "IosWebViewMediaCapturePermissionTest"):
            self.assertIn(included, joined)
        xcui_scenarios = [call.args[call.args.index("--scenario") + 1] for call in execute.call_args_list]
        self.assertEqual(["edge-swipes", "inline-media"], xcui_scenarios)

    def test_main_thread_cookies_run_only_in_standalone_library_runner(self):
        with patch.object(lane, "gradle", return_value=0) as gradle, \
                patch.object(lane, "execute", return_value=0) as execute:
            self.assertEqual(0, lane.ios_lane("macos-ios26-libraries", "owned"))
        self.assertEqual(2, gradle.call_count)
        self.assertIn(lane.task("webview", "iosSimulatorArm64Test"), gradle.call_args.args)
        self.assertIn("*CookieManagerMainThreadTest*", gradle.call_args.args)
        scenarios = [call.args[call.args.index("--scenario") + 1] for call in execute.call_args_list]
        self.assertEqual(
            ["calendar-full", "calendar-write", "calendar-denied", "calendar-undetermined", "location-sequence", "batch-resume"],
            scenarios,
        )

    def test_each_cross_origin_attempt_is_fresh_bound_and_env_is_not_mutated(self):
        inherited = {"PATH": "/owned"}
        fixtures = []
        try:
            for _ in range(2):
                fixture, env = lane.bind_ios_cross_origin_fixture(lane.ROOT,
                    bundle_id="io.github.apdelrahman1911.nativecmpkit.verification.ui.r" + "a" * 12 + ".t" + "b" * 32,
                    signed_hash="1" * 64, plist_hash="2" * 64, inherited=inherited)
                fixtures.append(fixture)
                self.assertTrue(fixture.receipt()["native_binding"]["launch_environment_process_local_only"])
                self.assertIn("SIMCTL_CHILD_NATIVECMPKIT_WEBVIEW_CONTENT_TOKEN", env)
                with self.assertRaises(content.FixtureRefusal):
                    fixture.launch_environment(inherited)
            self.assertNotEqual(fixtures[0].nonce_sha256, fixtures[1].nonce_sha256)
            self.assertEqual({"PATH": "/owned"}, inherited)
        finally:
            for fixture in fixtures:
                fixture.close()

    def test_failed_cross_origin_binding_closes_the_fixture(self):
        fixture = Mock()
        fixture.bind_application.side_effect = ValueError("missing installed app")
        with patch.object(content, "OwnedContentPolicyFixture", return_value=fixture), self.assertRaises(ValueError):
            lane.bind_ios_cross_origin_fixture(lane.ROOT, bundle_id="bad", signed_hash="bad", plist_hash="bad", inherited={})
        fixture.close.assert_called_once()
        fixture.launch_environment.assert_not_called()

    def test_cookie_binding_preserves_parent_environment_and_rejects_conflicts(self):
        fixture = Mock()
        fixture.launch_environment.return_value = {"NATIVECMPKIT_COOKIE_WIRE_TOKEN": "owned"}
        inherited = {"PATH": "/owned"}
        env = lane.bind_ios_cookie_fixture(fixture, app=Path("owned.app"), bundle_id="owned", simulator_id="owned", inherited=inherited)
        self.assertEqual({"PATH": "/owned"}, inherited)
        self.assertEqual("owned", env["SIMCTL_CHILD_NATIVECMPKIT_COOKIE_WIRE_TOKEN"])
        fixture.bind_native.assert_called_once_with(platform="ios", binary=Path("owned.app/NativeCmpkitLibraryTests"),
            plist=Path("owned.app/Info.plist"), bundle_id="owned", simulator_id="owned")
        with self.assertRaises(ValueError):
            lane.bind_ios_cookie_fixture(fixture, app=Path("owned.app"), bundle_id="owned", simulator_id="owned",
                inherited={"SIMCTL_CHILD_NATIVECMPKIT_COOKIE_WIRE_TOKEN": "foreign"})

    def test_new_finite_ios_populations_are_valid_source_plans(self):
        for focus in (lt.IOS_WEBVIEW_UIKIT_FOCUS, lt.IOS_WEBVIEW_CROSS_ORIGIN_FOCUS, lt.IOS_WEBVIEW_COOKIE_WIRE_FOCUS):
            with self.subTest(focus=focus):
                plan = lt.plan(lane.ROOT, "ios", only_modules=("nativecmpkit-webview",), focus=focus)
                self.assertTrue(lt.validate_test_focus(plan))


class AndroidLaneTests(unittest.TestCase):
    def test_api35_waits_before_every_focus_and_includes_permission_and_photo_cases(self):
        with patch.object(device, "wait_for_owned_ports_release", return_value=True) as wait, \
                patch.object(lane, "execute", return_value=0) as execute, \
                patch.object(lane, "retain_android_reports", return_value=0), patch.object(lane, "gradle", return_value=0):
            self.assertEqual(0, lane.android_lane(35))
        self.assertEqual(12, wait.call_count)
        focuses = [call.args[call.args.index("--focus") + 1] for call in execute.call_args_list]
        self.assertEqual(12, len(set(focuses)))
        for focus in ("android-camera-callback-substitution", "android-cross-origin-authorization", "android-permission-location-api35", "android-media-selection", lt.ANDROID_PHOTO_LIMIT_FOCUS):
            self.assertIn(focus, focuses)

    def test_api35_port_timeout_stops_without_starting_the_next_emulator(self):
        with patch.object(device, "wait_for_owned_ports_release", return_value=False), \
                patch.object(lane, "execute") as execute, patch.object(lane, "gradle") as gradle:
            self.assertEqual(1, lane.android_lane(35))
        execute.assert_not_called()
        gradle.assert_not_called()

    def test_api34_has_photo_and_permission_plan_instrumentation(self):
        with patch.dict(os.environ, {"ANDROID_SERIAL": "emulator-owned"}), \
                patch.object(lane, "gradle", return_value=0) as gradle, patch.object(lane, "retain_android_reports", return_value=0):
            self.assertEqual(0, lane.android_lane(34))
        commands = " ".join(str(call.args) for call in gradle.call_args_list)
        self.assertIn("AndroidPhotoSelectionLimitDeviceTest", commands)
        self.assertIn("AndroidPermissionPlanDeviceTest", commands)
        self.assertIn(":nativecmpkit-permissions:nativecmpkit-permissions-core:connectedAndroidDeviceTest", commands)


if __name__ == "__main__":
    unittest.main()
