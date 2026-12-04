#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Require per-library test coverage in fresh scripts/audit/summarize_junit.py output.

Pass --lane for each lane present in a lane-specific CI job. By default all
four lanes are required. Use a clean report tree and force Gradle test execution
before summarizing. A summary alone cannot detect cached or stale XML.
"""
import argparse
from collections import Counter
import json
from pathlib import Path, PurePosixPath

# Use checkout-relative module directories, including the original permissions
# subdirectories. Gradle project renames do not change the report paths.
ALL_LANES = {
    "nativecmpkit-camera-picker": 1,
    "nativecmpkit-file-picker": 1,
    "nativecmpkit-file-picker-coil": 1,
    "nativecmpkit-geo": 1,
    "nativecmpkit-io": 1,
    "nativecmpkit-navigation": 1,
    "nativecmpkit-permissions/background-location": 1,
    "nativecmpkit-permissions/bluetooth": 1,
    "nativecmpkit-permissions/calendar": 1,
    "nativecmpkit-permissions/camera": 1,
    "nativecmpkit-permissions/contacts": 1,
    "nativecmpkit-permissions/core": 1,
    "nativecmpkit-permissions/gallery": 1,
    "nativecmpkit-permissions/location": 1,
    "nativecmpkit-permissions/microphone": 1,
    "nativecmpkit-permissions/notifications": 1,
    "nativecmpkit-permissions/wifi": 1,
    "nativecmpkit-share": 1,
    "nativecmpkit-ui": 1,
    "nativecmpkit-webview": 1,
}
WITH_ICONS = {**ALL_LANES, "nativecmpkit-cupertino-icons": 1}
CONTRACT = {
    "desktop": ("desktopTest", WITH_ICONS),
    "androidHostTest": ("testAndroidHostTest", ALL_LANES),
    "jsBrowserTest": ("jsBrowserTest", WITH_ICONS),
    "wasmJsBrowserTest": ("wasmJsBrowserTest", WITH_ICONS),
}
COUNT_FIELDS = ("tests", "failures", "errors", "skipped")


def unique_keys(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError(f"duplicate JSON key: {key}")
        result[key] = value
    return result


def check_inventory(summary, lanes):
    if not isinstance(summary, dict) or summary.get("parse_errors") != []:
        raise ValueError("expected a JUnit summary with zero parse errors")
    reports = summary.get("reports")
    report_files = summary.get("report_files")
    if not isinstance(reports, list) or type(report_files) is not int or report_files != len(reports):
        raise ValueError("invalid JUnit report inventory")

    paths = set()
    counts = Counter()
    failures = Counter()
    for report in reports:
        if not isinstance(report, dict):
            raise ValueError("invalid JUnit report entry")
        path = report.get("path")
        module = report.get("module")
        task = report.get("task")
        if not all(isinstance(value, str) and value for value in (path, module, task)):
            raise ValueError("report path, module and task are required")
        path = path.replace("\\", "/")  # summarize_junit records host-native paths.
        parts = PurePosixPath(path).parts
        module_parts = () if module == ":" else tuple(module.split("/"))
        prefix = (*module_parts, "build", "test-results", task)
        if (path in paths or path != "/".join(parts) or ".." in parts
                or parts[:len(prefix)] != prefix or len(parts) <= len(prefix)
                or not parts[-1].startswith("TEST-") or not parts[-1].endswith(".xml")):
            raise ValueError(f"invalid or duplicate JUnit report path: {path}")
        paths.add(path)
        if any(type(report.get(key)) is not int or report[key] < 0 for key in COUNT_FIELDS):
            raise ValueError(f"invalid JUnit counts: {path}")
        if report["failures"] + report["errors"] + report["skipped"] > report["tests"]:
            raise ValueError(f"inconsistent JUnit counts: {path}")
        counts[task, module] += report["tests"] - report["skipped"]
        failures[task, module] += report["failures"] + report["errors"]

    findings = []
    for lane in lanes:
        task, minima = CONTRACT[lane]
        for module, minimum in minima.items():
            key = task, module
            if key not in counts:
                findings.append(f"{lane}: {module} missing JUnit reports")
            elif counts[key] < minimum:
                findings.append(f"{lane}: {module} executed {counts[key]}, requires {minimum}")
            if failures[key]:
                findings.append(f"{lane}: {module} has {failures[key]} failures or errors")
    return findings


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("summary", type=Path)
    parser.add_argument("--lane", action="append", choices=CONTRACT)
    args = parser.parse_args()
    lanes = list(dict.fromkeys(args.lane or CONTRACT))
    try:
        summary = json.loads(args.summary.read_text(encoding="utf-8"), object_pairs_hook=unique_keys)
        findings = check_inventory(summary, lanes)
    except (OSError, ValueError) as error:
        parser.exit(1, f"{error}\n")
    if findings:
        parser.exit(1, "\n".join(findings) + "\n")
    for lane in lanes:
        print(f"{lane}: all {len(CONTRACT[lane][1])} expected modules meet their JUnit minimums")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
