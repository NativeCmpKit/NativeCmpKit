# Upstream issue draft

## iOS double-tap fallback conceals XCTest failure and can report timing it did not apply

**Version.** ui-test-actions v4.4.2, commit
`8d1fdc28f271bcc12778255d803723ab76a0c033`. Follow-up to
[ui-test-actions #24](https://github.com/ui-test-actions/ui-test-actions/issues/24).

**Reproduction.**

1. Start the NativeCmpKit Showcase on iPhone 17 Pro, iOS 26.5, with AXe 2.1.1
   and `UI_TEST_IOS_XCTEST_RUN` configured. Confirm the runner startup message.
2. Open Adaptive Clickable. Locate the center of the “Tap me” control.
3. Send `pointer.double_tap` with the center coordinates and no `hold_ms`.
4. Compare the returned `method` with the XCTest runner logs and the in-app
   counter. A delivered double tap should increment `Double` once. The
   original repro sent `{"x":201,"y":226}` on the cited iPhone viewport.

**Observed evidence.** The v4.4.0 report recorded
`{"taps":2,"x":201,"y":226,"method":"axe_serve_double_tap","interval_ms":80}` with
the XCTest runner started, and the app showed `Clicks: 2 · Long: 0 · Double: 0`.
The later v4.4.2 probe again recorded the flow as blocked on AXe fallback. The
latest December 3 job log and gesture response are unavailable, so the exact
failure from that job cannot be attributed to a specific backend.
[Original report and follow-up](https://github.com/ui-test-actions/ui-test-actions/issues/24),
[v4.4.2 run](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46353388720),
[v4.4.2 archived flow result](https://github.com/NativeCmpKit/NativeCmpKit/blob/a3d12b007fa50bf3ba89758474f4984ba90227d0/screenshots/ios/functional-iphone-simulator.json).

**Confirmed in pinned source.** When an XCTest client exists and the request
has no hold, `_double_tap` catches `OSError`, `RuntimeError` and `ValueError`
from the XCTest call and discards the exception. The caller cannot distinguish
an unavailable client from an attached client whose tap failed. When AXe serve
is unavailable, the batch branch sends two down/up steps without an explicit
inter-step delay while returning the same `interval_ms` value as the timed
serve branch. A unit reproduction can force the XCTest tap to raise and disable
AXe serve, then compare the returned timing to the arguments sent to
`_axe_oneshot`.
[Pinned _double_tap implementation](https://github.com/ui-test-actions/ui-test-actions/blob/8d1fdc28f271bcc12778255d803723ab76a0c033/ios_axe.py#L1075-L1102).

**Expected.** Expose a sanitized fallback reason and whether either attempted
backend accepted the input. Apply the reported inter-tap timing or report that
the batch engine does not control it. Qualify dispatch with a real iOS
simulator assertion on the Compose double-tap counter in addition to mock
command routing tests.
