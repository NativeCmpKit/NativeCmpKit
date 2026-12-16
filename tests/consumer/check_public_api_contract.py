#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Check selected JVM/JNI/Swift API anchors from locally built artifacts."""
import argparse
from pathlib import Path
import re
import subprocess
import tomllib
import zipfile

from jvm_abi import inspect_jar_classes

ROOT = Path(__file__).resolve().parents[2]
# Kotlin packages and JNI exports remain under the public API namespace even
# when Maven coordinates publish under the io.github.nativecmpkit group.
PUBLIC_NAMESPACE = "io.github.apdelrahman1911.nativecmpkit"
PUBLIC_CLASSES = {
    "core": f"{PUBLIC_NAMESPACE}.core.ExperimentalNativeCmpKitApi",
    "io": f"{PUBLIC_NAMESPACE}.io.KmpFile",
    "file-picker": f"{PUBLIC_NAMESPACE}.picker.FilePickerLauncher",
    "share": f"{PUBLIC_NAMESPACE}.share.ShareLauncher",
}
PUBLIC_METHODS = {
    "io": ("getFile", "()Ljava/io/File;"),
    "file-picker": ("launch", "()V"),
    "share": ("launch", f"(L{PUBLIC_NAMESPACE.replace('.', '/')}/share/ShareContent;)V"),
}
JNI_BRIDGES = {
    "file-picker": ("picker_platform_NativeFilePickerBridge_", {
        "init", "abiVersion", "createFileDialog", "createDirectoryDialog",
        "createSaveDialog", "showFileDialog", "showDirectoryDialog",
        "showSaveDialog", "destroyDialog",
    }),
    "share": ("share_platform_NativeShareBridge_", {
        "init", "abiVersion", "isNativeShareSupported", "beginShareSheet",
        "takeShareResult", "cancelShare", "activeRequestCount",
        "liveUiOperationCount", "showShareSheet",
    }),
}
# Keep the independent consumer on the declared baseline, even when the
# producer upgrades. Raising a supported floor requires a reviewed change.
BASELINE = {"android-minSdk": "23", "android-compileSdk": "37", "java": "17",
            "kotlin": "2.4.20", "compose": "1.12.0"}


def require_compatibility_baseline(versions, consumer_build):
    for key in ("android-minSdk", "java"):
        if versions.get(key) != BASELINE[key]:
            raise ValueError(f"producer {key} drifted from {BASELINE[key]}")
    for key in ("android-compileSdk", "kotlin", "compose"):
        value = versions.get(key, "")
        if not re.fullmatch(r"\d+(?:\.\d+)*", value):
            raise ValueError(f"invalid producer {key} release version: {value!r}")
        if tuple(map(int, value.split("."))) < tuple(map(int, BASELINE[key].split("."))):
            raise ValueError(f"producer {key} is below {BASELINE[key]}")

    settings = (
        ("minimum Android SDK", r"minSdk\s*=\s*(\d+)", BASELINE["android-minSdk"]),
        ("Android compile SDK", r"compileSdk\s*=\s*(\d+)", BASELINE["android-compileSdk"]),
        ("Java toolchain", r"jvmToolchain\((\d+)\)", BASELINE["java"]),
        ("Kotlin", r'kotlin\("multiplatform"\)\s+version\s+"([^"]+)"', BASELINE["kotlin"]),
        ("Compose", r'id\("org\.jetbrains\.compose"\)\s+version\s+"([^"]+)"', BASELINE["compose"]),
        ("Compose compiler", r'id\("org\.jetbrains\.kotlin\.plugin\.compose"\)\s+version\s+"([^"]+)"', BASELINE["kotlin"]),
    )
    for label, pattern, expected in settings:
        if re.findall(r"^\s*" + pattern + r"\s*$", consumer_build, re.MULTILINE) != [expected]:
            raise ValueError(f"independent consumer must use {label} {expected}")


def require_public_classes(artifact, classes):
    anchor = PUBLIC_CLASSES[artifact]
    if anchor not in classes:
        raise ValueError(f"{artifact}: missing public class {anchor}")
    invalid = sorted(name for name in classes if not name.startswith(PUBLIC_NAMESPACE + "."))
    if invalid:
        raise ValueError(f"{artifact}: public classes outside {PUBLIC_NAMESPACE}: {', '.join(invalid)}")
    if artifact in PUBLIC_METHODS:
        method, descriptor = PUBLIC_METHODS[artifact]
        if not any(
            member["declaration"].startswith("public ")
            and " static " not in member["declaration"]
            and re.search(rf"\s{method}\(", member["declaration"])
            and member["descriptor"] == descriptor
            for member in classes[anchor]["members"]
        ):
            raise ValueError(f"{artifact}: missing public JVM signature {anchor}.{method}{descriptor}")


def require_jni_exports(artifact, symbols):
    bridge, methods = JNI_BRIDGES[artifact]
    prefix = "Java_" + PUBLIC_NAMESPACE.replace(".", "_") + "_" + bridge
    expected = {prefix + method for method in methods}
    missing = expected - symbols
    foreign = {symbol for symbol in symbols if not symbol.startswith(prefix)}
    if missing or foreign:
        raise ValueError(f"{artifact}: missing JNI exports {sorted(missing)}, foreign JNI exports {sorted(foreign)}")


def parse_jni_exports(export_table):
    """Read defined external nm or dumpbin export lines. Normalize Mach-O's leading underscore."""
    symbols = set()
    for line in export_table.splitlines():
        fields = line.split()
        if len(fields) < 2 or fields[-2] in {"U", "u", "w", "v"}:
            continue
        symbol = fields[-1].removeprefix("_")
        if re.fullmatch(r"Java_\w+", symbol):
            symbols.add(symbol)
    return symbols


def require_swift_header(header):
    interface = re.search(
        r'__attribute__\(\(swift_name\("Main_iosKt"\)\)\)\s*'
        r'@interface\s+NativeCmpKitMain_iosKt\s*:[^\n]+\n(.*?)@end',
        header, re.DOTALL,
    )
    if not interface or not re.search(
        r'\+\s*\(\s*UIViewController\s*\*\s*(?:_Nonnull\s*)?\)\s*'
        r'(?i:MainViewController)\s*__attribute__\(\(swift_name\("MainViewController\(\)"\)\)\)\s*;',
        interface.group(1),
    ):
        raise ValueError("NativeCmpKit.h changed the Swift Main_iosKt.MainViewController() API")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for artifact in PUBLIC_CLASSES:
        parser.add_argument(f"--{artifact}-jar", type=Path, required=True)
    for artifact in JNI_BRIDGES:
        parser.add_argument(f"--{artifact}-exports", type=Path, required=True)
    parser.add_argument("--framework-header", type=Path, required=True)
    args = parser.parse_args()
    try:
        versions = tomllib.loads((ROOT / "gradle/libs.versions.toml").read_text(encoding="utf-8"))["versions"]
        require_compatibility_baseline(versions, Path(__file__).with_name("build.gradle.kts").read_text(encoding="utf-8"))
        for artifact in PUBLIC_CLASSES:
            jar = getattr(args, artifact.replace("-", "_") + "_jar")
            _, classes = inspect_jar_classes(
                jar, lambda name: not name.startswith("META-INF/") and name != "module-info.class"
            )
            require_public_classes(artifact, classes)
        for artifact in JNI_BRIDGES:
            exports = getattr(args, artifact.replace("-", "_") + "_exports").read_text(encoding="utf-8")
            require_jni_exports(artifact, parse_jni_exports(exports))
        if args.framework_header.name != "NativeCmpKit.h":
            raise ValueError("expected a generated NativeCmpKit.h")
        require_swift_header(args.framework_header.read_text(encoding="utf-8"))
    except (ValueError, OSError, zipfile.BadZipFile, subprocess.SubprocessError) as error:
        parser.exit(1, f"{error}\n")
    print("Compatibility baseline, four JVM API anchors, both JNI bridges and the Swift entry point verified")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
