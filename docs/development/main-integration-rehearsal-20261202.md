# Main integration rehearsal · 2026-12-02

**Hold NC-P0-05.** Reviewed main `a2c48c0b9ebf3524192e680ecd4becc1f2880bb8` and candidate `27dc448450a3f146b4714c0d4aa6d0c76651f651`. The merge base is `94d2492e99d5cbc060409d94d9f88febd06222d5`. Main contributes 36 commits and the candidate 728. The live development branch advanced during review. These results apply to the two pinned revisions.

The merge requires an explicit tree resolution. Before integrating, reconcile native source custody, portable LF inputs, Coil adapter failure/short-read coverage, the independent API 35 Android consumer, same-repository case matching, notice collection retries and the published-preview installation link. Decide whether same-stage Maven artifact reruns are still required. Gaps below distinguish missing implementation or tests from unverified external-library behavior. No platform, device or independent packaged tests ran.

## Main-only commits

Both `git log --oneline development/preview-hardening..origin/main` and `git log --oneline 27dc44845..a2c48c0b9` returned 36 entries. The table uses the pinned range. File and symbol names refer to the candidate unless identified as main. Each row is a source disposition, not an acceptance receipt.

| Main commit and subject | Candidate evidence at 27dc44845 |
| --- | --- |
| `a2c48c0b9` Point installation instructions at the published preview | Partial. README links the actual preview tag, but docs/installation.md tells readers the published coordinates are documented on main. After integration that points back to itself. Preserve the preview installation guide through an immutable tag link. |
| `6fac2815a` Automate immutable NativeCmpKit Maven releases from main tags | Intentional release-policy change. .github/workflows/release.yml only dispatches a tag preflight, checks ancestry and calls plan_tag_release.py. build.gradle.kts requires explicit publishing and release mode. Keep historical Central signing, deployment and immutable preview records at their original tag. See 9841a6181. |
| `0c03e9488` Port the verified Foundation read and desktop cookie fixes | Present. nativecmpkit-io NativeDataCopy.kt and NativeGuardedCopyTest exercise receiver-owned bounded Foundation copies. CookieManager.desktop.kt and JavaFxCookieIntegrationTest retain the active handler and bounded lookup. See b0d28e746, a0910e7a7 and 9c41ee7a8. |
| `ad72a719d` Run the WebView consumer on the Android 23 API floor | Present. tests/consumer/webview-android/run-hosted.sh boots and checks API 23. Published Android fixture uses CountDownLatch and AtomicReference. Manifest declares INTERNET. See fce9b1344. |
| `8c8144762` Run reused-artifact checks and separate the Swift app module | Swift fix present. build-native-libs.yml passes -module-name NativeCmpKitWebViewHost. The old skipped-stage dependency override belongs to the prior-run consumer route discussed below. |
| `375a2b98d` Install hosted WebView runtime prerequisites and verify prior artifacts | Host prerequisites superseded by the selected packaged-consumer profiles. Prior Maven stage reuse is absent from build-native-libs.yml. Current stages produce local isolated repositories. gradle.yml producer_run_id is for tooling evidence. Preserve fresh staging by policy or explicitly retain verified artifact reruns before retiring the old workflow. |
| `46336efe9` Use patched OpenJFX for published desktop WebView verification | Present. gradle/libs.versions.toml pins JavaFX 21.0.13 and the Android runner tolerates dumpsys webviewupdate failure. Source-built JavaFX qualification is separate. |
| `5582c5aa7` Verify Kira WebView with independent platform consumers | Partial. Main runs its independent installed WebView consumer on API 23 and 35. tests/consumer/webview-android/run-hosted.sh hardcodes 23 in the emulator selection and receipt. The API 35 module instrumentation profile supplies different evidence. Restore the second independent consumer slot. tests/consumer/webview-{android,ios,desktop}, tests/consumer/build.gradle.kts and the browser consumer targets exercise staged platform coordinates. See fce9b1344, 07be4e84e and d01b163ce. Packaged execution on the final merge remains outstanding. |
| `e63bbcc3f` Verify experimental consumers and preserve renamed repository integrations | Partial. Transferred repository destination and independent consumers supersede old identity and experimental alias fixtures. apply_upstream_context.py render/reconcile/main compare the current repository and URL case-sensitively. The old case-only acceptance is lost for the SAME current owner/repository. collect_native_licenses.py collect requires an empty destination and writes directly into it. A failed collection can leave a nonempty directory that rejects retries. Preserve case-insensitive same-repository matching and transactional output while keeping destination and completeness checks. |
| `7bce64361` Bind native Maven artifacts to portable source and notice inputs | Partial. PublicationNotices.kt and tests/consumer/collect_native_licenses.py verify module-owned materials. 28ae24217 retains CESU-8 attribution. .gitattributes omits the translated native LF rules. git check-attr eol -- nativecmpkit-share/native/src/lib.rs returns unspecified. The workflow autocrlf setting covers its checkout only. Preserve canonical source bytes for other supported build hosts. |
| `80584cc67` Migrate NativeCmpKit to modular Kira publications | Superseded identity. settings.gradle.kts, docs/migration/current-identity.json and module.publication.gradle.kts retain the 23 configured roots, modular coordinates and maintainer/upstream attribution under the current namespace. See 18e1978d4 and 9841a6181. Preserve the historical Kira artifact guide at its tag. |
| `ede70d74f` Prepare portable nativeCmpkit desktop publications | Present. Both native/Cargo.lock files are tracked and DesktopJavaFx.kt selects host classifiers for development while independent consumers check the staged desktop metadata. See 9841a6181. |
| `4e700e589` Let bar button items carry a VoiceOver label and the navigation bar a tint | Present. UIKitUIBarButtonItem.accessibilityLabel reaches setAccessibilityLabel and TopBarManager.update applies configuration.tintColor. |
| `2c40aeb0f` Anchor action sheets only where UIKit presents them as popovers | Present. AlertDialogManager creates and configures the owned popover only for action sheets. AlertDialogIosPopoverAnchor resolves optional compact presentation and the iPad fallback. |
| `56f24f91e` Let alert buttons receive taps when outside-tap dismissal is enabled | Present. AlertDialogManager sets cancelsTouchesInView=false and handles the outside tap separately from action activation. |
| `f56bfa8b6` Anchor iPad action sheets, omit empty alert text, allow no selected tab | Present. AlertDialogManager empties title/message via ifEmpty { null }, the action sheet has an iPad anchor and TabBarManager sets selectedItem from getOrNull, including null. |
| `cdd8f700d` Fix iOS menu presentation version check and alert dismissal lifecycle | Present. SystemUtils.kt handles major/minor comparison and AdaptiveDropDown.ios.kt uses the availability gate. AlertDialogManager owns callbacks and disposal. See 5aa9b18f7 and b19b69e68. |
| `c2eeec65a` Merge pull request #178 from Apdelrahman1911/fix/ui007-bounded-range-highlights | Merge of #178. Bounded window, refresh, test initialization and restart assertions are accounted for by the four range rows below. |
| `3857eb2d7` Align native deselection assertion with range restart policy | Present. NativeRangeHighlightTest.nativeDeselectionRestoresTheOnlyDayAndNotifiesTheOwnerOnce and CalendarRangePickerBackend.onTap preserve restart semantics. |
| `b5e730730` Align range testing guide with six controlled UIKit methods | Present. docs/testing/ios-range-highlighting.md records the six native methods in the original run. The current NativeRangeHighlightTest contains nine @Test cases. |
| `989788346` Fix range test initialization and document iOS 16.2 availability | Present. NativeRangeHighlightTest.Fixture uses a controlled month and the guide distinguishes the iOS 16.2 visible-month callback from earlier behavior. See b81fc86cb. |
| `bd422486f` Fix Cupertino icon glyph semantics (#177) | Merge of #177. CupertinoIcon.kt and CupertinoIconSemanticsTest retain both constituent changes, including unmerged glyph semantics (363e44450). |
| `79c345c37` fix(ui): bound iOS range highlights to the visible calendar window | Present. CalendarRangePickerBackend.render and requestRender use bounded displayed-month selection and coalescing. NativeRangeHighlightTest.fullRangeUsesOnlyTheCurrentMonthAndItsNeighbours exercises a large interval. See ab022e27a. |
| `efbbb73d3` Merge PR #176: validate native resource provenance before packaging | Merge of #176. The packaging entry points exist. The Python provenance gaps in b720dd618 carry through this merge. |
| `7a1ce028c` test(icons): assert button actions in both semantics trees | Present. CupertinoIconSemanticsTest.labeledIconOnlyButtonKeepsOneLabelAndItsActionAtDifferentFontScales asserts click actions in merged and unmerged trees. |
| `7c6e565b2` Merge pull request #175 from Apdelrahman1911/fix/io015-desktop-mime | Merge of #175. The modern image and unsupported-filter implementation is preserved by 4e2ef1c61. |
| `167cba0d4` Hide Cupertino font glyph text from icon accessibility | Present. CupertinoIcon.kt clears semantics on the glyph child and publishes the accessible label on its wrapper. CupertinoIconSemanticsTest checks decorative and labeled variants. See 363e44450. |
| `b720dd618` Validate native resource manifests before desktop packaging | Partial. NativeLibraries.kt prepareNativeResources and copyNativeLib require validation. In scripts/native/artifacts.py git_provenance uses whole-checkout status without tracked-source attestation. digest and assemble use ordinary open/copyfile after path checks. Main checks tracked lock and source paths and opens regular files by descriptor with no-follow where supported. Preserve those guarantees and bound the Git status query to native inputs. Do not run the candidate packager against the protected worktree. |
| `c95dc7aca` Fix desktop MIME filters for modern images and unsupported types | Present. NativeCmpKit PlatformFilePicker.kt, MimeTypes.kt and MimeTypes.properties preserve modern image mappings and unsupported-filter rejection. See 4e2ef1c61 and 6c2b4d18e. |
| `43e2a8d3a` Merge pull request #174 from Apdelrahman1911/issue57-coil-streaming | Merge of #174. The main tip retains KmpFileOkioSource and the partial-append regression. Candidate streaming and cancellation alone do not establish full adapter parity. |
| `3b5d67a9a` IO-021: fix streaming adapter imports and cancellation coverage | Partial. KmpFileFetcher.fetch checks cancellation before opening and inside the cleanup scope. The candidate constructs the Okio adapter outside that scope. Main catches failures across wrapping as well. Its desktop partial-append, invalid progress, bounded read and close-error tests have no direct counterpart in the candidate adapter suite. |
| `a3ae6cb9f` IO-021: stream KmpFile fetches with a bounded owned adapter | Partial. KmpFileFetcher.fetch streams through asOkioSource().buffer() and caps browser buffering. Main explicitly caps each underlying request at 8192 and handles zero progress. Keep migrated browser behavior and prove the pinned adapter satisfies the main contract or port the missing safeguards. See 41784f85d for ImageLoader cancellation/ownership tests. |
| `b839c5cfa` Merge pull request #173 from Apdelrahman1911/issue141-bitmap-conversion-ownership | Merge of #173. ImageUtils.kt and UIImageConversionTest retain conversion ownership and failure behavior under the new identity. |
| `69e56d96b` Fix bitmap ownership failure allocation expectations | Present. UIImageConversionTest.eachAllocationFailureReleasesAllEarlierNativeObjects checks the release counts for each injected failure. |
| `93ce92853` Add bitmap conversion ownership and pixel contract tests | Present. UIImageConversionTest covers channel order, alpha, compositing, retention and cleanup. ImageBitmapRasterGuardTest covers overflow before allocation. See 6c2b4d18e. |
| `a94504142` Fix CoreGraphics ownership in UIImage bitmap conversion | Present. ImageUtils.kt ImageBitmap.toUIImage and BitmapImageBridge allocate CoreGraphics-owned pixels and release snapshot, context and color space across failure paths. |

## GitHub cross-check

Read-only GETs of issues 165–170 and pulls 179–180 agreed with [the disposition record](upstream-issue-dispositions-20261202.md). All six issues were open. Both PRs targeted main and returned mergeable_state=dirty. GitHub confirmed five historical jobs, all attempt 1. Run 42977461697 jobs 130379773283 and 130379773624 succeeded. Run 42983983966 job 130400705660, run 42987458265 job 130411953036 and run 43004212522 job 130467542862 failed. Direct artifact API reads for 13836979956, 13835934893, 13840703474 and 13851888328 each returned HTTP 404. Treat the disposition’s artifact links as historical references. The PR-reported test counts could not be independently recounted from those artifacts.

| Item | Checked surface and remaining acceptance |
| --- | --- |
| #165 | AlertDialogScreen exposes Show Progress Dialog with Material progress content and UIKit waiting text. Sample interaction and accessibility remain open. |
| #166 | ContactPermissionHelper calls CNContactStore for authorization. ContactPermissions and SmsPermissions expose permission contracts. Contacts data and OTP retrieval still need a feature decision. |
| #167 | TabBarManager updates selected/unselected tint. TopBarManager applies title color and button tint. Title typography and iOS 26 unselected tint remain open. |
| #168 | WebView.ios.kt configures inline playback. No WKUIDelegate capture policy was found. Camera dismissal needs an owned WebKit reproduction. |
| #169 | Picker returns selected files and IosShareOwner presents sharing. No Quick Look preview contract was found. |
| #170 | JS and Wasm sample Main.kt mount ComposeViewport. BrowserWebViewOwner owns an iframe. Browser zoom/focus still needs runtime evidence. |
| #179 | Draft at 9db750ba3ad72758290328f76ab3e7303f0e5b31. iOS subject and web title mapping remain in ShareContentExt.ios.kt and platform WebShareApi actuals. The newer desktop NativeShareBridge.beginShareSheet also passes the parent window and subject. macos.rs calls service.setSubject. Retain this behavior and verify the recipient. |
| #180 | Open at c88433e9e4fb2b0b301e1818a4ce2196fe15c78b. AlertDialogIosPopoverAnchor and AlertDialogManager retain explicit anchors, fallback, current delegate checks and action activation. NativePopoverAnchorTest uses the application-owned controller. Real devices and fresh candidate executions remain outstanding. |

## Detached rehearsal and history

Git 2.43.0. A disposable independent Git directory used the existing object store as an alternate, a separate index and a non-cone sparse checkout excluding scripts/ci. This left the assigned worktree on its initial branch throughout. Detached checkout used the object ID of origin/main. No remote write or project branch movement was involved.

```sh
git checkout --detach a2c48c0b9ebf3524192e680ecd4becc1f2880bb8
git merge --no-commit --no-ff 27dc44845  # exit 1
git ls-files -u                       # exit 0, 1364 stage entries
git merge --abort                     # exit 0
git merge -X theirs --no-commit --no-ff 27dc44845  # exit 1
git ls-files -u | cut -f2 | sort -u   # 1055 paths
git merge --abort                     # exit 0
```

The default strategy emitted 633 conflict messages for 1,116 distinct index paths. Git reported 307 rename/rename, 134 rename/delete, 131 modify/delete, 53 content and 8 add/add messages. The two identity migrations often give a single logical conflict three paths. The appendix lists every unmerged path. With -X theirs, 98 additions and 29 modifications relative to the candidate were already staged outside the 1,055 unmerged paths. Examples include kira-core and the old publishing coordinate manifest. Resolving just the remaining conflicts cannot by itself produce the intended tree.

In the disposable object database, `git commit-tree 27dc44845^{tree} -p a2c48c0b9 -p 27dc44845` modeled a two-parent resolution with exactly the candidate tree. Both `git merge-base --is-ancestor` checks and `git diff --quiet` against the candidate exited 0. This preserves every parent commit object and its authorship. The model deliberately omits the remaining content ports and is unsuitable for integration. Preserve both parents, review the entire resulting diff against the candidate including cleanly added files, and repeat the checks on the actual resolved tree.

## Migration and release evidence

* `python3 -B scripts/development/verify_namespace.py` exited 0, 1,906 active files and zero findings. `python3 -B scripts/migration/verify_migration.py --workflow-source-only` exited 0 with 97 checks. The candidate release workflow is manual, tag-only and read-only. The main tag publisher is historical. Keep the candidate workflow and publication gates together.
* `python3 -B scripts/migration/verify_migration.py` exited 1 after 39 checks. The assigned sparse worktree omits docs/migration/git/upstream-refs.txt. Both parent trees have the identical archive subtree 1f39be451, metadata subtree b83ceda8c and LICENSE blob c2c613e0a. In the disposable checkout, both bundle SHA256 manifests and both `git bundle verify` commands passed. A fresh disposable filtered clone with the archive materialized and the protected file excluded then ran the same full command at 27dc44845, exit 0, all 629 checks passed. This includes offline restoration of 850 refs and all 1,354 metadata-referenced commits. A second disposable two-parent commit, 1014f599e69eeb9776c6d4ef3bfbdff0d3b0fd94, used the exact candidate tree and parent order main, candidate. Both ancestry checks, tree equality and the full migration verifier passed (629/629). Its namespace check passed (1,906 files, zero findings). Recheck after the required content ports.
* `git tag`, `git for-each-ref refs/tags` and `git ls-remote --tags origin` agreed on 24 local/advertised tag objects, including v0.1.0-preview.1 at 6fac2815a. Comparing docs/migration/git/upstream-refs.txt to live heads/tags matched all 68 preserved heads/tags other than main. gh-pages remains 2c3055c523ed6efe183d828b7a7942d357cd4d29. Neither origin nor its tracking refs advertised archive/legacy-work. The migration verifier uses its index only when original heads are missing. All historical heads checked here still exist. Reserve the archive name and leave historical heads intact.

## Origin branch inventory

Snapshot from `git branch -r`, `git ls-remote --heads origin` and the GitHub branches API. All 65 origin names matched. GitHub returned protected=false on all 65. The retention labels below express project custody. An owner-designated archive/checkpoint remains protected by project policy independently of the API flag. The ancestry columns test each captured tip against the two pinned parents.

| Origin branch | Tip | Ancestor of main / candidate | Disposition |
| --- | --- | --- |
| `0.1.x` | `36210bfb0610` | yes / yes | Retain historical/release or named checkpoint |
| `0.10.x` | `b6ac238f928d` | no / no | Retain historical/release or named checkpoint |
| `0.11.x` | `8068ac6e010c` | yes / yes | Retain historical/release or named checkpoint |
| `0.12.x` | `b2a90d51f5ef` | yes / yes | Retain historical/release or named checkpoint |
| `0.14.x` | `c1ec88501fb4` | yes / yes | Retain historical/release or named checkpoint |
| `0.2.x` | `f27f1651a590` | yes / yes | Retain historical/release or named checkpoint |
| `0.3.1` | `97f7c492da8b` | yes / yes | Retain historical/release or named checkpoint |
| `0.3.x` | `836c105b7479` | yes / yes | Retain historical/release or named checkpoint |
| `0.4.x` | `3f99cde04b22` | yes / yes | Retain historical/release or named checkpoint |
| `0.5.x` | `6e0c983791c0` | yes / yes | Retain historical/release or named checkpoint |
| `0.6.x` | `8b60a6063229` | yes / yes | Retain historical/release or named checkpoint |
| `0.7.x` | `6b2296cfdc4d` | yes / yes | Retain historical/release or named checkpoint |
| `0.8.x` | `5a9c03ffc605` | yes / yes | Retain historical/release or named checkpoint |
| `0.9.x` | `4983af0e74fa` | yes / yes | Retain historical/release or named checkpoint |
| `MohamedRejeb-patch-1` | `5b0a06c749d2` | yes / yes | Retain historical/release or named checkpoint |
| `create-ios-temp-file` | `76c08e582b6f` | no / no | Retain historical/release or named checkpoint |
| `development/android-camera-lifecycle-20261106` | `4cebe84b2b56` | no / no | Hold for unique-tip comparison and owner disposition |
| `development/android-permission-lifecycle` | `8406231d1cab` | no / no | Hold for unique-tip comparison and owner disposition |
| `development/javafx-ordinary-consumer1` | `2446c28b4745` | no / no | Hold for unique-tip comparison and owner disposition |
| `development/macos-parent-lease-20261105` | `162b0e4c92ad` | no / no | Hold for unique-tip comparison and owner disposition |
| `development/preview-hardening` | `b62b56a21d15` | no / yes | Retain historical/release or named checkpoint |
| `development/resource-cache-scandir-20261106` | `d451bcd7326e` | no / no | Hold for unique-tip comparison and owner disposition |
| `development/upstream-pr-metadata-20261106` | `8f046637a78c` | no / no | Hold for unique-tip comparison and owner disposition |
| `docs/engineering-handover-20261202` | `b9a3b1272d0f` | no / no | Retain historical/release or named checkpoint |
| `feat/compact-date-picker` | `15183749c69f` | yes / yes | Retain historical/release or named checkpoint |
| `feat/date-range-picker` | `5d31147daa82` | yes / yes | Retain historical/release or named checkpoint |
| `feat/kmpfile-streaming-source` | `21a08e6fed72` | yes / yes | Retain historical/release or named checkpoint |
| `feature/adaptive-navigation-bar` | `73a173c50ac9` | yes / yes | Retain historical/release or named checkpoint |
| `feature/button` | `caff0465ffd5` | yes / yes | Retain historical/release or named checkpoint |
| `feature/drop-down` | `f9ad2eb4d02e` | yes / yes | Retain historical/release or named checkpoint |
| `feature/fab` | `caff0465ffd5` | yes / yes | Retain historical/release or named checkpoint |
| `feature/liquid-glass` | `baeed09dffbc` | yes / yes | Retain historical/release or named checkpoint |
| `feature/showcase-ui-verification` | `a3e0254ce620` | no / no | Hold for unique-tip comparison and owner disposition |
| `feature/sms-permission` | `0fe184234250` | yes / yes | Retain historical/release or named checkpoint |
| `feature/toolbar` | `95ec295cab9b` | yes / yes | Retain historical/release or named checkpoint |
| `feature/web-cookie-management` | `33622bbf68db` | yes / yes | Retain historical/release or named checkpoint |
| `feature/web-view-web-support` | `5278591adc37` | yes / yes | Retain historical/release or named checkpoint |
| `fix/alert-dialog-single-button` | `248fd08e1f40` | yes / yes | Retain historical/release or named checkpoint |
| `fix/date-picker-selectable-dates` | `645b80631a7a` | yes / yes | Retain historical/release or named checkpoint |
| `fix/desktop-native-lib-cache-collision` | `befc45571d1c` | yes / yes | Retain historical/release or named checkpoint |
| `fix/file-picker-export-and-path` | `66e345a9b291` | no / no | Retain historical/release or named checkpoint |
| `fix/io015-desktop-mime` | `c95dc7acafb4` | yes / no | Lead cleanup review after integration (tip reachable) |
| `fix/ios-menu-alert-lifecycle` | `4e700e589119` | yes / no | Lead cleanup review after integration (tip reachable) |
| `fix/issue29-action-sheet-anchor-c2ee-getters` | `c88433e9e4fb` | no / no | Retain for open PR |
| `fix/native034-share-subject` | `9db750ba3ad7` | no / no | Retain for open PR |
| `fix/nav-host-state-restore` | `1554f1b7758e` | yes / yes | Retain historical/release or named checkpoint |
| `fix/nav010-cupertino-icon-semantics` | `7a1ce028ce66` | yes / no | Lead cleanup review after integration (tip reachable) |
| `fix/ui007-bounded-range-highlights` | `3857eb2d7725` | yes / no | Lead cleanup review after integration (tip reachable) |
| `gh-pages` | `2c3055c523ed` | no / no | Retain historical/release or named checkpoint |
| `issue141-bitmap-conversion-ownership` | `69e56d96b948` | yes / no | Lead cleanup review after integration (tip reachable) |
| `issue57-coil-streaming` | `3b5d67a9a5ce` | yes / no | Lead cleanup review after integration (tip reachable) |
| `kotlin-2.1.10-RC` | `092ea27d0bc7` | no / no | Retain historical/release or named checkpoint |
| `kotlin-2.2.0-RC3` | `09aece93e8bc` | no / no | Retain historical/release or named checkpoint |
| `kotlin-2.3.21-RC` | `8bdcad8ff447` | no / no | Retain historical/release or named checkpoint |
| `kotlin-2.4.0-Beta1` | `ca696628931c` | no / no | Retain historical/release or named checkpoint |
| `license` | `2f6d134a92a3` | yes / yes | Retain historical/release or named checkpoint |
| `main` | `a2c48c0b9ebf` | yes / no | Retain historical/release or named checkpoint |
| `release/0.12.0` | `759cf4a9e41f` | no / no | Retain historical/release or named checkpoint |
| `release/0.13.0` | `f6c483b266b8` | yes / yes | Retain historical/release or named checkpoint |
| `release/0.14.0` | `c1ec88501fb4` | yes / yes | Retain historical/release or named checkpoint |
| `release/maven-central-preview` | `ad72a719d61a` | yes / no | Retain historical/release or named checkpoint |
| `task/build003-main-native-validation` | `b720dd61803e` | yes / no | Lead cleanup review after integration (tip reachable) |
| `task/modularize-calf-permissions` | `ef4e3a7bfa0c` | yes / yes | Retain historical/release or named checkpoint |
| `task/sample-rework` | `10f6a779ab16` | yes / yes | Retain historical/release or named checkpoint |
| `webview` | `f0eaf8f9a62a` | yes / yes | Retain historical/release or named checkpoint |

Retain 49 historical, release or checkpoint refs and both open PR heads. Seven further tips have unique history. Seven reachable tips qualify for lead cleanup review after integration. Reachability is evidence for cleanup review only. Recheck live tips and outstanding integrations before any branch action.

## Default merge conflict inventory

Paths are grouped by directory and prefixed with the index stages present (1 = base, 2 = main, 3 = development). In particular, calf-* groups cover common ancestors, kira-* the released identity, and nativecmpkit-* the candidate identity. Sample migrations, workflows, docs, notices and build tooling are listed separately.

### .github (6 paths)

```text
123 .github/ISSUE_TEMPLATE/bug_report.yml
123 .github/ISSUE_TEMPLATE/feature_request.yml
123 .github/ISSUE_TEMPLATE/improvement.yml
123 .github/workflows/build-native-libs.yml
123 .github/workflows/gradle.yml
23 .github/workflows/release.yml
```

### calf-core (8 paths)

```text
1 calf-core/build.gradle.kts
1 calf-core/src/androidMain/kotlin/com.mohamedrejeb.calf/core/LocalPlatformContext.android.kt
1 calf-core/src/androidMain/kotlin/com.mohamedrejeb.calf/core/PlatformContext.android.kt
1 calf-core/src/commonMain/kotlin/com.mohamedrejeb.calf/core/ExperimentalCalfApi.kt
1 calf-core/src/commonMain/kotlin/com.mohamedrejeb.calf/core/InternalCalfApi.kt
1 calf-core/src/commonMain/kotlin/com.mohamedrejeb.calf/core/LocalPlatformContext.kt
1 calf-core/src/nonAndroidMain/kotlin/com.mohamedrejeb.calf/core/LocalPlatformContext.nonAndroid.kt
1 calf-core/src/nonAndroidMain/kotlin/com.mohamedrejeb.calf/core/PlatformContext.nonAndroid.kt
```

### calf-cupertino-icons (3 paths)

```text
1 calf-cupertino-icons/src/commonMain/composeResources/font/sf_symbols.ttf
1 calf-cupertino-icons/src/commonMain/kotlin/com/mohamedrejeb/calf/cupertino/icons/CupertinoIcon.kt
1 calf-cupertino-icons/src/commonMain/kotlin/com/mohamedrejeb/calf/cupertino/icons/CupertinoIcons.kt
```

### calf-file-picker (20 paths)

```text
1 calf-file-picker/native/Cargo.toml
1 calf-file-picker/src/androidMain/kotlin/com/mohamedrejeb/calf/picker/ComposeResource.android.kt
1 calf-file-picker/src/commonMain/kotlin/com.mohamedrejeb.calf/picker/FilePickerLauncher.kt
1 calf-file-picker/src/commonMain/kotlin/com.mohamedrejeb.calf/picker/FilePickerSettings.kt
1 calf-file-picker/src/commonMain/kotlin/com.mohamedrejeb.calf/picker/FileSaverLauncher.kt
1 calf-file-picker/src/desktopMain/kotlin/com/mohamedrejeb/calf/picker/ComposeResource.desktop.kt
1 calf-file-picker/src/desktopMain/kotlin/com/mohamedrejeb/calf/picker/FilePickerParentWindow.kt
1 calf-file-picker/src/desktopMain/kotlin/com/mohamedrejeb/calf/picker/FilePickerSettings.desktop.kt
1 calf-file-picker/src/desktopMain/kotlin/com/mohamedrejeb/calf/picker/platform/NativeFilePickerBridge.kt
1 calf-file-picker/src/desktopMain/kotlin/com/mohamedrejeb/calf/picker/platform/PlatformFilePicker.kt
1 calf-file-picker/src/desktopMain/kotlin/jodd/io/IOUtil.kt
1 calf-file-picker/src/desktopMain/kotlin/jodd/net/MimeTypes.kt
1 calf-file-picker/src/desktopMain/resources/jodd/net/MimeTypes.properties
1 calf-file-picker/src/desktopTest/kotlin/com/mohamedrejeb/calf/picker/platform/NativeLibCacheTest.kt
1 calf-file-picker/src/desktopTest/kotlin/jodd/net/MimeTypesTest.kt
1 calf-file-picker/src/iosMain/kotlin/com.mohamedrejeb.calf.picker/ComposeResource.ios.kt
1 calf-file-picker/src/jsMain/kotlin/com.mohamedrejeb.calf.picker/ComposeResource.js.kt
1 calf-file-picker/src/jsMain/kotlin/com.mohamedrejeb.calf.picker/WebBlob.js.kt
1 calf-file-picker/src/wasmJsMain/kotlin/com.mohamedrejeb.calf/picker/ComposeResource.wasmJs.kt
1 calf-file-picker/src/wasmJsMain/kotlin/com.mohamedrejeb.calf/picker/WebBlob.wasmJs.kt
```

### calf-geo (1 paths)

```text
1 calf-geo/src/commonMain/kotlin/com.mohamedrejeb.calf/geo/Location.kt
```

### calf-io (7 paths)

```text
1 calf-io/src/androidMain/kotlin/com/mohamedrejeb/calf/io/AndroidContextHolder.kt
1 calf-io/src/androidMain/kotlin/com/mohamedrejeb/calf/io/KmpFileSource.android.kt
1 calf-io/src/commonMain/kotlin/com.mohamedrejeb.calf/io/InternalContext.kt
1 calf-io/src/commonMain/kotlin/com.mohamedrejeb.calf/io/KmpFileSource.kt
1 calf-io/src/desktopMain/kotlin/com/mohamedrejeb/calf/io/KmpFileSource.desktop.kt
1 calf-io/src/desktopTest/kotlin/com/mohamedrejeb/calf/io/KmpFileSourceTest.kt
1 calf-io/src/webMain/kotlin/com.mohamedrejeb.calf/io/KmpFileSource.web.kt
```

### calf-maps (1 paths)

```text
1 calf-maps/build.gradle.kts
```

### calf-media (1 paths)

```text
1 calf-media/build.gradle.kts
```

### calf-navigation (15 paths)

```text
1 calf-navigation/src/androidMain/kotlin/com/mohamedrejeb/calf/navigation/AndroidBackHandler.android.kt
1 calf-navigation/src/androidMain/kotlin/com/mohamedrejeb/calf/navigation/NavHostController.android.kt
1 calf-navigation/src/commonMain/kotlin/com.mohamedrejeb.calf/navigation/AdaptiveBaseBundle.kt
1 calf-navigation/src/commonMain/kotlin/com.mohamedrejeb.calf/navigation/AdaptiveNavType.kt
1 calf-navigation/src/commonMain/kotlin/com.mohamedrejeb.calf/navigation/AndroidBackHandler.kt
1 calf-navigation/src/commonMain/kotlin/com.mohamedrejeb.calf/navigation/NavArgument.kt
1 calf-navigation/src/commonMain/kotlin/com.mohamedrejeb.calf/navigation/NavGraphBuilder.kt
1 calf-navigation/src/desktopMain/kotlin/com/mohamedrejeb/calf/navigation/AndroidBackHandler.desktop.kt
1 calf-navigation/src/desktopMain/kotlin/com/mohamedrejeb/calf/navigation/NavHostController.desktop.kt
1 calf-navigation/src/iosMain/kotlin/com.mohamedrejeb.calf/navigation/AndroidBackHandler.ios.kt
1 calf-navigation/src/iosMain/kotlin/com.mohamedrejeb.calf/navigation/NavHostController.ios.kt
1 calf-navigation/src/jsMain/kotlin/com.mohamedrejeb.calf/navigation/AndroidBackHandler.js.kt
1 calf-navigation/src/jsMain/kotlin/com.mohamedrejeb.calf/navigation/NavHostController.ios.kt
1 calf-navigation/src/wasmJsMain/kotlin/com.mohamedrejeb.calf/navigation/AndroidBackHandler.wasmJs.kt
1 calf-navigation/src/wasmJsMain/kotlin/com.mohamedrejeb.calf/navigation/NavHostController.wasmJs.kt
```

### calf-notifications (2 paths)

```text
1 calf-notifications/build.gradle.kts
1 calf-notifications/src/iosMain/kotlin/com.mohamedrejeb.calf/notifications/Main.kt
```

### calf-permissions (76 paths)

```text
1 calf-permissions/background-location/build.gradle.kts
1 calf-permissions/background-location/src/androidMain/kotlin/com/mohamedrejeb/calf/permissions/BackgroundLocationPermissions.android.kt
1 calf-permissions/background-location/src/commonMain/kotlin/com.mohamedrejeb.calf/permissions/BackgroundLocationPermissions.kt
1 calf-permissions/background-location/src/desktopMain/kotlin/com/mohamedrejeb/calf/permissions/BackgroundLocationPermissions.desktop.kt
1 calf-permissions/background-location/src/jsMain/kotlin/com.mohamedrejeb.calf/permissions/BackgroundLocationPermissions.js.kt
1 calf-permissions/background-location/src/wasmJsMain/kotlin/com.mohamedrejeb.calf/permissions/BackgroundLocationPermissions.wasmJs.kt
1 calf-permissions/bluetooth/build.gradle.kts
1 calf-permissions/bluetooth/src/androidMain/kotlin/com/mohamedrejeb/calf/permissions/BluetoothPermissions.android.kt
1 calf-permissions/bluetooth/src/commonMain/kotlin/com.mohamedrejeb.calf/permissions/BluetoothPermissions.kt
1 calf-permissions/bluetooth/src/desktopMain/kotlin/com/mohamedrejeb/calf/permissions/BluetoothPermissions.desktop.kt
1 calf-permissions/bluetooth/src/iosMain/kotlin/com.mohamedrejeb.calf/permissions/BluetoothPermissions.ios.kt
1 calf-permissions/bluetooth/src/jsMain/kotlin/com.mohamedrejeb.calf/permissions/BluetoothPermissions.js.kt
1 calf-permissions/bluetooth/src/wasmJsMain/kotlin/com.mohamedrejeb.calf/permissions/BluetoothPermissions.wasmJs.kt
1 calf-permissions/calendar/build.gradle.kts
1 calf-permissions/calendar/src/androidMain/kotlin/com/mohamedrejeb/calf/permissions/CalendarPermissions.android.kt
1 calf-permissions/calendar/src/commonMain/kotlin/com.mohamedrejeb.calf/permissions/CalendarPermissions.kt
1 calf-permissions/calendar/src/desktopMain/kotlin/com/mohamedrejeb/calf/permissions/CalendarPermissions.desktop.kt
1 calf-permissions/calendar/src/jsMain/kotlin/com.mohamedrejeb.calf/permissions/CalendarPermissions.js.kt
1 calf-permissions/calendar/src/wasmJsMain/kotlin/com.mohamedrejeb.calf/permissions/CalendarPermissions.wasmJs.kt
1 calf-permissions/camera/build.gradle.kts
1 calf-permissions/camera/src/androidMain/kotlin/com/mohamedrejeb/calf/permissions/CameraPermissions.android.kt
1 calf-permissions/camera/src/commonMain/kotlin/com.mohamedrejeb.calf/permissions/CameraPermissions.kt
1 calf-permissions/camera/src/desktopMain/kotlin/com/mohamedrejeb/calf/permissions/CameraPermissions.desktop.kt
1 calf-permissions/camera/src/jsMain/kotlin/com.mohamedrejeb.calf/permissions/CameraPermissions.js.kt
1 calf-permissions/camera/src/wasmJsMain/kotlin/com.mohamedrejeb.calf/permissions/CameraPermissions.wasmJs.kt
1 calf-permissions/contacts/src/androidMain/kotlin/com/mohamedrejeb/calf/permissions/ContactPermissions.android.kt
1 calf-permissions/contacts/src/commonMain/kotlin/com.mohamedrejeb.calf/permissions/ContactPermissions.kt
1 calf-permissions/contacts/src/desktopMain/kotlin/com/mohamedrejeb/calf/permissions/ContactPermissions.desktop.kt
1 calf-permissions/contacts/src/iosMain/kotlin/com.mohamedrejeb.calf/permissions/ContactPermissions.ios.kt
1 calf-permissions/contacts/src/jsMain/kotlin/com.mohamedrejeb.calf/permissions/ContactPermissions.js.kt
1 calf-permissions/contacts/src/wasmJsMain/kotlin/com.mohamedrejeb.calf/permissions/ContactPermissions.wasmJs.kt
1 calf-permissions/core/src/androidMain/kotlin/com/mohamedrejeb/calf/permissions/PermissionsUtil.android.kt
1 calf-permissions/core/src/androidMain/kotlin/com/mohamedrejeb/calf/permissions/SmsPermissions.android.kt
1 calf-permissions/core/src/androidMain/kotlin/com/mohamedrejeb/calf/permissions/StoragePermissions.android.kt
1 calf-permissions/core/src/commonMain/kotlin/com.mohamedrejeb.calf/permissions/MultiplePermissionsState.kt
1 calf-permissions/core/src/commonMain/kotlin/com.mohamedrejeb.calf/permissions/MutablePermissionState.kt
1 calf-permissions/core/src/commonMain/kotlin/com.mohamedrejeb.calf/permissions/PermissionState.kt
1 calf-permissions/core/src/commonMain/kotlin/com.mohamedrejeb.calf/permissions/PermissionsUtil.kt
1 calf-permissions/core/src/commonMain/kotlin/com.mohamedrejeb.calf/permissions/SmsPermissions.kt
1 calf-permissions/core/src/commonMain/kotlin/com.mohamedrejeb.calf/permissions/StoragePermissions.kt
1 calf-permissions/core/src/desktopMain/kotlin/com/mohamedrejeb/calf/permissions/SmsPermissions.desktop.kt
1 calf-permissions/core/src/desktopMain/kotlin/com/mohamedrejeb/calf/permissions/StoragePermissions.desktop.kt
1 calf-permissions/core/src/iosMain/kotlin/com.mohamedrejeb.calf/permissions/PermissionsUtil.ios.kt
1 calf-permissions/core/src/iosMain/kotlin/com.mohamedrejeb.calf/permissions/SmsPermissions.ios.kt
1 calf-permissions/core/src/iosMain/kotlin/com.mohamedrejeb.calf/permissions/StoragePermissions.ios.kt
1 calf-permissions/core/src/jsMain/kotlin/com.mohamedrejeb.calf/permissions/SmsPermissions.js.kt
1 calf-permissions/core/src/jsMain/kotlin/com.mohamedrejeb.calf/permissions/StoragePermissions.js.kt
1 calf-permissions/core/src/wasmJsMain/kotlin/com.mohamedrejeb.calf/permissions/SmsPermissions.wasmJs.kt
1 calf-permissions/core/src/wasmJsMain/kotlin/com.mohamedrejeb.calf/permissions/StoragePermissions.wasmJs.kt
1 calf-permissions/gallery/src/androidMain/kotlin/com/mohamedrejeb/calf/permissions/GalleryPermissions.android.kt
1 calf-permissions/gallery/src/commonMain/kotlin/com.mohamedrejeb.calf/permissions/GalleryPermissions.kt
1 calf-permissions/gallery/src/desktopMain/kotlin/com/mohamedrejeb/calf/permissions/GalleryPermissions.desktop.kt
1 calf-permissions/gallery/src/jsMain/kotlin/com.mohamedrejeb.calf/permissions/GalleryPermissions.js.kt
1 calf-permissions/gallery/src/wasmJsMain/kotlin/com.mohamedrejeb.calf/permissions/GalleryPermissions.wasmJs.kt
1 calf-permissions/location/src/androidMain/kotlin/com/mohamedrejeb/calf/permissions/LocationPermissions.android.kt
1 calf-permissions/location/src/commonMain/kotlin/com.mohamedrejeb.calf/permissions/LocationPermissions.kt
1 calf-permissions/location/src/desktopMain/kotlin/com/mohamedrejeb/calf/permissions/LocationPermissions.desktop.kt
1 calf-permissions/location/src/jsMain/kotlin/com.mohamedrejeb.calf/permissions/LocationPermissions.js.kt
1 calf-permissions/location/src/wasmJsMain/kotlin/com.mohamedrejeb.calf/permissions/LocationPermissions.wasmJs.kt
1 calf-permissions/microphone/src/androidMain/kotlin/com/mohamedrejeb/calf/permissions/MicrophonePermissions.android.kt
1 calf-permissions/microphone/src/commonMain/kotlin/com.mohamedrejeb.calf/permissions/MicrophonePermissions.kt
1 calf-permissions/microphone/src/desktopMain/kotlin/com/mohamedrejeb/calf/permissions/MicrophonePermissions.desktop.kt
1 calf-permissions/microphone/src/jsMain/kotlin/com.mohamedrejeb.calf/permissions/MicrophonePermissions.js.kt
1 calf-permissions/microphone/src/wasmJsMain/kotlin/com.mohamedrejeb.calf/permissions/MicrophonePermissions.wasmJs.kt
1 calf-permissions/notifications/src/androidMain/AndroidManifest.xml
1 calf-permissions/notifications/src/androidMain/kotlin/com/mohamedrejeb/calf/permissions/NotificationPermissions.android.kt
1 calf-permissions/notifications/src/commonMain/kotlin/com.mohamedrejeb.calf/permissions/NotificationPermissions.kt
1 calf-permissions/notifications/src/desktopMain/kotlin/com/mohamedrejeb/calf/permissions/NotificationPermissions.desktop.kt
1 calf-permissions/notifications/src/jsMain/kotlin/com.mohamedrejeb.calf/permissions/NotificationPermissions.js.kt
1 calf-permissions/notifications/src/wasmJsMain/kotlin/com.mohamedrejeb.calf/permissions/NotificationPermissions.wasmJs.kt
1 calf-permissions/wifi/src/androidMain/kotlin/com/mohamedrejeb/calf/permissions/WifiPermissions.android.kt
1 calf-permissions/wifi/src/commonMain/kotlin/com.mohamedrejeb.calf/permissions/WifiPermissions.kt
1 calf-permissions/wifi/src/desktopMain/kotlin/com/mohamedrejeb/calf/permissions/WifiPermissions.desktop.kt
1 calf-permissions/wifi/src/iosMain/kotlin/com.mohamedrejeb.calf/permissions/WifiPermissions.ios.kt
1 calf-permissions/wifi/src/jsMain/kotlin/com.mohamedrejeb.calf/permissions/WifiPermissions.js.kt
1 calf-permissions/wifi/src/wasmJsMain/kotlin/com.mohamedrejeb.calf/permissions/WifiPermissions.wasmJs.kt
```

### calf-share (4 paths)

```text
1 calf-share/native/Cargo.toml
1 calf-share/src/commonMain/kotlin/com/mohamedrejeb/calf/share/ShareContent.kt
1 calf-share/src/commonMain/kotlin/com/mohamedrejeb/calf/share/ShareLauncher.kt
1 calf-share/src/commonMain/kotlin/com/mohamedrejeb/calf/share/ShareResult.kt
```

### calf-ui (116 paths)

```text
1 calf-ui/src/androidMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/AdaptiveDatePickerState.android.kt
1 calf-ui/src/androidMain/kotlin/com/mohamedrejeb/calf/ui/dropdown/AdaptiveDropDown.android.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/sf/symbols/SFSymbol.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/ExperimentalCalfUiApi.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/button/AdaptiveButton.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/button/AdaptiveIconButton.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/button/CupertinoButton.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/button/CupertinoIndication.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/button/LiquidGlassButtonColors.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/cupertino/CupertinoCircularProgressIndicator.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/AdaptiveCompactDatePicker.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/AdaptiveDatePicker.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/AdaptiveDatePickerState.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/AdaptiveDateRangePicker.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/AdaptiveDateRangePickerState.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/DateBounds.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/DateRangeSelection.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/RuleTrackingDatePickerState.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/RuleTrackingDateRangePickerState.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/SelectableDays.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/UIKitDisplayMode.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/dialog/AdaptiveAlertDialog.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/dialog/AdaptiveAlertDialogActions.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/dialog/uikit/AlertDialogIosAction.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/dialog/uikit/AlertDialogIosActionStyle.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/dialog/uikit/AlertDialogIosProperties.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/dialog/uikit/AlertDialogIosSeverity.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/dialog/uikit/AlertDialogIosStyle.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/dialog/uikit/AlertDialogIosTextField.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/dropdown/AdaptiveDropDown.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/dropdown/AdaptiveDropDownItem.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/fab/AdaptiveExpandableFAB.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/fab/UIKitExpandableFABItem.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/gesture/AdaptiveClickable.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/navigation/AdaptiveNavigationBar.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/navigation/AdaptiveScaffold.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/navigation/AdaptiveTopBar.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/navigation/UIKitNavigationBarConfiguration.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/navigation/UIKitTabBarConfiguration.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/navigation/UIKitUIBarButtonItem.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/navigation/UIKitUITabBarItem.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/progress/AdaptiveCircularProgressIndicator.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/sheet/AdaptiveBottomSheet.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/sheet/AdaptiveSheetState.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/slider/AdaptiveSlider.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/timepicker/AdaptiveTimePicker.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/timepicker/AdaptiveTimePickerState.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/toggle/AdaptiveSwitch.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/toggle/CupertinoSwitch.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/uikit/IosKeyboardType.kt
1 calf-ui/src/commonMain/kotlin/com/mohamedrejeb/calf/ui/uikit/UIKitImage.kt
1 calf-ui/src/commonTest/kotlin/com/mohamedrejeb/calf/ui/datepicker/DateBoundsSelectableDatesTest.kt
1 calf-ui/src/commonTest/kotlin/com/mohamedrejeb/calf/ui/datepicker/DateBoundsTest.kt
1 calf-ui/src/commonTest/kotlin/com/mohamedrejeb/calf/ui/datepicker/DateRangeSelectionTest.kt
1 calf-ui/src/commonTest/kotlin/com/mohamedrejeb/calf/ui/datepicker/TestDates.kt
1 calf-ui/src/commonTest/kotlin/com/mohamedrejeb/calf/ui/dialog/AdaptiveAlertDialogActionsTest.kt
1 calf-ui/src/desktopMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/AdaptiveDatePickerState.desktop.kt
1 calf-ui/src/desktopTest/kotlin/com/mohamedrejeb/calf/ui/datepicker/AdaptiveCompactDatePickerMaterialTest.kt
1 calf-ui/src/desktopTest/kotlin/com/mohamedrejeb/calf/ui/datepicker/AdaptiveDatePickerStateMaterialTest.kt
1 calf-ui/src/desktopTest/kotlin/com/mohamedrejeb/calf/ui/datepicker/AdaptiveDateRangePickerStateTest.kt
1 calf-ui/src/desktopTest/kotlin/com/mohamedrejeb/calf/ui/datepicker/DayCells.kt
1 calf-ui/src/desktopTest/kotlin/com/mohamedrejeb/calf/ui/dialog/AdaptiveAlertDialogMaterialTest.kt
1 calf-ui/src/desktopTest/kotlin/com/mohamedrejeb/calf/ui/gesture/AdaptiveClickableMaterialTest.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/button/AdaptiveButton.ios.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/button/AdaptiveIconButton.ios.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/button/LiquidGlassButton.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/AdaptiveCompactDatePicker.ios.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/AdaptiveDatePicker.ios.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/AdaptiveDatePickerState.ios.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/AdaptiveDateRangePicker.ios.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/CalendarDatePickerBackend.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/DatePickerManager.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/IosDatePickerBackend.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/dialog/AdaptiveAlertDialog.ios.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/fab/AdaptiveExpandableFAB.ios.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/gesture/AdaptiveClickable.ios.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/navigation/IosBarHeightCache.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/navigation/LocalIosTabBarPadding.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/navigation/LocalIosTopBarPadding.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/navigation/TabBarManager.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/navigation/TopBarManager.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/progress/AdaptiveCircularProgressIndicator.ios.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/sheet/AdaptiveBottomSheet.ios.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/timepicker/AdaptiveTimePicker.ios.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/timepicker/AdaptiveTimePickerState.ios.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/toggle/LiquidGlassSwitch.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/utils/Backdrop.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/utils/ColorHelper.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/utils/DragGestureInspector.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/utils/IosKeyboardTypeUtils.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/utils/ThemeUtils.kt
1 calf-ui/src/iosMain/kotlin/com/mohamedrejeb/calf/ui/utils/datetime/KotlinxDatetimeCalendarModel.kt
1 calf-ui/src/jsMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/AdaptiveDatePickerState.js.kt
1 calf-ui/src/materialMain/kotlin/com/mohamedrejeb/calf/ui/button/AdaptiveButton.material.kt
1 calf-ui/src/materialMain/kotlin/com/mohamedrejeb/calf/ui/button/AdaptiveIconButton.material.kt
1 calf-ui/src/materialMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/AdaptiveCompactDatePicker.material.kt
1 calf-ui/src/materialMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/AdaptiveDatePicker.material.kt
1 calf-ui/src/materialMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/AdaptiveDatePickerState.material.kt
1 calf-ui/src/materialMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/AdaptiveDateRangePicker.material.kt
1 calf-ui/src/materialMain/kotlin/com/mohamedrejeb/calf/ui/dialog/AdaptiveAlertDialog.material.kt
1 calf-ui/src/materialMain/kotlin/com/mohamedrejeb/calf/ui/dropdown/AdaptiveDropDown.material.kt
1 calf-ui/src/materialMain/kotlin/com/mohamedrejeb/calf/ui/fab/AdaptiveExpandableFAB.material.kt
1 calf-ui/src/materialMain/kotlin/com/mohamedrejeb/calf/ui/gesture/AdaptiveClickable.material.kt
1 calf-ui/src/materialMain/kotlin/com/mohamedrejeb/calf/ui/navigation/AdaptiveNavigationBar.material.kt
1 calf-ui/src/materialMain/kotlin/com/mohamedrejeb/calf/ui/navigation/AdaptiveScaffold.material.kt
1 calf-ui/src/materialMain/kotlin/com/mohamedrejeb/calf/ui/navigation/AdaptiveTopBar.material.kt
1 calf-ui/src/materialMain/kotlin/com/mohamedrejeb/calf/ui/progress/AdaptiveCircularProgressIndicator.material.kt
1 calf-ui/src/materialMain/kotlin/com/mohamedrejeb/calf/ui/sheet/AdaptiveBottomSheet.material.kt
1 calf-ui/src/materialMain/kotlin/com/mohamedrejeb/calf/ui/sheet/AdaptiveSheetState.material.kt
1 calf-ui/src/materialMain/kotlin/com/mohamedrejeb/calf/ui/slider/AdaptiveSlider.material.kt
1 calf-ui/src/materialMain/kotlin/com/mohamedrejeb/calf/ui/timepicker/AdaptiveTimePicker.material.kt
1 calf-ui/src/materialMain/kotlin/com/mohamedrejeb/calf/ui/timepicker/AdaptiveTimePickerState.material.kt
1 calf-ui/src/materialMain/kotlin/com/mohamedrejeb/calf/ui/toggle/AdaptiveSwitch.material.kt
1 calf-ui/src/materialMain/kotlin/com/mohamedrejeb/calf/ui/toolbar/AdaptiveToolbar.material.kt
1 calf-ui/src/nonAndroidMain/kotlin/com/mohamedrejeb/calf/ui/dropdown/AdaptiveDropDown.nonAndroid.kt
1 calf-ui/src/wasmJsMain/kotlin/com/mohamedrejeb/calf/ui/datepicker/AdaptiveDatePickerState.wasmJs.kt
```

### calf-webview (7 paths)

```text
1 calf-webview/src/androidMain/kotlin/com/mohamedrejeb/calf/ui/web/CookieManager.android.kt
1 calf-webview/src/commonMain/kotlin/com.mohamedrejeb.calf/ui/web/Cookie.kt
1 calf-webview/src/commonMain/kotlin/com.mohamedrejeb.calf/ui/web/WebView.kt
1 calf-webview/src/iosMain/cinterop/nskeyvalueobserving.def
1 calf-webview/src/jsMain/kotlin/com.mohamedrejeb.calf/ui/web/WebElementView.js.kt
1 calf-webview/src/wasmJsMain/kotlin/com.mohamedrejeb.calf/ui/web/WebElementView.wasmJs.kt
1 calf-webview/src/webMain/kotlin/com.mohamedrejeb.calf/ui/web/WebElementView.web.kt
```

### convention-plugins (5 paths)

```text
123 convention-plugins/src/main/kotlin/Android.kt
23 convention-plugins/src/main/kotlin/DesktopJavaFx.kt
23 convention-plugins/src/main/kotlin/NativeLibraries.kt
23 convention-plugins/src/main/kotlin/desktop.javafx.gradle.kts
123 convention-plugins/src/main/kotlin/module.publication.gradle.kts
```

### docs (26 paths)

```text
123 docs/architecture/README.md
123 docs/development/README.md
3 docs/development/adaptive-controls-20261104/CupertinoSwitch-before.kt
3 docs/development/evidence/native-cache-tests/green-20261027-001/source-held/calf-file-picker/src/desktopTest/kotlin/com/mohamedrejeb/calf/picker/platform/NativeLibCacheTest.kt
3 docs/development/evidence/native-tab-properties-20261027/source-tooling/production-before.kt
3 docs/development/ui-drag-shader-20261104/LiquidGlassButton-before.kt
123 docs/filepicker.md
123 docs/index.md
123 docs/installation.md
123 docs/permissions.md
123 docs/platforms/README.md
123 docs/platforms/android.md
123 docs/platforms/desktop.md
123 docs/platforms/ios.md
123 docs/sf-symbols.md
123 docs/share.md
23 docs/testing/cupertino-icon-accessibility.md
23 docs/testing/ios-range-highlighting.md
123 docs/ui.md
123 docs/ui/adaptive-alert-dialog.md
123 docs/ui/adaptive-date-picker.md
123 docs/ui/adaptive-drop-down.md
123 docs/ui/adaptive-navigation-bar.md
123 docs/ui/adaptive-toolbar.md
123 docs/ui/adaptive-top-bar.md
123 docs/webview.md
```

### gradle (1 paths)

```text
123 gradle/libs.versions.toml
```

### kira-camera-picker (6 paths)

```text
12 kira-camera-picker/build.gradle.kts
12 kira-camera-picker/src/androidMain/kotlin/io/github/apdelrahman1911/kira/camerapicker/CameraPickerLauncher.android.kt
12 kira-camera-picker/src/commonMain/kotlin/io/github/apdelrahman1911/kira/camerapicker/CameraPickerLauncher.kt
12 kira-camera-picker/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/camerapicker/CameraPickerLauncher.desktop.kt
12 kira-camera-picker/src/iosMain/kotlin/io/github/apdelrahman1911/kira/camerapicker/CameraPickerLauncher.ios.kt
12 kira-camera-picker/src/webMain/kotlin/io/github/apdelrahman1911/kira/camerapicker/CameraPickerLauncher.web.kt
```

### kira-core (8 paths)

```text
2 kira-core/build.gradle.kts
2 kira-core/src/androidMain/kotlin/io/github/apdelrahman1911/kira/core/LocalPlatformContext.android.kt
2 kira-core/src/androidMain/kotlin/io/github/apdelrahman1911/kira/core/PlatformContext.android.kt
2 kira-core/src/commonMain/kotlin/io/github/apdelrahman1911/kira/core/ExperimentalKiraApi.kt
2 kira-core/src/commonMain/kotlin/io/github/apdelrahman1911/kira/core/InternalKiraApi.kt
2 kira-core/src/commonMain/kotlin/io/github/apdelrahman1911/kira/core/LocalPlatformContext.kt
2 kira-core/src/nonAndroidMain/kotlin/io/github/apdelrahman1911/kira/core/LocalPlatformContext.nonAndroid.kt
2 kira-core/src/nonAndroidMain/kotlin/io/github/apdelrahman1911/kira/core/PlatformContext.nonAndroid.kt
```

### kira-cupertino-icons (3 paths)

```text
2 kira-cupertino-icons/src/commonMain/composeResources/font/sf_symbols.ttf
2 kira-cupertino-icons/src/commonMain/kotlin/io/github/apdelrahman1911/kira/cupertino/icons/CupertinoIcon.kt
2 kira-cupertino-icons/src/commonMain/kotlin/io/github/apdelrahman1911/kira/cupertino/icons/CupertinoIcons.kt
```

### kira-file-picker (34 paths)

```text
2 kira-file-picker/native/Cargo.toml
12 kira-file-picker/native/src/lib.rs
2 kira-file-picker/src/androidMain/kotlin/io/github/apdelrahman1911/kira/picker/ComposeResource.android.kt
12 kira-file-picker/src/androidMain/kotlin/io/github/apdelrahman1911/kira/picker/FilePickerLauncher.android.kt
12 kira-file-picker/src/androidMain/kotlin/io/github/apdelrahman1911/kira/picker/FileSaverLauncher.android.kt
2 kira-file-picker/src/commonMain/kotlin/io/github/apdelrahman1911/kira/picker/FilePickerLauncher.kt
2 kira-file-picker/src/commonMain/kotlin/io/github/apdelrahman1911/kira/picker/FilePickerSettings.kt
2 kira-file-picker/src/commonMain/kotlin/io/github/apdelrahman1911/kira/picker/FileSaverLauncher.kt
2 kira-file-picker/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/picker/ComposeResource.desktop.kt
12 kira-file-picker/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/picker/FilePickerLauncher.desktop.kt
2 kira-file-picker/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/picker/FilePickerParentWindow.kt
2 kira-file-picker/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/picker/FilePickerSettings.desktop.kt
12 kira-file-picker/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/picker/FileSaverLauncher.desktop.kt
2 kira-file-picker/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/picker/platform/NativeFilePickerBridge.kt
12 kira-file-picker/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/picker/platform/NativeLibCache.kt
12 kira-file-picker/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/picker/platform/NativeLibLoader.kt
2 kira-file-picker/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/picker/platform/PlatformFilePicker.kt
2 kira-file-picker/src/desktopMain/kotlin/jodd/io/IOUtil.kt
2 kira-file-picker/src/desktopMain/kotlin/jodd/net/MimeTypes.kt
12 kira-file-picker/src/desktopMain/kotlin/jodd/util/Wildcard.kt
2 kira-file-picker/src/desktopMain/resources/jodd/net/MimeTypes.properties
2 kira-file-picker/src/desktopTest/kotlin/io/github/apdelrahman1911/kira/picker/platform/NativeLibCacheTest.kt
2 kira-file-picker/src/desktopTest/kotlin/jodd/net/MimeTypesTest.kt
2 kira-file-picker/src/iosMain/kotlin/io.github.apdelrahman1911.kira.picker/ComposeResource.ios.kt
12 kira-file-picker/src/iosMain/kotlin/io.github.apdelrahman1911.kira.picker/FilePickerLauncher.ios.kt
12 kira-file-picker/src/iosMain/kotlin/io.github.apdelrahman1911.kira.picker/FileSaverLauncher.ios.kt
12 kira-file-picker/src/iosMain/kotlin/io.github.apdelrahman1911.kira.picker/TempFile.kt
2 kira-file-picker/src/jsMain/kotlin/io.github.apdelrahman1911.kira.picker/ComposeResource.js.kt
12 kira-file-picker/src/jsMain/kotlin/io.github.apdelrahman1911.kira.picker/FilePickerLauncher.js.kt
2 kira-file-picker/src/jsMain/kotlin/io.github.apdelrahman1911.kira.picker/WebBlob.js.kt
2 kira-file-picker/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/picker/ComposeResource.wasmJs.kt
12 kira-file-picker/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/picker/FilePickerLauncher.wasmJs.kt
2 kira-file-picker/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/picker/WebBlob.wasmJs.kt
12 kira-file-picker/src/webMain/kotlin/io/github/apdelrahman1911/kira/picker/FileSaverLauncher.web.kt
```

### kira-geo (13 paths)

```text
12 kira-geo/build.gradle.kts
12 kira-geo/src/androidMain/kotlin/io/github/apdelrahman1911/kira/geo/LocationTracker.kt
12 kira-geo/src/commonMain/kotlin/io/github/apdelrahman1911/kira/geo/Altitude.kt
12 kira-geo/src/commonMain/kotlin/io/github/apdelrahman1911/kira/geo/Azimuth.kt
12 kira-geo/src/commonMain/kotlin/io/github/apdelrahman1911/kira/geo/ExtendedLocation.kt
12 kira-geo/src/commonMain/kotlin/io/github/apdelrahman1911/kira/geo/LatLng.kt
2 kira-geo/src/commonMain/kotlin/io/github/apdelrahman1911/kira/geo/Location.kt
12 kira-geo/src/commonMain/kotlin/io/github/apdelrahman1911/kira/geo/LocationTracker.kt
12 kira-geo/src/commonMain/kotlin/io/github/apdelrahman1911/kira/geo/Speed.kt
12 kira-geo/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/geo/LocationTracker.kt
12 kira-geo/src/iosMain/kotlin/io/github/apdelrahman1911/kira/geo/LocationTracker.kt
12 kira-geo/src/jsMain/kotlin/io/github/apdelrahman1911/kira/geo/LocationTracker.js.kt
12 kira-geo/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/geo/LocationTracker.wasmJs.kt
```

### kira-io (16 paths)

```text
12 kira-io/build.gradle.kts
2 kira-io/src/androidMain/kotlin/io/github/apdelrahman1911/kira/io/AndroidContextHolder.kt
12 kira-io/src/androidMain/kotlin/io/github/apdelrahman1911/kira/io/KmpFile.android.kt
2 kira-io/src/androidMain/kotlin/io/github/apdelrahman1911/kira/io/KmpFileSource.android.kt
2 kira-io/src/commonMain/kotlin/io/github/apdelrahman1911/kira/io/InternalContext.kt
12 kira-io/src/commonMain/kotlin/io/github/apdelrahman1911/kira/io/KmpFile.kt
2 kira-io/src/commonMain/kotlin/io/github/apdelrahman1911/kira/io/KmpFileSource.kt
12 kira-io/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/io/KmpFile.desktop.kt
2 kira-io/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/io/KmpFileSource.desktop.kt
2 kira-io/src/desktopTest/kotlin/io/github/apdelrahman1911/kira/io/KmpFileSourceTest.kt
12 kira-io/src/iosMain/kotlin/io/github/apdelrahman1911/kira/io/KmpFile.ios.kt
12 kira-io/src/iosMain/kotlin/io/github/apdelrahman1911/kira/io/KmpFileSource.ios.kt
12 kira-io/src/jsMain/kotlin/io/github/apdelrahman1911/kira/io/KmpFile.js.kt
12 kira-io/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/io/KmpFile.wasmJs.kt
12 kira-io/src/webMain/kotlin/io/github/apdelrahman1911/kira/io/KmpFile.web.kt
2 kira-io/src/webMain/kotlin/io/github/apdelrahman1911/kira/io/KmpFileSource.web.kt
```

### kira-maps (1 paths)

```text
2 kira-maps/build.gradle.kts
```

### kira-media (1 paths)

```text
2 kira-media/build.gradle.kts
```

### kira-navigation (21 paths)

```text
12 kira-navigation/build.gradle.kts
2 kira-navigation/src/androidMain/kotlin/io/github/apdelrahman1911/kira/navigation/AndroidBackHandler.android.kt
2 kira-navigation/src/androidMain/kotlin/io/github/apdelrahman1911/kira/navigation/NavHostController.android.kt
2 kira-navigation/src/commonMain/kotlin/io/github/apdelrahman1911/kira/navigation/AdaptiveBaseBundle.kt
12 kira-navigation/src/commonMain/kotlin/io/github/apdelrahman1911/kira/navigation/AdaptiveBundle.kt
12 kira-navigation/src/commonMain/kotlin/io/github/apdelrahman1911/kira/navigation/AdaptiveNavHost.kt
12 kira-navigation/src/commonMain/kotlin/io/github/apdelrahman1911/kira/navigation/AdaptiveNavHostController.kt
2 kira-navigation/src/commonMain/kotlin/io/github/apdelrahman1911/kira/navigation/AdaptiveNavType.kt
2 kira-navigation/src/commonMain/kotlin/io/github/apdelrahman1911/kira/navigation/AndroidBackHandler.kt
2 kira-navigation/src/commonMain/kotlin/io/github/apdelrahman1911/kira/navigation/NavArgument.kt
12 kira-navigation/src/commonMain/kotlin/io/github/apdelrahman1911/kira/navigation/NavDestination.kt
2 kira-navigation/src/commonMain/kotlin/io/github/apdelrahman1911/kira/navigation/NavGraphBuilder.kt
2 kira-navigation/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/navigation/AndroidBackHandler.desktop.kt
2 kira-navigation/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/navigation/NavHostController.desktop.kt
12 kira-navigation/src/desktopTest/kotlin/io/github/apdelrahman1911/kira/navigation/AdaptiveNavHostStateTest.kt
2 kira-navigation/src/iosMain/kotlin/io/github/apdelrahman1911/kira/navigation/AndroidBackHandler.ios.kt
2 kira-navigation/src/iosMain/kotlin/io/github/apdelrahman1911/kira/navigation/NavHostController.ios.kt
2 kira-navigation/src/jsMain/kotlin/io/github/apdelrahman1911/kira/navigation/AndroidBackHandler.js.kt
2 kira-navigation/src/jsMain/kotlin/io/github/apdelrahman1911/kira/navigation/NavHostController.ios.kt
2 kira-navigation/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/navigation/AndroidBackHandler.wasmJs.kt
2 kira-navigation/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/navigation/NavHostController.wasmJs.kt
```

### kira-notifications (2 paths)

```text
2 kira-notifications/build.gradle.kts
2 kira-notifications/src/iosMain/kotlin/io/github/apdelrahman1911/kira/notifications/Main.kt
```

### kira-permissions (111 paths)

```text
2 kira-permissions/background-location/build.gradle.kts
2 kira-permissions/background-location/src/androidMain/kotlin/io/github/apdelrahman1911/kira/permissions/BackgroundLocationPermissions.android.kt
2 kira-permissions/background-location/src/commonMain/kotlin/io/github/apdelrahman1911/kira/permissions/BackgroundLocationPermissions.kt
2 kira-permissions/background-location/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/permissions/BackgroundLocationPermissions.desktop.kt
12 kira-permissions/background-location/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/helper/BackgroundLocationPermissionHelper.kt
2 kira-permissions/background-location/src/jsMain/kotlin/io/github/apdelrahman1911/kira/permissions/BackgroundLocationPermissions.js.kt
2 kira-permissions/background-location/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/permissions/BackgroundLocationPermissions.wasmJs.kt
2 kira-permissions/bluetooth/build.gradle.kts
2 kira-permissions/bluetooth/src/androidMain/kotlin/io/github/apdelrahman1911/kira/permissions/BluetoothPermissions.android.kt
2 kira-permissions/bluetooth/src/commonMain/kotlin/io/github/apdelrahman1911/kira/permissions/BluetoothPermissions.kt
2 kira-permissions/bluetooth/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/permissions/BluetoothPermissions.desktop.kt
2 kira-permissions/bluetooth/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/BluetoothPermissions.ios.kt
12 kira-permissions/bluetooth/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/helper/BluetoothPermissionHelper.kt
2 kira-permissions/bluetooth/src/jsMain/kotlin/io/github/apdelrahman1911/kira/permissions/BluetoothPermissions.js.kt
2 kira-permissions/bluetooth/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/permissions/BluetoothPermissions.wasmJs.kt
2 kira-permissions/calendar/build.gradle.kts
2 kira-permissions/calendar/src/androidMain/kotlin/io/github/apdelrahman1911/kira/permissions/CalendarPermissions.android.kt
2 kira-permissions/calendar/src/commonMain/kotlin/io/github/apdelrahman1911/kira/permissions/CalendarPermissions.kt
2 kira-permissions/calendar/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/permissions/CalendarPermissions.desktop.kt
12 kira-permissions/calendar/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/CalendarPermissions.ios.kt
12 kira-permissions/calendar/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/helper/CalendarPermissionHelper.kt
2 kira-permissions/calendar/src/jsMain/kotlin/io/github/apdelrahman1911/kira/permissions/CalendarPermissions.js.kt
2 kira-permissions/calendar/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/permissions/CalendarPermissions.wasmJs.kt
2 kira-permissions/camera/build.gradle.kts
2 kira-permissions/camera/src/androidMain/kotlin/io/github/apdelrahman1911/kira/permissions/CameraPermissions.android.kt
2 kira-permissions/camera/src/commonMain/kotlin/io/github/apdelrahman1911/kira/permissions/CameraPermissions.kt
2 kira-permissions/camera/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/permissions/CameraPermissions.desktop.kt
12 kira-permissions/camera/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/CameraPermissions.ios.kt
12 kira-permissions/camera/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/helper/AVCameraPermissionHelper.kt
2 kira-permissions/camera/src/jsMain/kotlin/io/github/apdelrahman1911/kira/permissions/CameraPermissions.js.kt
2 kira-permissions/camera/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/permissions/CameraPermissions.wasmJs.kt
2 kira-permissions/contacts/src/androidMain/kotlin/io/github/apdelrahman1911/kira/permissions/ContactPermissions.android.kt
2 kira-permissions/contacts/src/commonMain/kotlin/io/github/apdelrahman1911/kira/permissions/ContactPermissions.kt
2 kira-permissions/contacts/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/permissions/ContactPermissions.desktop.kt
2 kira-permissions/contacts/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/ContactPermissions.ios.kt
12 kira-permissions/contacts/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/helper/ContactPermissionHelper.kt
2 kira-permissions/contacts/src/jsMain/kotlin/io/github/apdelrahman1911/kira/permissions/ContactPermissions.js.kt
2 kira-permissions/contacts/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/permissions/ContactPermissions.wasmJs.kt
12 kira-permissions/core/build.gradle.kts
12 kira-permissions/core/src/androidMain/kotlin/io/github/apdelrahman1911/kira/permissions/AndroidPermissionRegistry.kt
12 kira-permissions/core/src/androidMain/kotlin/io/github/apdelrahman1911/kira/permissions/MutableMultiplePermissionsState.android.kt
12 kira-permissions/core/src/androidMain/kotlin/io/github/apdelrahman1911/kira/permissions/MutablePermissionState.android.kt
2 kira-permissions/core/src/androidMain/kotlin/io/github/apdelrahman1911/kira/permissions/PermissionsUtil.android.kt
2 kira-permissions/core/src/androidMain/kotlin/io/github/apdelrahman1911/kira/permissions/SmsPermissions.android.kt
2 kira-permissions/core/src/androidMain/kotlin/io/github/apdelrahman1911/kira/permissions/StoragePermissions.android.kt
2 kira-permissions/core/src/commonMain/kotlin/io/github/apdelrahman1911/kira/permissions/MultiplePermissionsState.kt
12 kira-permissions/core/src/commonMain/kotlin/io/github/apdelrahman1911/kira/permissions/MutableMultiplePermissionsState.kt
2 kira-permissions/core/src/commonMain/kotlin/io/github/apdelrahman1911/kira/permissions/MutablePermissionState.kt
2 kira-permissions/core/src/commonMain/kotlin/io/github/apdelrahman1911/kira/permissions/PermissionState.kt
2 kira-permissions/core/src/commonMain/kotlin/io/github/apdelrahman1911/kira/permissions/PermissionsUtil.kt
2 kira-permissions/core/src/commonMain/kotlin/io/github/apdelrahman1911/kira/permissions/SmsPermissions.kt
2 kira-permissions/core/src/commonMain/kotlin/io/github/apdelrahman1911/kira/permissions/StoragePermissions.kt
12 kira-permissions/core/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/permissions/MutableMultiplePermissionsState.desktop.kt
12 kira-permissions/core/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/permissions/MutablePermissionState.desktop.kt
2 kira-permissions/core/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/permissions/SmsPermissions.desktop.kt
2 kira-permissions/core/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/permissions/StoragePermissions.desktop.kt
12 kira-permissions/core/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/MutableMultiplePermissionsState.ios.kt
12 kira-permissions/core/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/MutablePermissionState.ios.kt
2 kira-permissions/core/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/PermissionsUtil.ios.kt
2 kira-permissions/core/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/SmsPermissions.ios.kt
2 kira-permissions/core/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/StoragePermissions.ios.kt
12 kira-permissions/core/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/helper/GrantedPermissionHelper.kt
12 kira-permissions/core/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/helper/NotGrantedPermissionHelper.kt
12 kira-permissions/core/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/helper/PermissionDelegateRegistry.kt
12 kira-permissions/core/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/helper/PermissionHelper.kt
12 kira-permissions/core/src/jsMain/kotlin/io/github/apdelrahman1911/kira/permissions/MutableMultiplePermissionsState.js.kt
12 kira-permissions/core/src/jsMain/kotlin/io/github/apdelrahman1911/kira/permissions/MutablePermissionState.js.kt
2 kira-permissions/core/src/jsMain/kotlin/io/github/apdelrahman1911/kira/permissions/SmsPermissions.js.kt
2 kira-permissions/core/src/jsMain/kotlin/io/github/apdelrahman1911/kira/permissions/StoragePermissions.js.kt
12 kira-permissions/core/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/permissions/MutableMultiplePermissionsState.wasmJs.kt
12 kira-permissions/core/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/permissions/MutablePermissionState.wasmJs.kt
2 kira-permissions/core/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/permissions/SmsPermissions.wasmJs.kt
2 kira-permissions/core/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/permissions/StoragePermissions.wasmJs.kt
2 kira-permissions/gallery/src/androidMain/kotlin/io/github/apdelrahman1911/kira/permissions/GalleryPermissions.android.kt
2 kira-permissions/gallery/src/commonMain/kotlin/io/github/apdelrahman1911/kira/permissions/GalleryPermissions.kt
2 kira-permissions/gallery/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/permissions/GalleryPermissions.desktop.kt
12 kira-permissions/gallery/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/GalleryPermissions.ios.kt
12 kira-permissions/gallery/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/helper/GalleryPermissionHelper.kt
2 kira-permissions/gallery/src/jsMain/kotlin/io/github/apdelrahman1911/kira/permissions/GalleryPermissions.js.kt
2 kira-permissions/gallery/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/permissions/GalleryPermissions.wasmJs.kt
2 kira-permissions/location/src/androidMain/kotlin/io/github/apdelrahman1911/kira/permissions/LocationPermissions.android.kt
2 kira-permissions/location/src/commonMain/kotlin/io/github/apdelrahman1911/kira/permissions/LocationPermissions.kt
2 kira-permissions/location/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/permissions/LocationPermissions.desktop.kt
12 kira-permissions/location/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/LocationPermissions.ios.kt
12 kira-permissions/location/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/helper/LocationPermissionHelper.kt
2 kira-permissions/location/src/jsMain/kotlin/io/github/apdelrahman1911/kira/permissions/LocationPermissions.js.kt
2 kira-permissions/location/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/permissions/LocationPermissions.wasmJs.kt
2 kira-permissions/microphone/src/androidMain/kotlin/io/github/apdelrahman1911/kira/permissions/MicrophonePermissions.android.kt
2 kira-permissions/microphone/src/commonMain/kotlin/io/github/apdelrahman1911/kira/permissions/MicrophonePermissions.kt
2 kira-permissions/microphone/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/permissions/MicrophonePermissions.desktop.kt
12 kira-permissions/microphone/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/MicrophonePermissions.ios.kt
12 kira-permissions/microphone/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/helper/AVMicrophonePermissionHelper.kt
2 kira-permissions/microphone/src/jsMain/kotlin/io/github/apdelrahman1911/kira/permissions/MicrophonePermissions.js.kt
2 kira-permissions/microphone/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/permissions/MicrophonePermissions.wasmJs.kt
2 kira-permissions/notifications/src/androidMain/AndroidManifest.xml
2 kira-permissions/notifications/src/androidMain/kotlin/io/github/apdelrahman1911/kira/permissions/NotificationPermissions.android.kt
2 kira-permissions/notifications/src/commonMain/kotlin/io/github/apdelrahman1911/kira/permissions/NotificationPermissions.kt
2 kira-permissions/notifications/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/permissions/NotificationPermissions.desktop.kt
12 kira-permissions/notifications/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/NotificationPermissions.ios.kt
12 kira-permissions/notifications/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/helper/LocalNotificationPermissionHelper.kt
12 kira-permissions/notifications/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/helper/RemoteNotificationPermissionHelper.kt
2 kira-permissions/notifications/src/jsMain/kotlin/io/github/apdelrahman1911/kira/permissions/NotificationPermissions.js.kt
2 kira-permissions/notifications/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/permissions/NotificationPermissions.wasmJs.kt
12 kira-permissions/src/commonMain/kotlin/Permission.kt
2 kira-permissions/wifi/src/androidMain/kotlin/io/github/apdelrahman1911/kira/permissions/WifiPermissions.android.kt
2 kira-permissions/wifi/src/commonMain/kotlin/io/github/apdelrahman1911/kira/permissions/WifiPermissions.kt
2 kira-permissions/wifi/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/permissions/WifiPermissions.desktop.kt
2 kira-permissions/wifi/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/WifiPermissions.ios.kt
12 kira-permissions/wifi/src/iosMain/kotlin/io/github/apdelrahman1911/kira/permissions/helper/WifiPermissionHelper.kt
2 kira-permissions/wifi/src/jsMain/kotlin/io/github/apdelrahman1911/kira/permissions/WifiPermissions.js.kt
2 kira-permissions/wifi/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/permissions/WifiPermissions.wasmJs.kt
```

### kira-share (15 paths)

```text
2 kira-share/native/Cargo.toml
12 kira-share/native/src/lib.rs
12 kira-share/src/androidMain/kotlin/io/github/apdelrahman1911/kira/share/ShareLauncher.android.kt
2 kira-share/src/commonMain/kotlin/io/github/apdelrahman1911/kira/share/ShareContent.kt
2 kira-share/src/commonMain/kotlin/io/github/apdelrahman1911/kira/share/ShareLauncher.kt
2 kira-share/src/commonMain/kotlin/io/github/apdelrahman1911/kira/share/ShareResult.kt
12 kira-share/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/share/ShareLauncher.desktop.kt
12 kira-share/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/share/platform/NativeLibLoader.kt
12 kira-share/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/share/platform/NativeShareBridge.kt
12 kira-share/src/iosMain/kotlin/io/github/apdelrahman1911/kira/share/ShareContentExt.ios.kt
12 kira-share/src/iosMain/kotlin/io/github/apdelrahman1911/kira/share/ShareLauncher.ios.kt
12 kira-share/src/jsMain/kotlin/io/github/apdelrahman1911/kira/share/WebShareApi.js.kt
12 kira-share/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/share/WebShareApi.wasmJs.kt
12 kira-share/src/webMain/kotlin/io/github/apdelrahman1911/kira/share/ShareLauncher.web.kt
12 kira-share/src/webMain/kotlin/io/github/apdelrahman1911/kira/share/WebShareApi.kt
```

### kira-ui (139 paths)

```text
12 kira-ui/build.gradle.kts
2 kira-ui/src/androidMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/AdaptiveDatePickerState.android.kt
2 kira-ui/src/androidMain/kotlin/io/github/apdelrahman1911/kira/ui/dropdown/AdaptiveDropDown.android.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/sf/symbols/SFSymbol.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/ExperimentalKiraUiApi.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/button/AdaptiveButton.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/button/AdaptiveIconButton.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/button/CupertinoButton.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/button/CupertinoIndication.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/button/LiquidGlassButtonColors.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/cupertino/CupertinoCircularProgressIndicator.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/AdaptiveCompactDatePicker.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/AdaptiveDatePicker.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/AdaptiveDatePickerState.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/AdaptiveDateRangePicker.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/AdaptiveDateRangePickerState.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/DateBounds.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/DateRangeSelection.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/RuleTrackingDatePickerState.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/RuleTrackingDateRangePickerState.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/SelectableDays.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/UIKitDisplayMode.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/dialog/AdaptiveAlertDialog.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/dialog/AdaptiveAlertDialogActions.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/dialog/uikit/AlertDialogIosAction.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/dialog/uikit/AlertDialogIosActionStyle.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/dialog/uikit/AlertDialogIosProperties.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/dialog/uikit/AlertDialogIosSeverity.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/dialog/uikit/AlertDialogIosStyle.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/dialog/uikit/AlertDialogIosTextField.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/dropdown/AdaptiveDropDown.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/dropdown/AdaptiveDropDownItem.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/fab/AdaptiveExpandableFAB.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/fab/UIKitExpandableFABItem.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/gesture/AdaptiveClickable.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/navigation/AdaptiveNavigationBar.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/navigation/AdaptiveScaffold.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/navigation/AdaptiveTopBar.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/navigation/UIKitNavigationBarConfiguration.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/navigation/UIKitTabBarConfiguration.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/navigation/UIKitUIBarButtonItem.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/navigation/UIKitUITabBarItem.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/progress/AdaptiveCircularProgressIndicator.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/sheet/AdaptiveBottomSheet.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/sheet/AdaptiveSheetState.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/slider/AdaptiveSlider.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/timepicker/AdaptiveTimePicker.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/timepicker/AdaptiveTimePickerState.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/toggle/AdaptiveSwitch.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/toggle/CupertinoSwitch.kt
12 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/toolbar/AdaptiveToolbar.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/uikit/IosKeyboardType.kt
2 kira-ui/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/uikit/UIKitImage.kt
2 kira-ui/src/commonTest/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/DateBoundsSelectableDatesTest.kt
2 kira-ui/src/commonTest/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/DateBoundsTest.kt
2 kira-ui/src/commonTest/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/DateRangeSelectionTest.kt
2 kira-ui/src/commonTest/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/TestDates.kt
2 kira-ui/src/commonTest/kotlin/io/github/apdelrahman1911/kira/ui/dialog/AdaptiveAlertDialogActionsTest.kt
2 kira-ui/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/AdaptiveDatePickerState.desktop.kt
2 kira-ui/src/desktopTest/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/AdaptiveCompactDatePickerMaterialTest.kt
2 kira-ui/src/desktopTest/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/AdaptiveDatePickerStateMaterialTest.kt
2 kira-ui/src/desktopTest/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/AdaptiveDateRangePickerStateTest.kt
2 kira-ui/src/desktopTest/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/DayCells.kt
2 kira-ui/src/desktopTest/kotlin/io/github/apdelrahman1911/kira/ui/dialog/AdaptiveAlertDialogMaterialTest.kt
2 kira-ui/src/desktopTest/kotlin/io/github/apdelrahman1911/kira/ui/gesture/AdaptiveClickableMaterialTest.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/button/AdaptiveButton.ios.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/button/AdaptiveIconButton.ios.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/button/LiquidGlassButton.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/AdaptiveCompactDatePicker.ios.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/AdaptiveDatePicker.ios.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/AdaptiveDatePickerState.ios.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/AdaptiveDateRangePicker.ios.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/CalendarDatePickerBackend.kt
12 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/CalendarRangePickerBackend.kt
12 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/CalendarViewHost.kt
12 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/DateConversions.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/DatePickerManager.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/IosDatePickerBackend.kt
12 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/UIDatePickerBackend.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/dialog/AdaptiveAlertDialog.ios.kt
12 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/dialog/AlertDialogManager.kt
12 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/dropdown/AdaptiveDropDown.ios.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/fab/AdaptiveExpandableFAB.ios.kt
12 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/fab/ExpandableFABManager.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/gesture/AdaptiveClickable.ios.kt
12 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/navigation/AdaptiveNavigationBar.ios.kt
12 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/navigation/AdaptiveScaffold.ios.kt
12 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/navigation/AdaptiveTopBar.ios.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/navigation/IosBarHeightCache.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/navigation/LocalIosTabBarPadding.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/navigation/LocalIosTopBarPadding.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/navigation/TabBarManager.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/navigation/TopBarManager.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/progress/AdaptiveCircularProgressIndicator.ios.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/sheet/AdaptiveBottomSheet.ios.kt
12 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/sheet/BottomSheetManager.kt
12 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/sheet/SheetState.ios.kt
12 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/slider/AdaptiveSlider.ios.kt
12 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/slider/CupertinoSlider.kt
12 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/slider/LiquidGlassSlider.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/timepicker/AdaptiveTimePicker.ios.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/timepicker/AdaptiveTimePickerState.ios.kt
12 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/timepicker/TimePickerManager.kt
12 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/toggle/AdaptiveSwitch.ios.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/toggle/LiquidGlassSwitch.kt
12 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/toolbar/AdaptiveToolbar.ios.kt
12 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/toolbar/ToolbarManager.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/utils/Backdrop.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/utils/ColorHelper.kt
12 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/utils/DampedDragAnimation.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/utils/DragGestureInspector.kt
12 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/utils/InteractiveHighlight.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/utils/IosKeyboardTypeUtils.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/utils/ThemeUtils.kt
2 kira-ui/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/utils/datetime/KotlinxDatetimeCalendarModel.kt
2 kira-ui/src/jsMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/AdaptiveDatePickerState.js.kt
2 kira-ui/src/materialMain/kotlin/io/github/apdelrahman1911/kira/ui/button/AdaptiveButton.material.kt
2 kira-ui/src/materialMain/kotlin/io/github/apdelrahman1911/kira/ui/button/AdaptiveIconButton.material.kt
2 kira-ui/src/materialMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/AdaptiveCompactDatePicker.material.kt
2 kira-ui/src/materialMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/AdaptiveDatePicker.material.kt
2 kira-ui/src/materialMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/AdaptiveDatePickerState.material.kt
2 kira-ui/src/materialMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/AdaptiveDateRangePicker.material.kt
2 kira-ui/src/materialMain/kotlin/io/github/apdelrahman1911/kira/ui/dialog/AdaptiveAlertDialog.material.kt
2 kira-ui/src/materialMain/kotlin/io/github/apdelrahman1911/kira/ui/dropdown/AdaptiveDropDown.material.kt
2 kira-ui/src/materialMain/kotlin/io/github/apdelrahman1911/kira/ui/fab/AdaptiveExpandableFAB.material.kt
2 kira-ui/src/materialMain/kotlin/io/github/apdelrahman1911/kira/ui/gesture/AdaptiveClickable.material.kt
2 kira-ui/src/materialMain/kotlin/io/github/apdelrahman1911/kira/ui/navigation/AdaptiveNavigationBar.material.kt
2 kira-ui/src/materialMain/kotlin/io/github/apdelrahman1911/kira/ui/navigation/AdaptiveScaffold.material.kt
2 kira-ui/src/materialMain/kotlin/io/github/apdelrahman1911/kira/ui/navigation/AdaptiveTopBar.material.kt
2 kira-ui/src/materialMain/kotlin/io/github/apdelrahman1911/kira/ui/progress/AdaptiveCircularProgressIndicator.material.kt
2 kira-ui/src/materialMain/kotlin/io/github/apdelrahman1911/kira/ui/sheet/AdaptiveBottomSheet.material.kt
2 kira-ui/src/materialMain/kotlin/io/github/apdelrahman1911/kira/ui/sheet/AdaptiveSheetState.material.kt
2 kira-ui/src/materialMain/kotlin/io/github/apdelrahman1911/kira/ui/slider/AdaptiveSlider.material.kt
2 kira-ui/src/materialMain/kotlin/io/github/apdelrahman1911/kira/ui/timepicker/AdaptiveTimePicker.material.kt
2 kira-ui/src/materialMain/kotlin/io/github/apdelrahman1911/kira/ui/timepicker/AdaptiveTimePickerState.material.kt
2 kira-ui/src/materialMain/kotlin/io/github/apdelrahman1911/kira/ui/toggle/AdaptiveSwitch.material.kt
2 kira-ui/src/materialMain/kotlin/io/github/apdelrahman1911/kira/ui/toolbar/AdaptiveToolbar.material.kt
2 kira-ui/src/nonAndroidMain/kotlin/io/github/apdelrahman1911/kira/ui/dropdown/AdaptiveDropDown.nonAndroid.kt
2 kira-ui/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/ui/datepicker/AdaptiveDatePickerState.wasmJs.kt
```

### kira-webview (19 paths)

```text
12 kira-webview/build.gradle.kts
2 kira-webview/src/androidMain/kotlin/io/github/apdelrahman1911/kira/ui/web/CookieManager.android.kt
12 kira-webview/src/androidMain/kotlin/io/github/apdelrahman1911/kira/ui/web/WebView.android.kt
2 kira-webview/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/web/Cookie.kt
12 kira-webview/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/web/CookieManager.kt
12 kira-webview/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/web/WebSettings.kt
2 kira-webview/src/commonMain/kotlin/io/github/apdelrahman1911/kira/ui/web/WebView.kt
12 kira-webview/src/desktopMain/kotlin/io/github/apdelrahman1911/kira/ui/web/WebView.desktop.kt
2 kira-webview/src/iosMain/cinterop/nskeyvalueobserving.def
12 kira-webview/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/web/CookieManager.ios.kt
12 kira-webview/src/iosMain/kotlin/io/github/apdelrahman1911/kira/ui/web/WebView.ios.kt
12 kira-webview/src/jsMain/kotlin/io/github/apdelrahman1911/kira/ui/web/PlatformUtils.js.kt
2 kira-webview/src/jsMain/kotlin/io/github/apdelrahman1911/kira/ui/web/WebElementView.js.kt
12 kira-webview/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/ui/web/PlatformUtils.wasmJs.kt
2 kira-webview/src/wasmJsMain/kotlin/io/github/apdelrahman1911/kira/ui/web/WebElementView.wasmJs.kt
12 kira-webview/src/webMain/kotlin/io/github/apdelrahman1911/kira/ui/web/CookieManager.web.kt
12 kira-webview/src/webMain/kotlin/io/github/apdelrahman1911/kira/ui/web/PlatformUtils.web.kt
2 kira-webview/src/webMain/kotlin/io/github/apdelrahman1911/kira/ui/web/WebElementView.web.kt
12 kira-webview/src/webMain/kotlin/io/github/apdelrahman1911/kira/ui/web/WebView.web.kt
```

### licenses (2 paths)

```text
3 licenses/native-dependency-supplements/objc2-reviewed/inputs/calf-file-picker/native/Cargo.toml
3 licenses/native-dependency-supplements/objc2-reviewed/inputs/calf-share/native/Cargo.toml
```

### nativecmpkit-core (8 paths)

```text
3 nativecmpkit-core/build.gradle.kts
3 nativecmpkit-core/src/androidMain/kotlin/io.github.apdelrahman1911.nativecmpkit/core/LocalPlatformContext.android.kt
3 nativecmpkit-core/src/androidMain/kotlin/io.github.apdelrahman1911.nativecmpkit/core/PlatformContext.android.kt
3 nativecmpkit-core/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/core/ExperimentalNativeCmpKitApi.kt
3 nativecmpkit-core/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/core/InternalNativeCmpKitApi.kt
3 nativecmpkit-core/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/core/LocalPlatformContext.kt
3 nativecmpkit-core/src/nonAndroidMain/kotlin/io.github.apdelrahman1911.nativecmpkit/core/LocalPlatformContext.nonAndroid.kt
3 nativecmpkit-core/src/nonAndroidMain/kotlin/io.github.apdelrahman1911.nativecmpkit/core/PlatformContext.nonAndroid.kt
```

### nativecmpkit-cupertino-icons (3 paths)

```text
3 nativecmpkit-cupertino-icons/src/commonMain/composeResources/font/sf_symbols.ttf
3 nativecmpkit-cupertino-icons/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/cupertino/icons/CupertinoIcon.kt
3 nativecmpkit-cupertino-icons/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/cupertino/icons/CupertinoIcons.kt
```

### nativecmpkit-file-picker (19 paths)

```text
13 nativecmpkit-file-picker/native/build-all-targets.sh
3 nativecmpkit-file-picker/src/androidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/picker/ComposeResource.android.kt
3 nativecmpkit-file-picker/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/picker/FilePickerLauncher.kt
3 nativecmpkit-file-picker/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/picker/FilePickerSettings.kt
3 nativecmpkit-file-picker/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/picker/FileSaverLauncher.kt
3 nativecmpkit-file-picker/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/picker/ComposeResource.desktop.kt
3 nativecmpkit-file-picker/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/picker/FilePickerParentWindow.kt
3 nativecmpkit-file-picker/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/picker/FilePickerSettings.desktop.kt
3 nativecmpkit-file-picker/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/picker/internal/jodd/io/IOUtil.kt
3 nativecmpkit-file-picker/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/picker/internal/jodd/net/MimeTypes.kt
3 nativecmpkit-file-picker/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/picker/platform/NativeFilePickerBridge.kt
3 nativecmpkit-file-picker/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/picker/platform/PlatformFilePicker.kt
3 nativecmpkit-file-picker/src/desktopMain/resources/io/github/apdelrahman1911/nativecmpkit/picker/internal/jodd/net/MimeTypes.properties
3 nativecmpkit-file-picker/src/desktopTest/kotlin/io/github/apdelrahman1911/nativecmpkit/picker/internal/jodd/net/MimeTypesTest.kt
3 nativecmpkit-file-picker/src/iosMain/kotlin/io.github.apdelrahman1911.nativecmpkit.picker/ComposeResource.ios.kt
3 nativecmpkit-file-picker/src/jsMain/kotlin/io.github.apdelrahman1911.nativecmpkit.picker/ComposeResource.js.kt
3 nativecmpkit-file-picker/src/jsMain/kotlin/io.github.apdelrahman1911.nativecmpkit.picker/WebBlob.js.kt
3 nativecmpkit-file-picker/src/wasmJsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/picker/ComposeResource.wasmJs.kt
3 nativecmpkit-file-picker/src/wasmJsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/picker/WebBlob.wasmJs.kt
```

### nativecmpkit-geo (1 paths)

```text
3 nativecmpkit-geo/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/geo/Location.kt
```

### nativecmpkit-io (7 paths)

```text
3 nativecmpkit-io/src/androidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/io/AndroidContextHolder.kt
3 nativecmpkit-io/src/androidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/io/KmpFileSource.android.kt
3 nativecmpkit-io/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/io/InternalContext.kt
3 nativecmpkit-io/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/io/KmpFileSource.kt
3 nativecmpkit-io/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/io/KmpFileSource.desktop.kt
3 nativecmpkit-io/src/desktopTest/kotlin/io/github/apdelrahman1911/nativecmpkit/io/KmpFileSourceTest.kt
3 nativecmpkit-io/src/webMain/kotlin/io.github.apdelrahman1911.nativecmpkit/io/KmpFileSource.web.kt
```

### nativecmpkit-maps (1 paths)

```text
3 nativecmpkit-maps/build.gradle.kts
```

### nativecmpkit-media (1 paths)

```text
3 nativecmpkit-media/build.gradle.kts
```

### nativecmpkit-navigation (15 paths)

```text
3 nativecmpkit-navigation/src/androidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/navigation/AndroidBackHandler.android.kt
3 nativecmpkit-navigation/src/androidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/navigation/NavHostController.android.kt
3 nativecmpkit-navigation/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/navigation/AdaptiveBaseBundle.kt
3 nativecmpkit-navigation/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/navigation/AdaptiveNavType.kt
3 nativecmpkit-navigation/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/navigation/AndroidBackHandler.kt
3 nativecmpkit-navigation/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/navigation/NavArgument.kt
3 nativecmpkit-navigation/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/navigation/NavGraphBuilder.kt
3 nativecmpkit-navigation/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/navigation/AndroidBackHandler.desktop.kt
3 nativecmpkit-navigation/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/navigation/NavHostController.desktop.kt
3 nativecmpkit-navigation/src/iosMain/kotlin/io.github.apdelrahman1911.nativecmpkit/navigation/AndroidBackHandler.ios.kt
3 nativecmpkit-navigation/src/iosMain/kotlin/io.github.apdelrahman1911.nativecmpkit/navigation/NavHostController.ios.kt
3 nativecmpkit-navigation/src/jsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/navigation/AndroidBackHandler.js.kt
3 nativecmpkit-navigation/src/jsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/navigation/NavHostController.ios.kt
3 nativecmpkit-navigation/src/wasmJsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/navigation/AndroidBackHandler.wasmJs.kt
3 nativecmpkit-navigation/src/wasmJsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/navigation/NavHostController.wasmJs.kt
```

### nativecmpkit-notifications (2 paths)

```text
3 nativecmpkit-notifications/build.gradle.kts
3 nativecmpkit-notifications/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/notifications/Main.kt
```

### nativecmpkit-permissions (76 paths)

```text
3 nativecmpkit-permissions/background-location/build.gradle.kts
3 nativecmpkit-permissions/background-location/src/androidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/BackgroundLocationPermissions.android.kt
3 nativecmpkit-permissions/background-location/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/BackgroundLocationPermissions.kt
3 nativecmpkit-permissions/background-location/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/BackgroundLocationPermissions.desktop.kt
3 nativecmpkit-permissions/background-location/src/jsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/BackgroundLocationPermissions.js.kt
3 nativecmpkit-permissions/background-location/src/wasmJsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/BackgroundLocationPermissions.wasmJs.kt
3 nativecmpkit-permissions/bluetooth/build.gradle.kts
3 nativecmpkit-permissions/bluetooth/src/androidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/BluetoothPermissions.android.kt
3 nativecmpkit-permissions/bluetooth/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/BluetoothPermissions.kt
3 nativecmpkit-permissions/bluetooth/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/BluetoothPermissions.desktop.kt
3 nativecmpkit-permissions/bluetooth/src/iosMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/BluetoothPermissions.ios.kt
3 nativecmpkit-permissions/bluetooth/src/jsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/BluetoothPermissions.js.kt
3 nativecmpkit-permissions/bluetooth/src/wasmJsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/BluetoothPermissions.wasmJs.kt
3 nativecmpkit-permissions/calendar/build.gradle.kts
3 nativecmpkit-permissions/calendar/src/androidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/CalendarPermissions.android.kt
3 nativecmpkit-permissions/calendar/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/CalendarPermissions.kt
3 nativecmpkit-permissions/calendar/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/CalendarPermissions.desktop.kt
3 nativecmpkit-permissions/calendar/src/jsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/CalendarPermissions.js.kt
3 nativecmpkit-permissions/calendar/src/wasmJsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/CalendarPermissions.wasmJs.kt
3 nativecmpkit-permissions/camera/build.gradle.kts
3 nativecmpkit-permissions/camera/src/androidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/CameraPermissions.android.kt
3 nativecmpkit-permissions/camera/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/CameraPermissions.kt
3 nativecmpkit-permissions/camera/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/CameraPermissions.desktop.kt
3 nativecmpkit-permissions/camera/src/jsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/CameraPermissions.js.kt
3 nativecmpkit-permissions/camera/src/wasmJsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/CameraPermissions.wasmJs.kt
3 nativecmpkit-permissions/contacts/src/androidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/ContactPermissions.android.kt
3 nativecmpkit-permissions/contacts/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/ContactPermissions.kt
3 nativecmpkit-permissions/contacts/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/ContactPermissions.desktop.kt
3 nativecmpkit-permissions/contacts/src/iosMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/ContactPermissions.ios.kt
3 nativecmpkit-permissions/contacts/src/jsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/ContactPermissions.js.kt
3 nativecmpkit-permissions/contacts/src/wasmJsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/ContactPermissions.wasmJs.kt
3 nativecmpkit-permissions/core/src/androidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/PermissionsUtil.android.kt
3 nativecmpkit-permissions/core/src/androidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/SmsPermissions.android.kt
3 nativecmpkit-permissions/core/src/androidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/StoragePermissions.android.kt
3 nativecmpkit-permissions/core/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/MultiplePermissionsState.kt
3 nativecmpkit-permissions/core/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/MutablePermissionState.kt
3 nativecmpkit-permissions/core/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/PermissionState.kt
3 nativecmpkit-permissions/core/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/PermissionsUtil.kt
3 nativecmpkit-permissions/core/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/SmsPermissions.kt
3 nativecmpkit-permissions/core/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/StoragePermissions.kt
3 nativecmpkit-permissions/core/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/SmsPermissions.desktop.kt
3 nativecmpkit-permissions/core/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/StoragePermissions.desktop.kt
3 nativecmpkit-permissions/core/src/iosMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/PermissionsUtil.ios.kt
3 nativecmpkit-permissions/core/src/iosMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/SmsPermissions.ios.kt
3 nativecmpkit-permissions/core/src/iosMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/StoragePermissions.ios.kt
3 nativecmpkit-permissions/core/src/jsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/SmsPermissions.js.kt
3 nativecmpkit-permissions/core/src/jsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/StoragePermissions.js.kt
3 nativecmpkit-permissions/core/src/wasmJsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/SmsPermissions.wasmJs.kt
3 nativecmpkit-permissions/core/src/wasmJsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/StoragePermissions.wasmJs.kt
3 nativecmpkit-permissions/gallery/src/androidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/GalleryPermissions.android.kt
3 nativecmpkit-permissions/gallery/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/GalleryPermissions.kt
3 nativecmpkit-permissions/gallery/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/GalleryPermissions.desktop.kt
3 nativecmpkit-permissions/gallery/src/jsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/GalleryPermissions.js.kt
3 nativecmpkit-permissions/gallery/src/wasmJsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/GalleryPermissions.wasmJs.kt
3 nativecmpkit-permissions/location/src/androidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/LocationPermissions.android.kt
3 nativecmpkit-permissions/location/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/LocationPermissions.kt
3 nativecmpkit-permissions/location/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/LocationPermissions.desktop.kt
3 nativecmpkit-permissions/location/src/jsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/LocationPermissions.js.kt
3 nativecmpkit-permissions/location/src/wasmJsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/LocationPermissions.wasmJs.kt
3 nativecmpkit-permissions/microphone/src/androidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/MicrophonePermissions.android.kt
3 nativecmpkit-permissions/microphone/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/MicrophonePermissions.kt
3 nativecmpkit-permissions/microphone/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/MicrophonePermissions.desktop.kt
3 nativecmpkit-permissions/microphone/src/jsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/MicrophonePermissions.js.kt
3 nativecmpkit-permissions/microphone/src/wasmJsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/MicrophonePermissions.wasmJs.kt
3 nativecmpkit-permissions/notifications/src/androidMain/AndroidManifest.xml
3 nativecmpkit-permissions/notifications/src/androidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/NotificationPermissions.android.kt
3 nativecmpkit-permissions/notifications/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/NotificationPermissions.kt
3 nativecmpkit-permissions/notifications/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/NotificationPermissions.desktop.kt
3 nativecmpkit-permissions/notifications/src/jsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/NotificationPermissions.js.kt
3 nativecmpkit-permissions/notifications/src/wasmJsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/NotificationPermissions.wasmJs.kt
3 nativecmpkit-permissions/wifi/src/androidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/WifiPermissions.android.kt
3 nativecmpkit-permissions/wifi/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/WifiPermissions.kt
3 nativecmpkit-permissions/wifi/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/WifiPermissions.desktop.kt
3 nativecmpkit-permissions/wifi/src/iosMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/WifiPermissions.ios.kt
3 nativecmpkit-permissions/wifi/src/jsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/WifiPermissions.js.kt
3 nativecmpkit-permissions/wifi/src/wasmJsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/WifiPermissions.wasmJs.kt
```

### nativecmpkit-share (3 paths)

```text
3 nativecmpkit-share/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/share/ShareContent.kt
3 nativecmpkit-share/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/share/ShareLauncher.kt
3 nativecmpkit-share/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/share/ShareResult.kt
```

### nativecmpkit-ui (113 paths)

```text
3 nativecmpkit-ui/src/androidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/AdaptiveDatePickerState.android.kt
3 nativecmpkit-ui/src/androidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/dropdown/AdaptiveDropDown.android.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/sf/symbols/SFSymbol.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/ExperimentalNativeCmpKitUiApi.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/button/AdaptiveButton.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/button/AdaptiveIconButton.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/button/CupertinoButton.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/button/CupertinoIndication.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/button/LiquidGlassButtonColors.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/cupertino/CupertinoCircularProgressIndicator.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/AdaptiveCompactDatePicker.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/AdaptiveDatePicker.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/AdaptiveDatePickerState.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/AdaptiveDateRangePicker.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/AdaptiveDateRangePickerState.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/DateBounds.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/DateRangeSelection.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/RuleTrackingDatePickerState.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/RuleTrackingDateRangePickerState.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/SelectableDays.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/UIKitDisplayMode.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/dialog/AdaptiveAlertDialog.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/dialog/AdaptiveAlertDialogActions.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/dialog/uikit/AlertDialogIosAction.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/dialog/uikit/AlertDialogIosActionStyle.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/dialog/uikit/AlertDialogIosProperties.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/dialog/uikit/AlertDialogIosSeverity.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/dialog/uikit/AlertDialogIosStyle.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/dialog/uikit/AlertDialogIosTextField.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/dropdown/AdaptiveDropDown.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/dropdown/AdaptiveDropDownItem.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/fab/AdaptiveExpandableFAB.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/fab/UIKitExpandableFABItem.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/gesture/AdaptiveClickable.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/navigation/AdaptiveNavigationBar.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/navigation/AdaptiveScaffold.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/navigation/AdaptiveTopBar.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/navigation/UIKitNavigationBarConfiguration.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/navigation/UIKitTabBarConfiguration.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/navigation/UIKitUIBarButtonItem.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/navigation/UIKitUITabBarItem.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/progress/AdaptiveCircularProgressIndicator.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/sheet/AdaptiveBottomSheet.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/sheet/AdaptiveSheetState.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/slider/AdaptiveSlider.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/timepicker/AdaptiveTimePicker.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/timepicker/AdaptiveTimePickerState.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/toggle/AdaptiveSwitch.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/uikit/IosKeyboardType.kt
3 nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/uikit/UIKitImage.kt
3 nativecmpkit-ui/src/commonTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/DateBoundsSelectableDatesTest.kt
3 nativecmpkit-ui/src/commonTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/DateBoundsTest.kt
3 nativecmpkit-ui/src/commonTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/DateRangeSelectionTest.kt
3 nativecmpkit-ui/src/commonTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/TestDates.kt
3 nativecmpkit-ui/src/commonTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/dialog/AdaptiveAlertDialogActionsTest.kt
3 nativecmpkit-ui/src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/AdaptiveDatePickerState.desktop.kt
3 nativecmpkit-ui/src/desktopTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/AdaptiveCompactDatePickerMaterialTest.kt
3 nativecmpkit-ui/src/desktopTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/AdaptiveDatePickerStateMaterialTest.kt
3 nativecmpkit-ui/src/desktopTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/AdaptiveDateRangePickerStateTest.kt
3 nativecmpkit-ui/src/desktopTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/DayCells.kt
3 nativecmpkit-ui/src/desktopTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/dialog/AdaptiveAlertDialogMaterialTest.kt
3 nativecmpkit-ui/src/desktopTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/gesture/AdaptiveClickableMaterialTest.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/button/AdaptiveButton.ios.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/button/AdaptiveIconButton.ios.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/AdaptiveCompactDatePicker.ios.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/AdaptiveDatePicker.ios.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/AdaptiveDatePickerState.ios.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/AdaptiveDateRangePicker.ios.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/CalendarDatePickerBackend.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/DatePickerManager.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/IosDatePickerBackend.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/dialog/AdaptiveAlertDialog.ios.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/fab/AdaptiveExpandableFAB.ios.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/gesture/AdaptiveClickable.ios.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/navigation/IosBarHeightCache.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/navigation/LocalIosTabBarPadding.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/navigation/LocalIosTopBarPadding.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/navigation/TopBarManager.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/progress/AdaptiveCircularProgressIndicator.ios.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/sheet/AdaptiveBottomSheet.ios.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/timepicker/AdaptiveTimePicker.ios.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/timepicker/AdaptiveTimePickerState.ios.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/toggle/LiquidGlassSwitch.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/utils/Backdrop.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/utils/ColorHelper.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/utils/DragGestureInspector.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/utils/IosKeyboardTypeUtils.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/utils/ThemeUtils.kt
3 nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/utils/datetime/KotlinxDatetimeCalendarModel.kt
3 nativecmpkit-ui/src/jsMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/AdaptiveDatePickerState.js.kt
3 nativecmpkit-ui/src/materialMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/button/AdaptiveButton.material.kt
3 nativecmpkit-ui/src/materialMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/button/AdaptiveIconButton.material.kt
3 nativecmpkit-ui/src/materialMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/AdaptiveCompactDatePicker.material.kt
3 nativecmpkit-ui/src/materialMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/AdaptiveDatePicker.material.kt
3 nativecmpkit-ui/src/materialMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/AdaptiveDatePickerState.material.kt
3 nativecmpkit-ui/src/materialMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/AdaptiveDateRangePicker.material.kt
3 nativecmpkit-ui/src/materialMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/dialog/AdaptiveAlertDialog.material.kt
3 nativecmpkit-ui/src/materialMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/dropdown/AdaptiveDropDown.material.kt
3 nativecmpkit-ui/src/materialMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/fab/AdaptiveExpandableFAB.material.kt
3 nativecmpkit-ui/src/materialMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/gesture/AdaptiveClickable.material.kt
3 nativecmpkit-ui/src/materialMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/navigation/AdaptiveNavigationBar.material.kt
3 nativecmpkit-ui/src/materialMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/navigation/AdaptiveScaffold.material.kt
3 nativecmpkit-ui/src/materialMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/navigation/AdaptiveTopBar.material.kt
3 nativecmpkit-ui/src/materialMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/progress/AdaptiveCircularProgressIndicator.material.kt
3 nativecmpkit-ui/src/materialMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/sheet/AdaptiveBottomSheet.material.kt
3 nativecmpkit-ui/src/materialMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/sheet/AdaptiveSheetState.material.kt
3 nativecmpkit-ui/src/materialMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/slider/AdaptiveSlider.material.kt
3 nativecmpkit-ui/src/materialMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/timepicker/AdaptiveTimePicker.material.kt
3 nativecmpkit-ui/src/materialMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/timepicker/AdaptiveTimePickerState.material.kt
3 nativecmpkit-ui/src/materialMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/toggle/AdaptiveSwitch.material.kt
3 nativecmpkit-ui/src/materialMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/toolbar/AdaptiveToolbar.material.kt
3 nativecmpkit-ui/src/nonAndroidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/dropdown/AdaptiveDropDown.nonAndroid.kt
3 nativecmpkit-ui/src/wasmJsMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/datepicker/AdaptiveDatePickerState.wasmJs.kt
```

### nativecmpkit-webview (7 paths)

```text
3 nativecmpkit-webview/src/androidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/web/CookieManager.android.kt
3 nativecmpkit-webview/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/ui/web/Cookie.kt
3 nativecmpkit-webview/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/ui/web/WebView.kt
3 nativecmpkit-webview/src/iosMain/cinterop/nskeyvalueobserving.def
3 nativecmpkit-webview/src/jsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/ui/web/WebElementView.js.kt
3 nativecmpkit-webview/src/wasmJsMain/kotlin/io.github.apdelrahman1911.nativecmpkit/ui/web/WebElementView.wasmJs.kt
3 nativecmpkit-webview/src/webMain/kotlin/io.github.apdelrahman1911.nativecmpkit/ui/web/WebElementView.web.kt
```

### root (10 paths)

```text
123 .gitattributes
123 .gitignore
123 AGENTS.md
123 NOTICE
123 README.md
123 SECURITY.md
123 THIRD_PARTY_NOTICES.md
123 build.gradle.kts
123 mkdocs.yml
123 settings.gradle.kts
```

### sample (150 paths)

```text
123 sample/android/src/main/AndroidManifest.xml
1 sample/android/src/main/java/com/mohamedrejeb/calf/sample/MainActivity.kt
1 sample/android/src/main/java/com/mohamedrejeb/calf/sample/PermissionScreenPreview.kt
2 sample/android/src/main/java/io/github/apdelrahman1911/kira/sample/MainActivity.kt
2 sample/android/src/main/java/io/github/apdelrahman1911/kira/sample/PermissionScreenPreview.kt
3 sample/android/src/main/java/io/github/apdelrahman1911/nativecmpkit/sample/MainActivity.kt
3 sample/android/src/main/java/io/github/apdelrahman1911/nativecmpkit/sample/PermissionScreenPreview.kt
123 sample/common/build.gradle.kts
12 sample/common/src/androidMain/kotlin/io.github.apdelrahman1911.kira.sample/utils/ImageBitmapExt.android.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/Platform.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/coil/ImageLoader.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/components/SampleScreenScaffold.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/navigation/AppNavGraph.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/navigation/Screen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/AdaptiveClickableScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/AlertDialogScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/BottomSheetScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/ButtonScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/CameraPickerScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/CupertinoIconsCatalogData.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/CupertinoIconsCatalogScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/DatePickerScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/DropDownScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/ExpandableFABScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/FilePickerScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/HomeScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/MapScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/NavigationBarScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/PermissionsScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/ProgressBarScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/ScaffoldDemoScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/ShareScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/ShowcaseScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/SliderScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/SwitchScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/TimePickerScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/ToolbarScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/TopBarDemoScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/screens/WebViewScreen.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/ui.theme/Color.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/ui.theme/Theme.kt
1 sample/common/src/commonMain/kotlin/com.mohamedrejeb.calf.sample/ui.theme/Typography.kt
12 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/App.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/Platform.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/coil/ImageLoader.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/components/SampleScreenScaffold.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/navigation/AppNavGraph.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/navigation/Screen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/AdaptiveClickableScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/AlertDialogScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/BottomSheetScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/ButtonScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/CameraPickerScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/CupertinoIconsCatalogData.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/CupertinoIconsCatalogScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/DatePickerScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/DropDownScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/ExpandableFABScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/FilePickerScreen.kt
12 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/FileSaverScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/HomeScreen.kt
12 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/ImagePickerScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/MapScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/NavigationBarScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/PermissionsScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/ProgressBarScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/ScaffoldDemoScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/ShareScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/ShowcaseScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/SliderScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/SwitchScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/TimePickerScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/ToolbarScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/TopBarDemoScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/screens/WebViewScreen.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/ui.theme/Color.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/ui.theme/Theme.kt
2 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.kira.sample/ui.theme/Typography.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/Platform.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/coil/ImageLoader.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/components/SampleScreenScaffold.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/navigation/AppNavGraph.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/navigation/Screen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/AdaptiveClickableScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/AlertDialogScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/BottomSheetScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/ButtonScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/CameraPickerScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/CupertinoIconsCatalogData.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/CupertinoIconsCatalogScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/DatePickerScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/DropDownScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/ExpandableFABScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/FilePickerScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/HomeScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/MapScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/NavigationBarScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/PermissionsScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/ProgressBarScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/ScaffoldDemoScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/ShareScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/ShowcaseScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/SliderScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/SwitchScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/TimePickerScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/ToolbarScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/TopBarDemoScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/screens/WebViewScreen.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/ui.theme/Color.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/ui.theme/Theme.kt
3 sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/ui.theme/Typography.kt
1 sample/common/src/iosMain/kotlin/com.mohamedrejeb.calf.sample/Platform.ios.kt
2 sample/common/src/iosMain/kotlin/io.github.apdelrahman1911.kira.sample/Platform.ios.kt
3 sample/common/src/iosMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/Platform.ios.kt
123 sample/common/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/sample/Main.ios.kt
12 sample/common/src/nonAndroidMain/kotlin/io.github.apdelrahman1911.kira.sample/utils/ImageBitmapExt.nonAndroid.kt
123 sample/desktop/build.gradle.kts
123 sample/desktop/src/jvmMain/kotlin/io/github/apdelrahman1911/nativecmpkit/sample/desktop/Main.kt
1 sample/ios/Calf.xcodeproj/project.pbxproj
1 sample/ios/Calf.xcodeproj/project.xcworkspace/contents.xcworkspacedata
1 sample/ios/Calf.xcodeproj/project.xcworkspace/xcshareddata/IDEWorkspaceChecks.plist
1 sample/ios/Calf/Assets.xcassets/AccentColor.colorset/Contents.json
1 sample/ios/Calf/Assets.xcassets/AppIcon.appiconset/Contents.json
1 sample/ios/Calf/Assets.xcassets/Contents.json
1 sample/ios/Calf/CalfApp.swift
1 sample/ios/Calf/ContentView.swift
1 sample/ios/Calf/Info.plist
1 sample/ios/Calf/Preview Content/Preview Assets.xcassets/Contents.json
2 sample/ios/Kira.xcodeproj/project.pbxproj
2 sample/ios/Kira.xcodeproj/project.xcworkspace/contents.xcworkspacedata
2 sample/ios/Kira.xcodeproj/project.xcworkspace/xcshareddata/IDEWorkspaceChecks.plist
2 sample/ios/Kira/Assets.xcassets/AccentColor.colorset/Contents.json
2 sample/ios/Kira/Assets.xcassets/AppIcon.appiconset/Contents.json
2 sample/ios/Kira/Assets.xcassets/Contents.json
2 sample/ios/Kira/ContentView.swift
2 sample/ios/Kira/Info.plist
2 sample/ios/Kira/KiraApp.swift
2 sample/ios/Kira/Preview Content/Preview Assets.xcassets/Contents.json
3 sample/ios/NativeCmpKit.xcodeproj/project.pbxproj
3 sample/ios/NativeCmpKit.xcodeproj/project.xcworkspace/contents.xcworkspacedata
3 sample/ios/NativeCmpKit.xcodeproj/project.xcworkspace/xcshareddata/IDEWorkspaceChecks.plist
3 sample/ios/NativeCmpKit/Assets.xcassets/AccentColor.colorset/Contents.json
3 sample/ios/NativeCmpKit/Assets.xcassets/AppIcon.appiconset/Contents.json
3 sample/ios/NativeCmpKit/Assets.xcassets/Contents.json
3 sample/ios/NativeCmpKit/ContentView.swift
3 sample/ios/NativeCmpKit/Info.plist
3 sample/ios/NativeCmpKit/NativeCmpKitApp.swift
3 sample/ios/NativeCmpKit/Preview Content/Preview Assets.xcassets/Contents.json
123 sample/web-js/src/jsMain/kotlin/io/github/apdelrahman1911/nativecmpkit/sample/webjs/Main.kt
123 sample/web-wasm/src/wasmJsMain/kotlin/io/github/apdelrahman1911/nativecmpkit/sample/webwasm/Main.kt
```

### scripts (10 paths)

```text
123 scripts/audit/export_desktop_runtime_graph.init.gradle
123 scripts/audit/mkdocs_repository_links.py
123 scripts/audit/test_mkdocs_repository_links.py
123 scripts/development/apply_upstream_context.py
123 scripts/development/upstream_sync.py
123 scripts/development/upstream_sync_tests.py
123 scripts/migration/sync_github_issues.py
123 scripts/migration/verify_migration.py
23 scripts/native/artifacts.py
23 scripts/native/test_artifacts.py
```
