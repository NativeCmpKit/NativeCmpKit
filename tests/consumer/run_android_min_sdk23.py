#!/usr/bin/env python3
"""Build an isolated all-23-root candidate APK and inspect its actual minimum SDK.

Run inside the host build gate. This is packaged build evidence, not API23 device execution.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess

FIXTURE = Path(__file__).with_name("android-min-sdk23")
INPUTS = ("settings.gradle.kts", "build.gradle.kts", "gradle.properties", "src/main/AndroidManifest.xml",
          "src/main/java/nativecmpkit/consumer/minsdk/PublicApiBindings.java")


def require_min_sdk23(badging: str) -> None:
    if re.findall(r"^sdkVersion:'([^']+)'$", badging, re.MULTILINE) != ["23"]:
        raise ValueError("The built APK must declare exactly minSdk 23")


def build(*, repository: Path, version: str, scratch: Path, gradlew: Path, aapt: Path) -> dict:
    if not repository.is_absolute() or not repository.is_dir():
        raise ValueError("An existing absolute candidate repository is required")
    if not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+(?:-[A-Za-z0-9]+(?:[.-][A-Za-z0-9]+)*)?", version):
        raise ValueError("An exact candidate version is required")
    if not scratch.is_absolute() or scratch.exists() or scratch.is_symlink():
        raise ValueError("Use a new absolute isolated scratch directory")
    if not gradlew.is_absolute() or not gradlew.is_file() or not aapt.is_absolute() or not aapt.is_file():
        raise ValueError("Explicit absolute Gradle wrapper and Android aapt paths are required")
    scratch.mkdir(parents=True)
    for name in INPUTS:
        target = scratch / name
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(FIXTURE / name, target)
    command = [str(gradlew), "--no-daemon", "--no-build-cache", "--max-workers=2", "-p", str(scratch),
               "assembleDebug", f"-PnativecmpkitRepository={repository}", f"-PnativecmpkitVersion={version}"]
    subprocess.run(command, check=True)
    apk = scratch / "build/outputs/apk/debug/nativecmpkit-min-sdk23-consumer-debug.apk"
    if not apk.is_file():
        raise ValueError("The isolated build did not produce the expected APK")
    badging = subprocess.check_output([str(aapt), "dump", "badging", str(apk)], text=True)
    require_min_sdk23(badging)
    report = {"scope": "isolated candidate APK build; zero device tests", "min_sdk": 23,
              "candidate_roots": 23, "version": version, "apk_sha256": hashlib.sha256(apk.read_bytes()).hexdigest(),
              "command": command}
    (scratch / "min-sdk23-report.json").write_text(json.dumps(report, indent=2) + "\n")
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("repository", "scratch", "gradlew", "aapt"):
        parser.add_argument("--" + name, type=Path, required=True)
    parser.add_argument("--version", required=True)
    print(json.dumps(build(**vars(parser.parse_args()))))


if __name__ == "__main__":
    main()
