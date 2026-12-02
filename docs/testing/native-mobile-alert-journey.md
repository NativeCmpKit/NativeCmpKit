# Hosted NativeCmpKit alert journey

The NativeCmpKit sample runs on an owned Android API 35 phone emulator and an
owned iPhone simulator. The tests use the verified UI Test Actions v4.2.4 commit
`ba613cfd496c4bac706ce012fa6f0672e6cb7890` through its Python SDK. A single client
uses a pooled runner-local HTTP connection with per-device ownership. The Android
accessibility daemon observes the UI and injects taps. The iOS simulator uses the
native accessibility bridge or its persistent AXe fallback. The repository's
allowlisted checkout action fetches the source at the verified commit.
[UI Test Actions release](https://github.com/ui-test-actions/ui-test-actions/releases/tag/v4.2.4)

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
records the configured backends and the engine that observed the alert. The
v4.2.4 iPhone run passed all four outcomes with AXe only and with AXe plus
XCTest. The Android v4.2.4 run is pending.
[Released iOS integration guide](https://github.com/ui-test-actions/ui-test-actions/blob/ba613cfd496c4bac706ce012fa6f0672e6cb7890/docs/automation.md#optional-ios-simulator-accessibility)
[Hosted iPhone results](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46248768481/artifacts/15306173705)

Set `ios_automation_backend=retest` to run the journey with standalone XCTest,
AXe only, and AXe with XCTest in one hosted job. Each run uses a fresh owned
iPhone simulator and has its own artifact subdirectory. An automation failure
marks the job failed after the other configurations run. The profiles also
accept the individual selections `xctest`, `axe`, and `axe-xctest`.

The AXe-only journey starts its session directly after app launch to exercise
the retry behavior introduced upstream in v4.2.3. The combined journey follows
the documented AXe readiness procedure.
[UI Test Actions issue #20](https://github.com/ui-test-actions/ui-test-actions/issues/20)

The first hosted XCTest route reached the alert on an iPhone Air with iOS 26.5.
The bound screenshot showed **Ok** and **Cancel**. The driver reported a
320 × 480 viewport, and the semantic tap on **Cancel** failed with
`element_not_found`. UI Test Actions v4.2.3 fixed the viewport that standalone
XCTest uses. The current journey requires XCTest observations and a valid
viewport, then verifies Cancel against the visible alert. A failure retains
the viewport and a bounded full observation, including offscreen nodes.
[UI Test Actions issue #22](https://github.com/ui-test-actions/ui-test-actions/issues/22) · [Hosted evidence](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46214353028/artifacts/15292012232)

The v4.2.4 standalone run had a valid viewport. Its single reported Cancel tap
closed the first alert and opened the underlying **Enter Name** dialog. UI Test
Actions v4.3.1 changes standalone XCTest to activate the matched modal element.
The v4.3.1 NativeCmpKit retest reached an HTTP 504 in `app.wait_ready` before
the first tap. Its later diagnostic snapshot reached the sample menu.
Set `ios_automation_backend=xctest-v432` on
`identity-apple-sample-automation` to retest that fix on a fresh simulator. The
job checks out v4.3.2 at signed commit `f873dd459db7f7aae30c88108f05c8e70a169e65`.
If the read-only readiness command returns an explicitly retryable driver
timeout, the job retains the first error and performs the same check once more.
The retest requires one semantic Cancel activation, a closed alert, an
actionable sample screen and an absent **Enter Name** dialog. It retains a
snapshot-bound screenshot after Cancel and continues the other three outcomes.
[UI Test Actions issue #33](https://github.com/ui-test-actions/ui-test-actions/issues/33) · [v4.3.1 run](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46264229620/artifacts/15311608837) · [v4.3.2 release](https://github.com/ui-test-actions/ui-test-actions/releases/tag/v4.3.2)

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
