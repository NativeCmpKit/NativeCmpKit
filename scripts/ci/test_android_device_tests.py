#!/usr/bin/env python3
"""Focused controller/routing controls. No emulator, build, or test discovery."""
import ast
import copy
from pathlib import Path
import socket
import sys
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parent))
import android_device_tests as device
import library_tests as lt

ROOT = Path(__file__).resolve().parents[2]


class OwnedPortTests(unittest.TestCase):
    def test_live_listener_is_never_treated_as_time_wait(self):
        with socket.socket() as listener:
            listener.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
            listener.bind(("127.0.0.1", 0))
            listener.listen()
            with patch.object(device, "PORT", listener.getsockname()[1]):
                with self.assertRaises(OSError):
                    device.ensure_ports_unused()

    def test_time_wait_can_be_reused_but_not_an_active_listener(self):
        with socket.socket() as listener, socket.socket() as client:
            listener.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
            listener.bind(("127.0.0.1", 0))
            port = listener.getsockname()[1]
            listener.listen()
            client.connect(("127.0.0.1", port))
            peer, _ = listener.accept()
            peer.close()  # The server's active close creates TIME_WAIT.
            self.assertEqual(b"", client.recv(1))
            client.close()
        # Reserve the adjacent port as a control, then release it before probing.
        with socket.socket() as adjacent:
            adjacent.bind(("127.0.0.1", port + 1))
        with patch.object(device, "PORT", port):
            device.ensure_ports_unused()

    def test_bounded_release_wait_retries_then_succeeds(self):
        with patch.object(device, "ensure_ports_unused", side_effect=[OSError(), None]) as probe, \
                patch.object(device.time, "sleep") as sleep:
            self.assertTrue(device.wait_for_owned_ports_release())
        self.assertEqual(2, probe.call_count)
        sleep.assert_called_once_with(0.2)

    def test_occupied_port_timeout_is_not_silently_successful(self):
        with patch.object(device, "ensure_ports_unused", side_effect=OSError()), \
                patch.object(device.time, "monotonic", side_effect=[0, 30]), \
                patch.object(device.time, "sleep") as sleep:
            self.assertFalse(device.wait_for_owned_ports_release())
        sleep.assert_not_called()

    def test_transport_wait_only_accepts_empty_or_its_own_serial(self):
        with patch.object(device, "adb", side_effect=["List of devices attached\n" + device.SERIAL + "\toffline",
                                                      "List of devices attached"]), patch.object(device.time, "sleep"):
            self.assertTrue(device.wait_for_owned_transport_removal(Path("/owned-sdk")))
        with patch.object(device, "adb", return_value="List of devices attached\nforeign\tdevice"):
            with self.assertRaises(ValueError):
                device.wait_for_owned_transport_removal(Path("/owned-sdk"))

    def test_all_focuses_use_the_same_post_exit_transport_and_port_barrier(self):
        tree = ast.parse((ROOT / "scripts/ci/android_device_tests.py").read_text())
        run = next(node for node in tree.body if isinstance(node, ast.FunctionDef) and node.name == "_run")
        release = next(node for node in ast.walk(run) if isinstance(node, ast.Call)
                       and isinstance(node.func, ast.Name) and node.func.id == "wait_for_owned_ports_release")
        guards = [node for node in ast.walk(run) if isinstance(node, ast.If)
                  and node.lineno < release.lineno <= node.end_lineno]
        innermost = max(guards, key=lambda node: node.lineno)
        self.assertEqual("process.poll() is not None", ast.unparse(innermost.test))
        self.assertIn("wait_for_owned_transport_removal(home)", ast.unparse(innermost))
        self.assertIn("and removed and ports_released", ast.unparse(innermost))


class CurrentPlanTests(unittest.TestCase):
    def test_callback_plan_uses_real_current_pins_without_a_guard_bypass(self):
        plan = lt.plan(ROOT, "android-device", only_modules=(lt.camera_callback.MODULE,), focus=lt.camera_callback.FOCUS)
        self.assertTrue(lt.validate_test_focus(plan))
        self.assertEqual(lt.camera_callback.identities(), plan["expected"][0]["required_testcases"])
        changed = copy.deepcopy(plan)
        changed["expected"][0][lt.camera_callback.CONTRACT_KEY]["source_inputs"]["scripts/ci/library_tests.py"] = "0" * 64
        with self.assertRaises(ValueError):
            lt.validate_test_focus(changed)

    def test_photo_focus_has_four_enabled_cases_and_rejects_population_loss(self):
        plan = lt.plan(ROOT, "android-device", only_modules=("nativecmpkit-file-picker",), focus=lt.ANDROID_PHOTO_LIMIT_FOCUS)
        self.assertTrue(lt.validate_test_focus(plan))
        self.assertEqual(4, len(plan["expected"][0]["required_testcases"]))
        plan["expected"][0]["required_testcases"].pop()
        with self.assertRaises(ValueError):
            lt.validate_test_focus(plan)
        self.assertFalse(lt.allowed_test_focus("android-host", ("nativecmpkit-file-picker",), lt.ANDROID_PHOTO_LIMIT_FOCUS))

    def test_location_and_selected_media_sources_still_pass_real_preflight(self):
        for focus in ("android-permission-location-api35", "android-media-selection"):
            with self.subTest(focus=focus):
                plan = lt.plan(ROOT, "android-device", only_modules=("nativecmpkit-permissions/core",), focus=focus)
                self.assertTrue(lt.validate_test_focus(plan))
                self.assertEqual(1, len(plan["expected"][0]["required_testcases"]))


if __name__ == "__main__":
    unittest.main()
