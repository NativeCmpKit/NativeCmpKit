# TASK-09 Web Saver and WebView qualification

Baseline `9841a618190575fb4fe209d8cf432adfcc8a33c4`. Tested the TASK-09 implementation on Linux x86_64 with OpenJDK 17.0.20, Chrome 153.0.8010.36, and Xvfb for desktop JavaFX.

- #48 and #49 cover destination save, cancellation, and write refusal through the legacy API, missing or insecure picker fallback through the event API, and explicit activation failure. Native Blob reads exercise small and 2 MiB payloads before and after revocation. Separate tests check URL retention across disposal, the 40,000 ms timer registration, the 32-URL cap, and URL, anchor, and click failure cleanup.
- #69 covers real document cookies for expiry, session and path scoping, same-name values, invalid delimiters, foreign request rejection, unsupported HttpOnly creation and all-cookie removal, and manager-owned cleanup. A Chromium reproduction showed that a same-document history change can leave cookie reads scoped to the original navigation path. The manager now rejects reads when it cannot verify the requested path against that navigation.
- #66, #70, and #73 exercise the existing restore, request URL matching, and content options suites on the host targets listed below.
- #75 adds five fresh JVM cases for headless and missing-JavaFX capability, controlled startup failure diagnostics, cancellation before the queued AWT initializer runs, and cold creation followed by two disposal cycles in a real Compose window.

## Commands and results

The local wrapper ran Gradle with this admission check. The browser run set `CHROME_BIN`. The Chrome wrapper ran `exec /usr/bin/google-chrome --no-sandbox "$@"` for the root-run Karma worker.

```sh
python3 -B scripts/development/verify_namespace.py

export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
run_task09() {
  local label=$1
  shift
  vps-build run --profile normal --memory-gib 5 --label "nativecmpkit-task09-$label" -- \
    bash -c 'test "$(df -B1 --output=avail . | tail -1)" -ge 8589934592 && test "$(awk '\''/^MemAvailable:/ {print $2}'\'' /proc/meminfo)" -ge 6291456 && exec "$@"' task09 \
    "$@" '-Dorg.gradle.jvmargs=-Xmx2048m -XX:MaxMetaspaceSize=768m -Dfile.encoding=UTF-8' \
    --max-workers=1 --no-configuration-cache
}

run_task09 android ./gradlew :nativecmpkit-webview:testAndroidHostTest

CHROME_BIN="$PWD/build/task09-evidence/chrome" run_task09 qualified xvfb-run -a ./gradlew \
  :nativecmpkit-webview:desktopTest \
  --tests '*DesktopWebViewStartupTest' --tests '*DesktopCookieManagerTest' \
  --tests '*DesktopCookieRequestParityTest' --tests '*CookieHeaderMultiplicityTest' \
  --tests '*WebViewContractsTest' --tests '*WebViewCleanupTest' \
  --tests '*DesktopWebViewRequestStateAcceptanceTest' \
  --tests '*DesktopWebViewContentPolicyAcceptanceTest' \
  :nativecmpkit-file-picker:jsBrowserTest :nativecmpkit-file-picker:wasmJsBrowserTest \
  :nativecmpkit-webview:jsBrowserTest :nativecmpkit-webview:wasmJsBrowserTest --continue

run_task09 desktop-contracts xvfb-run -a ./gradlew :nativecmpkit-webview:desktopTest \
  --tests '*WebContentContractsTest' --tests '*CookieRulesTest' --tests '*JavaFxCookieIntegrationTest'
```

| Check | Executed | JUnit XML files | Command exit |
| --- | ---: | ---: | ---: |
| Namespace audit | 1,853 files, 0 findings | — | 0 |
| File Picker JS / Chrome | 27 | 6 | 0 |
| File Picker WasmJS / Chrome | 27 | 6 | 0 |
| WebView JS / Chrome | 55 | 15 | 0 |
| WebView WasmJS / Chrome | 55 | 15 | 0 |
| WebView Android host / Robolectric | 50 | 11 | 0 |
| WebView Linux desktop / Xvfb, including five fresh JVM tests | 24 | 7 | 0 |
| WebView Linux desktop / Xvfb, content and cookie follow-up | 14 | 3 | 0 |

The qualifying batch ran the four browser tasks and the first desktop selection with exit 0. The
first desktop selection included a `*WebViewContractsTest` selector that matched no class. The separate
desktop command uses `*WebContentContractsTest` and adds the cookie rules and native JavaFX
cookie integration suites. The two desktop selections cover 38 distinct cases. All seven Gradle
test task executions had zero failures, errors, or skips. The worktree retains the command logs
and XML copies under `build/task09-evidence/`.

## Changed files

- File Picker production and coverage in `FileSaverLauncher.web.kt`, `BrowserSaverCompositionTest.kt`,
  `BrowserDownloadTest.kt`, `BrowserSaveOperationTest.kt`, and the JS and WasmJS `SavePickerFixture` actuals.
- Browser WebView policy and coverage in `CookieManager.web.kt`, the JS and WasmJS `PlatformUtils`
  actuals, and `BrowserCookieScopeTest.kt`.
- Desktop WebView startup and coverage in `WebView.desktop.kt` and `DesktopWebViewStartupTest.kt`.

## Remaining platform checks

- Safari on macOS and iOS and Firefox still need native save/download and cookie verification. Chrome evidence covers real Blob reads and timer registration with manually delivered callbacks. Actual download completion, elapsed timer delivery, and OS picker behavior remain unverified.
- The server-backed browser HttpOnly logout and native cookie wire fixtures require their owned runtime profiles. The ordinary suites exclude those fixtures. The parked browser fixture also needs real document navigation for its per-path JavaScript observations, since history substitution leaves Chromium cookie scope unchanged.
- WKWebView restore, content options, and native cookie-header parity need an Apple UIKit host. Android Chromium history, form behavior, and other device lifecycle checks need an Android device or emulator.
- Desktop startup still needs macOS AWT/Metal, Windows, and Linux Wayland runtime coverage. Linux Xvfb exercises X11.
