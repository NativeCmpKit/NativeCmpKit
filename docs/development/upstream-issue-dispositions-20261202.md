# Upstream issue and PR dispositions, 2026-12-02

Source reviewed at `b19b69e68f39a90229119eb70a28ef292ca9b820` on the
preview-hardening integration candidate. Issue and PR numbers below belong to
NativeCmpKit. The Calf links identify the historical reports. The hosted counts
are scoped to the PR revisions identified below. TASK-13 ran source and
documentation checks and executed zero platform or device tests.

## #98 · Reproducible catalogues and SF Symbol availability

**Retain as partially addressed.** The offline generator's `load_inputs`,
`validate_records` and `unicode_glyphs` hash the imported input snapshots,
validate identifiers and sample mappings, and check real font coverage.
`python3 -B scripts/development/generate_icon_catalogues.py --check` exited 0
with zero mismatches, 1,322 Cupertino declarations, 1,234 distinct codepoints
and 6,984 SF names. All 6,984 SF availability fields are unknown. The generator
covers `CupertinoIcons.kt`, `CupertinoIconsCatalogData.kt` and `SFSymbol.kt`.
[Issue #98](https://github.com/NativeCmpKit/NativeCmpKit/issues/98) ·
[NAV-011 resolution](resolutions/NAV.json) · [Generator and validation][catalogue]

UIKit's `UIKitImage.toUIImage` delegates `SystemName` to
`UIImage.systemImageNamed` and yields null for a missing name. The caller
chooses a fallback. Keep the authoritative availability/provenance work and
oldest/current iOS lookups, deliberate fallback, and glyph alignment/tint and
accessibility checks open. [UIKit image resolution][symbols] ·
[Hardware procedure U3](../testing/nativecmpkit-physical-device-verification.md#native-ui-and-accessibility)

## #165 · Busy dialog example

**Accept the sample implementation for review.** The Showcase port adds
`AlertDialogScreen` → **Show Progress Dialog**. It passes
`AdaptiveCircularProgressIndicator` in `materialText` on Material platforms.
The iOS `AdaptiveAlertDialog` uses its UIKit title, waiting text and Close
action. Both routes update the dismissal readout. Confirm those observable
behaviors, accessibility focus and dismissal on the current candidate before
closing the scoped sample request. The sample implements a platform-specific
presentation and leaves UIKit's native alert content contract intact.
[Issue #165](https://github.com/NativeCmpKit/NativeCmpKit/issues/165) ·
[Calf #259](https://github.com/MohamedRejeb/Calf/issues/259) ·
[Sample][progress] · [iOS alert implementation][alert] ·
[Showcase port evidence](showcase-port-20261202.md)

## #166 · Contacts and OTP

**Retain as a feature-scope decision.** `ContactPermissions.kt` exports
`Permission.ReadContacts` and `Permission.WriteContacts`.
`ContactPermissionHelper` calls `CNContactStore` for authorization and status
on iOS, including limited access. `SmsPermissions.kt` exposes SMS permission
properties and registration hooks. The source review found no public contact
enumeration/picker API or OTP read/retrieval/autofill API. Define the data and
consent contract before committing to either feature, including limited
contacts, user cancellation, unsupported targets and platform OTP facilities.
The permission state has its own device check in P3.
[Issue #166](https://github.com/NativeCmpKit/NativeCmpKit/issues/166) ·
[Calf #78](https://github.com/MohamedRejeb/Calf/issues/78) ·
[Contact permissions][contacts] · [iOS permission helper][contacts-ios] ·
[SMS permissions][sms]

## #167 · iOS native bar styling

**Retain the typography and iOS 26 unselected tint requirements.**
`UIKitTabBarConfiguration` exposes `selectedItemColor` and
`unselectedItemColor`. `TabBarManager.updateConfiguration` sets
`UITabBar.tintColor` and `unselectedItemTintColor`, restoring the captured
native defaults for unspecified colors. The manager and public KDoc identify
the unselected-tint limitation on Liquid Glass. `UIKitNavigationBarConfiguration`
exposes `titleColor` and `tintColor`. `TopBarManager.update`
sets button tint and foreground color for regular and large titles. The
configuration has no title font or typography field. Exercise those existing
fields on pre-26 and 26.x (U2) before claiming styling parity.
[Issue #167](https://github.com/NativeCmpKit/NativeCmpKit/issues/167) ·
[Calf #471](https://github.com/MohamedRejeb/Calf/issues/471) ·
[Tab configuration][tab-config] · [Tab renderer][tab] ·
[Top configuration][top-config] · [Top renderer][top]

## #168 · Camera from an iOS WebView

**Retain for reproduction.** In `WebView.ios.kt`, the `WebView` factory creates
a `WKWebViewConfiguration` and sets `allowsInlineMediaPlayback` before
constructing `WKWebView`. It installs a navigation delegate and a KVO
observer. `releaseIosWebView` stops observation and navigation and detaches the
owned view. The factory installs no `WKUIDelegate` media-capture permission
policy. WebKit default behavior may handle the origin decision. Source review
does not identify which event caused the historical dismissal. The stand-alone
camera launcher and inline media work exercise different paths. Reproduce
file-input capture and getUserMedia on trusted HTTPS with cancel/grant/deny,
retained document state and a Safari control, using W2.
[Issue #168](https://github.com/NativeCmpKit/NativeCmpKit/issues/168) ·
[Calf #34](https://github.com/MohamedRejeb/Calf/issues/34) ·
[WKWebView factory and release][wk] · [Native camera contract][camera]

## #169 · Native file preview

**Retain as a feature request.** The included Gradle projects have picker,
Coil integration, IO and share. `rememberFilePickerLauncher` returns file
selection results, `ShareContent.File/Files` model outbound payloads, and
`IosShareOwner` presents a `UIActivityViewController`. The review found no
portable native preview contract or Quick Look controller in the active
modules. Define previewable types, security-scope lifetime, presentation
ownership and unsupported/error/cancel outcomes before selecting platform
viewers. A receiving app opening a shared file supplies share evidence.
[Issue #169](https://github.com/NativeCmpKit/NativeCmpKit/issues/169) ·
[Calf #343](https://github.com/MohamedRejeb/Calf/issues/343) ·
[Module list][modules] · [Picker API][picker] · [Share payload][share-content] ·
[iOS share presentation][share-ios]

## #170 · Browser zoom and focus

**Retain for reproduction.** Both sample `main` entry points mount
`ComposeViewport("composeApp")`. The web `WebView` implementation mounts an
iframe owned by `BrowserWebViewOwner`; neither that path nor the sample
entry points establish a library zoom-coordinate fix. Confirm the original
host, then exercise 80%, 100%, 125% and 200% zoom on current JS and Wasm in
Chromium, Firefox and Safari. Record zoom, devicePixelRatio, pointer hit
locations, keyboard focus, and ordinary Compose and iframe controls
separately. Compare a minimal Compose-only fixture with the same Compose/Skiko
pins. If the report concerns desktop JavaFX WebView zoom, reproduce it there
with the desktop engine/version and link the runner evidence.
[Issue #170](https://github.com/NativeCmpKit/NativeCmpKit/issues/170) ·
[Calf #72](https://github.com/MohamedRejeb/Calf/issues/72) ·
[JS sample][sample-js] · [Wasm sample][sample-wasm] · [iframe owner][frame]

## PR #179 · Share subject and browser title parity

**Core parity is present on the candidate. Reconcile the desktop delta before
disposing of the main-targeted PR.** The open draft PR targets main and GitHub reports a merge conflict. Its head was
`9db750ba3ad72758290328f76ab3e7303f0e5b31`.
Its iOS change is present in `ShareContent.toActivityItems` and
`ShareActivityItemSource.subjectForActivityType`, used by `IosShareOwner`.
Text, URLs, single files and lists keep item values and order. A null subject
leaves items unwrapped; an empty subject is sent to the selector. The web
`handleWebShare` and both `webShareFile(s)` actuals retain the original files
and map a supplied subject to title, including an empty string. The candidate
contains `ShareActivityItemsTest` (12 cases, Foundation URL equality) and
`WebShareSubjectTest` (14 per target) with JS/Wasm payload adapters.
[PR #179](https://github.com/NativeCmpKit/NativeCmpKit/pull/179) ·
[iOS item source][share-items] · [Web dispatcher][share-web] ·
[JS][share-js] · [Wasm][share-wasm] · [iOS tests][share-items-test] ·
[Browser tests][share-web-test]

The PR documents desktop subject as unsupported and tests argument mapping
without a subject parameter. The candidate's `NativeShareBridge.beginShareSheet`
accepts the subject and the AppKit selected-service route sets
`NSSharingService.subject`. Clipboard/open fallbacks carry no subject metadata.
Keep this candidate contract when reconciling the branches. The PR body reports
run `42977461697`, attempt 1, passing 12 desktop methods each on Linux and
macOS, 14 JS, 14 Wasm and 12 iOS (64 host-specific executions). These are PR-reported suite counts. GitHub shows passing Linux job
`130379773283` with artifact `13836979956` and macOS job `130379773624`
with artifact `13835934893` on that run. On the candidate verify the current native
desktop/fallback contract, actual Mail subject and receipt (S1), browser
recipient behavior and consumer compatibility before accepting #150.
[Desktop launcher][share-desktop] · [JNI entry][share-bridge] ·
[AppKit service][share-appkit] · [Share verification notes](../testing/share-subject.md) ·
[Linux job](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/42977461697/job/130379773283) ·
[macOS job](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/42977461697/job/130379773624) ·
[Linux reports](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/42977461697/artifacts/13836979956) ·
[macOS reports](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/42977461697/artifacts/13835934893) ·
[Issue #150](https://github.com/NativeCmpKit/NativeCmpKit/issues/150)

## PR #180 · iOS action-sheet anchors

**Behavioral parity is present on the candidate. Retain verification for the
main-targeted PR and qualify the integration branch independently.** The open
PR targets main and GitHub reports a merge conflict. Its head was `c88433e9e4fb2b0b301e1818a4ce2196fe15c78b`. The candidate has
`AlertDialogIosPopoverAnchor.ViewRect`, `BarButton` and
`LocalAlertDialogIosPopoverAnchor`. Both adaptive alert entry points read
the local. The resolver validates Main, same-window and finite local geometry,
and uses presenter center without an arrow when an iPad source is absent or
invalid. Compact iPhone can use UIKit defaults. The manager configures anchors
for action sheets and revalidates at updates, preparation and reposition.
Its ownership checks reject foreign/retired delegates. The candidate's
`activateAction` clears the action-sheet modal restriction before invoking
the callback and suppresses the extra dismiss event.
[PR #180](https://github.com/NativeCmpKit/NativeCmpKit/pull/180) ·
[Anchor resolver][anchor] · [Both composition consumers][alert] ·
[Manager][alert-manager]

PR #180 added the controlled `NativePopoverAnchorGeometryTest`. The candidate
uses `NativePopoverAnchorTest` with six application methods, including
`replacedAndForeignPresentationControllersCannotDismissTheCurrentActionSheet`.
That method obtains the presented alert's actual controller, injects retired
and foreign delegate callbacks and verifies one selected action, zero extra
dismissals and release. The PR body records native test compile failure on run
`42983983966`, job `130400705660`, and 15 pass/1 fail on run
`42987458265`, job `130411953036`, artifact `13840703474` at its predecessor.
The PR's current macOS check, run
`43004212522`, job `130467542862`, failed at
`:calf-ui:compileTestKotlinIosSimulatorArm64`. Its report upload
`13851888328` does not provide an execution of the revised 17-method
popover fixture. The candidate's six-method application suite requires its
own run. Exercise real iPad orientation, split-window use and compact iPhone
interaction by following U1 under UIKit. Record
fresh candidate results before accepting that device matrix. The live #29
tracker entry is closed.
[Candidate application tests][anchor-test] ·
[PR predecessor artifact](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/42987458265/artifacts/13840703474) ·
[Current macOS check](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/43004212522/job/130467542862) ·
[Current report upload](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/43004212522/artifacts/13851888328) ·
[Issue #29](https://github.com/NativeCmpKit/NativeCmpKit/issues/29)

[catalogue]: ../../scripts/development/generate_icon_catalogues.py#L30
[symbols]: ../../nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/utils/ImageUtils.kt#L31
[progress]: ../../sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/AlertDialogScreen.kt#L161
[alert]: ../../nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/dialog/AdaptiveAlertDialog.ios.kt#L24
[contacts]: ../../nativecmpkit-permissions/contacts/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/ContactPermissions.kt#L3
[contacts-ios]: ../../nativecmpkit-permissions/contacts/src/iosMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/helper/ContactPermissionHelper.kt#L11
[sms]: ../../nativecmpkit-permissions/core/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/SmsPermissions.kt#L3
[tab-config]: ../../nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/navigation/UIKitTabBarConfiguration.kt#L13
[tab]: ../../nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/navigation/TabBarManager.kt#L73
[top-config]: ../../nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/navigation/UIKitNavigationBarConfiguration.kt#L14
[top]: ../../nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/navigation/TopBarManager.kt#L101
[wk]: ../../nativecmpkit-webview/src/iosMain/kotlin/io.github.apdelrahman1911.nativecmpkit/ui/web/WebView.ios.kt#L83
[camera]: ../../nativecmpkit-camera-picker/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/camerapicker/CameraPickerResult.kt#L34
[modules]: ../../settings.gradle.kts#L25
[picker]: ../../nativecmpkit-file-picker/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/picker/FilePickerLauncher.kt#L20
[share-content]: ../../nativecmpkit-share/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/share/ShareContent.kt#L49
[share-ios]: ../../nativecmpkit-share/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/share/ShareLauncher.ios.kt#L138
[sample-js]: ../../sample/web-js/src/jsMain/kotlin/io/github/apdelrahman1911/nativecmpkit/sample/webjs/Main.kt#L10
[sample-wasm]: ../../sample/web-wasm/src/wasmJsMain/kotlin/io/github/apdelrahman1911/nativecmpkit/sample/webwasm/Main.kt#L10
[frame]: ../../nativecmpkit-webview/src/webMain/kotlin/io.github.apdelrahman1911.nativecmpkit/ui/web/WebView.web.kt#L12
[share-items]: ../../nativecmpkit-share/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/share/ShareContentExt.ios.kt#L11
[share-web]: ../../nativecmpkit-share/src/webMain/kotlin/io/github/apdelrahman1911/nativecmpkit/share/ShareLauncher.web.kt#L43
[share-js]: ../../nativecmpkit-share/src/jsMain/kotlin/io/github/apdelrahman1911/nativecmpkit/share/WebShareApi.js.kt#L23
[share-wasm]: ../../nativecmpkit-share/src/wasmJsMain/kotlin/io/github/apdelrahman1911/nativecmpkit/share/WebShareApi.wasmJs.kt#L58
[share-items-test]: ../../nativecmpkit-share/src/iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/share/ShareActivityItemsTest.kt#L16
[share-web-test]: ../../nativecmpkit-share/src/webTest/kotlin/io/github/apdelrahman1911/nativecmpkit/share/WebShareSubjectTest.kt#L1
[share-desktop]: ../../nativecmpkit-share/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/share/ShareLauncher.desktop.kt#L96
[share-bridge]: ../../nativecmpkit-share/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/share/platform/NativeShareBridge.kt#L23
[share-appkit]: ../../nativecmpkit-share/native/src/macos.rs#L216
[anchor]: ../../nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/dialog/uikit/AlertDialogIosPopoverAnchor.kt#L28
[alert-manager]: ../../nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/dialog/AlertDialogManager.kt#L53
[anchor-test]: ../../nativecmpkit-ui/src/iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/dialog/NativePopoverAnchorTest.kt#L26
