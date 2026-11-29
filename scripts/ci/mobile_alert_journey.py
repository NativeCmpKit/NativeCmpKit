#!/usr/bin/env python3
"""Drive the existing Adaptive Alert Dialog sample with the released UI Test Actions SDK."""

import argparse
from contextlib import ExitStack
import hashlib
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
import sys
from tempfile import TemporaryDirectory
import threading
import time
from urllib.parse import urlsplit


RELEASE_VERSION = "v4.2.4"
RELEASE = "ba613cfd496c4bac706ce012fa6f0672e6cb7890"
MODAL_FIX_VERSION = "v4.3.2"
MODAL_FIX_RELEASE = "f873dd459db7f7aae30c88108f05c8e70a169e65"
APP = "io.github.apdelrahman1911.nativecmpkit.sample"
HOME = "NativeCmpKit"
SCREEN = "Adaptive Alert Dialog"
ALERT_MESSAGE = "This is a native alert dialog from NativeCmpKit"
SINGLE_MESSAGE = "This dialog only has a confirm button."


def selector(label):
    return {"label": label, "visible": True}


def capture_bound_screenshot(ui, output, name):
    screenshot = ui.screenshot(wait_stable_ms=200, bind_snapshot=True, timeout_ms=8000)
    png = screenshot.pop("png")
    if (not png.startswith(b"\x89PNG\r\n\x1a\n") or not screenshot.get("snapshot_id") or
            screenshot.get("sha256") != hashlib.sha256(png).hexdigest()):
        raise ValueError(f"Expected a PNG matching its bound {name} screenshot metadata")
    (output / f"{name}.png").write_bytes(png)
    return screenshot


def retain_batch_failure(output, error, commands):
    """Preserve the SDK's structured batch outcome without copying its raw response."""
    payload = getattr(error, "payload", None)
    steps = payload.get("steps") if isinstance(payload, dict) else None
    if not isinstance(steps, list) or len(steps) > len(commands):
        return
    summarized = []
    for step, command in zip(steps, commands):
        if not isinstance(step, dict) or step.get("command") != command or type(step.get("ok")) is not bool:
            return
        row = {"command": command, "ok": step["ok"]}
        details = step.get("error")
        code = details.get("code") if isinstance(details, dict) else None
        if isinstance(code, str) and re.fullmatch(r"[a-z][a-z0-9_]{0,63}", code):
            row["error_code"] = code
        summarized.append(row)
    status = getattr(error, "status", None)
    (output / "dismissal-batch-failure.json").write_text(json.dumps({
        "http_status": status if type(status) is int and 100 <= status <= 599 else None,
        "steps": summarized,
    }, indent=2) + "\n", encoding="utf-8")


def exercise(ui, output, platform, device, *, xctest=False, axe=False, verify_modal_activation=False):
    commands = ui.capabilities()["commands"]
    required = {"app.restart", "app.wait_ready", "device.info", "element.assert", "element.click", "element.wait",
                "screenshot.capture", "tree.diff", "tree.snapshot", "ui.settle"}
    if not required.issubset(commands):
        raise ValueError(f"The native driver lacks these journey commands: {required - set(commands)}")
    info = ui.device_info()["result"]
    hardware = "emulator" if platform == "android" else "simulator"
    if info["platform"] != platform or info["device_id"] != device or info["form_factor_hardware"] != hardware:
        raise ValueError("The native driver is not attached to the owned hosted device")
    started = time.monotonic()
    try:
        ui.wait_ready(APP, timeout_ms=20000)
    except Exception as error:
        if (not verify_modal_activation or getattr(error, "status", None) != 504
                or getattr(error, "code", None) != "driver_timeout" or getattr(error, "retryable", None) is not True):
            raise
        first_failure = {"command": "app.wait_ready", "status": 504, "code": "driver_timeout",
                         "retryable": True, "elapsed_seconds": time.monotonic() - started}
        (output / "startup-readiness-failure.json").write_text(
            json.dumps(first_failure, indent=2) + "\n", encoding="utf-8",
        )
        print("Read-only app.wait_ready returned retryable HTTP 504. Retaining evidence and repeating once.")
        ui.wait_ready(APP, timeout_ms=20000)
    ui.settle(mode="target", target_selector=selector(HOME), timeout_ms=7000)
    events = []

    def click(label, *, ref=None):
        target = {"ref": ref} if ref else {"selector": selector(label)}
        since = time.monotonic()
        change = ui.click(**target, settle="normal", return_diff=True)
        event = {"action": label, "elapsed_seconds": time.monotonic() - since, "observation": change["result"]}
        events.append(event)
        with (output / "actions.jsonl").open("a", encoding="utf-8") as trace:
            trace.write(json.dumps(event) + "\n")
        observation = event["observation"]
        if observation.get("post_action_errors") or "diff" not in observation:
            raise ValueError(f"UI Test Actions did not complete the observation after tapping {label}")
        return observation

    def open_sample():
        snapshot = ui.inspect(format="compact", visible_only=True)["result"]
        grouped_labels = (f"{SCREEN} · ", f"{SCREEN}, Navigate, ")
        references = [node["ref"] for node in snapshot["nodes"] if node.get("ref") and
                      (node.get("label") == SCREEN or (node.get("label") or "").startswith(grouped_labels))]
        if len(references) != 1:
            raise ValueError("Expected one actionable Adaptive Alert Dialog entry in the current sample menu")
        click(SCREEN, ref=references[0])
        ui.wait(selector("Show Alert Dialog"), state="visible", timeout_ms=8000)

    def assert_closed(message):
        target = selector("Show Alert Dialog")
        steps = [
            {"command": "ui.settle", "params": {"mode": "target", "target_selector": target, "timeout_ms": 7000}},
            {"command": "element.wait", "params": {"selector": target, "state": "actionable", "timeout_ms": 7000}},
            {"command": "element.wait", "params": {"selector": selector(message), "state": "absent", "timeout_ms": 7000}},
        ]
        try:
            result = ui.batch(steps, policy="stop_on_error", timeout_ms=26000)
        except Exception as error:
            try:
                retain_batch_failure(output, error, [step["command"] for step in steps])
            except OSError:
                print("Unable to retain the structured dismissal batch failure", file=sys.stderr)
            raise
        if not result["ok"] or result["completed"] != len(steps):
            raise ValueError("The native dialog did not pass all dismissal checks")

    open_sample()
    click("Show Alert Dialog")
    ui.wait(selector(ALERT_MESSAGE), state="visible", timeout_ms=8000)
    dialog = ui.inspect(format="compact", visible_only=True)["result"]
    engines = {"a11y_daemon"} if platform == "android" else {"ios_sim_bridge", "axe_serve"}
    if xctest:
        engines = engines | {"ios_xctest"} if axe else {"ios_xctest"}
    if dialog.get("performance", {}).get("engine") not in engines:
        raise ValueError(f"The alert was not observed through a persistent native engine: {sorted(engines)}")
    screenshot = capture_bound_screenshot(ui, output, "alert")
    alert_evidence = {"device": info, "dialog_snapshot": dialog, "screenshot": screenshot}
    (output / "alert-evidence.json").write_text(json.dumps(alert_evidence, indent=2) + "\n", encoding="utf-8")
    if xctest and not axe:
        viewport = screenshot.get("viewport")
        if (not isinstance(viewport, list) or len(viewport) != 2
                or any(type(dimension) is not int or dimension <= 0 for dimension in viewport)
                or viewport == [320, 480]):
            raise ValueError(f"Standalone XCTest returned an invalid iPhone viewport: {viewport}")
    cancel = click("Cancel")
    assert_closed(ALERT_MESSAGE)
    if verify_modal_activation:
        if (cancel.get("dispatch_method") != "xcui_modal_element_tap"
                or cancel.get("injected_touch_sequences") != 1 or cancel.get("target_bundle_id") != APP
                or cancel.get("matched_modal") != {"container": "alert", "label": "Cancel"}):
            raise ValueError("Expected one semantic XCTest activation of the owned alert's Cancel button")
        ui.assert_element(selector("Enter Name"), state="absent")
        alert_evidence["after_cancel_screenshot"] = capture_bound_screenshot(ui, output, "after-cancel")
        (output / "after-cancel.json").write_text(
            json.dumps(alert_evidence["after_cancel_screenshot"], indent=2) + "\n", encoding="utf-8",
        )

    click("Show Alert Dialog")
    ui.wait(selector(ALERT_MESSAGE), state="visible", timeout_ms=8000)
    click("Ok")
    assert_closed(ALERT_MESSAGE)

    click("Show Single Button Dialog")
    ui.wait(selector(SINGLE_MESSAGE), state="visible", timeout_ms=8000)
    ui.assert_element(selector("Cancel"), state="absent")
    click("Got it")
    assert_closed(SINGLE_MESSAGE)

    ui.action("app.restart", {"id": APP, "wait_ready": True, "timeout_ms": 20000})
    ui.wait(selector(HOME), state="visible", timeout_ms=10000)
    open_sample()
    ui.assert_element(selector(ALERT_MESSAGE), state="absent")
    if platform == "android" and any(event["observation"].get("method") != "daemon_inject" for event in events):
        raise ValueError("The Android journey must use the persistent accessibility daemon to inject taps")
    return {"cases_passed": ["cancel", "confirm_after_reopen", "confirm_without_cancel", "restart_and_reenter"],
            **alert_evidence, "actions": events}


def wait_for_axe_tree(axe, device, environment, timeout=30):
    """Wait for the launched simulator to expose a tree before opening the UI session."""
    deadline = time.monotonic() + timeout
    command = [str(axe), "describe-ui", "--udid", device]
    while (remaining := deadline - time.monotonic()) > 0:
        try:
            observed = subprocess.run(command, capture_output=True, check=True, text=True,
                                      timeout=min(5, remaining), env=environment)
            roots = json.loads(observed.stdout)
            if isinstance(roots, list) and any(
                isinstance(root, dict) and isinstance(root.get("children"), list) and root["children"]
                for root in roots
            ):
                return
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired, json.JSONDecodeError):
            pass
        time.sleep(min(0.25, max(0, deadline - time.monotonic())))
    raise RuntimeError("AXe did not expose the launched simulator's accessibility tree before session startup")


def run(upstream, platform, device, output, axe, *, xctest=False, verify_modal_activation=False):
    if verify_modal_activation and (platform != "ios" or not xctest or axe is not None):
        raise ValueError("Modal activation verification requires standalone iOS XCTest")
    version, revision = ((MODAL_FIX_VERSION, MODAL_FIX_RELEASE) if verify_modal_activation
                         else (RELEASE_VERSION, RELEASE))
    actual = subprocess.check_output(["git", "-C", str(upstream), "rev-parse", "HEAD"], text=True).strip()
    if actual != revision:
        raise ValueError(f"UI Test Actions must match the verified {version} release commit")
    sys.path.insert(0, str(upstream))
    from lease import HoldLease
    from ui_sdk import LiveUI

    output.mkdir(parents=True)
    configuration = {
        "repository_revision": os.environ["GITHUB_SHA"], "ui_test_actions_revision": actual,
        "ui_test_actions_version": version, "platform": platform, "device_id": device, "transport": "local",
    }
    if platform == "ios":
        configuration["ios_backends_configured"] = ((["axe"] if axe is not None else [])
                                                     + (["xctest"] if xctest else []))
        configuration["axe_tree_preflight"] = axe is not None and xctest
    (output / "driver-configuration.json").write_text(json.dumps(configuration, indent=2) + "\n", encoding="utf-8")
    with (TemporaryDirectory(prefix="nativecmpkit-ui-", dir=os.environ["RUNNER_TEMP"]) as scratch,
          ExitStack() as resources):
        control = Path(scratch)
        token = secrets.token_hex(32)
        token_file = control / "token"
        descriptor = os.open(token_file, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        with os.fdopen(descriptor, "w", encoding="ascii") as secret:
            secret.write(token)
        env = {name: os.environ[name] for name in (
            "PATH", "HOME", "TMPDIR", "LANG", "LC_ALL", "JAVA_HOME", "ANDROID_HOME", "ANDROID_SDK_ROOT",
            "ANDROID_AVD_HOME", "RUNNER_TEMP", "GITHUB_STEP_SUMMARY", "XCODE_SELECT_PATH", "DEVELOPER_DIR",
        ) if name in os.environ}
        if platform == "android":
            platform_tools = Path(env["ANDROID_HOME"]) / "platform-tools"
            if not os.access(platform_tools / "adb", os.X_OK):
                raise ValueError("The hosted Android SDK does not contain an executable adb")
            env["PATH"] = os.pathsep.join((str(platform_tools), env["PATH"]))
        env.update(UI_TEST_TARGET=platform, UI_TEST_DEVICE=device, UI_TEST_APP_IDS=APP,
                   UI_TEST_TOKEN_SHA256=hashlib.sha256(token.encode("ascii")).hexdigest(),
                   UI_TEST_TRANSPORT="local", UI_TEST_TRANSPORT_FALLBACK="none", UI_TEST_DURATION="5",
                   UI_TEST_STARTUP_TIMEOUT="45", UI_TEST_ANDROID_A11Y_DAEMON="1", UI_TEST_ANDROID_IME="0",
                   UI_TEST_DEVICE_ISOLATION="1",
                   UI_TEST_AGENT_ID="nativecmpkit-alert-journey")
        if axe is not None:
            env["UI_TEST_IOS_AXE"] = str(axe)
        if xctest:
            from ios_xctest import XCTestRunnerProcess

            runner = XCTestRunnerProcess(device, bundle_id=APP)
            resources.callback(runner.close)
            client = runner.start()
            subprocess.run(["xcrun", "simctl", "launch", device, APP], check=True, timeout=30, env=env)
            env["UI_TEST_IOS_XCTEST_URL"] = f"http://127.0.0.1:{client.port}"
            env["UI_TEST_IOS_XCTEST_TOKEN"] = runner.token
        # The AXe-only regression runs without a tree warm-up to exercise the
        # released driver's handling of an initially unavailable viewport.
        if axe is not None and xctest:
            wait_for_axe_tree(axe, device, env)
        done = threading.Event()

        def renew():
            while not done.is_set():
                (control / HoldLease.heartbeat).touch()
                done.wait(2)

        connection = control / "connection.json"
        with (output / "driver.log").open("xb") as log, subprocess.Popen(
            [sys.executable, str(upstream / "session.py"), str(control)], cwd=upstream, env=env,
            stdout=log, stderr=subprocess.STDOUT,
        ) as server:
            heartbeat = threading.Thread(target=renew)
            heartbeat.start()
            try:
                started = time.monotonic()
                while not connection.is_file():
                    if server.poll() is not None or time.monotonic() - started >= 180:
                        raise RuntimeError("The owned native UI session did not start")
                    done.wait(0.25)
                metadata = json.loads(connection.read_text(encoding="utf-8"))
                address = urlsplit(metadata["url"])
                if metadata["transport"] != "local" or address.scheme != "http" or address.hostname != "127.0.0.1":
                    raise ValueError("The native UI journey requires a runner-local listener")
                with LiveUI.open(connection, token_file) as ui:
                    try:
                        result = exercise(
                            ui, output, platform, device, xctest=xctest, axe=axe is not None,
                            verify_modal_activation=verify_modal_activation,
                        )
                    except Exception:
                        try:
                            # Retain offscreen nodes when diagnosing the XCTest viewport.
                            if xctest:
                                observed = ui.inspect(format="full", include_hidden=True, limit=160, force_refresh=True)
                            else:
                                observed = ui.inspect(format="compact", visible_only=True, limit=80, force_refresh=True)
                            (output / "failure-observation.json").write_text(
                                json.dumps(observed, indent=2) + "\n", encoding="utf-8"
                            )
                        except Exception as diagnostic:
                            print(f"Unable to capture the failure observation: {diagnostic}", file=sys.stderr)
                        try:
                            screenshot = capture_bound_screenshot(ui, output, "failure")
                            (output / "failure-screenshot.json").write_text(
                                json.dumps(screenshot, indent=2) + "\n", encoding="utf-8"
                            )
                        except Exception as diagnostic:
                            print(f"Unable to capture a bound failure screenshot: {diagnostic}", file=sys.stderr)
                        raise
                    ui.close_session()
                (control / "stop").touch()
                if server.wait(timeout=20) != 0 or (control / "outcome").read_text() != "success":
                    raise RuntimeError("The owned native UI session did not close cleanly")
                result.update(configuration, elapsed_seconds=time.monotonic() - started)
                (output / "result.json").write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
            finally:
                (control / "stop").touch()
                done.set()
                heartbeat.join()
                if server.poll() is None:
                    try:
                        server.wait(timeout=15)
                    except subprocess.TimeoutExpired:
                        server.terminate()
                        try:
                            server.wait(timeout=10)
                        except subprocess.TimeoutExpired:
                            server.kill()
                            server.wait(timeout=10)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--upstream", required=True, type=Path)
    parser.add_argument("--platform", required=True, choices=("android", "ios"))
    parser.add_argument("--device", required=True)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--axe", type=Path)
    parser.add_argument("--ios-xctest", action="store_true")
    parser.add_argument("--verify-xctest-modal-activation", action="store_true")
    options = parser.parse_args()
    if (options.platform == "ios") != (options.axe is not None or options.ios_xctest):
        parser.error("Select at least one native backend for iOS only")
    run(options.upstream.resolve(strict=True), options.platform, options.device,
        options.output.resolve(), options.axe.resolve(strict=True) if options.axe else None,
        xctest=options.ios_xctest, verify_modal_activation=options.verify_xctest_modal_activation)
