# Browser zoom and focus verification · 2026-12-03

[NativeCmpKit #170](https://github.com/NativeCmpKit/NativeCmpKit/issues/170) tracks a report of a stale view and incorrect mouse targets after zooming. The [upstream report](https://github.com/MohamedRejeb/Calf/issues/72) leaves the original host ambiguous.

Baseline commit `aea0728a98953cffefab4c0529da3f99ed57cfdb`. Browser runtime is Chrome for Testing `153.0.8010.12` on Linux x86-64.

## Coordinate ownership

Both browser samples mount `ComposeViewport("composeApp")`. The JS and WasmJS WebView adapters delegate to Compose 1.12.0's `WebElementView`. Compose divides layout coordinates by its density and applies CSS bounds to the interop wrapper. `BrowserWebViewOwner` creates the frame, handles its content and lifecycle, and fills the wrapper. It has no independent position, density, resize or focus handler.

Pinned Compose initializes its scene density from `window.devicePixelRatio` when mounting the viewport. Its resolution media listener schedules resize work. Canvas backing size and mouse-coordinate conversion both use the stored density. A changed browser DPR and a changed canvas backing scale therefore need separate observations. In a standalone Chromium canvas probe, trusted mouse input at the same point in authored coordinates (`40,48`) produced `offsetX/offsetY` of approximately `32.4,38.2`, `40,48`, `50,60` and `80,96` under CSS zoom. The canvas was the browser hit target at each level. Compose's mouse handler uses those offsets directly after multiplying by the stored density.

## Reproduction

Four shared `BrowserWebViewCompositionTest` cases mount the public WebView at an offset from the bottom-right of a Compose viewport. At 80%, 100%, 125% and 200%, it checks the iframe bounds relative to the canvas, Chromium's iframe hit target, a coordinate-driven Compose click, focus handoff to and from an iframe input, and disposal. Each case repeats the same pointer check after removing the iframe and compares the Compose targets. CSS zoom and tab zoom each start with a fresh viewport. The standard test applies container CSS zoom. An optional loopback-only Chrome extension drives actual tab zoom and confirms the new DPR before testing the same mounted frame. Actual browser zoom leaves DOM coordinates in CSS pixels, so the native zoom pass uses the unscaled CSS box as its reference.

On Linux, point `CHROME_BIN` at a wrapper around Chrome for Testing that loads the unpacked driver. The verification host runs as root and needs `--no-sandbox` for those disposable browser processes. Run Gradle from this worktree with JDK 17.

```sh
#!/bin/sh
exec /opt/pocketdesktop-testing/chromium/chrome \
  --no-sandbox --remote-debugging-port=0 --window-size=1280,900 \
  --use-gl=angle --use-angle=swiftshader --enable-unsafe-swiftshader \
  --load-extension=/absolute/path/to/nativecmpkit-webview/src/webTest/browser-zoom-driver "$@"
```

```sh
vps-build status
vps-build run --profile normal --memory-gib 5 --label nativecmpkit-task32 -- \
  ./gradlew :nativecmpkit-webview:jsBrowserTest :nativecmpkit-webview:wasmJsBrowserTest \
  '-Dorg.gradle.jvmargs=-Xmx2048m -XX:MaxMetaspaceSize=768m -Dfile.encoding=UTF-8' \
  --max-workers=1 --no-configuration-cache --continue
python3 -B scripts/development/verify_namespace.py
```

The native pass prints a `WebView page zoom` line per level with browser DPR, canvas backing/CSS width, overlay presence and the Compose target reached by the pointer. Verify all four levels with and without the overlay for each target in addition to the test result.

## Findings

Both JS and WasmJS passed all four new cases. At every zoom level the iframe stayed aligned with the Compose layout box, the browser hit the iframe at the expected CSS coordinates, and the same iframe and input kept focus through zoom and resize. The test handed focus back to the canvas and checked the WebView owner and DOM node were released once when the iframe was removed.

| Zoom | Observed tab DPR | Canvas backing / CSS width at tab zoom | Compose hit at CSS zoom | Compose hit at tab zoom |
| --- | ---: | ---: | --- | --- |
| 80% | 0.800000011920929 | 288 / 287.9883 | Primary | Primary |
| 100% | 1 | 304 / 304 | Primary | Primary |
| 125% | 1.25 | 288 / 288 | Primary | Primary |
| 200% | 2 | 272 / 272 | Secondary | Neither |

The pointer outcome was identical with and without the iframe on both backends. At 200% CSS zoom, Chromium reported offsets of `80,96` for the intended `40,48` point; the unchanged Compose mouse conversion routed that event to the second control. At 200% tab zoom, the constructed event in Karma reported `14,16`, which hit neither control. The standalone Chromium probe used trusted CDP input and reported approximately `40,48` at each actual tab zoom level. The Karma result establishes parity with Compose alone for the constructed input. Trusted input into a full Compose sample at actual tab zoom remains unverified.

At 200% tab zoom the canvas kept a one-pixel backing store per CSS pixel even though the browser DPR was 2. This is consistent with the pinned Compose viewport's mount-time density and its resize logic. The DOM iframe aligned independently of that canvas backing scale. The change is test-only because the observed pointer differences and canvas backing scale reproduced without the WebView.

## Executed tests

The full run, including the four new cases and three existing content-policy acceptance cases on each backend, exited 1. The same existing `BrowserSandboxSecurityTest.popupOptInRetainsIsolationRatherThanAllowingPopupEscape` case failed on both. Chromium reported `SecurityError` for the trusted popup control's opener DOM and storage accesses, where the test expected both accesses to succeed. The browser launcher never changes sandbox policy. A separate driver-free confirmation was queued but could not enter the VPS build gate during the check.

| Target | Executed | Passed | Failed | Skipped | New zoom cases passed | Existing content-policy cases passed |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `jsBrowserTest` | 59 | 58 | 1 | 0 | 4 | 3 |
| `wasmJsBrowserTest` | 59 | 58 | 1 | 0 | 4 | 3 |

`vps-build status` exited 0. The first normal-profile request was replaced before admission to reserve the project's extra GiB of memory. The first admitted run without `--continue` exited 1 after 56 JS cases (54 passes, one popup failure and one matrix timeout), with zero WasmJS cases executed. Two diagnostic runs with `--continue` ran 59 cases per backend and exited 1 while the shared fixture was being split and adjusted for Wasm's cross-realm DOM types. The table reports the final source and run. The namespace audit exited 0 with 1,921 active source/configuration files and zero findings.

JUnit XML from the final run and the Gradle log were retained outside the worktree. The independent packaged consumer, Firefox, Safari and the original 2024 host remain outside this verification.
