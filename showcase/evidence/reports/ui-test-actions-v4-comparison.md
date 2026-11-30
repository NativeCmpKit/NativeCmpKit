# ui-test-actions v4.1 upgrade — before/after verification

Compares the previously reported limitations (revision
`0c818c5d72e8c30c59bd1287c330a40392bf8e89`) with the upgraded stack
(`v4.0.0` = `1c0d90de…`, `v4.1.0` = `e22f6c35…`, `v4.2.0` = `92b60e16…`,
`v4.2.1` = `16d9dd50…`, `v4.2.4` = `ba613cfd…`, `v4.3.2` = `f873dd45…`,
`v4.4.0` = `fc67fd7f…`, the current pin)
as observed in the NativeCmpKit Showcase.

All results are from hosted Android/iOS sessions; no claim is made from the
release notes alone.

## Verified resolved

| Previous limitation | v4/v4.1 mechanism | Independent evidence |
| --- | --- | --- |
| Switch/chip/slider state not selectable | Normalised semantics, `element.toggle`, `element.adjust`, `properties` (`checked`, `checkable`, `adjustable`) | Wi-Fi switch flow passes on Android/iPhone/iPad; iOS slider moved 50 % → 77 % with `element.adjust` and the flow passed (`UI-SLIDER-001` passed, run 46171012787) |
| No iOS rotation | `device.rotate` on the AXe/XCTest path | `nav-restore` passed on iPhone (run 46180867216) and iPad (run 46152315681); `NAV-003` is no longer blocked |
| No scroll-into-view | `element.scroll_into_view` | Sheet veto and date display became reachable; sheet-veto passed on Android and iPhone (runs 46175788688, 46180867216) |
| Popover/modal blindness | `ui.windows`, `alert.present/dismiss` | iPad ActionSheet popover detected and dismissed by outside tap; `UI-ALERT-006` passed (run 46152315681) |
| Stale snapshot clicks | selector-based `element.click` / `element.toggle` | Android suites 24–26 flows passed after replacing id+snapshot clicks (run 46178459059) |
| Lost action outcome | action ledger + `recover_action` | the driver now recovers `action_outcome_unknown` instead of aborting the flow |
| Android slow dumps | persistent Accessibility daemon (default on) | Android queries and the 32-flow suite completed within a 20-minute session (run 46178459059) |

## Partially resolved / still limited

| Limitation | Observation | Status |
| --- | --- | --- |
| Double tap | `pointer.double_tap` and `element.click count=2` do not increment the Compose `Double` counter on iOS; Android double tap passes | **open**; `UI-CLICK-001` iOS recorded `blocked` |
| Native pickers | v4.2 `ui.windows` exposed DocumentsUI; the seeded `kira-fixture.txt` was selected and the app readout asserted (`file-picker` passed). The Android photo picker selected the seeded photo (`image-picker` passed). On iPhone the PHPicker opened but its contents were a remote XPC view invisible to AX; tapping the first (seeded) tile by coordinate produced `1 image picked:` and the flow passed | **resolved on Android; iOS photo picker via coordinate + in-app readout**; iOS document picker unverified |
| System share sheet | v4.2 exposed `com.android.intentresolver`; the sheet asserted “Sharing text”/“Copy” and was dismissed with BACK (`share-sheet` passed). iOS sheet is a remote XPC view not in `ui.windows`/AX; only a screenshot proves it | **resolved on Android; iOS blocked** |
| Camera | Permission dialog → Camera2 → Shutter → Done → app `Name:` readout (`camera` passed) | **resolved on Android emulator**; iOS simulator camera unsupported |
| Date display mode | `displayMode` is the **Material** property; UIKit uses a construction-time display mode, so there is no iOS behaviour to drive | **not applicable on iOS**, passed on Android |
| WebView second page on iOS | Tapping the labelled toolbar item does not change `pageTitle`; the page remains `Kira WebView Demo` | **likely NativeCmpKit WKWebView defect** (unconfirmed); `WEB-002` remains `captured` |
| Liquid Glass click | Screen opens, but the scroll helper could not reach `Glass click 0` on iPhone | retest pending; `UI-LIQUID-*` captured |

## New issues introduced or exposed by v4.1 / v4.2

1. **Rapid-snapshot stale/ambiguous errors.** The persistent daemon invalidates
   snapshots quickly; id + `snapshot_id` clicks intermittently raise
   `409 stale_snapshot` or `409 ambiguous_selector` (`role: text` matched 32
   nodes). Selector-based clicks are required. Reproduced on Android run
   46178459059. This is a migration pattern issue, not a functional regression.
2. **One client per session.** A second concurrent client receives
   `429 session_busy`; driver code must not open two connections to the same
   session. Reproduced during a probe.
3. **Session end still returns transport errors.** Late-session actions surface
   `HTTP 530`; incremental result files are required. Our driver writes after
   every flow.
4. **iOS XCTest runner is required for cross-process pickers,** and its build
   adds several minutes to the iOS job. It built successfully in runs
   46180867216 and 46201911669.
5. **Remote XPC system views remain invisible.** Even with the XCTest runner,
   PHPicker/UIDocumentPicker/share-sheet contents do not appear in
   `ui.windows` or the accessibility tree; a screenshot is the only observation.
   File selection can still be driven by known coordinates, but not verified
   semantically.
6. **Android tablet v4.2.1** passed 28 flows but `clickable` failed on one run
   (`Clicks: 1` not observed) while the same control passed manually and on the
   phone; the tap timing on a large window needs a retry. All picker/share/camera
   flows passed on the tablet except `file-saver` (blocked).
7. **iOS camera wedges the simulator session.** Running the camera flow on
   iPad produced `camera` 404 and then `503 app_not_ready` for every later flow;
   `app.restart` could not recover. The flow is now Android-only. Run 46217082531.
   The same class of remote-view wedge is upstream #22 territory.
8. **v4.2.1 fixed the upstream #16 `404 after tap` formatter crash** (released
   22:14 UTC). The Showcase pin is `16d9dd50…`; the last validated Android run
   used v4.2.0 before this fix.

## Measurement notes

- Android: the 33-flow suite completed inside a 20-minute session; v4.2 adds
  keep-alive/gzip and native daemon input. No formal latency benchmark was
  captured, so the published extraction figures are not independently
  reproduced here.
- Token consumption was not instrumented; the compact observation API is
  available but the driver still uses full snapshots for assertions.
- All qualification is on emulator/simulator; no physical-device testing.

## Filed upstream issues

All three were confirmed, fixed in **v4.2.4** (PR #27, commit
`ba613cfd496c4bac706ce012fa6f0672e6cb7890`) and the Showcase pin is upgraded to
that commit. Re-verification on hosted iOS is pending a runner lane.

- #24 iOS double tap not observed: https://github.com/ui-test-actions/ui-test-actions/issues/24
  — v4.4.0 starts `UitaXCTestRunner`, but `pointer.double_tap` still returns
  `{"method": "axe_serve_double_tap"}`, so the native XCTest branch is silently
  falling back. Evidence: run 46290611454, screenshot `Clicks: 2 · Double: 0`;
  commented
  https://github.com/ui-test-actions/ui-test-actions/issues/24#issuecomment-7260528123.
- #25 iOS remote XPC share/document/PHPicker views absent from windows/AX:
  https://github.com/ui-test-actions/ui-test-actions/issues/25 — v4.2.4 preserves
  `owner_app`, marks remote hosts modal/dismissible and unifies windows/tree/alert.
- #26 iOS camera flow wedges the session:
  https://github.com/ui-test-actions/ui-test-actions/issues/26 — v4.2.4 falls back
  to XCTest for remote camera/SpringBoard surfaces and resets wedged AXe state.
- #44 `alert.dismiss` on a share popover activates "Save to Files":
  https://github.com/ui-test-actions/ui-test-actions/issues/44 — v4.4.0 reported
  `method: outside_tap` at `(201, 249)` and the Files document picker opened as a
  new modal. **Closed fixed in v4.4.1** (`7cb4a7d`,
  `fix(v4.4.1): safe iOS share popover modal bounds and outside_tap_point`);
  re-verified in this project on v4.4.2.
- #50 lost action response keeps the session lock:
  https://github.com/ui-test-actions/ui-test-actions/issues/50 — reproduced
  independently on v4.4.0 (lost response at 23:52/00:45, then `429 session_busy`
  for a fresh client); commented with the Showcase runs. Open.
- #24 status note: the issue was closed on 29 Nov 07:14 **before** the v4.4.0
  evidence was posted, and `ios_axe._double_tap` is byte-identical between
  v4.4.0 and v4.4.2. The gesture still returns `axe_serve_double_tap` and the
  Compose counter stays at 0; `UI-CLICK-001` therefore remains `blocked` in the
  contract despite the closed issue.

## Evidence

- Runs: 46175788688, 46178459059, 46180867216, 46171012787, 46152315681,
  46193526066 (Android phone v4.2.0 pickers/camera), 46201911669 (iOS phone
  v4.2.1 photo picker), 46207961160 (Android tablet v4.2.1 tour/functional)
- Coverage: `showcase/coverage.json` (Android 26 passed / 1 failed;
  iOS 23 passed / 1 failed / 1 blocked at the time of writing)
- Screenshots: `screenshots/android/functional/`, `screenshots/ios/functional/`
- Logs: `showcase/evidence/logs/`
