# NC-P0-02 packaged browser WebView

[Hosted run 46920391104, attempt 1, identity-verification job 143599908173](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46920391104/job/143599908173) tested revision `b62b56a21d157127352c646b562807e222ac7c1f` with ChromeHeadless 158 on macOS ARM64. The local implementation is `b0e7f71ed182695a3eb22efb4ecc98f249978735` on base `9c41ee7a8a24dc268dcc394c0f0b1f37c8fa9e8e`. The artifact `identity-apple-consumer-package-junit-summary` reported 10 passes and one failure on each target. Both consumers failed the isolated-frame readiness check.

`BrowserWebViewOwner.create()` stores the iframe on the state, installs its listeners, applies settings and calls `onCreated()` before returning the frame to Compose's `WebElementView`. A factory callback can therefore coexist with a disconnected iframe. The Wasm stack shows an exception passing through coroutine exception handling during `ComposeWindow.resize → SkiaLayer.attachTo → DirectContext.makeGL → _glGetString`. The JS XML records the same disconnected-frame symptom. Neither XML identifies the specific failed GL query or the macOS driver. The earlier 55/55 library runs used Linux Chrome 153.

The original 12-second check used a monotonic clock and a native browser timer. Karma's Kotlin reporter emits the test-start and test-finish messages together when it receives a completed spec. KGP 2.4.20's `TCServiceMessagesClient` timestamps the Gradle start and end events from those messages. The resulting XML values (0.045 s JS, 0.011 s WasmJS) measure report handling. They do not establish an early browser timeout.

The consumer selects ANGLE SwiftShader for its headless browser and polls on `Dispatchers.Default`. It captures the Compose window for disposal, including late startup after teardown. On Linux, Chrome 153 created WebGL 1 and 2 contexts with the ordinary headless flags and with explicit SwiftShader. Its default GPU log warned that automatic software fallback was deprecated.

## Local commands

Run from the repository root with the pinned wrapper. The aggregate staging task accepts only `desktop` and `all`, so this Linux check requested the actual root, JS and WasmJS publication tasks for the isolated verification repository.

```sh
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
run_task15() {
  local label=$1
  shift
  vps-build run --profile normal --label "nativecmpkit-task15-$label" -- ./gradlew "$@" \
    '-Dorg.gradle.jvmargs=-Xmx2048m -XX:MaxMetaspaceSize=768m -Dfile.encoding=UTF-8' \
    --max-workers=1 --no-configuration-cache
}

stage_tasks=(publishJsPublicationToNativecmpkitVerificationRepository
             publishWasmJsPublicationToNativecmpkitVerificationRepository
             publishKotlinMultiplatformPublicationToNativecmpkitVerificationRepository)
stage_args=(-PnativecmpkitVerification=true -PnativeCmpkit.version=0.1.0-preview.1)
run_task15 stage "${stage_tasks[@]}" "${stage_args[@]}"

for module in nativecmpkit-file-picker nativecmpkit-share; do
  python3 scripts/native/artifacts.py metadata --module "$module"
  python3 tests/consumer/collect_native_licenses.py --metadata "build/native-metadata/$module.json" \
    --registry-cache /root/.cargo/registry/cache/index.crates.io-1949cf8c6b5b557f \
    --vcs-supplements "$PWD/licenses/native-dependency-supplements" --source-root "$PWD" \
    --output "build/native-notices/$module"
done
run_task15 stage-retry "${stage_tasks[@]}" "${stage_args[@]}"
run_task15 stage-resume publishKotlinMultiplatformPublicationToNativecmpkitVerificationRepository "${stage_args[@]}"

mkdir -p build/task15
printf '%s\n' '#!/bin/sh' 'exec /usr/bin/google-chrome --no-sandbox "$@"' > build/task15/chrome
chmod +x build/task15/chrome
export CHROME_BIN="$PWD/build/task15/chrome"
export PATH="/root/.gradle/nodejs/node-v24.16.0-linux-x64/bin:/root/.gradle/yarn/yarn-v1.22.22/bin:$PATH"
run_task15 consumer -p tests/consumer jsBrowserTest wasmJsBrowserTest \
  -PnativecmpkitRepository="$PWD/build/verification-repo" -PnativecmpkitVersion=0.1.0-preview.1 \
  -PconsumerTargets=web --continue

python3 -m unittest discover -s tests/consumer -p 'test_*.py'
python3 -m unittest discover -s tests/consumer -p test_browser_runner_timeout.py
python3 -B scripts/development/verify_namespace.py
```

The namespace audit exited 0 with 1,906 files and zero findings. The first staging command exited 1 at the file-picker notice gate. The notice prerequisites exited 0 for 93 file-picker packages and 48 share packages, with zero gaps. Full Python discovery exited 1 with 348 tests reported, one pre-existing failure in the Javadoc notice wiring regex, and 26 missing-fixture errors in the sparse checkout. In a temporary copy with the historical fixture bytes from the base revision, the carriage, WinAPI and Objective-C material suites passed 9, 16 and 23 tests respectively. The focused browser-runner checks passed 2/2. All 12 pinned consumer inputs matched their SHA-256 digests.

The staging retry exited 143 when interrupted to preserve shared-host memory after publishing all 46 web variants and eight roots. The root-only resume exited 0. The resulting repository contained 69 module descriptors. The standalone consumer exited 0 with all 50 Gradle tasks executed. On each target JUnit recorded one passing packaged WebView case and ten passing common contract cases, zero skips, failures and errors. Both generated Karma configs selected the SwiftShader launcher. The root-only Linux Chrome wrapper was local to this check. Hosted macOS verification of the fix remains open.
