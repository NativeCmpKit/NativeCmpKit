#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Execute linked Kotlin/Native iosSimulatorArm64 test.kexe binaries on DarwinKit x86sim (Linux).

Boots an owned x86sim iOS Simulator device, runs each pre-linked test.kexe via
`x86sim --phone <device> spawn --timeout <sec> <kexe> --ktest_logger=TEAMCITY`,
parses the Kotlin/Native TeamCity test events, writes Gradle-compatible JUnit XML
reports under `<module>/build/test-results/iosSimulatorArm64Test/`, and emits a
JSON execution receipt. Fails closed on missing binaries, spawn errors, test
failures, or zero executed tests.
"""
from __future__ import annotations

import argparse
from dataclasses import dataclass, field
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET

DEFAULT_IOS_BUILD = "24B8117"
DEFAULT_DEVICE_MODEL = "iPhone 17 Pro"
DEFAULT_DEVICE_NAME = "nativra-kmp-sim"

_TC_LINE_RE = re.compile(r"##teamcity\[(\w+)\s+(.*)\]\s*$")
_TC_ATTR_RE = re.compile(r"(\w+)='((?:[^'|]|\|.)*)'")


def unescape_teamcity(value: str) -> str:
    """Decode Kotlin/Native TeamCity message escaping."""
    out: list[str] = []
    i = 0
    n = len(value)
    mapping = {"'": "'", "n": "\n", "r": "\r", "[": "[", "]": "]", "|": "|"}
    while i < n:
        ch = value[i]
        if ch == "|" and i + 1 < n:
            nxt = value[i + 1]
            if nxt in mapping:
                out.append(mapping[nxt])
                i += 2
                continue
        out.append(ch)
        i += 1
    return "".join(out)


def parse_teamcity_attrs(raw: str) -> dict[str, str]:
    return {m.group(1): unescape_teamcity(m.group(2)) for m in _TC_ATTR_RE.finditer(raw)}


@dataclass
class TestCaseResult:
    classname: str
    name: str
    status: str = "passed"  # passed | failed | skipped
    duration_ms: int = 0
    message: str = ""
    details: str = ""


@dataclass
class ParsedTestRun:
    cases: list[TestCaseResult] = field(default_factory=list)

    @property
    def total(self) -> int:
        return len(self.cases)

    @property
    def failed(self) -> int:
        return sum(1 for c in self.cases if c.status == "failed")

    @property
    def skipped(self) -> int:
        return sum(1 for c in self.cases if c.status == "skipped")

    @property
    def passed(self) -> int:
        return sum(1 for c in self.cases if c.status == "passed")


def parse_teamcity_output(text: str, default_suite: str) -> ParsedTestRun:
    """Parse Kotlin/Native `--ktest_logger=TEAMCITY` output into structured test cases."""
    suite_stack: list[str] = []
    active: dict[tuple[str, str], TestCaseResult] = {}
    ordered: list[TestCaseResult] = []

    for line in text.splitlines():
        match = _TC_LINE_RE.search(line)
        if not match:
            continue
        event, raw_attrs = match.group(1), match.group(2)
        attrs = parse_teamcity_attrs(raw_attrs)
        name = attrs.get("name", "")
        if event == "testSuiteStarted":
            suite_stack.append(name or default_suite)
        elif event == "testSuiteFinished":
            if suite_stack:
                suite_stack.pop()
        elif event == "testStarted":
            classname = suite_stack[-1] if suite_stack else default_suite
            case = TestCaseResult(classname=classname, name=name)
            active[(classname, name)] = case
            ordered.append(case)
        elif event == "testFailed":
            classname = suite_stack[-1] if suite_stack else default_suite
            key = (classname, name)
            case = active.get(key)
            if case is None:
                case = TestCaseResult(classname=classname, name=name)
                active[key] = case
                ordered.append(case)
            case.status = "failed"
            case.message = attrs.get("message", "")
            case.details = attrs.get("details", "")
        elif event == "testIgnored":
            classname = suite_stack[-1] if suite_stack else default_suite
            key = (classname, name)
            case = active.get(key)
            if case is None:
                case = TestCaseResult(classname=classname, name=name)
                active[key] = case
                ordered.append(case)
            case.status = "skipped"
            case.message = attrs.get("message", "")
        elif event == "testFinished":
            classname = suite_stack[-1] if suite_stack else default_suite
            key = (classname, name)
            case = active.get(key)
            if case is not None and "duration" in attrs:
                try:
                    case.duration_ms = int(attrs["duration"])
                except ValueError:
                    case.duration_ms = 0

    return ParsedTestRun(cases=ordered)


def _slugify(name: str) -> str:
    return re.sub(r"[^A-Za-z0-9._-]+", "_", name).strip("_") or "suite"


def write_junit_xmls(parsed: ParsedTestRun, output_dir: Path, fallback_suite: str) -> list[Path]:
    """Write DTD-free Gradle-compatible JUnit XML reports grouped by classname."""
    output_dir.mkdir(parents=True, exist_ok=True)
    grouped: dict[str, list[TestCaseResult]] = {}
    for case in parsed.cases:
        grouped.setdefault(case.classname or fallback_suite, []).append(case)

    written: list[Path] = []
    for suite_name, cases in sorted(grouped.items()):
        failures = sum(1 for c in cases if c.status == "failed")
        skipped = sum(1 for c in cases if c.status == "skipped")
        total_time = sum(c.duration_ms for c in cases) / 1000.0
        suite_el = ET.Element(
            "testsuite",
            attrib={
                "name": suite_name,
                "tests": str(len(cases)),
                "failures": str(failures),
                "errors": "0",
                "skipped": str(skipped),
                "time": f"{total_time:.3f}",
            },
        )
        for case in cases:
            tc_el = ET.SubElement(
                suite_el,
                "testcase",
                attrib={
                    "classname": case.classname,
                    "name": case.name,
                    "time": f"{case.duration_ms / 1000.0:.3f}",
                },
            )
            if case.status == "failed":
                fail_el = ET.SubElement(tc_el, "failure", attrib={"message": case.message or "test failed"})
                if case.details:
                    fail_el.text = case.details
            elif case.status == "skipped":
                ET.SubElement(tc_el, "skipped")

        xml_path = output_dir / f"TEST-{_slugify(suite_name)}.xml"
        tree = ET.ElementTree(suite_el)
        ET.indent(tree, space="  ")
        tree.write(xml_path, encoding="utf-8", xml_declaration=True)
        written.append(xml_path)
    return written


def parse_target_spec(spec: str) -> tuple[str, Path, str | None]:
    """Parse '<module>=<kexe_path>[::<ktest_gradle_filter>]'."""
    if "=" not in spec:
        raise ValueError(f"Target spec must be '<module>=<kexe_path>[::filter]', got {spec!r}")
    module, rest = spec.split("=", 1)
    module = module.strip()
    if not module:
        raise ValueError(f"Empty module name in target spec {spec!r}")
    if "::" in rest:
        kexe_str, filt = rest.split("::", 1)
        filt = filt.strip() or None
    else:
        kexe_str, filt = rest, None
    return module, Path(kexe_str.strip()), filt


def _sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def _run_checked(cmd: list[str], *, timeout: int | None = None, env: dict[str, str] | None = None) -> subprocess.CompletedProcess:
    print(f"+ {' '.join(cmd)}", flush=True)
    return subprocess.run(cmd, timeout=timeout, env=env, check=True)


def boot_x86sim(x86sim_bin: str, device: str, model: str, ios_build: str, fidelity: str, log_dir: Path) -> None:
    log_dir.mkdir(parents=True, exist_ok=True)
    _run_checked([x86sim_bin, "device", "create", "--model", model, "--ios", ios_build, device], timeout=120)
    _run_checked([x86sim_bin, "--phone", device, "fidelity", fidelity], timeout=60)
    boot_log = log_dir / f"x86sim-boot-{device}.log"
    with boot_log.open("wb") as fh:
        print(f"+ {x86sim_bin} start {device} --wait 120 (logging to {boot_log})", flush=True)
        subprocess.run([x86sim_bin, "start", device, "--wait", "120"], stdout=fh, stderr=subprocess.STDOUT, timeout=300, check=True)
    _run_checked([x86sim_bin, "--phone", device, "wait", "home", "600"], timeout=620)


def stop_x86sim(x86sim_bin: str, device: str) -> None:
    subprocess.run([x86sim_bin, "stop", device], timeout=30, check=False, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def run_kexe_on_x86sim(
    x86sim_bin: str,
    device: str,
    module: str,
    kexe: Path,
    ktest_filter: str | None,
    *,
    timeout: int,
    root: Path,
    log_dir: Path,
    allow_zero_tests: bool = False,
) -> dict:
    abs_kexe = kexe if kexe.is_absolute() else (root / kexe)
    if not abs_kexe.is_file():
        return {
            "module": module,
            "binary": str(kexe),
            "filter": ktest_filter,
            "exists": False,
            "exit_code": 127,
            "executed": 0,
            "passed": 0,
            "failed": 0,
            "skipped": 0,
            "junit_files": [],
            "ok": False,
            "error": f"Missing linked test binary: {abs_kexe}",
        }

    cmd = [
        x86sim_bin, "--phone", device, "spawn",
        "--timeout", str(timeout),
        str(abs_kexe),
        "--ktest_logger=TEAMCITY",
    ]
    if ktest_filter:
        cmd.append(f"--ktest_gradle_filter={ktest_filter}")

    print(f"+ {' '.join(cmd)}", flush=True)
    proc = subprocess.run(
        cmd,
        cwd=str(root),
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        timeout=timeout + 30,
        check=False,
    )
    output = proc.stdout or ""
    log_dir.mkdir(parents=True, exist_ok=True)
    log_path = log_dir / f"{_slugify(module)}.log"
    log_path.write_text(output, encoding="utf-8")

    parsed = parse_teamcity_output(output, default_suite=module)
    junit_dir = root / module / "build" / "test-results" / "iosSimulatorArm64Test"
    junit_files = write_junit_xmls(parsed, junit_dir, fallback_suite=module) if parsed.total > 0 else []

    ok = (
        proc.returncode == 0
        and parsed.failed == 0
        and (parsed.total > 0 or allow_zero_tests)
    )
    print(
        f"[x86sim-kmp] {module}: exit={proc.returncode} total={parsed.total} "
        f"passed={parsed.passed} failed={parsed.failed} skipped={parsed.skipped} ok={ok}",
        flush=True,
    )
    if not ok:
        tail = "\n".join(output.splitlines()[-40:])
        print(f"--- tail of {log_path} ---\n{tail}\n--- end tail ---", flush=True)

    return {
        "module": module,
        "binary": str(kexe),
        "binary_sha256": _sha256_file(abs_kexe),
        "filter": ktest_filter,
        "exists": True,
        "exit_code": proc.returncode,
        "executed": parsed.total,
        "passed": parsed.passed,
        "failed": parsed.failed,
        "skipped": parsed.skipped,
        "junit_files": [str(p.relative_to(root)) for p in junit_files],
        "log": str(log_path.relative_to(root)) if log_path.is_relative_to(root) else str(log_path),
        "ok": ok,
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--target", action="append", required=True,
                        help="Target spec '<module_dir>=<kexe_path>[::<ktest_gradle_filter>]' (repeatable)")
    parser.add_argument("--x86sim", default=os.environ.get("X86SIM_BIN") or shutil.which("x86sim") or "x86sim")
    parser.add_argument("--device", default=DEFAULT_DEVICE_NAME)
    parser.add_argument("--model", default=DEFAULT_DEVICE_MODEL)
    parser.add_argument("--ios-build", default=os.environ.get("DARWINKIT_IOS_BUILD", DEFAULT_IOS_BUILD))
    parser.add_argument("--fidelity", default="1x")
    parser.add_argument("--timeout", type=int, default=300)
    parser.add_argument("--reuse-booted", action="store_true")
    parser.add_argument("--allow-zero-tests", action="store_true")
    parser.add_argument("--root", type=Path, default=Path.cwd())
    parser.add_argument("--log-dir", type=Path, default=Path("build/platform-acceptance/x86sim-kmp-logs"))
    parser.add_argument("--receipt", type=Path, default=Path("build/platform-acceptance/darwinkit-x86sim-kmp-receipt.json"))
    args = parser.parse_args(argv)

    root = args.root.resolve()
    log_dir = args.log_dir if args.log_dir.is_absolute() else (root / args.log_dir)
    receipt_path = args.receipt if args.receipt.is_absolute() else (root / args.receipt)

    targets = [parse_target_spec(spec) for spec in args.target]
    results: list[dict] = []
    booted_here = False
    try:
        if not args.reuse_booted:
            boot_x86sim(args.x86sim, args.device, args.model, args.ios_build, args.fidelity, log_dir)
            booted_here = True
        for module, kexe, filt in targets:
            results.append(
                run_kexe_on_x86sim(
                    args.x86sim,
                    args.device,
                    module,
                    kexe,
                    filt,
                    timeout=args.timeout,
                    root=root,
                    log_dir=log_dir,
                    allow_zero_tests=args.allow_zero_tests,
                )
            )
    finally:
        if booted_here:
            stop_x86sim(args.x86sim, args.device)

    totals = {
        "targets": len(results),
        "targets_passed": sum(1 for r in results if r["ok"]),
        "executed": sum(r["executed"] for r in results),
        "passed": sum(r["passed"] for r in results),
        "failed": sum(r["failed"] for r in results),
        "skipped": sum(r["skipped"] for r in results),
    }
    overall_ok = bool(results) and all(r["ok"] for r in results)
    receipt = {
        "runner": "darwinkit-x86sim-kmp",
        "device": args.device,
        "model": args.model,
        "ios_build": args.ios_build,
        "overall_passed": overall_ok,
        "totals": totals,
        "results": results,
    }
    receipt_path.parent.mkdir(parents=True, exist_ok=True)
    receipt_path.write_text(json.dumps(receipt, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(totals, indent=2), flush=True)
    return 0 if overall_ok else 1


if __name__ == "__main__":
    raise SystemExit(main())
