#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Execute linked Kotlin/Native iosSimulatorArm64 test.kexe & application.kexe binaries on DarwinKit x86sim (Linux).

Supports three execution modes on an owned x86sim iOS Simulator device:
  1. --target <module>=<test.kexe>[::<filter>]
     Runs headless library tests via `x86sim --phone <dev> spawn`.
  2. --app <module>=<application.kexe>[::<filter>]
     Packages a real simulator `.app` bundle (Compose-valid Info.plist + ad-hoc
     `rcodesign sign`), installs it via `x86sim install`, launches it in the
     foreground via `x86sim launch --console`, captures `x86sim ps --json`
     RSS/PSS telemetry, writes Gradle-compatible JUnit XML under
     `<module>/build/test-results/iosSimulatorArm64ApplicationTest/`, and
     uninstalls cleanly.
  3. --privacy <scenario>=<module>=<test.kexe>
     Executes configured iOS privacy scenarios (`calendar-full`,
     `calendar-denied`, `calendar-undetermined`, `location-sequence`,
     `batch-resume`) using `x86sim privacy` + live same-PID `launch --console`
     handshake with `Documents/nativra-privacy-<nonce>-<step>.ack`.

Fails closed on missing binaries, signing/install/launch errors, test failures,
or zero executed tests.
"""
from __future__ import annotations

import argparse
from dataclasses import dataclass, field
import hashlib
import json
import os
from pathlib import Path
import plistlib
import re
import shutil
import subprocess
import sys
import tempfile
import uuid
import xml.etree.ElementTree as ET

DEFAULT_IOS_BUILD = "24B8117"
DEFAULT_DEVICE_MODEL = "iPhone 17 Pro"
DEFAULT_DEVICE_NAME = "nativra-kmp-sim"
APP_EXECUTABLE = "NativraLibraryTests"

_TC_LINE_RE = re.compile(r"##teamcity\[(\w+)\s+(.*)\]\s*$")
_TC_ATTR_RE = re.compile(r"(\w+)='((?:[^'|]|\|.)*)'")
_READY_RE = re.compile(r"NATIVRA_PRIVACY\s+.*phase=ready\s+step=(\d+)\b")

PRIVACY_USAGE_DESCRIPTIONS = {
    "NSCalendarsFullAccessUsageDescription": "Observe synthetic calendar full access in this disposable test app.",
    "NSCalendarsWriteOnlyAccessUsageDescription": "Observe synthetic calendar write access in this disposable test app.",
    "NSLocationWhenInUseUsageDescription": "Verify foreground location authorization without collecting coordinates.",
    "NSLocationAlwaysAndWhenInUseUsageDescription": "Verify background authorization without collecting coordinates.",
    "NSPhotoLibraryUsageDescription": "Observe Photos authorization without reading any photo assets.",
    "NSCameraUsageDescription": "Verify camera permission state in disposable test app.",
    "NSContactsUsageDescription": "Verify contacts permission state in disposable test app.",
    "NSMicrophoneUsageDescription": "Verify microphone permission state in disposable test app.",
}

# Privacy scenarios supported by x86sim v1.1.10 PRIVACY_SERVICES.
PRIVACY_SCENARIOS: dict[str, dict] = {
    "calendar-full": {
        "filter": "io.github.nativra.permissions.helper.IosCalendarConfiguredPrivacyTest.configuredEventKitStateMatchesBothPublicCalendarCapabilities",
        "services": ("calendar",),
        "steps": (
            ("calendar-full", (("grant", "calendar"),)),
        ),
    },
    "calendar-write": {
        "filter": "io.github.nativra.permissions.helper.IosCalendarConfiguredPrivacyTest.configuredEventKitStateMatchesBothPublicCalendarCapabilities",
        "services": ("calendar",),
        "steps": (
            ("calendar-write", (("grant", "calendar-add"),)),
        ),
    },
    "calendar-denied": {
        "filter": "io.github.nativra.permissions.helper.IosCalendarConfiguredPrivacyTest.configuredEventKitStateMatchesBothPublicCalendarCapabilities",
        "services": ("calendar",),
        "steps": (
            ("calendar-denied", (("revoke", "calendar"),)),
        ),
    },
    "calendar-undetermined": {
        "filter": "io.github.nativra.permissions.helper.IosCalendarConfiguredPrivacyTest.configuredEventKitStateMatchesBothPublicCalendarCapabilities",
        "services": ("calendar",),
        "steps": (
            ("calendar-undetermined", (("reset", "calendar"),)),
        ),
    },
    "location-sequence": {
        "filter": "io.github.nativra.permissions.IosBackgroundLocationPrivacySequenceTest.sameHelperObservesWhenInUseAlwaysAndRevocation",
        "services": ("location", "location-always"),
        "steps": (
            ("when-in-use", (("grant", "location"),)),
            ("always", (("grant", "location-always"),)),
            ("denied", (("revoke", "location"),)),
        ),
    },
    "batch-resume": {
        "filter": "io.github.nativra.permissions.IosConfiguredPrivacyFlowTest.configuredBatchCompletesAndResumeRefreshesRevocationInTheSameProcess",
        "services": ("calendar", "location", "location-always", "photos"),
        "steps": (
            ("granted", (("grant", "calendar"), ("grant", "photos"), ("grant", "location"))),
            ("denied", (("revoke", "location"),)),
        ),
    },
}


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


def parse_privacy_spec(spec: str) -> tuple[str, str, Path]:
    """Parse '<scenario>=<module>=<kexe_path>'."""
    parts = spec.split("=", 2)
    if len(parts) != 3:
        raise ValueError(f"Privacy spec must be '<scenario>=<module>=<kexe_path>', got {spec!r}")
    scenario, module, kexe = (p.strip() for p in parts)
    if scenario not in PRIVACY_SCENARIOS:
        raise ValueError(f"Unknown privacy scenario {scenario!r}; expected one of {sorted(PRIVACY_SCENARIOS)}")
    if not module or not kexe:
        raise ValueError(f"Invalid privacy spec {spec!r}")
    return scenario, module, Path(kexe)


def parse_env_pairs(entries: list[str] | None) -> dict[str, str]:
    parsed: dict[str, str] = {}
    for entry in entries or ():
        if "=" not in entry:
            raise ValueError(f"--env entry must be KEY=VALUE, got {entry!r}")
        key, value = entry.split("=", 1)
        key = key.strip()
        if not key:
            raise ValueError(f"Empty --env key in {entry!r}")
        parsed[key] = value
    return parsed


def _sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def _run_checked(cmd: list[str], *, timeout: int | None = None, env: dict[str, str] | None = None) -> subprocess.CompletedProcess:
    print(f"+ {' '.join(cmd)}", flush=True)
    return subprocess.run(cmd, timeout=timeout, env=env, check=True)


def find_rcodesign() -> str | None:
    for candidate in (
        os.environ.get("RCODESIGN_BIN"),
        shutil.which("rcodesign"),
        str(Path(os.environ.get("RUNNER_TEMP", "/tmp")) / "darwinkit-tools" / "bin" / "rcodesign"),
        "/usr/local/bin/rcodesign",
    ):
        if candidate and Path(candidate).is_file():
            return candidate
    return None


def build_simulator_app_bundle(
    binary: Path,
    dest_dir: Path,
    bundle_id: str,
    *,
    minimum_os: str = "15.0.0",
) -> Path:
    """Create a simulator .app bundle with Compose-valid Info.plist and ad-hoc signature."""
    app_dir = dest_dir / f"{APP_EXECUTABLE}.app"
    if app_dir.exists():
        shutil.rmtree(app_dir)
    app_dir.mkdir(parents=True)
    exe_dst = app_dir / APP_EXECUTABLE
    shutil.copy2(binary, exe_dst)
    exe_dst.chmod(0o755)
    info = {
        "CFBundleIdentifier": bundle_id,
        "CFBundleExecutable": APP_EXECUTABLE,
        "CFBundleName": "Nativra library tests",
        "CFBundlePackageType": "APPL",
        "CFBundleVersion": "1",
        "CFBundleShortVersionString": "0.1.0",
        "CFBundleSupportedPlatforms": ["iPhoneSimulator"],
        "LSRequiresIPhoneOS": True,
        "MinimumOSVersion": minimum_os,
        "UIDeviceFamily": [1, 2],
        "CADisableMinimumFrameDurationOnPhone": True,
        "UILaunchScreen": {},
        "UIApplicationSupportsIndirectInputEvents": True,
        "NSAppTransportSecurity": {"NSAllowsLocalNetworking": True},
        **PRIVACY_USAGE_DESCRIPTIONS,
    }
    with (app_dir / "Info.plist").open("wb") as fh:
        plistlib.dump(info, fh, fmt=plistlib.FMT_XML)
    rcodesign = find_rcodesign()
    if rcodesign:
        _run_checked([rcodesign, "sign", str(app_dir)], timeout=120)
    return app_dir


def capture_x86sim_ps(x86sim_bin: str, device: str) -> dict | None:
    """Capture simulator process RSS/PSS/CPU telemetry via `x86sim ps --json`."""
    proc = subprocess.run(
        [x86sim_bin, "--phone", device, "ps", "--json"],
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
        timeout=30,
        check=False,
    )
    if proc.returncode != 0 or not proc.stdout.strip():
        return None
    try:
        return json.loads(proc.stdout)
    except json.JSONDecodeError:
        return None


def boot_x86sim(x86sim_bin: str, device: str, model: str, ios_build: str, fidelity: str, log_dir: Path) -> None:
    log_dir.mkdir(parents=True, exist_ok=True)
    _run_checked([x86sim_bin, "device", "create", "--model", model, "--ios", ios_build, device], timeout=120)
    _run_checked([x86sim_bin, "--phone", device, "fidelity", fidelity], timeout=60)
    boot_log = log_dir / f"x86sim-boot-{device}.log"
    with boot_log.open("wb") as fh:
        print(f"+ {x86sim_bin} start {device} --wait 120 (logging to {boot_log})", flush=True)
        subprocess.run([x86sim_bin, "start", device, "--wait", "120"], stdout=fh, stderr=subprocess.STDOUT, timeout=300, check=True)
    _run_checked([x86sim_bin, "--phone", device, "wait", "home", "600"], timeout=620)
    # x86sim fidelity 1x enables reduced transparency / reduced motion by default;
    # disable both so standard UIKit/LiquidGlass rendering & shader tests observe
    # default iOS accessibility settings unless a test opts into reduced effects.
    _run_checked([x86sim_bin, "--phone", device, "ui", "reduce_transparency", "disabled"], timeout=60)
    _run_checked([x86sim_bin, "--phone", device, "ui", "reduce_motion", "disabled"], timeout=60)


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
    extra_env: dict[str, str] | None = None,
) -> dict:
    abs_kexe = kexe if kexe.is_absolute() else (root / kexe)
    if not abs_kexe.is_file():
        return {
            "mode": "spawn",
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
    ]
    for key, value in sorted((extra_env or {}).items()):
        cmd.extend(["--env", f"{key}={value}"])
    cmd.extend([
        str(abs_kexe),
        "--ktest_logger=TEAMCITY",
    ])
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
        "mode": "spawn",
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


def run_app_on_x86sim(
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
    extra_env: dict[str, str] | None = None,
) -> dict:
    """Install and execute a linked application.kexe in the foreground via x86sim launch --console."""
    abs_kexe = kexe if kexe.is_absolute() else (root / kexe)
    if not abs_kexe.is_file():
        return {
            "mode": "app",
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
            "error": f"Missing linked application binary: {abs_kexe}",
        }

    nonce = uuid.uuid4().hex[:12]
    bundle_id = f"io.github.nativra.verification.app.{_slugify(module).replace('-', '').replace('/', '')[:24]}.{nonce}"
    ps_before = capture_x86sim_ps(x86sim_bin, device)
    output = ""
    returncode = 1
    installed = False

    with tempfile.TemporaryDirectory(prefix="nativra-x86sim-app-") as tmp:
        app_dir = build_simulator_app_bundle(abs_kexe, Path(tmp), bundle_id)
        try:
            _run_checked([x86sim_bin, "--phone", device, "install", str(app_dir)], timeout=180)
            installed = True

            launch_env = os.environ.copy()
            for key, value in (extra_env or {}).items():
                launch_env[f"SIMCTL_CHILD_{key}"] = value

            cmd = [
                x86sim_bin, "--phone", device, "launch",
                "--console",
                "--console-secs", str(timeout),
                "--terminate-running-process",
                bundle_id,
                "--",
                "--ktest_logger=TEAMCITY",
            ]
            if ktest_filter:
                cmd.append(f"--ktest_gradle_filter={ktest_filter}")

            print(f"+ {' '.join(cmd)}", flush=True)
            proc = subprocess.run(
                cmd,
                cwd=str(root),
                env=launch_env,
                stdout=subprocess.PIPE,
                stderr=subprocess.STDOUT,
                text=True,
                timeout=timeout + 60,
                check=False,
            )
            output = proc.stdout or ""
            returncode = proc.returncode
        finally:
            if installed:
                subprocess.run(
                    [x86sim_bin, "--phone", device, "uninstall", bundle_id],
                    timeout=60,
                    check=False,
                    stdout=subprocess.DEVNULL,
                    stderr=subprocess.DEVNULL,
                )

    ps_after = capture_x86sim_ps(x86sim_bin, device)
    log_dir.mkdir(parents=True, exist_ok=True)
    suffix = f"-{_slugify(ktest_filter)[:40]}" if ktest_filter else ""
    log_path = log_dir / f"app-{_slugify(module)}{suffix}.log"
    log_path.write_text(output, encoding="utf-8")

    parsed = parse_teamcity_output(output, default_suite=module)
    junit_dir = root / module / "build" / "test-results" / "iosSimulatorArm64ApplicationTest"
    junit_files = write_junit_xmls(parsed, junit_dir, fallback_suite=module) if parsed.total > 0 else []

    worker_completed = "NATIVRA_UIKIT_COMPLETED" in output
    ok = (
        returncode == 0
        and parsed.failed == 0
        and (parsed.total > 0 or allow_zero_tests)
    )
    print(
        f"[x86sim-app] {module} (filter={ktest_filter or '*'}): exit={returncode} "
        f"total={parsed.total} passed={parsed.passed} failed={parsed.failed} "
        f"skipped={parsed.skipped} completed_marker={worker_completed} ok={ok}",
        flush=True,
    )
    if not ok:
        tail = "\n".join(output.splitlines()[-50:])
        print(f"--- tail of {log_path} ---\n{tail}\n--- end tail ---", flush=True)

    return {
        "mode": "app",
        "module": module,
        "bundle_id": bundle_id,
        "binary": str(kexe),
        "binary_sha256": _sha256_file(abs_kexe),
        "filter": ktest_filter,
        "exists": True,
        "exit_code": returncode,
        "worker_completed": worker_completed,
        "executed": parsed.total,
        "passed": parsed.passed,
        "failed": parsed.failed,
        "skipped": parsed.skipped,
        "ps_before": ps_before,
        "ps_after": ps_after,
        "junit_files": [str(p.relative_to(root)) for p in junit_files],
        "log": str(log_path.relative_to(root)) if log_path.is_relative_to(root) else str(log_path),
        "ok": ok,
    }


def _apply_privacy_commands(x86sim_bin: str, device: str, bundle_id: str, commands: tuple[tuple[str, str], ...]) -> None:
    for action, service in commands:
        _run_checked([x86sim_bin, "--phone", device, "privacy", action, service, bundle_id], timeout=60)


def run_privacy_scenario_on_x86sim(
    x86sim_bin: str,
    device: str,
    scenario: str,
    module: str,
    kexe: Path,
    *,
    timeout: int,
    root: Path,
    log_dir: Path,
) -> dict:
    """Run one configured iOS privacy scenario via x86sim privacy + live same-PID handshake."""
    abs_kexe = kexe if kexe.is_absolute() else (root / kexe)
    spec = PRIVACY_SCENARIOS[scenario]
    if not abs_kexe.is_file():
        return {
            "mode": "privacy",
            "scenario": scenario,
            "module": module,
            "binary": str(kexe),
            "exists": False,
            "exit_code": 127,
            "executed": 0,
            "passed": 0,
            "failed": 0,
            "skipped": 0,
            "observations": 0,
            "junit_files": [],
            "ok": False,
            "error": f"Missing linked privacy test binary: {abs_kexe}",
        }

    nonce = uuid.uuid4().hex
    bundle_id = f"io.github.nativra.verification.privacy.{scenario.replace('-', '')}.{nonce[:12]}"
    output_lines: list[str] = []
    returncode = 1
    installed = False

    with tempfile.TemporaryDirectory(prefix="nativra-x86sim-privacy-") as tmp:
        app_dir = build_simulator_app_bundle(abs_kexe, Path(tmp), bundle_id)
        try:
            _run_checked([x86sim_bin, "--phone", device, "install", str(app_dir)], timeout=180)
            installed = True
            container_proc = subprocess.run(
                [x86sim_bin, "--phone", device, "get_app_container", bundle_id, "data"],
                stdout=subprocess.PIPE,
                stderr=subprocess.PIPE,
                text=True,
                timeout=60,
                check=True,
            )
            data_container = Path(container_proc.stdout.strip().splitlines()[-1].strip())
            docs_dir = data_container / "Documents"
            docs_dir.mkdir(parents=True, exist_ok=True)

            # Reset touched services and apply step 0 before launch.
            for service in spec["services"]:
                _run_checked([x86sim_bin, "--phone", device, "privacy", "reset", service, bundle_id], timeout=60)
            _apply_privacy_commands(x86sim_bin, device, bundle_id, spec["steps"][0][1])

            launch_env = os.environ.copy()
            launch_env["SIMCTL_CHILD_NATIVRA_SIMCTL_PRIVACY_STATE"] = scenario
            launch_env["SIMCTL_CHILD_NATIVRA_PRIVACY_NONCE"] = nonce
            cmd = [
                x86sim_bin, "--phone", device, "launch",
                "--console",
                "--console-secs", str(timeout),
                "--terminate-running-process",
                bundle_id,
                "--",
                "--ktest_logger=TEAMCITY",
                f"--ktest_gradle_filter={spec['filter']}",
            ]
            print(f"+ {' '.join(cmd)}", flush=True)
            proc = subprocess.Popen(
                cmd,
                cwd=str(root),
                env=launch_env,
                stdout=subprocess.PIPE,
                stderr=subprocess.STDOUT,
                text=True,
                bufsize=1,
            )
            applied_steps = {0}
            assert proc.stdout is not None
            for line in proc.stdout:
                output_lines.append(line)
                ready = _READY_RE.search(line)
                if ready:
                    step_idx = int(ready.group(1))
                    if step_idx not in applied_steps and 0 < step_idx < len(spec["steps"]):
                        _apply_privacy_commands(x86sim_bin, device, bundle_id, spec["steps"][step_idx][1])
                        ack_tmp = docs_dir / f".nativra-privacy-{nonce}-{step_idx}.tmp"
                        ack_dst = docs_dir / f"nativra-privacy-{nonce}-{step_idx}.ack"
                        ack_tmp.write_text(f"{nonce}:{step_idx}", encoding="utf-8")
                        ack_tmp.replace(ack_dst)
                        applied_steps.add(step_idx)
            returncode = proc.wait(timeout=timeout + 30)
        finally:
            if installed:
                for service in spec["services"]:
                    subprocess.run(
                        [x86sim_bin, "--phone", device, "privacy", "reset", service, bundle_id],
                        timeout=30,
                        check=False,
                        stdout=subprocess.DEVNULL,
                        stderr=subprocess.DEVNULL,
                    )
                subprocess.run(
                    [x86sim_bin, "--phone", device, "uninstall", bundle_id],
                    timeout=60,
                    check=False,
                    stdout=subprocess.DEVNULL,
                    stderr=subprocess.DEVNULL,
                )

    output = "".join(output_lines)
    log_dir.mkdir(parents=True, exist_ok=True)
    log_path = log_dir / f"privacy-{scenario}.log"
    log_path.write_text(output, encoding="utf-8")

    parsed = parse_teamcity_output(output, default_suite=f"{module}.{scenario}")
    observations = sum(1 for line in output.splitlines() if "NATIVRA_PRIVACY" in line and "phase=observed" in line and f"nonce={nonce}" in line)
    junit_dir = root / module / "build" / "test-results" / f"iosSimulatorArm64Privacy-{scenario}"
    junit_files = write_junit_xmls(parsed, junit_dir, fallback_suite=f"{module}.{scenario}") if parsed.total > 0 else []

    expected_obs = len(spec["steps"])
    ok = (
        returncode == 0
        and parsed.failed == 0
        and parsed.total == 1
        and observations == expected_obs
    )
    print(
        f"[x86sim-privacy] {scenario}: exit={returncode} total={parsed.total} "
        f"passed={parsed.passed} failed={parsed.failed} observations={observations}/{expected_obs} ok={ok}",
        flush=True,
    )
    if not ok:
        tail = "\n".join(output.splitlines()[-40:])
        print(f"--- tail of {log_path} ---\n{tail}\n--- end tail ---", flush=True)

    return {
        "mode": "privacy",
        "scenario": scenario,
        "module": module,
        "bundle_id": bundle_id,
        "binary": str(kexe),
        "binary_sha256": _sha256_file(abs_kexe),
        "exists": True,
        "exit_code": returncode,
        "executed": parsed.total,
        "passed": parsed.passed,
        "failed": parsed.failed,
        "skipped": parsed.skipped,
        "observations": observations,
        "expected_observations": expected_obs,
        "junit_files": [str(p.relative_to(root)) for p in junit_files],
        "log": str(log_path.relative_to(root)) if log_path.is_relative_to(root) else str(log_path),
        "ok": ok,
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--target", action="append", default=[],
                        help="Spawn target spec '<module_dir>=<test.kexe>[::<filter>]' (repeatable)")
    parser.add_argument("--app", action="append", default=[],
                        help="Foreground UIKit app spec '<module_dir>=<application.kexe>[::<filter>]' (repeatable)")
    parser.add_argument("--privacy", action="append", default=[],
                        help="Configured privacy spec '<scenario>=<module_dir>=<test.kexe>' (repeatable)")
    parser.add_argument("--env", action="append", default=[],
                        help="Extra KEY=VALUE passed to spawned/launched test processes (repeatable)")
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

    if not (args.target or args.app or args.privacy):
        parser.error("At least one --target, --app, or --privacy specification is required")

    root = args.root.resolve()
    log_dir = args.log_dir if args.log_dir.is_absolute() else (root / args.log_dir)
    receipt_path = args.receipt if args.receipt.is_absolute() else (root / args.receipt)

    targets = [parse_target_spec(spec) for spec in args.target]
    apps = [parse_target_spec(spec) for spec in args.app]
    privacies = [parse_privacy_spec(spec) for spec in args.privacy]
    extra_env = parse_env_pairs(args.env)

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
                    extra_env=extra_env,
                )
            )
        for module, kexe, filt in apps:
            results.append(
                run_app_on_x86sim(
                    args.x86sim,
                    args.device,
                    module,
                    kexe,
                    filt,
                    timeout=args.timeout,
                    root=root,
                    log_dir=log_dir,
                    allow_zero_tests=args.allow_zero_tests,
                    extra_env=extra_env,
                )
            )
        for scenario, module, kexe in privacies:
            results.append(
                run_privacy_scenario_on_x86sim(
                    args.x86sim,
                    args.device,
                    scenario,
                    module,
                    kexe,
                    timeout=args.timeout,
                    root=root,
                    log_dir=log_dir,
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
