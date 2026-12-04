#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Run one platform acceptance lane from an Actions checkout."""
import argparse
import json
import os
from pathlib import Path
import shlex
import shutil
import subprocess
import sys
import tempfile
import tomllib
import zipfile

from check_module_test_inventory import CONTRACT
from runtime_context import simulator

ROOT = Path(__file__).resolve().parents[2]
OUTPUT = Path("build/platform-acceptance")
ANDROID_RESULTS = Path("build/outputs/androidTest-results/connected/androidMain")
DESKTOP_LANES = ("macos-desktop-and-appkit", "windows-webview-and-desktop")
IOS_LANES = ("macos-ios26-libraries", "macos-ios26-uikit-apps", "macos-ios26-focused", "macos15-pre26-ios")
ANDROID_LANE = "android-emulator-acceptance"
BUILD_LANE = "build006-api-and-inventory"
IOS_LIBRARIES = (
    "io", "file-picker-coil", "cupertino-icons",
    "permissions/core", "permissions/location", "permissions/background-location",
    "permissions/bluetooth", "permissions/camera", "permissions/contacts",
    "permissions/calendar", "permissions/gallery", "permissions/microphone",
    "permissions/notifications", "permissions/wifi",
)


def select_template(family):
    def simctl_list(kind):
        return json.loads(subprocess.check_output(["xcrun", "simctl", "list", kind, "-j"], timeout=120))

    runtimes = simctl_list("runtimes")
    runtimes["runtimes"] = [
        item for item in runtimes["runtimes"]
        if item["name"].startswith("iOS ") and (
            int(item["version"].split(".")[0]) < 26 if family == "pre26"
            else item["version"].split(".")[:2] == ["26", "5"]
        )
    ]
    selected = simulator(simctl_list("devices"), runtimes, kind="iphone")
    print(selected["device_type"], selected["runtime_identifier"])


def execute(*command, cwd=ROOT, env=None):
    print(f"+ {shlex.join(map(str, command))}", flush=True)
    result = subprocess.run(command, cwd=cwd, env=env, check=False)
    print(f"Exit status: {result.returncode}", flush=True)
    return result.returncode


def gradle(*arguments, env=None):
    wrapper = ROOT / ("gradlew.bat" if os.name == "nt" else "gradlew")
    return execute(
        wrapper, "--continue", "--no-daemon", "--no-configuration-cache", "--no-build-cache",
        "--max-workers=1", "--console=plain",
        "--init-script", "scripts/ci/fresh-tests.init.gradle.kts",
        "--init-script", "scripts/ci/daemon-jvm.init.gradle.kts",
        *arguments, env=env,
    )


def project_task(module, task):
    if module.startswith("nativecmpkit-permissions/"):
        module = module.replace("/", ":nativecmpkit-permissions-", 1)
    return f":{module}:{task}"


def task(module, name):
    return project_task(f"nativecmpkit-{module}", name)


def test_options(selectors):
    return [argument for selector in selectors for argument in ("--tests", selector)]


def ios_lane(lane, udid):
    simulator_option = f"-PnativecmpkitSimulatorDevice={udid}"
    library_test = "iosSimulatorArm64Test"
    app_test = "iosSimulatorArm64ApplicationTest"
    if lane == "macos-ios26-libraries":
        return gradle(simulator_option, *(task(module, library_test) for module in IOS_LIBRARIES))

    if lane == "macos-ios26-focused":
        ui = gradle(simulator_option, task("ui", app_test))
        ui_xml_dir = ROOT / "nativecmpkit-ui/build/test-results/iosSimulatorArm64ApplicationTest"
        if ui_xml_dir.is_dir():
            dest = ROOT / OUTPUT / "ios-ui-app-results"
            shutil.copytree(ui_xml_dir, dest, dirs_exist_ok=True)
        ui_image = execute(
            sys.executable, "-B", "scripts/ci/library_tests.py", "run", "--suite", "ios",
            "--module", "nativecmpkit-ui", "--focus", "ios-native-image-memory",
            "--simulator", udid, "--timeout", "1800", "--output", str(OUTPUT / "ios-image-memory"),
        )
        picker = execute(
            sys.executable, "-B", "scripts/ci/library_tests.py", "run", "--suite", "ios",
            "--module", "nativecmpkit-file-picker", "--focus", "picker-ios-native-ownership",
            "--simulator", udid, "--timeout", "1800", "--output", str(OUTPUT / "ios-picker-ownership"),
        )
        cookies = gradle(simulator_option, task("webview", library_test),
                         *test_options(["*CookieManagerMainThreadTest*"]))
        share_env = os.environ.copy()
        cargo_bin = Path(share_env.get("CARGO_HOME") or Path.home() / ".cargo") / "bin"
        share_env["PATH"] = os.pathsep.join(filter(None, (str(cargo_bin), share_env.get("PATH"))))
        share_env["NATIVECMPKIT_NATIVE_UI_TESTS"] = "true"
        share_timeout = gradle(
            task("share", "desktopTest"),
            *test_options([
                "io.github.apdelrahman1911.nativecmpkit.share.MacOsShareCoroutineLifecycleTest."
                "realNativeTimeoutReportsOnceWithoutFallbackAndAllowsFreshRequestAfterMainCleanup",
            ]),
            env=share_env,
        )
        return ui or ui_image or picker or cookies or share_timeout

    if lane == "macos15-pre26-ios":
        result = gradle(simulator_option, *(task(module, library_test) for module in
                         ("cupertino-icons", "permissions/calendar", "ui")))
        app = gradle(simulator_option, task("ui", app_test))
        return result or app

    # The ordinary UI host already invokes the owned UIImage memory diagnostic
    # harness. It records tool availability, allocation rows and PID-specific
    # leaks in its receipt independently of the Kotlin test outcome.
    import camera_ios_ownership_native_focus as camera_focus

    apps = gradle(simulator_option, *(task(module, app_test) for module in ("webview", "share", "ui", "file-picker")))
    camera = gradle(
        simulator_option, "--init-script", camera_focus.INIT_SCRIPT,
        f"-P{camera_focus.FOCUS_PROPERTY}={camera_focus.FOCUS}", *camera_focus.native_request(),
    )
    camera_extra = gradle(
        simulator_option, "--init-script", "nativecmpkit-camera-picker/verification/camera.init.gradle",
        "-PnativecmpkitCameraApplication=true", task("camera-picker", app_test),
    )
    return apps or camera or camera_extra


def desktop_lane(lane):
    macos = lane == "macos-desktop-and-appkit"
    selectors = [
        "*StartupTest",
        "DesktopCookieManagerTest",
        "DesktopCookieRequestParityTest",
        "DesktopCookieExpiryParityTest",
        "DesktopCookieLoopbackParityTest",
        "JavaFxCookieIntegrationTest",
    ]
    env = os.environ.copy()
    cargo_bin = Path(env.get("CARGO_HOME") or Path.home() / ".cargo") / "bin"
    env["PATH"] = os.pathsep.join(filter(None, (str(cargo_bin), env.get("PATH"))))
    if macos:
        selectors += ["*State*", "*Content*"]
        env["NATIVECMPKIT_NATIVE_UI_TESTS"] = "true"
        if not env.get("DEVELOPER_DIR"):
            env["DEVELOPER_DIR"] = subprocess.check_output(
                ["xcode-select", "--print-path"], env=env, text=True, timeout=30,
            ).strip()
        with (ROOT / "rust-toolchain.toml").open("rb") as config:
            channel = tomllib.load(config)["toolchain"]["channel"]
        rustc = ("rustup", "run", channel, "rustc")
        for command in (
            ("xcrun", "--sdk", "macosx", "--find", "clang"),
            ("cc", "--version"),
            (*rustc, "--version"),
        ):
            status = execute(*command, env=env)
            if status:
                return status
        # The JNI cache tests invoke rustc directly, so check the Darwin linker
        # through the same entry point instead of relying on Cargo's settings.
        with tempfile.TemporaryDirectory(prefix="nativecmpkit-rust-link-") as directory:
            source = Path(directory) / "link_probe.rs"
            source.write_text('pub extern "C" fn probe() {}\n', encoding="utf-8")
            status = execute(*rustc, "--crate-type=cdylib", source, "-o", source.with_suffix(".dylib"), env=env)
            if status:
                return status
    desktop = gradle(task("file-picker", "desktopTest"), task("share", "desktopTest"),
                     task("webview", "desktopTest"), *test_options(selectors), env=env)
    picker = execute("cargo", "test", "--locked", cwd=ROOT / "nativecmpkit-file-picker/native", env=env)
    share_options = ("--test", "appkit_stress_post_task65") if macos else ()
    share = execute("cargo", "test", "--locked", *share_options, cwd=ROOT / "nativecmpkit-share/native", env=env)
    return desktop or picker or share


def retain_android_reports(module, selection, status):
    root = Path(f"nativecmpkit-{module}")
    reports = sorted((root / ANDROID_RESULTS).rglob("TEST-*.xml"))
    destination = root / "build/test-results/connectedAndroidDeviceTest" / selection
    for report in reports:
        copy = destination / report.relative_to(root / ANDROID_RESULTS)
        copy.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(report, copy)
    if not reports:
        print(f"{module}/{selection}: no Android instrumentation XML found", flush=True)
    return status or (0 if reports else 1)


def android_lane(api):
    device_task = "connectedAndroidDeviceTest"
    if api == 34:
        serial = os.environ["ANDROID_SERIAL"]
        status = 0
        # These classes own their fixtures on API 34. Camera and Share's device
        # tests require the repository's signed helper APKs on API 35.
        for module, selection, classname in (
            ("io", "api-34-kmpfile", "io.github.apdelrahman1911.nativecmpkit.io.KmpFileDeviceTest"),
            ("io", "api-34-cloudtree", "io.github.apdelrahman1911.nativecmpkit.io.AndroidIoCloudTreeMetadataTest"),
            ("webview", "api-34", "io.github.apdelrahman1911.nativecmpkit.ui.web.AndroidWebViewHistoryDeviceTest"),
        ):
            result = gradle(f"-PnativecmpkitAndroidDeviceSerial={serial}",
                            f"-Pandroid.testInstrumentationRunnerArguments.class={classname}",
                            f":nativecmpkit-{module}:{device_task}")
            status |= retain_android_reports(module, selection, result)
        camera_scenario = gradle(
            "-I", "nativecmpkit-camera-picker/verification/camera.init.gradle",
            "-PnativecmpkitCameraScenario=true",
            f"-PnativecmpkitAndroidDeviceSerial={serial}",
            "-Pandroid.testInstrumentationRunnerArguments.class=io.github.apdelrahman1911.nativecmpkit.camerapicker.AndroidCameraScenarioTest",
            f":nativecmpkit-camera-picker:{device_task}",
        )
        status |= retain_android_reports("camera-picker", "api-34-scenario", camera_scenario)
        return status

    status = 0
    for module, focus in (
        ("camera-picker", "android-camera-provider-contracts"),
        ("share", "android-share-uri-grants"),
    ):
        result = execute(sys.executable, "-B", "scripts/ci/android_device_tests.py", "run", "--api-level", "35",
                         "--module", f"nativecmpkit-{module}", "--focus", focus,
                         "--output", f"build/ci-verification/platform-acceptance-android-{module}")
        status |= retain_android_reports(module, "api-35", result)
    host_task, modules = CONTRACT["androidHostTest"]
    host = gradle(*(project_task(module, host_task) for module in modules
                    if module.startswith("nativecmpkit-permissions/")))
    return status or host


def build006():
    repo = Path("build/verification-repo")
    version = "0.1.0-preview.1"
    desktop_task, modules = CONTRACT["desktop"]
    tests = gradle(*(project_task(module, desktop_task) for module in modules))
    staged = gradle("stageVerificationPublications", ":sample:common:linkDebugFrameworkIosSimulatorArm64",
                    "-PnativecmpkitVerification=true", "-PnativecmpkitVerificationTargets=desktop",
                    f"-PnativeCmpkit.version={version}")
    if staged:
        return staged

    header = Path("sample/common/build/bin/iosSimulatorArm64/debugFramework/NativeCmpKit.framework/Headers/NativeCmpKit.h")
    shutil.copyfile(header, OUTPUT / header.name)
    sys.path.insert(0, str(ROOT / "tests/consumer"))
    from verify_artifacts import GROUP, native_filename

    platform = {"ARM64": "macos-arm64", "X64": "macos-x64"}[os.environ["RUNNER_ARCH"]]
    inventory = execute(sys.executable, "tests/consumer/verify_artifacts.py", "--repository", repo,
                        "--version", version, "--target", "desktop", "--native-platform", platform,
                        "--expected-native-revision", os.environ["GITHUB_SHA"],
                        "--output", OUTPUT / "publication-artifacts.json")
    arguments = ["--framework-header", header]
    for module in ("core", "io", "file-picker", "share"):
        coordinate = f"nativecmpkit-{module}-desktop"
        jar = repo.joinpath(*GROUP.split("."), coordinate, version, f"{coordinate}-{version}.jar")
        arguments += [f"--{module}-jar", jar]
        if module in ("file-picker", "share"):
            filename = native_filename(f"nativecmpkit-{module}", platform)
            exports = OUTPUT / f"{module}-jni-exports.txt"
            with tempfile.TemporaryDirectory() as directory, zipfile.ZipFile(jar) as archive:
                binary = Path(directory) / filename
                binary.write_bytes(archive.read(f"native/{platform}/{filename}"))
                symbols = subprocess.check_output(["xcrun", "nm", "-gU", binary], timeout=30)
                exports.write_bytes(symbols)
            arguments += [f"--{module}-exports", exports]
    api = execute(sys.executable, "tests/consumer/check_public_api_contract.py", *arguments)
    return tests or inventory or api


def main():
    os.chdir(ROOT)
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="lane", required=True)
    commands.add_parser("simulator-template").add_argument("family", choices=("26.5", "pre26"))
    for lane in IOS_LANES:
        commands.add_parser(lane).add_argument("--simulator", required=True)
    commands.add_parser(ANDROID_LANE).add_argument("--android-api", required=True, type=int, choices=(34, 35))
    for lane in (*DESKTOP_LANES, BUILD_LANE):
        commands.add_parser(lane)
    args = parser.parse_args()

    if args.lane == "simulator-template":
        select_template(args.family)
        return 0
    OUTPUT.mkdir(parents=True, exist_ok=True)
    if args.lane in IOS_LANES:
        return ios_lane(args.lane, args.simulator)
    if args.lane in DESKTOP_LANES:
        return desktop_lane(args.lane)
    if args.lane == ANDROID_LANE:
        return android_lane(args.android_api)
    return build006()


if __name__ == "__main__":
    raise SystemExit(main())
