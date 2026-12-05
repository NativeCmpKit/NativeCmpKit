#!/usr/bin/env python3
"""Owned simulator application transport for KGP's *actual* native test parser.

Never generates JUnit, selects a foreign device/app, uploads a package, accepts
arbitrarily filtered/zero suites, or infers success from simctl launch acceptance. The app
bundle is a local disposable library-test host, not a sample or distributable.
Only finite, source-reviewed application profiles may filter this task;
full profiles retain their original mandatory suites. Python adversarial fixtures
are tooling evidence, not Apple runtime verification.
"""
from __future__ import annotations

import argparse
from collections import Counter
import ctypes
import hashlib
import json
import os
from pathlib import Path
import platform
import plistlib
import re
import selectors
import shutil
import signal
import stat
import struct
import subprocess
import sys
import tempfile
import time
import uuid

import apple_crash_diagnostics as crashes
import library_tests as lt
import runtime_context as runtime
import simulator_appearance

TASK = ":nativecmpkit-ui:iosSimulatorArm64ApplicationTest"
HOST_SOURCE = "nativecmpkit-ui/src/iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/internal/NativeUiApplicationHost.kt"
HOST_TEST = "nativecmpkit-ui/src/iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/internal/NativeUiApplicationHostTest.kt"
EXPECTED_BINARY_DIRECTORY = "nativecmpkit-ui/build/bin/iosSimulatorArm64/applicationDebugTest"
APPLICATION_HOSTS = {
    "nativecmpkit-ui": {"task": TASK, "binary_directory": EXPECTED_BINARY_DIRECTORY,
                "receipt_subdirectory": "native-ui-application"},
    "nativecmpkit-file-picker": {"task": ":nativecmpkit-file-picker:" + lt.IOS_APPLICATION_TASK,
                         "binary_directory": "nativecmpkit-file-picker/build/bin/iosSimulatorArm64/applicationDebugTest",
                         "receipt_subdirectory": "native-picker-application"},
    "nativecmpkit-webview": {"task": ":nativecmpkit-webview:" + lt.IOS_APPLICATION_TASK,
                     "binary_directory": "nativecmpkit-webview/build/bin/iosSimulatorArm64/applicationDebugTest",
                     "receipt_subdirectory": "native-webview-application"},
    "nativecmpkit-share": {"task": ":nativecmpkit-share:" + lt.IOS_APPLICATION_TASK,
                   "binary_directory": "nativecmpkit-share/build/bin/iosSimulatorArm64/applicationDebugTest",
                   "receipt_subdirectory": "native-share-application"},
}
APPLICATION_HOSTS["nativecmpkit-camera-picker"] = {
    "task": ":nativecmpkit-camera-picker:" + lt.IOS_APPLICATION_TASK,
    "binary_directory": "nativecmpkit-camera-picker/build/bin/iosSimulatorArm64/applicationDebugTest",
    "receipt_subdirectory": "native-camera-application",
}
APP_EXECUTABLE = "NativeCmpkitLibraryTests"
MAX_BINARY_BYTES = 1024 * 1024**2
MAX_STREAM_BYTES = 16 * 1024**2
MAX_LINE_BYTES = 512 * 1024
APP_TIMEOUT_SECONDS = 1920
SLIDER_TIMEOUT_SECONDS = 300

FULL_UI_DROPDOWN_METHODS = (
    "outsideTapCanReopenImmediatelyWithoutADuplicateDismissal",
    "selectingAfterOutsideDismissalAndRapidReopenDeliversCallbacksInOrder",
    "nativeItemCallbackCanSetExpandedFalseWithoutDuplicateDismissal",
)


def full_ui_scene_information() -> dict:
    return {"UIApplicationSceneManifest": {
        "UIApplicationSupportsMultipleScenes": False,
        "UISceneConfigurations": {"UIWindowSceneSessionRoleApplication": [{
            "UISceneConfigurationName": "NativeCmpKitFullUI",
            "UISceneClassName": "UIWindowScene",
            "UISceneDelegateClassName": "NativeCmpKitFullUiSceneDelegate",
        }]},
    }}


def full_ui_input_driver(root, device, bundle_id, token, execute, signed_hash, plist_hash):
    """Reuse the owned XCTest transport with only three reviewed dropdown tap cases."""
    import native_ui_input
    driver = native_ui_input.InputDriver(root, device, bundle_id, token, execute, signed_hash, plist_hash)
    driver.methods = FULL_UI_DROPDOWN_METHODS
    driver.receipt["focus"] = "full-ui-dropdown-input"
    driver.receipt["required_methods"] = list(FULL_UI_DROPDOWN_METHODS)
    return driver


def validate_full_ui_input_receipt(receipt, root, **identity) -> bool:
    import native_ui_input
    if (type(receipt) is not dict or receipt.get("focus") != "full-ui-dropdown-input" or
            receipt.get("required_methods") != list(FULL_UI_DROPDOWN_METHODS)):
        return False
    # Same public tap protocol and custody validator as the modal runner. The
    # archived receipt keeps its distinct full-profile scope and exact methods.
    return native_ui_input.validate_receipt(
        {**receipt, "focus": native_ui_input.FOCUS}, root, FULL_UI_DROPDOWN_METHODS, **identity)


def application_timeout_seconds(focus: str | None) -> int:
    if focus is not None and focus not in lt.UI_APPLICATION_FOCUS_SPECS:
        raise ValueError("Unknown finite application focus")
    if focus in lt.ui_related.SPLIT_FOCUSES:
        return lt.ui_related.timeout_accounting(focus)["transport_timeout_seconds"]
    if focus == lt.ui_related.PRE26_RECOVERY_FOCUSES[0] or focus in lt.ui_related.PRE26_PENDING_FOCUSES:
        return 600
    if focus in {lt.IOS_IMAGE_MEMORY_FOCUS, *lt.IOS_IMAGE_DARWIN_FOCUSES}:
        return 360
    if focus == lt.content_policy.IOS_RESTORE_FOCUS:
        return 600
    if focus == lt.IOS_POPOVER_ROTATION_FOCUS:
        # One short geometry case. Keep compilation outside this transport budget.
        return 360
    return (SLIDER_TIMEOUT_SECONDS if focus in (
        lt.IOS_SLIDER_LIFECYCLE_FOCUS, lt.IOS_SLIDER_REMAINING_FOCUS, lt.IOS_SLIDER_STRUCTURE_FOCUS,
        lt.IOS_VECTOR_THEME_FOCUS,
        lt.IOS_VECTOR_RENDERING_FOCUS, lt.IOS_SYSTEM_APPEARANCE_FOCUS,
        lt.IOS_SLIDER_TAP_FOCUS, lt.IOS_SLIDER_PAIR_STRUCTURE_FOCUS,
    ) else APP_TIMEOUT_SECONDS)


SLIDER_STRUCTURAL_CASES = {
    "Liquid": (lt.IOS_SLIDER_LIFECYCLE_CLASS, lt.IOS_SLIDER_LIFECYCLE_METHODS[2]),
    "Cupertino": (lt.IOS_SLIDER_LIFECYCLE_CLASS, lt.IOS_SLIDER_LIFECYCLE_METHODS[3]),
}
SLIDER_STRUCTURAL_STEPS = (
    ((0, "before-content"), (0, "content-installed")) +
    tuple((axis, phase) for axis in range(1, 7) for phase in (
        "before-reset", "reset", "before-drag", "dragged", "before-replace", "replaced",
        "stale-released", "cancellation-verified", "fresh-reset", "fresh-input-verified"))
)
SYSTEM_APPEARANCE_CASE = (lt.IOS_VECTOR_THEME_CLASS, lt.IOS_VECTOR_THEME_METHODS[-1])
WK_RESTORE_CASE = (
    lt.content_policy.spec(lt.content_policy.IOS_RESTORE_FOCUS)["classname"],
    lt.content_policy.spec(lt.content_policy.IOS_RESTORE_FOCUS)["methods"][0],
)
WK_RESTORE_PREFIX = "NATIVECMPKIT_WK_RESTORE_PROGRESS "
WK_RESTORE_STEPS = tuple(
    f"{row}-{step}" for row in ("url", "html", "navigator", "redirect", "null")
    for step in ("prepare", "initial-mounted", "initial-check", "initial-verified", "initial-saved", "initial-unmounted",
                 "saved-state-decoded", "remount-mounted", "remount-document-verified", "remount-verified", "remount-unmounted")
)
SLIDER_TAP_CASES = {
    "Liquid": (lt.IOS_SLIDER_LIFECYCLE_CLASS, lt.IOS_SLIDER_LIFECYCLE_METHODS[4]),
    "Cupertino": (lt.IOS_SLIDER_LIFECYCLE_CLASS, lt.IOS_SLIDER_LIFECYCLE_METHODS[5]),
}
SLIDER_TAP_STEPS = (
    "before-content", "content-installed", "before-tap", "tapped", "before-drag", "dragged",
    "first-input-verified", "before-opposite-taps", "opposite-taps", "successful-input-verified",
    "before-writer-clock", "writer-clock-advanced", "writer-cleared", "before-cancelled-drag",
    "cancelled-injector", "scene-cancelled", "cancellation-idle", "cancellation-verified",
    "before-cancelled-writer-clock", "cancelled-writer-clock-advanced", "cancelled-writer-cleared",
    "before-semantic", "semantic", "complete",
)
SLIDER_OBSERVER_STRUCTURAL_STEPS = tuple(
    (axis, phase) for axis in range(1, 7) for phase in ("drag-wait", "cancel-wait"))
SLIDER_OBSERVER_TAP_STEPS = ((0, "cancel-wait"),)
SYSTEM_APPEARANCE_STEPS = tuple(
    (phase, step, style) for step, style in simulator_appearance.REQUESTS for phase in ("request", "verified"))
TEST_ARGUMENTS = {"--ktest_logger=TEAMCITY", "--ktest_no_exit_code"}
DATE_BOUNDS_ARGUMENT = "--ktest_gradle_filter=" + lt.UI_DATE_BOUNDS_CLASS
DATE_REPLACEMENT_ARGUMENT = "--ktest_gradle_filter=" + lt.UI_DATE_REPLACEMENT_CLASS
APPLICATION_FOCUS_ARGUMENTS = {
    focus: "--ktest_gradle_filter=" + lt.ui_application_focus_filter(focus)
    for focus in lt.UI_APPLICATION_FOCUS_SPECS
}
PICKER_PROVIDER_C3_CASE = (lt.IOS_PICKER_PROVIDER_CANCELLATION_CLASS,
                           lt.IOS_PICKER_PROVIDER_CANCELLATION_METHODS[0])
PICKER_PROVIDER_C3_MAIN_RETURNED = "NATIVECMPKIT_UIKIT_MAIN_RETURNED"
IMAGE_LIFETIME_CASE = ("io.github.apdelrahman1911.nativecmpkit.ui.utils.UIImageConversionTest",
                       "returnedImageOwnsItsPixelsAfterTemporaryArraysAndContextsAreCollected")
COMPACT_APPEARANCE_CASE = (lt.UI_DATE_REPLACEMENT_CLASS, lt.UI_DATE_REPLACEMENT_METHODS[1])
COMPACT_APPEARANCE_PHASES = (
    "created", "configured-before-attachment", "attached-laid-out",
    "colors-reapplied-after-attachment", "after-size-to-fit", "after-enabled-change",
    "after-theme-change", "detached",
)
IMAGE_LIFETIME_STEPS = (
    (("retained-ready", None),) +
    tuple((phase, iteration) for iteration in range(1, 21) for phase in ("before-conversion", "before-gc", "after-gc")) +
    (("before-verify", None), ("verified", None))
)
IMAGE_PROFILE_CASE = (lt.IOS_IMAGE_MEMORY_CLASS, lt.IOS_IMAGE_MEMORY_METHODS[-1])
PICKER_HOST_CASE = ("io.github.apdelrahman1911.nativecmpkit.picker.internal.NativePickerApplicationHostTest",
                    "repeatedRealComposeRootsRecomposeDisposeAndRestoreTheirOwner")
PICKER_HOST_STEPS = tuple((phase, iteration, main_thread) for iteration in (1, 2) for phase, main_thread in (
    ("before-host", False), ("content-installed", False), ("initial-composed", True),
    ("recomposed", True), ("restored", True)))
# Exact source-defined validation messages -> finite diagnostic IDs. Never archive str(error)
# itself: malformed frames can contain private data. An unknown error stays unclassified/red.
WORKER_LIFECYCLE_STEPS = (
    ("runner-returned", False), ("runner-result-consumed", True),
    ("termination-requested", True), ("termination-result-consumed", True),
    ("main-leases-releasing", True), ("main-leases-released", True),
)
TRANSPORT_FAILURE_REASONS = {
    "Owned UIKit application timed out": "console-timeout",
    "Malformed native TeamCity frame; do not fabricate replacement XML": "malformed-teamcity-frame",
    "Duplicate TeamCity attribute": "duplicate-teamcity-attribute",
    "Unknown TeamCity escape": "unknown-teamcity-escape",
    "Native application output exceeds bounded transport": "protocol-byte-limit",
    "Native transport already failed at startup": "already-failed-startup",
    "Native transport already failed its owned lifecycle": "already-failed-lifecycle",
    "Native application reported an error, timeout or unknown lifecycle marker": "unknown-lifecycle-marker",
    "Owned UIKit application reported a native lifecycle failure": "native-lifecycle-failure",
    "Unexpected native runner/worker completion contract": "invalid-worker-completion",
    "Invalid owned Worker lifecycle observation": "invalid-worker-lifecycle-observation",
    "Incomplete owned Worker lifecycle observation": "incomplete-worker-lifecycle-observation",
    "Native test frame outside the owned UIKit application lifecycle": "frame-outside-active-lifecycle",
    "Unexpected nested/active native suite": "overlapping-suite",
    "Unbalanced native suite completion": "unbalanced-suite",
    "Native testcase has no suite or overlaps another case": "overlapping-case",
    "Duplicate/unbounded native testcase": "duplicate-or-unbounded-case",
    "Native result has no matching started testcase": "unmatched-result",
    "Duplicate native testcase failure": "duplicate-case-failure",
    "Unreviewed native test protocol record": "unreviewed-protocol-record",
    "Nonzero or invalid console process exit": "nonzero-console-exit",
    "Failed native startup or lifecycle": "failed-native-lifecycle",
    "Missing native application activation": "missing-activation",
    "Missing native Worker/application completion": "missing-worker-completion",
    "Native suite or testcase is still open": "unfinished-native-case",
    "Zero/incomplete native test execution is not successful transport": "zero-or-incomplete-native-execution",
    "Unbounded incomplete native protocol line": "incomplete-line-byte-limit",
    "Missing/duplicate/reordered/foreign Camera native Photos readback": "camera-photos-readback-identity",
    "Actual native Photos status refuses the controlled fallback setup": "camera-photos-status-refused",
    "Unknown or failing Camera application lifecycle/readback marker": "camera-photos-unknown-marker",
    "Camera native status PID differs from actual source-bound simctl launch PID": "camera-photos-pid-mismatch",
    "Camera requires one actual Authorized Main readback from the exact launched app PID": "camera-photos-readback-missing",
}

PRE26_CUSTOMIZATION_CASE = (
    "io.github.apdelrahman1911.nativecmpkit.ui.controls.AdaptiveControlCustomizationMatrixTest",
    "pre26CustomColorsContentAndInteractionsSurviveDarkAndLargeText",
)
PRE26_CUSTOMIZATION_PREFIX = "NATIVECMPKIT_ADAPTIVE_CUSTOM_PHASE branch=pre26 dark=false fontScale=1.0 phase="
PRE26_CUSTOMIZATION_PHASES = (
    "compose-enter", "compose-body-entered", "set-content-enter", "set-content-returned",
    "enabled-captures-enter", "enabled-button-snapshot-returned", "enabled-button-pixel-map-returned",
    "enabled-button-pixels-verified", "enabled-button-capture-complete", "enabled-icon-capture-complete",
    "enabled-slider-capture-complete", "enabled-thumb-color-verified", "enabled-thumb-snapshot-returned",
    "enabled-thumb-pixel-map-returned", "enabled-thumb-pixels-verified", "enabled-captures-returned",
    "paired-taps-enter", "paired-taps-returned",
    "slider-drag-enter", "slider-drag-returned", "disabled-captures-enter", "disabled-captures-returned",
    "disabled-input-enter", "disabled-input-returned", "compose-returned",
)
PRE26_MISSING_THUMB_PIXELS = "enabled-thumb-pixels-missing"
PRE26_NEGATIVE_STEPS_CASE = (
    "io.github.apdelrahman1911.nativecmpkit.ui.slider.AdaptiveSliderNativeMatrixTest",
    "pre26PublicNegativeStepsAreRejected",
)
PRE26_NEGATIVE_STEPS_PREFIX = "NATIVECMPKIT_ADAPTIVE_NEGATIVE_STEPS_PHASE "
PRE26_NEGATIVE_STEPS_LEGACY = (
    "compose-enter", "main-throw-control-verified", "composition-throw-control-start",
    "composition-throw-control-entered", "composition-throw-control-verified",
    "set-content-enter", "adaptive-slider-enter",
)
PRE26_NEGATIVE_STEPS_CONTROLLED = ("compose-enter", "compose-content-enter", "adaptive-slider-enter")
PRE26_NEGATIVE_STEPS_ROUTES = (
    (*PRE26_NEGATIVE_STEPS_LEGACY, "set-content-returned", "public-validation-verified"),
    (*PRE26_NEGATIVE_STEPS_LEGACY, "public-validation-verified"),
    (*PRE26_NEGATIVE_STEPS_CONTROLLED, "validation-caught", "public-validation-verified", "composition-disposed"),
    (*PRE26_NEGATIVE_STEPS_CONTROLLED, "compose-content-returned", "composition-disposed"),
)
PRE26_NEGATIVE_STEPS_PHASES = tuple(dict.fromkeys(phase for route in PRE26_NEGATIVE_STEPS_ROUTES for phase in route))
PRE26_TOOLBAR_CASE = (
    "io.github.apdelrahman1911.nativecmpkit.ui.toolbar.AdaptiveToolbarFallbackNativeTest",
    "pre26EmptyAndPopulatedItemsRenderMaterialSlotsAndCallerPlacement",
)
PRE26_TOOLBAR_PREFIX = "NATIVECMPKIT_ADAPTIVE_TOOLBAR_PHASE "
PRE26_TOOLBAR_PHASES = ("compose-enter", "set-content-enter", "set-content-returned", "first-idle", "first-width-verified")
PRE26_STALL_CASES = (PRE26_CUSTOMIZATION_CASE, PRE26_NEGATIVE_STEPS_CASE, PRE26_TOOLBAR_CASE)
CAMERA_DISPOSAL_CASE = (lt.camera_ios.CLASS, lt.camera_ios.DISPOSAL_METHOD)
# The Camera Photos protocol reserves NATIVECMPKIT_CAMERA_ for privacy and lifecycle markers.
CAMERA_DISPOSAL_PREFIX = "NATIVECMPKIT_OBSERVED_CAMERA_DISPOSAL_PHASE "
CAMERA_DISPOSAL_PHASES = (
    "entered", "foreign-presented",
    *(f"{variant}-{phase}" for variant in ("presenting", "presented") for phase in (
        "launch-enter", "launch-returned", "phase-observed", "removal-requested",
        "removal-verified", "teardown-observed", "late-input-verified",
    )),
    "foreign-cleanup-complete",
)
IPAD_ROTATION_CASE = (lt.IOS_POPOVER_GEOMETRY_CLASS, lt.IOS_POPOVER_GEOMETRY_METHODS[1])
IPAD_ROTATION_PREFIX = "NATIVECMPKIT_IPAD_ROTATION_PHASE "
IPAD_ROTATION_OWNED_PROCESS_PREFIX = "NATIVECMPKIT_IPAD_ROTATION_OWNED_PROCESS "
IPAD_ROTATION_PHASES = (
    "set-content", "scene-identity", "portrait-request", "portrait-request-returned",
    "present-in-portrait", "initial-anchor", "landscape-request", "landscape-request-returned",
    "landscape-readback-entered", "landscape-readback-returned",
    "landscape-anchor", "fallback-set", "return-portrait-request", "return-portrait-request-returned",
    "fallback-anchor", "cleanup", "cleanup-returned",
)
DEFAULT_ACTION_SHEET_CASE = (lt.IOS_ALERT_LIFECYCLE_GROUP["classname"], lt.IOS_DEFAULT_ACTION_SHEET_METHOD)
DEFAULT_ACTION_SHEET_PREFIX = "NATIVECMPKIT_DEFAULT_ACTION_SHEET_PHASE "
DEFAULT_ACTION_SHEET_PHASES = (
    "set-content", "present", "await-sheet", "style", "compact-size", "activate-cancel", "cancel-delivered",
    "await-dismissal", "callback-counts",
)
IPAD_ROTATION_STACK_MARKERS = {
    "main-dispatch": (b"dispatch_sync", b"__DISPATCH_WAIT_FOR_QUEUE__"),
    "rotation-fixture": (b"NativePopoverGeometryTest",),
    "scene-geometry": (b"requestGeometryUpdate", b"UIWindowSceneGeometry"),
    "popover-reposition": (b"willRepositionPopover", b"UIPopoverPresentationController"),
    "popover-anchor-update": (b"AlertDialogManager.applyPopoverAnchor", b"AlertDialogManager.refreshPopoverAnchor"),
    "layout": (b"layoutSubviews", b"layoutIfNeeded"),
    "native-mutex": (b"__psynch_mutexwait", b"os_unfair_lock_lock_slow"),
}
PRE26_OWNED_PROCESS_PREFIX = "NATIVECMPKIT_PRE26_OWNED_PROCESS "
PRE26_STACK_MARKERS = {
    "kotlin-throw": (b"ThrowException", b"_Unwind_RaiseException", b"__cxa_throw"),
    "kotlin-symbolicate": (b"getStackTraceStrings", b"Kotlin_getSourceInfo", b"GetStackTraceStrings"),
    "kotlin-test-assertion": (b"assertFailsWith", b"assertTrue", b"DefaultAsserter"),
    "compose-initial-content": (b"composeInitial", b"setContent"),
    "adaptive-slider": (b".AdaptiveSlider",),
    "cupertino-slider": (b".CupertinoSlider",),
    "uikit-device-version": (b"-[UIDevice systemVersion]", b"isIOSVersionAtLeast"),
    "compose-idle": (b"waitForIdle", b"runUntilIdle", b"FrameRecomposer"),
    "compose-thumb-pixels": (b"assertThumbGlyph", b"PixelMap", b"readPixels"),
    "main-dispatch": (b"dispatch_sync", b"__DISPATCH_WAIT_FOR_QUEUE__"),
    "native-mutex": (b"__psynch_mutexwait", b"os_unfair_lock_lock_slow"),
}


def macho_simulator_identity(path: Path) -> dict:
    """Read the linked executable's real header/load commands, not its filename."""
    stat = path.stat()
    if not path.is_file() or path.is_symlink() or stat.st_nlink != 1 or not 32 <= stat.st_size <= MAX_BINARY_BYTES:
        raise ValueError("Expected a bounded regular unshared test executable")
    with path.open("rb") as handle:
        header = handle.read(32)
        magic, cpu, subtype, kind, count, size, flags, reserved = struct.unpack("<8I", header)
        if magic != 0xFEEDFACF or cpu != 0x0100000C or kind != 2:
            raise ValueError("UIKit host requires an Arm64 Mach-O executable, not a KLIB/framework/device/fat binary")
        if count > 4096 or size > 1024**2 or size > stat.st_size - 32:
            raise ValueError("Unbounded or truncated Mach-O load-command table")
        commands = handle.read(size)
    offset = 0
    builds = []
    executable_uuids = []
    for _ in range(count):
        if offset + 8 > len(commands):
            raise ValueError("Truncated Mach-O load command")
        command, length = struct.unpack_from("<2I", commands, offset)
        if length < 8 or length % 8 or offset + length > len(commands):
            raise ValueError("Invalid Mach-O load-command length")
        if command == 0x32:  # LC_BUILD_VERSION, current Kotlin/Native/Xcode model.
            if length < 24:
                raise ValueError("Truncated Apple build-version command")
            apple_platform, minimum, sdk, tools = struct.unpack_from("<4I", commands, offset + 8)
            if length != 24 + tools * 8:
                raise ValueError("Invalid build-version tool table")
            def version(value):
                return f"{value >> 16}.{(value >> 8) & 255}.{value & 255}"
            builds.append({"platform": apple_platform, "minimum_os": version(minimum), "sdk": version(sdk)})
        if command == 0x1B:  # LC_UUID: real linked slice identity for crash correlation.
            if length != 24:
                raise ValueError("Invalid Mach-O UUID command")
            identifier = uuid.UUID(bytes=commands[offset + 8:offset + 24])
            if identifier.int == 0 or executable_uuids:
                raise ValueError("Zero or ambiguous Mach-O executable UUID")
            executable_uuids.append(str(identifier))
        offset += length
    if offset != len(commands) or len(builds) != 1 or builds[0]["platform"] != 7:
        raise ValueError("Expected exactly one explicit iOS-simulator build version")
    after = path.stat()
    if (stat.st_dev, stat.st_ino, stat.st_size, stat.st_mtime_ns) != (after.st_dev, after.st_ino, after.st_size, after.st_mtime_ns):
        raise ValueError("Executable changed during Mach-O inspection")
    return {"architecture": "arm64", "file_type": "executable", **builds[0],
            "executable_uuid": executable_uuids[0] if executable_uuids else None}


def app_information(bundle_id: str, minimum_os: str, *, local_webview_requests: bool = False) -> dict:
    if not re.fullmatch(r"io\.github\.apdelrahman1911\.nativecmpkit\.verification\.ui\.r[0-9a-f]{12}\.t[0-9a-f]{32}", bundle_id):
        raise ValueError("Expected a fresh source-bound owned verification bundle identifier")
    if not re.fullmatch(r"[0-9]+(?:\.[0-9]+){2}", minimum_os):
        raise ValueError("Minimum OS must come from the linked Mach-O")
    if type(local_webview_requests) is not bool:
        raise ValueError("The test-only local-networking mode must be an exact derived boolean")
    information = {"CFBundleIdentifier": bundle_id, "CFBundleExecutable": APP_EXECUTABLE,
            "CFBundleName": "NativeCmpKit library tests", "CFBundlePackageType": "APPL",
            "CFBundleVersion": "1", "CFBundleShortVersionString": "0.1.0",
            "CFBundleSupportedPlatforms": ["iPhoneSimulator"], "LSRequiresIPhoneOS": True,
            "MinimumOSVersion": minimum_os, "UIDeviceFamily": [1, 2],
            # Required by Compose's strict iPhone plist sanity check. Keep that
            # check enabled; a fixture crash must not become a silent bypass.
            "CADisableMinimumFrameDurationOnPhone": True,
            "UILaunchScreen": {}, "UIApplicationSupportsIndirectInputEvents": True}
    if local_webview_requests:
        # One disposable localhost-only WK fixture. Do not permit arbitrary loads,
        # insecure public domains, custom CA roots or a TLS authentication bypass.
        information["NSAppTransportSecurity"] = {"NSAllowsLocalNetworking": True}
    return information


def teamcity_fields(line: str) -> tuple[str, dict] | None:
    if not line.startswith("##teamcity["):
        return None
    match = re.fullmatch(r"##teamcity\[([A-Za-z]+)((?: [A-Za-z][A-Za-z0-9]*='(?:\|.|[^'\r\n])*')*)\]", line)
    if not match:
        raise ValueError("Malformed native TeamCity frame; do not fabricate replacement XML")
    fields = {}
    escapes = {"|": "|", "'": "'", "n": "\n", "r": "\r", "[": "[", "]": "]"}
    for key, value in re.findall(r" ([A-Za-z][A-Za-z0-9]*)='((?:\|.|[^'\r\n])*)'", match[2]):
        if key in fields:
            raise ValueError("Duplicate TeamCity attribute")
        def decode(found):
            if found[1] not in escapes:
                raise ValueError("Unknown TeamCity escape")
            return escapes[found[1]]
        fields[key] = re.sub(r"\|(.)", decode, value)
    return match[1], fields


class NativeProtocol:
    """Independent transport checks; KGP still owns actual failure/JUnit parsing."""
    def __init__(self, bundle_id: str | None = None, *, provider_c3_only: bool = False):
        if bundle_id is not None and not crashes.BUNDLE.fullmatch(bundle_id):
            raise ValueError("Expected an exact owned verification launch bundle")
        if type(provider_c3_only) is not bool or provider_c3_only and bundle_id is None:
            raise ValueError("C3 observation requires an exact owned verification launch bundle")
        self.provider_c3_only = provider_c3_only
        self.expected_bundle = bundle_id
        self.observed_launch_pid = None
        self.transport_observation = None
        self.image_lifetime_observation = None
        self.image_profile_observations = []
        self.image_profile_pid = None
        self.image_profile_request = None
        self.image_profile_poll = None
        self.image_profile_request_sent = False
        self.compact_appearance_observation = []
        self.active = None
        self.completed = None
        self.stack = []
        self.open_case = None
        self.cases = {}
        self.stream_bytes = 0
        self.startup_failure_observation = None
        self.lifecycle_failure_observation = None
        self.wk_restore_progress = []
        self.camera_disposal_progress = []
        self.ipad_rotation_progress = []
        self.default_action_sheet_progress = []
        self.pre26_customization_host_confirmed = False
        self.pre26_customization_progress = []
        self.pre26_negative_steps_progress = []
        self.pre26_toolbar_progress = []
        self.diagnostic_native_pid = None
        self.diagnostic_native_pid_conflict = False
        self.worker_lifecycle_observations = []
        self.picker_admission_observations = []
        self.picker_host_observations = []
        self.slider_structural_observations = {}
        self.slider_drag_observations = {}
        self.slider_failure_cleanup_observations = {}
        self.slider_tap_observations = {}
        self.slider_observer_observations = {}
        self.vector_scale_observations = []
        self.system_appearance_observations = []
        self.system_appearance_request = None

    def feed(self, line: str):
        self.stream_bytes += len((line + "\n").encode())
        if self.stream_bytes > MAX_STREAM_BYTES or len(line.encode()) > MAX_LINE_BYTES:
            raise ValueError("Native application output exceeds bounded transport")
        if self.startup_failure_observation is not None:
            raise ValueError("Native transport already failed at startup")
        if self.lifecycle_failure_observation is not None:
            raise ValueError("Native transport already failed its owned lifecycle")
        if line.startswith((PRE26_CUSTOMIZATION_PREFIX, "NATIVECMPKIT_ADAPTIVE_CONTROL_HOST branch=pre26")):
            self.observe_pre26_customization(line)
            return
        if line.startswith(PRE26_NEGATIVE_STEPS_PREFIX):
            self.observe_pre26_negative_steps(line)
            return
        if line.startswith(PRE26_TOOLBAR_PREFIX):
            self.observe_pre26_toolbar(line)
            return
        if line.startswith(CAMERA_DISPOSAL_PREFIX):
            self.observe_owned_phase(line, CAMERA_DISPOSAL_CASE, CAMERA_DISPOSAL_PREFIX,
                                     CAMERA_DISPOSAL_PHASES, self.camera_disposal_progress)
            return
        if line.startswith(IPAD_ROTATION_PREFIX):
            self.observe_owned_phase(line, IPAD_ROTATION_CASE, IPAD_ROTATION_PREFIX,
                                     IPAD_ROTATION_PHASES, self.ipad_rotation_progress)
            return
        if line.startswith(DEFAULT_ACTION_SHEET_PREFIX):
            self.observe_owned_phase(line, DEFAULT_ACTION_SHEET_CASE, DEFAULT_ACTION_SHEET_PREFIX,
                                     DEFAULT_ACTION_SHEET_PHASES, self.default_action_sheet_progress)
            return
        if line.startswith((PRE26_OWNED_PROCESS_PREFIX, IPAD_ROTATION_OWNED_PROCESS_PREFIX)):
            self.observe_diagnostic_process(line)
            return
        if line.startswith(WK_RESTORE_PREFIX):
            step = line.removeprefix(WK_RESTORE_PREFIX)
            index = len(self.wk_restore_progress)
            if (self.open_case != WK_RESTORE_CASE or index >= len(WK_RESTORE_STEPS) or
                    step != WK_RESTORE_STEPS[index]):
                raise ValueError("Unexpected WKWebView restoration progress frame")
            self.wk_restore_progress.append(step)
            return
        if self.expected_bundle is not None and line.startswith(self.expected_bundle + ":"):
            launch = re.fullmatch(re.escape(self.expected_bundle) + r": ([1-9][0-9]{0,9})", line)
            if launch is None or int(launch[1]) > 2**31 - 1 or self.observed_launch_pid is not None:
                raise ValueError("Invalid or duplicate exact simulator launch PID")
            # simctl's header and forwarded child output can be independently
            # buffered. Do not invent a pre-activation stdout ordering contract.
            # This is a bounded console witness, not a trusted-OS attestation.
            self.observed_launch_pid = int(launch[1])
            if self.image_profile_pid is not None and self.image_profile_pid != self.observed_launch_pid:
                raise ValueError("Native image workload PID differs from the exact simulator launch PID")
            self._request_image_profile_if_ready()
            return
        profile = re.fullmatch(
            r"NATIVECMPKIT_IMAGE_PROFILE phase=(ready|complete)(?: process_id=([1-9][0-9]{0,9}))?(?: rounds=([1-9][0-9]{0,3}))?", line)
        if profile:
            if self.active is None or self.completed is not None or self.open_case != IMAGE_PROFILE_CASE:
                raise ValueError("Image profile marker outside its exact active native testcase")
            if profile[1] == "ready":
                if (self.cases[self.open_case]["status"] != "running" or self.image_profile_observations or
                        profile[2] is None or profile[3] is not None or
                        int(profile[2]) >= 2**31):
                    raise ValueError("Missing, repeated or malformed native image profile request")
                self.image_profile_pid = int(profile[2])
                if self.observed_launch_pid is not None and self.image_profile_pid != self.observed_launch_pid:
                    raise ValueError("Native image workload PID differs from the exact simulator launch PID")
                self.image_profile_observations.append({"phase": "ready", "process_id": self.image_profile_pid})
                self._request_image_profile_if_ready()
            else:
                if (len(self.image_profile_observations) != 1 or self.image_profile_pid is None or
                        self.image_profile_observations[0] != {"phase": "ready", "process_id": self.image_profile_pid} or
                        profile[2] is not None or profile[3] is None or not 1 <= int(profile[3]) <= 4096):
                    raise ValueError("Missing, reordered or unbounded native image profile workload")
                self.image_profile_observations.append({"phase": "complete", "rounds": int(profile[3])})
            return
        if line.startswith("NATIVECMPKIT_IMAGE_PROFILE"):
            raise ValueError("Unknown or malformed native image profile marker")
        appearance = re.fullmatch(
            r"NATIVECMPKIT_SYSTEM_APPEARANCE phase=(request|verified) step=([12]) style=(light|dark)", line)
        if appearance:
            if self.active is None or self.completed is not None or self.open_case != SYSTEM_APPEARANCE_CASE:
                raise ValueError("System appearance marker outside its exact active native testcase")
            index = len(self.system_appearance_observations)
            actual = (appearance[1], int(appearance[2]), appearance[3])
            if index >= len(SYSTEM_APPEARANCE_STEPS) or actual != SYSTEM_APPEARANCE_STEPS[index]:
                raise ValueError("Missing, repeated or reordered actual system appearance marker")
            self.system_appearance_observations.append({"phase": actual[0], "step": actual[1], "style": actual[2]})
            if actual[0] == "request" and self.system_appearance_request is not None:
                self.system_appearance_request(actual[1], actual[2])
            return
        if line.startswith("NATIVECMPKIT_SYSTEM_APPEARANCE"):
            raise ValueError("Unknown or malformed actual system appearance marker")
        tap = re.fullmatch(r"NATIVECMPKIT_SLIDER_TAP renderer=(Liquid|Cupertino) phase=([a-z-]+)", line)
        if tap:
            renderer, phase = tap.groups()
            if self.active is None or self.completed is not None or self.open_case != SLIDER_TAP_CASES[renderer]:
                raise ValueError("Slider tap marker outside its exact active native testcase")
            observations = self.slider_tap_observations.setdefault(renderer, [])
            index = len(observations)
            if index >= len(SLIDER_TAP_STEPS) or phase != SLIDER_TAP_STEPS[index]:
                raise ValueError("Missing, repeated or reordered native slider tap phase")
            observations.append({"phase": phase})
            return
        if line.startswith("NATIVECMPKIT_SLIDER_TAP"):
            raise ValueError("Unknown or malformed native slider tap marker")
        observer = re.fullmatch(
            r"NATIVECMPKIT_SLIDER_OBSERVER renderer=(Liquid|Cupertino) axis=([0-6]) "
            r"phase=(drag-wait|cancel-wait) starts=(0|[1-9][0-9]{0,4}) "
            r"cancelled=(0|[1-9][0-9]{0,4}) stopped=(0|[1-9][0-9]{0,4}) "
            r"observed=(true|false) finished=(0|[1-9][0-9]{0,4})", line)
        if observer:
            renderer, axis, phase = observer[1], int(observer[2]), observer[3]
            if self.active is None or self.completed is not None:
                raise ValueError("Slider observer snapshot outside active native execution")
            if axis == 0:
                phases = self.slider_tap_observations.get(renderer, [])
                need_phase = {"phase": "cancellation-idle"}
                expected = SLIDER_OBSERVER_TAP_STEPS
                key = SLIDER_TAP_CASES[renderer]
            else:
                phases = self.slider_structural_observations.get(renderer, [])
                need_phase = {"axis": axis, "phase": "before-drag" if phase == "drag-wait" else "replaced"}
                expected = SLIDER_OBSERVER_STRUCTURAL_STEPS
                key = SLIDER_STRUCTURAL_CASES[renderer]
            rows = self.slider_observer_observations.setdefault(renderer, [])
            # Full profiles run both methods for each renderer in one process.
            # Keep their diagnostics together but count each exact case's
            # finite sequence independently; axis zero belongs only to taps.
            index = sum((row["axis"] == 0) == (axis == 0) for row in rows)
            numbers = {k: int(v) for k, v in zip(("starts", "cancelled", "stopped", "finished"),
                                                 (observer[4], observer[5], observer[6], observer[8]))}
            if (self.open_case != key or not phases or phases[-1] != need_phase or
                    index >= len(expected) or (axis, phase) != expected[index] or
                    any(n > 65535 for n in numbers.values())):
                raise ValueError("Missing, repeated, reordered or unbounded actual slider observer snapshot")
            rows.append({"axis": axis, "phase": phase, **numbers, "observed": observer[7] == "true"})
            return
        if line.startswith("NATIVECMPKIT_SLIDER_OBSERVER"):
            raise ValueError("Unknown or malformed actual slider observer snapshot")
        vector_scale = re.fullmatch(
            r"NATIVECMPKIT_VECTOR_SCALE density=(2\.0|3\.0) nativeScreen=([1-4]\.0) "
            r"view=(2\.0|3\.0) layer=(2\.0|3\.0)", line)
        if vector_scale:
            if (self.active is None or self.completed is not None or
                    self.open_case != (lt.IOS_VECTOR_THEME_CLASS, lt.IOS_VECTOR_THEME_METHODS[0])):
                raise ValueError("Native vector scale witness outside its exact active testcase")
            index = len(self.vector_scale_observations)
            density, screen, view, layer = map(float, vector_scale.groups())
            if index != 0 or screen != density or view != density or layer != density:
                raise ValueError("Missing, repeated, reordered or mismatched actual native vector scale")
            self.vector_scale_observations.append({"density": density, "native_screen": screen,
                                                   "view": view, "layer": layer})
            return
        if line.startswith("NATIVECMPKIT_VECTOR_SCALE"):
            raise ValueError("Unknown or malformed actual native vector scale witness")
        drag = re.fullmatch(
            r"NATIVECMPKIT_SLIDER_DRAG renderer=(Liquid|Cupertino) axis=([1-6]) "
            r"started=(true|false) changed=(true|false) observed=(true|false)", line)
        cleanup = re.fullmatch(
            r"NATIVECMPKIT_SLIDER_FAILURE_CLEANUP renderer=(Liquid|Cupertino) axis=([1-6]) "
            r"phase=(request|verified|failed)", line)
        if drag or cleanup:
            marker = drag or cleanup
            renderer, axis = marker[1], int(marker[2])
            if (self.active is None or self.completed is not None or self.open_case != SLIDER_STRUCTURAL_CASES[renderer]):
                raise ValueError("Slider drag/cleanup marker outside its exact active native testcase")
            if drag:
                phases = self.slider_structural_observations.get(renderer, [])
                observations = self.slider_drag_observations.setdefault(renderer, [])
                if not phases or phases[-1] != {"axis": axis, "phase": "dragged"} or axis != len(observations) + 1:
                    raise ValueError("Missing, repeated or reordered actual pre-assertion drag diagnostic")
                observations.append({"axis": axis, **{key: value == "true" for key, value in
                    zip(("started", "changed", "observed"), drag.groups()[2:])}})
            else:
                observations = self.slider_failure_cleanup_observations.setdefault(renderer, [])
                phases = self.slider_structural_observations.get(renderer, [])
                if (not phases or phases[-1]["axis"] != axis or
                        not observations and cleanup[3] != "request" or
                        observations and (len(observations) != 1 or observations[0]["axis"] != axis or cleanup[3] == "request")):
                    raise ValueError("Missing, repeated or reordered failure-only pointer cleanup diagnostic")
                observations.append({"axis": axis, "phase": cleanup[3]})
            return
        if line.startswith(("NATIVECMPKIT_SLIDER_DRAG", "NATIVECMPKIT_SLIDER_FAILURE_CLEANUP")):
            raise ValueError("Unknown or malformed actual slider drag/cleanup diagnostic")
        compact = re.fullmatch(
            r"NATIVECMPKIT_COMPACT_APPEARANCE phase=([a-z-]+) backgroundMatches=(true|false) "
            r"tintMatches=(true|false) attached=(true|false) enabled=(true|false) rtl=(true|false) "
            r"dark=(true|false) mainThread=(true|false)", line)
        if compact:
            if self.active is None or self.completed is not None or self.open_case != COMPACT_APPEARANCE_CASE:
                raise ValueError("Compact diagnostic outside its exact active native testcase")
            index = len(self.compact_appearance_observation)
            if index >= len(COMPACT_APPEARANCE_PHASES) or compact[1] != COMPACT_APPEARANCE_PHASES[index]:
                raise ValueError("Missing, duplicate or reordered compact appearance diagnostic")
            if compact[8] != "true":
                raise ValueError("Compact diagnostic is not on the actual main thread")
            expected_attached = index in range(2, 7)
            if (compact[4] == "true") != expected_attached:
                raise ValueError("Compact diagnostic attachment/owned detachment is unverified")
            self.compact_appearance_observation.append({"phase": compact[1], **{
                key: value == "true" for key, value in zip(
                    ("background_matches", "tint_matches", "attached", "enabled", "rtl", "dark", "main_thread"),
                    compact.groups()[1:])}})
            return
        if line.startswith("NATIVECMPKIT_COMPACT_APPEARANCE"):
            raise ValueError("Unknown or malformed compact appearance diagnostic")
        admission = re.fullmatch(
            r"NATIVECMPKIT_PICKER_ADMISSION phase=(export-initial|photo-initial) iteration=([0-4]) "
            r"backlink=(true|false) presenting=(true|false) dismissing=(true|false) "
            r"forward=(true|false) noPresentation=(true|false)", line)
        if admission:
            owner = "io.github.apdelrahman1911.nativecmpkit.picker.IosPickerRuntimeOwnershipTest"
            expected = {"export-initial": "cancellationDuringRealExportPresentationWaitsForNativeCompletionBeforeRemovingStaging",
                        "photo-initial": "retainedPublicPhotoLauncherUsesFourNativeConfigurationSnapshotsAndCurrentCallback"}
            phase, iteration = admission[1], int(admission[2])
            if self.active is None or self.completed is not None or self.open_case != (owner, expected[phase]):
                raise ValueError("Picker admission diagnostic outside its exact active native testcase")
            prior = [o for o in self.picker_admission_observations if o["phase"] == phase]
            if (phase == "export-initial" and (iteration != 0 or prior) or
                    phase == "photo-initial" and (iteration != len(prior) + 1 or not 1 <= iteration <= 4)):
                raise ValueError("Missing, duplicate or reordered finite picker admission diagnostic")
            self.picker_admission_observations.append({"phase": phase, "iteration": iteration, **{
                key: value == "true" for key, value in zip(
                    ("backlink", "presenting", "dismissing", "forward", "no_presentation"), admission.groups()[2:])}})
            return
        if line.startswith("NATIVECMPKIT_PICKER_ADMISSION"):
            raise ValueError("Unknown or malformed picker admission diagnostic")
        host = re.fullmatch(
            r"NATIVECMPKIT_PICKER_HOST phase=(before-host|content-installed|initial-composed|recomposed|restored) "
            r"iteration=([12]) mainThread=(true|false)", line)
        if host:
            if self.active is None or self.completed is not None or self.open_case != PICKER_HOST_CASE:
                raise ValueError("Picker host diagnostic outside its exact active native testcase")
            index = len(self.picker_host_observations)
            actual = (host[1], int(host[2]), host[3] == "true")
            if index >= len(PICKER_HOST_STEPS) or actual != PICKER_HOST_STEPS[index]:
                raise ValueError("Missing, duplicate, reordered or wrong-thread picker host diagnostic")
            self.picker_host_observations.append({"phase": actual[0], "iteration": actual[1], "main_thread": actual[2]})
            return
        if line.startswith("NATIVECMPKIT_PICKER_HOST"):
            raise ValueError("Unknown or malformed picker host diagnostic")
        slider = re.fullmatch(
            r"NATIVECMPKIT_SLIDER_STRUCTURE renderer=(Liquid|Cupertino) axis=([0-6]) phase=([a-z-]+)", line)
        if slider:
            renderer = slider[1]
            if self.active is None or self.completed is not None or self.open_case != SLIDER_STRUCTURAL_CASES[renderer]:
                raise ValueError("Slider diagnostic outside its exact active native testcase")
            observations = self.slider_structural_observations.setdefault(renderer, [])
            actual = (int(slider[2]), slider[3])
            index = len(observations)
            if index >= len(SLIDER_STRUCTURAL_STEPS) or actual != SLIDER_STRUCTURAL_STEPS[index]:
                raise ValueError("Missing, duplicate or reordered finite slider structural diagnostic")
            observations.append({"axis": actual[0], "phase": actual[1]})
            return
        if line.startswith("NATIVECMPKIT_SLIDER_STRUCTURE"):
            raise ValueError("Unknown or malformed slider structural diagnostic")
        image = re.fullmatch(
            r"NATIVECMPKIT_UIKIT_IMAGE_LIFETIME phase=(retained-ready|before-conversion|before-gc|after-gc|before-verify|verified)"
            r"(?: iteration=([1-9][0-9]?))? mainThread=(true|false)", line)
        if image:
            if self.active is None or self.completed is not None or self.open_case != IMAGE_LIFETIME_CASE:
                raise ValueError("Image lifetime diagnostic outside its exact active native testcase")
            previous = self.image_lifetime_observation
            index = previous["marker_count"] if previous else 0
            iteration = int(image[2]) if image[2] else None
            if index >= len(IMAGE_LIFETIME_STEPS) or (image[1], iteration) != IMAGE_LIFETIME_STEPS[index]:
                raise ValueError("Missing, duplicate or reordered finite image lifetime diagnostic")
            self.image_lifetime_observation = {
                "marker_count": index + 1, "last_phase": image[1], "last_iteration": iteration,
                "main_thread": image[3] == "true", "retained_image_bytes_verified": image[1] == "verified"}
            if image[3] != "true":
                raise ValueError("Image lifetime callback is not on the actual main thread")
            return
        worker_lifecycle = re.fullmatch(
            r"NATIVECMPKIT_WORKER_LIFECYCLE phase=([a-z-]+) runnerExit=(0|[1-9][0-9]{0,9}) mainThread=(true|false)", line)
        if worker_lifecycle:
            phase, exit_code, main_thread = worker_lifecycle[1], int(worker_lifecycle[2]), worker_lifecycle[3] == "true"
            index = len(self.worker_lifecycle_observations)
            if (self.active is None or self.completed is not None or self.stack or self.open_case is not None or
                    not self.cases or not all(case["finished"] for case in self.cases.values()) or
                    index >= len(WORKER_LIFECYCLE_STEPS) or (phase, main_thread) != WORKER_LIFECYCLE_STEPS[index] or
                    exit_code > 2**31 - 1 or self.worker_lifecycle_observations and
                    exit_code != self.worker_lifecycle_observations[0]["runner_exit"]):
                raise ValueError("Invalid owned Worker lifecycle observation")
            self.worker_lifecycle_observations.append({"phase": phase, "runner_exit": exit_code, "main_thread": main_thread})
            return
        if line.startswith("NATIVECMPKIT_WORKER_LIFECYCLE"):
            raise ValueError("Invalid owned Worker lifecycle observation")
        startup = re.fullmatch(
            r"NATIVECMPKIT_UIKIT_STARTUP_TIMEOUT active=(true|false) key=(true|false) hidden=(true|false) "
            r"rootAttached=(true|false) rootNativeEqual=(true|false) workerStarted=false", line)
        if startup:
            if self.active is not None or self.completed is not None or self.cases:
                raise ValueError("Startup timeout is outside the pre-worker lifecycle")
            # Known, bounded booleans only. Retain this failure even though the
            # frame is NOT forwarded/accepted as TeamCity or successful transport.
            self.startup_failure_observation = {
                key: value == "true" for key, value in zip(
                    ("active", "key", "hidden", "root_attached", "root_native_equal"), startup.groups())}
            self.startup_failure_observation["worker_started"] = False
            raise ValueError("UIKit startup readiness failed")
        if line == PICKER_PROVIDER_C3_MAIN_RETURNED and self.provider_c3_only:
            if (self.expected_bundle is None or self.completed is not None or
                    any(key != PICKER_PROVIDER_C3_CASE for key in self.cases)):
                raise ValueError("Native application reported an error, timeout or unknown lifecycle marker")
            # Exact selected route, including a pre-worker UIKit return. This is
            # a nonaccepting lifetime boundary, not a test/callback completion.
            self.lifecycle_failure_observation = {
                "stage": "application_main_return", "worker_termination_verified": False}
            raise ValueError("Owned UIKit application reported a native lifecycle failure")
        failure = re.fullmatch(r"NATIVECMPKIT_UIKIT_(RUNNER_ERROR|TERMINATION_ERROR) type=([A-Za-z][A-Za-z0-9_]{0,79})", line)
        timeout = line == "NATIVECMPKIT_UIKIT_TIMEOUT workerTerminationVerified=false"
        if failure or timeout:
            if self.active is None or self.completed is not None:
                raise ValueError("Native failure marker outside the owned active lifecycle")
            # Public error TYPE/known stage only, never arbitrary exception message,
            # stack, path or unknown marker text. Retained diagnostic still FAILS
            # before forwarding and cannot finish a testcase/Worker or satisfy a gate.
            self.lifecycle_failure_observation = ({"stage": failure[1].lower(), "error_type": failure[2],
                                                    "worker_termination_verified": False} if failure else
                                                 {"stage": "timeout", "worker_termination_verified": False})
            raise ValueError("Owned UIKit application reported a native lifecycle failure")
        active = re.fullmatch(r"NATIVECMPKIT_UIKIT_ACTIVE mainWorker=([1-9][0-9]*) ownedWorker=([1-9][0-9]*)", line)
        complete = re.fullmatch(r"NATIVECMPKIT_UIKIT_COMPLETED runnerExit=([0-9]+) workerTerminated=true", line)
        if active:
            if self.active is not None or self.completed is not None or active[1] == active[2]:
                raise ValueError("Expected exactly one genuine main/owned-worker activation")
            self.active = {"main_worker": int(active[1]), "owned_worker": int(active[2])}
            return
        if complete:
            if self.worker_lifecycle_observations and (
                    len(self.worker_lifecycle_observations) != len(WORKER_LIFECYCLE_STEPS) or
                    int(complete[1]) != self.worker_lifecycle_observations[0]["runner_exit"]):
                raise ValueError("Incomplete owned Worker lifecycle observation")
            if self.active is not None and self.completed is None and 0 < int(complete[1]) <= 2**31 - 1:
                self.lifecycle_failure_observation = {"stage": "runner_completion", "runner_exit": int(complete[1]),
                                                      "worker_termination_verified": True}
            if self.completed is not None or self.active is None or int(complete[1]) != 0 or self.stack or self.open_case is not None:
                raise ValueError("Unexpected native runner/worker completion contract")
            self.completed = {"runner_exit": 0, "worker_terminated": True}
            return
        if line.startswith("NATIVECMPKIT_UIKIT_"):
            raise ValueError("Native application reported an error, timeout or unknown lifecycle marker")
        record = teamcity_fields(line)
        if record is None:
            return
        kind, fields = record
        if self.active is None or self.completed is not None:
            raise ValueError("Native test frame outside the owned UIKit application lifecycle")
        if kind in {"testSuiteStarted", "testSuiteFinished", "testStarted", "testFinished", "testFailed", "testIgnored"}:
            name = fields.get("name", "")
            if not name or len(name) > 4096 or any(c in name for c in "\r\n"):
                raise ValueError("Missing or invalid native testcase/suite identity")
        if kind == "testSuiteStarted":
            if self.open_case is not None or len(self.stack) >= 32:
                raise ValueError("Unexpected nested/active native suite")
            self.stack.append(name)
        elif kind == "testSuiteFinished":
            if not self.stack or self.stack[-1] != name or self.open_case is not None:
                raise ValueError("Unbalanced native suite completion")
            self.stack.pop()
        elif kind in {"testStarted", "testIgnored"}:
            if not self.stack or self.open_case is not None:
                raise ValueError("Native testcase has no suite or overlaps another case")
            key = (self.stack[-1], name)
            if key in self.cases or len(self.cases) >= lt.MAX_CASES:
                raise ValueError("Duplicate/unbounded native testcase")
            self.cases[key] = {"classname": key[0], "name": key[1], "status": "skipped" if kind == "testIgnored" else "running",
                               "finished": kind == "testIgnored"}
            if kind == "testStarted":
                self.open_case = key
        elif kind in {"testFinished", "testFailed"}:
            if self.open_case is None or self.open_case[1] != name:
                raise ValueError("Native result has no matching started testcase")
            case = self.cases[self.open_case]
            if kind == "testFailed":
                if case["status"] != "running":
                    raise ValueError("Duplicate native testcase failure")
                case["status"] = "failed"
            else:
                if case["status"] == "running":
                    if self.open_case == IMAGE_PROFILE_CASE and (
                            len(self.image_profile_observations) != 2 or
                            self.image_profile_observations[-1].get("phase") != "complete"):
                        raise ValueError("A passing profile workload needs both complete actual native phases")
                    if self.open_case == IMAGE_LIFETIME_CASE and (self.image_lifetime_observation is None or
                            self.image_lifetime_observation["marker_count"] != len(IMAGE_LIFETIME_STEPS) or
                            self.image_lifetime_observation["retained_image_bytes_verified"] is not True):
                        raise ValueError("A passing image lifetime case needs its complete actual diagnostic sequence")
                    if self.open_case == PICKER_HOST_CASE and len(self.picker_host_observations) != len(PICKER_HOST_STEPS):
                        raise ValueError("A passing picker host case needs its complete actual phase/thread sequence")
                    for renderer, key in SLIDER_STRUCTURAL_CASES.items():
                        if self.open_case == key and len(self.slider_structural_observations.get(renderer, [])) != len(SLIDER_STRUCTURAL_STEPS):
                            raise ValueError("A passing slider structural case needs all six actual axis sequences")
                        if self.open_case == key:
                            drag = self.slider_drag_observations.get(renderer)
                            if drag is not None and (len(drag) != 6 or not all(
                                    row["started"] and row["changed"] and row["observed"] for row in drag)):
                                raise ValueError("Observed native drag failure cannot become a passing structural case")
                            if self.slider_failure_cleanup_observations.get(renderer):
                                raise ValueError("Failure-only pointer cleanup cannot become a passing structural case")
                            observations = self.slider_observer_observations.get(renderer)
                            if observations is not None and tuple((row["axis"], row["phase"]) for row in observations if row["axis"] != 0) != SLIDER_OBSERVER_STRUCTURAL_STEPS:
                                raise ValueError("A passing slider structural case cannot truncate observed wait diagnostics")
                    if self.open_case == SYSTEM_APPEARANCE_CASE and len(self.system_appearance_observations) != len(SYSTEM_APPEARANCE_STEPS):
                        raise ValueError("A passing system appearance case needs both actual requested/verified transitions")
                    if (self.open_case == (lt.IOS_VECTOR_THEME_CLASS, lt.IOS_VECTOR_THEME_METHODS[0]) and
                            len(self.vector_scale_observations) != 1):
                        raise ValueError("A passing vector case needs its exact actual native screen witness")
                    for renderer, key in SLIDER_TAP_CASES.items():
                        if self.open_case == key and len(self.slider_tap_observations.get(renderer, [])) != len(SLIDER_TAP_STEPS):
                            raise ValueError("A passing slider tap case needs its complete actual phase sequence")
                        if self.open_case == key:
                            observations = self.slider_observer_observations.get(renderer)
                            if observations is not None and tuple((row["axis"], row["phase"]) for row in observations if row["axis"] == 0) != SLIDER_OBSERVER_TAP_STEPS:
                                raise ValueError("A passing slider tap case cannot truncate observed wait diagnostics")
                    case["status"] = "passed"
                case["finished"] = True
                self.open_case = None
        elif kind == "testStdOut":
            if self.open_case in PRE26_STALL_CASES and fields.get("name") == self.open_case[1]:
                for output_line in fields.get("out", "").splitlines():
                    self.observe_diagnostic_process(output_line)
                    self.observe_pre26_toolbar(output_line)
            if self.open_case == PRE26_CUSTOMIZATION_CASE and fields.get("name") == self.open_case[1]:
                for output_line in fields.get("out", "").splitlines():
                    self.observe_pre26_customization(output_line)
            if self.open_case == PRE26_NEGATIVE_STEPS_CASE and fields.get("name") == self.open_case[1]:
                for output_line in fields.get("out", "").splitlines():
                    self.observe_pre26_negative_steps(output_line)
            if self.open_case == CAMERA_DISPOSAL_CASE and fields.get("name") == self.open_case[1]:
                for output_line in fields.get("out", "").splitlines():
                    self.observe_owned_phase(output_line, CAMERA_DISPOSAL_CASE, CAMERA_DISPOSAL_PREFIX,
                                             CAMERA_DISPOSAL_PHASES, self.camera_disposal_progress)
            if self.open_case == IPAD_ROTATION_CASE and fields.get("name") == self.open_case[1]:
                for output_line in fields.get("out", "").splitlines():
                    self.observe_diagnostic_process(output_line)
                    self.observe_owned_phase(output_line, IPAD_ROTATION_CASE, IPAD_ROTATION_PREFIX,
                                             IPAD_ROTATION_PHASES, self.ipad_rotation_progress)
            if self.open_case == DEFAULT_ACTION_SHEET_CASE and fields.get("name") == self.open_case[1]:
                for output_line in fields.get("out", "").splitlines():
                    self.observe_owned_phase(output_line, DEFAULT_ACTION_SHEET_CASE, DEFAULT_ACTION_SHEET_PREFIX,
                                             DEFAULT_ACTION_SHEET_PHASES, self.default_action_sheet_progress)
        elif kind not in {"testStdErr", "message", "testCount"}:
            raise ValueError("Unreviewed native test protocol record")

    def observe_diagnostic_process(self, line: str) -> None:
        if self.active is None or self.expected_bundle is None:
            return
        if self.open_case == IPAD_ROTATION_CASE:
            prefix = IPAD_ROTATION_OWNED_PROCESS_PREFIX
        elif self.open_case in PRE26_STALL_CASES:
            prefix = PRE26_OWNED_PROCESS_PREFIX
        else:
            return
        payload = line.removeprefix(prefix)
        marker = re.fullmatch(r"bundle=" + re.escape(self.expected_bundle) + r" pid=([1-9][0-9]{0,9})", payload)
        if payload != line and marker and int(marker[1]) < 2**31:
            pid = int(marker[1])
            self.diagnostic_native_pid_conflict |= self.diagnostic_native_pid not in (None, pid)
            self.diagnostic_native_pid = pid

    def observe_pre26_customization(self, line: str) -> None:
        if self.open_case != PRE26_CUSTOMIZATION_CASE:
            return
        if re.fullmatch(r"NATIVECMPKIT_ADAPTIVE_CONTROL_HOST branch=pre26 major=(?:[1-9]|1[0-9]|2[0-5])", line):
            self.pre26_customization_host_confirmed = True
        if not line.startswith(PRE26_CUSTOMIZATION_PREFIX):
            return
        index = len(self.pre26_customization_progress)
        phase = line.removeprefix(PRE26_CUSTOMIZATION_PREFIX)
        if index < len(PRE26_CUSTOMIZATION_PHASES) and PRE26_MISSING_THUMB_PIXELS not in self.pre26_customization_progress:
            expected = PRE26_CUSTOMIZATION_PHASES[index]
            if phase == expected or (expected == "enabled-thumb-pixels-verified" and phase == PRE26_MISSING_THUMB_PIXELS):
                self.pre26_customization_progress.append(phase)

    def observe_pre26_negative_steps(self, line: str) -> None:
        if self.open_case != PRE26_NEGATIVE_STEPS_CASE or not line.startswith(PRE26_NEGATIVE_STEPS_PREFIX):
            return
        progress = self.pre26_negative_steps_progress
        phase = line.removeprefix(PRE26_NEGATIVE_STEPS_PREFIX)
        observed = (*progress, phase)
        if any(observed == route[:len(observed)] for route in PRE26_NEGATIVE_STEPS_ROUTES):
            progress.append(phase)

    def observe_pre26_toolbar(self, line: str) -> None:
        if self.open_case != PRE26_TOOLBAR_CASE or not line.startswith(PRE26_TOOLBAR_PREFIX):
            return
        phase = line.removeprefix(PRE26_TOOLBAR_PREFIX)
        index = len(self.pre26_toolbar_progress)
        if index < len(PRE26_TOOLBAR_PHASES) and phase == PRE26_TOOLBAR_PHASES[index]:
            self.pre26_toolbar_progress.append(phase)

    def observe_owned_phase(self, line: str, case: tuple[str, str], prefix: str,
                            phases: tuple[str, ...], progress: list[str]) -> None:
        if self.open_case != case or not line.startswith(prefix):
            return
        phase = line.removeprefix(prefix)
        if len(progress) < len(phases) and phase == phases[len(progress)]:
            progress.append(phase)

    def _request_image_profile_if_ready(self) -> None:
        if (self.active is not None and self.completed is None and self.open_case == IMAGE_PROFILE_CASE and
                self.image_profile_pid is not None and self.image_profile_request is not None and
                self.cases[self.open_case]["status"] == "running" and
                self.image_profile_observations == [{"phase": "ready", "process_id": self.image_profile_pid}] and
                not self.image_profile_request_sent):
            self.image_profile_request_sent = True
            self.image_profile_request(self.image_profile_pid)

    def partial(self) -> dict:
        """Finished frames only; interruption is never promoted to a testcase.

        KGP owns its real XML/failure synthesis. This observation does not emit
        XML, infer a runner result, claim crash absence or satisfy any test gate.
        """
        finished = [{k: c[k] for k in ("classname", "name", "status")} for c in self.cases.values() if c["finished"]]
        pending = self.cases.get(self.open_case)
        return {"activation": self.active, "completion": self.completed,
                "complete_native_lifecycle": self.active is not None and self.completed is not None and
                    not self.stack and self.open_case is None and bool(finished),
                "testcases": finished, "counts": lt.case_counts(finished),
                "unfinished_testcase": {"classname": pending["classname"], "name": pending["name"],
                    "status": "incomplete", "failure_frame_observed": pending["status"] == "failed"} if pending else None,
                "open_suites": list(self.stack), "stream_bytes": self.stream_bytes,
                "observed_launch_pid": self.observed_launch_pid,
                "image_lifetime_observation": self.image_lifetime_observation,
                **({"camera_disposal_progress": self.camera_disposal_progress} if self.camera_disposal_progress else {}),
                **({"ipad_rotation_progress": self.ipad_rotation_progress} if self.ipad_rotation_progress else {}),
                **({"default_action_sheet_progress": self.default_action_sheet_progress} if self.default_action_sheet_progress else {}),
                **({"wk_restore_progress": self.wk_restore_progress} if self.wk_restore_progress else {}),
                **({"pre26_customization_progress": self.pre26_customization_progress}
                   if self.pre26_customization_progress else {}),
                **({"pre26_customization_host_confirmed": True} if self.pre26_customization_host_confirmed else {}),
                **({"pre26_negative_steps_progress": self.pre26_negative_steps_progress}
                   if self.pre26_negative_steps_progress else {}),
                **({"pre26_toolbar_progress": self.pre26_toolbar_progress} if self.pre26_toolbar_progress else {}),
                **({"worker_lifecycle_observations": self.worker_lifecycle_observations}
                   if self.worker_lifecycle_observations else {}),
                **({"image_profile_observations": self.image_profile_observations}
                   if self.image_profile_observations else {}),
                **({"lifecycle_failure_observation": self.lifecycle_failure_observation}
                   if self.lifecycle_failure_observation is not None else {}),
                **({"picker_admission_observations": self.picker_admission_observations}
                   if self.picker_admission_observations else {}),
                **({"picker_host_observations": self.picker_host_observations}
                   if self.picker_host_observations else {}),
                **({"slider_structural_observations": self.slider_structural_observations}
                   if self.slider_structural_observations else {}),
                **({"slider_drag_observations": self.slider_drag_observations}
                   if self.slider_drag_observations else {}),
                **({"slider_failure_cleanup_observations": self.slider_failure_cleanup_observations}
                   if self.slider_failure_cleanup_observations else {}),
                **({"slider_tap_observations": self.slider_tap_observations}
                   if self.slider_tap_observations else {}),
                **({"slider_observer_observations": self.slider_observer_observations}
                   if self.slider_observer_observations else {}),
                **({"vector_scale_observations": self.vector_scale_observations}
                   if self.vector_scale_observations else {}),
                **({"system_appearance_observations": self.system_appearance_observations}
                   if self.system_appearance_observations else {}),
                **({"compact_appearance_observation": self.compact_appearance_observation}
                   if self.compact_appearance_observation else {})}

    def finish(self, process_exit: int) -> dict:
        if type(process_exit) is not int or process_exit != 0:
            raise ValueError("Nonzero or invalid console process exit")
        if self.startup_failure_observation is not None or self.lifecycle_failure_observation is not None:
            raise ValueError("Failed native startup or lifecycle")
        if self.active is None:
            raise ValueError("Missing native application activation")
        if self.completed is None:
            raise ValueError("Missing native Worker/application completion")
        if self.stack or self.open_case is not None:
            raise ValueError("Native suite or testcase is still open")
        cases = list(self.cases.values())
        if not cases or not all(c["finished"] for c in cases) or all(c["status"] == "skipped" for c in cases):
            raise ValueError("Zero/incomplete native test execution is not successful transport")
        if self.compact_appearance_observation and len(self.compact_appearance_observation) != len(COMPACT_APPEARANCE_PHASES):
            raise ValueError("Incomplete compact appearance diagnostic, not accepted evidence")
        if self.image_profile_observations and self.observed_launch_pid != self.image_profile_pid:
            raise ValueError("Native image workload lacks a matching actual simulator launch PID")
        return {"activation": self.active, "completion": self.completed,
                "testcases": [{k: c[k] for k in ["classname", "name", "status"]} for c in cases],
                "counts": lt.case_counts(cases), "stream_bytes": self.stream_bytes,
                "observed_launch_pid": self.observed_launch_pid,
                "image_lifetime_observation": self.image_lifetime_observation,
                **({"wk_restore_progress": self.wk_restore_progress} if self.wk_restore_progress else {}),
                **({"worker_lifecycle_observations": self.worker_lifecycle_observations}
                   if self.worker_lifecycle_observations else {}),
                **({"image_profile_observations": self.image_profile_observations}
                   if self.image_profile_observations else {}),
                **({"picker_admission_observations": self.picker_admission_observations}
                   if self.picker_admission_observations else {}),
                **({"picker_host_observations": self.picker_host_observations}
                   if self.picker_host_observations else {}),
                **({"slider_structural_observations": self.slider_structural_observations}
                   if self.slider_structural_observations else {}),
                **({"slider_drag_observations": self.slider_drag_observations}
                   if self.slider_drag_observations else {}),
                **({"slider_failure_cleanup_observations": self.slider_failure_cleanup_observations}
                   if self.slider_failure_cleanup_observations else {}),
                **({"slider_tap_observations": self.slider_tap_observations}
                   if self.slider_tap_observations else {}),
                **({"slider_observer_observations": self.slider_observer_observations}
                   if self.slider_observer_observations else {}),
                **({"vector_scale_observations": self.vector_scale_observations}
                   if self.vector_scale_observations else {}),
                **({"system_appearance_observations": self.system_appearance_observations}
                   if self.system_appearance_observations else {}),
                **({"compact_appearance_observation": self.compact_appearance_observation}
                   if self.compact_appearance_observation else {})}


def execute_control(argv: list[str], timeout: int = 90) -> subprocess.CompletedProcess:
    result = subprocess.run(argv, cwd=lt.ROOT, capture_output=True, timeout=timeout)
    if len(result.stdout) + len(result.stderr) > 1024**2:
        raise ValueError("Unbounded simulator-control result")
    return result


def control_status(result: subprocess.CompletedProcess) -> dict:
    """Retain bounded structured control-error identities, never a transcript.

    Domain/code observations explain a fail-closed simctl/codesign refusal. An
    unexpected service/error identity does not authorize foreign app mutation or
    a retry. Actual missing/already-stopped simctl behavior still needs Apple CI.
    """
    matches = re.findall(r"\(domain=([A-Za-z][A-Za-z0-9_.-]{0,127}), code=(-?[0-9]{1,10})\)",
                         result.stderr[:65536].decode("utf-8", errors="replace"))
    return {"exit_code": result.returncode,
            "error_identities": [{"domain": domain, "code": int(code)} for domain, code in matches[:3]]}


def missing_app(result: subprocess.CompletedProcess) -> bool:
    return result.returncode == 2 and {"domain": "NSPOSIXErrorDomain", "code": 2} in control_status(result)["error_identities"]


def stopped_app(result: subprocess.CompletedProcess) -> bool:
    return result.returncode == 0 or (result.returncode == 3 and
        {"domain": "NSPOSIXErrorDomain", "code": 3} in control_status(result)["error_identities"])


def installed_identity(result: subprocess.CompletedProcess, bundle_id: str, signed_hash: str, plist_hash: str) -> bool:
    if result.returncode != 0:
        return False
    path = Path(result.stdout.decode("utf-8").strip())
    if not path.is_absolute() or path.name != "NativeCmpkitLibraryTests.app" or path.is_symlink() or not path.is_dir():
        return False
    for name, digest in [(APP_EXECUTABLE, signed_hash), ("Info.plist", plist_hash)]:
        file = path / name
        if not file.is_file() or file.is_symlink() or file.stat().st_nlink != 1 or lt.sha256(file) != digest:
            return False
    return plistlib.loads((path / "Info.plist").read_bytes()).get("CFBundleIdentifier") == bundle_id


def observe_preverified_owned_launch_pid(pid: int | None, installed_executable: Path) -> dict:
    """One failure-only exact-PID read, against the installed prelaunch byte witness.

    Retain fixed scalars only. No signal, stream, discovery, fresh byte/birth-time
    or security attestation; an empty/mismatched row never proves native absence
    or authorizes cleanup. The original independent owned-app cleanup is intact.
    """
    observation = {"state": "unavailable", "raw_process_text_or_paths_uploaded": False,
                   "native_exit_cause_proven": False}
    if type(pid) is not int or not 0 < pid < 2**31 or not isinstance(installed_executable, Path):
        return observation
    try:
        expected = str(installed_executable)
        if (not installed_executable.is_absolute() or installed_executable.name != APP_EXECUTABLE or
                installed_executable.parent.name != "NativeCmpkitLibraryTests.app" or
                any(ord(character) < 32 or ord(character) == 127 for character in expected)):
            return observation
        expected_bytes = expected.encode("utf-8", errors="strict")
        if len(expected_bytes) + 1 > 4096:
            return observation
        result = execute_control(["/bin/ps", "-p", str(pid), "-o", "comm="], 1)
        if (type(result.returncode) is not int or type(result.stdout) is not bytes or
                type(result.stderr) is not bytes or len(result.stdout) > 4096 or len(result.stderr) > 4096):
            return observation
        if result.returncode == 1 and not result.stdout and not result.stderr:
            observation["state"] = "not-observed"  # Never a proved absent native app.
        elif (result.returncode == 0 and not result.stderr and
                result.stdout in (expected_bytes, expected_bytes + b"\n")):
            observation["state"] = "live-matched-preverified-owned-executable-path"
    except (OSError, ValueError, subprocess.SubprocessError):
        pass  # Diagnostic errors cannot replace the original transport refusal.
    return observation


def observe_provider_c3_protocol_failure(protocol: NativeProtocol, error: BaseException, stage: str,
                                        console_exit: int | None, installed_executable: Path) -> dict | None:
    """Only the exact sole running C3 case's console0/missing-completion refusal."""
    if (not protocol.provider_c3_only or protocol.expected_bundle is None or
            type(error) is not ValueError or str(error) != "Missing native Worker/application completion" or
            stage != "protocol-finish" or type(console_exit) is not int or console_exit != 0 or
            protocol.active is None or protocol.completed is not None or
            protocol.open_case != PICKER_PROVIDER_C3_CASE or set(protocol.cases) != {PICKER_PROVIDER_C3_CASE}):
        return None
    try:
        return observe_preverified_owned_launch_pid(protocol.observed_launch_pid, installed_executable)
    except Exception:
        return {"state": "unavailable", "raw_process_text_or_paths_uploaded": False,
                "native_exit_cause_proven": False}


def matches_installed_process(pid: int, installed_executable: Path) -> bool:
    # libproc reads the executable path of the exact PID, even when ps shows only
    # its display name. The caller already verified the signed installed bytes.
    if (platform.system() != "Darwin" or type(pid) is not int or not 0 < pid < 2**31 or
            not installed_executable.is_absolute() or installed_executable.name != APP_EXECUTABLE or
            installed_executable.parent.name != "NativeCmpkitLibraryTests.app"):
        return False
    try:
        pidpath = ctypes.CDLL("/usr/lib/libproc.dylib").proc_pidpath
        pidpath.argtypes = (ctypes.c_int, ctypes.c_void_p, ctypes.c_uint32)
        pidpath.restype = ctypes.c_int
        buffer = ctypes.create_string_buffer(4096)
        length = pidpath(pid, buffer, len(buffer))
        return 0 < length < len(buffer) and buffer.value == os.fsencode(installed_executable)
    except (AttributeError, OSError, ValueError):
        return False


def observe_owned_stall(protocol: NativeProtocol, installed_executable: Path, cases, markers) -> dict | None:
    if protocol.open_case not in cases or protocol.active is None or protocol.completed is not None:
        return None
    launch_pid = protocol.observed_launch_pid
    native_pid = protocol.diagnostic_native_pid
    if protocol.diagnostic_native_pid_conflict or (launch_pid is not None and native_pid is not None and launch_pid != native_pid):
        return {"status": "owned-process-mismatch"}
    pid = native_pid if native_pid is not None else launch_pid
    if pid is None:
        return {"status": "owned-pid-not-observed"}
    if not matches_installed_process(pid, installed_executable):
        return {"status": "owned-process-unavailable"}
    try:
        with tempfile.TemporaryDirectory(prefix="nativecmpkit-uikit-sample-") as temporary:
            sample = Path(temporary) / "sample.txt"
            result = execute_control(["/usr/bin/sample", str(pid), "1", "10", "-file", str(sample)], 10)
            if result.returncode != 0 or not sample.exists():
                return {"status": "sample-tool-refused"}
            limit = 4 * 1024**2
            with os.fdopen(os.open(sample, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK), "rb") as stream:
                identity = os.fstat(stream.fileno())
                if not stat.S_ISREG(identity.st_mode) or identity.st_nlink != 1 or not 0 < identity.st_size <= limit:
                    return {"status": "sample-output-refused"}
                raw = stream.read(limit + 1)
                after = os.fstat(stream.fileno())
                if len(raw) != identity.st_size or identity.st_size != after.st_size or identity.st_mtime_ns != after.st_mtime_ns:
                    return {"status": "sample-output-refused"}
            if not matches_installed_process(pid, installed_executable):
                return {"status": "owned-process-changed"}
            known_frames = [name for name, needles in markers.items() if any(needle in raw for needle in needles)]
            return {"status": "observed", "known_frames": known_frames}
    except (OSError, ValueError, subprocess.SubprocessError):
        return {"status": "sample-tool-unavailable"}


def observe_pre26_stall(protocol: NativeProtocol, installed_executable: Path) -> dict | None:
    return observe_owned_stall(protocol, installed_executable, PRE26_STALL_CASES, PRE26_STACK_MARKERS)


def forward_application(argv: list[str], protocol: NativeProtocol, timeout: int = APP_TIMEOUT_SECONDS,
                        environment: dict[str, str] | None = None,
                        provider_c3_installed_executable: Path | None = None,
                        pre26_installed_executable: Path | None = None,
                        ipad_rotation_installed_executable: Path | None = None) -> dict:
    """Preserve real frames verbatim through KGP, while bounding owned transport."""
    started = time.monotonic()
    transport = {"started_at_utc": lt.utc_now(), "timeout_seconds": timeout, "console_process_exit": None,
                 "console_process_exit_after_cleanup": None, "console_cleanup_requested": False}
    options = {} if environment is None else {"env": environment}
    process = subprocess.Popen(argv, cwd=lt.ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                               start_new_session=True, bufsize=0, **options)
    pending = b""
    stage = "protocol-read"
    try:
        with selectors.DefaultSelector() as selector:
            selector.register(process.stdout, selectors.EVENT_READ)
            while selector.get_map():
                stage = "protocol-read"
                if time.monotonic() - started > timeout:
                    raise TimeoutError("Owned UIKit application timed out")
                if shutil.disk_usage(lt.ROOT).free < 8192 * 1024**2:
                    raise OSError("UIKit transport disk reserve unavailable")
                if protocol.image_profile_poll is not None:
                    stage = "owned-image-profile-readiness"
                    protocol.image_profile_poll()
                for key, _ in selector.select(timeout=0.25):
                    stage = "protocol-read"
                    block = os.read(key.fd, 65536)
                    if not block:
                        selector.unregister(key.fileobj)
                        break
                    pending += block
                    while b"\n" in pending:
                        line, pending = pending.split(b"\n", 1)
                        stage = "protocol-decode"
                        text = line.decode("utf-8", errors="strict").rstrip("\r")
                        stage = "protocol-feed"
                        protocol.feed(text)
                        stage = "protocol-forward"
                        sys.stdout.buffer.write(line + b"\n")
                        sys.stdout.buffer.flush()
                    if len(pending) > MAX_LINE_BYTES:
                        raise ValueError("Unbounded incomplete native protocol line")
        if pending:
            stage = "protocol-tail-decode"
            tail = pending.decode("utf-8", errors="strict")
            stage = "protocol-tail-feed"
            protocol.feed(tail)
            stage = "protocol-tail-forward"
            sys.stdout.buffer.write(pending + b"\n")
            sys.stdout.buffer.flush()
        stage = "console-wait"
        result = process.wait(timeout=30)
        stage = "protocol-finish"
        summary = protocol.finish(result)
        return {"process_exit": result, "elapsed_seconds": round(time.monotonic() - started, 2), **summary}
    except BaseException as error:
        # Fixed error type only. Never retain a report/app/environment message.
        transport["error_type"] = type(error).__name__
        transport["failure_stage"] = stage
        transport["failure_reason"] = (TRANSPORT_FAILURE_REASONS.get(str(error), "unclassified")
                                       if isinstance(error, ValueError) else "unclassified")
        if protocol.provider_c3_only and provider_c3_installed_executable is not None:
            observation = observe_provider_c3_protocol_failure(
                protocol, error, stage, process.poll(), provider_c3_installed_executable)
            if observation is not None:
                transport["owned_launch_pid_at_console_failure"] = observation
        if isinstance(error, TimeoutError) and stage == "protocol-read" and pre26_installed_executable is not None:
            observation = observe_pre26_stall(protocol, pre26_installed_executable)
            if observation is not None:
                transport["pre26_stall_sample"] = observation
        if isinstance(error, TimeoutError) and stage == "protocol-read" and ipad_rotation_installed_executable is not None:
            observation = observe_owned_stall(protocol, ipad_rotation_installed_executable,
                                              (IPAD_ROTATION_CASE,), IPAD_ROTATION_STACK_MARKERS)
            if observation is not None:
                transport["ipad_rotation_stall_sample"] = observation
        raise
    finally:
        transport["console_process_exit"] = process.poll()
        try:
            if transport["console_process_exit"] is None:
                # Only our xcrun console group, NOT an inferred native app PID.
                transport["console_cleanup_requested"] = True
                lt.terminate_owned(process)
        finally:
            transport.update(finished_at_utc=lt.utc_now(), elapsed_seconds=round(time.monotonic() - started, 2),
                             console_process_exit_after_cleanup=process.poll())
            protocol.transport_observation = transport
            if process.stdout:
                process.stdout.close()


def application_test_focus(arguments: list[str], image_diagnostics: str | None = None) -> str | None:
    import cookie_common_jdk_plan as cookie_scope
    arguments = cookie_scope.native_argument_view(arguments)
    if image_diagnostics is not None:
        if image_diagnostics != "darwin-tools":
            raise ValueError("Unknown native image diagnostic mode")
        # The identical source methods have deliberately distinct diagnostic
        # requests. A finite transport flag binds the new attempt; do not infer
        # it from ambiguous filter order or reinterpret an old strict request.
        extra = set(arguments) - TEST_ARGUMENTS
        if len(arguments) == 3 and len(extra) == 1 and TEST_ARGUMENTS <= set(arguments):
            argument = next(iter(extra))
            prefix = "--ktest_gradle_filter="
            if argument.startswith(prefix):
                patterns = argument.removeprefix(prefix).split(",")
                for focus in lt.IOS_IMAGE_DARWIN_FOCUSES:
                    reviewed = lt.ui_application_focus_filter(focus).split(",")
                    if len(patterns) == len(reviewed) and len(set(patterns)) == len(patterns) and set(patterns) == set(reviewed):
                        return focus
        raise ValueError("Darwin diagnostics require exactly their reviewed image methods")
    if len(arguments) == 2 and set(arguments) == TEST_ARGUMENTS:
        return None
    if len(arguments) == 3:
        for focus, argument in APPLICATION_FOCUS_ARGUMENTS.items():
            if focus in lt.IOS_IMAGE_DARWIN_FOCUSES:
                continue  # This independent mode requires its explicit transport flag.
            if set(arguments) == TEST_ARGUMENTS | {argument}:
                return focus
        # Gradle/KGP can enumerate include-pattern sets in a different order.
        # Accept exactly a reviewed focus's method identities, never omissions,
        # duplicates, wildcards, unreviewed methods or a second filter argument.
        extra = set(arguments) - TEST_ARGUMENTS
        if len(extra) == 1 and TEST_ARGUMENTS <= set(arguments):
            argument = next(iter(extra))
            prefix = "--ktest_gradle_filter="
            if argument.startswith(prefix):
                patterns = argument.removeprefix(prefix).split(",")
                for focus in lt.UI_APPLICATION_FOCUS_SPECS:
                    if focus in lt.IOS_IMAGE_DARWIN_FOCUSES:
                        continue
                    reviewed = lt.ui_application_focus_filter(focus).split(",")
                    if len(patterns) == len(reviewed) and len(set(patterns)) == len(patterns) and set(patterns) == set(reviewed):
                        return focus
    raise ValueError("Only full KGP protocol or one exact reviewed native UI selection is allowed")


def application_host(binary_relative: str, focus: str | None) -> dict:
    # Exact finite owning module/directory, not a guessed prefix or globals
    # patched for another library. The canonical filesystem path is checked in run.
    directory = Path(binary_relative).parent.as_posix()
    matching = [(module, host) for module, host in APPLICATION_HOSTS.items()
                if directory == host["binary_directory"]]
    if len(matching) != 1:
        raise ValueError("Unknown library application executable directory")
    module, host = matching[0]
    if module == lt.camera_ios.MODULE and focus not in lt.camera_ios.FOCUSES:
        raise ValueError("Camera application requires an exact declared ownership selection")
    if focus is not None and lt.UI_APPLICATION_FOCUS_SPECS[focus].get("module", "nativecmpkit-ui") != module:
        raise ValueError("Application test selection belongs to a different owning module")
    if focus in lt.ui_related.SPLIT_FOCUSES:
        host = {**host, "task": lt.ui_related.task(focus),
                "receipt_subdirectory": lt.ui_related.receipt_subdirectory(focus)}
    return {"module": module, **host}


def provider_c3_observation_route(host: dict, focus: str | None, arguments: list[str]) -> bool:
    """Observation opt-in is exact module/task/sole method, never a focus label alone."""
    expected_host = {"module": "nativecmpkit-file-picker", **APPLICATION_HOSTS["nativecmpkit-file-picker"]}
    return (type(host) is dict and host == expected_host and
            focus == lt.IOS_PICKER_PROVIDER_CANCELLATION_FOCUS and type(arguments) is list and
            len(arguments) == 3 and all(type(argument) is str for argument in arguments) and
            set(arguments) == TEST_ARGUMENTS | {"--ktest_gradle_filter=" + ".".join(PICKER_PROVIDER_C3_CASE)})


def profile_debug_entitlements(focus: str | None) -> dict | None:
    """One disposable failed-profile recovery only; never public binary signing."""
    if focus == lt.IOS_IMAGE_PROFILE_RECOVERY_FOCUS:
        return {"get-task-allow": True}
    if focus is not None and focus not in lt.UI_APPLICATION_FOCUS_SPECS:
        raise ValueError("Unknown verification signing mode")
    return None


def sign_owned_debug_profile_application(root: Path, app: Path, focus: str, details: dict) -> subprocess.CompletedProcess:
    """Ad-hoc sign an owned local profile app with one explicit debugger flag.

    No credentials, elevation, device configuration, public frameworks or package
    signing. A readback is a prerequisite observation, not attach authorization or
    a successful profile. All other modes retain their exact previous signer.
    """
    requested = profile_debug_entitlements(focus)
    if requested is None or not isinstance(details, dict) or details:
        raise ValueError("Use one new finite debug-profile signing receipt")
    app = lt.safe_path(root, app.relative_to(root).as_posix())
    base = lt.safe_path(root, "build/ci-verification")
    if (not app.is_relative_to(base) or app.parent == base or
            app.name != "NativeCmpkitLibraryTests.app" or not app.is_dir()):
        raise ValueError("Only an owned disposable verification bundle may be signed")
    path = lt.safe_path(root, (app.parent / "owned-image-profile-debug.entitlements.plist").relative_to(root).as_posix())
    payload = plistlib.dumps(requested, sort_keys=True)
    details.update(policy="failed-darwin-profile-recovery-only", ios_debug_requested=True,
                   mac_debug_requested=False, requested_entitlements_sha256=hashlib.sha256(payload).hexdigest(),
                   owned_entitlement_input_removed=False, public_framework_or_package_signing=False,
                   raw_entitlements_or_paths_uploaded=False, attach_authorization_proven=False)
    identity = lambda s: (s.st_dev, s.st_ino, s.st_size, s.st_mtime_ns, s.st_ctime_ns,
                          s.st_uid, s.st_nlink, s.st_mode)
    # Exclusive/no-follow and0600: never replace an earlier/foreign input.
    stream = open(path, "xb", opener=lambda name, flags: os.open(name, flags | os.O_NOFOLLOW, 0o600))
    expected = identity(os.fstat(stream.fileno()))
    try:
        with stream:
            stream.write(payload)
            stream.flush()
            expected = identity(os.fstat(stream.fileno()))
        result = execute_control(["/usr/bin/codesign", "--force", "--sign", "-", "--entitlements",
                                  str(path), str(app)], 120)
        if result.returncode == 0:
            import apple_image_profile
            observed = execute_control(["/usr/bin/codesign", "--display", "--entitlements", ":-", str(app)], 30)
            flags = apple_image_profile.debug_entitlement_observation(observed)
            details["signed_debug_flag_observation"] = flags
            if not flags["ios_debug_allowed"] or flags["mac_debug_allowed"]:
                raise ValueError("The owned profile app lacks its exact requested signed debug flag")
        return result
    finally:
        before = path.lstat()
        if (identity(before) != expected or not stat.S_ISREG(before.st_mode) or before.st_nlink != 1 or
                before.st_uid != os.getuid() or before.st_size != len(payload)):
            raise ValueError("Debug-profile input ownership changed; refuse deletion")
        body = path.read_bytes()
        if body != payload or identity(path.lstat()) != expected or path.is_symlink():
            raise ValueError("Debug-profile input payload changed; refuse deletion")
        path.unlink()
        details["owned_entitlement_input_removed"] = True


def run(binary_relative: str, arguments: list[str], *, image_diagnostics: str | None = None,
        appinfo_shape_only: bool = False) -> dict:
    if platform.system() != "Darwin" or platform.machine().lower() != "arm64":
        raise ValueError("Genuine UIKit application execution requires the actual macOS Arm64 host")
    if type(appinfo_shape_only) is not bool:
        raise ValueError("The internal SDK prerequisite selector must be an exact boolean")
    if appinfo_shape_only:
        if (binary_relative != EXPECTED_BINARY_DIRECTORY + "/application.kexe" or
                type(arguments) is not list or arguments or image_diagnostics is not None):
            raise ValueError("The SDK prerequisite owns only one ordinary nativecmpkit-ui app and no native selection")
        focus = None
    else:
        focus = application_test_focus(arguments, image_diagnostics)
    host = application_host(binary_relative, focus)
    full_ui = host["module"] == "nativecmpkit-ui" and focus is None and not appinfo_shape_only
    import cookie_common_jdk_plan as cookie_scope
    if focus != lt.IOS_WEBVIEW_COOKIE_WIRE_FOCUS:
        cookie_scope.validate_native_exclusion_owner(host["module"], arguments)
    elif cookie_scope.NATIVE_EXCLUSION in arguments:
        raise ValueError("Cookie wire focus must not carry the parked cookie exclusion")
    device = os.environ.get("NATIVECMPKIT_UIKIT_SIMULATOR", "")
    if not runtime.UUID.fullmatch(device):
        raise ValueError("Use the exact task-recorded simulator, not a guessed/default device")
    root = lt.ROOT
    binary = lt.safe_path(root, binary_relative)
    expected = lt.safe_path(root, host["binary_directory"])
    if binary.parent != expected or binary.suffix != ".kexe" or not os.access(binary, os.X_OK):
        raise ValueError("Expected the distinct linked application test executable")
    result_relative = os.environ.get("NATIVECMPKIT_UIKIT_RESULT_ROOT", "")
    result_root = lt.safe_path(root, result_relative)
    if focus in lt.ui_related.SPLIT_FOCUSES and result_root.name != host["receipt_subdirectory"]:
        raise ValueError("Split UI receipts require their exact independent owned application output")
    if host["module"] in {"nativecmpkit-file-picker", "nativecmpkit-webview", "nativecmpkit-share", lt.camera_ios.MODULE}:
        if result_root.name not in {"native-ui-application", host["receipt_subdirectory"]}:
            raise ValueError("Library receipts require their finite owning application output")
        result_root = lt.safe_path(root, (result_root.parent / host["receipt_subdirectory"]).relative_to(root).as_posix())
    base = lt.safe_path(root, "build/ci-verification")
    if result_root == base or not result_root.is_relative_to(base):
        raise ValueError("Application receipts must stay in the owned verification output")
    token = uuid.uuid4().hex
    output = lt.safe_path(root, (result_root / token).relative_to(root).as_posix())
    output.mkdir(parents=True, exist_ok=False)
    receipt = {"schema_version": 1, "task": host["task"], "started_at_utc": lt.utc_now(),
               "transport_passed": False, "packages_published": False, "release_readiness_certified": False,
               "explicit_test_focus": focus,
               "scope": "Owned real UIKit application transport. Real KGP TeamCity/JUnit decides testcase failures; launch/completion alone never establishes library/release success.",
               "steps": {}, "cleanup": {}, "application_protocol": None}
    if focus in lt.ui_related.SPLIT_FOCUSES:
        receipt["ui_split_timeout_accounting"] = lt.ui_related.timeout_accounting(focus)
    if appinfo_shape_only:
        receipt.update(sdk_prerequisite_only=True, sdk_signing_mode="ordinary-adhoc",
                       native_launch_attempted=False, native_tests_executed=0,
                       operation="owned-install-appinfo-shape-sdk-prerequisite",
                       scope="SDK lexical prerequisite only. No native test/launch/Worker/WK/profile execution or mandatory-test waiver.")
    if focus in lt.IOS_IMAGE_DARWIN_FOCUSES:
        receipt.update(image_diagnostics_mode="darwin-tools", strict_runtime_assertions_attested=False)
    app = output / "NativeCmpkitLibraryTests.app"
    bundle_id = None
    signed_hash = plist_hash = None
    installed = False
    phase = "runtime-preflight"
    protocol = NativeProtocol()
    appearance_driver = None
    image_profile_driver = None
    request_fixture = None
    content_fixture = None
    content_nonce_hash = None
    cross_origin_fixture = None
    cookie_wire_fixture = None
    cookie_tls_material = None
    cookie_hosts_marker = None
    cookie_ca_installed = False
    native_input_driver = None
    request_fixture_requested = host["module"] == "nativecmpkit-webview" and focus in (
        None, lt.IOS_WEBVIEW_REQUEST_FOCUS, lt.IOS_WEBVIEW_REQUEST_DNS_FOCUS, lt.IOS_WEBVIEW_UIKIT_FOCUS,
    )
    content_fixture_requested = host["module"] == "nativecmpkit-webview" and focus in lt.content_policy.IOS_FOCUSES
    cross_origin_fixture_requested = host["module"] == "nativecmpkit-webview" and focus == lt.IOS_WEBVIEW_CROSS_ORIGIN_FOCUS
    cookie_wire_fixture_requested = host["module"] == "nativecmpkit-webview" and focus == lt.IOS_WEBVIEW_COOKIE_WIRE_FOCUS
    native_environment = None
    camera_photos = None
    try:
        before = runtime.capture(expected_arch="arm64", apple=True, device=device, require_booted=True, require_clean=True,
            **({"adaptive_focus": lt.ui_related.runtime_focus(focus)} if focus in lt.ui_related.ALL_FOCUSES else {}))
        if focus in lt.ui_related.ALL_FOCUSES:
            lt.ui_related.validate_context(before, focus, udid=device)
        receipt.update(source_revision=before["source_revision"], source_tree_dirty=before["source_tree_dirty"], runtime_before=before)
        binary_hash = lt.sha256(binary)
        identity = macho_simulator_identity(binary)
        receipt.update(binary_path=binary_relative, binary_sha256=binary_hash, macho=identity)
        bundle_id = f"io.github.apdelrahman1911.nativecmpkit.verification.ui.r{before['source_revision'][:12]}.t{token}"
        receipt["bundle_id"] = bundle_id
        provider_c3_only = provider_c3_observation_route(host, focus, arguments)
        protocol = NativeProtocol(bundle_id=bundle_id, **({"provider_c3_only": True} if provider_c3_only else {}))
        if host["module"] == lt.camera_ios.MODULE:
            import ios_camera_photo_fixture as camera_photo
            lt.camera_ios.source_contract(root, focus)
            protocol = camera_photo.protocol_adapter(NativeProtocol, bundle_id=bundle_id,
                source_revision=before["source_revision"], session_nonce=token)
        phase = "foreign-app-preflight"
        preexisting = execute_control(["/usr/bin/xcrun", "simctl", "get_app_container", device, bundle_id, "app"])
        receipt["steps"][phase] = {**control_status(preexisting), "preexisting_app_absence_verified": missing_app(preexisting)}
        if not missing_app(preexisting):
            raise ValueError("Foreign installed app or unknown absence check; never overwrite it")
        phase = "local-bundle"
        if shutil.disk_usage(root).free < 8192 * 1024**2 + binary.stat().st_size * 2:
            raise OSError("Application staging would violate the owned disk reserve")
        app.mkdir()
        shutil.copy2(binary, app / APP_EXECUTABLE)
        information = app_information(
            bundle_id,
            identity["minimum_os"],
            local_webview_requests=(
                request_fixture_requested
                or content_fixture_requested
                or cross_origin_fixture_requested
                or cookie_wire_fixture_requested
            ),
        )
        if cookie_wire_fixture_requested:
            import cookie_wire_material
            import run_platform_acceptance_lane as lane_hooks
            phase = "prepare-owned-cookie-wire-tls-and-dns"
            openssl_bin = None
            for candidate in (
                "/opt/homebrew/opt/openssl@3/bin/openssl",
                "/opt/homebrew/bin/openssl",
                "/usr/local/opt/openssl@3/bin/openssl",
                "/usr/local/bin/openssl",
                "/usr/bin/openssl",
            ):
                resolved = Path(candidate).resolve()
                if resolved.is_file() and not resolved.is_symlink():
                    ver = execute_control([str(resolved), "version"], 15)
                    if ver.returncode == 0 and ver.stdout.startswith(b"OpenSSL "):
                        openssl_bin = resolved
                        break
            if openssl_bin is None:
                raise RuntimeError("OpenSSL 3 executable supporting -addext is unavailable on this macOS runner")
            cookie_tls_material = cookie_wire_material.OwnedCookieTlsMaterial.create(
                token=token, openssl=openssl_bin,
            )
            hosts = (f"r{token}.nativecmpkit.test", f"sub.r{token}.nativecmpkit.test")
            marker = f"# nativecmpkit-cookie-{token}"
            hosts_line = f"127.0.0.1 {hosts[0]} {hosts[1]} {marker}\n"
            subprocess.run(
                ["sudo", "tee", "-a", "/etc/hosts"],
                input=hosts_line.encode("ascii"),
                stdout=subprocess.DEVNULL,
                check=True,
                timeout=30,
            )
            cookie_hosts_marker = marker
            ca_result = execute_control(["/usr/bin/xcrun", "simctl", "keychain", device, "add-root-cert", str(cookie_tls_material.trust_anchor)])
            if ca_result.returncode != 0:
                raise RuntimeError("Could not install disposable cookie CA root into simulator keychain")
            cookie_ca_installed = True
            cookie_wire_fixture = lane_hooks.create_ios_cookie_fixture(root, token=token, material=cookie_tls_material)
            information["NSAppTransportSecurity"]["NSExceptionDomains"] = cookie_wire_fixture.ats_domains
        if full_ui:
            information.update(full_ui_scene_information())
        if host["module"] == "nativecmpkit-ui" and focus in lt.IOS_POPOVER_GEOMETRY_FOCUSES:
            import ios_popover_geometry_plan as geometry_plan
            geometry_plan.validate_sources(root)
            information.update(geometry_plan.scene_information())
            receipt["popover_geometry"] = geometry_plan.application_fixture(root, before["simulator"], focus)
        if host["module"] == lt.camera_ios.MODULE:
            information.update(camera_photo.privacy_information())
        (app / "Info.plist").write_bytes(plistlib.dumps(information, sort_keys=True))
        phase = "adhoc-sign-local-verification-app"
        if profile_debug_entitlements(focus) is not None:
            debug_details = {}
            receipt["steps"][phase] = {"remote_signing_or_publication": False, "debug_profile": debug_details}
            sign = sign_owned_debug_profile_application(root, app, focus, debug_details)
            receipt["steps"][phase].update(control_status(sign))
        else:
            sign = execute_control(["/usr/bin/codesign", "--force", "--sign", "-", str(app)], 120)
            receipt["steps"][phase] = {**control_status(sign), "remote_signing_or_publication": False}
        if sign.returncode:
            raise RuntimeError("Ad-hoc local application signing failed")
        signed_hash, plist_hash = lt.sha256(app / APP_EXECUTABLE), lt.sha256(app / "Info.plist")
        signed_identity = macho_simulator_identity(app / APP_EXECUTABLE)
        if signed_identity != identity:
            raise ValueError("Signing changed the linked architecture/platform/UUID identity")
        receipt.update(signed_application_executable_sha256=signed_hash, application_plist_sha256=plist_hash)
        receipt["signed_macho_identity"] = signed_identity
        phase = "install-owned-app"
        result = execute_control(["/usr/bin/xcrun", "simctl", "install", device, str(app)], 180)
        receipt["steps"][phase] = control_status(result)
        # Reconcile even an uncertain install failure before any cleanup/retry.
        container = execute_control(["/usr/bin/xcrun", "simctl", "get_app_container", device, bundle_id, "app"])
        installed = installed_identity(container, bundle_id, signed_hash, plist_hash)
        receipt["steps"][phase]["installed_owned_bytes_verified"] = installed
        receipt["steps"][phase]["container_status"] = control_status(container)
        if result.returncode or not installed:
            raise RuntimeError("Owned installation/byte readback failed; do not retry or remove foreign data")
        if appinfo_shape_only:
            import apple_appinfo_shape as appinfo_shape
            import apple_appinfo_shape_route as appinfo_route
            phase = "observe-owned-installed-appinfo-shape-only"
            context = appinfo_shape.OwnedInstallation(root, output, device, bundle_id, token,
                before["source_revision"], signed_hash, plist_hash, before, preexisting, result, container)
            receipt["appinfo_shape_prerequisite"] = appinfo_route.observe_owned_install(context)
            phase = "post-sdk-prerequisite-runtime-and-binary"
            after = runtime.capture(expected_arch="arm64", apple=True, device=device,
                                    require_booted=True, require_clean=True)
            receipt["runtime_after"] = after
            receipt["binary_sha256_after"] = lt.sha256(binary)
            if (before["source_revision"] != after["source_revision"] or before["simulator"] != after["simulator"] or
                    before["host"] != after["host"] or before["xcode"] != after["xcode"] or
                    receipt["binary_sha256_after"] != binary_hash):
                raise ValueError("Selected device/source/linked binary changed during the SDK prerequisite")
            # Return through the original finally. Never fall through to launch,
            # Worker, WK/profile preparation, transport pass or native test output.
            return receipt
        if host["module"] == "nativecmpkit-ui" and focus == lt.IOS_IMAGE_PROFILE_RECOVERY_FOCUS:
            import apple_appinfo_shape as appinfo_shape
            import apple_image_launch_readiness as launch_readiness
            phase = "observe-owned-image-prelaunch-readiness"
            context = appinfo_shape.OwnedInstallation(root, output, device, bundle_id, token,
                before["source_revision"], signed_hash, plist_hash, before, preexisting, result, container)
            receipt["owned_image_launch_readiness"] = launch_readiness.observe(context)
            # Unknown syntax/query observations cannot replace the original
            # launch. Positive identity drift must never launch unowned bytes.
            launch_readiness.require_current_owned_identity(context, receipt["owned_image_launch_readiness"])
        if host["module"] == lt.camera_ios.MODULE:
            phase = "prepare-owned-camera-photos-controlled-setup"
            camera_photos = camera_photo.OwnedPhotosLease(root=root, simulator=device, bundle_id=bundle_id,
                source_revision=before["source_revision"], session_nonce=token, signed_hash=signed_hash, plist_hash=plist_hash,
                execute_control=execute_control, installed_identity=installed_identity, control_status=control_status)
            camera_photos.prepare()
        if request_fixture_requested:
            import ios_webview_request_fixture as wk_requests
            phase = "prepare-owned-localhost-wk-request-fixture"
            request_fixture = wk_requests.RequestFixture(root, bundle_id, signed_hash, plist_hash)
            native_environment = request_fixture.prepare()
        if content_fixture_requested:
            import webview_content_policy_fixture as wk_content
            phase = "prepare-owned-localhost-wk-content-policy-fixture"
            lt.content_policy.source_contract(root, focus)
            selected_content = wk_content.IOS_RESTORE_METHODS if focus == lt.content_policy.IOS_RESTORE_FOCUS else wk_content.IOS_METHODS
            content_fixture = wk_content.OwnedContentPolicyFixture(methods=selected_content)
            content_fixture.bind_application(root, bundle_id=bundle_id, signed_hash=signed_hash, plist_hash=plist_hash)
            content_nonce_hash = content_fixture.nonce_sha256
            receipt["webview_content_policy_nonce_sha256"] = content_nonce_hash
            native_environment = content_fixture.launch_environment(os.environ.copy())
        if cross_origin_fixture_requested:
            import run_platform_acceptance_lane as lane_hooks
            phase = "prepare-owned-localhost-wk-cross-origin-fixture"
            cross_origin_fixture, native_environment = lane_hooks.bind_ios_cross_origin_fixture(
                root, bundle_id=bundle_id, signed_hash=signed_hash, plist_hash=plist_hash, inherited=os.environ.copy(),
            )
        if cookie_wire_fixture_requested and cookie_wire_fixture is not None:
            import run_platform_acceptance_lane as lane_hooks
            phase = "bind-owned-wk-cookie-wire-fixture"
            native_environment = lane_hooks.bind_ios_cookie_fixture(
                cookie_wire_fixture, app=app, bundle_id=bundle_id, simulator_id=device, inherited=os.environ.copy(),
            )
        if host["module"] == "nativecmpkit-ui" and focus in lt.IOS_POPOVER_GEOMETRY_FOCUSES:
            import ios_popover_geometry_plan as geometry_plan
            native_environment = geometry_plan.process_launch_environment(before["simulator"], focus)
        if host["module"] == "nativecmpkit-ui" and (focus in (lt.IOS_MODAL_XCUI_FOCUS, lt.IOS_DEFAULT_ACTION_SHEET_FOCUS) or
                focus == lt.IOS_POPOVER_ROTATION_FOCUS):
            import native_ui_input
            if (focus == lt.IOS_MODAL_XCUI_FOCUS or native_ui_input.owns_phone_action_sheet(focus, before["simulator"]) or
                    native_ui_input.owns_ipad_rotation(focus, before["simulator"])):
                phase = "prepare-independent-owned-xctest-input"
                native_input_driver = native_ui_input.InputDriver(
                    root, device, bundle_id, token, execute_control, signed_hash, plist_hash, focus=focus)
                native_environment = {**(native_environment or {}), **native_input_driver.prepare()}
        if full_ui:
            phase = "prepare-owned-full-ui-dropdown-input"
            native_input_driver = full_ui_input_driver(
                root, device, bundle_id, token, execute_control, signed_hash, plist_hash)
            native_environment = {**os.environ, **(native_environment or {}), **native_input_driver.prepare(),
                "SIMCTL_CHILD_NATIVECMPKIT_OWNED_POPOVER_GEOMETRY": "1",
                "SIMCTL_CHILD_NATIVECMPKIT_NATIVE_INPUT_SCOPE": "dropdown"}
        if host["module"] == "nativecmpkit-ui" and focus in (None, lt.IOS_IMAGE_MEMORY_FOCUS, *lt.IOS_IMAGE_DARWIN_FOCUSES):
            import apple_image_profile
            phase = "prepare-owned-image-memory-profile"
            image_profile_driver = apple_image_profile.ImageProfileDriver(
                root, output, device, bundle_id, signed_hash, plist_hash, execute_control)
            # Profile environment must not erase the full UI scene/input credentials.
            profile_environment = image_profile_driver.prepare()
            if profile_environment is not None:
                native_environment = {**profile_environment, **(native_environment or {})}
            protocol.image_profile_request = image_profile_driver.observe_native_request
            protocol.image_profile_poll = image_profile_driver.poll
        if host["module"] == "nativecmpkit-ui" and focus in (
                None, lt.IOS_VECTOR_THEME_FOCUS, lt.IOS_SYSTEM_APPEARANCE_FOCUS):
            phase = "prepare-owned-simulator-system-appearance"
            appearance_driver = simulator_appearance.AppearanceDriver(device, execute_control)
            appearance_driver.start()
            protocol.system_appearance_request = appearance_driver.request
        diagnostic_options = {}
        if provider_c3_only:
            # Only this exact route adds a keyword. Every other call shape stays
            # unchanged. Installation and nonce-bound signed bytes passed above.
            installed_executable = Path(container.stdout.decode("utf-8", errors="strict").strip()) / APP_EXECUTABLE
            diagnostic_options["provider_c3_installed_executable"] = installed_executable
        if focus == lt.ui_related.PRE26_RECOVERY_FOCUSES[0] or focus in lt.ui_related.PRE26_PENDING_FOCUSES:
            diagnostic_options["pre26_installed_executable"] = (
                Path(container.stdout.decode("utf-8", errors="strict").strip()) / APP_EXECUTABLE
            )
        if focus == lt.IOS_POPOVER_ROTATION_FOCUS:
            diagnostic_options["ipad_rotation_installed_executable"] = (
                Path(container.stdout.decode("utf-8", errors="strict").strip()) / APP_EXECUTABLE
            )
        phase = "launch-and-real-test-transport"
        receipt["application_protocol"] = forward_application(
            ["/usr/bin/xcrun", "simctl", "launch", "--console", "--terminate-running-process", device, bundle_id, *arguments],
            protocol, timeout=application_timeout_seconds(focus), **diagnostic_options,
            **({"environment": native_environment} if native_environment is not None else {}))
        if native_input_driver is not None:
            phase = "finish-independent-owned-xctest-input"
            native_input_driver.receipt["native_launch_pid"] = protocol.observed_launch_pid
            native_input_driver.finish()
        if appearance_driver is not None:
            phase = "restore-owned-simulator-system-appearance"
            appearance_driver.restore()
            if any((c["classname"], c["name"]) == SYSTEM_APPEARANCE_CASE and c["status"] == "passed"
                   for c in receipt["application_protocol"]["testcases"]):
                if not simulator_appearance.validate_receipt(appearance_driver.receipt, device):
                    raise ValueError("Passing native system appearance lacks actual control/readback/restoration evidence")
        phase = "post-runtime-and-binary"
        after = runtime.capture(expected_arch="arm64", apple=True, device=device, require_booted=True, require_clean=True,
            **({"adaptive_focus": lt.ui_related.runtime_focus(focus)} if focus in lt.ui_related.ALL_FOCUSES else {}))
        if focus in lt.ui_related.ALL_FOCUSES:
            lt.ui_related.validate_context(after, focus, udid=device)
        receipt["runtime_after"] = after
        receipt["binary_sha256_after"] = lt.sha256(binary)
        if before["source_revision"] != after["source_revision"] or before["simulator"] != after["simulator"] or receipt["binary_sha256_after"] != binary_hash:
            raise ValueError("Selected device/source/linked binary changed during native execution")
        receipt["transport_passed"] = True
    except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as error:
        receipt["error"] = {"phase": phase, "type": type(error).__name__}
        # No arbitrary exception/app/environment transcript is archived.
    finally:
        if native_input_driver is not None:
            try:
                native_input_driver.close()
                receipt["native_xctest_input"] = native_input_driver.receipt
                if not native_input_driver.receipt.get("verified"):
                    receipt["transport_passed"] = False
                    receipt.setdefault("error", {"phase": "independent-owned-xctest-input", "type": "EvidenceError"})
                if full_ui and not validate_full_ui_input_receipt(
                        native_input_driver.receipt, root, bundle_id=bundle_id, device=device,
                        native_pid=protocol.observed_launch_pid, signed_hash=signed_hash, plist_hash=plist_hash):
                    receipt["transport_passed"] = False
                    receipt.setdefault("error", {"phase": "full-ui-dropdown-input-evidence", "type": "EvidenceError"})
            except Exception as error:
                receipt["native_xctest_input"] = {**native_input_driver.receipt, "cleanup_error_type": type(error).__name__}
                receipt["transport_passed"] = False
                receipt.setdefault("error", {"phase": "independent-owned-xctest-input-cleanup", "type": type(error).__name__})
        if request_fixture is not None:
            try:
                request_fixture.close()
                receipt["webview_request_fixture"] = request_fixture.receipt
                if not wk_requests.validate_receipt(request_fixture.receipt,
                        bundle_id=bundle_id, signed_hash=signed_hash, plist_hash=plist_hash,
                        native_pid=protocol.observed_launch_pid, fixture_hash=lt.sha256(root / wk_requests.SOURCE),
                        native_hash=lt.sha256(root / wk_requests.NATIVE_SOURCE)):
                    receipt["transport_passed"] = False
                    receipt.setdefault("error", {"phase": "owned-localhost-wk-request-fixture", "type": "EvidenceError"})
            except (OSError, ValueError, RuntimeError) as cleanup:
                receipt["webview_request_fixture"] = {"cleanup_error_type": type(cleanup).__name__}
                receipt["transport_passed"] = False
                receipt.setdefault("error", {"phase": "owned-localhost-wk-request-fixture-cleanup", "type": type(cleanup).__name__})
        if content_fixture is not None:
            # Close and receipt/validation are independent: even a close failure
            # must retain its sanitized receipt and never skip other owned cleanup.
            try:
                content_fixture.close()
            except Exception as cleanup:
                receipt["webview_content_policy_fixture_cleanup_error_type"] = type(cleanup).__name__
                receipt["transport_passed"] = False
                receipt.setdefault("error", {"phase": "owned-localhost-wk-content-policy-fixture-cleanup", "type": type(cleanup).__name__})
            try:
                content_receipt = content_fixture.receipt()
                receipt["webview_content_policy_fixture"] = content_receipt
                if not wk_content.validate_receipt(content_receipt,
                        bundle_id=bundle_id, signed_hash=signed_hash, plist_hash=plist_hash,
                        native_pid=protocol.observed_launch_pid, fixture_hash=lt.sha256(root / wk_content.SOURCE),
                        native_hash=lt.sha256(root / wk_content.NATIVE_SOURCE),
                        helper_hash=lt.sha256(root / wk_content.NATIVE_HELPER), nonce_hash=content_nonce_hash,
                        selected=content_fixture.methods):
                    receipt["transport_passed"] = False
                    receipt.setdefault("error", {"phase": "owned-localhost-wk-content-policy-fixture", "type": "EvidenceError"})
            except Exception as content_receipt_error:
                receipt["webview_content_policy_fixture"] = {"receipt_error_type": type(content_receipt_error).__name__}
                receipt["transport_passed"] = False
                receipt.setdefault("error", {"phase": "owned-localhost-wk-content-policy-fixture-receipt", "type": type(content_receipt_error).__name__})
        if cross_origin_fixture is not None:
            try:
                import run_platform_acceptance_lane as lane_hooks
                receipt["webview_cross_origin_fixture"] = lane_hooks.finish_ios_cross_origin_fixture(
                    cross_origin_fixture, root=root, bundle_id=bundle_id, signed_hash=signed_hash,
                    plist_hash=plist_hash, native_pid=protocol.observed_launch_pid,
                )
            except Exception as cross_origin_error:
                receipt["webview_cross_origin_fixture"] = {"error_type": type(cross_origin_error).__name__}
                receipt["transport_passed"] = False
                receipt.setdefault("error", {"phase": "owned-localhost-wk-cross-origin-fixture", "type": type(cross_origin_error).__name__})
        if cookie_wire_fixture is not None:
            try:
                import run_platform_acceptance_lane as lane_hooks
                receipt["webview_cookie_wire_fixture"] = lane_hooks.finish_ios_cookie_fixture(
                    cookie_wire_fixture, native_pid=protocol.observed_launch_pid,
                )
            except Exception as cookie_wire_error:
                receipt["webview_cookie_wire_fixture"] = {"error_type": type(cookie_wire_error).__name__}
                receipt["transport_passed"] = False
                receipt.setdefault("error", {"phase": "owned-wk-cookie-wire-fixture", "type": type(cookie_wire_error).__name__})
        if cookie_ca_installed:
            try:
                execute_control(["/usr/bin/xcrun", "simctl", "keychain", device, "reset"])
            except Exception:
                receipt["transport_passed"] = False
        if cookie_hosts_marker is not None:
            try:
                current_hosts = Path("/etc/hosts").read_text(encoding="utf-8")
                cleaned_hosts = "".join(line for line in current_hosts.splitlines(keepends=True) if cookie_hosts_marker not in line)
                subprocess.run(
                    ["sudo", "tee", "/etc/hosts"],
                    input=cleaned_hosts.encode("utf-8"),
                    stdout=subprocess.DEVNULL,
                    check=True,
                    timeout=30,
                )
            except Exception:
                receipt["transport_passed"] = False
        if cookie_tls_material is not None:
            try:
                cookie_tls_material.close()
            except Exception:
                receipt["transport_passed"] = False
        if image_profile_driver is not None:
            image_profile_driver.close()
            receipt["image_memory_profile"] = image_profile_driver.receipt
            if not (image_profile_driver.receipt.get("owned_ack_removed") is True and
                    image_profile_driver.receipt.get("owned_readiness_removed") is True and
                    image_profile_driver.receipt.get("owned_private_tree_removed") is True):
                receipt["transport_passed"] = False
        if appearance_driver is not None:
            try:
                appearance_driver.restore()
            except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as error:
                appearance_driver.receipt["error_type"] = type(error).__name__
                receipt["transport_passed"] = False
            receipt["system_appearance_driver"] = appearance_driver.receipt
        if protocol.transport_observation is not None:
            receipt["application_transport"] = protocol.transport_observation
        if not receipt["transport_passed"] and phase == "launch-and-real-test-transport":
            receipt["application_protocol_partial"] = protocol.partial()
            observed = protocol.transport_observation or {}
            if (focus == lt.IOS_IMAGE_PROFILE_RECOVERY_FOCUS and installed and
                    protocol.observed_launch_pid is None and protocol.active is None and
                    observed.get("failure_reason") == "nonzero-console-exit"):
                # A pre-PID refusal cannot authorize reading a guessed process's
                # crash/heap. One read-only unique bundle/time system-log query
                # supplies bounded observations, never launch/native/profile success.
                import apple_launch_diagnostics
                try:
                    receipt["owned_launch_diagnostics"] = apple_launch_diagnostics.collect(
                        device, bundle_id, observed.get("started_at_utc", ""),
                        observed.get("finished_at_utc", ""), execute_control)
                except (OSError, ValueError, RuntimeError, TypeError, KeyError,
                        RecursionError, subprocess.SubprocessError) as error:
                    receipt["owned_launch_diagnostics"] = {
                        "status": "unavailable", "error_type": type(error).__name__,
                        "raw_messages_paths_or_log_uploaded": False,
                        "root_cause_proven": False, "native_functionality_verified": False}
            try:
                receipt["owned_crash_diagnostics"] = crashes.collect(
                    Path.home() / "Library/Logs/DiagnosticReports", bundle_id=bundle_id,
                    pid=protocol.observed_launch_pid, executable_uuid=identity.get("executable_uuid"),
                    executable=APP_EXECUTABLE, started_utc=observed.get("started_at_utc", ""),
                    ended_utc=observed.get("finished_at_utc", ""))
            except (OSError, ValueError, TypeError, KeyError, RecursionError) as error:
                receipt["owned_crash_diagnostics"] = {"status": "unavailable", "error_type": type(error).__name__,
                    "raw_reports_uploaded": False, "native_functionality_verified": False}
            # A missing/bad/matching report NEVER changes the failed transport.
        if protocol.startup_failure_observation is not None:
            receipt["startup_failure_observation"] = protocol.startup_failure_observation
            receipt["transport_passed"] = False
        if installed:
            try:
                lease = execute_control(["/usr/bin/xcrun", "simctl", "get_app_container", device, bundle_id, "app"])
                still_owned = installed_identity(lease, bundle_id, signed_hash, plist_hash)
                receipt["cleanup"]["owned_app_identity_reverified"] = still_owned
                if not still_owned:
                    raise ValueError("Installed app identity changed; refuse foreign cleanup")
                stop = execute_control(["/usr/bin/xcrun", "simctl", "terminate", device, bundle_id], 60)
                # Normally exitProcess already stopped it. The exact container
                # identity, not a guessed PID or ignored error, authorizes uninstall.
                receipt["cleanup"]["terminate_exit_code"] = stop.returncode
                receipt["cleanup"]["terminate_status"] = control_status(stop)
                receipt["cleanup"]["owned_app_stopped_verified"] = stopped_app(stop)
                if camera_photos is not None:
                    try:
                        if not stopped_app(stop):
                            raise ValueError("Owned application stop is unverified; refuse Photos reset")
                        camera_photos.close()
                    except Exception as privacy_cleanup:
                        receipt["camera_photos_reset_error_type"] = type(privacy_cleanup).__name__
                        receipt["transport_passed"] = False
                        receipt.setdefault("error", {"phase": "owned-camera-photos-reset", "type": type(privacy_cleanup).__name__})
                uninstall = execute_control(["/usr/bin/xcrun", "simctl", "uninstall", device, bundle_id], 120)
                gone = execute_control(["/usr/bin/xcrun", "simctl", "get_app_container", device, bundle_id, "app"])
                receipt["cleanup"].update(uninstall_exit_code=uninstall.returncode,
                                           uninstall_status=control_status(uninstall),
                                           absence_status=control_status(gone),
                                           owned_app_absence_verified=missing_app(gone))
                if uninstall.returncode or not missing_app(gone):
                    raise RuntimeError("Owned application uninstall/absence is unverified")
                if not stopped_app(stop):
                    # Still release our verified installation on a stop error;
                    # preserve the uncertainty as failure, never silent success.
                    raise RuntimeError("Owned application stop/termination is unverified")
            except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as error:
                receipt["cleanup"]["error_type"] = type(error).__name__
                receipt["transport_passed"] = False
        else:
            receipt["cleanup"]["foreign_app_mutated"] = False
        if camera_photos is not None:
            try:
                receipt["camera_photos"] = camera_photos.receipt(getattr(protocol, "camera_photo_observation", None))
                if not camera_photo.validate_receipt(receipt["camera_photos"],
                        simulator=device, bundle_id=bundle_id, source_revision=before["source_revision"], session_nonce=token,
                        signed_hash=signed_hash, plist_hash=plist_hash, native_pid=protocol.observed_launch_pid):
                    receipt["transport_passed"] = False
                    receipt.setdefault("error", {"phase": "owned-camera-photos-status-and-reset", "type": "EvidenceError"})
            except Exception as privacy_receipt:
                receipt["camera_photos"] = {"receipt_error_type": type(privacy_receipt).__name__}
                receipt["transport_passed"] = False
                receipt.setdefault("error", {"phase": "owned-camera-photos-receipt", "type": type(privacy_receipt).__name__})
        if app.exists():
            try:
                if app.is_symlink() or app.parent != output:
                    raise ValueError("Local application ownership changed")
                shutil.rmtree(app)  # only this invocation's disposable bundle.
                receipt["cleanup"]["owned_local_bundle_removed"] = True
            except (OSError, ValueError) as error:
                receipt["cleanup"]["local_error_type"] = type(error).__name__
                receipt["transport_passed"] = False
        receipt["finished_at_utc"] = lt.utc_now()
        lt.write_json(output / "receipt.json", receipt)
    return receipt


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--binary", type=Path, required=True)
    parser.add_argument("--image-diagnostics", choices=("darwin-tools",))
    options, arguments = parser.parse_known_args()
    try:
        binary = options.binary.absolute().relative_to(lt.ROOT).as_posix()
        result = run(binary, arguments, image_diagnostics=options.image_diagnostics)
        print("NATIVECMPKIT_UIKIT_TRANSPORT passed=" + str(result["transport_passed"]).lower(), flush=True)
        if not result["transport_passed"]:
            error = result.get("error") or {}
            protocol = result.get("application_protocol") or result.get("application_protocol_partial") or {}
            transport = result.get("application_transport") or {}
            crash = result.get("owned_crash_diagnostics") or {}
            details = {
                "phase": error.get("phase"),
                "error_type": error.get("type"),
                "transport_stage": transport.get("failure_stage"),
                "transport_reason": transport.get("failure_reason"),
                "native_cases": protocol.get("counts"),
                "unfinished_testcase": protocol.get("unfinished_testcase"),
                "pre26_customization_progress": protocol.get("pre26_customization_progress"),
                "pre26_customization_host_confirmed": protocol.get("pre26_customization_host_confirmed"),
                "pre26_negative_steps_progress": protocol.get("pre26_negative_steps_progress"),
                "crash_status": crash.get("status"),
                "crash_exception": crash.get("exception"),
                "cleanup_error_type": (result.get("cleanup") or {}).get("error_type"),
            }
            print("NATIVECMPKIT_UIKIT_FAILURE " + json.dumps(details, sort_keys=True), file=sys.stderr, flush=True)
        return 0 if result["transport_passed"] else 2
    except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as error:
        print("Owned UIKit application transport refused: " + type(error).__name__, file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
