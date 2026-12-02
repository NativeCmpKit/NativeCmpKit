# Showcase port and UI Test Actions qualification

TASK-05 covers NC-P1-05, NC-P1-06, #100 and #165 on the migration baseline
`814f2d7961ef2f520f72f445776144270c0d680e`. The Showcase implementation came
from `a3e0254ce620387cee3cb9253905e794d0170240`, including the iOS second-page
WebView change at `a738db298`. The sample uses
`io.github.apdelrahman1911.nativecmpkit.sample` on Android and iOS and keeps
the `NativeCmpKit` framework and its existing bundle identifier. The shared
Xcode scheme builds the migrated target.

## Sample and evidence

- The Home index filters titles, descriptions and route names. Route tags,
  labelled UIKit actions and separate dismissal readouts let clients identify
  controls and observe the effect of interacting with them. The catalog adds
  Geo Maths, Liquid Glass and Known Limitations, and exercises the variants
  of adaptive controls, sheets, toolbars and WebView navigation.
- The image work from `264c287eec0a058a712fce63abed90a7cc1fa566` supplies the
  shared semaphore, EXIF-aware render plan, bounded encoders and cache-free
  picker previews. The migrated sample keeps its bounded library read,
  selection-generation guard and typed file-saver events. Previews and export
  use at most 8 MiB of encoded input, four million decoded pixels, 4,096 pixels
  per source edge and a 512-pixel output edge. A picker selection retains up
  to 200 file handles and opens previews as lazy rows enter composition.
  The mobile and browser measurements required by the issue remain open.
  [#100 acceptance criteria](https://github.com/NativeCmpKit/NativeCmpKit/issues/100)
- The new progress alert uses the Material text slot and exposes indeterminate
  progress semantics. On iOS, the example explicitly presents the native
  waiting message and a Close action. The UIKit alert API uses text and button
  descriptors. Both presentations update the dismissal readout.
  [#165 platform assessment](https://github.com/NativeCmpKit/NativeCmpKit/issues/165)
- The coverage contract starts with fresh execution states for the migrated
  revision. The 521 screenshots and historical hosted verdicts remain on the
  source branch. The Python drivers accept a live session and record screenshots
  and functional assertions separately. Synthetic picker fixtures are under
  `showcase/fixtures`.

## UI Test Actions pin comparison

Pins below are the peeled commit SHAs from the annotated upstream tags. The
existing standalone sample profiles in `build-native-libs.yml` still use
v4.2.4 for ordinary journeys and v4.4.0 for the selected XCTest backend.
The ported Showcase client targets the historical Showcase runner's v4.4.2
contract. Use the same pin for client and server in each qualification run.

| Release | Commit | Relevant change and qualification |
| --- | --- | --- |
| [v4.2.4](https://github.com/ui-test-actions/ui-test-actions/releases/tag/v4.2.4) | `ba613cfd496c4bac706ce012fa6f0672e6cb7890` | Adds iOS double-tap routing with timed fallback, XCTest visibility for remote picker and share windows, and camera-session recovery. The historical Showcase observed remaining iPad sheet and double-tap gaps. |
| [v4.4.0](https://github.com/ui-test-actions/ui-test-actions/releases/tag/v4.4.0) | `fc67fd7fbd1b89953f3eccd76a2871fe3f50e157` | Adds more resilient iOS status and find retries, restores SpringBoard-anchored XCTest taps for externally launched app content, preserves direct modal taps, and adds Linux AT-SPI semantic click for Compose/Swing. The legacy phone and tablet suites at this pin are comparator evidence. |
| [v4.4.2](https://github.com/ui-test-actions/ui-test-actions/releases/tag/v4.4.2) | `8d1fdc28f271bcc12778255d803723ab76a0c033` | Includes the intervening v4.4.1 outside-tap correction and adds macOS WebKit clipping and accessibility lifetime fixes. The legacy probe `46353388720` passed the share flow with its outside-bounds tap and still observed AXe double-tap fallback. |
| [v4.5.3](https://github.com/ui-test-actions/ui-test-actions/releases/tag/v4.5.3) | `1ff0a4755b6907217f34b7c2977138bc9cb8ed08` | Highest stable tag observed on 2026-12-02. Accepts masked iOS Compose fields with unverified text readback and retries unreadable pre-insert snapshots. The release's simulator tests cover its own fixture. Qualification against this Showcase is pending. |

For a pin change, run the matching server and SDK on the same app revision and
device before and after the update. Record the selected backend, driver method
and UI assertion for iOS double-tap, alert and share-sheet dismissal, photo and
document selection, and secure input. Recheck lost-response recovery and
session liveness before opening the next surface. Preserve each run, attempt,
job, artifact and SDK SHA. The historical findings for the XCTest fallback,
outside tap and session lock stay with their original run.
[Historical Showcase qualification](https://github.com/NativeCmpKit/NativeCmpKit/blob/a3e0254ce620387cee3cb9253905e794d0170240/showcase/evidence/reports/ui-test-actions-limitations.md)

## Coverage expansion checklist

- [ ] Android phone and tablet, plus iPhone and iPad. Run Home search and
  navigation, modal veto and dismissal, exact menu labels, bar items, and
  picker/share journeys using each supported device class. Verify the Cupertino
  font asset path in the Android APK and check glyph rendering on an emulator.
- [ ] RTL and Arabic. Set the OS locale and direction, include a localized
  search fixture, and verify the back icon, leading and trailing items, menu
  order, sheet alignment, form inputs and list scrolling. Record fallbacks
  when demo strings remain English.
- [ ] Dark mode. Switch system appearance at runtime. Inspect text, disabled
  controls, native bars, icons, dialog/sheet content and both WebView pages.
- [ ] Dynamic Type and font scaling. Exercise supported accessibility sizes on
  iOS and Android. Verify clipping, scrolling, focus, hit targets, and the
  visibility of progress and dismiss controls.
- [ ] Desktop. Use a real window and verify Home, keyboard navigation, the
  Material spinner, file picker and saver, and JavaFX WebView navigation.
  Record unsupported camera and permission surfaces as such.
- [ ] Web. Run JS and Wasm separately in a real browser. Verify Home and modal
  flows, bounded image selection, browser download-request status, and iframe
  constraints for page navigation, cookies and script evaluation.
- [ ] Image export. Cover valid, empty, corrupt, revoked, oversized and
  rotated inputs, encoder failure, rapid taps and navigation away. Capture peak
  memory and UI responsiveness during a multi-image selection on Android, iOS,
  desktop JVM and supported browsers. Record exact OS, runtime and input sizes.

## Verification commands

The port source revision is `bddb70c324231a55fe9d990e9f1be3a6b49df254`. Run the
commands from the repository root. The local Gradle checks use JDK 17 and Rust
1.98.0 on Linux x86-64.

| Command | Exit | Result |
| --- | --- | --- |
| `python3 -B scripts/development/verify_namespace.py` | 0 | 1,860 active files, 0 findings |
| `PYTHONPATH=scripts/development:tests/consumer python3 -B -m unittest test_current_identity test_gradle_module_identity test_nav_sample_contracts test_verify_native_test_results` | 0 | 45 tests passed |
| `python3 -B -m unittest discover -s showcase` | 0 | 6 tests passed |
| `python3 -B showcase/generate_coverage.py` | 0 | 89 rows, 2 generated files reproduced byte-for-byte |
| `python3 -B showcase/automation/check_coverage.py` | 0 | 89 rows, 4 tablet rows, 0 errors |
| `python3 -B showcase/automation/check_flows.py` | 0 | 31 executable and 2 blocked flow definitions, 33 mappings |
| `python3 -B showcase/automation/check_dispatch.py --client-dir "$UITA_CLIENT"` | 0 | 4 release SHAs, 2 workflow pins, 1 checked-out v4.4.2 SDK |
| `python3 -B showcase/audit_public_api.py` | 0 | 1,057 candidate declarations across 11 source modules |
| `vps-build run --profile light --label nativecmpkit-task05-android-apk -- ./gradlew :sample:android:assembleDebug --max-workers=1 --no-configuration-cache` | 0 | Android compile and debug APK packaging. Zero device tests. |

The requested desktop selector `:sample:desktop:compileKotlinDesktop` is
absent in the migrated repository. The original Gradle invocation exited 1
at task selection. The desktop application declares a JVM target and exposes
`:sample:desktop:compileKotlinJvm`.

```sh
vps-build run --profile light --label nativecmpkit-task05-committed-desktop -- \
  xvfb-run -a ./gradlew :sample:common:desktopTest :sample:desktop:compileKotlinJvm \
  --max-workers=1 --no-configuration-cache
```

Exit 0. Gradle executed both requested verification tasks with the corrected
selector. The desktop test XML reported 39 executed tests from 12 suites,
with zero failures, errors or skipped tests. The JVM Compose host exercised
Home search through navigation and the progress alert through dismissal.
The other desktop tests include bounded Skia encoding, EXIF orientation,
preview cache policy and shared queue cancellation.

The debug APK `sample/android/build/outputs/apk/debug/android-debug.apk` has
SHA-256 `ba8543a26f5749f9473fdf60712ed3c194aaf264db2bc67fbe5b99a21c7473e4`.
ZIP inspection matched the Cupertino font, MIT notice and provenance against
their sources. The font is at
`assets/composeResources/io.github.apdelrahman1911.nativecmpkit.nativecmpkit_cupertino_icons.generated.resources/font/sf_symbols.ttf`
with SHA-256 `67c44fe9183b002e79dde7f6977e2988661c9a3e4a3c5fce968787efdbed823c`.
The APK was built with the library project dependency and its standard resource
packaging. Glyph rendering, published AAR consumption and live mobile and
browser journeys remain outside this local evidence.
