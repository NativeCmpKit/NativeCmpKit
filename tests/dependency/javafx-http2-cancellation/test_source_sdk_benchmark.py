"""Regression tests for the ARM64 comparator setup without launching an SDK."""
from pathlib import Path
import json
import os
import subprocess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import verify_source_sdk as sdk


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
