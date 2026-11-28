# Hosted NativeCmpKit alert journey

The NativeCmpKit sample runs on an owned Android API 35 phone emulator and an
owned iPhone simulator. The tests use the verified UI Test Actions v4.2.1 commit
`16d9dd505b6e5423971be15d0250bc510c604c15` through its Python SDK. A single client
uses a pooled runner-local HTTP connection with per-device ownership. The Android
accessibility daemon observes the UI and injects taps. The iOS simulator uses the
native accessibility bridge or its persistent AXe fallback. The repository's
allowlisted checkout action fetches the source at the verified commit.
[UI Test Actions release](https://github.com/ui-test-actions/ui-test-actions/releases/tag/v4.2.1)

Use the `identity-linux-sample-automation` or `identity-apple-sample-automation`
profile in the manual native verification workflow. Both profiles build the
normal sample, open **Adaptive Alert Dialog** from its home screen, and verify
four outcomes.

1. Open the alert, press **Cancel**, and verify that the alert closes and the sample still responds.
2. Reopen the same alert, press **Ok**, and verify that it closes again.
3. Open the single-button alert and verify that no Cancel control is present. Confirm and check the screen is still usable.
4. Restart the app, reenter the sample, and verify that the previously closed alert remains closed.

The SDK settles after mutations and requests snapshot diffs. A post-action
observation error leaves the original tap recorded and fails the journey without
repeating the tap. A server-side
batch checks that the underlying button is actionable after each dismissal
and that the dialog message is absent. The artifact
retains the compact alert observation, a snapshot-bound screenshot, action
timings, device provenance, and the exact NativeCmpKit and driver revisions.
The screenshot, its `alert-evidence.json` receipt, and completed action diffs
are available if a later interaction fails. A failure also requests a fresh
compact snapshot and a bound screenshot of that state. Runtime counts come
from the completed assertions. The device
tests for file providers, popover anchoring and permission dialogs, and the release's
physical-device checklist retain their own procedures.
[Workflow](../../.github/workflows/build-native-libs.yml) · [Physical-device procedure](nativecmpkit-physical-device-verification.md)
