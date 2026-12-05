#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Run the supplemental Camera tests using the shared UIKit console transport."""

import argparse
from hashlib import file_digest
import json
import os
from pathlib import Path
import platform
import plistlib
import re
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory
from uuid import uuid4

MODULE = Path(__file__).resolve().parents[1]
ROOT = MODULE.parent
sys.dont_write_bytecode = True
sys.path.insert(0, str(ROOT / "scripts/ci"))

from ios_ui_application import (APP_EXECUTABLE, NativeProtocol, TEST_ARGUMENTS, app_information,
                                control_status, execute_control, forward_application, installed_identity,
                                macho_simulator_identity, missing_app, stopped_app)

UUID = re.compile(r"[0-9A-Fa-f]{8}(?:-[0-9A-Fa-f]{4}){3}-[0-9A-Fa-f]{12}\Z")
PACKAGE = "io.github.apdelrahman1911.nativecmpkit.camerapicker."
THREADING = PACKAGE + "IosCameraThreadingTest"
OUTPUT = PACKAGE + "IosCameraOutputTest"
AUTH_BOUNDARY = PACKAGE + "IosCameraAuthorizationAndBoundaryTest"
EXPECTED = {
    (THREADING, "publicOffMainLaunchAndControlledCancellationDeliverOnMain"),
    (OUTPUT, "writeFailureCleansItsOutputBeforeDeliveringAndLeavesPriorSuccess"),
    (OUTPUT, "cancellationDuringWriteWaitsForWorkerAndCleansItsOutputWithoutDelivery"),
    (OUTPUT, "throwingSuccessCallbackKeepsItsTransferredFile"),
    (OUTPUT, "highResolution12MpEncodingRunsOffMainWithBoundedLatency"),
    (OUTPUT, "unwritableOutputDirectoryFailureCleansUpWithoutOrphanFile"),
    (AUTH_BOUNDARY, "deniedAndRestrictedCameraAuthorizationFailWithPermissionWithoutPresentingOrLeakingActiveSlot"),
    (AUTH_BOUNDARY, "throwingTerminalCallbackAtDismissalBoundaryStillReleasesOwnershipForFreshLaunch"),
}


def run(binary: Path, arguments: list[str]) -> None:
    if platform.system() != "Darwin" or platform.machine() != "arm64":
        raise RuntimeError("Camera UIKit execution requires an arm64 macOS host")
    simulator = os.environ.get("NATIVECMPKIT_UIKIT_SIMULATOR", "")
    if not UUID.fullmatch(simulator):
        raise ValueError("Supply the UUID of the owned booted simulator")
    simulator = simulator.upper()
    prefix = "--ktest_gradle_filter="
    filters = [arg.removeprefix(prefix).split(",") for arg in arguments if arg.startswith(prefix)]
    if (len(arguments) != len(TEST_ARGUMENTS) + 1 or not TEST_ARGUMENTS.issubset(arguments) or
            len(filters) != 1 or sorted(filters[0]) != sorted([THREADING, OUTPUT, AUTH_BOUNDARY])):
        raise ValueError("Select the Camera threading, output, and authorization boundary classes")
    expected_directory = MODULE / "build/bin/iosSimulatorArm64/cameraVerificationDebugTest"
    if binary.resolve().parent != expected_directory or binary.suffix != ".kexe":
        raise ValueError("Expected the linked Camera verification executable")

    def simctl(*args: str, timeout: int = 90):
        return execute_control(["/usr/bin/xcrun", "simctl", *args], timeout)

    def require_success(result: subprocess.CompletedProcess) -> None:
        if result.returncode != 0:
            raise RuntimeError(f"{result.args[:4]} failed: {control_status(result)}")

    booted = simctl("list", "devices", "booted", "--json")
    require_success(booted)
    if not any(device["udid"] == simulator and device["state"] == "Booted"
               for devices in json.loads(booted.stdout)["devices"].values() for device in devices):
        raise RuntimeError("The supplied simulator is not booted")

    identity = macho_simulator_identity(binary)
    revision = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    nonce = uuid4().hex
    bundle = f"io.github.apdelrahman1911.nativecmpkit.verification.ui.r{revision[:12]}.t{nonce}"

    def container():
        return simctl("get_app_container", simulator, bundle, "app")

    if not missing_app(container()):
        raise RuntimeError("The new Camera bundle identifier is already installed or its state is unknown")

    with TemporaryDirectory(prefix="camera-application-", dir=MODULE / "build") as work:
        app = Path(work) / "NativeCmpkitLibraryTests.app"
        app.mkdir()
        executable = app / APP_EXECUTABLE
        plist = app / "Info.plist"
        shutil.copy2(binary, executable)
        info = app_information(bundle, identity["minimum_os"])
        # The public launcher checks this key before presenting the system picker.
        info["NSPhotoLibraryUsageDescription"] = "Presents the system photo picker for a cancellation test."
        plist.write_bytes(plistlib.dumps(info))
        require_success(execute_control(["/usr/bin/codesign", "--force", "--sign", "-", str(app)]))

        def digest(path: Path) -> str:
            with path.open("rb") as stream:
                return file_digest(stream, "sha256").hexdigest()

        signed_hash, plist_hash = digest(executable), digest(plist)

        def owns_installation():
            return installed_identity(container(), bundle, signed_hash, plist_hash)

        cleanup_errors = []
        install_completed = False
        try:
            require_success(simctl("install", simulator, str(app), timeout=180))
            install_completed = True
            if not owns_installation():
                raise RuntimeError("Installed Camera app identity is unknown")
            result = forward_application(
                ["/usr/bin/xcrun", "simctl", "launch", "--console", simulator, bundle, *arguments],
                NativeProtocol(bundle_id=bundle), timeout=240,
            )
            cases = result["testcases"]
            if {(case["classname"], case["name"]) for case in cases} != EXPECTED or len(cases) != len(EXPECTED):
                raise RuntimeError(f"Incomplete or unexpected Camera test execution: {cases}")
            if any(case["status"] != "passed" for case in cases):
                raise RuntimeError(f"Camera application tests did not all pass: {cases}")
        finally:
            primary = sys.exc_info()[1]
            try:
                installed = container()
                owned = installed_identity(installed, bundle, signed_hash, plist_hash)
                if not owned and (install_completed or not missing_app(installed)):
                    raise RuntimeError("Installed Camera app identity is unknown")
            except Exception as error:
                cleanup_errors.append(error)
                owned = False
            if owned:
                try:
                    if not stopped_app(simctl("terminate", simulator, bundle)):
                        raise RuntimeError("The owned Camera app could not be stopped")
                except Exception as error:
                    cleanup_errors.append(error)
                try:
                    if not owns_installation():
                        raise RuntimeError("The installed Camera app changed during cleanup")
                    require_success(simctl("uninstall", simulator, bundle))
                    if not missing_app(container()):
                        raise RuntimeError("The owned Camera app was not removed")
                except Exception as error:
                    cleanup_errors.append(error)
            if cleanup_errors:
                if primary is None:
                    raise ExceptionGroup("Camera simulator cleanup failed", cleanup_errors)
                for error in cleanup_errors:
                    primary.add_note(f"Camera simulator cleanup: {error}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--binary", type=Path, required=True)
    options, test_arguments = parser.parse_known_args()
    run(options.binary, test_arguments)
