# Camera picker hardening and verification, 2026-12-03

TASK-49, branch `t3/camera-picker-hardening-tests`. The base revision was
`f43537492c0c196a352c017e48cbc736c3e5f111`. The local checks used the camera
sources in this commit on Linux with JDK 17 and the repository Gradle 9.7.1
wrapper. No hosted job or remote publication was triggered.

## Per-issue coverage

| Issue | Automated coverage | Evidence still needed |
| --- | --- | --- |
| #13 · NATIVE-019 | `CameraRequestStateTest` covers saving and consuming the output URI/path pair. `AndroidCameraRequestTest` and `AndroidCameraLifecycleTest` exercise reconstructed owners, non-finishing destruction, rotation, exactly-once delivery, and restored cancellation using a controlled result driver or Robolectric Activity and Compose. | The resolution ledger retains the accepted camera009 criteria 2 and 3. Criterion 1 still needs an owned Android environment with actual Don't keep activities destruction, restored delivery of a readable capture, and the original device-state and cleanup assertions. |
| #76 · NATIVE-020 | The Android lifecycle fixtures replace A with B while a restored capture is active and check that only B receives the result. Existing iOS application fixtures cover ordinary recomposition, retained delegate identity through forced Kotlin/Native GC, and current-callback cancellation. | The current iOS sources need an owned UIKit simulator run for the existing GC and recomposition cases. Device callback and capture-lifetime acceptance retains its original scope. |
| #77 · NATIVE-021 | The additive `isCameraPickerSupported` query reports whether a backend ships on the current target. Dedicated desktop and shared Web tests call both public Compose launchers and assert exactly one `Unavailable` per result-launch, with no legacy success. Android host cases cover missing hardware or handler, simulated permission denial, provider misconfiguration and cancellation. iOS refuses an already denied or restricted camera before presentation. Existing simulator cases exercise fallback enabled and disabled, cancellation, missing image, and a competing modal. | Actual iOS camera authorization and physical acquisition require a camera-capable device. The fallback and competing-modal cases can run in an owned simulator. |
| #79 · NATIVE-023 | Android driver's synchronous A → launch B → throw case asserts that B keeps its pending slot and A's caller-owned file survives. Existing iOS fixtures cover duplicate input, reentrant replacement, disposal during and after presentation, and foreign modal preservation. The new UIKit threading case also checks that a throwing `Busy` callback leaves the active picker and delegate intact. | UIKit execution is required for the real presentation, dismissal and public callback assertions. The throwing `Busy` callback runs synchronously from Kotlin. Throwing across an Objective-C completion boundary remains outside that fixture. |
| #80 · NATIVE-024 | Android cleanup checks that the saved URI and confined path still reference the same provider output. The host mismatch case preserves both requests' files. Existing cases cover failed launch, cancellation, unrelated outputs and readable success. On iOS, encoding and writing use `Dispatchers.Default`, with a single owner that removes its path after the worker exits on failure or cancellation. New tests cover failed writes, cancellation while a controlled writer is held, and caller ownership after a throwing success callback. The existing UIKit fixture exercises PNG/JPEG encoding and consumer readback from a controlled native image. | Simulator execution can exercise the controlled writer and real small-image cases. Real 12/48 MP latency, peak memory and responsiveness need hardware. Disk-full behavior, eviction and device consumer lifetime require separate runtime evidence. |
| #88 · NATIVE-033 | The Android host case calls launch and delivers a result off Main, checks Main looper execution and callback delivery, then checks suppression after disposal. The new iOS threading case queues a public launch from Default, a controlled cancellation from IO, and disposal ahead of a queued launch. UIKit delegate input is marshalled to Main before request mutation. | The iOS case needs an owned UIApplication run. UIKit Main Thread Checker and the broader native concurrency criteria still need their own runtime evidence. |

The iOS cases added here use the normal camera test compilation. The historical
source-pinned iOS admission remains tied to its original source hashes and
selectors. An owned application run for the new threading case requires
selecting `IosCameraThreadingTest` separately from that historical profile.

## Commands and results

The first JVM command used the project's normal Maven AAPT2 resolution. It exited
1 after Gradle rejected the Android AAPT2 JAR and POM at version
`9.4.0-15978811`. Desktop still executed 17 tests and passed all 17. Android
production compiled and the host suite executed zero tests in this invocation.

```sh
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 \
vps-build run --profile light --memory-gib 2 --label task49-camera -- \
  ./gradlew :nativecmpkit-camera-picker:desktopTest :nativecmpkit-camera-picker:testAndroidHostTest \
  --continue --max-workers=1 --no-configuration-cache \
  '-Dorg.gradle.jvmargs=-Xmx1536m -Dfile.encoding=UTF-8' -Pkotlin.compiler.execution.strategy=in-process
```

The browser command used Chrome 153.0.8010.36 through a disposable
`chrome-headless` script that executes `/usr/bin/google-chrome --no-sandbox "$@"`
on this root-owned Linux host. The first iOS production compilation in this
batch failed on a missing AVFoundation extension import. Gradle continued to the
browser tasks.

```sh
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 CHROME_BIN=/tmp/task49-camera-evidence/chrome-headless \
vps-build run --profile light --memory-gib 2 --label task49-camera -- \
  ./gradlew :nativecmpkit-camera-picker:compileKotlinIosSimulatorArm64 \
  :nativecmpkit-camera-picker:compileTestKotlinIosSimulatorArm64 \
  :nativecmpkit-camera-picker:jsBrowserTest :nativecmpkit-camera-picker:wasmJsBrowserTest \
  --continue --max-workers=1 --no-configuration-cache \
  '-Dorg.gradle.jvmargs=-Xmx1536m -Dfile.encoding=UTF-8' -Pkotlin.compiler.execution.strategy=in-process
```

The browser batch exited 1 because of the initial iOS compile error. Each
browser task completed with three fresh JUnit XML suites and 17 passed, zero
failed, zero errors and zero skipped. Each target ran three
`CameraRequestStateTest` cases, 13 `SettingsHomeTaskBaselineTest` cases, and one
platform launcher case. Desktop ran the same count split with its own launcher
case. Shared test cases are separate target executions of the same assertions.

The existing UIKit terminal-barrier source controls passed 5 of 5, exit 0.

```sh
python3 scripts/ci/test_camera_ios_terminal_barrier_source.py
```

The mobile retry added the installed Android SDK Build Tools 36.0.0 AAPT2
override. Dependency verification remained enabled.

```sh
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 \
vps-build run --profile light --memory-gib 2 --label task49-camera -- \
  ./gradlew :nativecmpkit-camera-picker:compileKotlinIosSimulatorArm64 \
  :nativecmpkit-camera-picker:compileTestKotlinIosSimulatorArm64 \
  :nativecmpkit-camera-picker:testAndroidHostTest \
  --continue --max-workers=1 --no-configuration-cache \
  '-Dorg.gradle.jvmargs=-Xmx1536m -Dfile.encoding=UTF-8' -Pkotlin.compiler.execution.strategy=in-process \
  -Pandroid.aapt2FromMavenOverride=/opt/android-sdk/build-tools/36.0.0/aapt2
```

The mobile retry exited 1 because the iOS threading test needed the Kotlin/Native
`Dispatchers.IO` extension import. iOS production KLIB compilation executed
successfully. The Android host task completed with five fresh JUnit XML suites,
41 passed, zero failed, zero errors and zero skipped.

| Android host suite | Passed |
| --- | ---: |
| `AndroidCameraLifecycleTest` | 7 |
| `AndroidCameraProviderTest` | 8 |
| `AndroidCameraRequestTest` | 10 |
| `CameraRequestStateTest` | 3 |
| `SettingsHomeTaskBaselineTest` | 13 |

The final iOS-only invocation compiled the test sources after adding the import.

```sh
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 \
vps-build run --profile light --memory-gib 2 --label task49-camera -- \
  ./gradlew :nativecmpkit-camera-picker:compileKotlinIosSimulatorArm64 \
  :nativecmpkit-camera-picker:compileTestKotlinIosSimulatorArm64 \
  --max-workers=1 --no-configuration-cache \
  '-Dorg.gradle.jvmargs=-Xmx1536m -Dfile.encoding=UTF-8' -Pkotlin.compiler.execution.strategy=in-process
```

Exit 0. The production KLIB was up to date from the preceding mobile retry, and
the test KLIB compiled successfully. This Linux check executed zero iOS tests
and performed zero Apple links. Android device tests and physical-camera trials
were outside the local execution.

The JUnit XML, Gradle logs and dependency-verification report were copied to
`/tmp/task49-camera-evidence` before removing the 32 disposable worktree build and
Gradle directories created by these runs.
