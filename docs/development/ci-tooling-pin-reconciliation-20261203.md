# TASK-68 CI tooling pin reconciliation

The working branch started at `03ab8e8d2939a36d317b929bc98edc0d837b3218`. Live Kotlin and build-source hashes were checked against `main` at `d54fc25055fb2e8bf3cc65910895654e112702f0`. Hashes for the workflow and tooling edited in this change bind the corresponding new bytes. The archived inverse manifests and historical source bindings retain their original pins.

## Hosted baseline

| Run and attempt | Job | Result | Artifact |
| --- | --- | --- | --- |
| [47149662878](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/47149662878), 1 | 144407314760, tooling | Exit 1. 3,877 reported tests, 34 failures, 60 errors | None |
| [47153015720](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/47153015720), 1 | 144419385287, identity-verification | Exit 1. 539 JS and 515 Wasm browser cases passed across 179 JUnit reports. The Showcase Wasm test executable hit Java heap exhaustion during compilation. | [identity-linux-browser-junit-summary](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/47153015720/artifacts/15754620787) |

Both hosted runs used `d1de700d5850c013129fab3250d997cca92a8a17`. The `gh run view` job log was empty locally. The job-log API returned the original diagnostics.

```sh
gh api repos/NativeCmpKit/NativeCmpKit/actions/jobs/144407314760/logs
gh api repos/NativeCmpKit/NativeCmpKit/actions/jobs/144419385287/logs
```

The offline summary named 65 complete module names across failed lanes. The failure inventory recovered three more from the truncated iOS lane record. Its nine errors and 21 failures came from slider CLI preflight and the related UI specification, wiring and split routing controls. Failed-lane lists also include modules that shared a lane and passed.

The live source checks now admit the exact updated Camera, Remote IO, WebView, AppKit and UIKit inputs. The UIKit declaration lists retain the existing narrow selectors. The Picker class selector now requires the seventh authored case for the unsupported-parent contract on every host. The same three GTK dialog cases retain their existing non-Linux disposition. The historical Android WebView saver inverse still reconstructs the original digest after peeling the reviewed rejected-request state field.

The Linux browser profile runs the Showcase Wasm tests in a second Gradle invocation after stopping the first daemon. It uses one worker and a 4 GiB heap with in-process Kotlin compilation. The first invocation still runs the library browser tests and compiles both sample bundles. Safari requests a 1280×900 window and tries to focus the canvas once after ten seconds if the Home button semantics node is still absent. The check continues to require real pointer navigation to Buttons and an empty post-click error list.

## Local verification

The direct CI command was `PYTHONPATH=scripts/ci python3 -B -m unittest MODULE`, once per selected module. The table shows the final direct reruns for the independently identified failing modules and the two requested companion modules. An explicit-module replay through the hosted runner's `_discover([module])` loader then passed all 25 modules and 466 tests, with exit 0 for each module.

| Module | Tests | Direct exit |
| --- | ---: | ---: |
| `test_adaptive_controls_native_matrix_source` | 8 | 0 |
| `test_android_camera_callback_configure_once793` | 9 | 1 |
| `test_android_camera_callback_native_focus` | 6 | 0 |
| `test_android_io_remote_documents` | 35 | 0 |
| `test_android_io_remote_routing` | 9 | 0 |
| `test_android_webview_stop_redirect_recovery` | 17 | 1 |
| `test_camera_ios_ownership_native_focus` | 10 | 0 |
| `test_cross_browser_verify` | 6 | 0 |
| `test_desktop_webview_literal_matrix` | 6 | 0 |
| `test_ios_adaptive_controls_native_focus` | 7 | 0 |
| `test_ios_slider_recovery_focus` | 13 | 0 |
| `test_ios_ui_related_native_focus` | 15 | 0 |
| `test_ios_ui_related_native_wiring` | 12 | 0 |
| `test_ios_ui_split664_native_routing` | 71 | 0 |
| `test_ios_webview_current_request_metadata` | 20 | 0 |
| `test_library_tests` | 50 | 0 |
| `test_macos_share_appkit_lifecycle_runner` | 33 | 0 |
| `test_macos_share_appkit_only_route607` | 37 | 0 |
| `test_macos_share_key_wait_observation` | 14 | 0 |
| `test_picker_batch_focus` | 8 | 0 |
| `test_sample_file_saver_feedback` | 2 | 0 |
| `test_webview_content_policy_native_focus` | 19 | 0 |
| `test_webview_content_policy_source` | 15 | 0 |
| `test_webview_identity_recovery` | 10 | 0 |
| `test_workflow_matrix` | 34 | 0 |

The two direct exit-1 modules each contain checks that require exact November fixture inputs. Plain unittest naming bypasses the hosted loader's existing bindings. The direct runs encountered eight failures or errors in those historical cases. The hosted-loader reruns executed the same 26 cases successfully with the original bound snapshots.

The explicit-module replay used this invocation from the repository root. It never enumerated the CI directory.

```sh
PYTHONPATH=scripts/ci TMPDIR=/root/.cache/nativecmpkit-task68-tmp python3 -B - MODULE <<'PY'
import sys
import unittest
from offline_tooling_ci_parallel734 import _discover

result = unittest.TextTestRunner().run(_discover(sys.argv[1:]))
raise SystemExit(not result.wasSuccessful())
PY
```

That invocation covered all modules named by the failure summaries and inventory, plus the two companion modules. The combined result was 840 Python cases across 70 explicit modules, with exit 0 for each module after historical binding or sparse-input recovery. The four related iOS modules also ran together through the same loader with exit 0 and 111 cases. Their module arguments were `test_ios_slider_recovery_focus test_ios_ui_related_native_focus test_ios_ui_related_native_wiring test_ios_ui_split664_native_routing`.

The sparse checkout omits the AppInfo receipt needed at import by `test_ios_modal_xcui_fixture_recovery`. Its direct run exited 1 in the sparse checkout and exited 0 with two tests in a temporary snapshot containing the verbatim Git blob at `docs/development/evidence/apple-appinfo-exact-template-20261101/actual006/receipt.json`. The migration verifier also exited 1 in the sparse checkout at the missing `docs/migration/git/upstream-refs.txt`. A temporary snapshot with the tracked migration archives passed all checks. The owner-protected test was excluded from the snapshot.

| Command | Exit | Tests or checks |
| --- | ---: | ---: |
| `python3 -B -m unittest discover -s scripts/development` | 0 | 114 |
| `PYTHONPATH=scripts/development python3 -B -m unittest test_preview_boundary_batch` | 0 | 6 |
| `python3 -B -m unittest discover -s scripts/migration` | 0 | 97 |
| `python3 -B -m unittest discover -s scripts/audit` | 0 | 35 |
| `python3 -B -m unittest discover -s scripts/dependencies` | 0 | 402 |
| `python3 -B scripts/migration/verify_migration.py` in the temporary snapshot with the updated workflow | 0 | 675 |
| `bash -n` on each updated workflow run block | 0 | 2 shell blocks |

These are Python, source, mock WebDriver and shell results. The changed Wasm memory budget and Safari behavior still require hosted execution on their respective runners. The earlier hosted results remain baseline evidence.
