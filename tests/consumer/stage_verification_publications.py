#!/usr/bin/env python3
"""Prepare exact native license materials BEFORE Gradle snapshots publication notices.

BUILD-006 called staging without collecting build/native-notices. The publication
failure is intentional: omitting native dependencies or disabling that gate is not
an acceptable repair. This entry point uses the existing locked/offline metadata
and checksum-verified collector with the reviewed source catalog, then runs the
unchanged disposable staging task. Run inside vps-build/on a verification runner.
"""
import argparse
import json
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory

from collect_native_licenses import collect
from verify_artifacts import InvalidArtifact

MODULES = ("nativecmpkit-file-picker", "nativecmpkit-share")


def prepare(root: Path, cache_roots: list[Path]) -> dict:
    destination = root / "build/native-notices"
    if destination.exists() or destination.is_symlink():
        raise InvalidArtifact("Use a clean notice output; never reuse or overwrite stale collections")
    destination.parent.mkdir(parents=True, exist_ok=True)
    reports = {}
    with TemporaryDirectory(prefix="native-notices-preflight-", dir=destination.parent) as temporary:
        temporary = Path(temporary)
        staged = temporary / "notices"
        staged.mkdir()
        for module in MODULES:
            metadata = temporary / (module + ".json")
            subprocess.run([sys.executable, "-B", str(root / "scripts/native/artifacts.py"), "metadata",
                            "--root", str(root), "--module", module, "--output", str(metadata)], check=True)
            report = collect(metadata, cache_roots, staged / module,
                             vcs_supplements=root / "licenses/native-dependency-supplements", source_root=root)
            reports[module] = report
            if report.get("complete_material_collection") is not True or report.get("gaps") != []:
                # Failed collection must remain a failure, not an installed publication input.
                (root / "build" / (module + "-notice-failure.json")).write_text(json.dumps(report, indent=2) + "\n")
                raise InvalidArtifact(f"{module}: incomplete exact native license materials; staging refused")
        staged.rename(destination)  # Install the two complete collections together, before Gradle starts.
    return reports


def stage(root: Path, cache_roots: list[Path], targets: str, prepare_only: bool = False) -> int:
    if targets not in ("desktop", "all"):
        raise ValueError("Select desktop or all verification targets")
    reports = prepare(root, cache_roots)
    print(json.dumps({module: {"packages": len(report["packages"]), "gaps": len(report["gaps"])}
                      for module, report in reports.items()}), flush=True)
    if prepare_only:
        return 0
    return subprocess.run([str(root / "gradlew"), "--no-daemon", "--max-workers=2",
                           "stageVerificationPublications", "-PnativecmpkitVerification=true",
                           "-PnativecmpkitVerificationTargets=" + targets], cwd=root).returncode


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source-root", type=Path, default=Path(__file__).resolve().parents[2])
    parser.add_argument("--registry-cache", action="append", type=Path, required=True)
    parser.add_argument("--targets", choices=("desktop", "all"), default="desktop")
    parser.add_argument("--prepare-only", action="store_true")
    args = parser.parse_args()
    try:
        return stage(args.source_root.resolve(), args.registry_cache, args.targets, args.prepare_only)
    except (InvalidArtifact, OSError, subprocess.CalledProcessError) as error:
        print(f"Native notice preflight refused staging: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
