# SPDX-License-Identifier: Apache-2.0
"""Exercise the real CI dispatcher in a disposable checkout."""
from contextlib import redirect_stderr
import io
import os
from pathlib import Path
import sys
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
        self.modules = []
        for name in ("offline_tooling_reuse.py", "offline_tooling_ci_parallel734.py", "archived_source_controls.py"):
            (self.directory / name).write_bytes(Path(reuse.__file__).with_name(name).read_bytes())

    def fixture(self, name, body):
        source = textwrap.indent(textwrap.dedent(body).strip(), " " * 8)
        self.module(name, FIXTURE.replace("        BODY", source))

    def module(self, name, source):
        self.modules.append(name)
        (self.directory / (name + ".py")).write_text(source)

    def execute(self, seconds=10, *, limit=None, reap_descendants=False):
        logs = []
        original = reuse.scope_summary
        command = reuse.scope_command(*reuse.SCOPES[3])
        selected = [*command, "--modules", *sorted(self.modules)]
        if limit is not None or reap_descendants:
            script = self.directory / "fixture_dispatch.py"
            script.write_text(textwrap.dedent(f"""\
                import ctypes
                import os
                import sys
                import offline_tooling_reuse as reuse

                reuse.MAX_LOG_BYTES = {limit if limit is not None else reuse.MAX_LOG_BYTES}
                if {reap_descendants}:
                    assert ctypes.CDLL(None).prctl(36, 1, 0, 0, 0) == 0
                status = reuse.ci_scope(sys.argv[1:])
                if {reap_descendants}:
                    os.waitpid(-1, 0)
                raise SystemExit(status)
            """))
            selected = ["python3", "-B", "scripts/ci/fixture_dispatch.py", *sorted(self.modules)]

        def collect(scope, code, output):
            logs.append(output)
            return original(scope, code, output)

        with redirect_stderr(io.StringIO()), patch.object(reuse, "scope_summary", side_effect=collect), \
                patch.object(reuse, "scope_command", side_effect=[selected, command]):
            result = reuse.execute_scope(self.root, reuse.SCOPES[3], seconds)
        return result, logs[0]

    def test_full_ci_scope_refuses_local_discovery_before_globbing(self):
        for env in ({}, {"GITHUB_ACTIONS": "true"}, {"RUNNER_ENVIRONMENT": "github-hosted"},
                    {"GITHUB_ACTIONS": "true", "RUNNER_ENVIRONMENT": "self-hosted"}):
            with self.subTest(env=env), patch.dict(os.environ, {"PATH": "/usr/bin", **env}, clear=True), \
                    patch.object(Path, "cwd", return_value=reuse.ROOT), patch.object(Path, "glob") as glob:
                child = reuse.scope_environment(self.root, self.root)
                self.assertNotIn("GITHUB_ACTIONS", child)
                self.assertNotIn("RUNNER_ENVIRONMENT", child)
                with self.assertRaisesRegex(ValueError, "GitHub-hosted runner"):
                    reuse.ci_scope()
                glob.assert_not_called()

    def test_hosted_scope_propagates_both_markers_and_discovers_all_test_files(self):
        home, temporary = self.root / "home", self.root / "tmp"
        home.mkdir()
        temporary.mkdir()
        self.module("test_alpha", "")
        self.module("test_omega", "")
        (self.directory / "test_directory.py").mkdir()
        hosted = {"GITHUB_ACTIONS": "true", "RUNNER_ENVIRONMENT": "github-hosted"}
        with patch.dict(os.environ, {"PATH": "/usr/bin", **hosted}, clear=True):
            child = reuse.scope_environment(home, temporary)
        self.assertEqual(hosted, {name: child[name] for name in hosted})
        with patch.dict(os.environ, child, clear=True), patch.object(sys, "dont_write_bytecode", True), \
                patch.object(Path, "cwd", return_value=self.root), patch.object(reuse, "ROOT", self.root), \
                patch.object(reuse, "run_ci_modules", return_value=0) as dispatch:
            self.assertEqual(0, reuse.ci_scope())
        self.assertEqual((["test_alpha", "test_omega"], home, temporary), dispatch.call_args.args[:3])

    def test_empty_suites_do_not_create_an_unassigned_worker(self):
        self.fixture("test_alpha", "pass")
        self.module("test_empty_one", "")
        self.module("test_empty_two", "")
        result, output = self.execute()
        self.assertTrue(result["passed"], output)
        self.assertEqual(1, result["tests"])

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
        self.module("test_import", 'raise RuntimeError("controlled import failure")\n')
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

    def test_aggregate_output_budget_includes_all_workers_and_refusal_diagnostics(self):
        cap = 4096
        self.fixture("test_alpha", 'os.write(1, b"a" * 2500)')
        self.fixture("test_omega", 'os.write(2, b"b" * 2500)')
        result, output = self.execute(limit=cap)
        self.assertEqual(2, result["returncode"])
        self.assertLessEqual(len(output), cap)
        self.assertIn(b"aggregate output bound", output)
        self.assertNotIn(b"\nRan ", output)

        self.modules.clear()
        # This raw output fits by itself, but its mandatory malformed-packet
        # diagnostic would take the combined output over the limit.
        self.module("test_abort", """\
import os
import unittest

class Fixture(unittest.TestCase):
    def test_body(self):
        os.write(2, b"x" * 4000)
        os._exit(0)
""")
        result, complete = self.execute()
        self.assertIn(b"CI worker result refused", complete)
        result, output = self.execute(limit=len(complete) - 1)
        self.assertEqual(2, result["returncode"])
        self.assertLess(len(output), len(complete))
        self.assertIn(b"aggregate output bound", output)

    def test_pipe_drains_descendant_output_after_the_worker_exits(self):
        self.fixture("test_tail", """
            worker = os.getpid()
            if os.fork() == 0:
                while os.getppid() == worker:
                    time.sleep(0.01)
                os.write(1, b"post-exit stdout\\n")
                os.write(2, b"post-exit stderr\\n")
                os._exit(0)
        """)
        result, output = self.execute(reap_descendants=True)
        self.assertTrue(result["passed"], output)
        self.assertEqual(1, result["tests"])
        self.assertIn(b"post-exit stdout\npost-exit stderr\n\nRan ", output)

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
