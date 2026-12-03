# SPDX-License-Identifier: Apache-2.0
"""Exercise the real CI dispatcher in a disposable checkout."""
from contextlib import redirect_stderr
import io
import os
from pathlib import Path
import tempfile
import textwrap
import unittest
from unittest.mock import patch

import offline_tooling_reuse as reuse
import test_offline_tooling_reuse as fixtures


FIXTURE = """
import os
from pathlib import Path
import sys
import time
import unittest

class Fixture(unittest.TestCase):
    def test_body(self):
        assert sys.dont_write_bytecode
        assert os.environ["PYTHONDONTWRITEBYTECODE"] == "1"
        temporary = Path(os.environ["TMPDIR"])
        (temporary.parent / (__name__ + "-started")).write_text(str(temporary))
        BODY
"""


class OfflineToolingModuleWorkersTests(unittest.TestCase):
    def setUp(self):
        private = tempfile.TemporaryDirectory(prefix="ci-module-workers-")
        self.addCleanup(private.cleanup)
        self.root = Path(private.name)
        self.directory = self.root / "scripts/ci"
        self.directory.mkdir(parents=True)
        for name in ("offline_tooling_reuse.py", "offline_tooling_ci_parallel734.py", "archived_source_controls.py"):
            (self.directory / name).write_bytes(Path(reuse.__file__).with_name(name).read_bytes())

    def fixture(self, name, body):
        source = textwrap.indent(textwrap.dedent(body).strip(), " " * 8)
        (self.directory / (name + ".py")).write_text(FIXTURE.replace("        BODY", source))

    def execute(self, seconds=10):
        logs = []
        original = reuse.scope_summary

        def collect(scope, code, output):
            logs.append(output)
            return original(scope, code, output)

        with redirect_stderr(io.StringIO()), patch.object(reuse, "scope_summary", side_effect=collect):
            result = reuse.execute_scope(self.root, reuse.SCOPES[3], seconds)
        return result, logs[0]

    @unittest.skipUnless(len(os.sched_getaffinity(0)) >= 2, "Requires two available CPUs")
    def test_overlapping_modules_have_private_workers_and_emit_in_discovery_order(self):
        self.fixture("test_alpha", """
            peer = temporary.parent / "test_omega-finished"
            deadline = time.monotonic() + 5
            while not peer.exists():
                self.assertLess(time.monotonic(), deadline)
                time.sleep(0.01)
            self.assertNotEqual(str(temporary), peer.read_text())
            print("alpha output", flush=True)
        """)
        self.fixture("test_omega", """
            print("omega output", flush=True)
            (temporary.parent / "test_omega-finished").write_text(str(temporary))
        """)
        result, output = self.execute()
        self.assertTrue(result["passed"], output)
        self.assertEqual(2, result["tests"])
        self.assertLess(output.index(b"alpha output"), output.index(b"omega output"))
        self.assertEqual(1, output.count(b"\nRan "))
        self.assertEqual(reuse.digest(output), result["output_sha256"])
        self.assertEqual(len(output), result["output_bytes"])
        self.assertEqual(reuse.scope_command(*reuse.SCOPES[3]), result["command"])

    def test_failure_skip_and_import_error_keep_module_diagnostics_and_refuse(self):
        self.fixture("test_fail", 'self.fail("controlled assertion")')
        self.fixture("test_skip", 'self.skipTest("controlled skip")')
        (self.directory / "test_import.py").write_text('raise RuntimeError("controlled import failure")\n')
        self.fixture("test_pass", "pass")
        result, output = self.execute()
        self.assertFalse(result["passed"])
        self.assertEqual(1, result["returncode"])
        self.assertEqual(4, result["tests"])
        self.assertIn(b"FAILED (failures=1, errors=1, skipped=1)", output)
        self.assertIn(b"controlled assertion", output)
        self.assertIn(b"controlled import failure", output)
        for name in ("test_fail", "test_import", "test_skip"):
            self.assertIn(f'"modules":["{name}"]'.encode(), output)

    def test_abrupt_exit_cannot_be_counted_as_a_success(self):
        self.fixture("test_abort", "os._exit(0)")
        result, output = self.execute()
        self.assertFalse(result["passed"])
        self.assertEqual(2, result["returncode"])
        self.assertEqual(0, result["tests"])
        self.assertIn(b"CI worker result refused for test_abort (exit 0)", output)

    def test_outer_deadline_refuses_a_live_worker(self):
        self.fixture("test_slow", "time.sleep(30)")
        with self.assertRaisesRegex(ValueError, "total time/output bound"):
            self.execute(seconds=0.4)

    def test_reuse_accepts_the_parallel_scope_receipt_and_refuses_the_previous_command(self):
        self.fixture("test_green", "pass")
        result, output = self.execute()
        self.assertTrue(result["passed"], output)
        signature = fixtures.model_signature()
        receipt = fixtures.model_receipt(signature)
        receipt["scope_results"][3] = result
        archive = fixtures.archive_receipt(receipt)
        evidence = fixtures.model_envelopes(signature, archive)
        self.assertTrue(reuse.check(signature, archive, *evidence, now=fixtures.NOW)["eligible"])

        result["command"] = ["python3", "-B", "scripts/ci/offline_tooling_ci_parallel734.py"]
        archive = fixtures.archive_receipt(receipt)
        evidence = fixtures.model_envelopes(signature, archive)
        with self.assertRaisesRegex(ValueError, "foreign offline scope outcome"):
            reuse.check(signature, archive, *evidence, now=fixtures.NOW)
