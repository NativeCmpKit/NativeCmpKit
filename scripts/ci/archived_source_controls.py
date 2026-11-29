# SPDX-License-Identifier: Apache-2.0
"""Run byte-bound historical controls against the source revision they certify."""
from functools import wraps
import os
from pathlib import Path
import re
import subprocess
import sys
import tarfile
from tempfile import TemporaryDirectory
import unittest


ROOT = Path(__file__).resolve().parents[2]
PROTECTED = "scripts/ci/test_javafx_ordinary_success_trace.py"
EXCLUSIONS = (
    f":(exclude){PROTECTED}",
    ":(exclude)AGENTS.md",
    ":(exclude,glob)docs/**/evidence/**",
    ":(exclude,glob)docs/**/upstream-snapshots/**",
)


def archived_source_controls(revision, methods=None, *, timeout=60, use_current_case=False):
    """Run named historical cases or a corrected case against an isolated Git snapshot."""
    if re.fullmatch(r"[0-9a-f]{40}", revision) is None:
        raise ValueError("A full historical commit is required")

    def decorate(owner):
        test_file = Path(sys.modules[owner.__module__].__file__).resolve()
        module = test_file.stem
        if use_current_case:
            relative_test = test_file.relative_to(ROOT)
            if relative_test.parent != Path("scripts/ci") or relative_test.as_posix() == PROTECTED:
                raise ValueError("A corrected case must be an owned CI test module")
        current_runner = Path("scripts/ci") / f"current_{module}.py"
        available = unittest.defaultTestLoader.getTestCaseNames(owner)
        selected = available if methods is None else methods
        if not selected or not set(selected) <= set(available) or len(set(selected)) != len(selected):
            raise ValueError("Historical controls must identify distinct existing test methods")
        source = None

        def snapshot():
            nonlocal source
            if source is not None:
                return source

            def clean():
                nonlocal source
                staging.cleanup()
                source = None

            staging = TemporaryDirectory(prefix="nativecmpkit-historical-controls-")
            owner.addClassCleanup(clean)
            folder = Path(staging.name)
            archive = folder / "source.tar"
            with archive.open("xb") as output:
                subprocess.run(["git", "-C", str(ROOT), "archive", "--format=tar", revision, "--", ".", *EXCLUSIONS],
                               stdout=output, check=True, timeout=45)
            checkout = folder / "checkout"
            checkout.mkdir()
            with tarfile.open(archive) as package:
                if any(member.name == PROTECTED or not (member.isfile() or member.isdir()) for member in package.getmembers()):
                    raise ValueError("Historical source archive contains an inadmissible entry")
                package.extractall(checkout, filter="data")
            archive.unlink()
            (folder / "tmp").mkdir()
            if use_current_case:
                # Leave the original case and every historical input byte intact.
                with (checkout / current_runner).open("xb") as test:
                    test.write(test_file.read_bytes())
            source = checkout
            return source

        def bind(method):
            @wraps(method)
            def run(self):
                checkout = snapshot()
                case = f"{module}.{owner.__name__}.{method.__name__}"
                private_temp = str(checkout.parent / "tmp")
                environment = {**os.environ, "PYTHONPATH": str(checkout / "scripts/ci"),
                               "PYTHONNOUSERSITE": "1", "TMPDIR": private_temp, "TMP": private_temp, "TEMP": private_temp}
                if use_current_case:
                    invocation = [str(current_runner), "-v", f"{owner.__name__}.{method.__name__}"]
                else:
                    invocation = ["-m", "unittest", "-v", case]
                result = subprocess.run([sys.executable, "-B", *invocation], cwd=checkout,
                                        env=environment, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                        text=True, timeout=timeout)
                if (result.returncode != 0 or not re.search(r"(?m)^Ran 1 test in\b", result.stdout)
                        or not result.stdout.rstrip().endswith("\nOK")):
                    self.fail(f"Historical control {case} at {revision} exited {result.returncode}\n{result.stdout[-4000:]}")
            return run

        def current_fixture(fixture):
            @wraps(fixture)
            def run(self):
                if self._testMethodName not in selected:
                    fixture(self)
            return run

        # Historical cases execute the original per-test fixtures in the child.
        # Current fixtures may mock subprocess and should only wrap current cases.
        owner.setUp = current_fixture(owner.setUp)
        owner.tearDown = current_fixture(owner.tearDown)
        for name in selected:
            setattr(owner, name, bind(getattr(owner, name)))
        return owner

    return decorate
