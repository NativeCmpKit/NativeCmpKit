#!/usr/bin/env python3
"""Bounded library instrumentation on one explicitly owned enforcing AVD.

Official SDK assets must already be installed. No package acquisition, global
AVD overwrite, physical-device selection, SELinux changes, release/publication,
or sample substitution occurs here. APKs are local build outputs, never uploaded.
The controller records engine/setup failures separately from actual JUnit cases.
API35 is the full slot; API23 camera and API33/34 media are exact finite profiles.
"""
from __future__ import annotations

import argparse
import json
import os
from pathlib import Path
import platform
import re
import shutil
import signal
import socket
import subprocess
import sys
import time
import uuid

import library_tests as lt
import runtime_context as runtime
import android_webview_heap
import android_geo_probe
import android_share_recipient
import android_camera_receiver
import android_io_documents
import android_io_remote_documents
import android_permission_demo
import android_permission_lifecycle
import android_permission_lifecycle_contract as permission_lifecycle_contract
import android_storage_probe
import android_kvm_timeline as kvm_timeline
import android_camera_developer_prerequisite as camera_developer

API = 35
PORT = 5588
SERIAL = f"emulator-{PORT}"
RESERVE_MIB = 8192
IMAGE = f"system-images;android-{API};google_apis;x86_64"


def preflight_error_origin(error: Exception, *, skip_prerequisite_require: bool = False) -> dict:
    """Public source location only; never exception text, locals or machine paths."""
    allowed = {"android_device_tests.py", "library_tests.py", "runtime_context.py",
               "android_camera_receiver.py", "android_share_recipient.py", "android_geo_probe.py", "android_io_documents.py", "android_io_remote_documents.py", "android_io_remote_routing_source_projection.py", "android_permission_demo.py", "android_permission_lifecycle.py", "android_permission_lifecycle_contract.py", "android_storage_probe.py", "android_camera_developer_prerequisite.py", "android_camera_boot_fallback.py"}
    directory = Path(__file__).resolve().parent
    origin = {"source": "unavailable", "symbol": "unavailable", "line": 0}
    frame = error.__traceback__
    while frame is not None:
        filename = Path(frame.tb_frame.f_code.co_filename)
        symbol = frame.tb_frame.f_code.co_name
        if (filename.name in allowed and filename.resolve().parent == directory and
                re.fullmatch(r"[A-Za-z_][A-Za-z0-9_]{0,127}", symbol) and 0 < frame.tb_lineno < 20000 and
                not (skip_prerequisite_require and filename.name == "android_camera_developer_prerequisite.py" and
                     symbol == "require")):
            origin = {"source": filename.name, "symbol": symbol, "line": frame.tb_lineno}
        frame = frame.tb_next
    return origin


def properties(path: Path) -> dict[str, str]:
    if not path.is_file() or path.is_symlink() or path.stat().st_size > 65536:
        raise ValueError("Expected bounded regular installed-SDK properties")
    result = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        if "=" in line and not line.lstrip().startswith("#"):
            key, value = (part.strip() for part in line.split("=", 1))
            if key in result:
                raise ValueError("Duplicate installed-SDK property")
            result[key] = value
    return result


def sdk_assets(home: Path, api_level: int = API) -> dict:
    image = properties(home / f"system-images/android-{api_level}/google_apis/x86_64/source.properties")
    emulator = properties(home / "emulator/source.properties")
    if (image.get("AndroidVersion.ApiLevel") != str(api_level) or image.get("SystemImage.Abi") != "x86_64"
            or image.get("SystemImage.TagId") != "google_apis"):
        raise ValueError("Installed image differs from the explicit selected API/google_apis/x86_64 contract")
    for revision in (image.get("Pkg.Revision"), emulator.get("Pkg.Revision")):
        if not isinstance(revision, str) or not re.fullmatch(r"[0-9]+(?:\.[0-9]+)*", revision):
            raise ValueError("Installed SDK image/emulator version was not established")
    for executable in ("platform-tools/adb", "emulator/emulator", "cmdline-tools/23.0/bin/avdmanager"):
        path = home / executable
        if not path.is_file() or not os.access(path, os.X_OK):
            raise ValueError("Required official SDK executable is not installed/executable")
    return {"system_image": f"system-images;android-{api_level};google_apis;x86_64", "api_level": str(api_level), "abi": "x86_64", "tag_id": "google_apis",
            "image_revision": image["Pkg.Revision"], "emulator_revision": emulator["Pkg.Revision"]}


def record_host_admission_refusal() -> None:
    """Read-only after-refusal observations, never a cause or permission repair."""
    facts = {"schema_version": 1, "observation_phase": "after-refusal",
             "character_device": None, "read_access": None, "write_access": None,
             "native_success_inferred": False}
    probes = (("character_device", lambda: Path("/dev/kvm").is_char_device()),
              ("read_access", lambda: os.access("/dev/kvm", os.R_OK)),
              ("write_access", lambda: os.access("/dev/kvm", os.W_OK)))
    for name, probe in probes:
        try:
            value = probe()
            facts[name] = value if type(value) is bool else None
        except Exception:
            # One unavailable observation stays null; do not invent denial.
            pass
    print("NATIVECMPKIT_ANDROID_HOST_ADMISSION " + json.dumps(facts, sort_keys=True),
          file=sys.stderr, flush=True)


def require_host() -> None:
    if platform.system() != "Linux" or platform.machine().lower() not in {"x86_64", "amd64"}:
        raise ValueError("This explicit instrumentation slot requires a Linux x64 KVM host")
    if not Path("/dev/kvm").is_char_device() or not os.access("/dev/kvm", os.R_OK | os.W_OK):
        try:
            record_host_admission_refusal()
        except Exception:
            # Diagnostic transport/probe failure cannot replace the primary refusal.
            pass
        raise ValueError("KVM is unavailable; do not silently substitute slow/unverified acceleration")


def ensure_ports_unused() -> None:
    for port in (PORT, PORT + 1):
        with socket.socket() as handle:
            # A closed emulator connection may leave TIME_WAIT after the child and
            # adb transport are gone. It is not a listener and must not block reuse.
            handle.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
            handle.bind(("127.0.0.1", port))


def wait_for_owned_ports_release(timeout: float = 30.0) -> bool:
    deadline = time.monotonic() + timeout
    while True:
        try:
            ensure_ports_unused()
            return True
        except OSError:
            if time.monotonic() >= deadline:
                return False
            time.sleep(0.2)


def adb(home: Path, *arguments: str, timeout: int = 10) -> str:
    result = subprocess.run([str(home / "platform-tools/adb"), *arguments], capture_output=True,
                            text=True, timeout=timeout, check=True)
    return result.stdout.strip()


def avd_name(home: Path) -> str:
    lines = adb(home, "-s", SERIAL, "emu", "avd", "name").splitlines()
    if len(lines) != 2 or lines[1] != "OK":
        raise ValueError("Explicit emulator AVD ownership could not be established")
    return lines[0]


def wait_for_owned_transport_removal(home: Path, timeout: int = 30) -> bool:
    """Observe disappearance after this controller's verified graceful shutdown.

    No adb restart, device removal, foreign-device selection or mutating fallback.
    The owned serial may briefly remain in adb's table after its process exits.
    """
    started = time.monotonic()
    while time.monotonic() - started < timeout:
        rows = adb(home, "devices").splitlines()
        if rows == ["List of devices attached"]:
            return True
        if (len(rows) != 2 or rows[0] != "List of devices attached" or
                rows[1] not in {SERIAL + "\toffline", SERIAL + "\tdevice"}):
            raise ValueError("Unexpected device table after the owned emulator exited")
        time.sleep(0.2)
    return False


def wait_for_owned_boot(home: Path, process: subprocess.Popen, name: str, root: Path,
                        timeout: int = 360, *, api_level: int = API) -> dict:
    started = time.monotonic()
    while time.monotonic() - started < timeout:
        if process.poll() is not None:
            raise RuntimeError("Owned emulator exited before verified boot")
        if shutil.disk_usage(root).free < RESERVE_MIB * 1024 * 1024:
            raise RuntimeError("Disk reserve reached during emulator boot")
        try:
            boot = adb(home, "-s", SERIAL, "shell", "getprop", "sys.boot_completed")
        except subprocess.SubprocessError:
            boot = ""
        if boot == "1":
            if avd_name(home) != name:
                raise ValueError("Do not test or terminate an emulator that is not this controller's AVD")
            values = {key: adb(home, "-s", SERIAL, "shell", "getprop", prop) for key, prop in
                      (("api_level", "ro.build.version.sdk"), ("release", "ro.build.version.release"),
                       ("abi", "ro.product.cpu.abi"), ("boot_completed", "sys.boot_completed"))}
            values["selinux"] = adb(home, "-s", SERIAL, "shell", "getenforce")
            identity = runtime.parse_android_emulator(SERIAL, values)
            if identity["api_level"] != str(api_level) or identity["abi"] != "x86_64":
                raise ValueError("Booted emulator differs from the selected SDK image")
            return identity
        time.sleep(2)
    raise TimeoutError("Owned emulator did not establish verified boot within the bound")


def stop_owned_emulator(home: Path, process: subprocess.Popen, name: str, verified: bool) -> dict:
    result = {"requested_at_utc": lt.utc_now(), "graceful_kill_requested": False, "forced_owned_group": False}
    if process.poll() is None and verified:
        try:
            if avd_name(home) == name:
                adb(home, "-s", SERIAL, "emu", "kill")
                result["graceful_kill_requested"] = True
            else:
                result["ownership_error"] = "AVD name changed; never send kill to the foreign serial"
        except (OSError, ValueError, subprocess.SubprocessError):
            result["graceful_shutdown_error"] = "Unable to re-establish ownership and request native shutdown"
    try:
        process.wait(timeout=60)
    except subprocess.TimeoutExpired:
        lt.terminate_owned(process)
        result["forced_owned_group"] = True
    result["exit_code"] = process.returncode
    result["clean_shutdown"] = (result["exit_code"] == 0 and result["graceful_kill_requested"]
                                and not result["forced_owned_group"] and not result.get("ownership_error")
                                and not result.get("graceful_shutdown_error"))
    result["finished_at_utc"] = lt.utc_now()
    return result


def _run(root: Path, relative: str, only_modules: tuple[str, ...] | None = None, *, focus: str | None = None, api_level: int = API) -> dict:
    if focus in lt.ANDROID_IO_REMOTE_FOCUSES or focus in permission_lifecycle_contract.FOCUSES:
        validate_api_selection(api_level, only_modules, focus)  # Direct calls cannot expand the remote or lifecycle route.
    # One fresh internal source admission before output or SDK lookup, including direct calls.
    # The public pre-host admission is intentionally independent; no caller-trusted/cached plan.
    focus_options = {"focus": focus} if focus is not None else {}
    plan = lt.plan(root, "android-device", only_modules=only_modules, **focus_options)
    output = lt.safe_path(root, relative)
    base = root / "build/ci-verification"
    if output == base or not output.is_relative_to(base) or output.exists():
        raise ValueError("Use a new dedicated output directory strictly below build/ci-verification")
    home_value = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if not home_value:
        raise ValueError("Use the explicitly configured official Android SDK")
    home = Path(home_value)
    # Reject an invalid authored source selection before even diagnostic output.
    # Other profiles retain their original no-output-on-preflight-refusal contract.
    camera_developer_required = camera_developer.is_required(api_level, only_modules, focus)
    io_documents_required = lt.android_io_documents_required(plan)
    remote_documents_required = lt.android_io_remote_documents_required(plan)
    permission_demo_required = lt.android_permission_demo_required(plan)
    permission_lifecycle_required = lt.android_permission_lifecycle_required(plan)
    storage_required = lt.android_storage_probe_required(plan)
    diagnostics = focus in lt.ANDROID_CAMERA_FOCUSES or focus in {*lt.content_policy.ANDROID_FOCUSES, lt.ANDROID_IO_PROVIDER_FOCUS, lt.ANDROID_IO_UNAVAILABLE_FOCUS, lt.ANDROID_IO_DEFAULT_DECODE_FOCUS, lt.ANDROID_IO_REFERENCE_FOCUS, lt.ANDROID_IO_NAMED_SYSTEM_FOCUS, "android-io-named-external-storage"} or permission_demo_required or permission_lifecycle_required or storage_required or remote_documents_required
    if diagnostics:
        output.mkdir(parents=True)
    preflight = {"api_level": api_level, "status": "running", "stage": "sdk-assets",
                 "raw_device_tables_paths_or_exception_bodies_uploaded": False,
                 "native_success_inferred": False}
    def checkpoint(**values):
        preflight.update(**values)
        if diagnostics:
            lt.write_json(output / "preflight.json", preflight)
    try:
        checkpoint()
        assets = sdk_assets(home, **({"api_level": api_level} if api_level != API else {}))
        checkpoint(stage="unoccupied-owned-ports")
        ensure_ports_unused()
        checkpoint(stage="empty-device-table")
        # Never print personal serials or select an existing device as a fallback.
        if adb(home, "devices").splitlines() != ["List of devices attached"]:
            raise ValueError("Existing device table is nonempty; refuse unrelated/personal devices")
        checkpoint(stage="clean-runtime")
        context = runtime.capture(expected_arch="x64", android_package="android-37.0", require_clean=True)
        before = lt.snapshot_inputs(root)
        checkpoint(stage="complete", status="passed")
    except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as error:
        checkpoint(status="failed", exception_class=type(error).__name__, error_origin=preflight_error_origin(error))
        raise
    if not diagnostics:
        output.mkdir(parents=True)
    lt.write_json(output / "inputs-before.json", before)
    lt.write_json(output / "runtime-host.json", context)
    lt.write_json(output / "sdk-assets.json", assets)
    name = f"nativecmpkit-api{api_level}-" + uuid.uuid4().hex[:12]
    env = os.environ.copy()
    env.update(ANDROID_AVD_HOME=str(output / "avd"), ANDROID_EMULATOR_HOME=str(output / "avd"),
               ANDROID_USER_HOME=str(output / "android-user"), ANDROID_SERIAL=SERIAL)
    if not camera_developer_required and not remote_documents_required:
        (output / "avd").mkdir()
        (output / "android-user").mkdir(mode=0o700 if permission_lifecycle_required else 0o777)
    if io_documents_required or permission_demo_required or permission_lifecycle_required or storage_required or remote_documents_required:
        # This is an actual assembly-only command: no connected task or helper
        # instrumentation bit can exist before the helper identity passes.
        assemble = lt.gradle_command("android-device", plan, android_serial=SERIAL, root=root, for_assembly=True)
    else:
        connected = lt.gradle_command("android-device", plan, android_serial=SERIAL)
        assemble = connected[:-len(plan["expected"])] + [item["project"] + ":assembleAndroidDeviceTest" for item in plan["expected"]]
    create = [str(home / "cmdline-tools/23.0/bin/avdmanager"), "create", "avd", "--name", name,
              "--package", assets["system_image"], "--device", "Nexus 5" if api_level == 23 else "pixel_6", "--force"]
    launch = [str(home / "emulator/emulator"), "-avd", name, "-port", str(PORT), "-no-window", "-no-snapshot",
              "-no-audio", "-no-boot-anim", "-gpu", "swiftshader_indirect", "-accel", "on", "-memory", "2048",
              "-cores", "2", "-camera-back", "emulated" if lt.android_camera_receiver_required(plan) else "none", "-camera-front", "none"]
    lt.write_json(output / "plan.json", {"source_revision": context["source_revision"], "api_level": api_level,
                  "serial": SERIAL, "avd_name": name, "assembly_command": assemble, "create_avd_command": create,
                  "launch_command": launch, "source_suite": plan, "reserve_mib": RESERVE_MIB,
                  "scope": f"Explicit API{api_level} software-GPU/KVM library instrumentation; no physical-device/system-camera UX or complete minimum-platform certification"})
    result = {"source_revision": context["source_revision"], "source_tree_dirty": context["source_tree_dirty"],
              "started_at_utc": lt.utc_now(), "setup_stages": {}, "test_suite_passed": False,
              "complete_suite_requested": plan["complete_suite_requested"],
              "explicit_module_subset": plan["explicit_module_subset"],
              "test_bearing_modules_not_requested": plan["test_bearing_modules_not_requested"],
              "finite_only_device_modules_not_requested": plan.get("finite_only_device_modules_not_requested", []),
              "packages_published": False, "release_readiness_certified": False}
    if focus is not None:
        result["explicit_test_focus"] = focus
    process = None
    guest = None
    developer = None
    heap = None
    geo_probe = None
    share_recipient = None
    share_documents = None
    camera_receiver = None
    io_documents = None
    remote_io_documents = None
    permission_demo = None
    permission_lifecycle = None
    storage_probe = None
    verified = False
    log = None
    deferred_api23_assembly = diagnostics and api_level == 23
    if deferred_api23_assembly:
        result["reporter_compile_deferred_until_receiver_byte_identity"] = True
    if remote_documents_required:
        result["reporter_compile_deferred_until_remote_io_documents_identity"] = True
    if io_documents_required:
        result["reporter_compile_deferred_until_io_documents_identity"] = True
    if permission_demo_required:
        result["reporter_compile_deferred_until_permission_demo_identity"] = True
    if permission_lifecycle_required:
        result["reporter_compile_deferred_until_permission_lifecycle_identity"] = True
    if storage_required:
        result["reporter_compile_deferred_until_storage_identity"] = True
    if camera_developer_required:
        result["reporter_compile_deferred_until_camera_read_only_prerequisite"] = True
    try:
        if camera_developer_required or remote_documents_required:
            # Assign the exclusive owner before creating either root so partial
            # setup failures enter the same signal-protected disposal path.
            guest = camera_developer.OwnedFreshGuest(root, output, name, env)
            guest.create()
        stages = (("apk-assembly", assemble, 900), ("owned-avd-create", create, 120))
        if lt.android_camera_receiver_required(plan):
            # Validate the finite camera's real SDK device profile before a costly APK
            # compilation. Only sole Dont-keep may then boot for read-only original
            # capture before assembly; every other profile keeps its existing order.
            stages = stages[::-1]
        if deferred_api23_assembly or io_documents_required or permission_demo_required or permission_lifecycle_required or storage_required or remote_documents_required or camera_developer_required:
            # An IO helper/source/APK/signature/manifest refusal or a
            # minimum-only receiver/package-path refusal must not waste a full
            # library APK compilation. Both APKs still use the exact private key
            # environment, and the reporter/native suite cannot run without a
            # successfully byte-identified receiver and actual enforcing boot.
            stages = tuple(item for item in stages if item[0] != "apk-assembly")
        for stage, command, timeout in stages:
            execution = lt.execute(root, command, output / (stage + ".log"), timeout, RESERVE_MIB, env=env)
            result["setup_stages"][stage] = execution
            if execution["exit_code"] != 0 or execution.get("stop_reason"):
                raise RuntimeError("Setup failed before any device test execution")
            if stage == "owned-avd-create" and guest is not None:
                try:
                    guest.capture_avd(home)
                except (OSError, ValueError, RuntimeError, TimeoutError, subprocess.SubprocessError, KeyboardInterrupt) as error:
                    # Additional bounded source-only caller facts; keep the original
                    # innermost controller_error_origin and primary failure intact.
                    try:
                        result["remote_guest_capture_error_origin" if remote_documents_required else "camera_guest_capture_error_origin"] = preflight_error_origin(
                            error, skip_prerequisite_require=True)
                    except (OSError, ValueError, RuntimeError, TimeoutError, subprocess.SubprocessError, KeyboardInterrupt):
                        result["remote_guest_capture_error_origin" if remote_documents_required else "camera_guest_capture_error_origin"] = {
                            "source": "unavailable", "symbol": "unavailable", "line": 0}
                    raise
        log = (output / "emulator.log").open("w", encoding="utf-8")
        if guest is not None:
            guest.before_launch()
        process = subprocess.Popen(launch, cwd=root, env=env, stdout=log, stderr=subprocess.STDOUT, start_new_session=True)
        if guest is not None:
            guest.attach(process)
        lt.write_json(output / "launch.json", {"pid": process.pid, "serial": SERIAL, "avd_name": name,
                      "observed_utc": lt.utc_now(), "ownership": "Popen child in its own process group; no guessed existing process"})
        identity = wait_for_owned_boot(home, process, name, root, **({"api_level": api_level} if api_level != API else {}))
        verified = True
        lt.write_json(output / "boot.json", identity)
        if guest is not None and camera_developer_required:
            # Read-only original custody may fail fast on this already-owned booted
            # guest. No helper install, master write, reporter dispatch or native
            # success precedes the unchanged actual reporter assembly and revalidation.
            developer = camera_developer.OwnedDeveloperPrerequisite(root, output, home, SERIAL, guest)
            # HOME resolution is not proof that Android's asynchronous boot
            # FallbackHome has left the complete Settings Activity hierarchy.
            # This read-only wait cannot replace the original strict capture.
            from android_camera_boot_fallback import wait_for_owned_boot_handoff
            result["camera_boot_handoff_preflight"] = wait_for_owned_boot_handoff(developer)
            result["camera_developer_prerequisite"] = developer.capture_before_reporter()
            try:
                execution = lt.execute(root, assemble, output / "apk-assembly.log", 900, RESERVE_MIB, env=env)
                result["setup_stages"]["apk-assembly"] = execution
                if execution["exit_code"] != 0 or execution.get("stop_reason"):
                    raise RuntimeError("Reporter setup failed before any Dont-keep device test execution")
                developer.record_reporter_assembly_success(execution)
            except (OSError, ValueError, RuntimeError, TimeoutError, subprocess.SubprocessError, KeyboardInterrupt) as error:
                try:
                    developer.record_reporter_assembly_failure(error)
                except BaseException:
                    pass  # Keep the original compile/publication refusal; running/failed can never admit native.
                raise
            result["camera_developer_prerequisite"] = developer.prepare()
        if lt.android_geo_probe_required(plan):
            geo_probe = android_geo_probe.OwnedGeoProbe(root, output, home, SERIAL,
                lambda: process.poll() is None and avd_name(home) == name, environment=env)
            result["geo_probe"] = geo_probe.prepare()
        if lt.android_share_recipient_required(plan):
            share_documents = android_share_recipient.OwnedShareDocuments(root, output, home, SERIAL,
                lambda: process.poll() is None and avd_name(home) == name, environment=env)
            result["share_documents"] = share_documents.prepare()
            share_recipient = android_share_recipient.OwnedShareRecipient(root, output, home, SERIAL,
                lambda: process.poll() is None and avd_name(home) == name, environment=env)
            result["share_recipient"] = share_recipient.prepare()
        if lt.android_camera_receiver_required(plan):
            camera_receiver = android_camera_receiver.OwnedCameraReceiver(root, output, home, SERIAL,
                lambda: process.poll() is None and avd_name(home) == name, environment=env, api_level=api_level)
            if developer is not None:
                developer.mark_receiver_prepare()
            result["camera_receiver"] = camera_receiver.prepare()
            if deferred_api23_assembly:
                execution = lt.execute(root, assemble, output / "apk-assembly.log", 900, RESERVE_MIB, env=env)
                result["setup_stages"]["apk-assembly"] = execution
                if execution["exit_code"] != 0 or execution.get("stop_reason"):
                    raise RuntimeError("Reporter setup failed before any device test execution")
        if remote_documents_required:
            # Assign the owner before prepare so every partial source/APK/install failure reaches close.
            remote_io_documents = android_io_remote_documents.OwnedRemoteIoDocuments(root, output, home, SERIAL,
                lambda: process.poll() is None and avd_name(home) == name, environment=env)
            result["remote_io_documents"] = remote_io_documents.prepare()
            android_io_remote_documents.validate_prepared_receipt(result["remote_io_documents"],
                plan["android_io_remote_documents"]["source_contract"])
            execution = lt.execute(root, assemble, output / "apk-assembly.log", 900, RESERVE_MIB, env=env)
            result["setup_stages"]["apk-assembly"] = execution
            if execution["exit_code"] != 0 or execution.get("stop_reason"):
                raise RuntimeError("Reporter setup failed before any controlled remote IO native execution")
            if android_io_remote_documents.source_contract(root) != plan["android_io_remote_documents"]["source_contract"]:
                raise ValueError("Remote exact source map changed during reporter compilation")
        if lt.android_io_documents_required(plan):
            io_documents = android_io_documents.OwnedIoDocuments(root, output, home, SERIAL,
                lambda: process.poll() is None and avd_name(home) == name, environment=env)
            result["io_documents"] = io_documents.prepare()
            android_io_documents.validate_prepared_receipt(result["io_documents"],
                plan["android_io_documents"]["source_contract"])
            # Every actual helper identity/permission/service-source guard must
            # pass before the costly reporter compile and any native task.
            if not permission_demo_required:
                execution = lt.execute(root, assemble, output / "apk-assembly.log", 900, RESERVE_MIB, env=env)
                result["setup_stages"]["apk-assembly"] = execution
                if execution["exit_code"] != 0 or execution.get("stop_reason"):
                    raise RuntimeError("Reporter setup failed before any IO device test execution")
        if permission_lifecycle_required:
            # Keep the owner before prepare: failed source/APK/signature/install still enters identity-safe close.
            permission_lifecycle = android_permission_lifecycle.OwnedPermissionLifecycle(root, output, home, SERIAL,
                lambda: process.poll() is None and avd_name(home) == name, environment=env, api_level=api_level, focus=focus)
            result["permission_lifecycle"] = permission_lifecycle.prepare()
            permission_lifecycle_contract.validate_prepared_receipt(result["permission_lifecycle"],
                plan["android_permission_lifecycle"]["source_contract"], api_level, focus=focus)
            execution = lt.execute(root, assemble, output / "apk-assembly.log", 900, RESERVE_MIB, env=env)
            result["setup_stages"]["apk-assembly"] = execution
            if execution["exit_code"] != 0 or execution.get("stop_reason"):
                raise RuntimeError("Reporter setup failed before any permission lifecycle native execution")
            if permission_lifecycle_contract.source_contract(root) != plan["android_permission_lifecycle"]["source_contract"]:
                raise ValueError("Permission lifecycle source map changed during reporter compilation")
        if permission_demo_required:
            permission_demo = android_permission_demo.OwnedPermissionDemo(root, output, home, SERIAL,
                lambda: process.poll() is None and avd_name(home) == name, environment=env, api_level=api_level)
            result["permission_demo"] = permission_demo.prepare()
            android_permission_demo.validate_prepared_receipt(result["permission_demo"],
                plan["android_permission_demo"]["source_contract"], api_level)
            execution = lt.execute(root, assemble, output / "apk-assembly.log", 900, RESERVE_MIB, env=env)
            result["setup_stages"]["apk-assembly"] = execution
            if execution["exit_code"] != 0 or execution.get("stop_reason"):
                raise RuntimeError("Reporter setup failed before any permission device test execution")
        if storage_required:
            storage_probe = android_storage_probe.OwnedStorageProbe(root, output, home, SERIAL,
                lambda: process.poll() is None and avd_name(home) == name, environment=env, profile=focus)
            result["storage_probe"] = storage_probe.prepare()
            android_storage_probe.validate_prepared_receipt(result["storage_probe"],
                plan["android_storage_probe"]["source_contract"], require_reporter=False)
            execution = lt.execute(root, assemble, output / "apk-assembly.log", 900, RESERVE_MIB, env=env)
            result["setup_stages"]["apk-assembly"] = execution
            if execution["exit_code"] != 0 or execution.get("stop_reason"):
                raise RuntimeError("Reporter setup failed before any finite storage device execution")
            result["storage_probe"] = storage_probe.prepare_reporter()
        if focus == lt.WEBVIEW_ANDROID_MEDIA_FOCUS:
            heap = android_webview_heap.OwnedHeap(root, output, home, SERIAL, process, name, avd_name)
            heap.prepare().start()
        if developer is not None:
            developer.mark_reporter_dispatch()
        receipt = lt.run(root, "android-device", (output / "library").relative_to(root).as_posix(),
                         None, 1800, RESERVE_MIB, android_serial=SERIAL,
                         android_user_home=(output / "android-user").relative_to(root).as_posix(),
                         only_modules=only_modules,
                         **({"android_io_documents_receipt": dict(io_documents.receipt)} if io_documents is not None else {}),
                         **({"android_io_remote_documents_receipt": dict(remote_io_documents.receipt)} if remote_io_documents is not None else {}),
                         **({"android_permission_demo_receipt": dict(permission_demo.receipt)} if permission_demo is not None else {}),
                         **({"android_permission_lifecycle_receipt": dict(permission_lifecycle.receipt)} if permission_lifecycle is not None else {}),
                         **({"android_storage_probe_receipt": dict(storage_probe.receipt)} if storage_probe is not None else {}),
                         **focus_options)
        result["test_suite_passed"] = receipt["passed"]
        if focus in lt.ANDROID_CAMERA_FOCUSES and any(item.get("reports") for item in receipt.get("modules", [])):
            result["camera_fresh_reports"] = android_camera_receiver.archive_focused_reports(root, output, receipt, plan)
        result["test_totals"] = receipt["totals"]
    except (OSError, ValueError, RuntimeError, TimeoutError, subprocess.SubprocessError, KeyboardInterrupt) as error:
        result["controller_error"] = type(error).__name__
        if diagnostics:
            result["controller_error_origin"] = preflight_error_origin(error)
        if camera_developer_required:
            try:
                from android_camera_recents_observation import recents_refusal
                observation = recents_refusal(error)
                if observation is not None:
                    result["camera_recents_refusal"] = observation
            except BaseException:
                pass  # Optional returned-query facts never replace failure or owned cleanup.
        # Keep the owned logs, not arbitrary exception bodies/environment values.
    finally:
        # A repeated termination signal must not interrupt owned-engine cleanup
        # and leave no receipt. Cleanup remains bounded by stop_owned_emulator.
        previous_handlers = {}
        if __name__ == "__main__":
            for number in (signal.SIGINT, signal.SIGTERM):
                previous_handlers[number] = signal.signal(number, signal.SIG_IGN)
        try:
            try:
                if heap is not None:
                    try:
                        result["heap_diagnostics"] = heap.close()
                    except (OSError, ValueError, subprocess.SubprocessError) as error:
                        result["heap_diagnostics"] = {"clean_monitor_shutdown": False, "capture_error": type(error).__name__}
                if geo_probe is not None:
                    try:
                        result["geo_probe"] = geo_probe.close()
                    except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as error:
                        result["geo_probe"] = {"owned_probe_removed": False, "cleanup_error": type(error).__name__}
                if share_recipient is not None:
                    try:
                        result["share_recipient"] = share_recipient.close()
                    except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as error:
                        result["share_recipient"] = {"owned_recipient_removed": False, "cleanup_error": type(error).__name__}
                if camera_receiver is not None:
                    try:
                        result["camera_receiver"] = camera_receiver.close()
                    except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as error:
                        result["camera_receiver"] = dict(camera_receiver.receipt) | {
                            "owned_recipient_removed": False, "cleanup_error": type(error).__name__}
                        result["camera_receiver_cleanup_error_origin"] = preflight_error_origin(error)
                if developer is not None:
                    try:
                        developer.record_receiver_cleanup(result.get("camera_receiver"))
                        result["camera_developer_prerequisite"] = developer.close()
                    except (OSError, ValueError, RuntimeError, TimeoutError, subprocess.SubprocessError, KeyboardInterrupt) as error:
                        result["camera_developer_prerequisite"] = dict(developer.receipt) | {
                            "cleanup_status": "failed", "cleanup_error": type(error).__name__}
                        result["camera_developer_cleanup_error_origin"] = preflight_error_origin(error)
                if storage_probe is not None:
                    try:
                        result["storage_probe"] = storage_probe.close()
                    except (OSError, ValueError, RuntimeError, TimeoutError, subprocess.SubprocessError, KeyboardInterrupt) as error:
                        result["storage_probe"] = dict(storage_probe.receipt) | {
                            "cleanup_status": "failed", "owned_recipient_removed": False, "cleanup_error": type(error).__name__}
                        result["storage_probe_cleanup_error_origin"] = preflight_error_origin(error)
                if remote_io_documents is not None:
                    try:
                        result["remote_io_documents"] = remote_io_documents.close()
                    except (OSError, ValueError, RuntimeError, TimeoutError, subprocess.SubprocessError, KeyboardInterrupt) as error:
                        result["remote_io_documents"] = dict(remote_io_documents.receipt) | {
                            "cleanup_status": "failed", "owned_recipient_removed": False, "cleanup_error": type(error).__name__}
                        result["remote_io_documents_cleanup_error_origin"] = preflight_error_origin(error)
                if io_documents is not None:
                    try:
                        result["io_documents"] = io_documents.close()
                    except (OSError, ValueError, RuntimeError, TimeoutError, subprocess.SubprocessError, KeyboardInterrupt) as error:
                        # Preserve preparation/APK/source facts, including a
                        # failed prepare, instead of laundering it to green.
                        result["io_documents"] = dict(io_documents.receipt) | {
                            "cleanup_status": "failed", "owned_recipient_removed": False, "cleanup_error": type(error).__name__}
                        result["io_documents_cleanup_error_origin"] = preflight_error_origin(error)
                if permission_lifecycle is not None:
                    try:
                        result["permission_lifecycle"] = permission_lifecycle.close()
                    except (OSError, ValueError, RuntimeError, TimeoutError, subprocess.SubprocessError, KeyboardInterrupt) as error:
                        result["permission_lifecycle"] = dict(permission_lifecycle.receipt) | {
                            "cleanup_status": "failed", "owned_recipient_removed": False, "cleanup_error": type(error).__name__}
                        result["permission_lifecycle_cleanup_error_origin"] = preflight_error_origin(error)
                if permission_demo is not None:
                    try:
                        result["permission_demo"] = permission_demo.close()
                    except (OSError, ValueError, RuntimeError, TimeoutError, subprocess.SubprocessError, KeyboardInterrupt) as error:
                        result["permission_demo"] = dict(permission_demo.receipt) | {
                            "cleanup_status": "failed", "owned_recipient_removed": False, "cleanup_error": type(error).__name__}
                        result["permission_demo_cleanup_error_origin"] = preflight_error_origin(error)
                if share_documents is not None:
                    try:
                        result["share_documents"] = share_documents.close()
                    except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as error:
                        result["share_documents"] = {"owned_recipient_removed": False, "cleanup_error": type(error).__name__}
            finally:
                if process is not None:
                    shutdown_verified = verified
                    guest_owner_error = False
                    if guest is not None and process.poll() is None:
                        try:
                            guest.verify_live()
                        except (OSError, ValueError, RuntimeError, subprocess.SubprocessError):
                            # No guest IPC on lost ownership; existing host-child
                            # cleanup remains owned and can never pass as graceful.
                            shutdown_verified = False
                            guest_owner_error = True
                    result["emulator_shutdown"] = stop_owned_emulator(home, process, name, shutdown_verified)
                    if guest_owner_error:
                        result["emulator_shutdown"].update(clean_shutdown=False, guest_owner_error=True)
                    if process.poll() is not None:
                        # Every sequential focus owns this lifecycle, including Share
                        # and WebView (which have no camera/permission helper lease).
                        removed = wait_for_owned_transport_removal(home)
                        ports_released = wait_for_owned_ports_release()
                        result["emulator_shutdown"].update(
                            owned_adb_transport_removed=removed,
                            owned_ports_released=ports_released,
                            clean_shutdown=(result["emulator_shutdown"].get("clean_shutdown") is True
                                            and removed and ports_released))

        except (OSError, ValueError, RuntimeError, subprocess.SubprocessError):
            if camera_developer_required:
                # Do not replace prior/partial reboot/app/engine observations.
                result["emulator_shutdown"] = dict(result.get("emulator_shutdown", {})) | {
                    "clean_shutdown": False, "controller_cleanup_error": True}
            else:
                result["emulator_shutdown"] = {"clean_shutdown": False, "controller_cleanup_error": True}
        finally:
            if guest is not None:
                try:
                    result["remote_guest_disposal" if remote_documents_required else "camera_guest_disposal"] = guest.dispose(
                        engine_exited=process is not None and process.poll() is not None,
                        transport_absent=result.get("emulator_shutdown", {}).get("owned_adb_transport_removed") is True,
                        clean_shutdown=result.get("emulator_shutdown", {}).get("clean_shutdown") is True)
                except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as error:
                    result["remote_guest_disposal" if remote_documents_required else "camera_guest_disposal"] = dict(guest.receipt) | {
                        "disposal_status": "failed", "disposal_error": type(error).__name__}
            if log is not None:
                log.close()
            for number, handler in previous_handlers.items():
                signal.signal(number, handler)
        try:
            after = lt.snapshot_inputs(root)
            lt.write_json(output / "inputs-after.json", after)
            result["changed_inputs"] = sorted(k for k in set(before) | set(after) if before.get(k) != after.get(k))
            result["source_revision_after"] = lt.git_revision(root)
            result["source_unchanged"] = not result["changed_inputs"] and result["source_revision_after"] == context["source_revision"]
        except (OSError, ValueError, subprocess.SubprocessError):
            result["source_unchanged"] = False
        if permission_lifecycle_required:
            try:
                result["permission_lifecycle_source_unchanged_after_cleanup"] = (
                    permission_lifecycle_contract.source_contract(root) == plan["android_permission_lifecycle"]["source_contract"])
            except (OSError, ValueError, UnicodeError):
                result["permission_lifecycle_source_unchanged_after_cleanup"] = False
        if remote_documents_required:
            try:
                result["remote_source_unchanged_after_cleanup"] = (
                    android_io_remote_documents.source_contract(root) == plan["android_io_remote_documents"]["source_contract"])
            except (OSError, ValueError, UnicodeError):
                result["remote_source_unchanged_after_cleanup"] = False
        result["passed"] = (result["test_suite_passed"] and result["source_unchanged"]
                            and result.get("emulator_shutdown", {}).get("clean_shutdown") is True
                            and not result.get("controller_error") and
                            (not camera_developer_required or camera_developer.accepted(
                                result.get("camera_developer_prerequisite", {}), result.get("camera_guest_disposal", {}))) and
                            (heap is None or (result.get("heap_diagnostics", {}).get("clean_monitor_shutdown") is True and
                             not result["heap_diagnostics"].get("capture_error"))) and
                            (geo_probe is None or (result.get("geo_probe", {}).get("owned_probe_removed") is True and
                             not result["geo_probe"].get("cleanup_error"))) and
                            (share_recipient is None or (result.get("share_recipient", {}).get("owned_recipient_removed") is True and
                             not result["share_recipient"].get("cleanup_error"))) and
                            (share_documents is None or (result.get("share_documents", {}).get("owned_recipient_removed") is True and
                             not result["share_documents"].get("cleanup_error"))) and
                            (camera_receiver is None or (result.get("camera_receiver", {}).get("owned_recipient_removed") is True and
                             not result["camera_receiver"].get("cleanup_error"))) and
                            (not permission_lifecycle_required or (result.get("permission_lifecycle_source_unchanged_after_cleanup") is True and
                             result.get("permission_lifecycle", {}).get("prepare_status") == "passed" and
                             result["permission_lifecycle"].get("cleanup_status") == "passed" and
                             result["permission_lifecycle"].get("owned_recipient_removed") is True and
                             not result["permission_lifecycle"].get("prepare_error") and not result["permission_lifecycle"].get("cleanup_error"))) and
                            (not permission_demo_required or (result.get("permission_demo", {}).get("prepare_status") == "passed" and
                             result["permission_demo"].get("cleanup_status") == "passed" and
                             result["permission_demo"].get("owned_recipient_removed") is True and
                             not result["permission_demo"].get("prepare_error") and not result["permission_demo"].get("cleanup_error"))) and
                            (not storage_required or (result.get("storage_probe", {}).get("prepare_status") == "passed" and
                             result["storage_probe"].get("cleanup_status") == "passed" and
                             result["storage_probe"].get("owned_recipient_removed") is True and
                             not result["storage_probe"].get("prepare_error") and not result["storage_probe"].get("reporter_prepare_error") and
                             not result["storage_probe"].get("cleanup_error"))) and
                            (not remote_documents_required or (result.get("remote_source_unchanged_after_cleanup") is True and
                             result.get("remote_io_documents", {}).get("prepare_status") == "passed" and
                             result["remote_io_documents"].get("cleanup_status") == "passed" and
                             result["remote_io_documents"].get("owned_recipient_removed") is True and
                             not result["remote_io_documents"].get("prepare_error") and not result["remote_io_documents"].get("cleanup_error") and
                             result.get("remote_guest_disposal", {}).get("disposal_status") == "passed" and
                             result["remote_guest_disposal"].get("roots_absent") is True and
                             result["remote_guest_disposal"].get("identity_confined_disposal") is True and
                             not result["remote_guest_disposal"].get("errors"))) and
                            (not io_documents_required or (result.get("io_documents", {}).get("prepare_status") == "passed" and
                             result["io_documents"].get("cleanup_status") == "passed" and
                             result["io_documents"].get("owned_recipient_removed") is True and
                             not result["io_documents"].get("prepare_error") and not result["io_documents"].get("cleanup_error"))))
        result["finished_at_utc"] = lt.utc_now()
        lt.write_json(output / "controller.json", result)
    return result


def validate_api_selection(api_level: int, modules: tuple[str, ...] | None, focus: str | None) -> None:
    lt.camera_callback.validate_discovery("android-device", modules, focus, lt.ANDROID_CAMERA_FOCUSES)
    if focus == lt.camera_callback.FOCUS:
        lt.camera_callback.validate_api(api_level, modules)
        return
    if focus in lt.content_policy.ANDROID_FOCUSES:
        if type(api_level) is not int or api_level != 35 or modules != ("nativecmpkit-webview",):
            raise ValueError("Content-policy NEW4 plus affected saver1 requires exact API35 nativecmpkit-webview only")
        return
    if focus in permission_lifecycle_contract.FOCUSES:
        permission_lifecycle_contract.validate_request(api_level, modules, focus)
        return
    if focus in lt.ANDROID_IO_REMOTE_FOCUSES:
        if type(api_level) is not int or api_level != 35 or modules != ("nativecmpkit-io",):
            raise ValueError("Controlled remote IO requires exact integer API35 nativecmpkit-io-only focus")
        return
    if focus in (lt.ANDROID_IO_NAMED_SYSTEM_FOCUS, "android-io-named-external-storage"):
        if type(api_level) is not int or api_level != 35 or modules != ("nativecmpkit-io",):
            raise ValueError("Named local system providers require the exact API35 nativecmpkit-io-only selector")
        return
    if focus == lt.ANDROID_IO_UNAVAILABLE_FOCUS:
        if type(api_level) is not int or api_level != 35 or modules != ("nativecmpkit-io",):
            raise ValueError("The exact one-method unavailable-provider selection requires API35 and nativecmpkit-io only")
        return
    if focus == lt.ANDROID_WEBVIEW_REQUEST_FOCUS:
        if type(api_level) is not int or api_level != 35 or modules != ("nativecmpkit-webview",):
            raise ValueError("The exact two-method Android WebView request selection requires API35 and nativecmpkit-webview only")
        return
    if focus == lt.ANDROID_WEBVIEW_STOP_REDIRECT_RECOVERY_FOCUS:
        if type(api_level) is not int or api_level != 35 or modules != ("nativecmpkit-webview",):
            raise ValueError("The exact one-method Android WebView Stop recovery requires API35 and nativecmpkit-webview only")
        return
    if focus in lt.ANDROID_STORAGE_FOCUSES:
        row = lt.storage_plan.row_for(focus)
        if type(api_level) is not int or api_level != row.api or modules != (lt.ANDROID_STORAGE_MODULE,):
            raise ValueError("Storage requires the exact selected profile/API/flavor/single module")
        return
    if type(api_level) is not int or api_level not in (23, 33, 34, API):
        raise ValueError("Only the exact reviewed Android SDK selections are permitted")
    if api_level == 23 and (modules != ("nativecmpkit-camera-picker",) or focus not in lt.ANDROID_CAMERA_PROVIDER_FOCUSES):
        raise ValueError("API23 is permitted only for the exact camera-provider minimum-platform fixture")
    if api_level in (33, 34) and (modules != ("nativecmpkit-permissions/core",) or focus != lt.ANDROID_MEDIA_SELECTION_FOCUS):
        raise ValueError("API33/34 are permitted only for the exact single media-selection library method")


def run(root: Path, relative: str, only_modules: tuple[str, ...] | None = None, *, focus: str | None = None, api_level: int = API) -> dict:
    if focus is not None and not lt.allowed_test_focus("android-device", only_modules, focus):
        raise ValueError("Device focus requires its exact reviewed suite and single module")
    validate_api_selection(api_level, only_modules, focus)
    if focus is None:
        # Unfiltered remote discovery is source-refused before host checks, output or locks.
        lt.plan(root, "android-device", only_modules=only_modules)
    if focus == lt.camera_callback.FOCUS or focus in permission_lifecycle_contract.FOCUSES:
        lt.plan(root, "android-device", only_modules=only_modules, focus=focus)
    observing = kvm_timeline.active(api_level, focus)
    if observing:
        kvm_timeline.emit("admission-before")
    try:
        require_host()
    finally:
        if observing:
            kvm_timeline.emit("admission-after")
    output = lt.safe_path(root, relative)
    base = lt.safe_path(root, "build/ci-verification")
    if output == base or not output.is_relative_to(base) or output.exists():
        raise ValueError("Use a new dedicated output directory strictly below build/ci-verification")
    base.mkdir(parents=True, exist_ok=True)
    # Own this checkout's explicit port through setup, test and shutdown, not
    # just the later Gradle test phase. Never delete another invocation's lock.
    lock = base / ".android-device-controller.lock"
    descriptor = os.open(lock, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
    try:
        os.write(descriptor, f"{os.getpid()}\n".encode())
        return _run(root, relative, only_modules, **({"focus": focus} if focus is not None else {}),
                    **({"api_level": api_level} if api_level != API else {}))
    finally:
        os.close(descriptor)
        lock.unlink()


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("operation", nargs="?", choices=["plan", "run"], default="run",
                        help="Read-only source plan or actual owned emulator execution; old invocations still run")
    parser.add_argument("--output", required=True)
    parser.add_argument("--api-level", type=int, choices=[23, 28, 29, 30, 33, 34, API], required=True)
    parser.add_argument("--module", action="append", help="Explicit authored device-test subset; never a complete-suite claim")
    parser.add_argument("--focus", choices=[*lt.ANDROID_DEVICE_ACCEPTANCE_SPECS, *lt.content_policy.ANDROID_FOCUSES, *lt.ANDROID_STORAGE_FOCUSES, lt.DATE_TRANSACTION_FOCUS, *lt.DROPDOWN_FOCUSES, *lt.ANDROID_IO_REMOTE_FOCUSES, lt.ANDROID_IO_PROVIDER_FOCUS, lt.ANDROID_IO_UNAVAILABLE_FOCUS, lt.ANDROID_IO_DEFAULT_DECODE_FOCUS, lt.ANDROID_IO_REFERENCE_FOCUS, lt.ANDROID_IO_NAMED_SYSTEM_FOCUS, "android-io-named-external-storage", lt.ANDROID_IO_OVERSIZE_FOCUS, lt.WEBVIEW_LIFETIME_FOCUS, lt.ANDROID_POPUP_FOCUS, lt.ANDROID_WEBVIEW_REQUEST_FOCUS, lt.ANDROID_WEBVIEW_STOP_REDIRECT_RECOVERY_FOCUS, lt.ANDROID_NAV_BACK_FOCUS, lt.ANDROID_GEO_OWNERSHIP_FOCUS, *lt.ANDROID_GEO_PROVIDER_FOCUSES, lt.ANDROID_SHARE_GRANT_FOCUS, *lt.ANDROID_CAMERA_FOCUSES, *lt.ANDROID_PERMISSION_DEVICE_SPECS,
                                            lt.WEBVIEW_ANDROID_MEDIA_FOCUS, *lt.WEBVIEW_IDENTITY_FOCUSES, *lt.ANDROID_SAVE_IDENTITY_FOCUSES],
                        help="Finite important device methods only; never complete suite coverage")
    args = parser.parse_args()
    modules = tuple(args.module) if args.module else None
    if args.focus is not None and not lt.allowed_test_focus("android-device", modules, args.focus):
        parser.error("--focus requires its exact reviewed single --module")
    validate_api_selection(args.api_level, modules, args.focus)
    if args.operation == "plan":
        print(json.dumps(lt.plan(lt.ROOT, "android-device", only_modules=modules,
                                 **({"focus": args.focus} if args.focus is not None else {})), indent=2, sort_keys=True))
        return 0
    def interrupted(*_) -> None:
        raise KeyboardInterrupt()
    for number in (signal.SIGINT, signal.SIGTERM):
        signal.signal(number, interrupted)
    result = run(lt.ROOT, args.output, only_modules=modules, **({"focus": args.focus} if args.focus is not None else {}),
                 **({"api_level": args.api_level} if args.api_level != API else {}))
    print(json.dumps(result, indent=2, sort_keys=True))
    return 0 if result["passed"] else 1


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as error:
        print(f"Android instrumentation preflight refused: {type(error).__name__}", file=sys.stderr)
        print("NATIVECMPKIT_ANDROID_PREFLIGHT_ORIGIN " + json.dumps(preflight_error_origin(error), sort_keys=True), file=sys.stderr)
        sys.exit(2)
