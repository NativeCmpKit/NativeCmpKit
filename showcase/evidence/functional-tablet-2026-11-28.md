# Tablet functional evidence — 2026-11-28

Two large-screen sessions, one per platform. Neither result is a phone verdict.

## Android tablet v4.4.0 retest (30 Nov, run 46350886569)

- Targeted retest of the one earlier failure plus the three tablet rows:
  `clickable`, `scaffold-tab`, `nav-restore`, `sheet` — **all passed**.
- `clickable` now records `Clicks: 1`, `Long: 1` and `Double: 1` on the tablet
  viewport; the earlier single missed read does not reproduce.
- Tablet rows `NAV-004`, `UI-BAR-008`, `UI-SHEET-003` are now cited to this run;
  `UI-ALERT-006` remains iOS-only.
- Driver: 29 passed / 0 failed / 2 blocked / 2 n/a for the tablet device file.

## iPad v4.4.0 final rerun (30 Nov, run 46341137326)

- **27 passed / 0 failed / 3 blocked / 3 not-applicable** across 33 flows.
- `share-sheet` and `topbar` now pass: the Home card is resolved by its first
  label segment and tapped by its own bounds, with a viewport drag to the top
  (`d9574ae2`, `9d443048`).
- `image-picker` passes with the tile tap plus the in-app `1 image picked:`.
- `webview` passes with the second page, JS on/off, cookie round-trip and the
  invalid-URL error counter.
- Blocked: `clickable` (upstream #24 XCTest double tap), `permission-camera`,
  `file-saver`. Not applicable: `camera`, `file-picker`, `date-display`.
- All four iPad tablet rows (`UI-ALERT-006`, `NAV-004`, `UI-BAR-008`,
  `UI-SHEET-003`) are `passed` with run `46341137326`.

## iPad v4.4.0 rerun (29 Nov, run 46306469084)

- Harness **v4.4.0** `fc67fd7f`, branch build `6e626b60`, 33 flows in
  `--no-restart` mode.
- **25 passed / 3 failed / 2 blocked / 3 not-applicable.**
- New passes: `image-picker` (documented iPad tile tap + in-app
  `1 image picked:`), `webview` (second page title, JS on/off, cookie
  round-trip, `errors 1`), `action-sheet`, `sheet-veto`, `nav-restore`,
  `scaffold-tab`.
- Captures: every flow writes before/after frames; `webview` and `image-picker`
  now have iPad after-frames in `screenshots/ios/functional/`.
- Failures: `clickable` (upstream #24: `pointer.double_tap` returns
  `axe_serve_double_tap` and Compose records one click); `share-sheet` and
  `topbar` (Home-entry lookup HTTP 408 — the iOS driver scrolled the Home list
  in 3-point steps, which never reaches Platform APIs/Navigation sections;
  fixed in `f777d8fb` with 30-point steps and a banner anchor).
- `date-display` is recorded not-applicable on iOS (Material-only property).
- All four iPad tablet-window rows (`UI-ALERT-006`, `NAV-004`, `UI-BAR-008`,
  `UI-SHEET-003`) are `passed` for run `46306469084`.

## iPad v4.3.2 retest (29 Nov)

- Run [46268994724](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46268994724)
- 23 passed / 5 failed / 3 blocked in `--no-restart` mode.
- Passed: switches, slider, menus, alerts (including text field), action sheet
  (`alert.dismiss`), permissions, sheet veto, WebView JS, toolbar, nav bar, icon
  filters, rotation, geo, limitations, Liquid Glass.
- Failed: `clickable` (double tap still 0, upstream #24), `image-picker` (iPad
  picker did not present / label 404), `share-sheet` (not reached after the
  picker left a remote surface), `topbar` (HTTP 408 Home lookup), `webview`
  (second HTML page title not updated — likely NativeCmpKit WKWebView).
- `date-display` is not applicable on iOS (Material-only property).

## iPad (iPad Pro 13-inch (M4), iOS 26.5) — first pass

- Run: [46099392157](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46099392157)
- iOS job: `140838141915`
- Tour: 30 captures + 3 manual recaptures (Navigation Bar, Web View, Known
  Limitations) after their tour steps timed out.
- Functional: **18 passed / 8 failed / 5 blocked** (`screenshots/ios/functional-ipad-simulator.json`).

Failed flows and observations:

| Flow | Observation |
| --- | --- |
| `action-sheet` | the popover exposes Ok and Remove but **no Cancel**; `UI-ALERT-006` recorded failed with the popover screenshot |
| `sheet-veto` | the in-sheet “Allow swipe to hide” switch is not exposed by the iPad sheet |
| `date-display` | same viewport/readout issue as iPhone |
| `slider` | same unnamed-group slider limitation as iPhone |
| `sheet` | close path did not complete within the flow timeout |
| `topbar` | Home navigation timed out once (`HTTP 408`) |
| `webview-js` | **passed** on iPad |

## Android tablet (Pixel 6 AVD, 1600×2560 @ 320 dpi, API 35)

- Run: [46107087160](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46107087160)
- Android job: `140862145867`
- Tour: 37 captures (`api35-tablet.png`); one dropdown-menu step failed, overview captured.
- Functional: **24 passed / 1 failed / 5 blocked** (`screenshots/android/functional-api35-tablet.json`).

`date-display` **passed** on the tablet window while failing on the phone window:
the readout stays in view at 1600×2560. `nav-restore` passed after a
landscape/portrait rotation. The only failure is `webview-js`, where the
JavaScript switch readout did not reach `off` before evaluation.

## Tablet comparison sheets

`screenshots/compare-tablet/` holds 31 Android-tablet-left / iPad-right sheets
generated with `compare.py --android-device api35-tablet --ios-device ipad-simulator`.

## Contract rows

`NAV-004`, `UI-BAR-008`, `UI-SHEET-003` are recorded `captured` for both platforms
from these tours; `UI-ALERT-006` is `failed` with the iPad popover evidence.
