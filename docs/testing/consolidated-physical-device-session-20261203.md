# Consolidated Physical-Device Acceptance Session Dossier · 2026-12-03

Run this session on one immutable main candidate. The [open-issue reconciliation](../development/backlog-reconciliation-20261203.md#issue-matrix)
originally assigned 15 issues to the physical bench; after post-merge cross-browser
and strict browser-icon qualification on `main` (`11ab46064` / `9e0fe5aef`), **#49**
(iOS Safari download) and **#97** (TalkBack/VoiceOver semantics) also graduate to
physical-only acceptance (**17 physical-device issues total**). The row IDs reuse the
[existing device qualification guide](nativecmpkit-physical-device-verification.md)
where the scenarios overlap. D1 adds the desktop MIME acceptance, W3 adds physical
iOS Safari Blob downloads, and A1 adds screen-reader verification for `CupertinoIcon`.
Execute only the issue IDs listed for each row below. Parts of the previous guide that
cover open automated gaps remain with their owning verification work.

## Bench and prestaging

| Inventory | Required configuration |
| --- | --- |
| Current Android phone and tablet | Physical API 34+ units with working camera and a resolvable external capture activity. Use the phone for all current permission/camera cases and repeat applicable rows on the tablet. Record OS build, target SDK, camera package, permission-controller behavior and any OS process restart. |
| Android compatibility units | Physical API 23, 28, 29, 30, 31 and 33. API 23/29/30/31/33+ cover location branches, API 28 covers legacy storage, API 29 covers both legacy/scoped variants, API 30 covers one-time authorization and Settings, API 31 covers approximate location, and API 33+ covers the notification grant/revocation path. Prestage current and compatible legacy target variants plus a missing-location-declaration control. The stock sample floor is API 24. |
| iPhone and iPad | iOS/iPadOS 26.x with current OS builds. Use a camera-capable iPhone and camera-capable iPad with regular width, split/windowed mode, Photos, and Files. Include working iCloud and a third-party Files provider, a lab App Clip when testing ephemeral authorization, a controlled BLE peripheral, an isolated LAN and an APNs-enabled development app plus a no-APNs-entitlement control. |
| Pre-26 Apple compatibility | Keep iPhone slots for iOS 16.0/16.1, iOS 16.2–16.x and iOS 18.5–18.x. Below 18.5 use a focused, development-signed host with an eligible deployment floor. The iOS 18.5 unit supplies the pre-26 modern EventKit branch and can install the stock sample. The iOS 16 slots support the baseline guide's legacy coverage; execute only applicable rows below and report missing runtime/host compatibility explicitly. |
| Desktop monitors and hosts | One physical Mac with supported macOS 26.x and an active AppKit desktop, one Windows 11 x64 system with an active Windows desktop, and one Linux workstation with an actual Wayland session, XWayland where applicable, and a separately logged-in X11 session. Each needs a physical display. Record OS build/architecture, desktop toolkit and chooser backend. On Linux record the compositor, portal frontend/backend, and whether each app surface is Wayland or XWayland. |

Stage before the hardware booking.

1. Freeze the candidate, application variants and fixture revisions. Record
   `git rev-parse HEAD`, `java -version`, `./gradlew --version`, SDK build-tools and
   `xcodebuild -version`. Use JDK 17, the pinned wrapper and the pinned Rust
   toolchain for desktop JNI. Preserve the built manifest, Info.plist,
   bundle ID, deployment target and entitlement evidence for each variant.
2. Stage a readable UTF-8 file, PDF, valid AVIF/HEIC/HEIF, PNG, JPEG, decoy TXT,
   and large synthetic provider file. Record names, exact bytes and SHA-256.
   Place copies in owned Files providers, desktop folders and Android shared
   storage. Configure a disposable write-refusal or constrained staging fixture
   for Apple export. Keep expected names and hashes for bytes, NSData, KmpFile
   and NSURL inputs before the session.
3. Stage focused apps for old SDKs, configured and omitted permission
   declarations, explicit Events/Bonjour/APNs variants, request counters,
   callback/reentry logging, native exporter input shapes and custom desktop
   MIME controls. Each manifest or signing change is a separately hashed
   test binary. Keep signing material and device identifiers local.
4. Stage an owned, trusted HTTPS fixture with file-input camera capture and
   separate `getUserMedia` routes, request/error logs and visible in-page state.
   Pin its origin and revision. Give each app, provider and OS scenario a
   fixture ID and a writable receipt destination.

## Build and install

Use an authorized build host and the frozen checkout. Record the actual
commands, status and checksums. When installing a hosted artifact, also record
its producing run, attempt, job and artifact ID.

### Android

Set `android_serial` locally from `adb devices -l`. Build and install the stock
debug APK where API 24+ and target restrictions permit.

```sh
sdkmanager 'platforms;android-37.0'
adb devices -l
./gradlew :sample:android:assembleDebug --max-workers=2 --no-configuration-cache
set -- sample/android/build/outputs/apk/debug/*.apk
test "$#" -eq 1 && test -f "$1" || exit 1
shasum -a 256 "$1"
adb -s "${android_serial:?}" shell getprop ro.build.version.sdk
adb -s "$android_serial" shell getprop ro.build.fingerprint
adb -s "$android_serial" shell dumpsys webviewupdate
adb -s "$android_serial" install -r "$1"
adb -s "$android_serial" shell am start -W \
  -n io.github.apdelrahman1911.nativecmpkit.sample/.MainActivity
```

For an admitted focused APK, set `focused_apk` to its exact path and
`focused_component` to its manifest's package/activity. Confirm Variant,
min/target SDK and declarations before installation. On API 23, and for
legacy/missing-declaration/all-files controls, use this path. Use clean
application IDs or reset owned app state before fresh requests. Preserve
state from grant through revocation, expiry and resume.

```sh
apkanalyzer manifest print "${focused_apk:?}"
shasum -a 256 "$focused_apk"
adb -s "${android_serial:?}" install -r "$focused_apk"
adb -s "$android_serial" shell am start -W -n "${focused_component:?}"
```

### iPhone and iPad

Pair each device, enable Developer Mode, and configure the local signing team
in Xcode. Set `ios_device` to the paired physical destination identifier and
`ios_team` to the authorized development team. The stock project invokes
`:sample:common:embedAndSignAppleFrameworkForXcode`. Build on a Mac that
supports the target device OS. Prepare `ios_build_dir` as a fresh, absolute
DerivedData directory.

```sh
xcrun devicectl list devices
xcodebuild -project sample/ios/NativeCmpKit.xcodeproj -scheme NativeCmpKit \
  -configuration Debug -destination "id=${ios_device:?}" \
  -derivedDataPath "${ios_build_dir:?}" -allowProvisioningUpdates \
  DEVELOPMENT_TEAM="${ios_team:?}" build
ios_app="$ios_build_dir/Build/Products/Debug-iphoneos/NativeCmpKit.app"
test -d "$ios_app" || exit 1
/usr/libexec/PlistBuddy -c 'Print :CFBundleIdentifier' "$ios_app/Info.plist"
codesign -d --entitlements :- "$ios_app"
ditto -c -k --keepParent "$ios_app" "$ios_build_dir/NativeCmpKit-device.zip"
shasum -a 256 "$ios_build_dir/NativeCmpKit-device.zip"
xcrun devicectl device install app --device "$ios_device" "$ios_app"
xcrun devicectl device process launch --device "$ios_device" \
  io.github.apdelrahman1911.nativecmpkit.sample
```

Below the stock target's 18.5 floor, or for permission/export variants, use
the prestaged focused host. Set `focused_project`, `focused_scheme`,
`focused_app` and `focused_bundle_id` from its manifest and Xcode build settings.
Use a separate fresh `ios_build_dir` for each signed variant.

```sh
xcodebuild -project "${focused_project:?}" -scheme "${focused_scheme:?}" \
  -configuration Debug -destination "id=${ios_device:?}" \
  -derivedDataPath "${ios_build_dir:?}" -allowProvisioningUpdates \
  DEVELOPMENT_TEAM="${ios_team:?}" build
test -d "${focused_app:?}" || exit 1
codesign -d --entitlements :- "$focused_app"
ditto -c -k --keepParent "$focused_app" "$ios_build_dir/focused-device.zip"
shasum -a 256 "$ios_build_dir/focused-device.zip"
xcrun devicectl device install app --device "$ios_device" "$focused_app"
xcrun devicectl device process launch --device "$ios_device" "${focused_bundle_id:?}"
```

If the compatible Xcode/device pair uses the older device transport, select
the device in Xcode and use **Product → Run** for the same Debug scheme. Record
the archive hash and device launch. Missing pairing, signing or a compatible
deployment target blocks the affected attempt.

### Desktop

Build and start the stock sample from a terminal in the actual monitor
session. Build each native desktop variant on its matching host. Keep the
stock and instrumented app build receipts separate.

```sh
# macOS or Linux, in the logged-in desktop session
./gradlew :sample:desktop:createDistributable --max-workers=2 --no-configuration-cache
./gradlew :sample:desktop:runDistributable --max-workers=2 --no-configuration-cache
# Linux only, record for each Wayland/X11 run
loginctl show-session "${XDG_SESSION_ID:?}" -p Type -p Desktop
systemctl --user list-units 'xdg-desktop-portal*'
```

```powershell
# Windows PowerShell, in the logged-in desktop session
.\gradlew.bat :sample:desktop:createDistributable --max-workers=2 --no-configuration-cache
.\gradlew.bat :sample:desktop:runDistributable --max-workers=2 --no-configuration-cache
```

The application image under `sample/desktop/build/compose/binaries/` is the
local install for this session. Archive and hash the exact image or retained
package used per host. Where the sample exposes only built-in Image, known
custom MIME and explicit extension controls, use the focused desktop host
for unknown-only and mixed custom MIME controls. Launch its recorded
executable from the same session and retain the resolved JNI hash. Use the
explicitly unparented public overload for D1.

## Test matrix

A row passes only when the receipt contains the expected observations for
every applicable scenario and device. A contradictory observation fails that
scenario. A missing device, signed variant, provider, valid prompt transition,
or usable receipt blocks it. Record setup problems separately from library
failures. Capture clean starting state before changing global OS settings and
restore that state at the end.

### Bench P1

**Android location and refresh · #19, #107.** On API 23/29/30/31/33+,
run fine, coarse, combined foreground and foreground-plus-background on
current and applicable legacy target variants. Deny then grant in Settings.
On API 31+ choose Approximate, refuse upgrading to Precise, and confirm the
coarse outcome survives. On API 29 test staged background approval; on API
30+ require an explicit Settings route, then exercise deny, return and
approval. Compare disabled Location and a missing declaration. On API 30+
let a real one-time grant expire. Revoke granted camera/location/notifications
in Settings on applicable API branches, check PID continuity for same-process
requirements, repeat resume and exercise a batch followed by owner disposal.

**Pass** when the reported grant, precision and requestability agree with
the OS, staged requests avoid unauthorized escalation, fresh resume observes
changed access, and disposed owners cannot publish. An OS restart is logged
separately and leaves a same-process criterion blocked if it cannot be exercised.

### Bench P2

**Android storage · #118.** On API 28 run the declared legacy permission
through deny/grant and attempt the same owned shared-storage operation. On
API 29 compare legacy and scoped target variants. On API 30+ write an
app-owned file and use SAF without broad storage; repeat in the dedicated
all-files variant with its grant disabled and enabled.

**Pass** when effective file access matches the declared path and OS grant,
app-owned/SAF operations work without unrestricted storage, and the sample's
reported state and guidance describe actual scope.

### Bench P3

**iOS batching and Settings refresh · #20, #107.** On iPhone and iPad
start clean and request camera+microphone, fine+coarse, foreground+background,
Gallery+ReadImage, and Notification+RemoteNotification as separate batches.
Use mixed denial/grant, repeated taps, an empty batch, owner disposal and a
scene replacement. After a grant, revoke in Settings and check the retained
owner's state when the app resumes.

**Pass** when prompts follow the planner, one complete map reaches the
active owner per accepted request, disposed owners receive no late results,
and authorization at resume matches the OS. Record whether the OS retained
the process.

### Bench P4

**CoreLocation · #21, #109.** On both Apple form factors start at
NotDetermined and exercise grant/deny/restriction, Allow Once, WhenInUse then
Always, a deferred upgrade and a genuine Settings upgrade. Exercise repeated
taps, relaunch from callback, dispose while pending, and use two helpers.
Capture the intermediate and terminal native events with owner/request IDs.

**Pass** when nonterminal events leave the pending request intact, the real
upgrade is reported on resume, each request receives at most one truthful
terminal result, and a retired helper cannot consume another request.

### Bench P5

**EventKit write-only · #110.** Run on pre-26 iOS 18.5 and iOS/iPadOS 26.x.
Start clean with the write-only configuration and request WriteCalendar.
Add a synthetic event, verify ReadCalendar remains denied, then request full
access and read back the saved event. Repeat denied/restricted controls and
record usage keys and the requested OS permission. On iOS 16 use the
compatible variant only if exercising the applicable legacy outcome for this
row, and record the OS availability of write-only.
[Detailed EventKit procedure](ios-calendar-permissions.md)

**Pass** when modern write-only allows writing but prevents reading, full
access grants both, and denied/restricted never grants either. The legacy
variant, if run, reports its actual shared capability.

### Bench P6

**Local network and Bluetooth · #23, #111.** On the physical Apple units
use a second machine to observe the isolated LAN. Passively observe before
any request, then delay explicit Local Network consent past three seconds,
allow/deny, and repeat inactive/offline, missing Bonjour declaration,
publish error, alias overlap, refresh and disposal. For Bluetooth retain a
known peripheral, delay consent past two seconds, force instrumented
Kotlin/Native GC, and exercise power off/reset/unsupported where observable,
reentry, callback throw and disposal. Capture delegate, scan and allocation
observations.

**Pass** when passive observation publishes nothing and prompts nobody,
temporary failure/timeout stays distinguishable from denial, all advertisements
and scans stop at the owned lifecycle boundary, and the delegate delivers
once after delayed consent/GC without retained owners.

### Bench P7

**APNs registration · #112.** With the entitlement-enabled host, exercise
fresh, already authorized, local-then-remote, denied, and supported
provisional/ephemeral paths. Repeat authorization while registration is
outstanding and repeat with the separately signed no-entitlement control.
Record the native thread, call counts and sanitized AppDelegate events per
explicit request. [APNs procedure](ios-remote-notification-registration.md)

**Pass** when each successful explicit remote request initiates one Main
registration, passive or denied flows initiate zero, and success/failure
delegates report the actual entitlement/network outcome. Redact token values.

### Bench C1

**Android capture restoration · #13.** On the physical phone with the
external camera, record the Developer Options setting, enable **Don't keep
activities**, launch capture, and return after taking a synthetic photo.
Repeat on the current tablet if an independent external camera activity is
available. Save the Activity destruction/recreation trace, request/callback
counts and consumer readback/hash. Restore the developer setting. The prior
camera009 rotation/process-death and restored-cancellation receipts remain
the evidence for those accepted criteria.

**Pass** when the Activity was destroyed and rebuilt and exactly one readable
result reaches the restored requester, without a stale URI or damage to
sibling files. A result from an Activity that survived leaves the restoration
criterion blocked.

### Bench F2

**Apple Files export and picker completion · #8, #44.** On iPhone and iPad
use local, iCloud and third-party Files destinations. For each bytes, NSData,
KmpFile and NSURL input export with plain, Unicode and separator-containing
suggested names. Verify actual safe destination names, exact bytes, untouched
sources and reads after callback. Exercise cancel and native interactive
dismissal in Photos, Documents and saver where their presentation supports it.
Use the focused delay/failure controls for slow NSItemProvider work,
empty-then-nonempty and duplicate delegate results, reopen before the old
completion and simulate read-only or exhausted staging.

**Pass** when successful export preserves the source and reports an exact
readable copy under the safe name, each request ends once, stale completions
leave replacement owners intact, and only owned staging copies are removed
after completion, error or dismissal.

### Bench W2

**WKWebView camera reproduction · #168.** On a physical iPhone and iPad
mount the trusted HTTPS fixture once. Exercise capture-file input and
`getUserMedia` separately, with app/origin deny then grant, cancel, capture,
background/resume, and iPad split/windowed mode. Repeat the routes in
same-device Safari. Record permission and navigation callbacks, JS result/error
and whether the capture interface or owning page changed.

**Pass** when no live WebView is unexpectedly dismissed and its document
remains available, a permitted capture returns a usable payload, and deny or
cancel terminates truthfully. If Safari itself rejects a case, capture its
exact verdict and keep the WKWebView behavior separately attributable.

### Bench W3

**iOS Safari Blob download retention · #49.** Desktop Chrome 158, Firefox 161.0,
and macOS 26 Safari 27.2 all passed the compiled `FileSaverLauncher` probe and
delayed-revocation download checks on `main` (`11ab46064`, run `47210337438`).
On a physical iPhone and iPad in Mobile Safari, open the hosted HTTPS web sample
(`sample:web-js` and `sample:web-wasm`) and trigger both a small UTF-8 text save
and a multi-megabyte binary save through the Blob fallback path. Verify the iOS
Safari download prompt/Downloads sheet completes without truncated or empty
files, compare downloaded bytes and SHA-256 against the staged payloads, and
verify repeated saves respect the retention/revocation window without leaking
stalled object URLs.

**Pass** when both small and large Blob saves complete cleanly in physical iOS
Safari for JS and WasmJS with byte-exact downloaded files and no revocation race.

### Bench A1

**CupertinoIcon screen-reader semantics · #97.** Automated desktop (`6/6`) and
strict JS/WasmJS `BrowserCupertinoIconTest` (`47221589079`) checks pass on `main`
(`9e0fe5aef`). On a physical Android phone with TalkBack enabled and a physical
iPhone with VoiceOver enabled, open the Showcase `Cupertino Icons` screen and
navigate across both standalone decorative icons (`contentDescription = null`),
labeled standalone icons, and icons nested inside labeled buttons/list items.

**Pass** when decorative private-use glyph codepoints are never announced by
TalkBack or VoiceOver, labeled icons announce only their explicit
`contentDescription`, and nested button/row semantics merge cleanly without
speaking raw private-use glyph characters.

### Bench D1

**Desktop MIME chooser · #52.** In native AppKit, Windows and Linux
X11/Wayland desktop sessions, use the sample File Picker with Image,
Custom text/plain and TXT extension, and focused controls for unknown-only
and mixed known/unknown custom MIME. Confirm the Image chooser presents
and permits known-good AVIF, HEIC and HEIF files with correct hashes. Use
an unrelated extension as a control. Compare normal selection, cancellation,
mixed, unknown-only and the extension-only route. If the native chooser
offers an explicit all-files override, record the default filter and whether
the user deliberately selected that override. On Linux show that the
actual chooser and active portal/backends match the declared sessions.

**Pass** when current image formats can be selected through the real
native chooser, custom invalid inputs report the explicit validation
outcome without opening an unrestricted dialog, explicit extension matching
retains its defined behavior and selected bytes match the catalogue.
[Filter contract](../development/resolutions/IO.json)

## Receipt template

Record one attempt per scenario, variant and device. Attach sanitized evidence
with SHA-256. Retain original failures by revision and repeat only affected
rows after a repair. Remove synthetic lab data and restore permissions,
settings and temporary providers after the final attempt.

```markdown
| Candidate SHA | Session UTC | Tool versions | Host and fixture SHAs | Operator |
| --- | --- | --- | --- | --- |
| | | | | |

| Bench row and issues | Scenario/variant | Model, OS build, provider/toolkit | App ID and binary SHA-256 | Commands and statuses | Starting state and actions | Expected | Actual and callback counts | Evidence paths and SHA-256 | PASS / FAIL / BLOCKED / SKIPPED and reason |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| | | | | | | | | | |

Planned __ · Executed __ · Passed __ · Failed __ · Blocked __ · Skipped __
```

Executed equals passed plus failed. Planned equals executed plus blocked plus
skipped. A physical issue is ready for lead acceptance only when every original
criterion is backed by its applicable bench and prior accepted receipts.
