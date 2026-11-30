# Hosted session runbook

Exact sequence for the remaining verification. Replace `<RUN>` with the
workflow run id and download the matching session artifact. The token file is
private and is never printed or committed.

All sessions use the pinned client `8d1fdc28f271bcc12778255d803723ab76a0c033`
(`--client-dir /tmp/opencode/ui-test-actions`) and the token at
`/tmp/opencode/showcase-token`.

## 1. Android phone (full functional + recapture)

```sh
gh workflow run showcase-ui.yml -R NativeCmpKit/NativeCmpKit \
  --ref feature/showcase-ui-verification \
  -f mode=session -f platform=android -f device_class=phone -f duration_minutes=90
```

```sh
gh run download <RUN> -R NativeCmpKit/NativeCmpKit \
  -n ui-session-android-phone-<attempt>-<session> -D /tmp/opencode/session-android
python3 -u showcase/automation/functional.py \
  --client-dir /tmp/opencode/ui-test-actions \
  --connection /tmp/opencode/session-android/connection.json \
  --token-file /tmp/opencode/showcase-token \
  --platform android --device api35-phone --output-root screenshots
python3 -u showcase/automation/tour.py \
  --client-dir /tmp/opencode/ui-test-actions \
  --connection /tmp/opencode/session-android/connection.json \
  --token-file /tmp/opencode/showcase-token \
  --platform android --device api35-phone --output-root screenshots --continue-on-error
python3 showcase/automation/record_functional.py \
  --functional screenshots/android/functional-api35-phone.json \
  --platform android --run <RUN> --job <JOB>
python3 showcase/automation/record.py --tour screenshots/android/tour.json \
  --platform android --run <RUN> --job <JOB>
python3 showcase/automation/compare.py
python3 showcase/automation/index.py
```

## 2. iOS phone retest

```sh
gh workflow run showcase-ui.yml -R NativeCmpKit/NativeCmpKit \
  --ref feature/showcase-ui-verification \
  -f mode=session -f platform=ios -f device_class=phone -f duration_minutes=60
```

```sh
gh run download <RUN> -R NativeCmpKit/NativeCmpKit \
  -n ui-session-ios-phone-<attempt>-<session> -D /tmp/opencode/session-ios
python3 -u showcase/automation/functional.py ... --platform ios \
  --device iphone-simulator --no-restart \
  --only clickable,slider,date-bounds,sheet-veto,webview-js,share-sheet
python3 -u showcase/automation/tour.py ... --platform ios \
  --device iphone-simulator --output-root screenshots --continue-on-error
python3 showcase/automation/record_functional.py \
  --functional screenshots/ios/functional-iphone-simulator.json \
  --platform ios --run <RUN> --job <JOB>
python3 showcase/automation/record.py --tour screenshots/ios/tour.json \
  --platform ios --run <RUN> --job <JOB>
```

The tour must capture `Adaptive Time Picker`; if the condition timeout recurs the
retry pass restarts the app once and retries that screen.

## 3. iPad

```sh
gh workflow run showcase-ui.yml -R NativeCmpKit/NativeCmpKit \
  --ref feature/showcase-ui-verification \
  -f mode=session -f platform=ios -f device_class=tablet -f duration_minutes=90
```

```sh
gh run download <RUN> -R NativeCmpKit/NativeCmpKit \
  -n ui-session-ios-tablet-<attempt>-<session> -D /tmp/opencode/session-ipad
python3 -u showcase/automation/tour.py ... --platform ios \
  --device ipad-simulator --output-root screenshots --continue-on-error
python3 -u showcase/automation/functional.py ... --platform ios \
  --device ipad-simulator --output-root screenshots
python3 showcase/automation/record.py --tour screenshots/ios/tour.json \
  --platform ios --run <RUN> --job <JOB> --tablet
python3 showcase/automation/compare.py --android-device api35-tablet \
  --ios-device ipad-simulator --output screenshots/compare-tablet --label tablet
python3 showcase/automation/index.py
```

`record.py --tablet` writes only the tablet-window rows; phone rows are never
touched. `record_functional.py` refuses `ipad-simulator` without
`--allow-device`; keep tablet functional results as separate evidence rather than
overwriting the canonical phone execution slots. For the iPad use
`record_functional.py --tablet-rows --allow-device`: the tablet rows cover
`UI-ALERT-006`, `NAV-004`, `UI-BAR-008` and `UI-SHEET-003`.

## 3.1 iOS navigation and modals (v4.4.2)

- The iOS Home list must be scrolled in 30-point steps (`pointer.scroll` clamps
  `dx`/`dy` to ±30). Three-point steps never reach the Platform APIs or
  Navigation sections, so `share-sheet`/`topbar` fail with HTTP 408. The driver
  anchors `scroll_to_top` on the “All adaptive components in a single view”
  banner and steps by 30 (`tour.py`).
- `alert.dismiss` on a share popover reports `method: outside_tap` and can
  activate “Save to Files” (upstream #44). `functional.dismiss_modal` taps a
  point outside the reported popover bounds (bottom corners, then top centre)
  and verifies `alert.present == false`.
- The iPad photo picker is a centred form sheet: tap the seeded `Kira fixture`
  tile at `(470, 585)` when the semantic label lookup does not resolve; the
  in-app `1 image picked:` readout is the assertion.

## 4. Android tablet

```sh
gh workflow run showcase-ui.yml -R NativeCmpKit/NativeCmpKit \
  --ref feature/showcase-ui-verification \
  -f mode=session -f platform=android -f device_class=tablet -f duration_minutes=90
```

```sh
gh run download <RUN> -R NativeCmpKit/NativeCmpKit \
  -n ui-session-android-tablet-<attempt>-<session> -D /tmp/opencode/session-android-tablet
python3 -u showcase/automation/tour.py ... --platform android \
  --device api35-tablet --output-root screenshots --continue-on-error
python3 -u showcase/automation/functional.py ... --platform android \
  --device api35-tablet --output-root screenshots
python3 showcase/automation/record.py --tour screenshots/android/tour.json \
  --platform android --run <RUN> --job <JOB> --tablet
python3 showcase/automation/compare.py --android-device api35-tablet \
  --ios-device ipad-simulator --output screenshots/compare-tablet --label tablet
python3 showcase/automation/index.py
```

## After every session

```sh
python3 showcase/generate_coverage.py
python3 showcase/automation/functional_matrix.py
python3 showcase/automation/check_flows.py
git add showcase screenshots && git commit -m "test(showcase): record <session> evidence"
git push
```

The driver writes results after every flow, so a session cut short still leaves a
usable partial file that `record_functional.py` merges by flow id.
