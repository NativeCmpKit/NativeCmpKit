# TASK-69 actionable library gaps, 2026-12-03

Worktree branch `t3/close-actionable-library-gaps` from `03ab8e8d2939a36d317b929bc98edc0d837b3218`.

| Tracking | Changes and scope |
| --- | --- |
| #97 | Shared JS and WasmJS browser tests assert decorative and labelled semantics in both trees, then compare actual bundled glyph rasters for explicit and inherited tints at font scales 1× and 2×. |
| #113 | Common coverage distinguishes legacy status from unknown capability details. Desktop and web call the public unsupported factory and observe status and request outcomes across settings and requests. Android host coverage distinguishes observed approximate and full access. The iOS location helper test observes reduced and full accuracy and confirms no authorization launch for the already-determined state. Temporary full accuracy via a purpose key remains outside the helper contract. |
| #66, #68, #70, #73, #74 | Reviewed the iOS restore, settings, content loading, cookie, and fixture paths. The iOS saver passes `WebContentPlatform.Ios`, preserving the platform-specific acceptance rule while restoring eligible URLs as bare GETs. Added a desktop JDK header comparison for Secure path-scoped duplicate cookies, sibling path boundaries, and expiring only one duplicate. The JavaFX and WebKit wire profiles have their own fixtures. |
| #32 | Added common measurement checks for finite, meaningful changes after stable samples. The owned UIKit fixture exercises controlled size fitting after an applied trait override, a large-title configuration change, and transfer to a secondary window. |
| #33 | The nested scaffold fixture uses a timed slide and observes both UIKit bar positions during the transition. A separate fixture scrolls Compose content and brings up the software keyboard with a native text field while checking bar ownership and placement. Rendered alpha, actual scroll-edge appearance changes, and interactive back still need separate runtime evidence. |
| #35 | Added iOS Compose focus and key injection for the slider and switch, matching semantics and callback output. Both layouts assert a 44-point target, and an edge tap exercises the switch outside the visual track. VoiceOver, Switch Control, and hardware keyboard input still require Apple device evidence. |
| #131 | Desktop touches exercise outside dismissal, immediate replacement, item selection, and callback order. An owned-app XCUI coordinate fixture adds native outside dismissal and immediate reopen. Native item selection through XCTest still needs a menu-item input path. |
| #161 | The native expandable FAB bounds its height from the safe top edge to its placed anchor. When options exceed the host, they move into a clipped scroll view while the main button stays pinned. Added manager geometry and hit testing, plus an attached iOS 26+ scaffold and tab-bar fixture. |
| #167 | Classic and Liquid Glass top-bar configuration tests cover UIKit system size and weight, title color, bar item tint, and restoration of title defaults. The documented iOS 26 unselected tab tint limitation concerns rendering even when the property is assigned. |

## Hosted iOS WebView diagnosis

[Run 47161809367, attempt 1, job 144451088603](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/47161809367/job/144451088603) used `d1de700d5850c013129fab3250d997cca92a8a17`. The downloaded `identity-apple-webview-junit-summary` artifact (ID `15754549106`) recorded Gradle exit 1, no fresh task marker, no owned application receipt, and **0 executed tests**. The outer job log showed a CoreSimulator data-migration failure. The artifact and job log lack the inner Gradle failure output, so the immediate cause of the task failure remains unconfirmed.

The read-only selector comparison matched the fully qualified `IosWebViewContentPolicyAcceptanceTest` class, all four zero-argument methods in declaration order, the restore-only first selector, and all five pinned iOS test sources. The scoped iOS WebView source diff from the hosted SHA was empty.

## Local strict verification

The commands below use the repository wrapper, JDK 17, Xvfb, and the normal VPS build gate. The helper factors out the exact prefix used for each Gradle invocation.

```bash
task69_gradle() {
  PATH="$HOME/.cargo/bin:$PATH" JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 \
    vps-build run --profile normal --label nativeCmpKit-task69 -- \
    xvfb-run -a ./gradlew --no-daemon --no-configuration-cache "$@"
}

task69_gradle --console=plain --dependency-verification strict --continue \
  :nativecmpkit-cupertino-icons:desktopTest \
  :nativecmpkit-cupertino-icons:compileTestKotlinJs \
  :nativecmpkit-cupertino-icons:compileTestKotlinWasmJs

task69_gradle --no-build-cache --console=plain --dependency-verification strict --continue \
  :nativecmpkit-cupertino-icons:desktopTest \
  :nativecmpkit-permissions:nativecmpkit-permissions-core:desktopTest \
  :nativecmpkit-permissions:nativecmpkit-permissions-core:testAndroidHostTest \
  :nativecmpkit-ui:desktopTest :nativecmpkit-ui:testAndroidHostTest \
  :nativecmpkit-webview:desktopTest --tests '*WebViewNavigatorTest' --tests '*DesktopCookie*' \
  :nativecmpkit-webview:testAndroidHostTest \
  :nativecmpkit-ui:compileTestKotlinIosSimulatorArm64 \
  :nativecmpkit-permissions:nativecmpkit-permissions-core:compileTestKotlinIosSimulatorArm64

task69_gradle --no-build-cache --console=plain --dependency-verification strict --continue \
  :nativecmpkit-cupertino-icons:desktopTest \
  :nativecmpkit-cupertino-icons:compileTestKotlinJs \
  :nativecmpkit-cupertino-icons:compileTestKotlinWasmJs \
  :nativecmpkit-permissions:nativecmpkit-permissions-core:desktopTest \
  :nativecmpkit-permissions:nativecmpkit-permissions-core:testAndroidHostTest \
  :nativecmpkit-ui:desktopTest :nativecmpkit-ui:testAndroidHostTest \
  :nativecmpkit-webview:desktopTest --tests '*WebViewNavigatorTest' --tests '*DesktopCookie*' \
  :nativecmpkit-webview:testAndroidHostTest \
  :nativecmpkit-ui:compileTestKotlinIosSimulatorArm64 \
  :nativecmpkit-permissions:nativecmpkit-permissions-core:compileTestKotlinIosSimulatorArm64 \
  :nativecmpkit-permissions:nativecmpkit-permissions-location:compileTestKotlinIosSimulatorArm64 \
  :nativecmpkit-webview:compileTestKotlinIosSimulatorArm64
```

The first invocation exited 1. Dependency verification stopped both icon browser compilations before test sources. The desktop icon result was restored from cache and counts as **0 fresh executions** in that invocation. The second exited 1 during implementation after a source change between desktop main and test compilation, and it exposed a Kotlin/Native UIKit enum qualifier error corrected before the third invocation. It executed 92 desktop permission tests, 123 Android host permission tests, 120 Android host UI tests, 17 selected desktop WebView tests, and 52 Android host WebView tests. All 404 passed. The permission core iOS simulator test sources cross-compiled and executed zero iOS tests.

The third invocation exited 1 before running fresh tests. The browser graph lacked strict metadata hashes for `androidx.compose.runtime:runtime-annotation-js:1.9.0` and `androidx.compose.runtime:runtime-annotation-wasm-js:1.9.0`. Those verification failures also stopped independent host tasks in the same invocation. The isolated host retry used fresh runs for each host test task.

```bash
task69_gradle --no-build-cache --console=plain --dependency-verification strict --continue \
  :nativecmpkit-cupertino-icons:desktopTest --rerun \
  :nativecmpkit-permissions:nativecmpkit-permissions-core:desktopTest --rerun \
  :nativecmpkit-permissions:nativecmpkit-permissions-core:testAndroidHostTest --rerun \
  :nativecmpkit-ui:desktopTest --rerun :nativecmpkit-ui:testAndroidHostTest --rerun \
  :nativecmpkit-webview:desktopTest --tests '*WebViewNavigatorTest' --tests '*DesktopCookie*' --rerun \
  :nativecmpkit-webview:testAndroidHostTest --rerun \
  :nativecmpkit-ui:compileTestKotlinIosSimulatorArm64 \
  :nativecmpkit-permissions:nativecmpkit-permissions-core:compileTestKotlinIosSimulatorArm64 \
  :nativecmpkit-permissions:nativecmpkit-permissions-location:compileTestKotlinIosSimulatorArm64 \
  :nativecmpkit-webview:compileTestKotlinIosSimulatorArm64
```

| Fresh host task | Executed | Passed | Failed | Skipped |
| --- | ---: | ---: | ---: | ---: |
| Cupertino Icons desktop | 6 | 6 | 0 | 0 |
| Permissions core desktop | 92 | 92 | 0 | 0 |
| Permissions core Android JVM host | 123 | 123 | 0 | 0 |
| UI desktop | 208 | 208 | 0 | 0 |
| UI Android JVM host | 120 | 120 | 0 | 0 |
| WebView desktop navigator and cookie selection | 17 | 17 | 0 | 0 |
| WebView Android JVM host | 52 | 52 | 0 | 0 |
| **Total** | **618** | **618** | **0** | **0** |

The selected desktop WebView tests cover the navigator and the JDK cookie store. Dedicated JavaFX and WKWebView HTTP(S) wire acceptance remains separate. Android counts are JVM host results.

The isolated host command exited 1 after those passing suites. The UI test compile exposed a missing UIKit `accessibilityLabel` extension import in the attached FAB test, corrected in the final source. Permission location test sources cross-compiled. Permission core test compilation was up to date from the earlier host run. WebView iOS main and test compilation were skipped because Kotlin cannot process the `nskeyvalueobserving` Apple cinterop from Linux.

Read-only checks also exited 0. The Kotlin declarations and pinned source hashes matched the selector contract. `git diff --exit-code d1de700d5850c013129fab3250d997cca92a8a17 -- nativecmpkit-webview/src/iosMain nativecmpkit-webview/src/iosTest` confirmed the iOS WebView sources match the hosted revision. These source checks execute zero tests.

## Final UI compiler check and browser diagnostic

Both commands below ran serially inside the same gated Xvfb session. The UI simulator target compiled successfully with exit 0. It executed zero iOS tests.

```bash
# Same PATH, JAVA_HOME, VPS gate and Xvfb prefix as above.
./gradlew --no-daemon --no-configuration-cache --no-build-cache --console=plain \
  --dependency-verification strict :nativecmpkit-ui:compileTestKotlinIosSimulatorArm64

./gradlew --no-daemon --no-configuration-cache --no-build-cache --console=plain \
  --dependency-verification strict --continue \
  --init-script /tmp/nativecmpkit-task69-browser-alignment.init.gradle \
  :nativecmpkit-cupertino-icons:jsBrowserTest :nativecmpkit-cupertino-icons:wasmJsBrowserTest \
  :nativecmpkit-permissions:nativecmpkit-permissions-core:jsBrowserTest \
  :nativecmpkit-permissions:nativecmpkit-permissions-core:wasmJsBrowserTest
```

For the diagnostic, the temporary Gradle init script forced the already verified `1.12.0` versions of `runtime-annotation`, `runtime-annotation-js`, and `runtime-annotation-wasm-js` in the two test modules. The gate environment supplied `CHROME_BIN=/tmp/nativecmpkit-task69-chrome`, a wrapper around `/usr/bin/google-chrome --no-sandbox` for the root-owned test session. Source and project verification policy use the standard graph.

Both icon browser test source sets compiled during the first diagnostic. The browser build was interrupted with exit 130 after the 1.5 GiB Gradle daemon reported that it had run out of heap while linking both browser executables in parallel. That attempt executed zero browser tests.

The retry used the same gated Xvfb environment, alignment script and Chrome wrapper. It ran each engine in a fresh single-worker Gradle invocation.

```bash
task69_browser() {
  ./gradlew --no-daemon --no-configuration-cache --no-build-cache --no-parallel --max-workers=1 \
    "-Dorg.gradle.jvmargs=-Xmx2700m -XX:MaxMetaspaceSize=512m -Dfile.encoding=UTF-8" \
    --console=plain --dependency-verification strict --continue \
    --init-script /tmp/nativecmpkit-task69-browser-alignment.init.gradle "$@"
}

task69_browser :nativecmpkit-cupertino-icons:jsBrowserTest \
  :nativecmpkit-permissions:nativecmpkit-permissions-core:jsBrowserTest

task69_browser :nativecmpkit-cupertino-icons:wasmJsBrowserTest \
  :nativecmpkit-permissions:nativecmpkit-permissions-core:wasmJsBrowserTest
```

Each permission browser suite passed 95 tests. The two diagnostic invocations each exited 1 because the icon raster case failed. JS received a 404 for the copied font, and Wasm exceeded Mocha's two-second timeout while waiting for font readiness. The icon Karma config now serves the bundled font, and the test advances Compose frames while allowing the browser fetch to complete. The final icon verification uses the same `task69_browser` definition and gated environment.

```bash
task69_browser :nativecmpkit-cupertino-icons:jsBrowserTest :nativecmpkit-cupertino-icons:wasmJsBrowserTest
```

The final icon command exited 0. Both JS and WasmJS recompiled the test sources and ran two Chrome Headless tests each with no failures or skips. Combined with the passing permission suites, the aligned browser diagnostics recorded **194 passing test executions**. The standard browser graph remains blocked by the two missing metadata hashes described above. The device and owned UIKit runtime cases remain open.
