# Physical Device Verification Showcase

Open **Physical Device Verification** at the top of Showcase Home. Four dedicated
screens cover issues #23 (Wi-Fi/local network), #111 (BLE), #112 (APNs), and #168
(WKWebView camera). All requests use production NativeCmpKit APIs. At this revision
the three Wi-Fi API names are `WifiAccessState`, `WifiNearbyDevices`, and
`WifiChangeState`; there is no production property named `Wifi` or
`NearbyWifiDevices`.

Every screen includes setup/expected results, passive status, callback and lifecycle
logs, reset/retry, per-scenario verdicts/notes, and JSON/Markdown Save/Share/Copy.
A fresh export says `verifiedOnPhysicalDevice: false` and
`evidenceLevel: unexecuted-template`. Running an action, receiving a callback, or
checking the physical-device box does **not** change that. The tester must confirm
real hardware, run a scenario, and explicitly record Pass or Fail. Fail is executed
evidence, not successful verification. Results are not independent issue acceptance.
Desktop/web and detected simulators/emulators cannot assert hardware results.

Session data lives in memory: export before leaving the screen or terminating the
app. Only the last 500 diagnostic events are retained; dropped counts are exported.
Reset clears verdicts and cancels/remounts screen-owned work, but never resets OS
privacy decisions. Retry invalidates the retried verdict. Switching the APNs case
clears its scenario results; export the previous case first. Reports may include
tester notes and the explicitly loaded test URL; do not use URLs with secrets.

## Wi-Fi / BLE

Use fresh privacy decisions for delayed consent and cancellation. On a second
machine on the isolated LAN, start `dns-sd -B _lnp._tcp` and
`tshark -f 'udp port 5353'` (or `tcpdump -i en0 udp port 5353`). Identify device
advertisements separately from observer queries and unrelated traffic. Passive
status must cause zero service advertisements. Explicit requests, concurrent and
callback-sequenced aliases, delayed consent, and owner disposal have separate
scenarios. Record external capture filenames, timestamps and counts in notes.

BLE permission is not radio-power/scan/connect evidence. Keep a real BLE peripheral
available, observe authorization separately from power toggles, and compare Control
Center disconnection with Settings power-off. Delayed-consent timers observe; they
never synthesize a denial or mark a pass. Dispose/remount automatically removes an
owner during pending consent, and manual disposal/remount controls are also present.

## APNs: signed device builds and control

Use macOS/Xcode and your own signing team, registered device, bundle ID and
provisioning profiles. No signing identity is committed. The default Debug/Release
host is the **Unentitled Control Build**, keeping ordinary Showcase builds usable
without push provisioning. Both variants use the existing Debug configuration, so
Kotlin framework selection remains unchanged.

From `sample/ios` (replace TEAM_ID and DEVICE_UDID locally):

```sh
# Entitled development device build: provisioning must include development APNs.
xcodebuild -project NativeCmpKit.xcodeproj -scheme NativeCmpKit -configuration Debug \
  -destination 'id=DEVICE_UDID' DEVELOPMENT_TEAM=TEAM_ID \
  NCK_APNS_ENTITLEMENTS_FILE=NativeCmpKit/NativeCmpKit.entitlements \
  NCK_APNS_VARIANT='Entitled Build' build

# Unentitled control: use a profile/App ID without Push Notifications capability.
xcodebuild -project NativeCmpKit.xcodeproj -scheme NativeCmpKit -configuration Debug \
  -destination 'id=DEVICE_UDID' DEVELOPMENT_TEAM=TEAM_ID \
  NCK_APNS_ENTITLEMENTS_FILE=NativeCmpKit/NativeCmpKit-Unentitled.entitlements \
  NCK_APNS_VARIANT='Unentitled Control Build' build
```

These are build instructions, not publication commands. Install/run using Xcode.
For manual signing, supply your own matching `CODE_SIGN_STYLE=Manual` and profile.
Inspect the **actual signed app**, e.g.
`codesign -d --entitlements :- /path/to/NativeCmpKit.app`. Entitled output must
include `aps-environment=development`; control must have no `aps-environment`.
Provisioning can contribute entitlements, so an empty source file alone is not proof
of a valid negative control. The on-screen configured label comes from an Info.plist
build setting and the case selector is tester-declared; neither inspects the signed
binary. Note the inspected signed entitlement in the exported case report.

`NativeCmpKit.entitlements` requests development APNs. The control file has an empty
dictionary. `CODE_SIGN_ENTITLEMENTS` is SDK-conditioned; simulators always use the
empty file. `:sample:common:linkDebugFrameworkIosSimulatorArm64` remains an ordinary
Kotlin framework link and has no entitlement/signing dependency. Simulator linking
is not real-device APNs evidence. `UIBackgroundModes` retains `location` and adds
`remote-notification`; background payload delivery is outside these permission tests.

The `UIApplicationDelegateAdaptor` observes registration success/failure only; it
never registers during launch. Swift hashes the token with CryptoKit **before** the
Kotlin bridge receives byte length and a 12-hex SHA-256 prefix. No raw token enters
the bridge, logs or exports. Errors forward only scrubbed domain/code/description,
original callback timestamp and `Thread.isMainThread`; Kotlin state mutations are
marshalled onto the main queue. No notification payload is collected.

Add an Xcode symbolic breakpoint on
`-[UIApplication registerForRemoteNotifications]`, log thread/call and continue.
Reset its hit count per case and record it in tester notes. Callback counts cannot
prove zero APNs calls: passive/local-only/denied cases require this external
invocation evidence. Test fresh remote, local-to-remote upgrade, already-authorized
remote re-request, passive and denied cases in **both** signed variants. Permission
authorization and APNs registration outcome are distinct, including in the control.

## WKWebView camera

The built-in diagnostic page immediately exposes rear/front image file inputs,
feature detection and JS events. It is not a trusted HTTPS origin. Save its HTML
from the screen, host it on an HTTPS origin you control with a certificate trusted
by the device, and enter that URL. Ensure Permissions-Policy allows camera. A fake
HTML base URL does not make getUserMedia secure. Alternatively load an existing
trusted page you control and install the diagnostic panel with the on-screen button.

Use in-page buttons for real user gestures. Test rear/front file capture and
rear/front `getUserMedia({video:{facingMode:...},audio:false})` separately. Record
permission allow/deny, cancel/accept, privacy-indicator teardown, foreground/resume,
and inline/fullscreen behavior. The inline toggle creates a new WebView state because
`allowsInlineMediaPlayback` is creation-only on iOS. Dismiss/remount counters and the
harness log survive removal of the WebView. No image content or filename is exported.

Open the identical hosted page in same-device Safari and record both flows, both
cameras and lifecycle results as a comparison. Safari success does not verify
WKWebView. WebKit's production prompt policy stays in effect; no auto-grant bypass
is added. Browser/desktop builds can inspect the UI but provide no iOS device evidence.
