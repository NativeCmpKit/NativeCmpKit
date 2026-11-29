# Hosted NativeCmpKit alert journey

The NativeCmpKit sample runs on an owned Android API 35 phone emulator and an
owned iPhone simulator. The tests use the verified UI Test Actions v4.2.2 commit
`b26ae05859d24b771ccc52aaaa2c38e434bc3870` through its Python SDK. A single client
uses a pooled runner-local HTTP connection with per-device ownership. The Android
accessibility daemon observes the UI and injects taps. The iOS simulator uses the
native accessibility bridge or its persistent AXe fallback. The repository's
allowlisted checkout action fetches the source at the verified commit.
[UI Test Actions release](https://github.com/ui-test-actions/ui-test-actions/releases/tag/v4.2.2)

Use the `identity-linux-sample-automation` or `identity-apple-sample-automation`
profile in the manual native verification workflow. Both profiles build the
normal sample, open **Adaptive Alert Dialog** from its home screen, and verify
four outcomes.

1. Open the alert, press **Cancel**, and verify that the alert closes and the sample still responds.
2. Reopen the same alert, press **Ok**, and verify that it closes again.
3. Open the single-button alert and verify that no Cancel control is present. Confirm and check the screen is still usable.
4. Restart the app, reenter the sample, and verify that the previously closed alert remains closed.

The iPhone profile defaults to `ios_automation_backend=axe-xctest`. The workflow
opens the owned Simulator window and, after app launch, checks the AXe tree before
starting the persistent session. The released `UitaXCTestRunner` is attached to
that same simulator. UI Test Actions chooses its native accessibility backend and
escalates observation to XCTest for system sheets when appropriate. The receipt
records the configured backends and the engine that observed the alert. Hosted
verification of this alert journey with both backends is pending.
[Released iOS integration guide](https://github.com/ui-test-actions/ui-test-actions/blob/b26ae05859d24b771ccc52aaaa2c38e434bc3870/docs/automation.md#optional-ios-simulator-accessibility)

Use `ios_automation_backend=axe` to select the persistent bridge and AXe without
XCTest. Use `ios_automation_backend=xctest` for standalone XCTest. This selection
requires `ios_xctest` observations. The startup error in the earlier AXe session
remains tracked upstream. [UI Test Actions issue #20](https://github.com/ui-test-actions/ui-test-actions/issues/20)

The first hosted XCTest route reached the alert on an iPhone Air with iOS 26.5.
The bound screenshot showed **Ok** and **Cancel**. The driver reported a
320 × 480 viewport, and the semantic tap on **Cancel** failed with
`element_not_found`. The XCTest failure path now retains a bounded full
observation, including offscreen nodes, for further diagnosis.
[UI Test Actions issue #22](https://github.com/ui-test-actions/ui-test-actions/issues/22) · [Hosted evidence](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46214353028/artifacts/15292012232)

The SDK settles after mutations and requests snapshot diffs. A post-action
observation error leaves the original tap recorded and fails the journey without
repeating the tap. A server-side
batch checks that the underlying button is actionable after each dismissal
and that the dialog message is absent. The artifact
retains the compact alert observation, a snapshot-bound screenshot, action
timings, device provenance, and the exact NativeCmpKit and driver revisions.
The screenshot, its `alert-evidence.json` receipt, and completed action diffs
are available if a later interaction fails. A failure also requests a fresh
observation and a bound screenshot of that state. Runtime counts come
from the completed assertions. The device
tests for file providers, popover anchoring and permission dialogs, and the release's
physical-device checklist retain their own procedures.
[Workflow](../../.github/workflows/build-native-libs.yml) · [Physical-device procedure](nativecmpkit-physical-device-verification.md)
