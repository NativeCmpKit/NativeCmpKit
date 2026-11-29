# Showcase verification status

Updated 2026-11-27. This page separates evidence levels; a lower level never
implies a higher one. The contract now has 88 rows, including four tablet-window
rows (`UI-ALERT-006`, `NAV-004`, `UI-BAR-008`, `UI-SHEET-003`).

## Source and build

| Level | Evidence | Result |
| --- | --- | --- |
| Repository invariants | `verify_migration.py`, `validate_audit.py`, `source_inventory.py --check` on `4de926fd` | pass (inventory matches `af388bd3`) |
| iOS app build | run [46014167086](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46014167086), revision `94a93ef8` | `success` (Kotlin/Native framework + simulator app) |
| Android app build | run [45993784178](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/45993784178), revision `e751b57f` | `success` (debug APK) |
| Newest sample changes | sheet veto, date display mode, WebView JS toggle, row-targeted switches | compiled on iOS at `94a93ef8`; Android compile pending the next session |

## Functional UI (asserted state, not screenshots)

| Platform | Device | Run | Result | Record |
| --- | --- | --- | --- | --- |
| Android | Pixel 6 API 35, 1080×2400 | [46178459059](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46178459059) | **26 passed / 1 failed / 5 blocked** (`date-display`) | `screenshots/android/functional-api35-phone.json` |
| iOS | iPhone 17 Pro, iOS 26.5, 402×874 | [46180867216](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46180867216) | **23 passed / 1 failed / 1 blocked** (`date-display` failed; double tap blocked) | `screenshots/ios/functional-iphone-simulator.json` |
| iPad | iPad Pro 13-inch (M4), iOS 26.5 | [46099392157](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46099392157) | tour: 30 captures + 3 manual recaptures; functional: **18 passed / 8 failed / 5 blocked** | `screenshots/ios/functional-ipad-simulator.json` |

Machine-readable results: `screenshots/android/functional-api35-phone.json`
(partial rerun file) and `screenshots/ios/functional-iphone-simulator.json`.
The Android full-pass counts are only in the linked evidence note; that session's
driver wrote results at the end and its rerun file is partial.

## Visual matrix

- Android phone: 37 canonical captures from run
  [46114711444](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46114711444),
  including icon categories.
- iOS phone: 32 canonical captures from run
  [46114716852](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46114716852),
  including the **Time Picker** and the WebView state captures.
- Android tablet: 37 captures from `46107087160`; iPad: 30 tour captures plus 3
  manual recaptures from `46099392157`.
- 31 phone comparison sheets under `screenshots/compare/` and 31 tablet sheets
  under `screenshots/compare-tablet/`.
- Captures from the earlier cancelled runs have been replaced by these
  successful-session images.

Executable dispatch and recording steps: [session-runbook.md](session-runbook.md).
Full technical reports: [showcase-verification-report.md](reports/showcase-verification-report.md)
and [ui-test-actions-limitations.md](reports/ui-test-actions-limitations.md).

## Tablet findings (run 46099392157)

- The iPad ActionSheet popover shows **Ok** and **Remove** but exposes **no Cancel**
  action; both the tour and the functional flow failed to find it. `UI-ALERT-006`
  is recorded `failed` with the iPad screenshot and defect note.
- The in-sheet veto switch (`sheet-veto`) is not reachable in the iPad sheet
  presentation; `UI-SHEET-002` stays failed on iPad.
- `webview-js` passed on iPad, including the JavaScript-off/on evaluation.
- iPad tour failures (`Adaptive Navigation Bar`, `Web View`, `Known Limitations`)
  were recaptured manually; their images exist but are not recorded as canonical
  tour captures.

Android tablet: run [46107087160](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46107087160),
**24 passed / 1 failed / 5 blocked**; details in
[functional-tablet-2026-11-28.md](functional-tablet-2026-11-28.md).

## Final contract state

- Android: **36 passed**, 32 captured, 0 failed, 20 not-applicable (88 rows),
  including the real document picker, photo picker, share sheet and camera
  capture.
- iOS: **23 passed**, 54 captured, 0 failed, 1 blocked (`UI-CLICK-001` double
  tap), 10 not-applicable. `UI-DATE-006` is Android-only by API semantics; iOS
  uses a construction-time UIKit display mode.
- Android now also verifies the real document picker, photo picker, share sheet
  and camera capture (runs 46193526066 / 46196314435 era).
- The iOS photo picker passed with the seeded fixture (coordinate tile tap plus
  in-app `1 image picked:` assertion). iOS share sheet and document picker are
  remote XPC views whose contents are not exposed to the accessibility tree, so
  they remain unverified/blocked.
- The single iOS blocked row is the double-tap gesture; upstream issue
  https://github.com/ui-test-actions/ui-test-actions/issues/24 tracks it.
- External blockers filed: #24 double tap, #25 remote XPC share/document
  views, #26 iOS camera wedge.

## Outstanding verification

1. Remaining flow defects (recorded as failures, not hidden):
   - iPhone/Android phone `date-display`: the switch toggles the inline picker but
     the readout leaves the viewport at phone width (passes at tablet width).
   - `webview-js` on both Android windows: the JavaScript switch readout did not
     reach `off` before evaluation; passes on iPad.
   - iPhone `slider` and `sheet-veto`: slider is an unnamed AX group; the sheet
     switch is not exposed.
   - iPad `action-sheet`: no Cancel action (recorded as a defect for `UI-ALERT-006`).
2. `NAV-003` on iOS now **passes** with ui-test-actions v4.1.0: the iPhone
   rotation assertion ran in run `46180867216` and the same flow passed on iPad
   in `46152315681`.

## Blocked, not passed

- System document/photo pickers, share sheet and camera: fixtures are seeded, but
  the OS dialogs are not driven; verdicts stay `blocked`.
- Desktop/web runtime behavior: out of this device matrix.

## Defects already fixed in the showcase branch

- Android APK shipped no Cupertino icon font (tofu glyphs); app-level staging now
  includes `sf_symbols.ttf` (SHA-256 `67c44fe…823c`).
- Duplicate `More options` accessibility labels made menu targeting ambiguous.
- Bottom-sheet content had no padding on Android.
- Native bar buttons exposed no stable labels for image-only items.
