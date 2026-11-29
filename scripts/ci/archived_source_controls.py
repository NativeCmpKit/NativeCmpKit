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


def archived_source_controls(revision, methods=None):
    """Keep the original unittest names and run only the specified cases in isolation."""
    if re.fullmatch(r"[0-9a-f]{40}", revision) is None:
        raise ValueError("A full historical commit is required")

    def decorate(owner):
        module = Path(sys.modules[owner.__module__].__file__).stem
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
            source = checkout
            return source

        def bind(method):
            @wraps(method)
            def run(self):
                checkout = snapshot()
                case = f"{module}.{owner.__name__}.{method.__name__}"
                environment = {**os.environ, "PYTHONPATH": str(checkout / "scripts/ci"), "PYTHONNOUSERSITE": "1"}
                result = subprocess.run([sys.executable, "-B", "-m", "unittest", "-v", case], cwd=checkout,
                                        env=environment, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                        text=True, timeout=60)
                if (result.returncode != 0 or not re.search(r"(?m)^Ran 1 test in\b", result.stdout)
                        or not result.stdout.rstrip().endswith("\nOK")):
                    self.fail(f"Historical control {case} at {revision} exited {result.returncode}\n{result.stdout[-4000:]}")
            return run

        for name in selected:
            setattr(owner, name, bind(getattr(owner, name)))
        return owner

    return decorate
