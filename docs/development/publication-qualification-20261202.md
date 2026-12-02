# NativeCmpKit publication qualification, 2026-12-02

TASK-04 / NC-P0-04 covers issues #2, #3, #38, and #40. The task branch starts from `814f2d7961ef2f520f72f445776144270c0d680e` on `development/preview-hardening`. Local evidence covers the task changes in this report's commit. Hosted execution, issue closure, release authorization, signing, and publication remain pending.

## Publication inventory

The checked-out identity manifest, Gradle settings, and convention applications agree on 23 roots under `io.github.apdelrahman1911.nativecmpkit`. A read-only comparison against `origin/main` at `a2c48c0b9ebf3524192e680ecd4becc1f2880bb8`, with the historical `kira-` prefix translated and the nested permissions paths flattened, found 23 matches, zero missing roots, and zero extras. The tag preflight now refuses inventory drift even if the manifest and Gradle configuration omit the same root. Media, Notifications, and Maps prototype modules remain outside the configured publication inventory. The published Permissions Notifications submodule is included.

Each entry in the table has a source-level match. Artifact evidence is pending for every entry. The verification staging tasks select metadata and desktop for `desktop`, and metadata, Android, desktop, JS, WasmJS, iOS arm64, and iOS Simulator arm64 for `all`. This gives 46 coordinates in desktop staging and 161 in all-target staging. The same publication convention supplies the POM, checks generated GMM identities and redirect paths, attaches reproducible companion notices, and embeds module-scoped notices in JVM artifacts and AARs. The two JNI roots additionally require exact native resource and crate notice checks.

| Artifact ID | Gradle project | Source match |
| --- | --- | --- |
| `nativecmpkit-camera-picker` | `:nativecmpkit-camera-picker` | Yes |
| `nativecmpkit-core` | `:nativecmpkit-core` | Yes |
| `nativecmpkit-cupertino-icons` | `:nativecmpkit-cupertino-icons` | Yes |
| `nativecmpkit-file-picker` | `:nativecmpkit-file-picker` | Yes, JNI |
| `nativecmpkit-file-picker-coil` | `:nativecmpkit-file-picker-coil` | Yes |
| `nativecmpkit-geo` | `:nativecmpkit-geo` | Yes |
| `nativecmpkit-io` | `:nativecmpkit-io` | Yes |
| `nativecmpkit-navigation` | `:nativecmpkit-navigation` | Yes |
| `nativecmpkit-permissions` | `:nativecmpkit-permissions` | Yes |
| `nativecmpkit-permissions-background-location` | `:nativecmpkit-permissions:nativecmpkit-permissions-background-location` | Yes |
| `nativecmpkit-permissions-bluetooth` | `:nativecmpkit-permissions:nativecmpkit-permissions-bluetooth` | Yes |
| `nativecmpkit-permissions-calendar` | `:nativecmpkit-permissions:nativecmpkit-permissions-calendar` | Yes |
| `nativecmpkit-permissions-camera` | `:nativecmpkit-permissions:nativecmpkit-permissions-camera` | Yes |
| `nativecmpkit-permissions-contacts` | `:nativecmpkit-permissions:nativecmpkit-permissions-contacts` | Yes |
| `nativecmpkit-permissions-core` | `:nativecmpkit-permissions:nativecmpkit-permissions-core` | Yes |
| `nativecmpkit-permissions-gallery` | `:nativecmpkit-permissions:nativecmpkit-permissions-gallery` | Yes |
| `nativecmpkit-permissions-location` | `:nativecmpkit-permissions:nativecmpkit-permissions-location` | Yes |
| `nativecmpkit-permissions-microphone` | `:nativecmpkit-permissions:nativecmpkit-permissions-microphone` | Yes |
| `nativecmpkit-permissions-notifications` | `:nativecmpkit-permissions:nativecmpkit-permissions-notifications` | Yes |
| `nativecmpkit-permissions-wifi` | `:nativecmpkit-permissions:nativecmpkit-permissions-wifi` | Yes |
| `nativecmpkit-share` | `:nativecmpkit-share` | Yes, JNI |
| `nativecmpkit-ui` | `:nativecmpkit-ui` | Yes |
| `nativecmpkit-webview` | `:nativecmpkit-webview` | Yes |

## Main and BUILD branch reconciliation

Read-only references reviewed with `git show`.

| Reference | Finding |
| --- | --- |
| `80584cc67fa085e1e7095216920863f204cc6b22` | The task branch already translates main's modular roots, convention group and Android namespaces to the NativeCmpKit identity. POMs retain both authors and point to the transferred repository. The shared convention supplies LICENSE, NOTICE and third-party materials to all roots and now includes the README in Javadoc JARs as main does. |
| `ede70d74fd7bbf979e720ba3f4f7e130eb7bbf0a` | Both JNI Cargo lockfiles are tracked. The JavaFX convention selects the same five host classifiers, using the task branch's catalogue pin. The published WebView metadata contract remains host-neutral and requires staged-artifact inspection. |
| `7bce64361b4d3bf0d99cf1440fea5892ff141e7f` | Main excludes its `licenses/native-cargo` tree from companion notices and uses its own native notice collection layout. The task branch's consumer verifies every checked-in file under `licenses/` and separately verifies the module-owned native notice report and contents. Excluding that subtree here would create missing required bytes. The archive layout and inputs therefore differ from main. Main also pins native byte inputs to LF in `.gitattributes`. The task branch's identity workflow sets `core.autocrlf=false` before checkout. Cross-host exact source byte parity still needs a full assembly receipt. |
| `6fac2815a6e3e7cdb1d1d5dd5259ac59e8663eaa` | Tag and source revision POM fields are available for the paired properties `release.tag` and `release.revision`. The convention requires a matching non-snapshot version, existing tag and checked-out commit. Automatic Central release is explicitly disabled. Main's tag-triggered publisher and Maven-local staging are outside this branch's verification-only workflow contract. |
| `task/build003-main-native-validation` at `b720dd61803ed7970ed70167f8c5cf2e79967466` | Exact per-module manifest, binary set, ABI, version, and source checks were present. This task restores repeat non-cacheable preparation, the strict `copyNativeLib` alias, and refusal of the missing Cargo compiler override aliases. The read-only comparison also found differences in the Python implementation. This branch uses whole-checkout dirtiness, observed symlink checks, a separate materialized source inventory, and mandatory existing lockfiles. The reference additionally checks tracked source paths and uses regular-file opens with no-follow where supported. Those Python differences are outside the allowed implementation paths. |

Source inspection confirms the existing root `PublishToMavenLocal` hard failure and the two explicit remote publication requirements `-PnativeCmpkit.allowPublishing=true` and `-PnativecmpkitNativeMode=release`. The convention now applies the release-mode requirement to its standalone Central tasks as well. Verification staging still uses the named, canonical file repository at `build/verification-repo`, requires `-PnativecmpkitVerification=true`, and rejects arbitrary or remote repository targets in that mode. Settings retain `FAIL_ON_PROJECT_REPOS`. Gradle execution is required to qualify the changed convention.

## Issues

| Issue | Reconciliation and remaining evidence |
| --- | --- |
| #2 / BUILD-003 | Implemented at source for strict manifest validation. Explicit nonblank prebuilt input always resolves to a module subdirectory. A directory containing arbitrary files fails the exact whitelist, and staging rechecks copied bytes. Gradle now reruns validation even for unchanged inputs. Still needs hosted positive/negative packaging cases, full-matrix assembly, and producing-run provenance for every native payload. |
| #38 / BUILD-004 | Native assembly supports Linux x64/arm64, macOS x64/arm64, and Windows x64. Windows ARM64 is explicitly refused by Gradle, and the Python packager admits only the five declared slots. The Picker and Share JVM fallback loaders still derive a nonexistent `native/windows-arm64/` resource path after a system-library load fails. Their sources were excluded from this task, so runtime diagnostic parity remains open. Linux ARM64 needs genuine hosted package and JNI evidence. |
| #3 / BUILD-006 | Implemented in the resolution ledger. Current workflow profiles can exercise all 23 roots and independent consumers. This task collected source and tooling evidence. Frozen-candidate Gradle compilation, artifact and consumer execution, and original test acceptance are pending. |
| #40 / BUILD-007 | Unresolved. Checkout workflow validation checks registered sources, read-only permission declarations, direct literal action references and immutable pins. The existing online mode additionally compares the selected repository allowlist and read-only token policy. This is a lexical source check and transitive action code still needs review. The new installed-metadata preflight requires nonempty SHA256 policies in both Gradle builds and an exact checksum subset for standalone conventions. Both files are currently missing. Ordinary strict enforcement, reviewed graph/lock coverage, real tamper rejection at the current revision, and independent trust review remain outstanding. The existing runtime witness and its frozen inputs were kept byte-for-byte. |

## Local verification

| Command | Exit | Evidence |
| --- | ---: | --- |
| `python3 -B -m unittest discover -s scripts/dependencies -p 'test_*.py'` | 0 | 384 tests |
| `python3 -B -m unittest discover -s scripts/migration -p 'test_*.py'` | 0 | 95 tests |
| `python3 -B scripts/development/verify_namespace.py` | 0 | 1,848 files, 0 findings |
| `PYTHONPATH=scripts/development:tests/consumer python3 -B -m unittest test_current_identity test_gradle_module_identity test_nav_sample_contracts test_verify_native_test_results` | 0 | 45 tests |
| `python3 -B -m unittest discover -s scripts/native -p 'test_*.py'` | 0 | 26 tooling tests |
| `python3 -B scripts/migration/plan_tag_release.py --check-roots` | 0 | 23 roots, publication disabled |
| `python3 -B scripts/migration/verify_migration.py --workflow-source-only` | 0 | 97 checks, 5 workflows, 81 direct references, 11 unique pins |
| `python3 -B scripts/dependencies/check_metadata.py --source .` | 1 | Both installed verification metadata files missing |
| `git diff --check` | 0 | No whitespace errors |

The first dependency suite run detected that an earlier implementation attempt changed frozen runtime-witness inputs. Moving the installed-policy check into a separate module restored the exact frozen checksums, and the complete suite passed. Local work executed zero Gradle, native, device, or packaged-consumer tests.

## Hosted commands for the frozen candidate

Resolve the integrated candidate to a full SHA and dispatch its matching branch ref. Verify the run's `headSha` equals the frozen SHA. The dispatches below are for the lead to run after integration and capacity coordination. Use the smallest applicable profile and keep at most two queued, reserved, or running heavy jobs.

```sh
repo=NativeCmpKit/NativeCmpKit
ref=development/preview-hardening
# Set profile to one row from the table and repeat within the capacity limit.
gh workflow run build-native-libs.yml --repo "$repo" --ref "$ref" -f "profile=$profile"
gh run list --repo "$repo" --workflow build-native-libs.yml --branch "$ref" --event workflow_dispatch
gh api "repos/$repo/actions/runs/$run" --jq '{head_sha,run_attempt,conclusion}'
gh run view "$run" --repo "$repo" --attempt "$attempt" --json jobs
gh api "repos/$repo/actions/runs/$run/artifacts" --jq '.artifacts[] | {id,name}'
gh run download "$run" --repo "$repo" -n "$profile-junit-summary" -D "$evidence_dir"
```

| Profile | Evidence to retain |
| --- | --- |
| `identity-apple-package` | All 23 roots and 161 coordinates on macOS ARM64, plus that host's JNI payload and export checks |
| `identity-linux-package` | All 23 roots and 46 desktop/metadata coordinates, Linux x64 payload and exports |
| `identity-linux-arm64-package` | All 23 roots and 46 desktop/metadata coordinates, Linux ARM64 payload and exports |
| `identity-apple-intel-package` | All 23 roots and 46 desktop/metadata coordinates, macOS x64 payload and exports |
| `identity-windows-package` | All 23 roots and 46 desktop/metadata coordinates, Windows x64 payload and exports |
| `identity-linux-consumer` | Independent Linux x64 packaged JNI resolution/execution and staged JVM API receipt |
| `identity-apple-consumer-package` | Independent packaged desktop, Android JVM host, iOS simulator, JS and Wasm consumer receipts. Record the iOS device framework link separately. |
| `identity-linux-picker`, `identity-apple-appkit-share`, `identity-windows` | Separate owned portal, real AppKit, and Windows source/runtime tests where required by the issue acceptance criteria |

The package profiles collect native crate notices before staging. The all-target profile runs the following staging and inspection commands with the workflow's pinned candidate version. Desktop profiles set `TARGETS=desktop`, pass `--target desktop` to the checker, and select the real runner's native platform. Linux ARM64 desktop staging adds `-Pkotlin.internal.mpp.allowMultiplatformPublicationsOnUnsupportedHost=true`.

```sh
test "$(git rev-parse HEAD)" = "$GITHUB_SHA"
version=0.1.0-preview.1
./gradlew stageVerificationPublications \
  -PnativecmpkitVerification=true -PnativecmpkitVerificationTargets=all \
  -PnativeCmpkit.version="$version" \
  --max-workers=1 --no-parallel --no-configuration-cache --no-build-cache
python3 -B tests/consumer/verify_artifacts.py \
  --repository build/verification-repo --version "$version" \
  --native-platform macos-arm64 --expected-native-revision "$GITHUB_SHA" \
  --output build/ci-identity/publication-artifacts.json
```

The current identity package profiles stage one native host at a time. For full-matrix qualification, collect the output of the following command from each of the five clean producer checkouts at the same SHA and version.

```sh
./gradlew :nativecmpkit-file-picker:prepareNativeResources :nativecmpkit-share:prepareNativeResources \
  -PnativeCmpkit.version="$version" \
  --max-workers=1 --no-parallel --no-configuration-cache --no-build-cache
```

Add the Linux ARM64 Kotlin host option there as well. Retain the producing run, attempt, job and artifact IDs and exact module-specific `build/native-libs` trees. Assemble the disjoint host entries under `$prebuilt/nativecmpkit-file-picker` and `$prebuilt/nativecmpkit-share`, preserving `native/<platform>/` paths. On a fresh macOS ARM64 verification runner with the same frozen checkout and collected native notices, run:

```sh
./gradlew stageVerificationPublications \
  -PnativecmpkitVerification=true -PnativecmpkitVerificationTargets=all \
  -PnativeCmpkit.version="$version" -PnativecmpkitNativeMode=release \
  -PnativecmpkitNativePrebuiltDir="$prebuilt" \
  --max-workers=1 --no-parallel --no-configuration-cache --no-build-cache
python3 -B tests/consumer/verify_artifacts.py \
  --repository build/verification-repo --version "$version" \
  --expected-native-revision "$GITHUB_SHA" \
  --output build/ci-identity/full-matrix-publication-artifacts.json
```

Omitting the platform selector makes the last command require all five payload slots. The existing verification workflows provide no single dispatch that gathers those five same-revision trees and stages the combined candidate. Independent packaged JNI runs against those exact JARs on all five hosts are separate evidence. Full matrix inspection alone does not run JNI.

For #2, use a fresh disposable prebuilt input on a hosted runner. The following command must fail in native validation because the explicit nonempty module input contains junk and lacks the required native binary and manifest.

```sh
invalid=$(mktemp -d "$RUNNER_TEMP/nativecmpkit-invalid.XXXXXX")
mkdir "$invalid/nativecmpkit-file-picker"
printf 'invalid\n' > "$invalid/nativecmpkit-file-picker/junk"
./gradlew :nativecmpkit-file-picker:prepareNativeResources \
  -PnativeCmpkit.version="$version" -PnativecmpkitNativePrebuiltDir="$invalid" \
  --max-workers=1 --no-parallel --no-configuration-cache --no-build-cache
```

Use the same verification task to check each module's exact valid input, a foreign-only input, a changed manifest or binary, and repeated identical valid inputs. Record the task outcome, rejection cause, and the prepared bytes. For a pre-existing authorized release tag, `git merge-base --is-ancestor HEAD refs/remotes/origin/main` and `python3 -B scripts/migration/plan_tag_release.py --ref "$GITHUB_REF"` check ancestry, tag identity, and inventory. The tag preflight does not publish.

Record the frozen SHA, run, attempt, job, artifact, exact command, exit status, and actual executed test counts for every hosted result. Zero hosted runs, attempts, jobs, or artifacts were produced for this task.
