#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Run IosWebViewGestureAndMediaAcceptanceTest with the attach-only XCTest touch driver.

Reuses the prelinked nativecmpkit-webview applicationDebugTest Mach-O binary,
assembles a disposable nonce-bound signed UIKit app, compiles the attach-only
XCTest driver emitted by ios_privacy_simctl_fixture.webview_xcui_source, and
executes one exact Kotlin acceptance method paired with its exact Swift driver
method. Neither process launches or relaunches the other, and passing requires
both the exact native Kotlin TeamCity testcase and a zero XCTest exit code.
"""
from __future__ import annotations

import argparse
from dataclasses import dataclass
import hashlib
import json
import os
from pathlib import Path
import platform
import plistlib
import re
import secrets
import shutil
import signal
import stat
import subprocess
import tempfile
import time

import ios_privacy_simctl_fixture as privacy
import native_ui_input

ROOT = Path(__file__).resolve().parents[2]
WEBVIEW_CLASS = "io.github.apdelrahman1911.nativecmpkit.ui.web.IosWebViewGestureAndMediaAcceptanceTest"
SWIFT_CLASS = "NativeCmpKitWebViewTouchDriver"
XCODE_FILES = (native_ui_input.PROJECT, native_ui_input.SCHEME)
UUID = privacy.UUID
REVISION = privacy.REVISION
TOKEN = native_ui_input.TOKEN
BUNDLE = privacy.BUNDLE


@dataclass(frozen=True)
class WebViewScenario:
    kotlin_method: str
    swift_method: str


SCENARIOS = {
    "edge-swipes": WebViewScenario(
        kotlin_method="edgeSwipesNavigateRealHistoryOnlyWhileCaptureAndSettingAreEnabled",
        swift_method="testHistoryEdgeSwipes",
    ),
    "inline-media": WebViewScenario(
        kotlin_method="playsinlineVideoPlaysInlineOrFullscreenAndFreshOwnerAppliesChangedConfiguration",
        swift_method="testInlineAndFullscreenVideo",
    ),
}


def prepare_webview_xctestrun(document: dict, swift_method: str) -> dict:
    """Configure an attach-only xctestrun selecting one exact WebView touch method."""
    if swift_method not in {spec.swift_method for spec in SCENARIOS.values()}:
        raise ValueError("Unreviewed WebView XCTest driver method")
    if type(document) is not dict or any(type(key) is not str for key in document):
        raise ValueError("Ordinary XCTest configuration required")
    if "TestConfigurations" in document:
        configurations = document["TestConfigurations"]
        if type(configurations) is not list or len(configurations) != 1 or type(configurations[0]) is not dict:
            raise ValueError("One owned XCTest configuration required")
        targets = configurations[0].get("TestTargets")
    else:
        targets = [value for key, value in document.items() if not key.startswith("__")]
    if type(targets) is not list or len(targets) != 1 or type(targets[0]) is not dict:
        raise ValueError("One owned XCTest target required")
    target = targets[0]
    if target.get("IsUITestBundle") is not True or target.get("BlueprintName") != "NativeCmpKitInputTests":
        raise ValueError("Only the independent native-input UI target is allowed")
    if target.get("UITargetAppPath") or target.get("UITargetAppBundleIdentifier"):
        raise ValueError("XCTest must not own or launch a second target application")
    target["OnlyTestIdentifiers"] = [f"{SWIFT_CLASS}/{swift_method}"]
    return document


class WebViewXcuiProtocol:
    """Require one exact native Kotlin WebView testcase and clean UIKit host lifecycle."""

    def __init__(self, *, scenario: str, bundle_id: str, parse_teamcity):
        self.scenario_name = scenario
        self.spec = SCENARIOS[scenario]
        self.bundle_id = bundle_id
        self.parse_teamcity = parse_teamcity
        self.pid: int | None = None
        self.uikit_active = False
        self.uikit_completed = False
        self.stack: list[str] = []
        self.test_started = False
        self.test_finished = False
        self.test_failed = False
        self.stream_bytes = 0

    def feed(self, line: str):
        self.stream_bytes += len(line.encode("utf-8")) + 1
        if self.stream_bytes > 4 * 1024**2 or len(line.encode("utf-8")) > 16384:
            raise ValueError("Unbounded native output")
        if line.startswith(self.bundle_id + ":"):
            match = re.fullmatch(re.escape(self.bundle_id) + r": ([1-9][0-9]{0,9})", line)
            if match is None or self.pid is not None or not 0 < int(match[1]) < 2**31:
                raise ValueError("Invalid or repeated launch PID")
            self.pid = int(match[1])
            return
        if line.startswith("NATIVECMPKIT_UIKIT_ACTIVE "):
            self.uikit_active = True
            return
        if line == "NATIVECMPKIT_UIKIT_COMPLETED runnerExit=0 workerTerminated=true":
            self.uikit_completed = True
            return
        frame = self.parse_teamcity(line)
        if frame is None:
            return
        kind, fields = frame
        name = fields.get("name")
        if kind == "testSuiteStarted":
            if self.test_started and not self.test_finished or len(self.stack) >= 32 or not name:
                raise ValueError("Unexpected suite start")
            self.stack.append(name)
        elif kind == "testSuiteFinished":
            if not self.stack or self.stack[-1] != name or (self.test_started and not self.test_finished):
                raise ValueError("Unbalanced suite")
            self.stack.pop()
        elif kind == "testStarted":
            if self.test_started or not self.stack or (self.stack[-1], name) != (WEBVIEW_CLASS, self.spec.kotlin_method):
                raise ValueError("Unexpected or duplicate native testcase")
            self.test_started = True
        elif kind in {"testFailed", "testFinished"}:
            if not self.test_started or self.test_finished or name != self.spec.kotlin_method:
                raise ValueError("Result outside selected native testcase")
            if kind == "testFailed":
                self.test_failed = True
            else:
                self.test_finished = True
        elif kind == "testIgnored":
            raise ValueError("Skipped native testcase is not acceptance")

    def finish(self, exit_code: int) -> dict:
        if (exit_code != 0 or self.pid is None or not self.uikit_active or not self.uikit_completed
                or not self.test_started or not self.test_finished or self.test_failed or self.stack):
            raise ValueError("Incomplete or failing native WebView XCUI testcase")
        return {"classname": WEBVIEW_CLASS, "name": self.spec.kotlin_method, "status": "passed"}


def stop_process_group(process: subprocess.Popen | None) -> bool:
    if process is None:
        return True
    if process.poll() is not None:
        return True
    try:
        os.killpg(process.pid, signal.SIGTERM)
    except ProcessLookupError:
        return True
    try:
        process.wait(timeout=10)
        return True
    except subprocess.TimeoutExpired:
        try:
            os.killpg(process.pid, signal.SIGKILL)
        except ProcessLookupError:
            return True
        process.wait(timeout=10)
        return True


def build_xcui_project(root: Path, scratch: Path, bundle_id: str, token: str) -> tuple[Path, dict]:
    if not TOKEN.fullmatch(token) or not BUNDLE.fullmatch(bundle_id) or not bundle_id.endswith(".t" + token):
        raise ValueError("Owned nonce-bound bundle and token required")
    project_root = scratch / "project"
    project_root.mkdir()
    source_hashes = {}
    for relative in XCODE_FILES:
        raw = native_ui_input.read_ordinary(root / relative, 256 * 1024)
        source_hashes[relative] = hashlib.sha256(raw).hexdigest()
        target = project_root / relative.removeprefix("tests/native-ui-input/")
        target.parent.mkdir(parents=True, exist_ok=True)
        if relative == native_ui_input.PROJECT:
            if raw.count(b"NCK_RUN_TOKEN") != 2:
                raise ValueError("Exact two owned project identity parameters required")
            raw = raw.replace(b"NCK_RUN_TOKEN", token.encode("ascii"))
        target.write_bytes(raw)
    swift_source = privacy.webview_xcui_source(bundle_id).encode("utf-8")
    swift_target = project_root / "NativeCmpKitInputTests.swift"
    swift_target.write_bytes(swift_source)
    source_hashes["generated:NativeCmpKitWebViewTouchDriver.swift"] = hashlib.sha256(swift_source).hexdigest()
    return project_root, source_hashes


def assemble_webview_app(binary: Path, directory: Path, bundle_id: str, transport):
    identity = transport.macho_simulator_identity(binary)
    app = directory / "NativeCmpkitLibraryTests.app"
    app.mkdir()
    executable = app / transport.APP_EXECUTABLE
    shutil.copyfile(binary, executable)
    executable.chmod(0o755)
    information = transport.app_information(bundle_id, identity["minimum_os"])
    (app / "Info.plist").write_bytes(plistlib.dumps(information, sort_keys=True))
    sign = transport.execute_control(["/usr/bin/codesign", "--force", "--sign", "-", str(app)])
    if privacy.command_record(sign)["exit_code"] != 0:
        raise ValueError("Ad-hoc signing failed")
    verify = transport.execute_control(["/usr/bin/codesign", "--verify", "--strict", str(app)])
    if privacy.command_record(verify)["exit_code"] != 0:
        raise ValueError("Signed app verification failed")
    return (
        app,
        hashlib.sha256(executable.read_bytes()).hexdigest(),
        hashlib.sha256((app / "Info.plist").read_bytes()).hexdigest(),
    )


def run(binary: Path, simulator: str, scenario: str, receipt_path: Path, *, root: Path = ROOT) -> dict:
    if platform.system() != "Darwin" or not UUID.fullmatch(simulator) or scenario not in SCENARIOS:
        raise ValueError("Explicit macOS simulator and reviewed WebView XCUI scenario required")
    import ios_ui_application as transport

    revision = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=root, text=True, timeout=30).strip()
    if not REVISION.fullmatch(revision):
        raise ValueError("Repository revision unavailable")
    token = secrets.token_hex(16)
    bundle_id = f"io.github.apdelrahman1911.nativecmpkit.verification.ui.r{revision[:12]}.t{token}"
    spec = SCENARIOS[scenario]
    receipt = {
        "schema_version": 1,
        "scenario": scenario,
        "revision": revision,
        "simulator": simulator,
        "bundle_id": bundle_id,
        "kotlin_case": f"{WEBVIEW_CLASS}.{spec.kotlin_method}",
        "swift_case": f"{SWIFT_CLASS}/{spec.swift_method}",
        "passed": False,
    }
    receipt_path.parent.mkdir(parents=True, exist_ok=True)
    with receipt_path.open("x", encoding="utf-8") as output:
        scratch = root / "build/ci-runtime/webview-xcui" / token
        xcui_process = None
        xcui_log = None
        runner_id = None
        install_attempted = False
        signed_hash = plist_hash = None
        try:
            devices = transport.execute_control(["/usr/bin/xcrun", "simctl", "list", "devices", "booted", "--json"])
            if not privacy.successful(devices):
                raise ValueError("Cannot verify selected simulator")
            selected = [
                (runtime, device)
                for runtime, entries in json.loads(devices.stdout)["devices"].items()
                for device in entries
                if device.get("udid") == simulator
            ]
            if len(selected) != 1 or not selected[0][1].get("deviceTypeIdentifier", "").startswith(
                "com.apple.CoreSimulator.SimDeviceType.iPhone-"
            ):
                raise ValueError("WebView XCUI acceptance requires one explicit booted iPhone simulator")
            receipt["runtime"], receipt["device_name"] = selected[0][0], selected[0][1].get("name")

            scratch.mkdir(mode=0o700, parents=True, exist_ok=False)
            project_root, source_hashes = build_xcui_project(root, scratch, bundle_id, token)
            receipt["source_sha256"] = source_hashes
            derived = scratch / "derived"
            build_log_path = scratch / "xcodebuild-build.log"
            with build_log_path.open("xb") as build_log:
                started = time.monotonic()
                build_proc = subprocess.Popen(
                    [
                        "/usr/bin/xcodebuild", "build-for-testing",
                        "-project", str(project_root / "NativeCmpKitInput.xcodeproj"),
                        "-scheme", "NativeCmpKitInput",
                        "-destination", "id=" + simulator,
                        "-derivedDataPath", str(derived),
                        "-parallel-testing-enabled", "NO", "-jobs", "1",
                        "CODE_SIGN_IDENTITY=-", "CODE_SIGNING_REQUIRED=NO",
                    ],
                    cwd=root, stdout=build_log, stderr=subprocess.STDOUT, start_new_session=True,
                )
                build_code = build_proc.wait(timeout=600)
            receipt["xcui_build"] = {"exit_code": build_code, "elapsed_seconds": round(time.monotonic() - started, 3)}
            if build_code != 0:
                raise RuntimeError("Attach-only WebView XCTest build failed")

            xctestruns = list((derived / "Build/Products").glob("*.xctestrun"))
            if len(xctestruns) != 1 or xctestruns[0].is_symlink():
                raise ValueError("One fresh owned xctestrun required")
            configuration = prepare_webview_xctestrun(
                plistlib.loads(native_ui_input.read_ordinary(xctestruns[0], 1024 * 1024)),
                spec.swift_method,
            )
            xctestruns[0].write_bytes(plistlib.dumps(configuration, sort_keys=True))

            runners = list((derived / "Build/Products").glob("*-iphonesimulator/NativeCmpKitInputTests-Runner.app"))
            if len(runners) != 1 or runners[0].is_symlink():
                raise ValueError("One owned UI-test runner application required")
            runner_info = plistlib.loads(native_ui_input.read_ordinary(runners[0] / "Info.plist", 256 * 1024))
            runner_id = runner_info["CFBundleIdentifier"]
            if not native_ui_input.owned_runner_id(runner_id, token):
                raise ValueError("Runner bundle is not this exclusive test session")
            receipt["runner_bundle_id"] = runner_id
            prior = transport.execute_control(["/usr/bin/xcrun", "simctl", "get_app_container", simulator, runner_id, "app"])
            if not transport.missing_app(prior):
                raise ValueError("Do not overwrite a foreign XCTest runner")

            with tempfile.TemporaryDirectory(prefix="nativecmpkit-webview-app-") as temporary:
                app, signed_hash, plist_hash = assemble_webview_app(binary.resolve(), Path(temporary), bundle_id, transport)
                receipt.update(signed_application_executable_sha256=signed_hash, application_plist_sha256=plist_hash)
                install_attempted = True
                install = transport.execute_control(["/usr/bin/xcrun", "simctl", "install", simulator, str(app)])
                receipt["install"] = privacy.command_record(install)
                if not privacy.successful(install):
                    raise ValueError("Install failed")
                container = transport.execute_control(["/usr/bin/xcrun", "simctl", "get_app_container", simulator, bundle_id, "app"])
                if transport.installed_identity(container, bundle_id, signed_hash, plist_hash) is not True:
                    raise ValueError("Installed WebView app identity mismatch")

                xcui_log_path = scratch / "xcodebuild-test.log"
                xcui_log = xcui_log_path.open("xb")
                xcui_started = time.monotonic()
                xcui_process = subprocess.Popen(
                    [
                        "/usr/bin/xcodebuild", "test-without-building",
                        "-xctestrun", str(xctestruns[0]),
                        "-destination", "id=" + simulator,
                        "-parallel-testing-enabled", "NO",
                        "-maximum-concurrent-test-simulator-destinations", "1",
                        "-resultBundlePath", str(scratch / "result.xcresult"),
                    ],
                    cwd=root, stdout=xcui_log, stderr=subprocess.STDOUT, start_new_session=True,
                )

                env = os.environ.copy()
                env["SIMCTL_CHILD_NATIVECMPKIT_WEBVIEW_XCUI"] = "1"
                protocol = WebViewXcuiProtocol(
                    scenario=scenario, bundle_id=bundle_id, parse_teamcity=transport.teamcity_fields
                )
                selector = f"{WEBVIEW_CLASS}.{spec.kotlin_method}"
                app_exit = privacy.stream_launch(
                    [
                        "/usr/bin/xcrun", "simctl", "launch", "--console", "--terminate-running-process",
                        simulator, bundle_id, "--ktest_logger=TEAMCITY", f"--ktest_gradle_filter={selector}",
                    ],
                    env,
                    protocol,
                    timeout=360,
                )
                receipt["app_process_exit"] = app_exit
                receipt["launch_pid"] = protocol.pid
                receipt["uikit_active"] = protocol.uikit_active
                receipt["uikit_completed"] = protocol.uikit_completed
                receipt["native_test_failed"] = protocol.test_failed
                xcui_exit = xcui_process.wait(timeout=180)
                xcui_log.close()
                xcui_log = None
                log_text = xcui_log_path.read_text(encoding="utf-8", errors="replace")
                receipt["xcui_run"] = {
                    "exit_code": xcui_exit,
                    "elapsed_seconds": round(time.monotonic() - xcui_started, 3),
                    "swift_method_passed_marker": (
                        f"Test Case '-[NativeCmpKitInputTests.{SWIFT_CLASS} {spec.swift_method}]' passed" in log_text
                        or f"Test Case '-[{SWIFT_CLASS} {spec.swift_method}]' passed" in log_text
                        or f"Test Case '{SWIFT_CLASS}.{spec.swift_method}' passed" in log_text
                    ),
                }
                if xcui_exit != 0:
                    tail = [ln for ln in log_text.splitlines() if ln.strip()][-25:]
                    for ln in tail:
                        print(f"[xcui-tail] {ln[:240]}", flush=True)
                    raise RuntimeError("Attach-only WebView XCTest driver failed")
                receipt["testcase"] = protocol.finish(app_exit)
                receipt["passed"] = True
        except BaseException as error:
            receipt["passed"] = False
            receipt["error_type"] = type(error).__name__
            receipt["error_message"] = str(error)[:256]
            if not isinstance(error, Exception):
                raise
        finally:
            cleanup = {}
            try:
                cleanup["xcui_process_stopped"] = stop_process_group(xcui_process)
            finally:
                if xcui_log is not None and not xcui_log.closed:
                    xcui_log.close()
            if install_attempted and signed_hash and plist_hash:
                container = transport.execute_control(["/usr/bin/xcrun", "simctl", "get_app_container", simulator, bundle_id, "app"])
                if transport.installed_identity(container, bundle_id, signed_hash, plist_hash) is True:
                    transport.execute_control(["/usr/bin/xcrun", "simctl", "terminate", simulator, bundle_id])
                    uninstall = transport.execute_control(["/usr/bin/xcrun", "simctl", "uninstall", simulator, bundle_id])
                    cleanup["app_uninstalled"] = privacy.successful(uninstall)
                else:
                    cleanup["app_uninstalled"] = transport.missing_app(container)
            if runner_id is not None:
                transport.execute_control(["/usr/bin/xcrun", "simctl", "terminate", simulator, runner_id])
                transport.execute_control(["/usr/bin/xcrun", "simctl", "uninstall", simulator, runner_id])
                after = transport.execute_control(["/usr/bin/xcrun", "simctl", "get_app_container", simulator, runner_id, "app"])
                cleanup["runner_absent"] = transport.missing_app(after)
            if scratch.exists() and not scratch.is_symlink():
                shutil.rmtree(scratch, ignore_errors=False)
            cleanup["scratch_removed"] = not scratch.exists()
            receipt["cleanup"] = cleanup
            if not all(cleanup.values()):
                receipt["passed"] = False
            json.dump(receipt, output, indent=2, sort_keys=True)
            output.write("\n")
    return receipt


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--binary", type=Path, required=True)
    parser.add_argument("--simulator", required=True)
    parser.add_argument("--scenario", choices=sorted(SCENARIOS), required=True)
    parser.add_argument("--receipt", type=Path, required=True)
    args = parser.parse_args()
    return 0 if run(args.binary, args.simulator, args.scenario, args.receipt)["passed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
