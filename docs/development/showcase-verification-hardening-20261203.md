# Showcase verification hardening

TASK-42 was implemented on `t3/showcase-verification-hardening` from
`b8a6e49cad34f3c2e7379c35a6b0d138e65d138e`. The prior jobs supplied baseline
evidence. The changes require new hosted sessions for runtime verdicts.

## Prior hosted evidence

| Platform | Run / attempt / job | Revision | Retained evidence |
| --- | --- | --- | --- |
| Android API 35 phone | [47025757932 / 1 / 143978144265](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/47025757932/job/143978144265) | `78e439c1de493bf256e3ad34ebcc26574853d12b` | `showcase-android-apk-1`, Android session connection artifact. Build, emulator startup and connection upload succeeded. Job cancelled during hold. |
| iPhone Simulator | [47032227354 / 1 / 143999616132](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/47032227354/job/143999616132) | `5b4c94634080b28d9a1601d24cfca7bc31e2e70f` | `showcase-ios-app-1`, iOS session connection artifact. Simulator app, XCTest build, startup, upload and hold succeeded. Job cancelled during teardown. |

GitHub run metadata was available. The job log API returned a missing blob,
the attempt log ZIP was empty, and neither run published a functional JSON
artifact. I inspected connection expiry metadata without retaining endpoint
details. Historical v4.4.2 reports supply the earlier positive share and
negative double-tap comparator.

## Diagnosis and changes

- **Android camera permission.** The baseline unconditionally appended
  `blocked` and never opened the Camera permission row. This was a Showcase
  automation coverage gap. The sample declares CAMERA, and the pinned Android
  backend supports app reset and PermissionController windows. The flow now
  starts with clean app state, scopes the request to the Camera row, denies it
  through PermissionController, asserts the updated rationale, then grants it
  through the second OS prompt and asserts the app's grant state. The Android
  bulk-permission flow also receives a clean start so the earlier single
  permission result cannot change the prompt.
- **Android file saver.** The baseline unconditionally appended `blocked`
  without choosing an image or opening DocumentsUI. The setup previously
  tolerated fixture seeding into a path unavailable to the picker, and did not
  check provider or indexing readiness. The workflow now requires fixtures in
  shared Download, a resolvable CREATE_DOCUMENT handler and the indexed PNG.
  The flow selects the seeded photo, waits for preparation, verifies native
  save cancellation, retries and asserts the successful save callback. The
  flow checks cancellation and successful export. PNG bytes, dimensions and
  corrupt inputs still require their own coverage evidence.
- **iOS double tap.** The prior v4.4.2 probe recorded the AXe fallback with no
  double-count increment. The pinned driver suppresses the XCTest error and
  reports a fallback method. The new flow asserts the single tap and long press
  first, tries native/default double tap, and retries a missed increment once
  using explicit AXe down/up timing. It still requires `Double: 1` and
  includes the counter and both methods on failure.
  [Historical v4.4.2 capture](https://github.com/NativeCmpKit/NativeCmpKit/blob/a3d12b007fa50bf3ba89758474f4984ba90227d0/screenshots/ios/functional-iphone-simulator.json).
- **iOS share.** The original predicate accepted two Apple owners and required
  generic alert classification. The pinned XCTest source also probes
  `com.apple.ShareSheet`. The driver now recognizes that owner and can use
  the active share-owned window with window-scoped native actions when
  `alert.present` omits it. The previous phone-sheet path also sent `label`
  to `alert.dismiss`, which rejects that parameter at the pinned revision.
  Named close now uses `alert.deny` with the observed label. Dismissal requires a native close control
  or an outside point checked against modal content, plus the fresh in-app
  dismissal callback. The December 3 surface payload is missing, so the exact
  presentation in that run remains unclassified.
  [Pinned XCTest remote bundle list](https://github.com/ui-test-actions/ui-test-actions/blob/8d1fdc28f271bcc12778255d803723ab76a0c033/ios_xctest/RunnerTests/UitaXCTestRunner.swift#L29-L37).
- **iOS HTTP 530.** The connection artifact was published at 04:27:24 UTC and
  its `expires_unix` was 04:57:21 UTC. The Android artifact was published at
  03:17:21 UTC and expired at 03:47:21 UTC. In the workflow the duration input
  reaches start and hold. The pinned server sets its deadline and the published
  expiry from that value. Cloudflare Quick Tunnel maintenance has no separate
  30-minute timer in the pinned code. The evidence supports ordinary expiry of
  a 30-minute session. The unavailable raw transcript leaves individual
  request timing unverified.
  [Pinned session lifetime](https://github.com/ui-test-actions/ui-test-actions/blob/8d1fdc28f271bcc12778255d803723ab76a0c033/session.py#L904-L936),
  [pinned transport maintenance](https://github.com/ui-test-actions/ui-test-actions/blob/8d1fdc28f271bcc12778255d803723ab76a0c033/transports.py#L93-L105).

The functional runner exposes five groups and explicit flow selection, with
inclusive resume in canonical suite order. It atomically saves completed
verdicts, stops on session teardown and records the interrupted flow without
marking the remaining suite failed. It checks text variants together from
bounded snapshots instead of waiting the full selector timeout for each field.
Screenshots still use stable capture and no longer force a bound accessibility
snapshot. Resume across a new session uses a separate output directory and
retains distinct hosted provenance in the existing recorder.

Desktop verification selects the existing two Showcase Compose UI tests on
Linux, macOS or Windows and validates their fresh JUnit XML. Browser
verification exercises each production distribution in its own Chromium page
and loopback origin. It clicks the real canvas at locations exposed by Compose
semantics, checks Home navigation and two successive counter updates, and
writes one PNG per target. See the [automation README](../../showcase/automation/README.md)
for invocation.

## Local verification

| Command | Exit | Result |
| --- | --- | --- |
| `python3 showcase/generate_coverage.py` | 0 | 89 rows, generated evidence unchanged |
| `python3 showcase/automation/check_flows.py` | 0 | 33 flows, 5 groups, 33 mappings |
| `python3 showcase/automation/check_dispatch.py` | 0 | 4 documented releases and 3 workflow pins. The pinned external checkout also passed with `--client-dir`. |
| `TMPDIR=/dev/shm python3 -B -m unittest discover -s showcase -p test_contract.py` | 0 | 17 checks |
| `python3 -B showcase/automation/check_coverage.py` | 0 | 89 rows, 4 tablet rows, zero errors |
| `TMPDIR=/dev/shm PYTHONPATH=scripts/ci python3 -B -m unittest scripts/development/test_preview_boundary_batch.py scripts/ci/test_workflow_source.py` | 0 | 22 workflow boundary and source checks. The named `scripts/ci/test_workflow_permissions.py` is absent from this revision. |
| `TMPDIR=/dev/shm python3 -B scripts/migration/verify_migration.py --workflow-source-only` | 0 | 131 workflow checks and 11 distinct action pins |
| `git diff --check` | 0 | No whitespace issues |

Local synthetic harness probes also passed. Chromium 153 with Playwright
1.60.0 exercised the browser runner against two synthetic fixtures reproducing
the positioned Compose semantics overlay and canvas click path. A synthetic
Desktop JUnit probe accepted two fresh passed cases and rejected stale and
skipped results. These probes qualify the runner plumbing. Android Emulator,
iOS Simulator, Desktop JVM and generated JS/WasmJS runtime passes remain
pending hosted execution. No new run, attempt, job or CI artifact was created
in this task.
