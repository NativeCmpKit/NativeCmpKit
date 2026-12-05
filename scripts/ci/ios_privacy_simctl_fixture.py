#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Finite configured iOS permission probes, using a prelinked library test binary.

Example (macOS CI, after the appropriate iosSimulatorArm64 debug test link):
  python3 scripts/ci/ios_privacy_simctl_fixture.py --binary /absolute/test.kexe \
    --simulator <explicit-booted-udid> --scenario calendar-write \
    --receipt /absolute/new-receipt.json

Run each scenario separately. Select only the new configured test, never the old
unconfigured Calendar class. The umbrella binary supplies batch-resume; calendar
and background-location supply their respective binaries. Nothing builds Kotlin,
boots a simulator, edits a privacy database, retries, or changes a foreign app.
The disposable .app is assembled and ad-hoc signed from the validated Mach-O.

A successful simctl command is SETUP, not a native observation. Receipts require
real EventKit/CoreLocation/Photos readback and the exact native TeamCity testcase.
Live steps require the SAME launched PID. If an OS privacy mutation kills the app,
fail: relaunching cannot prove a refresh without process death. Lifecycle refresh
uses an owned Compose lifecycle; consent, system-dialog interaction, Settings UI,
reduced-accuracy coverage and a pending Always prompt are NOT claimed.

webview_xcui_source(bundle_id) emits the separate XCTest touch driver for the new
WebView class. Build/run it using the existing owned XCUITest infrastructure with
NATIVECMPKIT_WEBVIEW_XCUI=1 on the library UIKit host. It attaches to the already
launched app; it does not launch/relaunch or infer a Kotlin pass from a swipe.
"""
from __future__ import annotations

import argparse
from dataclasses import dataclass
import hashlib
import json
import os
from pathlib import Path
import platform
import re
import selectors
import shutil
import subprocess
import tempfile
import time
import uuid

UUID = re.compile(r"[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}\Z")
REVISION = re.compile(r"[0-9a-f]{40}\Z")
NONCE = re.compile(r"[0-9a-f]{32}\Z")
BUNDLE = re.compile(r"io\.github\.apdelrahman1911\.nativecmpkit\.verification\.ui\.r([0-9a-f]{12})\.t([0-9a-f]{32})\Z")
SERVICES = ("calendar", "calendar-add", "location", "location-always", "photos")
PRIVACY_INFORMATION = {
    "NSCalendarsFullAccessUsageDescription": "Observe synthetic calendar full access in this disposable test app.",
    "NSCalendarsWriteOnlyAccessUsageDescription": "Observe synthetic calendar write access in this disposable test app.",
    "NSLocationWhenInUseUsageDescription": "Verify foreground location authorization without collecting coordinates.",
    "NSLocationAlwaysAndWhenInUseUsageDescription": "Verify background authorization without collecting coordinates.",
    "NSPhotoLibraryUsageDescription": "Observe Photos authorization without reading any photo assets.",
}
PACKAGE = "io.github.apdelrahman1911.nativecmpkit.permissions."
CALENDAR_CASE = (PACKAGE + "helper.IosCalendarConfiguredPrivacyTest", "configuredEventKitStateMatchesBothPublicCalendarCapabilities")
LOCATION_CASE = (PACKAGE + "IosBackgroundLocationPrivacySequenceTest", "sameHelperObservesWhenInUseAlwaysAndRevocation")
BATCH_CASE = (PACKAGE + "IosConfiguredPrivacyFlowTest", "configuredBatchCompletesAndResumeRefreshesRevocationInTheSameProcess")


@dataclass(frozen=True)
class Step:
    state: str
    commands: tuple[tuple[str, str], ...]


@dataclass(frozen=True)
class Scenario:
    case: tuple[str, str]
    services: tuple[str, ...]
    steps: tuple[Step, ...]


SCENARIOS = {
    "calendar-full": Scenario(CALENDAR_CASE, ("calendar", "calendar-add"),
        (Step("calendar-full", (("grant", "calendar"),)),)),
    "calendar-write": Scenario(CALENDAR_CASE, ("calendar", "calendar-add"),
        (Step("calendar-write", (("grant", "calendar-add"),)),)),
    "calendar-denied": Scenario(CALENDAR_CASE, ("calendar", "calendar-add"),
        (Step("calendar-denied", (("revoke", "calendar"),)),)),
    "calendar-undetermined": Scenario(CALENDAR_CASE, ("calendar", "calendar-add"),
        (Step("calendar-undetermined", (("reset", "calendar"),)),)),
    "location-sequence": Scenario(LOCATION_CASE, ("location", "location-always"), (
        Step("when-in-use", (("grant", "location"),)),
        Step("always", (("grant", "location-always"),)),
        Step("denied", (("revoke", "location"),)),
    )),
    "batch-resume": Scenario(BATCH_CASE, SERVICES, (
        Step("granted", (("grant", "calendar"), ("grant", "photos"), ("grant", "location"))),
        Step("denied", (("revoke", "location"),)),
    )),
}


def command_record(result: subprocess.CompletedProcess) -> dict:
    if (not isinstance(result, subprocess.CompletedProcess) or type(result.returncode) is not int or
            type(result.stdout) is not bytes or type(result.stderr) is not bytes or
            len(result.stdout) + len(result.stderr) > 1024**2):
        raise ValueError("Expected a bounded actual subprocess result")
    return {"exit_code": result.returncode, "stdout_bytes": len(result.stdout), "stderr_bytes": len(result.stderr),
            "stdout_sha256": hashlib.sha256(result.stdout).hexdigest(),
            "stderr_sha256": hashlib.sha256(result.stderr).hexdigest()}


def successful(result: subprocess.CompletedProcess) -> bool:
    record = command_record(result)
    return record["exit_code"] == 0 and record["stderr_bytes"] == 0


class OwnedPrivacyLease:
    """Hash-bound exact installed bundle; each transition and reset is attempted once."""
    def __init__(self, *, simulator, bundle_id, revision, nonce, scenario, signed_hash, plist_hash,
                 execute_control, installed_identity):
        match = BUNDLE.fullmatch(bundle_id)
        if (not UUID.fullmatch(simulator) or not REVISION.fullmatch(revision) or not NONCE.fullmatch(nonce) or
                match is None or match.groups() != (revision[:12], nonce) or scenario not in SCENARIOS or
                any(re.fullmatch(r"[0-9a-f]{64}", value) is None for value in (signed_hash, plist_hash))):
            raise ValueError("Expected an explicit simulator and source/nonce/hash-bound owned application")
        self.simulator, self.bundle_id = simulator, bundle_id
        self.scenario = SCENARIOS[scenario]
        self.signed_hash, self.plist_hash = signed_hash, plist_hash
        self.execute_control, self.installed_identity = execute_control, installed_identity
        self.records = []
        self.next_step = 0
        self.prepared = self.closed = False
        self.touched = []

    def require_owned(self):
        result = self.execute_control(["/usr/bin/xcrun", "simctl", "get_app_container", self.simulator, self.bundle_id, "app"])
        if self.installed_identity(result, self.bundle_id, self.signed_hash, self.plist_hash) is not True:
            raise ValueError("Refuse mutation of an unknown or changed installed application")

    def privacy(self, action, service, *, stage):
        if action not in {"grant", "revoke", "reset"} or service not in self.scenario.services or service not in SERVICES:
            raise ValueError("Only exact reviewed service operations are allowed")
        self.require_owned()
        if service not in self.touched:
            self.touched.append(service)  # Also reset an uncertain/failing command.
        record = {"stage": stage, "action": action, "service": service, "owned_before": True}
        self.records.append(record)
        try:
            result = self.execute_control(["/usr/bin/xcrun", "simctl", "privacy", self.simulator, action, service, self.bundle_id])
            record.update(command_record(result))
            self.require_owned()
            record["owned_after"] = True
            if not successful(result):
                raise ValueError("Privacy service unavailable or rejected; no retries or broader-service fallback")
        except Exception as error:
            record["error_type"] = type(error).__name__
            raise

    def prepare(self):
        if self.prepared or self.closed:
            raise ValueError("No duplicate preparation")
        self.prepared = True
        for service in self.scenario.services:
            self.privacy("reset", service, stage="baseline")
        self.transition(0)

    def transition(self, step):
        if (not self.prepared or self.closed or type(step) is not int or
                step != self.next_step or not 0 <= step < len(self.scenario.steps)):
            raise ValueError("Missing, repeated or reordered transition")
        self.next_step += 1  # Consume even if a command refuses; never retry.
        for action, service in self.scenario.steps[step].commands:
            self.privacy(action, service, stage=f"step-{step}")

    def close(self):
        if self.closed:
            raise ValueError("No duplicate cleanup")
        self.closed = True
        errors = []
        for service in tuple(self.touched):
            try:
                self.privacy("reset", service, stage="teardown")
            except Exception as error:
                errors.append(type(error).__name__)
        if errors:
            raise ValueError("One or more owned resets failed; independently attempt owned uninstall")


def expected_readback(scenario: str, step: int, fields: dict) -> dict:
    if scenario.startswith("calendar-"):
        status = {"calendar-full": "3", "calendar-write": "4", "calendar-denied": "2", "calendar-undetermined": "0"}[scenario]
        return {"calendar": status, "read": str(scenario == "calendar-full").lower(),
                "write": str(scenario in {"calendar-full", "calendar-write"}).lower()}
    if scenario == "location-sequence":
        return {"location": ("4", "3", "2")[step], "background": ("false", "true", "false")[step],
                "access": ("Limited", "Full", "None")[step],
                "requestability": ("Requestable", "NotRequired", "SettingsOnly")[step]}
    precise = fields.get("precise")
    if precise not in {"true", "false"}:
        raise ValueError("Missing actual native accuracy observation")
    return {"calendar": "3", "photos": "3", "location": "4" if step == 0 else "2", "precise": precise,
            "coarse": "true" if step == 0 else "false", "fine": precise if step == 0 else "false", "callbacks": str(step + 1)}


class PrivacyProtocol:
    """One exact real native testcase plus ordered, nonce/PID-bound OS readbacks."""
    def __init__(self, *, scenario, bundle_id, nonce, parse_teamcity, advance):
        self.scenario_name, self.spec = scenario, SCENARIOS[scenario]
        self.bundle_id, self.nonce = bundle_id, nonce
        self.parse_teamcity, self.advance = parse_teamcity, advance
        self.pid = self.marker_pid = None
        self.stack = []
        self.test_started = self.test_finished = self.test_failed = False
        self.observations = []
        self.pending = None
        self.applied = 0
        self.requested = 0
        self.stream_bytes = 0

    def feed(self, line):
        self.stream_bytes += len(line.encode()) + 1
        if self.stream_bytes > 4 * 1024**2 or len(line.encode()) > 16384:
            raise ValueError("Unbounded native output")
        if line.startswith(self.bundle_id + ":"):
            match = re.fullmatch(re.escape(self.bundle_id) + r": ([1-9][0-9]{0,9})", line)
            if match is None or self.pid is not None or not 0 < int(match[1]) < 2**31:
                raise ValueError("Invalid or repeated launch PID")
            self.pid = int(match[1])
            self._check_pid()
            self._advance_if_ready()
            return
        if line.startswith("NATIVECMPKIT_PRIVACY"):
            self._marker(line)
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
            if not self.stack or self.stack[-1] != name or self.test_started and not self.test_finished:
                raise ValueError("Unbalanced suite")
            self.stack.pop()
        elif kind == "testStarted":
            if self.test_started or not self.stack or (self.stack[-1], name) != self.spec.case:
                raise ValueError("Unexpected or duplicate native testcase")
            self.test_started = True
        elif kind in {"testFailed", "testFinished"}:
            if not self.test_started or self.test_finished or name != self.spec.case[1]:
                raise ValueError("Result outside selected native testcase")
            if kind == "testFailed":
                self.test_failed = True
            else:
                self.test_finished = True
        elif kind == "testIgnored":
            raise ValueError("Skipped acceptance is zero executed OS tests")

    def _check_pid(self):
        if self.pid is not None and self.marker_pid is not None and self.pid != self.marker_pid:
            raise ValueError("Native observation is not from the exact launched process")

    def _marker(self, line):
        if not self.test_started or self.test_finished or self.test_failed:
            raise ValueError("Native readback outside the exact running testcase")
        prefix = "NATIVECMPKIT_PRIVACY "
        if not line.startswith(prefix):
            raise ValueError("Malformed privacy marker")
        fields = {}
        for word in line[len(prefix):].split(" "):
            if re.fullmatch(r"[a-z]+=[A-Za-z0-9-]+", word) is None:
                raise ValueError("Malformed privacy field")
            key, value = word.split("=")
            if key in fields:
                raise ValueError("Repeated privacy field")
            fields[key] = value
        base = {"phase", "step", "state", "pid", "nonce"}
        if (not base <= fields.keys() or fields["nonce"] != self.nonce or
                re.fullmatch(r"[0-9]+", fields["step"]) is None or
                re.fullmatch(r"[1-9][0-9]{0,9}", fields["pid"]) is None or not 0 < int(fields["pid"]) < 2**31):
            raise ValueError("Missing nonce/step/process identity")
        step, pid = int(fields["step"]), int(fields["pid"])
        if self.marker_pid is None:
            self.marker_pid = pid
        if self.marker_pid != pid:
            raise ValueError("A restarted process is not live Settings refresh")
        self._check_pid()
        if step != len(self.observations) or step >= len(self.spec.steps) or fields["state"] != self.spec.steps[step].state:
            raise ValueError("Missing, duplicate, foreign or reordered native transition")
        if fields["phase"] == "ready":
            if (set(fields) != base or step == 0 or self.pending is not None or
                    self.applied != step - 1 or self.requested != step - 1):
                raise ValueError("Unexpected transition request")
            self.requested = step
            self.pending = step
            self._advance_if_ready()
        elif fields["phase"] == "observed":
            if self.pending is not None or self.applied != step:
                raise ValueError("Observed before driver completed transition")
            actual = {key: value for key, value in fields.items() if key not in base}
            if actual != expected_readback(self.scenario_name, step, fields):
                raise ValueError("OS/library readback disagrees with the requested privacy state")
            self.observations.append({"step": step, "state": fields["state"], "pid": pid, "native_and_library": actual})
        else:
            raise ValueError("Unknown privacy phase")

    def _advance_if_ready(self):
        if self.pending is not None and self.pid is not None:
            step = self.pending
            self.pending = None  # No retries even when the transition callback fails.
            self.advance(step, self.pid)
            self.applied = step

    def finish(self, exit_code):
        self._check_pid()
        if (type(exit_code) is not int or exit_code != 0 or self.pid is None or self.marker_pid is None or
                self.stack or not self.test_finished or self.test_failed or self.pending is not None or
                len(self.observations) != len(self.spec.steps)):
            raise ValueError("Incomplete/failed native testcase or missing real OS readback")
        return {"class": self.spec.case[0], "method": self.spec.case[1], "status": "passed", "executed": 1}


def acknowledge(data_container: Path, nonce: str, step: int):
    if not NONCE.fullmatch(nonce) or type(step) is not int or not 1 <= step <= 2:
        raise ValueError("Unknown acknowledgement")
    if not data_container.is_absolute() or data_container.is_symlink() or data_container.resolve(strict=True) != data_container:
        raise ValueError("Expected canonical exact owned data container")
    documents = data_container / "Documents"
    documents.mkdir(exist_ok=True)
    if documents.is_symlink() or documents.resolve() != documents:
        raise ValueError("Refuse escaped acknowledgement directory")
    path = documents / f"nativecmpkit-privacy-{nonce}-{step}.ack"
    # O_EXCL/O_NOFOLLOW: a stale marker or symlink cannot acknowledge a new step.
    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL | os.O_NOFOLLOW, 0o600)
    with os.fdopen(fd, "w") as stream:
        stream.write(f"{nonce}:{step}")


def launch_environment(scenario, nonce):
    if scenario not in SCENARIOS or not NONCE.fullmatch(nonce):
        raise ValueError("Unknown launch scenario")
    # Do not inherit caller-controlled SIMCTL_CHILD_* injection.
    environment = {key: value for key, value in os.environ.items() if not key.startswith("SIMCTL_CHILD_")}
    environment.update(SIMCTL_CHILD_NATIVECMPKIT_SIMCTL_PRIVACY_STATE=scenario,
                       SIMCTL_CHILD_NATIVECMPKIT_PRIVACY_NONCE=nonce)
    return environment


def stream_launch(argv, environment, protocol, timeout=150):
    process = subprocess.Popen(argv, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, env=environment, start_new_session=True)
    pending = b""
    deadline = time.monotonic() + timeout
    selector = selectors.DefaultSelector()
    try:
        selector.register(process.stdout, selectors.EVENT_READ)
        while selector.get_map():
            if time.monotonic() >= deadline:
                raise TimeoutError("Bounded owned privacy application deadline")
            for key, _ in selector.select(0.1):
                chunk = os.read(key.fd, 16384)
                if not chunk:
                    selector.unregister(key.fileobj)
                    break
                pending += chunk
                while b"\n" in pending:
                    line, pending = pending.split(b"\n", 1)
                    protocol.feed(line.rstrip(b"\r").decode("utf-8", errors="strict"))
                if len(pending) > 16384:
                    raise ValueError("Unbounded native line")
        if pending:
            protocol.feed(pending.decode("utf-8", errors="strict"))
        return process.wait(timeout=max(0.1, deadline - time.monotonic()))
    finally:
        selector.close()
        if process.poll() is None:
            process.terminate()
            try:
                process.wait(timeout=5)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait(timeout=5)
        if process.stdout:
            process.stdout.close()


def assemble_app(binary: Path, directory: Path, bundle_id: str, transport):
    """Reuse existing Mach-O/plist validation, never compile or change the input binary."""
    import plistlib
    identity = transport.macho_simulator_identity(binary)
    app = directory / "NativeCmpkitLibraryTests.app"
    app.mkdir()
    executable = app / transport.APP_EXECUTABLE
    shutil.copyfile(binary, executable)
    executable.chmod(0o755)
    information = transport.app_information(bundle_id, identity["minimum_os"])
    information.update(PRIVACY_INFORMATION)
    (app / "Info.plist").write_bytes(plistlib.dumps(information, sort_keys=True))
    sign = transport.execute_control(["/usr/bin/codesign", "--force", "--sign", "-", str(app)])
    # codesign normally reports its signing action to stderr; exit and verification
    # decide signing, unlike simctl privacy where unexpected stderr is a refusal.
    if command_record(sign)["exit_code"] != 0:
        raise ValueError("Ad-hoc signing failed")
    verify = transport.execute_control(["/usr/bin/codesign", "--verify", "--strict", str(app)])
    if command_record(verify)["exit_code"] != 0:
        raise ValueError("Signed app verification failed")
    return app, hashlib.sha256(executable.read_bytes()).hexdigest(), hashlib.sha256((app / "Info.plist").read_bytes()).hexdigest()


def teardown(lease, transport):
    """A reset error never prevents an independently ownership-checked uninstall."""
    failures = []
    results = {}
    for stage, action in (
        ("terminate", lambda: transport.execute_control(["/usr/bin/xcrun", "simctl", "terminate", lease.simulator, lease.bundle_id])),
        ("reset", lease.close),
        ("uninstall", lambda: transport.execute_control(["/usr/bin/xcrun", "simctl", "uninstall", lease.simulator, lease.bundle_id])),
    ):
        try:
            lease.require_owned()
            result = action()
            if stage == "reset":
                results[stage] = {"passed": True}
            else:
                results[stage] = command_record(result)
                accepted = transport.stopped_app(result) if stage == "terminate" else successful(result)
                if not accepted:
                    raise ValueError("Owned cleanup command failed")
        except Exception as error:
            failures.append(stage)
            results.setdefault(stage, {})["error_type"] = type(error).__name__
    if "uninstall" not in failures:
        result = transport.execute_control(["/usr/bin/xcrun", "simctl", "get_app_container", lease.simulator, lease.bundle_id, "app"])
        results["absent_after_uninstall"] = transport.missing_app(result)
        if not results["absent_after_uninstall"]:
            failures.append("absence")
    return {"passed": not failures, "failures": failures, "results": results}


def run(binary: Path, simulator: str, scenario: str, receipt_path: Path):
    if platform.system() != "Darwin":
        raise ValueError("Configured native privacy verification requires macOS")
    if not UUID.fullmatch(simulator) or scenario not in SCENARIOS:
        raise ValueError("Select one exact booted simulator and finite scenario")
    # Import only reusable transport helpers. No old fixture is modified or replayed.
    import ios_ui_application as transport
    root = Path(__file__).resolve().parents[2]
    revision = subprocess.run(["git", "rev-parse", "HEAD"], cwd=root, check=True, capture_output=True).stdout.decode().strip()
    if not REVISION.fullmatch(revision):
        raise ValueError("Expected actual checkout revision")
    nonce = uuid.uuid4().hex
    bundle = f"io.github.apdelrahman1911.nativecmpkit.verification.ui.r{revision[:12]}.t{nonce}"
    receipt = {"schema_version": 1, "scenario": scenario, "source_revision": revision, "session_nonce": nonce,
        "simulator_udid": simulator, "bundle_id": bundle, "passed": False, "testcase": None,
        "observations": [], "commands": [], "user_consent_verified": False, "settings_ui_verified": False,
        "reduced_accuracy_verified": False, "pending_always_request_verified": False,
        "privacy_database_accessed": False, "foreign_permissions_mutated": False, "retries_or_relaunch": False}
    # Reserve a NEW receipt before mutation; no overwrite or symlink following.
    with receipt_path.open("x") as output:
        try:
            devices = transport.execute_control(["/usr/bin/xcrun", "simctl", "list", "devices", "booted", "--json"])
            if not successful(devices):
                raise ValueError("Cannot verify selected simulator")
            selected = [(runtime, device) for runtime, entries in json.loads(devices.stdout)["devices"].items()
                        for device in entries if device.get("udid") == simulator]
            if len(selected) != 1 or selected[0][1].get("state") != "Booted" or selected[0][1].get("isAvailable") is not True:
                raise ValueError("Selected simulator must already be booted and available")
            receipt["simulator_runtime"] = selected[0][0]
            preexisting = transport.execute_control(["/usr/bin/xcrun", "simctl", "get_app_container", simulator, bundle, "app"])
            if not transport.missing_app(preexisting):
                raise ValueError("Refuse an existing or ambiguously absent bundle")
            with tempfile.TemporaryDirectory(prefix="nativecmpkit-privacy-") as temporary:
                app, signed, plist = assemble_app(binary, Path(temporary), bundle, transport)
                receipt.update(signed_application_executable_sha256=signed, application_plist_sha256=plist)
                lease = OwnedPrivacyLease(simulator=simulator, bundle_id=bundle, revision=revision, nonce=nonce,
                    scenario=scenario, signed_hash=signed, plist_hash=plist, execute_control=transport.execute_control,
                    installed_identity=transport.installed_identity)
                protocol = None
                install_attempted = False
                try:
                    install_attempted = True
                    install = transport.execute_control(["/usr/bin/xcrun", "simctl", "install", simulator, str(app)])
                    receipt["install"] = command_record(install)
                    if not successful(install):
                        raise ValueError("Install failed")
                    lease.require_owned()
                    lease.prepare()

                    def advance(step, pid):
                        lease.require_owned()
                        container = transport.execute_control(["/usr/bin/xcrun", "simctl", "get_app_container", simulator, bundle, "app"])
                        if not successful(container):
                            raise ValueError("Cannot resolve owned executable")
                        installed = Path(container.stdout.decode().strip()) / transport.APP_EXECUTABLE
                        if not transport.matches_installed_process(pid, installed):
                            raise ValueError("Exact launched process no longer owns the executable")
                        lease.transition(step)
                        if not transport.matches_installed_process(pid, installed):
                            raise ValueError("Privacy transition killed the app; cannot prove same-process refresh")
                        data = transport.execute_control(["/usr/bin/xcrun", "simctl", "get_app_container", simulator, bundle, "data"])
                        if not successful(data):
                            raise ValueError("Cannot resolve owned data container")
                        acknowledge(Path(data.stdout.decode().strip()), nonce, step)

                    protocol = PrivacyProtocol(scenario=scenario, bundle_id=bundle, nonce=nonce,
                        parse_teamcity=transport.teamcity_fields, advance=advance)
                    selector = ".".join(SCENARIOS[scenario].case)
                    exit_code = stream_launch(["/usr/bin/xcrun", "simctl", "launch", "--console", simulator, bundle,
                        "--ktest_logger=TEAMCITY", f"--ktest_gradle_filter={selector}"], launch_environment(scenario, nonce), protocol)
                    receipt["process_exit"] = exit_code
                    receipt["testcase"] = protocol.finish(exit_code)
                finally:
                    receipt["commands"] = lease.records
                    if protocol:
                        receipt["observations"] = protocol.observations
                        receipt["launch_pid"] = protocol.pid
                        receipt["native_test_failed"] = protocol.test_failed
                    if install_attempted:
                        receipt["cleanup"] = teardown(lease, transport)
                        receipt["passed"] = receipt["testcase"] is not None and receipt["cleanup"]["passed"]
        except BaseException as error:
            receipt["passed"] = False
            receipt["error_type"] = type(error).__name__
            if not isinstance(error, Exception):
                raise
        finally:
            json.dump(receipt, output, indent=2, sort_keys=True)
            output.write("\n")
    return receipt


def webview_xcui_source(bundle_id: str) -> str:
    """Attach-only XCUITest source: pair its xcresult with the Kotlin host's results.

    The caller supplies the existing source/nonce-bound owned UIKit bundle. Run
    each Swift method alongside the matching Kotlin method, not the whole suite.
    The driver acknowledges a swipe only after XCTest has delivered and settled
    the drag. Kotlin independently checks history, URL/title and media playback.
    """
    if BUNDLE.fullmatch(bundle_id) is None:
        raise ValueError("Expected exact owned UIKit bundle")
    return '''import XCTest

final class NativeCmpKitWebViewTouchDriver: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "''' + bundle_id + '''")

    private func signal(_ id: String) -> XCUIElement {
        let button = app.buttons["nativecmpkit-driver-" + id]
        XCTAssertTrue(button.waitForExistence(timeout: 45), "Missing library handshake: " + id)
        XCTAssertEqual(app.state, .runningForeground)
        return button
    }

    func testHistoryEdgeSwipes() {
        continueAfterFailure = false
        for id in ["back-1", "forward-2", "back-3", "back-4", "back-5", "back-6", "back-7", "back-8"] {
            let acknowledgement = signal(id)
            let web = app.webViews.firstMatch
            XCTAssertTrue(web.exists)
            let forward = id.hasPrefix("forward")
            let start = web.coordinate(withNormalizedOffset: CGVector(dx: forward ? 0.995 : 0.005, dy: 0.5))
            let end = web.coordinate(withNormalizedOffset: CGVector(dx: forward ? 0.1 : 0.9, dy: 0.5))
            start.press(forDuration: 0.05, thenDragTo: end, withVelocity: .slow, thenHoldForDuration: 0.2)
            acknowledgement.tap()
            XCTAssertTrue(acknowledgement.waitForNonExistence(timeout: 15))
        }
    }

    func testInlineAndFullscreenVideo() {
        continueAfterFailure = false
        for id in ["play-inline-1", "play-fullscreen-2", "play-fullscreen-3", "play-inline-4"] {
            let request = signal(id)
            let play = app.webViews.buttons["Play fixture video"].firstMatch
            XCTAssertTrue(play.waitForExistence(timeout: 15))
            play.tap()  // Real user activation invokes the page's video.play().
            // The Kotlin host observes advancing media time and fullscreen state,
            // dismisses its own fullscreen video, then removes this request.
            XCTAssertTrue(request.waitForNonExistence(timeout: 40))
        }
    }
}
'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--binary", type=Path, required=True)
    parser.add_argument("--simulator", required=True)
    parser.add_argument("--scenario", choices=SCENARIOS, required=True)
    parser.add_argument("--receipt", type=Path, required=True)
    arguments = parser.parse_args()
    return 0 if run(arguments.binary, arguments.simulator, arguments.scenario, arguments.receipt)["passed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
