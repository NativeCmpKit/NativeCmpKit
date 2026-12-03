#!/usr/bin/env python3
"""Run and verify the real Showcase Compose UI tests on the desktop JVM."""

from __future__ import annotations

import json
import os
import platform
import shutil
import subprocess
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
TEST_CLASS = "io.github.apdelrahman1911.nativecmpkit.sample.screens.ShowcaseDesktopTest"
EXPECTED = {
    "homeSearchOpensKnownLimitations",
    "progressDialogExposesIndeterminateProgressAndDismissal",
}
REPORT = ROOT / f"sample/common/build/test-results/desktopTest/TEST-{TEST_CLASS}.xml"


def report_signature(report: Path):
    try:
        stat = report.stat()
    except FileNotFoundError:
        return None
    return stat.st_ino, stat.st_size, stat.st_mtime_ns, stat.st_ctime_ns


def verified_tests(report: Path, previous_signature) -> list[str]:
    current = report_signature(report)
    if current is None or current == previous_signature:
        raise ValueError(f"No fresh test report at {report}")
    cases = ET.parse(report).getroot().findall("testcase")
    names = [case.get("name", "").removesuffix("[desktop]").removesuffix("()") for case in cases]
    if len(names) != len(EXPECTED) or set(names) != EXPECTED:
        raise ValueError(f"Expected {sorted(EXPECTED)}, got {names}")
    for case in cases:
        if case.get("classname") != TEST_CLASS or any(
            child.tag in ("failure", "error", "skipped") for child in case
        ):
            raise ValueError(f"Unexpected result for {case.get('name')}")
    return sorted(names)


def main() -> None:
    host = platform.system()
    wrapper = ROOT / ("gradlew.bat" if host == "Windows" else "gradlew")
    command = [str(wrapper), ":sample:common:desktopTest", "--tests", TEST_CLASS, "--rerun"]
    if host == "Linux" and not os.environ.get("DISPLAY"):
        if not shutil.which("xvfb-run"):
            raise SystemExit("Desktop verification requires DISPLAY or xvfb-run.")
        command[:0] = ["xvfb-run", "-a"]

    previous = report_signature(REPORT)
    process = subprocess.run(command, cwd=ROOT, check=False)
    if process.returncode:
        raise SystemExit(process.returncode)
    try:
        tests = verified_tests(REPORT, previous)
    except (ValueError, OSError, ET.ParseError) as error:
        raise SystemExit(str(error)) from error
    print(json.dumps({"host": host, "passed": tests, "report": str(REPORT.relative_to(ROOT))}))


if __name__ == "__main__":
    main()
