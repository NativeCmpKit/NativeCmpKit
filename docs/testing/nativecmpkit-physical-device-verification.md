# NativeCmpKit physical-device qualification (NC-P0-06)

Qualify one immutable integration candidate in one coordinated hardware session.
Prestage builds, accounts and fixtures. Run the current Android phone, Android
tablet, iPhone and iPad together, with compatibility units for the OS branches
the four primary devices cannot supply. Record unavailable rows as blocked and
retain each issue's original acceptance requirements.

## Reserve the bench

| Device | OS and capabilities | Assignment |
| --- | --- | --- |
| Android phone | API 34+, rear camera and external camera activity | Full Android journey, process recreation, permissions, TalkBack and WebView |
| Android tablet | API 34+, camera, rotation and split screen | Repeat permissions, SAF, share, WebView and accessible controls at tablet widths |
| Android compatibility units | API 23, 28, 29, 30, 31 and 33 | Library minimum; legacy storage; scoped storage and background location; one-time grants and Settings; approximate location; notifications and native Photo Picker, respectively |
| iPhone | iOS 26.x, camera, Mail and Bluetooth | Compact modals, Liquid Glass, APNs, WKWebView and profiling |
| iPad | iPadOS 26.x, camera, regular width and native split/windowed modes | Popovers, window and bar ownership, VoiceOver and hardware keyboard |
| Apple compatibility iPhones | iOS 16.0 or 16.1, iOS 16.2–16.x, and pre-26 iOS 17+ (prefer 18.5–18.x for stock sample) | Legacy EventKit, calendar viewport branches, modern EventKit, pre-Liquid Glass, SF lookup and paired profiles |

Record actual device models, OS builds and size classes. Include the supported
library deployment floor when it differs from the sample, and the Material
date-picker branch if that floor predates iOS 16. Record the exact blocker if
the selected toolchain or dependencies cannot build/install at a required OS.

Stage before reserving bench time.

1. Prepare known UTF-8 text, PDF, image, corrupt/empty/oversized images and a
   large file for interrupted reads. Record byte counts and hashes. Stage copies
   in Android Downloads, external storage and a cloud Documents provider, and
   in On My iPhone/iPad, iCloud Drive and a third-party Files provider.
2. Set up Mail with a lab sender and recipient, a receiving Android app, a
   Bluetooth peripheral, an isolated LAN with Bonjour observation, and an
   APNs-enabled development app and separately signed no-entitlement control.
   Prepare clean permission variants, manifest/key-omission controls and
   modern/legacy Android target SDKs as each OS permits. Record merged
   manifests, built Info.plist and entitlements. Use only synthetic content.
3. Prepare a trusted HTTPS fixture with two origins, distinct titles,
   same-/cross-origin redirects, header and cookie echo, slow and failing
   responses, Unicode inline HTML with relative assets, a playsinline video,
   and separate capture-file-input and getUserMedia pages. Pin its revision and
   expected requests.
4. Use the stock sample for visible flows. Prestage a development-signed host
   pinned to the candidate for rows that need custom settings, counters,
   callback substitution, off-main calls, fault injection or owner replacement.
   Log request ID, Activity/process or scene/window identity, event timestamps,
   native/public state, callback counts and file ownership. Record host source
   hash and configuration. Install focused native test fixtures for injected
   scenarios and use Instruments for Apple device measurements.

## Build and install

Use an authorized build machine, installed JDK 17, the pinned Gradle wrapper,
Android SDK `platforms;android-37.0`, and project-compatible Xcode. Record
`git rev-parse HEAD`, `java -version`, `./gradlew --version` and
`xcodebuild -version`. Build each variant once and install the matching binary
on each eligible device.

### Android

Enable USB debugging and identify each physical unit with `adb devices -l`.
Set `android_serial` locally for the selected unit. Omit serials from the
shared receipt.

```sh
./gradlew :sample:android:assembleDebug --max-workers=2 --no-configuration-cache
set -- sample/android/build/outputs/apk/debug/*.apk
test "$#" -eq 1 && test -f "$1" || exit 1
shasum -a 256 "$1"
adb -s "$android_serial" shell getprop ro.build.version.sdk
adb -s "$android_serial" shell dumpsys webviewupdate
adb -s "$android_serial" install -r "$1"
adb -s "$android_serial" shell am start -W \
  -n io.github.apdelrahman1911.nativecmpkit.sample/.MainActivity
```

The sample requires API 24. On API 23 use the focused APK whose merged
manifest permits API 23 and launch its recorded component. For a fresh system
prompt, reset the owned app or use a fresh test application ID and verify
the initial OS state. Preserve state between grant and restoration.

### iPhone and iPad

Pair each device in Xcode, enable Developer Mode and select an authorized
development signing team. Open `sample/ios/NativeCmpKit.xcodeproj`, select the
**NativeCmpKit** scheme and physical destination, and use **Product → Run**
with the **Debug** configuration. Xcode runs
`:sample:common:embedAndSignAppleFrameworkForXcode`. Verify physical launch
and record the built app hash and bundle ID
(`io.github.apdelrahman1911.nativecmpkit.sample` for the stock app).
The checked-in app target sets 18.5. Use a compatible focused host below 18.5
and retain its deployment setting, framework link and device launch evidence.
Keep signing changes and material local.

## Permissions and lifecycle

Run applicable current rows at default settings on each primary device before
changing traits. Log the exact prompts, statuses, callback stages and counts.

| Check | Procedure and expected observation |
| --- | --- |
| P1 · Android location, refresh and precision · #19, #107, #113 | On API 23/29/30/31/33+, request fine alone, coarse alone, both, and foreground plus background on current and applicable legacy target variants. Start fresh, deny once and again, grant in Settings and resume. On API 31+ select Approximate and deny a precision upgrade. On API 30+ choose **Only this time**, background until expiry, resume or relaunch and check the stale grant clears. Request background with/without foreground, deny and grant via the actual Settings route on API 30+. Try disabled Location and a missing declaration separately. Record grant, precision and requestability. Revoke previously granted camera/location/notifications in Settings and return repeatedly, recording any OS process restart. Repeat with a batch and after owner disposal. On API 33+ test notification deny/allow; on API 34+ change selected media access and then grant all. |
| P2 · Android storage · #118 | On API 28 deny/grant the declared legacy permission and try the exact shared-storage operation. On API 29 test legacy and scoped target variants independently. On API 30+ try app-owned files and SAF with broad access absent, then with broad access enabled in the dedicated variant. Record actual access and verify normal app-scoped and SAF flows work without unrestricted storage. |
| P3 · Apple batching and capability · #20, #107, #113 | From clean states request camera+microphone, fine+coarse, foreground+background, Gallery+ReadImage, and Notification+RemoteNotification as individual batches. Try mixed grant/deny, repeated taps, empty batch, disposal and scene replacement. Require ordered prompts, one complete result map per accepted request and isolation of retired owners. Revoke an existing grant in Settings and verify the resumed snapshot. Compare reduced/full location and temporary precision, limited/full contacts, selected/all photos, and provisional/ephemeral notifications with OS state. Use an App Clip host for ephemeral authorization. |
| P4 · Apple Always upgrade · #21, #109, #113 | Reset Location, request background and choose **While Using**. Request **Always** again, test deferred prompt and upgrade through Settings followed by resume. Repeat with **Allow Once**, denial and restriction. Double-tap, relaunch from a callback, dispose while pending and use two helper owners. Record intermediate states, effective grant and callback order. The terminal result occurs once and late events cannot consume a newer request. |
| P5 · Apple Calendar · #22, #110 | On iOS 16 test legacy-key-only fresh grant, denial/restriction and Settings grant. On iOS 17+ start with WriteCalendar and choose write-only. Add a synthetic event and verify ReadCalendar stays denied. Request full access with ReadCalendar and verify both capabilities and readable events. Test missing keys independently, recording prompt and error/status. Attach the minimum deployment linker/install result. [Calendar scenarios](ios-calendar-permissions.md) |
| P6 · Apple Bluetooth and local network · #23, #111 | Enter without requesting and observe no prompt or Bonjour publication. Request explicitly, wait beyond 3 s, then allow/deny. Repeat with missing Bonjour declaration, inactive app, network unavailable, publish error, all three aliases and overlapping refresh/disposal. Check advertisement cleanup and distinguish timeouts from denial. For Bluetooth wait beyond 2 s, force instrumented Kotlin/Native GC, answer the prompt and repeat with power off, resetting/unsupported hardware where observable, reentrant/throwing callback and disposal. Retain delegate/scan/leak observations. |
| P7 · Apple APNs · #112 | On a signed host record Main-thread registration call counts and native AppDelegate callbacks. Try fresh permission, previously authorized launch, local then remote, denied and supported provisional/ephemeral modes. Repeat while registration is outstanding and with the no-entitlement control. Each successful explicit remote request initiates one registration; denied or passive status checks initiate zero. Keep authorization, APNs registration success/failure and optional delivery separate; redact the token. [APNs scenarios](ios-remote-notification-registration.md) |

## Camera, files and share

| Check | Procedure and expected observation |
| --- | --- |
| C1 · Android capture and restoration · #13, #76, #77, #80 | In **Camera Picker**, deny, grant in Settings, cancel and capture. Enable Developer options → **Don't keep activities**, launch the real external camera, capture and return. Compare Activity identities. Repeat with rotation and `adb -s "$android_serial" shell am kill <test-package>` while the external camera is foreground. Confirm original/restored PIDs differ before counting process death. Replay cancel with both restoration modes. Require one readable result for a restored capture, no stale URI, and cleanup confined to owned failed/cancelled output. Record any deliberately abandoned cache file separately. Swap the callback A→B in flight and require delivery to B only; verify explicit unavailable on the no-camera control. Restore the developer setting. |
| C2 · Apple capture and mobile thread ownership · #76, #77, #79, #80, #88 | Deny/grant, cancel, capture portrait/landscape and read the file; test Photos separately. Double-tap, swap callback A→B, relaunch from callback, throw from callback, launch over another modal, force GC while waiting and navigate away. Expect one active picker, no old delegate consuming a newer result and no orphaned modal. On both platforms profile real 12/48 MP captures where available, repeated capture, low storage/write failure, cache eviction and result lifetime; record latency, peak RSS and frame interruptions. Call supported camera/picker/saver/share and WebView evaluation entry points from Main and Default/IO as applicable, cancel before dispatch/after presentation/before callback, and require deterministic recovery. Run Apple Main Thread Checker. |
| F1 · Android SAF folders and limits · #45, #54, #55 | Pick and cancel a file in **File Picker**. In the host select ExternalStorageProvider, Downloads where selectable and an owned cloud tree via ACTION_OPEN_DOCUMENT_TREE. Check name, existence, directory flag and child bytes immediately and after process restart/device reboot, using KmpFile.createBookmark and KmpFile.fromBookmark. Release with KmpFile.releaseBookmark and separately revoke access at the provider, then verify denied/unavailable handling. Repeat for plain documents and sandbox-local files. Test null, -1, 0, 1, 2 and large multi-select limits, including changing the limit in composition, on native Photo Picker and ACTION_OPEN_DOCUMENT fallback. Export through **File Saver** and reopen provider bytes. |
| F2 · Apple Documents, Photos and exporter · #8, #44, #45, #54 | Pick local, iCloud and third-party files/folders. Read after callback, restore via bookmark after restart, try stale/denied access and verify scope balance across stream open/read/close. Export bytes, NSData, KmpFile and NSURL with ordinary, Unicode and separator-containing suggested names. Confirm applied safe name, unchanged source, exact output bytes and post-callback access. Cancel/swipe dismiss, try read-only/disk-full staging, cancel a slow NSItemProvider read and relaunch before its old completion. Expect no duplicate results or residual staging files. Use focused delegate fixtures for duplicate nonempty and empty-then-nonempty callbacks. Repeat the F1 limit set, checking public zero and the native unlimited sentinel separately. |
| F3 · Coil and sample export · #57, #100 | Decode a large provider image, cancel mid-read, inject decoder/encoder errors, revoke read access and try corrupt/empty/oversized input. Verify stream/scope release and repeat after replacing the file for the same cache key. Rapidly repeat export, navigate away during save and select hundreds of images. Check memory, lazy/bounded work and UI frame timing on both mobile platforms; compare bytes where applicable. |
| S1 · Chooser and Mail · #81, #150, PR #179 | In **Content Sharing**, dismiss the Android chooser before selection; send one/multiple files to the lab receiver and delay reading after selection. Verify readable hashes and the documented presentation/selection outcomes. On iPhone and iPad use rememberShareOutcomeLauncher for text, URL, single-file and multiple-file shares with distinctive subjects. Verify Mail subject, body/URL and attachment names, send to the owned mailbox and confirm receipt and attachment hashes. Repeat with null and empty subjects, cancel in chooser and Mail, and reopen. Record native completion and recipient receipt separately. On iPad include outside-tap popover dismissal. [Share subject scenarios](share-subject.md) |

## Web engines

| Check | Procedure and expected observation |
| --- | --- |
| W1 · Android WebView and WKWebView · #64, #66, #68, #70, #73, #74 | Log the actual provider. Run fail→success and fail→fail with offline and provisional DNS/TLS cases; errors must match the active request. Load redirect and verify final URL/title/content/history. Restore URL, inline HTML, navigator-only and null-URL state; check visible content and count form/one-time requests so accidental resubmissions are observable. Stop a slow load and verify recovery, recording UI state and server disconnect independently. Compare state/navigator headers on same-/cross-origin redirects, links and assets; test Unicode inline HTML with base URL. Compare cookie query with actual headers for host/domain/subdomain, /foo vs /foobar, duplicate names, Secure and expiry. On iPhone and iPad try all captureBackPresses/settings pairs and swipe back/forward at creation, mutation, URL load and recomposition. On iPhone play the inline video with initial setting true/false, change while mounted, then remount; verify creation-only behavior, onCreated and delegate continuity. [WebView scenarios](webview-content-policy.md) |
| W2 · WKWebView camera · #168 | In the same mounted view activate capture file input and separately getUserMedia using the HTTPS fixture. Deny then grant app/origin requests, cancel, capture, background/resume, and repeat on iPad in split/windowed mode. Use Safari on the same hardware as a control. Record JS result/exception, navigation callbacks, visible document and whether the capture UI or owning WebView disappeared. |
| W3 · iOS Safari downloads · #49 | Repeat small/large web-saver downloads on iPhone and iPad, also with tab changes and backgrounding. Reopen in Files and verify bytes. Record Blob URL retention/cleanup and distinguish initiation from completed downloads. Run desktop browser and JS/Wasm portions independently. |

## Native UI and accessibility

1. At default traits, use Home search to find each sample screen and return
   to Home after completing it. Compare the same journey on phone and tablet.
2. Switch system appearance to Dark Mode while each relevant control is
   visible. Check readable normal/disabled content, icon tint, native bars,
   alerts/sheets and navigation after the appearance change.
3. Set Arabic as the primary language and verify the actual app direction.
   Supply an Arabic label/search fixture in the focused host where the sample
   uses English strings. Check leading/trailing order, back direction, menu
   and sheet alignment, text input, and horizontal/vertical scroll.
4. On Apple enable VoiceOver and select the largest Accessibility text size.
   On Android enable TalkBack and set Font size and Display size to maximum.
   Repeat portrait and landscape, and tablet split-window widths. Check
   clipping, scroll reachability, focus, native safe areas and hit targets.
   Record the actual OS settings for each attempt.

| Check | Procedure and expected observation |
| --- | --- |
| U1 · Alerts, sheets and popovers · #37, #165, PR #180 / #29 | In **Adaptive Alert Dialog** use **Show Alert Dialog** → **Cancel**; the alert closes, controls become usable and **Enter Name** stays closed. Repeat with **Ok**, then open **Show Text Field Dialog** independently. **Show Progress Dialog** displays a Material spinner/message or UIKit message and **Close**; verify focus and dismissal. On compact iPhone use **Show ActionSheet**, check native Cancel and separately select Cancel/primary action with exactly one corresponding callback. On iPad use default, attached ViewRect, active BarButton, omitted and detached anchors through both public alert entry points. Rotate portrait→landscape→portrait and resize using real Split View/windowing while open. Record points, size classes, source movement and centered/no-arrow fallback where UIKit uses a popover. Try outside tap, explicit action, parent replacement, programmatic disposal and immediate reopen. For sheets also exercise show/hide/drag, partial detents, Hidden/Expanded veto, disposal during animation and reentry. |
| U2 · Bars and toolbar · #32, #33, #37, #129, #167 | Leave bars stable several seconds, rotate repeatedly, resize a real iPad window, change Dynamic Type, large title, keyboard and scroll edge. Add/remove bars and open a second scene with distinct insets. Push/pop different/no bars, cancel and complete interactive back, vary alpha/clipping and nest scaffolds. Check new heights/insets, bar ownership and focus order. Test empty/populated iosItems, expanded changes and simultaneous bottom bar on pre-26/26+; count toolbar content invocations. Compare selected/unselected tab tints and top-bar title/button colors on both branches. |
| U3 · Screen readers and symbols · #35, #97, #98, #133 | Traverse decorative/labeled CupertinoIcon and decoration inside a labeled button. Expect decorative silence, a single image label, no private-use glyph speech and working button action. Traverse AdaptiveSlider, AdaptiveSwitch and native bars with meaningful labels/state/value/order. Adjust/toggle with real gestures; on iOS 26+ also use Switch Control and hardware keyboard. Check disabled/read-only, one callback per legal action and full track/44 pt targets where constraints permit. Try steps 0/1/3/negative, negative/nonzero ranges, endpoints, drag, tap and RTL on both iOS branches. On oldest/current applicable iOS look up representative/newest and deliberately missing SF names; exercise the caller's fallback. Retain glyph alignment/tint screenshots at default and large text sizes. |
| U4 · Calendar, time and range · #27, #122, #159 | On iPhone/iPad switch Gregorian, Buddhist, Japanese and Hebrew device calendars. Check selected/displayed dates, month, bounds and range across era/leap-month edges and UTC, UTC−12, UTC+14 and DST transition dates. Try 12h/24h OS settings with each is24Hour value, several locales, VoiceOver time readout and saved state restoration. Exercise real viewport changes on 16.0/16.1 and 16.2+, rule/bound changes, disabled gaps and disposal with a queued update. Profile one day, one year and full-range selection with baseline/candidate Instruments captures on older/current iPhones. [Range scenarios](ios-range-highlighting.md) |
| U5 · Dropdown, visual controls, FAB and effects · #131, #138, #141, #142, #161, #162 | Open dropdown, outside tap, select, set expanded=false and reopen quickly in a moved/nested controller; count callbacks and exercise VoiceOver. Try distinctive colors/shape/padding/thumb and supplied interaction source on both iOS branches. Update internal FAB items/main item while expanded and collapsed, including empty list, tap through unused area, rotate with bars, and verify safe areas, RTL and accessible actions. For drag effects do press→release→press, interrupt tap animation, sustain updates then change bounds or dispose; capture active jobs and frame times. Inject CoreGraphics color-space/context/image failures and invalid dimensions, then profile repeated conversions with Instruments/GC. Trace 100 Liquid buttons with and without highlights, Dark Mode, scrolling, reduced motion/transparency, and fallback backdrop on older/current Apple devices; retain matched allocation, CPU/GPU frame and overdraw traces. |

## Issue coverage and session receipt

The 68 open issues observed on 2026-12-02 were checked against the
[roadmap acceptance criteria](../roadmap/backlog.json) and
[resolution records](../development/resolutions/). The numbered procedures
cover the mobile hardware portion. #3 consumes these results as part of its
broader platform and consumer gate. #29 is closed in the issue tracker and its
popover scenarios remain here for PR #180 regression coverage.

Independent work remains for packaging/architecture/trust (#2/#38/#40);
browser and desktop host verification (#48/#52/#58/#69/#75/#84/#85);
feature scope (#166/#169); and browser/desktop zoom reproduction (#170).
Desktop and browser portions of shared findings require their own evidence.
[Upstream dispositions](../development/upstream-issue-dispositions-20261202.md)

Record each scenario/device/variant separately with actual commands, exit
codes, counts and artifacts. Include sanitized logs, callback traces,
provider hashes, accessibility transcripts, screenshots or profiling traces.
Preserve failures against their original revision and repeat affected rows
after a fix. Restore settings and remove synthetic data when done.

### Markdown receipt

```markdown
| Candidate SHA | UTC date | Tools | Host/fixture SHA |
| --- | --- | --- | --- |
| | | | |

| Check/issues | Scenario | Device/OS build | App ID/binary hash | Commands/exit codes | Settings/steps | Expected | Actual/callback counts | Artifacts | Disposition |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| | | | | | | | | | |

Planned __ · Executed __ · Passed __ · Failed __ · Blocked __ · Skipped __
```

### JSON receipt

Use one attempt per execution or planned unavailable case. Executed equals
passed plus failed. Planned equals executed plus blocked plus skipped.

```json
{
  "candidate": "<git SHA>",
  "sessionUtc": "<ISO-8601 UTC>",
  "tools": {"java": "", "gradle": "", "xcode": "", "androidSdk": ""},
  "attempts": [{
    "check": "S1",
    "issues": [81, 150],
    "scenario": "Mail single-file subject and recipient bytes",
    "device": {"model": "", "formFactor": "iPad", "osBuild": ""},
    "app": {"id": "", "binarySha256": "", "hostSourceSha": "", "variant": ""},
    "fixtureSha": "",
    "settings": {"providerOrEngine": "", "locale": "", "orientation": "", "windowWidthPt": null, "textScale": ""},
    "commands": [],
    "steps": [],
    "expected": "",
    "observed": "",
    "callbackCounts": {},
    "artifacts": [],
    "status": "blocked",
    "reason": "Example placeholder pending hardware execution"
  }],
  "totals": {"planned": 1, "executed": 0, "passed": 0, "failed": 0, "blocked": 1, "skipped": 0}
}
```
