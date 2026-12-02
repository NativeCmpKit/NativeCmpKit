import tempfile
from pathlib import Path
import unittest

import check_metadata as policy
import gradle_fixtures as fixtures
import integrity_model as m


class InstalledMetadataTests(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.entries = fixtures.known_metadata()
        self.xml = m.metadata_bytes(self.entries)

    def test_utf16_cannot_bypass_dtd_rejection(self):
        document = self.xml.decode().replace("utf-8", "utf-16").replace(
            "?>", "?><!DOCTYPE verification-metadata>", 1
        )
        for encoding in ("utf-16", "utf-16-le", "utf-16-be"):
            with self.subTest(encoding=encoding), self.assertRaisesRegex(m.IntegrityError, "UTF-8"):
                policy.parse_metadata(document.encode(encoding))

    def install_policy(self, build_root, entries):
        path = self.root / m.metadata_path(build_root)
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(m.metadata_bytes(entries))

    def test_installed_checksum_policies_allow_exact_convention_subset(self):
        key = next(iter(self.entries))
        self.install_policy(".", self.entries)
        self.install_policy("convention-plugins", {key: self.entries[key]})
        receipt = policy.check_metadata(self.root)
        self.assertTrue(receipt["standalone_is_subset"])
        self.assertFalse(receipt["dependency_graph_verified"])
        self.assertEqual(1, receipt["files"][m.metadata_path("convention-plugins")]["artifacts"])

    def test_installed_checksum_policies_require_both_nonempty_files(self):
        self.install_policy(".", self.entries)
        with self.assertRaisesRegex(m.IntegrityError, "Required integrity paths are missing: convention-plugins/"):
            policy.check_metadata(self.root)
        self.install_policy("convention-plugins", {})
        with self.assertRaisesRegex(m.IntegrityError, "contains no artifact hashes"):
            policy.check_metadata(self.root)

    def test_installed_checksum_policies_reject_missing_or_conflicting_hashes(self):
        self.install_policy(".", self.entries)
        key = next(iter(self.entries))
        for artifact, checksum, failure in (
            ((*key[:3], "absent.jar"), self.entries[key], "is missing 1"),
            (key, "0" * 64, "Conflicting SHA256"),
        ):
            with self.subTest(artifact=artifact, failure=failure):
                self.install_policy("convention-plugins", {artifact: checksum})
                with self.assertRaisesRegex(m.IntegrityError, failure):
                    policy.check_metadata(self.root)
