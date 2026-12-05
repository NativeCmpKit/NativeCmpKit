# SPDX-License-Identifier: Apache-2.0
"""Tooling unit tests only. Mocked simctl success is never iOS runtime evidence."""
from __future__ import annotations

import json
import os
from pathlib import Path
import plistlib
import shutil
import struct
import subprocess
import tempfile
import unittest
from unittest.mock import Mock, patch

import ios_privacy_simctl_fixture as fixture
import ios_ui_application as transport

UDID = "01234567-1234-1234-1234-0123456789ab"
REVISION = "a" * 40
NONCE = "b" * 32
BUNDLE = f"io.github.apdelrahman1911.nativecmpkit.verification.ui.r{REVISION[:12]}.t{NONCE}"
HASH = "c" * 64


def result(argv=(), code=0, out=b"", err=b""):
    return subprocess.CompletedProcess(argv, code, out, err)


def missing(argv=()):
    return result(argv, 2, err=b"An error was encountered (domain=NSPOSIXErrorDomain, code=2)")


def frame(kind, name):
    return f"##teamcity[{kind} name='{name}']"


def marker(scenario, step, phase="observed", pid=123, nonce=NONCE, **overrides):
    values = {"phase": phase, "step": str(step), "state": fixture.SCENARIOS[scenario].steps[step].state,
              "pid": str(pid), "nonce": nonce}
    if phase == "observed":
        values.update(fixture.expected_readback(scenario, step, {"precise": "true"}))
    values.update(overrides)
    return "NATIVECMPKIT_PRIVACY " + " ".join(f"{key}={value}" for key, value in values.items())


def start(protocol, *, header=True):
    if header:
        protocol.feed(f"{protocol.bundle_id}: 123")
    protocol.feed(frame("testSuiteStarted", protocol.spec.case[0]))
    protocol.feed(frame("testStarted", protocol.spec.case[1]))


def complete(protocol):
    protocol.feed(frame("testFinished", protocol.spec.case[1]))
    protocol.feed(frame("testSuiteFinished", protocol.spec.case[0]))


class LeaseTests(unittest.TestCase):
    def lease(self, scenario="location-sequence", **changes):
        self.commands = []
        def execute(argv):
            self.commands.append(argv)
            return result(argv)
        self.execute = Mock(side_effect=execute)
        self.identity = Mock(return_value=True)
        arguments = dict(simulator=UDID, bundle_id=BUNDLE, revision=REVISION, nonce=NONCE,
            scenario=scenario, signed_hash=HASH, plist_hash=HASH,
            execute_control=self.execute, installed_identity=self.identity)
        arguments.update(changes)
        return fixture.OwnedPrivacyLease(**arguments)

    def test_all_scenarios_issue_exact_owned_operations_and_reset_every_touched_service(self):
        for name, spec in fixture.SCENARIOS.items():
            with self.subTest(scenario=name):
                lease = self.lease(name)
                lease.prepare()
                for step in range(1, len(spec.steps)):
                    lease.transition(step)
                lease.close()
                actual = [cmd for cmd in self.commands if cmd[2] == "privacy"]
                expected = [("reset", service) for service in spec.services]
                expected += [command for step in spec.steps for command in step.commands]
                expected += [("reset", service) for service in spec.services]
                self.assertEqual(actual, [["/usr/bin/xcrun", "simctl", "privacy", UDID, action, service, BUNDLE]
                                          for action, service in expected])
                self.assertTrue(all(row["owned_before"] and row["owned_after"] for row in lease.records))
                self.assertTrue(all(row["exit_code"] == 0 for row in lease.records))

    def test_rejects_unbound_bundle_revision_nonce_device_and_hash(self):
        for change in ({"simulator": "booted"}, {"bundle_id": "com.other.app"}, {"revision": "d" * 40},
                       {"nonce": "e" * 32}, {"signed_hash": "x"}, {"plist_hash": "x"}, {"scenario": "all"}):
            with self.subTest(change=change), self.assertRaises(ValueError):
                self.lease(**change)

    def test_no_foreign_mutation(self):
        lease = self.lease()
        self.identity.return_value = False
        with self.assertRaises(ValueError):
            lease.prepare()
        self.assertFalse(any(cmd[2] == "privacy" for cmd in self.commands))
        self.assertEqual(lease.records, [])

    def test_identity_drift_is_recorded_and_refuses_more_mutations(self):
        lease = self.lease()
        self.identity.side_effect = [True, False, False]
        with self.assertRaises(ValueError):
            lease.prepare()
        with self.assertRaises(ValueError):
            lease.close()
        self.assertEqual(len(lease.records), 1)
        self.assertIn("error_type", lease.records[0])

    def test_command_exception_consumes_preparation_and_still_resets(self):
        lease = self.lease()
        original = self.execute.side_effect
        failed = False
        def execute(argv):
            nonlocal failed
            if argv[2] == "privacy" and not failed:
                failed = True
                raise subprocess.TimeoutExpired(argv, 1)
            return original(argv)
        self.execute.side_effect = execute
        with self.assertRaises(subprocess.TimeoutExpired):
            lease.prepare()
        with self.assertRaises(ValueError):
            lease.prepare()
        lease.close()
        self.assertEqual(lease.records[0]["error_type"], "TimeoutExpired")
        self.assertEqual(lease.records[-1]["stage"], "teardown")

    def test_stderr_or_nonzero_privacy_result_is_not_setup_success(self):
        for bad in (result(err=b"Unsupported service"), result(code=1), result(out=b"x" * (1024**2 + 1))):
            with self.subTest(code=bad.returncode):
                lease = self.lease()
                self.execute.side_effect = lambda argv: bad if argv[2] == "privacy" else result(argv)
                with self.assertRaises(ValueError):
                    lease.prepare()

    def test_no_retry_reordering_bool_step_or_broad_service(self):
        lease = self.lease()
        with self.assertRaises(ValueError):
            lease.transition(0)
        lease.prepare()
        for step in (0, 2, True, -1, 999):
            with self.assertRaises(ValueError):
                lease.transition(step)
        for action, service in (("grant", "all"), ("grant", "photos-add"), ("grant", "camera"), ("query", "location")):
            with self.assertRaises(ValueError):
                lease.privacy(action, service, stage="test")
        lease.transition(1)
        with self.assertRaises(ValueError):
            lease.transition(1)
        lease.close()
        with self.assertRaises(ValueError):
            lease.close()
        with self.assertRaises(ValueError):
            lease.transition(2)

    def test_reset_failure_does_not_prevent_other_resets_or_uninstall(self):
        lease = self.lease()
        lease.prepare()
        original = self.execute.side_effect
        def execute(argv):
            if argv[2] == "privacy" and argv[4:6] == ["reset", "location"]:
                self.commands.append(argv)
                return result(argv, code=1)
            return original(argv)
        self.execute.side_effect = execute
        fake_transport = Mock(execute_control=self.execute, stopped_app=lambda r: r.returncode == 0, missing_app=lambda r: True)
        cleanup = fixture.teardown(lease, fake_transport)
        self.assertFalse(cleanup["passed"])
        self.assertEqual(cleanup["failures"], ["reset"])
        self.assertTrue(any(cmd[2] == "uninstall" for cmd in self.commands))
        self.assertEqual([row["service"] for row in lease.records if row["stage"] == "teardown"], ["location", "location-always"])

    def test_foreign_replacement_prevents_uninstall(self):
        lease = self.lease()
        lease.prepare()
        self.identity.return_value = False
        cleanup = fixture.teardown(lease, Mock(execute_control=self.execute))
        self.assertFalse(cleanup["passed"])
        self.assertFalse(any(cmd[2] == "uninstall" for cmd in self.commands))

    def test_result_contract_rejects_text_and_non_integer_exit(self):
        for invalid in (None, result(out="text"), result(err="text"), result(code=True)):
            with self.assertRaises(ValueError):
                fixture.command_record(invalid)


class ProtocolTests(unittest.TestCase):
    def protocol(self, scenario="location-sequence"):
        self.advance = Mock()
        return fixture.PrivacyProtocol(scenario=scenario, bundle_id=BUNDLE, nonce=NONCE,
            parse_teamcity=transport.teamcity_fields, advance=self.advance)

    def test_all_real_readback_routes_require_exact_passing_native_case(self):
        for scenario, spec in fixture.SCENARIOS.items():
            with self.subTest(scenario=scenario):
                protocol = self.protocol(scenario)
                start(protocol)
                for step in range(len(spec.steps)):
                    if step:
                        protocol.feed(marker(scenario, step, "ready"))
                    protocol.feed(marker(scenario, step))
                complete(protocol)
                self.assertEqual(protocol.finish(0)["executed"], 1)
                self.assertEqual(self.advance.call_count, len(spec.steps) - 1)
                self.assertEqual(len(protocol.observations), len(spec.steps))

    def test_late_launch_header_defers_mutation_until_same_pid_confirmed(self):
        protocol = self.protocol()
        start(protocol, header=False)
        protocol.feed(marker("location-sequence", 0))
        protocol.feed(marker("location-sequence", 1, "ready"))
        self.advance.assert_not_called()
        protocol.feed(f"{BUNDLE}: 123")
        self.advance.assert_called_once_with(1, 123)
        protocol.feed(marker("location-sequence", 1))

    def test_late_foreign_header_never_triggers_mutation(self):
        protocol = self.protocol()
        start(protocol, header=False)
        protocol.feed(marker("location-sequence", 0))
        protocol.feed(marker("location-sequence", 1, "ready"))
        with self.assertRaises(ValueError):
            protocol.feed(f"{BUNDLE}: 999")
        self.advance.assert_not_called()

    def test_no_marker_without_a_test_or_after_completion(self):
        protocol = self.protocol("calendar-full")
        with self.assertRaises(ValueError):
            protocol.feed(marker("calendar-full", 0))
        start(protocol)
        protocol.feed(marker("calendar-full", 0))
        complete(protocol)
        with self.assertRaises(ValueError):
            protocol.feed(marker("calendar-full", 0))

    def test_write_only_read_upgrade_cannot_be_reported_as_full_grant(self):
        protocol = self.protocol("calendar-write")
        start(protocol)
        with self.assertRaises(ValueError):
            protocol.feed(marker("calendar-write", 0, read="true"))

    def test_batch_accepts_actual_reduced_accuracy_without_claiming_precise_grant(self):
        protocol = self.protocol("batch-resume")
        start(protocol)
        protocol.feed(marker("batch-resume", 0, precise="false", fine="false"))
        protocol.feed(marker("batch-resume", 1, "ready"))
        protocol.feed(marker("batch-resume", 1, precise="false"))
        complete(protocol)
        self.assertEqual(protocol.finish(0)["status"], "passed")

    def test_malformed_stale_duplicate_and_foreign_markers_fail(self):
        variants = [marker("location-sequence", 0, nonce="d" * 32),
            marker("location-sequence", 0, pid=456), marker("location-sequence", 0, pid=2**31),
            marker("location-sequence", 0, state="always"), marker("location-sequence", 0, location="3"),
            marker("location-sequence", 0) + " pid=123", marker("location-sequence", 0) + " extra=yes",
            "NATIVECMPKIT_PRIVACY phase=observed", marker("location-sequence", 0, "unknown")]
        for bad in variants:
            with self.subTest(marker=bad):
                protocol = self.protocol()
                start(protocol)
                with self.assertRaises(ValueError):
                    protocol.feed(bad)

    def test_observation_cannot_precede_or_repeat_transition(self):
        protocol = self.protocol()
        start(protocol)
        protocol.feed(marker("location-sequence", 0))
        with self.assertRaises(ValueError):
            protocol.feed(marker("location-sequence", 0))
        with self.assertRaises(ValueError):
            protocol.feed(marker("location-sequence", 1))
        protocol.feed(marker("location-sequence", 1, "ready"))
        with self.assertRaises(ValueError):
            protocol.feed(marker("location-sequence", 1, "ready"))
        self.advance.assert_called_once()

    def test_process_restart_is_rejected(self):
        protocol = self.protocol()
        start(protocol)
        protocol.feed(marker("location-sequence", 0))
        with self.assertRaises(ValueError):
            protocol.feed(marker("location-sequence", 1, "ready", pid=124))
        self.advance.assert_not_called()

    def test_failed_advance_cannot_be_retried_or_reported_observed(self):
        protocol = self.protocol()
        start(protocol)
        protocol.feed(marker("location-sequence", 0))
        self.advance.side_effect = RuntimeError("simctl refused")
        with self.assertRaises(RuntimeError):
            protocol.feed(marker("location-sequence", 1, "ready"))
        with self.assertRaises(ValueError):
            protocol.feed(marker("location-sequence", 1))
        with self.assertRaises(ValueError):
            protocol.feed(marker("location-sequence", 1, "ready"))
        self.advance.assert_called_once()
        with self.assertRaises(ValueError):
            protocol.finish(0)

    def test_no_empty_skipped_failed_or_crashed_success(self):
        for variant in ("empty", "skipped", "failed", "crashed", "no-readback", "unclosed-suite"):
            with self.subTest(variant=variant):
                protocol = self.protocol("calendar-full")
                if variant == "empty":
                    with self.assertRaises(ValueError):
                        protocol.finish(0)
                    continue
                start(protocol)
                if variant == "skipped":
                    with self.assertRaises(ValueError):
                        protocol.feed(frame("testIgnored", protocol.spec.case[1]))
                    continue
                if variant != "no-readback":
                    protocol.feed(marker("calendar-full", 0))
                if variant == "failed":
                    protocol.feed(frame("testFailed", protocol.spec.case[1]))
                if variant != "unclosed-suite":
                    complete(protocol)
                with self.assertRaises(ValueError):
                    protocol.finish(1 if variant == "crashed" else 0)

    def test_wrong_case_duplicate_header_and_unbounded_output_fail(self):
        protocol = self.protocol()
        protocol.feed(frame("testSuiteStarted", "OtherClass"))
        with self.assertRaises(ValueError):
            protocol.feed(frame("testStarted", protocol.spec.case[1]))
        for bad in ("x" * 16385, f"{BUNDLE}: 0"):
            with self.assertRaises(ValueError):
                self.protocol().feed(bad)
        protocol = self.protocol()
        start(protocol)
        with self.assertRaises(ValueError):
            protocol.feed(f"{BUNDLE}: 123")


class FileAndEnvironmentTests(unittest.TestCase):
    def test_exact_one_use_acknowledgement(self):
        with tempfile.TemporaryDirectory() as directory:
            data = Path(directory).resolve()
            fixture.acknowledge(data, NONCE, 1)
            path = data / "Documents" / f"nativecmpkit-privacy-{NONCE}-1.ack"
            self.assertEqual(path.read_text(), f"{NONCE}:1")
            self.assertEqual(path.stat().st_mode & 0o777, 0o600)
            with self.assertRaises(FileExistsError):
                fixture.acknowledge(data, NONCE, 1)

    def test_acknowledgements_refuse_escape_and_invalid_step(self):
        with tempfile.TemporaryDirectory() as directory:
            data = Path(directory).resolve()
            for nonce, step in (("../../bad", 1), (NONCE, 0), (NONCE, True), (NONCE, 3)):
                with self.assertRaises(ValueError):
                    fixture.acknowledge(data, nonce, step)
            other = data / "other"
            other.mkdir()
            (data / "Documents").symlink_to(other, target_is_directory=True)
            with self.assertRaises(ValueError):
                fixture.acknowledge(data, NONCE, 1)
            self.assertEqual(list(other.iterdir()), [])

    def test_child_environment_cannot_override_scenario_or_inject_library(self):
        with patch.dict(os.environ, {"SIMCTL_CHILD_DYLD_INSERT_LIBRARIES": "secret", "SIMCTL_CHILD_NATIVECMPKIT_PRIVACY_NONCE": "bad"}):
            environment = fixture.launch_environment("calendar-write", NONCE)
        self.assertNotIn("SIMCTL_CHILD_DYLD_INSERT_LIBRARIES", environment)
        self.assertEqual(environment["SIMCTL_CHILD_NATIVECMPKIT_PRIVACY_NONCE"], NONCE)
        self.assertEqual(environment["SIMCTL_CHILD_NATIVECMPKIT_SIMCTL_PRIVACY_STATE"], "calendar-write")

    def test_external_touch_driver_requires_owned_bundle_and_uses_real_xctest_events(self):
        with self.assertRaises(ValueError):
            fixture.webview_xcui_source('foreign"); app.launch()')
        source = fixture.webview_xcui_source(BUNDLE)
        self.assertIn("thenDragTo: end", source)
        self.assertIn("play.tap()", source)
        self.assertNotIn("app.launch()", source)
        self.assertNotIn("goBack", source)


class MockSimulator:
    """Only temporary files and mocked control operations; never invokes simctl."""
    def __init__(self, root):
        self.commands = []
        self.app = root / "installed" / "NativeCmpkitLibraryTests.app"
        self.data = root / "data"
        self.data.mkdir()
        self.failure = None
        self.preexisting = False

    def execute(self, argv, *args, **kwargs):
        self.commands.append(argv)
        if self.failure and self.failure(argv):
            return result(argv, 1, err=b"Private trace must not enter receipt")
        if argv[0] == "/usr/bin/codesign":
            return result(argv, err=b"replacing existing signature" if "--sign" in argv else b"")
        operation = argv[2]
        if operation == "list":
            return result(argv, out=json.dumps({"devices": {"com.apple.CoreSimulator.SimRuntime.iOS-18-0": [
                {"udid": UDID, "state": "Booted", "isAvailable": True}]}}).encode())
        if operation == "get_app_container":
            if self.preexisting or self.app.exists():
                return result(argv, out=str(self.data if argv[-1] == "data" else self.app).encode())
            return missing(argv)
        if operation == "install":
            self.app.parent.mkdir()
            shutil.copytree(argv[-1], self.app)
        elif operation == "uninstall":
            shutil.rmtree(self.app)
        return result(argv)


class RunnerTests(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name).resolve()
        self.binary = self.root / "test.kexe"
        # Real minimal arm64 simulator Mach-O load table for existing validation.
        self.binary.write_bytes(struct.pack("<8I", 0xFEEDFACF, 0x0100000C, 0, 2, 1, 24, 0, 0) +
                                struct.pack("<6I", 0x32, 24, 7, 17 << 16, 18 << 16, 0))
        self.device = MockSimulator(self.root)
        self.patchers = [patch.object(fixture.platform, "system", return_value="Darwin"),
            patch.object(fixture.subprocess, "run", return_value=result(out=REVISION.encode())),
            patch.object(transport, "execute_control", side_effect=self.device.execute),
            patch.object(transport, "matches_installed_process", return_value=True)]
        for patcher in self.patchers:
            patcher.start()
            self.addCleanup(patcher.stop)

    def launch(self, argv, environment, protocol):
        self.assertNotIn("--terminate-running-process", argv)
        self.assertEqual(argv[-1], "--ktest_gradle_filter=" + ".".join(protocol.spec.case))
        start(protocol)
        for step in range(len(protocol.spec.steps)):
            if step:
                protocol.feed(marker(protocol.scenario_name, step, "ready", nonce=protocol.nonce))
                ack = self.device.data / "Documents" / f"nativecmpkit-privacy-{protocol.nonce}-{step}.ack"
                self.assertEqual(ack.read_text(), f"{protocol.nonce}:{step}")
                ack.unlink()
            protocol.feed(marker(protocol.scenario_name, step, nonce=protocol.nonce))
        complete(protocol)
        return 0

    def run_fixture(self, scenario="batch-resume", launch=None):
        output = self.root / "receipt.json"
        with patch.object(fixture, "stream_launch", side_effect=launch or self.launch):
            receipt = fixture.run(self.binary, UDID, scenario, output)
        self.assertEqual(receipt, json.loads(output.read_text()))
        self.assertNotIn("Private trace", output.read_text())
        return receipt

    def test_runner_binds_installed_bytes_native_readbacks_receipt_and_cleanup(self):
        original = self.binary.read_bytes()
        receipt = self.run_fixture()
        self.assertTrue(receipt["passed"])
        self.assertEqual(receipt["testcase"]["executed"], 1)
        self.assertEqual(len(receipt["observations"]), 2)
        self.assertEqual(receipt["launch_pid"], 123)
        self.assertTrue(receipt["cleanup"]["passed"])
        self.assertFalse(self.device.app.exists())
        self.assertEqual(original, self.binary.read_bytes())
        self.assertFalse(receipt["user_consent_verified"])
        self.assertFalse(receipt["settings_ui_verified"])
        self.assertTrue(any(cmd[0] == "/usr/bin/codesign" and "--verify" in cmd for cmd in self.device.commands))

    def test_all_purpose_strings_in_signed_app(self):
        def inspect(argv, environment, protocol):
            info = plistlib.loads((self.device.app / "Info.plist").read_bytes())
            for key, value in fixture.PRIVACY_INFORMATION.items():
                self.assertEqual(info[key], value)
            return self.launch(argv, environment, protocol)
        self.assertTrue(self.run_fixture("calendar-write", inspect)["passed"])

    def test_non_macho_input_never_installs(self):
        self.binary.write_bytes(b"not an executable")
        receipt = self.run_fixture()
        self.assertFalse(receipt["passed"])
        self.assertFalse(any(cmd[2] == "install" for cmd in self.device.commands if len(cmd) > 2))

    def test_existing_bundle_is_never_mutated_or_uninstalled(self):
        self.device.preexisting = True
        receipt = self.run_fixture()
        self.assertFalse(receipt["passed"])
        self.assertFalse(any(cmd[2] in {"install", "privacy", "uninstall"} for cmd in self.device.commands))

    def test_privacy_setup_error_still_resets_and_uninstalls(self):
        self.device.failure = lambda cmd: cmd[2] == "privacy" and cmd[4] == "grant"
        receipt = self.run_fixture()
        self.assertFalse(receipt["passed"])
        self.assertIsNone(receipt["testcase"])
        self.assertFalse(self.device.app.exists())
        self.assertTrue(receipt["cleanup"]["passed"])
        self.assertTrue(any("error_type" in row for row in receipt["commands"]))

    def test_killed_process_prevents_acknowledgement_and_pass(self):
        with patch.object(transport, "matches_installed_process", side_effect=[True, False]):
            receipt = self.run_fixture()
        self.assertFalse(receipt["passed"])
        self.assertEqual(len(receipt["observations"]), 1)
        self.assertFalse((self.device.data / "Documents").exists())
        self.assertFalse(self.device.app.exists())

    def test_native_failed_case_cannot_be_promoted_by_zero_launch_exit(self):
        def failed(argv, environment, protocol):
            start(protocol)
            protocol.feed(marker(protocol.scenario_name, 0, nonce=protocol.nonce))
            protocol.feed(frame("testFailed", protocol.spec.case[1]))
            complete(protocol)
            return 0
        receipt = self.run_fixture("calendar-full", failed)
        self.assertFalse(receipt["passed"])
        self.assertTrue(receipt["native_test_failed"])
        self.assertFalse(self.device.app.exists())

    def test_launch_timeout_records_failure_and_cleans_up(self):
        def timeout(*args):
            raise TimeoutError("private timeout context")
        receipt = self.run_fixture(launch=timeout)
        self.assertFalse(receipt["passed"])
        self.assertEqual(receipt["error_type"], "TimeoutError")
        self.assertFalse(self.device.app.exists())

    def test_receipt_never_overwrites_existing_file(self):
        path = self.root / "receipt.json"
        path.write_text("original")
        with self.assertRaises(FileExistsError):
            fixture.run(self.binary, UDID, "calendar-full", path)
        self.assertEqual(path.read_text(), "original")
        self.assertEqual(self.device.commands, [])

    def test_cleanup_failure_prevents_pass_even_after_native_success(self):
        self.device.failure = lambda cmd: cmd[2] == "uninstall"
        receipt = self.run_fixture("calendar-full")
        self.assertFalse(receipt["passed"])
        self.assertEqual(receipt["testcase"]["status"], "passed")
        self.assertEqual(receipt["cleanup"]["failures"], ["uninstall"])

    def test_refuses_non_apple_host_without_subprocess(self):
        with patch.object(fixture.platform, "system", return_value="Linux"), self.assertRaises(ValueError):
            fixture.run(self.binary, UDID, "calendar-full", self.root / "receipt.json")
        self.assertEqual(self.device.commands, [])


if __name__ == "__main__":
    unittest.main()
