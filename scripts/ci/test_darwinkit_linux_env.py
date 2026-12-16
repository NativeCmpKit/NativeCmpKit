import os
from pathlib import Path
import plistlib
import sys
import tempfile
import unittest
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent))
import darwinkit_linux_env as dk


class DarwinKitLinuxEnvTests(unittest.TestCase):
    def test_extract_mobileprovision_plist_parses_embedded_xml(self):
        sample = {
            "UUID": "11111111-2222-3333-4444-555555555555",
            "TeamIdentifier": ["7CGZ2343AA"],
            "Entitlements": {
                "application-identifier": "7CGZ2343AA.io.github.apdelrahman1911.nativecmpkit.sample.debug",
                "get-task-allow": True,
            },
        }
        xml = plistlib.dumps(sample, fmt=plistlib.FMT_XML)
        blob = b"\x30\x82\x01\x00CMSHEADER" + xml + b"\x00\x01CMSTRAILER"
        parsed = dk.extract_mobileprovision_plist(blob)
        self.assertEqual(parsed["TeamIdentifier"], ["7CGZ2343AA"])
        self.assertTrue(parsed["Entitlements"]["get-task-allow"])

    def test_extract_mobileprovision_plist_rejects_corrupt_blob(self):
        with self.assertRaises(ValueError):
            dk.extract_mobileprovision_plist(b"not-a-provisioning-profile")

    def test_check_required_secrets_fails_fast_with_clear_message(self):
        with mock.patch.dict(os.environ, {}, clear=True):
            with self.assertRaises(SystemExit) as ctx:
                dk.check_required_secrets(["XCODE_SDK_TAR_ZST_URL"], "ios-kmp")
            self.assertEqual(ctx.exception.code, 1)

    def test_check_required_secrets_accepts_populated_values(self):
        with mock.patch.dict(os.environ, {"XCODE_SDK_TAR_ZST_URL": "https://example.invalid/sdk.tar.zst"}, clear=True):
            dk.check_required_secrets(["XCODE_SDK_TAR_ZST_URL"], "ios-kmp")

    def test_pinned_constants_match_darwinkit_v1_1_5(self):
        self.assertEqual(dk.PINNED_DARWINKIT_VERSION, "v1.1.5")
        self.assertEqual(dk.PINNED_DARWINKIT_SHA, "cfa7e602f811fa6ac20380a2e46a3b4559918b57")
        self.assertEqual(dk.PINNED_KOTLIN_VERSION, "2.4.20")
        self.assertEqual(len(dk.PINNED_APPIMAGE_SHA256), 64)


if __name__ == "__main__":
    unittest.main()
