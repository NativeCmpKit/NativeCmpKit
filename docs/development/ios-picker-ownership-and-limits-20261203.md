# iOS picker ownership and selection limits, 2026-12-03

The starting source revision was `03ab8e8d2939a36d317b929bc98edc0d837b3218`. The final module diff against that revision has SHA-256 `ddd0a07143ba6cbbedb23f75154f402e793a7445fdc7272cc1ad7da4aa21357e` (`git diff --binary -- nativecmpkit-file-picker nativecmpkit-io nativecmpkit-file-picker-coil`).

## Hosted iOS failure

[Run 47166264014, attempt 1, job 144467095680](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/47166264014/job/144467095680) used source `d54fc25055fb2e8bf3cc65910895654e112702f0` and the iOS 26.5 simulator (23F77). The [summary artifact](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/47166264014/artifacts/15757621716) records one failed picker case, `exceptionAfterQueuedPresentationCannotDeleteStagingBeforeActualNativeCompletion`. The console reached protocol finish without a Worker completion marker or a finished testcase, and the diagnostics retained no matching crash report or source frame. The transport did not record a read timeout. The same job ran one passing Share case, `realAnimatedShareDisposalWaitsForNativePresentationAndDismissalBeforeLeaseRelease`, with matching application and JUnit completion. That case presented an activity controller and did not exercise the document export controller or queued exception.

The picker could call UIKit dismissal synchronously from inside its animated presentation completion. It now submits the dismissal to the next main-queue turn and checks that the same session still needs dismissal. The test records real native attachment and staging presence at presentation completion, then checks resource release after dismissal. Staging removal assertions now run through the test worker's exception-reporting path instead of escaping an Objective-C completion block. The historical receipt cannot establish whether that transition, a callback exception, or a simulator/console interruption caused the original failure. A fresh owned UIKit run is required to resolve that question.

## Issue coverage

| Target | Limit behavior |
| --- | --- |
| Common | `null` leaves the result count unbounded. `-1` and `0` throw. `1`, `2`, and `Int.MAX_VALUE` are accepted. Finite results keep the platform's returned order. |
| Android | A limit of one uses single-media or single-document contracts. The native photo UI caps larger requests at the platform maximum. Document fallback truncates overdelivery to the original launch limit. Folder selection returns at most one URI. |
| iOS | PHPicker maps only `null` to its unlimited sentinel `0`. Document selection disables its multiple control at one. Picker results are limited before creating owned copies. |
| Desktop | One disables the native chooser's multiple flag. The Compose launcher limits returned paths in order. The native folder chooser returns at most one directory. |
| JS and WasmJS | One clears the input's `multiple` flag. Both use the same ordered result cap and launch-specific settings. The test feeds a real DOM `FileList` through that path. Browser directory selection remains unsupported. |

[#45](https://github.com/NativeCmpKit/NativeCmpKit/issues/45) gains iOS coverage of independent leases, unsuccessful starts, a missing-path open failure, and cancellation while a real Darwin file descriptor is open. Tests control the scope start outcome and count calls to stop. Provider-issued grants and restart behavior require platform evidence.

[#57](https://github.com/NativeCmpKit/NativeCmpKit/issues/57) gains JS and WasmJS coverage of empty and exact-cap reads, byte parity across chunks, over-cap rejection before FileReader creation, and cancellation with retained late handlers. Browsers buffer one file up to the configured cap before handing the source to Coil. Peak memory remains unmeasured.

## Local verification

The combined Gradle command exited 1 after a Metaspace exhaustion in the browser work. The completed JVM tasks supplied the following fresh JUnit counts with zero failures, errors or skips. Both iOS test KLIBs were produced. Kotlin/Native cross-compilation on Linux executes zero simulator tests.

| Task | Passed |
| --- | ---: |
| `:nativecmpkit-io:desktopTest` | 29 |
| `:nativecmpkit-io:testAndroidHostTest` | 35 |
| `:nativecmpkit-file-picker-coil:desktopTest` | 26 |
| `:nativecmpkit-file-picker-coil:testAndroidHostTest` | 7 |
| `:nativecmpkit-file-picker:desktopTest` (selected) | 5 |
| `:nativecmpkit-file-picker:testAndroidHostTest` (API 28 and 35, selected) | 16 |

```sh
env PATH="$HOME/.cargo/bin:/opt/node/current/bin:$PATH" JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 \
  vps-build run --profile normal --label nativeCmpKit-task66 -- xvfb-run -a ./gradlew \
  --continue --max-workers=2 --no-parallel --no-configuration-cache --no-build-cache --console=plain \
  :nativecmpkit-io:desktopTest :nativecmpkit-io:testAndroidHostTest \
  :nativecmpkit-file-picker-coil:desktopTest :nativecmpkit-file-picker-coil:testAndroidHostTest \
  :nativecmpkit-file-picker:compileTestKotlinIosSimulatorArm64 :nativecmpkit-io:compileTestKotlinIosSimulatorArm64 \
  :nativecmpkit-file-picker-coil:compileTestKotlinJs :nativecmpkit-file-picker-coil:compileTestKotlinWasmJs \
  :nativecmpkit-file-picker:desktopTest --tests '*FilePickerSelectionLimitTest' \
  --tests '*NativePickerComposeLifetimeTest.desktopLaunchTruncatesOverdeliveredFilesInTheirOriginalOrder' \
  :nativecmpkit-file-picker:testAndroidHostTest --tests '*AndroidPhotoSelectionLimitTest' \
  :nativecmpkit-file-picker:jsBrowserTest :nativecmpkit-file-picker:wasmJsBrowserTest \
  :nativecmpkit-file-picker-coil:jsBrowserTest :nativecmpkit-file-picker-coil:wasmJsBrowserTest
```

The native crate command exited 0 with 14 passed and zero failed or ignored. It used OpenJDK 17.0.20 and Rust 1.98.0. The tests include JNI path handling with a live JVM. Cargo reordered the local crate entry during the run without changing any dependency versions or checksums. The committed lockfile retains its original ordering.

```sh
env PATH="$HOME/.cargo/bin:/usr/lib/jvm/java-17-openjdk-amd64/bin:$PATH" \
  JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 CARGO_BUILD_JOBS=2 \
  vps-build run --profile normal --label nativeCmpKit-task66 -- \
  bash -c 'java -version && cd nativecmpkit-file-picker/native && cargo test'
```

The isolated browser retry exited 0. Both Coil test KLIBs compiled. Headless Chrome executed 32 picker and 5 Coil tests per target, for 74 passes with zero failures, errors or skips across JS and WasmJS. Webpack emitted resolution warnings for Node's `os` and `path` modules while bundling the JS Coil test. The browser cases completed with fresh JUnit results.

```sh
# /tmp/nativecmpkit-task66-chrome launches /usr/bin/google-chrome
# with --no-sandbox --disable-dev-shm-usage on this root-owned host.
env PATH="$HOME/.cargo/bin:/opt/node/current/bin:$PATH" JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 \
  CHROME_BIN=/tmp/nativecmpkit-task66-chrome vps-build run --profile normal --label nativeCmpKit-task66 -- \
  xvfb-run -a ./gradlew --continue --max-workers=1 --no-parallel --no-configuration-cache --no-build-cache --console=plain \
  '-Dorg.gradle.jvmargs=-Xmx2048m -XX:MaxMetaspaceSize=896m -Dfile.encoding=UTF-8' \
  :nativecmpkit-file-picker-coil:compileTestKotlinJs :nativecmpkit-file-picker-coil:compileTestKotlinWasmJs \
  :nativecmpkit-file-picker:jsBrowserTest :nativecmpkit-file-picker:wasmJsBrowserTest \
  :nativecmpkit-file-picker-coil:jsBrowserTest :nativecmpkit-file-picker-coil:wasmJsBrowserTest
```

The final host and iOS compilation command was:

```sh
env PATH="$HOME/.cargo/bin:/opt/node/current/bin:$PATH" JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 \
  vps-build run --profile normal --label nativeCmpKit-task66 -- xvfb-run -a ./gradlew \
  --max-workers=1 --no-parallel --no-configuration-cache --no-build-cache --console=plain \
  '-Dorg.gradle.jvmargs=-Xmx2048m -XX:MaxMetaspaceSize=896m -Dfile.encoding=UTF-8' \
  :nativecmpkit-file-picker:compileTestKotlinIosSimulatorArm64 :nativecmpkit-io:compileTestKotlinIosSimulatorArm64 \
  :nativecmpkit-io:desktopTest --rerun :nativecmpkit-io:testAndroidHostTest --rerun \
  :nativecmpkit-file-picker-coil:desktopTest --rerun :nativecmpkit-file-picker-coil:testAndroidHostTest --rerun \
  :nativecmpkit-file-picker:desktopTest --rerun --tests '*FilePickerSelectionLimitTest' \
  --tests '*NativePickerComposeLifetimeTest.desktopLaunchTruncatesOverdeliveredFilesInTheirOriginalOrder' \
  :nativecmpkit-file-picker:testAndroidHostTest --rerun --tests '*AndroidPhotoSelectionLimitTest'
```

The final command exited 0 and reproduced all 118 JVM passes in the table. Both final iOS test KLIBs compiled and zero iOS tests ran locally. The four browser suites contributed 74 passes and the native crate contributed 14. The original owned UIKit failure awaits a runtime rerun of this revision.
