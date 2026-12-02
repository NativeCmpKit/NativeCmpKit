"""Regression tests for source SDK verification without launching an SDK."""
import hashlib
from pathlib import Path
import json
import os
import stat
import subprocess
import sys
from tempfile import TemporaryDirectory
from types import SimpleNamespace
import unittest
from unittest.mock import patch

import verify_source_sdk as sdk


class WindowsPreflightTest(unittest.TestCase):
    def setUp(self):
        scratch = Path(self.enterContext(TemporaryDirectory()))
        self.reference = scratch / "reference"
        self.repeat = scratch / "repeat"
        for directory in (self.reference, self.repeat):
            directory.mkdir()
        self.receipt = {
            "clang_cl_dll_sha256": "a" * 64,
            "clang_cl_second_sha256": "a" * 64,
            "clang_cl_identical": True,
            "msvc_deterministic_compat_sha256": "b" * 64,
            "flags": {"webkit_compiler": "/Brepro", "webkit_linker": "/Brepro"},
            "clang_version": "clang version 19.1.5",
        }
        self.reference_raw = json.dumps(self.receipt, indent=2).encode("utf-8")
        (self.reference / sdk.WINDOWS_PREFLIGHT).write_bytes(self.reference_raw)

    def compare(self, repeat_raw):
        (self.repeat / sdk.WINDOWS_PREFLIGHT).write_bytes(repeat_raw)
        return subprocess.run([
            sys.executable, "-B", sdk.__file__, "compare-windows-preflight",
            "--reference", str(self.reference), "--output", str(self.repeat),
        ], capture_output=True, text=True, timeout=15)

    def test_reordered_keys_pass_with_distinct_raw_hashes(self):
        reordered = dict(reversed(self.receipt.items()))
        reordered["flags"] = dict(reversed(self.receipt["flags"].items()))
        repeat_raw = json.dumps(reordered, indent=2).encode("utf-8")
        result = self.compare(repeat_raw)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertNotEqual(self.reference_raw, repeat_raw)
        self.assertEqual(json.loads(result.stdout), {
            "file": sdk.WINDOWS_PREFLIGHT,
            "reference_sha256": hashlib.sha256(self.reference_raw).hexdigest(),
            "repeat_sha256": hashlib.sha256(repeat_raw).hexdigest(),
            "semantic_equal": True,
            "mismatched_fields": [],
        })

    def test_changed_valid_digest_fails(self):
        changed_field = "msvc_deterministic_compat_sha256"
        result = self.compare(json.dumps({**self.receipt, changed_field: "c" * 64}).encode("utf-8"))
        self.assertEqual(result.returncode, 1)
        report = json.loads(result.stdout)
        self.assertIs(report["semantic_equal"], False)
        self.assertEqual(report["mismatched_fields"], [changed_field])

    def test_rejects_invalid_schema_even_when_both_receipts_match(self):
        invalid = (
            ("missing key", {key: value for key, value in self.receipt.items() if key != "clang_version"}),
            ("extra key", {**self.receipt, "unexpected": None}),
            ("boolean type", {**self.receipt, "clang_cl_identical": 1}),
            ("false result", {**self.receipt, "clang_cl_identical": False}),
            ("invalid digest", {**self.receipt, "msvc_deterministic_compat_sha256": "bogus"}),
            ("inconsistent digests", {**self.receipt, "clang_cl_second_sha256": "d" * 64}),
            ("version type", {**self.receipt, "clang_version": 19}),
            ("missing nested key", {**self.receipt, "flags": {"webkit_linker": "/Brepro"}}),
            ("extra nested key", {**self.receipt, "flags": {**self.receipt["flags"], "other": "/Brepro"}}),
            ("nested value", {**self.receipt, "flags": {**self.receipt["flags"], "webkit_linker": "/Zi"}}),
        )
        for case, receipt in invalid:
            with self.subTest(case=case):
                raw = json.dumps(receipt).encode("utf-8")
                (self.reference / sdk.WINDOWS_PREFLIGHT).write_bytes(raw)
                (self.repeat / sdk.WINDOWS_PREFLIGHT).write_bytes(raw)
                with self.assertRaisesRegex(ValueError, "windows-brepro-preflight.json"):
                    sdk.compare_windows_preflight(self.reference, self.repeat)

    def test_rejects_duplicate_json_keys(self):
        raw = self.reference_raw.replace(b'"clang_cl_identical": true,',
                                         b'"clang_cl_identical": false, "clang_cl_identical": true,')
        with self.assertRaisesRegex(ValueError, "Duplicate JSON key"):
            sdk.parse_windows_preflight(raw)

    def test_rejects_symlink_or_oversized_preflight_receipts(self):
        target = self.repeat / "other.json"
        target.write_bytes(self.reference_raw)
        receipt = self.repeat / sdk.WINDOWS_PREFLIGHT
        try:
            receipt.symlink_to(target)
        except OSError:
            self.skipTest("Host account cannot create symlinks")
        with self.assertRaisesRegex(ValueError, "regular non-symlink file"):
            sdk.compare_windows_preflight(self.reference, self.repeat)
        receipt.unlink()
        receipt.write_bytes(b" " * (sdk.MAX_WINDOWS_PREFLIGHT_BYTES + 1))
        with self.assertRaisesRegex(ValueError, "byte limit"):
            sdk.compare_windows_preflight(self.reference, self.repeat)


class SourceBenchmarkTest(unittest.TestCase):
    image = "sha256:" + "a" * 64

    def test_benchmark_launch_uses_the_boot_jdk_and_only_loopback(self):
        with TemporaryDirectory() as scratch:
            output = Path(scratch).resolve()
            jdk, runtime, classes, home = [output / leaf for leaf in ("jdk", "runtime", "classes", "home")]
            for path in (jdk, runtime, classes, home):
                path.mkdir()
            with patch.dict(sdk.os.environ, {"JAVA_HOME": str(jdk)}, clear=True), \
                    patch.object(sdk.platform, "system", return_value="Linux"), \
                    patch.object(sdk.platform, "machine", return_value="aarch64"), \
                    patch.object(sdk.os, "getuid", return_value=1000, create=True), \
                    patch.object(sdk.os, "getgid", return_value=1000, create=True), \
                    patch.object(sdk.subprocess, "run", return_value=subprocess.CompletedProcess([], 0)) as run:
                sdk.run_probe(runtime, classes, output, "test", "Probe", benchmark=(self.image, home))
            command = run.call_args.args[0]
            self.assertEqual(command[:6], ["docker", "run", "--rm", "--pull", "never", "--name"])
            self.assertEqual(command[command.index("--network") + 1], "none")
            self.assertEqual(command[command.index(self.image) + 1:command.index(self.image) + 7],
                             ["timeout", "--kill-after=5s", "120s", "xvfb-run", "-a", str(jdk / "bin/java")])
            mounts = [command[index + 1] for index, value in enumerate(command) if value == "--mount"]
            self.assertEqual(mounts, [f"type=bind,source={path},target={path},readonly" for path in (jdk, runtime, classes)]
                             + [f"type=bind,source={home},target={home}"])

    def test_arm64_refuses_a_changed_benchmark_image_before_launch(self):
        with TemporaryDirectory() as scratch:
            output = Path(scratch)
            with patch.object(sdk, "stage_stock_runtime_jar", side_effect=lambda directory, row: row["url"]):
                sdk.stock_navigation_runtime(output, "linux", "arm64", self.image)
            with patch.object(sdk, "checked_artifact") as check_artifact:
                with self.assertRaisesRegex(ValueError, "Baseline inputs changed"):
                    sdk.stock_navigation_runtime(output, "linux", "arm64", "sha256:" + "b" * 64, reuse=True)
                check_artifact.assert_not_called()
                sdk.stock_navigation_runtime(output, "linux", "arm64", self.image, reuse=True)
                self.assertEqual(check_artifact.call_count, 5)
                self.assertTrue(all(call.kwargs == {"download": False} for call in check_artifact.call_args_list))

    def test_arm64_matched_timing_uses_the_preflight_image_for_every_sample(self):
        sample = {"startupNanos": 10, "processCpuNanos": 1, "samplesNanos": [2] * 20}
        with TemporaryDirectory() as scratch:
            output = Path(scratch)
            runtime, classes, stock = [output / leaf for leaf in ("runtime", "classes", "ordinary-runtime")]
            with patch.dict(sdk.os.environ, {"OPENJFX_ARM64_BENCHMARK_IMAGE": self.image}, clear=True), \
                    patch.object(sdk, "stock_navigation_runtime", return_value=("linux-aarch64", stock, [], {})) as load, \
                    patch.object(sdk, "navigation_sample", return_value=sample) as navigate:
                sdk.compare_navigation_performance(runtime, classes, output, "linux", "arm64")
            load.assert_called_once_with(output, "linux", "arm64", self.image, reuse=True)
            self.assertEqual([call.args for call in navigate.call_args_list], [
                (stock, classes, output, "navigation-1-ordinary", self.image),
                (runtime, classes, output, "navigation-2-source", self.image),
                (runtime, classes, output, "navigation-3-source", self.image),
                (stock, classes, output, "navigation-4-ordinary", self.image),
            ])
            report = json.loads((output / "navigation-performance.json").read_text())
            self.assertEqual(report["benchmark_container"], self.image)
            self.assertEqual(report["suspect_regressions"], [])

    def test_only_the_exact_webkit_source_gets_the_commit_clock(self):
        with TemporaryDirectory() as scratch:
            output = Path(scratch)
            path = output / sdk.BYTECODE_VERSION
            path.parent.mkdir(parents=True)
            path.write_bytes(b"pinned source")
            epoch = 1_700_000_000
            with patch.object(sdk, "git", side_effect=[str(epoch).encode(), b"pinned source"] * 3):
                sdk.bind_webkit_source_clock(output, output, prepare=True)
                self.assertEqual(path.read_bytes(), b"pinned source")
                self.assertEqual(path.stat().st_mtime_ns, epoch * 1_000_000_000)
                sdk.bind_webkit_source_clock(output, output)
                os.utime(path, (epoch + 15, epoch + 15))
                with self.assertRaisesRegex(ValueError, "unpinned source timestamp"):
                    sdk.bind_webkit_source_clock(output, output)

    def test_windows_utime_does_not_receive_the_unsupported_no_follow_keyword(self):
        native_utime = os.utime

        def windows_utime(path, *, ns):
            native_utime(path, ns=ns)

        with TemporaryDirectory() as scratch:
            output = Path(scratch)
            path = output / sdk.BYTECODE_VERSION
            path.parent.mkdir(parents=True)
            path.write_bytes(b"pinned source")
            epoch = 1_700_000_000
            with patch.object(sdk, "git", side_effect=[str(epoch).encode(), b"pinned source"] * 2), \
                    patch.object(sdk.os, "supports_follow_symlinks", set()), \
                    patch.object(sdk.os, "utime", side_effect=windows_utime) as clock:
                sdk.bind_webkit_source_clock(output, output, prepare=True)
                sdk.bind_webkit_source_clock(output, output)
            self.assertEqual(clock.call_count, 1)
            self.assertEqual(path.stat().st_mtime_ns, epoch * 1_000_000_000)
            self.assertEqual(path.read_bytes(), b"pinned source")

    def test_windows_reparse_points_are_refused_before_the_source_is_opened(self):
        attributes = SimpleNamespace(st_mode=stat.S_IFREG, st_file_attributes=stat.FILE_ATTRIBUTE_REPARSE_POINT)
        root = Path("/owned-source")
        with patch.object(sdk, "git", side_effect=[b"1700000000", b"pinned source"]), \
                patch.object(Path, "lstat", return_value=attributes), \
                patch.object(Path, "read_bytes") as read_source, patch.object(sdk.os, "utime") as clock:
            with self.assertRaisesRegex(ValueError, "bytecode cache version source changed"):
                sdk.bind_webkit_source_clock(root, root, prepare=True)
        read_source.assert_not_called()
        clock.assert_not_called()

    def test_windows_lifecycle_probe_warms_handle_query_and_retains_passing_sample(self):
        probe = (Path(__file__).resolve().parent / "JavaFxCancellationLifecycleProbe.java").read_text(encoding="utf-8")
        self.assertIn("if (windows) openResources(true);", probe)
        self.assertIn("try (var stdin = process.getOutputStream(); var output = process.getInputStream())", probe)
        self.assertIn("resourcesAfter.set(current);", probe)
        self.assertNotIn("long resourcesAfter = openResources(windows);", probe)

    def test_windows_sdk_workflow_verifies_and_passes_brepro_flags(self):
        file = Path(__file__).resolve()
        workflow = (file.parents[3] / ".github/workflows/build-native-libs.yml").read_text(encoding="utf-8")
        patch = (file.parent / "windows-webkit-build.patch").read_text(encoding="utf-8")
        self.assertIn('def cFlags = "-shared /Brepro"', patch)
        self.assertIn('def lFlags = "-shared /Brepro"', patch)
        self.assertIn("VC/Tools/Llvm/x64/bin/clang-cl.exe", workflow)
        self.assertRegex(workflow, r"& \$clang[^\n]+ /Brepro [^\n]+'--' \$reproSrc \| Write-Host")
        self.assertNotIn("$env:_CL_ =", workflow)
        self.assertNotIn("$env:_LINK_ =", workflow)
        self.assertIn("windows-brepro-preflight.json", workflow)
