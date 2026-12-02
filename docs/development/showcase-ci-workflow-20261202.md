# Showcase mobile verification workflow

The port uses the workflow at `a3e0254ce620387cee3cb9253905e794d0170240` on the historical Showcase branch. The local `origin/main` at `a2c48c0b9ebf3524192e680ecd4becc1f2880bb8` contains no showcase-ui.yml. The handover's SHOWCASE-HANDOVER.md, UI-TEST-ACTIONS-STATUS.md and docs/handover/WORKFLOW-INDEX.md identify the producer and the scope of its device evidence. The integration base is `9c41ee7a8a24dc268dcc394c0f0b1f37c8fa9e8e`.

Dispatch the workflow manually with one available hosted slot for a single platform or two for both. Build mode produces the Debug APK or a zipped NativeCmpKit simulator app. Session mode also boots the selected device class, installs the app and publishes a temporary connection artifact for the matching Showcase SDK. Supply each selected platform's lowercase SHA-256 digest of a fresh high-entropy private token. Keep the token itself with the client. Session duration accepts 1 through 60 minutes. Use the client instructions in [the automation guide](../../showcase/automation/README.md) to execute and record flows.

Both jobs use the existing action pins, JDK 17 and Android compile platform 37.0. Android sessions use an API 35 Google APIs emulator. The iOS job builds the NativeCmpKit shared scheme, which invokes `:sample:common:embedAndSignAppleFrameworkForXcode`. Live iOS sessions build the upstream XCTest runner with the hosted Xcode and select an available iPhone or iPad by UDID. Simulator availability, AXe accessibility and Android KVM readiness depend on the hosted runner.

## UI Test Actions

The upstream annotated tags resolve to the following commits. The workflow checks out the SDK's matching server revision before running its lifecycle entry point. Its direct GitHub Actions references all occur in existing verification workflows.

| Release | Peeled commit | Showcase evidence |
| --- | --- | --- |
| v4.4.2 | `8d1fdc28f271bcc12778255d803723ab76a0c033` | Selected server and client. Historical iPhone run 46353388720 confirmed share closure with an outside tap and observed the AXe double-tap fallback. |
| v4.5.3 | `1ff0a4755b6907217f34b7c2977138bc9cb8ed08` | Upstream changed secure text readback. Integrated Showcase qualification remains pending. |

## Verification on the integration base

| Command | Exit | Observation |
| --- | ---: | --- |
| `git ls-remote https://github.com/ui-test-actions/ui-test-actions.git 'refs/tags/v4.4.2*' 'refs/tags/v4.5.3*'` | 0 | Both annotated tags and peeled commits returned |
| `python3 -B showcase/automation/check_dispatch.py --client-dir "$d/ui-test-actions"` | 0 | Four documented releases, two existing workflow pins, one v4.4.2 client checkout |
| `python3 -B showcase/automation/check_flows.py` | 0 | 33 mapped flows including two blocked |
| `python3 -B "$d/coverage/showcase/generate_coverage.py"` | 0 | Isolated Showcase checkout reproduced both tracked coverage files, 89 rows |
| `python3 -B -m unittest discover -s showcase -p test_contract.py` | 0 | Six host tests passed |
| `python3 -B -m unittest discover -s scripts/migration -p 'test_*.py'` | 0 | 95 host tests passed |
| `python3 -B scripts/development/verify_namespace.py` | 0 | 1,907 tracked source/configuration files, zero findings |
| `python3 -B scripts/migration/verify_migration.py --workflow-source-only` | 1 | Stops at registered_workflow_sources. The lead owns the addition of .github/workflows/showcase-ui.yml to VERIFICATION_WORKFLOWS. |

Separate source checks parsed the YAML, checked all 18 shell steps across the two jobs with bash -n, and matched six distinct immutable action references against existing workflows using the verifier's action parser. Hosted builds, device tests and independent packaged consumer tests executed for this port: zero.

## CI tooling audit

**Final full run:** all 3,864 cases in the 320 eligible CI modules passed in one invocation at `55342b790c4ed6fb207df34eba0d6420ed96be5d` using the short private path shown below. Exit 0 in 1,916.237 seconds, zero failures, errors or skips. This includes the archived source controls through their original repository bindings and time limits.

The 320 eligible modules were selected by the repository's two-lane CI runner. Its loader preserves the bindings for controls that certify historical revisions. Direct unittest loading bypasses those bindings. The first reported suite used the CI tooling from the integration base in the sparse worktree. It exited 1 after 3,833 unittest executions in 2,145.386 seconds, with 17 failures and 95 errors. Counts include subtest errors and failures during fixture setup.

The sparse worktree lacked three tracked inputs: the Apple appinfo receipt and both desktop graph acquisition scripts. The receipt-dependent Apple tests (10 and 2) and the desktop capture tests (27) passed when run against the integration revision with those files restored in a temporary export. The initial private test environment also lacked Cargo on PATH. Historical controls with 180-second and 480-second limits timed out in the first run.

Commit `55342b790c4ed6fb207df34eba0d6420ed96be5d` updates the finite declaration inventories for iOS range, native bar, popover and saver tests. Existing focused jobs retain their original case selections. Source checks follow the configured EventKit guard, retained completion, permission-owner cleanup, Gregorian UTC picker and owned presentation delegate. The reviewed desktop changes affect JavaFX startup, the strict Gradle native resource inputs, and the AppKit parent lease and JNI bridge. Current source admission uses exact SHA-256 values. Historical fixture manifests remain at their original revisions.

Subsequent full audits used an isolated shared clone at that commit. The export excluded the protected path, restored the three tracked inputs, and put the repository's pinned Rust 1.98.0 toolchain on PATH. The commands below reproduce the audit from the worktree root with a disposable directory on disk.

```sh
v=$(mktemp -d)
revision=55342b790c4ed6fb207df34eba0d6420ed96be5d
git clone --quiet --shared --no-checkout "$PWD" "$v/repo"
git -C "$v/repo" update-ref --no-deref HEAD "$revision"
git -C "$v/repo" read-tree HEAD
git archive "$revision" -- . ':!scripts/ci/test_javafx_ordinary_success_trace.py' \
  ':!docs/development/evidence' ':!docs/testing/evidence' \
  ':!docs/migration/upstream-metadata' ':!docs/migration/upstream-updates' \
  ':!docs/migration/git' | tar xf - -C "$v/repo"
git archive "$revision" -- \
  docs/development/evidence/apple-appinfo-exact-template-20261101/actual006/receipt.json \
  docs/development/evidence/desktop-resolved-dependencies-20261030/runtime001/acquisition.init.gradle \
  docs/development/evidence/desktop-resolved-dependencies-20261030/compile-test002/acquisition.init.gradle \
  | tar xf - -C "$v/repo"
scope=$(mktemp -d /root/t17.XXXXXX)
mkdir "$scope/home" "$scope/tmp"
cd "$v/repo"
env HOME="$scope/home" TMPDIR="$scope/tmp" \
  PATH="/root/.rustup/toolchains/1.98.0-x86_64-unknown-linux-gnu/bin:$PATH" \
  PYTHONDONTWRITEBYTECODE=1 setsid --wait python3 -B scripts/ci/offline_tooling_ci_parallel734.py
```

The first invocation used the sparse worktree as its working directory and the host PATH. Each invocation used private sibling home and temporary directories. GitHub's Git Commits API returned the expected SHA for every distinct action reference, including both Gradle actions. No repository policy or hosted job was changed by those reads.

The first run at the repaired revision used a longer temporary-directory prefix and exited 1 after 3,851 executions in 1,985.232 seconds. It reported zero failures and eight errors. Seven involved Unix-domain socket paths exceeding the Linux pathname limit. The remaining error occurred during setup of the 13-case Android external-source history fixture. It exceeded the existing 180-second limit. With a short temporary path, all nine desktop media cases and the single IPC case passed. The Android fixture subsequently passed all 13 cases through the repository loader and its original timeout in 160.474 seconds.

The focused commands were `PYTHONPATH=scripts/ci TMPDIR=/tmp python3 -B -m unittest test_desktop_media_context` and `PYTHONPATH=scripts/ci TMPDIR=/tmp python3 -B -m unittest test_offline_tooling_reuse.OfflineToolingReuseControls.test_execute_scope_disposes_ipc_ready_owned_descendant_after_leader_exit`. Both exited 0. The historical binding rerun also exited 0.

```sh
PYTHONPATH=scripts/ci python3 -B - <<'PY'
import unittest
from offline_tooling_ci_parallel734 import _discover

suite = _discover(["test_android_external328_source_projection"])
result = unittest.TextTestRunner(verbosity=2).run(suite)
raise SystemExit(not result.wasSuccessful())
PY
```

## Changed files

- `.github/workflows/showcase-ui.yml`
- `docs/development/showcase-ci-workflow-20261202.md`
- `scripts/ci/android_renamed_native_pins.py`
- `scripts/ci/library_tests.py`
- `scripts/ci/macos_share_current_source_pins.py`
- `scripts/ci/test_desktop_webview_literal_matrix.py`
- `scripts/ci/test_ios_calendar_configuration.py`
- `scripts/ci/test_ios_permission_batch_focus.py`
- `scripts/ci/test_ios_permission_safety_focus.py`
- `scripts/ci/test_ios_popover_anchor.py`
- `scripts/ci/test_ios_popover_bar_recovery.py`
- `scripts/ci/test_ios_ui_state_focus.py`
- `scripts/ci/test_native_alert_delegate_contract.py`
- `scripts/ci/test_webview_content_policy_source.py`
