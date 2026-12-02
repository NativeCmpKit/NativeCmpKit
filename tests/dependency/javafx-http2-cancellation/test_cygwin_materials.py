"""Check the path boundary at Git for Windows GPG without starting an installer."""

from pathlib import Path
from subprocess import CompletedProcess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

from cygwin_materials import CYGWIN_FINGERPRINT, verify_index


class CygwinSignatureTest(unittest.TestCase):
    def test_gpg_receives_relative_owned_files_and_the_expected_signer_is_required(self):
        with TemporaryDirectory(prefix="cygwin input files ") as scratch:
            directory = Path(scratch)
            index, signature, public_key, gpg = (
                directory / name for name in ("index", "signature", "key", "gpg.exe")
            )
            for path, payload in ((index, b"index"), (signature, b"signature"), (public_key, b"key"), (gpg, b"exe")):
                path.write_bytes(payload)

            def run_gpg(args, *, cwd, check, timeout, **options):
                self.assertEqual(args[:5], [
                    str(gpg.resolve()), "--homedir", ".", "--batch", "--no-auto-key-retrieve",
                ])
                self.assertNotEqual(cwd, directory)
                self.assertEqual((cwd / "cygwin-key.asc").read_bytes(), public_key.read_bytes())
                self.assertEqual((cwd / "setup.xz.sig").read_bytes(), signature.read_bytes())
                self.assertEqual((cwd / "setup.xz").read_bytes(), index.read_bytes())
                self.assertTrue(check)
                self.assertEqual(timeout, 30)
                if args[5] == "--import":
                    self.assertEqual(args[5:], ["--import", "cygwin-key.asc"])
                    return CompletedProcess(args, 0)
                self.assertEqual(args[5:], ["--status-fd", "1", "--verify", "setup.xz.sig", "setup.xz"])
                return CompletedProcess(args, 0, f"[GNUPG:] VALIDSIG {signer} {signer}\n")

            with patch("cygwin_materials.subprocess.run", side_effect=run_gpg) as run:
                signer = CYGWIN_FINGERPRINT
                verify_index(index, signature, public_key, gpg)
                signer = "f" * 40
                with self.assertRaisesRegex(ValueError, "expected release signature"):
                    verify_index(index, signature, public_key, gpg)
            self.assertEqual(run.call_count, 4)
