# TASK-67 · Showcase iOS and web · 2026-12-03

Implementation base `03ab8e8d2939a36d317b929bc98edc0d837b3218`. The verification commands below apply to the source in this commit.

## iOS Showcase

[Run 47166790639](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/47166790639), attempt 1, job `144472257210`, revision `d54fc25055fb2e8bf3cc65910895654e112702f0`, iPhone Simulator on iOS 26.5. The job was cancelled. The supplied functional receipt records 23 passed, 5 failed and 5 not applicable. The hosted artifacts are `ui-session-ios-phone-1-81b4639f800333adcea2a305` (`15760275070`, connection descriptor) and `showcase-ios-app-1` (`15756633992`, application). The local receipt contains the errors and screenshot paths.

| Scenario | Change and evidence requirement |
| --- | --- |
| Share sheet | The sample now gives the heading and action distinct names. The flow scrolls to the action and correlates visible native share actions with an all-window snapshot, including app-hosted overlays and remote windows behind other system windows. It requires a recognized native surface and a fresh dismissal result. |
| 24-hour time picker | A failed iOS flow forces a restart before the next applicable flow even in continuation mode. Home navigation verifies the app is back, scrolls without opening the search keyboard and matches the card's title. The flow looks for `19:20` and scrolls beside the picker wheels if needed. |
| Sheet veto | The iOS flow pulls from the sheet header with hiding disabled, confirms the sheet survives, then repeats the gesture with hiding enabled and requires one recorded dismissal. Android still uses its existing explicit Close action for the final dismissal. |
| WebView | The second-page action sits alongside the JavaScript controls, outside the WebView and away from the icon toolbar. iOS requires the new page title and a JavaScript result containing the heading inside the WKWebView viewport. This exercises the loaded DOM without depending on WebKit heading exposure in the driver tree. Android additionally checks the native accessibility text. |
| Double tap | The first two v4.4.2 methods returned `xctest_double_tap` and `axe_serve_double_tap` and the final counter was `Clicks: 4 · Long: 1 · Double: 0`. The AXe serve branch adds command round-trip latency to its requested interval. The harness now tries its minimum 50 ms interval with 25 ms holds as a third attempt and still requires exactly one double callback. The receipt establishes missed recognition with those two input paths. Whether the shorter interval works on iOS 26.5 remains open. [Pinned driver](https://github.com/ui-test-actions/ui-test-actions/blob/8d1fdc28f271bcc12778255d803723ab76a0c033/ios_axe.py#L1075-L1102), [upstream issue #77](https://github.com/ui-test-actions/ui-test-actions/issues/77). |

## Web samples and Wasm test link

[Run 47146770146](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/47146770146), attempt 1, revision `975fb476b2219ba95b411a9101e0da53ce038a42`. Safari 27.2 job `144402067009` reported a 1024 × 674 canvas and no collected JavaScript errors. The probe installed error listeners after navigation. Kotlin/JS never produced a measurable `home.entry.Button` in 45.315 s. Kotlin/Wasm exposed the button and completed navigation in 2.305 s. Linux job `144396828267` exposed the button and completed navigation for both bundles in Chrome and Firefox. Its `cross-browser-linux-1` artifact (`15748885536`) contains the Kotlin/JS page referencing `skiko.js`, alongside the actual `skiko.mjs` assets. Kotlin/JS now loads only `web.js` and calls `ComposeViewport` directly with accessibility enabled. Compose already waits for Skiko readiness. The timeout's Safari-specific cause and the updated bundle's behavior remain unverified. [Compose entry points](https://kotlinlang.org/docs/multiplatform/compose-multiplatform-entry-points.html), [Skiko bundling change](https://kotlinlang.org/docs/multiplatform/whats-new-compose-190.html#skiko-js-is-no-longer-needed).

[Run 47153015720](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/47153015720), attempt 1, job `144419385287`, revision `d1de700d5850c013129fab3250d997cca92a8a17`, artifact `identity-linux-browser-junit-summary` (`15754620787`). Wasm resources assembled before the sample's test executable failed with Java heap exhaustion in Wasm IR code generation. The mitigation switches that one development test link to whole-program dead code elimination before code generation. All source sets, resources and tests remain wired. Peak memory and the Wasm test count need a fresh run.

## Verification

| Command | Exit | Result |
| --- | ---: | --- |
| `python3 -B showcase/generate_coverage.py` | 0 | 93 rows generated |
| `python3 -B showcase/automation/check_flows.py` | 0 | 33 mapped flows across 5 groups |
| `python3 -B showcase/automation/check_dispatch.py` | 0 | 4 documented releases, 3 workflow pins, 0 client checkouts |
| `python3 -B showcase/automation/check_coverage.py` | 0 | 93 rows, including 4 tablet rows, 0 errors |
| `python3 -B -m unittest discover -s showcase -p 'test_*.py'` | 0 | 29 tests passed |
| `git diff --check` | 0 | No whitespace errors |

No new iOS, Safari or Wasm runtime tests ran in this Linux worktree.

The first desktop attempt exited 75 before Gradle started. The host gate reported 8.5 GiB available against 13.3 GiB required with concurrent build reservations. Zero desktop tests ran in that attempt.

```sh
PATH="$HOME/.cargo/bin:$PATH" JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 vps-build run --profile normal --memory-gib 5 --label nativeCmpKit-task67 --max-wait 120 -- xvfb-run -a ./gradlew :sample:common:desktopTest :sample:desktop:jvmTest --max-workers=1 --no-parallel --no-configuration-cache --no-build-cache
```

The retry exited 0 after 3 minutes. Gradle executed all 203 actionable tasks. Fresh JUnit XML showed 47 tests across 15 suites for `:sample:common:desktopTest` and 1 test across 1 suite for `:sample:desktop:jvmTest`. Both suites reported zero failures, errors and skips. These were Linux desktop JVM tests under Xvfb.

```sh
PATH="$HOME/.cargo/bin:$PATH" JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 vps-build run --profile normal --memory-gib 5 --label nativeCmpKit-task67 --max-wait 360 -- xvfb-run -a ./gradlew :sample:common:desktopTest :sample:desktop:jvmTest --max-workers=1 --no-parallel --no-configuration-cache --no-build-cache --rerun
```
