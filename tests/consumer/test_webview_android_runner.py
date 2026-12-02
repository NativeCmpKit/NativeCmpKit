"""Exercise hosted runner image selection up to the first SDK command."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[2]
RUNNER = ROOT / "tests/consumer/webview-android/run-hosted.sh"


class WebViewAndroidRunnerTest(unittest.TestCase):
    def test_default_and_explicit_image_selection(self):
        for level in (None, "23", "35"):
            with self.subTest(level=level), tempfile.TemporaryDirectory() as temp:
                sdk = Path(temp) / "sdk"
                manager = sdk / "cmdline-tools/latest/bin/avdmanager"
                manager.parent.mkdir(parents=True)
                manager.write_text('#!/bin/sh\ncat >/dev/null\nprintf "%s\\n" "$@"\nexit 72\n')
                manager.chmod(0o755)
                env = dict(os.environ, RUNNER_TEMP=temp, ANDROID_HOME=str(sdk),
                           GITHUB_RUN_ID="1", GITHUB_RUN_ATTEMPT="1")
                env.pop("NATIVECMPKIT_ANDROID_API_LEVEL", None)
                if level:
                    env["NATIVECMPKIT_ANDROID_API_LEVEL"] = level
                result = subprocess.run(["bash", RUNNER, "repo", "version", Path(temp) / "out"],
                                        cwd=ROOT, env=env, capture_output=True, text=True)
                self.assertEqual(72, result.returncode, result.stderr)
                self.assertEqual(["--package", f"system-images;android-{level or '23'};google_apis;x86_64"],
                                 result.stdout.splitlines()[-2:])

    def test_verified_device_level_is_passed_to_receipt(self):
        runner = RUNNER.read_text()
        self.assertIn('getprop ro.build.version.sdk | tr -d \'\\r\')" = "$android_api"', runner)
        self.assertIn('"$device" "$version" "$android_api" <<\'PYTHON\'', runner)
        self.assertIn("'android_api': int(sys.argv[5])", runner)
