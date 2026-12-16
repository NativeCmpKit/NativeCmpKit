"""Unit tests for scripts/ci/darwinkit_bridge.py."""
from __future__ import annotations

from pathlib import Path
import tempfile
import unittest

import darwinkit_bridge as bridge


class DarwinKitBridgeTest(unittest.TestCase):
    def test_extract_linux_step_resolves_inputs_and_action_path(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            action_dir = root / "actions" / "setup-apple-sdk"
            action_dir.mkdir(parents=True)
            (action_dir / "action.yml").write_text(
                """
name: Setup Apple SDK
inputs:
  platform:
    default: all
  sdk_mode:
    default: auto
runs:
  using: composite
  steps:
    - name: Windows step
      if: runner.os == 'Windows'
      run: echo win
    - name: Linux step
      if: runner.os == 'Linux'
      env:
        ACTION_ROOT: ${{ github.action_path }}/../..
        PLATFORM: ${{ inputs.platform }}
        REQ_MODE: ${{ inputs.sdk_mode }}
      run: |
        echo "hello $PLATFORM $REQ_MODE"
""".strip()
                + "\n",
                encoding="utf-8",
            )
            script, env = bridge.extract_linux_step(
                root,
                "setup-apple-sdk",
                {"platform": "macos", "sdk_mode": "apple-clt"},
            )
            self.assertIn('echo "hello $PLATFORM $REQ_MODE"', script)
            self.assertEqual("macos", env["PLATFORM"])
            self.assertEqual("apple-clt", env["REQ_MODE"])
            self.assertEqual(str(action_dir) + "/../..", env["ACTION_ROOT"])


if __name__ == "__main__":
    unittest.main()
