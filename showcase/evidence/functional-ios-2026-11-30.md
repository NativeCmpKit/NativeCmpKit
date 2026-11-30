# iPhone v4.4.0 functional suite (2026-11-30)

- Harness: `ui-test-actions` v4.4.0
  `fc67fd7fbd1b89953f3eccd76a2871fe3f50e157`
- Branch build: `6e926b96` (sample WebView second-page fix included)
- Device: iPhone 17 Pro simulator, iOS 26.5, 402×874 pt
- Run: [46318229612](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46318229612)
  job `141520031592`
- Mode: full 33-flow suite, `--no-restart`, driver commit `2a8e9740`

## Result

**24 passed / 4 failed / 2 blocked / 3 not-applicable.**

Passed: `buttons`, `switch`, `slider`, `dropdown`, `alert-cancel`,
`alert-text-field`, `alert-confirm`, `date-bounds`, `action-sheet`,
`share-sheet`, `permissions-sms-rows`, `time-24h`, `permissions-bulk-deny`,
`sheet-veto`, `webview-js`, `sheet`, `topbar`, `toolbar`, `navbar`,
`icons-category`, `nav-restore`, `geo-math`, `limitations`, `webview`.

- **`share-sheet` passes end to end**: the popover content is asserted, then it
  is dismissed with a tap outside the reported popover bounds and the flow
  verifies `alert.present == false`. `alert.dismiss` itself is unusable here
  because its `outside_tap` activates “Save to Files”
  ([ui-test-actions#44](https://github.com/ui-test-actions/ui-test-actions/issues/44)).
- **`webview` passes on iPhone**: second HTML page title, JavaScript on/off,
  `document.title` evaluation, cookie round-trip, clear-cookies and the invalid
  URL error counter all produce the expected readouts.

## Failures (driver artifacts, fixed after the run)

- `scaffold-tab` and `image-picker`: the card tap was sent while the relaunched
  window was still settling, so the tap was swallowed and the screen never
  opened (`HTTP 408` on the post-click check). Fixed in `a2beb513` (settle after
  relaunch, retry a swallowed tap).
- `liquidglass` (3 rows): the functional module had its own in-screen scroll
  helper using 3-point steps, which cannot reach a control below the fold.
  Fixed in `fc79d80f` (30-point steps, settle before clicking).
- Confirming targeted run: `46326144395` (30-minute session).

## Blocked

- `clickable` (`UI-CLICK-001`): `pointer.double_tap` returns
  `{"method": "axe_serve_double_tap"}` even with `UitaXCTestRunner` started, so
  the Compose `Double` counter never increments. Recorded `blocked` (not a
  product failure) against
  [ui-test-actions#24](https://github.com/ui-test-actions/ui-test-actions/issues/24).
- `permission-camera`: OS permission dialog targeting is not enabled.
- `file-saver`: system export dialog has no destination in the session.

Not applicable on iOS: `camera` (Android-only flow), `file-picker` (no iOS
document fixture), `date-display` (`displayMode` is Material-only; the UIKit mode
is fixed at construction).
