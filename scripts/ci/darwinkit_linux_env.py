#!/usr/bin/env python3
"""Provision ios-linux/darwinkit v1.1.5 environments on ubuntu-24.04 runners.

Provides four deterministic modes so every macOS/iOS workflow in NativeCmpKit
runs on ubuntu-24.04 Linux without violating GitHub Actions allowlists:
  - prepare-macos-jni: zero-secret MacOSX.sdk (apple-clt) + clang-18/lld-18/rcodesign
  - prepare-ios-kmp:   Xcode SDK + Kotlin 2.4.20 Linux-Apple cinterop/linker overlay
  - prepare-x86sim:    darwinkit AppImage + Vulkan Lavapipe + iOS simulator runtime
  - sign-ipa:          Linux IPA signing via rcodesign + embedded.mobileprovision
"""
from __future__ import annotations

import argparse
import base64
import hashlib
import os
from pathlib import Path
import plistlib
import shutil
import subprocess
import sys
import tempfile
import zipfile

PINNED_DARWINKIT_VERSION = "v1.1.5"
PINNED_DARWINKIT_SHA = "cfa7e602f811fa6ac20380a2e46a3b4559918b57"
PINNED_APPIMAGE_NAME = "darwinkit-1.1.5-x86_64.AppImage"
PINNED_APPIMAGE_URL = (
    f"https://github.com/ios-linux/darwinkit/releases/download/"
    f"{PINNED_DARWINKIT_VERSION}/{PINNED_APPIMAGE_NAME}"
)
PINNED_APPIMAGE_SHA256 = "92525b4e834e313207a1c8956f26417f2b78f45f18d309373e4edcb4624158d4"
PINNED_IOS_BUILD = "24B8117"
PINNED_KOTLIN_VERSION = "2.4.20"


def _run(cmd: list[str], *, env: dict[str, str] | None = None, cwd: Path | None = None) -> None:
    subprocess.run(cmd, env=env, cwd=str(cwd) if cwd else None, check=True)


def _append_github_file(env_var: str, lines: list[str]) -> None:
    target = os.environ.get(env_var)
    if not target:
        return
    with Path(target).open("a", encoding="utf-8") as fh:
        for line in lines:
            fh.write(f"{line}\n")


def _sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def check_required_secrets(names: list[str], mode: str) -> None:
    missing = [name for name in names if not os.environ.get(name, "").strip()]
    if missing:
        msg = (
            f"Missing required Apple input secrets for darwinkit Linux {mode}: "
            f"{', '.join(missing)}. Configure them per ios-linux/darwinkit README."
        )
        print(f"::error::{msg}", file=sys.stderr)
        raise SystemExit(1)


def extract_appimage(dest_dir: Path) -> Path:
    bin_dir = dest_dir / "bin"
    bin_dir.mkdir(parents=True, exist_ok=True)
    appimage = dest_dir / PINNED_APPIMAGE_NAME
    if not appimage.is_file():
        _run(["curl", "-fsSL", "--retry", "3", PINNED_APPIMAGE_URL, "-o", str(appimage)])
    actual = _sha256_file(appimage)
    if actual != PINNED_APPIMAGE_SHA256:
        raise RuntimeError(
            f"AppImage SHA-256 mismatch: expected {PINNED_APPIMAGE_SHA256}, got {actual}"
        )
    appimage.chmod(0o755)
    squash = dest_dir / "squashfs-root"
    if not squash.is_dir():
        _run([str(appimage), "--appimage-extract"], cwd=dest_dir)
    for tool in ("x86sim", "xtool"):
        src = squash / "usr" / "bin" / tool
        dst = bin_dir / tool
        if src.exists():
            if dst.exists() or dst.is_symlink():
                dst.unlink()
            dst.symlink_to(src)
    _append_github_file("GITHUB_PATH", [str(bin_dir)])
    return bin_dir


def extract_mobileprovision_plist(profile_bytes: bytes) -> dict:
    """Extract the embedded XML plist from a DER-encoded CMS .mobileprovision."""
    start = profile_bytes.find(b"<?xml")
    end = profile_bytes.find(b"</plist>")
    if start == -1 or end == -1 or end <= start:
        raise ValueError("Invalid .mobileprovision: embedded XML plist not found")
    return plistlib.loads(profile_bytes[start : end + len(b"</plist>")])


def cmd_prepare_ios_kmp(args: argparse.Namespace) -> int:
    check_required_secrets(["XCODE_SDK_TAR_ZST_URL"], f"ios-kmp ({args.target})")
    darwinkit_root = args.darwinkit_root.resolve()
    kmp_dir = darwinkit_root / "integrations" / "kotlin-linux-apple"
    if not (kmp_dir / f"kotlin-{PINNED_KOTLIN_VERSION}.patch").is_file():
        raise FileNotFoundError(f"Missing Kotlin {PINNED_KOTLIN_VERSION} patch in {kmp_dir}")

    runner_temp = Path(os.environ.get("RUNNER_TEMP", tempfile.gettempdir()))
    extract_appimage(runner_temp / "darwinkit")

    sdk_root_base = Path("/mnt/x86sim/xcode-sdk")
    _run(["sudo", "install", "-d", "-o", str(os.getuid()), "-g", str(os.getgid()), "/mnt/x86sim"])
    _run(["sudo", "apt-get", "-o", "Acquire::Retries=3", "update", "-qq"])
    _run(["sudo", "apt-get", "-o", "DPkg::Lock::Timeout=60", "install", "-y", "--no-install-recommends", "zstd"])
    if not sdk_root_base.is_dir() or not any(sdk_root_base.iterdir()):
        sdk_root_base.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory(prefix="sdk-stage.", dir="/mnt/x86sim") as stage:
            tar_zst = Path(stage) / "xcode-sdk.tar.zst"
            _run(["curl", "-fsSL", "--retry", "2", os.environ["XCODE_SDK_TAR_ZST_URL"], "-o", str(tar_zst)])
            _run(["tar", "--use-compress-program=unzstd", "-xf", str(tar_zst), "-C", str(sdk_root_base)])

    sdk_name = "iPhoneOS.sdk" if args.target == "ios_arm64" else "iPhoneSimulator.sdk"
    matches = list(sdk_root_base.rglob(sdk_name))
    if not matches:
        raise FileNotFoundError(f"Could not locate {sdk_name} under {sdk_root_base}")
    sdkroot = matches[0].resolve()

    work_dir = (runner_temp / f"xtool-kmp-{args.target}").resolve()
    work_dir.mkdir(parents=True, exist_ok=True)
    env = os.environ.copy()
    env.update({
        "KOTLIN_VERSION": PINNED_KOTLIN_VERSION,
        "XTOOL_WORK": str(work_dir),
        "XTOOL_KONAN_TARGET": args.target,
        "SDKROOT": str(sdkroot),
        "IOS_MIN": args.ios_min,
    })
    _run(["bash", str(kmp_dir / "scripts" / "build-fast.sh")], env=env, cwd=kmp_dir)
    _run(["bash", str(kmp_dir / "scripts" / "prepare.sh")], env=env, cwd=kmp_dir)
    native_tool = (kmp_dir / "scripts" / "native-tool").resolve()
    _append_github_file(
        "GITHUB_ENV",
        [
            f"KOTLIN_VERSION={PINNED_KOTLIN_VERSION}",
            f"XTOOL_WORK={work_dir}",
            f"XTOOL_KONAN_TARGET={args.target}",
            f"SDKROOT={sdkroot}",
            f"IOS_MIN={args.ios_min}",
            f"XTOOL_NATIVE_TOOL={native_tool}",
        ],
    )
    print(f"Prepared darwinkit Kotlin {PINNED_KOTLIN_VERSION} Linux-Apple KMP for {args.target} (SDKROOT={sdkroot})")
    return 0


def cmd_prepare_x86sim(args: argparse.Namespace) -> int:
    check_required_secrets(["XCODE_SDK_TAR_ZST_URL", "XCODE_SYSTEM_RESOURCES_PKG_URL"], "x86sim")
    runner_temp = Path(os.environ.get("RUNNER_TEMP", tempfile.gettempdir()))
    bin_dir = extract_appimage(runner_temp / "darwinkit")
    x86sim = str(bin_dir / "x86sim")

    _run(["sudo", "install", "-d", "-o", str(os.getuid()), "-g", str(os.getgid()), "/mnt/x86sim"])
    ubuntu_apt = [
        "-o", "Dir::Etc::sourcelist=/etc/apt/sources.list.d/ubuntu.sources",
        "-o", "Dir::Etc::sourceparts=-",
    ]
    _run(["sudo", "apt-get", *ubuntu_apt, "update", "-qq"])
    _run(["sudo", "apt-get", *ubuntu_apt, "install", "-y", "--no-install-recommends", "mesa-vulkan-drivers", "zstd"])
    userns = Path("/proc/sys/kernel/apparmor_restrict_unprivileged_userns")
    if userns.is_file() and userns.read_text(encoding="utf-8").strip() == "1":
        _run(["sudo", "sysctl", "-w", "kernel.apparmor_restrict_unprivileged_userns=0"])
        _append_github_file("GITHUB_ENV", ["X86SIM_RESTORE_USERNS=1"])

    env = os.environ.copy()
    env.setdefault("X86SIM_DATA", "/mnt/x86sim/data")
    env.setdefault("X86SIM_CACHE", "/mnt/x86sim/cache")
    env.setdefault("X86SIM_APPLESIM", "/mnt/x86sim/data/applesim")
    with tempfile.TemporaryDirectory(prefix="apple-stage.", dir="/mnt/x86sim") as stage:
        sys_pkg = Path(stage) / "XcodeSystemResources.pkg"
        _run(["curl", "-fsSL", "--retry", "2", os.environ["XCODE_SYSTEM_RESOURCES_PKG_URL"], "-o", str(sys_pkg)])
        _run([x86sim, "ctl", "xip", "applesim", str(sys_pkg), "--out", env["X86SIM_APPLESIM"]], env=env)
        _run([x86sim, "runtime", "fetch", PINNED_IOS_BUILD], env=env)
        sdk_tar = Path(stage) / "xcode-sdk.tar.zst"
        _run(["curl", "-fsSL", "--retry", "2", os.environ["XCODE_SDK_TAR_ZST_URL"], "-o", str(sdk_tar)])
        sdk_out = Path("/mnt/x86sim/xcode-sdk")
        sdk_out.mkdir(parents=True, exist_ok=True)
        _run(["tar", "--use-compress-program=unzstd", "-xf", str(sdk_tar), "-C", str(sdk_out)])

    _append_github_file(
        "GITHUB_ENV",
        [
            f"X86SIM_DATA={env['X86SIM_DATA']}",
            f"X86SIM_CACHE={env['X86SIM_CACHE']}",
            f"X86SIM_APPLESIM={env['X86SIM_APPLESIM']}",
            "X86SIM_NO_AUTO_AOT=1",
            "X86SIM_APP_AOT=0",
            "A64_BOOTWATCH=0",
            "A64_DROP=com.apple.PosterBoard",
        ],
    )
    return 0


def cmd_sign_ipa(args: argparse.Namespace) -> int:
    app_dir = args.app.resolve()
    if not app_dir.is_dir() or app_dir.suffix != ".app":
        raise ValueError(f"Expected .app bundle directory, got {app_dir}")
    check_required_secrets(
        ["IOS_SIGNING_CERT_P12_BASE64", "IOS_SIGNING_CERT_PASSWORD", "IOS_PROVISIONING_PROFILE_BASE64"],
        "sign-ipa",
    )
    rcodesign = shutil.which("rcodesign")
    if not rcodesign:
        raise FileNotFoundError("rcodesign binary not found on PATH; run darwinkit setup-toolchain first")

    profile_bytes = base64.b64decode("".join(os.environ["IOS_PROVISIONING_PROFILE_BASE64"].split()), validate=True)
    p12_bytes = base64.b64decode("".join(os.environ["IOS_SIGNING_CERT_P12_BASE64"].split()), validate=True)
    pl = extract_mobileprovision_plist(profile_bytes)
    team = pl["TeamIdentifier"][0]
    bundle_id = args.bundle_id.strip()
    expected_app_id = f"{team}.{bundle_id}"
    entitlements = dict(pl["Entitlements"])
    if entitlements.get("application-identifier") != expected_app_id:
        raise ValueError(f"AppID mismatch: {entitlements.get('application-identifier')} != {expected_app_id}")
    if entitlements.get("get-task-allow") is not True:
        raise ValueError("Provisioning profile must grant get-task-allow=true")

    with tempfile.TemporaryDirectory(prefix="nck-rcodesign-") as tmp:
        work = Path(tmp)
        p12_path = work / "dev.p12"
        ent_path = work / "entitlements.plist"
        p12_path.write_bytes(p12_bytes)
        p12_path.chmod(0o600)
        ent_path.write_bytes(plistlib.dumps(entitlements, fmt=plistlib.FMT_XML))
        (app_dir / "embedded.mobileprovision").write_bytes(profile_bytes)

        _run([
            rcodesign, "sign",
            "--p12-file", str(p12_path),
            "--p12-password", os.environ["IOS_SIGNING_CERT_PASSWORD"],
            "--entitlements-xml-path", str(ent_path),
            str(app_dir),
        ])

    out_ipa = args.output.resolve()
    out_ipa.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(out_ipa, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        for file_path in sorted(app_dir.rglob("*")):
            arcname = Path("Payload") / app_dir.name / file_path.relative_to(app_dir)
            if file_path.is_file():
                zf.write(file_path, arcname.as_posix())
    print(f"Signed and exported Linux-built IPA via rcodesign: {out_ipa}")
    return 0


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)

    p_kmp = sub.add_parser("prepare-ios-kmp")
    p_kmp.add_argument("--darwinkit-root", type=Path, required=True)
    p_kmp.add_argument("--target", required=True, choices=["ios_arm64", "ios_simulator_arm64"])
    p_kmp.add_argument("--ios-min", default="15.0")
    p_kmp.set_defaults(func=cmd_prepare_ios_kmp)

    p_sim = sub.add_parser("prepare-x86sim")
    p_sim.add_argument("--darwinkit-root", type=Path, required=True)
    p_sim.set_defaults(func=cmd_prepare_x86sim)

    p_ipa = sub.add_parser("sign-ipa")
    p_ipa.add_argument("--app", type=Path, required=True)
    p_ipa.add_argument("--bundle-id", required=True)
    p_ipa.add_argument("--output", type=Path, required=True)
    p_ipa.set_defaults(func=cmd_sign_ipa)

    args = parser.parse_args(argv)
    return args.func(args)


if __name__ == "__main__":
    raise SystemExit(main())
