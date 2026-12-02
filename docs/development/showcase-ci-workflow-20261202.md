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

Separate source checks parsed the YAML, checked each shell step with bash -n, and matched six distinct immutable action references against existing workflows using the verifier's action parser. Hosted builds, device tests and independent packaged consumer tests executed for this port: zero.
