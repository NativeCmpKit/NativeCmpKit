# First Preview Release readiness

The dated reports below describe earlier preview gates. The current 23-root
release preflight and destination are documented in the
[NativeCmpKit migration](nativecmpkit-identity-migration.md). The
[physical-device checklist](../testing/nativecmpkit-physical-device-verification.md)
records the separate device requirements before publication.

## 2026-10-29: individual lifetime gate accepted, release still blocked

[NATIVE-002/#10](evidence/webview-lifetime-important-20261029/README.md) closed after
all three original scoped criteria/source/results review. Current Android3/3,
20 accepted desktop executions reused and3 fresh host regressions prove the
Android/Desktop owning cleanup contracts; original failed matrices and private
ART root failure remain failed. This does not promote any complete gate row:
Apple WKWebView, physical/minimum/OS-process-death/accessibility/IME, native
allocation/sanitizer, whole API/ABI/full-consumer/dependency/provenance/legal/
security gates remain. Fresh16-issue upstream reconciliation has no missing or
changed import. No publication, release or deployment is authorized by closure.

**Status: NOT RELEASE-READY.** The owner authorized a first verified preview on
2026-10-24, not publication of unverified artifacts or silent acceptance of open
findings. `0.1.0-preview.1` is the **draft candidate version**, not a published
version, tag or availability promise. The baseline audit and its original
evidence remain intact. Current resolutions belong to this development phase.

**Current control mode: [contained publishing, authorized verification](containment.md).**
The owner's 2026-10-26 decision permits enabled Actions with all actions/reusable
workflows allowed and no mandatory SHA pinning. Routine development, CI testing,
dependency acquisition and consumer verification proceed autonomously. The owner's
**2026-11-04 overlapping-patch amendment** authorizes coordinated agents on
isolated branches/worktrees while prior CI runs. The lead owns
integration, Git/GitHub mutations and acceptance. Heavy local builds remain
serial with an 8 GiB reserve; combined hosted-heavy jobs, including queued and
reserved work, are capped at two.
Packages/releases/deployments/Pages remain prohibited until the
applicable readiness and security gates pass. CI authority does not clear a gate.

The owner initially reaffirmed single-agent containment on2026-10-27, then
authorized optional bounded two-agent assistance and the name **NativeCmpKit**;
those older agent limits and the 2026-11-02 solo amendment are superseded by
the 2026-11-04 overlapping-patch instruction. Verification
authorization and all publication/security gates remain unchanged; individual
evidence-backed issue closures do not certify this release.

## Ordering and authority

1. Current upstream issue synchronization completed before production fixes;
   the [reconciliation and readback](upstream-sync-20261024T183300Z/README.md) retain
   original descriptions/labels/comments and duplicate dispositions.
2. Pages unpublishing was independently verified and #171 closed; see
   [the closure receipt](evidence/pages-unpublishing-closure.json). No release
   work authorizes restoring Pages or executing historical deployment workflows.
3. Fix and verify **all actionable** audit/imported/operational items. A new
   documentation file, source patch, passing defect-characterization probe or
   green compile is not issue closure.
4. Any future publication is lead-only and limited to **one first Preview
   Release**, only after every applicable gate has reviewed revision-bound
   evidence. The current CI authorization does not waive those requirements. Do not publish a
   partial-platform artifact set and label it complete.

## Gate ledger

**2026-10-28, 11:25UTC individual closures:**
[PERM-001/#104 and PERM-005/#106](evidence/permission-direct-closures-20261028/README.md)
are directly closed after all original criteria/source/results review, before
documentation.16 actual Android/iOS executions/12 authored methods/four fresh
XML,0fail-error-skip, immutable owning inputs held; **47 total closures;
53 implemented/60 partial/44 verified/seven unresolved.** Actual iOS7/7 passed,
but40674343201 attempt2 remains failed solely on a finite XML-name verifier.
The exact checker repair passes60 focused tooling methods with the original
native XML; no successful runtime replay or green-hosted-CI claim. Device/OS
privacy/heap/ABI/dependency/legal/complete-consumer gates remain. No whole gate
row below is promoted, no packages/releases/deployments published.

**2026-10-28, 10:46UTC individual closure:**
[PERM-003/#105](evidence/permission-android-important-20261028/README.md) is now
directly closed after all3 original requirements/source/results review:
6/6 actual public Android host executions, three authored scenarios × API29/33,
one fresh XML, immutable832b36b6/run40673413922/all780 own-Git inputs held.
**45 closed issues;53 implemented/62 partial/42 verified/seven unresolved.**
Controlled grants and actual host owner disposal/recreation do not certify device
privacy UI, process-death or manifest authority. The accepted job is not rerun.
The [iOS-only checks](evidence/permission-ios-important-20261028/README.md) have
preserved zero-test compilation and simulator-startup failures; only the failed
native job is retried, no result yet accepted for #104/#106. No complete gate row
below is promoted. The older observations below retain their historical counts.

**2026-10-28 current individual closures:**30 issues confirmed closed. Focused
[share callback](evidence/github-actions/40615367431/README.md) and
[unknown-route](evidence/github-actions/40616313571/README.md) runs pass36 and59
fresh executions respectively; Android16 reused at unchanged inputs,not new tests.
Both were closed directly after original-criteria source/results review, before
documentation. Ledger59implemented/71partial/26verified/8unresolved. No complete
release/security gate is promoted; dated earlier checkpoints below remain historical.


Current [important-test direct closures](checkpoint-direct-closures-20261027.md):
22 issues closed total,five new this continuation (#9,#24,#67,#117,#148).
Fresh WebView37/37/seven XML at4fb7d886/734 own-Git inputs; unchanged prior MIME9/9
and geo88/88 reused, not fresh reruns. Ledger65implemented/73partial/18verified/
8unresolved. Required tests/source/results reviewed before direct closure/readback;
documentation followed. Android WebView40598826221 is still in progress, not a pass.
No whole release/security row below is promoted; publishing remains prohibited.

Earlier [accepted native IO/Coil verification](native-io-verification.md):
fc73dd47/run40587910531 passes47/47 actual iPhone simulator methods/eight fresh
XML, all22 mandatory cases and733 exact Git inputs. All six original IO-001
criteria accepted; [#4 is readback-closed](evidence/io001-acceptance-closure-20261027/closure-readback.json),
[Android saver IO-002/#5 is also closed](android-saver-verification.md), all five
original criteria accepted using35/35 immutable host and8/8 actual Activity
methods.17 closures at that checkpoint, ledger67implemented/76partial/8unresolved/13verified.
Whole device40436756084 retains hard-link EACCES/unrelated WebView failure;
independent coverage remains under open BUILD-006, not silently waived.
Required tests → source/results review → direct closure; docs afterward, without
unrelated release waits or repeated broad preflights. No complete row below is
promoted: ASan/physical/provider/minimum-device, dependency/legal/full-minimum
consumer/API-ABI and publishing/security gates remain independent.

Latest [NAV-006 acceptance](checkpoint-navhost-verified-20261027.md):
all three original shared-host criteria pass at immutable6ada26d3,55/55 actual
desktop methods/seven fresh XML, setup/test SDK and global fingerprints match
on Linux. [#94 is readback-closed](evidence/navhost-issue-closure-20261027/lead-final-readback.json)
after pushed acceptance;15 total closures,14 prior closures unchanged.
Ledger67implemented/78partial/8unresolved/11verified, not any complete
release row. Next iOS IO guarded/resource/Coil verification; other hosts/device,
native-parent, dependency/legal/full-consumer/provenance/API-ABI/security gates remain.

Earlier [Windows/consumer/navigation checkpoint](checkpoint-windows-consumer-nav-20261027.md):
immutable Windows437/437/79 XML and Core/IO packaged consumer7/7/two XML pass,
including64 new notice-content checks. Complete authored Windows tests are not
universal API coverage; Core/IO notices are not actual native-module legal clearance.
New NAV-006 empty/nonempty fixture and all-suite SDK capture edit still need exact
immutable navigation-desktop execution. Ledger67implemented/79partial/8unresolved/
10verified;14 actual closures unchanged. No complete gate row below is promoted;
15 objc2 text/SDK gaps, native ownership/device, ordinary dependency trust,
full/minimum consumers, provenance/API-ABI and security requirements remain open.

Earlier [immutable navigation / exact UIKit closure checkpoint](checkpoint-navigation-verified-20261027.md):
54/54 actual desktop library methods/seven fresh XML at70114ff3; all52 previous
identities and both work/allocation methods. All four original NAV-005 criteria
are accepted; #93 still awaits pushed evidence/exact closure. #128/#160 are now
readback-closed,13 total closures, ledger68implemented/78partial/8unresolved/
10verified. Finite JVM allocations/cache miss-save do not clear Native-performance,
device, legal, ordinary dependency,21-root consumer, API/ABI or release rows.
Earlier dated pending observations below remain historical.

Latest [current native UIKit/original acceptance](checkpoint-uikit-acceptance-20261027.md):
123/123 actual iPhone26.5 Native-simulator methods/25 fresh XML at exactea79ab8c;
all16 mandatory cases/six sources,725 Git inputs and real app cleanup reviewed.
Only UI-015/UI-022 original scopes are verified; two GitHub closures await pushed
evidence/readback. Ledger68implemented/79partial/8unresolved/9verified; current
new navigation JVM probes still require immutable execution. The UI key misses
then saves; no broad dependency/consumer/ABI/legal/native-device/security row is cleared.

Latest [reviewed four-runtime navigation/geo checkpoint](checkpoint-navigation-geo-acceptance-20261027.md):
321/321 actual executions/32 fresh XML with724 exact769bf Git inputs; original
NAV-003/PERM-023 requirements pass JVM/JS/Wasm/Native. All four canonical Actions
cache steps succeed (miss then save, not restored-result reuse). Ledger becomes
69implemented/80partial/8unresolved/7verified; two additional specific issue
closures await pushed evidence/current preflight/readback. New16-case UIKit
inputs remain native-unverified. No whole-module/consumer/API-ABI/legal/dependency/
physical-device/profiling/security or release row is promoted by this subset.

Latest [cache-selection/setup checkpoint](checkpoint-ci-cache-selection-20261027.md):
nine existing closures; ledger84implemented/67partial/8unresolved/5verified.
Navigation40522532291 fails all four cache steps on CSV commas before tests;
UIKit40522929974 attempt1 separately fails Git status preflight after simulator
migration output. Both have zero library/native methods/XML.15 new/39 existing
Python guards verify the owning selection hash/source contract, not Actions
runtime, NAV-003/PERM-023 or a release row. Unchanged UIKit failed-job-only retry
and new immutable repaired navigation/geo matrix need actual reviewed results.

Latest [consumer/GC/navigation checkpoint](checkpoint-gc-diagnostics-navgeo-20261027.md):
consumer40507836194 actually passes7/7 independent Core/IO desktop methods/two XML
after four real local publication tasks; the full21-root/native/minimum-platform
matrix remains open. UIKit40507789380 fails121reported/120pass/1Unknown interrupted
image-GC case, although all12 application methods pass and owned cleanup succeeds.
Finite diagnostics and723-input test KLIB/model pass execute zero Apple methods;
fresh immutable full lifecycle remains required. Original UI-009 constructor/Saver
acceptance raises the ledger to84implemented/67partial/8unresolved/5verified, not
release readiness. All native/legal/dependency/API-ABI/security gates remain.

Current [NativeCmpKit naming/acceptance checkpoint](checkpoint-identity-closures-20261027.md)
accepts four original specific audit scopes only. Consumer40496991035 still has
zero runtime methods; UIKit40496950106 has119pass/2fail of121. Repaired fixtures
and current-root720-input KLIB0/70.01s require fresh immutable runtime execution.
Ledger84implemented/68partial/8unresolved/4verified does not pass any complete
release row. Earlier observations below remain dated evidence, not current
claims that a reviewed scope has never executed or that all CI is green.

Latest [metadata/cache/alert checkpoint](checkpoint-consumer-metadata-alert-20261027.md):
UIKit40480810709 fails82 actual executions (81pass/1fail) after the verified
plist fix, at a production Alert delegate assertion; its owning repair has a
KLIB compile, not native execution. Consumer40486697786 passes four actual
staging tasks/308 partial static checks, then child DSL fails with zero consumer
methods/XML. Repaired standalone help passes configuration only. Schema2 binds
actual GMM display labels to canonical Maven bytes; fresh consumer caches are
not exported, and declaration/runtime-keyed v2 caches avoid unrelated-commit
misses.124 Python guards/actionlint are not12 native methods/seven packaged
consumer methods, dependency/ABI/legal or a release pass. All gates remain.

Later [actual partial-consumer failure](checkpoint-consumer-uikit-20261027.md#actual-partial-staging-failure-and-exact-root-build-repair):
40480857516 atc5e14c95 passes tooling, fails producer Gradle1/41.02s before
publication tasks/consumer tests because the init callback also runs in included
`convention-plugins`.737 Git/source-bound inputs and six copied fixture files
match; zero consumer/XML. Exact canonical root-binding repair passes48 Python
guards after three red failures; a new immutable Gradle/consumer run is required.
UIKit40480810709 remains running at this observation. Preflight016's1078 tooling
methods/strict docs/lint are not runtime or release proof. No row is promoted.

Latest [UIKit/partial-consumer follow-up](checkpoint-consumer-uikit-20261027.md):
UIKit40468870504 atb5a4508a genuinely activates Workers and executes82
(81pass/1fail/0skip) in15 XML, but the first mandatory application method fails
on the missing Compose plist Boolean; ten of11 are absent. Cleanup passes,
transport/suite fail. Owning manifest correction passes32 Python guards, not
Apple execution. Corrected owning-component metadata inspection passes308
static checks on older unchanged Core/IO staging, not a fresh published graph.
New `consumer-core-io` automation requires four fresh local publication tasks,
exact independent resolved/loaded bytes and all seven named consumer methods.
The Kotlin DSL/staging/consumer has not executed; scoped201 Python methods/
actionlint are tooling only. Full21-root consumer and every release/security
gate below stay pending. Ledger87implemented/69partial/8unresolved/0verified.

The latest [resource/native checkpoint](checkpoint-resource-native-20261027.md)
verifies five controlled Linux Gradle daemon-cleanup scenarios and380 dependency
Python methods, **not ordinary dependency policy/trust or other-host cleanup**.
UIKit40460102044 retains both a simulator-preflight failure and a later startup
timeout before tests; delaying activation alone did not establish ownership.
Exact-pointer test-host repair passes fresh full-test KLIB/model compilation and
226 Python guards, not Apple/runtime acceptance. Eleven mandatory application
methods/three host sources require new immutable execution. No row below is
promoted by these scoped results; ledger87implemented/69partial/8unresolved/
0verified, strict packaged Kotlin consumers still zero. Prior dated observations
remain historical, not current blanket claims of missing or passing coverage.

[UIKit40449374922](native-ui-application-host.md#actual-delegate-initialization-failure-and-owning-repair)
passes actual Apple link/sign/install/owned cleanup, but crashes in its test-only
Objective-C initializer before any testcase/XML. The owning initializer/full-test
KLIB and bounded diagnostic repairs are compile/tooling evidence only; genuine
application, seven presenter/three host and complete matrix gates remain pending.

Latest additive evidence: [Android40449398030](checkpoint-android-runtime-20261027.md#actual-inline-dom-restoration-failure-and-real-url-fixture)
still fails24pass/1fail before navigator replacement; the genuine URL fixture
compiles, not executes. [Dependency005/006/008](dependency-lock-witness-20261027.md)
preserves both failed runtime suites/witnesses and supplies exact four-lock
rejection evidence, but no daemon binding, actual root/convention enforcement
or independent trust. No release gate/finding is promoted by these observations.

No row is automatically passed by checking in this plan. Each executed receipt
must include immutable source SHA, command, host/runtime/SDK, exit status, exact
nonzero test counts, input/output hashes and missing coverage.

| Gate | Required evidence | Present status / owner |
|---|---|---|
| Issue resolution | All 164 baseline findings plus current imported topics have verified dispositions; dependencies/risks reviewed, no automatic bulk closure | Pending; lead (historical area-owner handoffs retained) |
| Source/API baseline | Clean pre-development source, fresh compiled artifacts, original/public API inventory and reviewed before/after deltas | [Clean baseline completed](evidence/abi-baseline-94d2492e/README.md): 23 JARs, 331 inspected / 295 exported classes. [Dirty local comparison executed](evidence/jvm-diagnostic-20261024T224234Z-geo-repair/README.md): 23 JARs, 513 inspected / 449 exported; reviewed raw delta still exits1. Immutable release candidate/compiler ABI pending. |
| Library regressions | Actual common/JVM/browser/Android/Apple tests, no sample substitution; module bug-specific tests including boundary/concurrency/ownership | [Immutable development CI at6eb7c66](checkpoint-ci-20261026.md): core831 and macOS426 pass; iPhone332pass/16fail and WebView0 after compile failure; Windows421pass/1fail plus4 unexpected skips. Earlier JS004/Wasm004 and Android-device004 dirty diagnostics remain preserved. Later repairs, complete-platform and release-candidate results pending; host is not device. |
| Native behavior | Real JNI, native modal cancel/success/teardown, permission sequences, iOS security scopes/providers, AppKit/UIKit main-thread/native lifecycle checks | Real macOS Arm64 AppKit cancellation/diagnostic/borrowed-pointer tests passed at6eb7c66; only one host/scenario scope. UIKit application-host/native acceptance and Android device/minimum-API/provider gates remain pending; compilation cannot waive them. |
| Consumer matrix | Independently resolve/compile/run candidate artifacts on declared KMP targets and intended desktop slots/minimum runtimes | Full21-root [standalone consumer](../../tests/consumer/README.md) remains unexecuted. The [two-root Linux desktop diagnostic](evidence/github-actions/40507836194/lead-independent-review.json) actually passes7/7 mandatory methods/two fresh XML, four classpaths/eight exact candidate bindings after four real local staging tasks at8ab82. This partial real consumer does not clear native/all-root/minimum-platform/ABI/legal/dependency gates. |
| Published graph | All 21 roots × 7 coordinates (metadata, Android, desktop, JS, WasmJS, iOS Arm64/device and Arm64 simulator), complete redirect/dependency graph, exact version, no old NativeCmpKit fallback | [Executed local-only metadata+desktop staging](checkpoint-ci-20261026.md#actual-maven-staging-attempt-remains-failed) exits1:38/42 coordinates,19/21 roots; picker/share correctly blocked by legal guards. Zero tests/strict consumers; remaining Android/browser/Apple graph pending. Earlier IO-only offline failures remain preserved; no pre-switch equivalence or registry publication claim. |
| Native payloads | Five intended desktop slots for each of picker/share; exact source/lock/toolchain/library-version/manifests, SHA/CPU, independently verified host loads | Pending; per-host partial checks explicitly remain partial |
| ABI and compatibility | Kotlin compiler dumps plus JVM descriptors/constants, JNI signatures/resource names and old consumer re-linking; reviewed intentional dependency changes | Two [local-JAR diagnostics](evidence/jvm-diagnostic-20261024T224234Z-geo-repair/README.md) passed the same 6 Java cases / 31 assertions; first exposed real EarthRadius access regression, second verified minimal repair using original bytecode and separate source compile. Raw 19→18 removals individually reviewed, comparator remains failed; staged/KMP ABI gates pending. |
| Legal distribution | Apache LICENSE/NOTICE + copied-code/font notices in actual artifacts/accompanying ZIPs; hash-verified native dependency license material and reviewed obligations | **Blocked**: [fresh explicit JNI supplementation](native-license-supplements.md#fresh-real-collection-and-independent-inspection) reduces 16→15 material gaps per native module; two exact JNI texts/six proofs now source-bound. Both collectors exit1, notice inspection retains16 failures each,15 shared objc2 identities/SDK ambiguity remain. No live notice install/legal clearance. New catalog bytes still need immutable artifact verification. Historical archive-only failures remain. |
| Dependency trust | Exact locked Gradle/JS/Rust/Python graphs, artifact verification, resolved-graph vulnerability review; no floating release action/toolchain | Build-owner work; prior audit scan is not a scan of changed artifacts |
| Stable CI | Reviewed least-privilege workflows (exact action references optional); tests distinguished from compile/zero/cached/skipped results; bounded jobs; repeatable clean/checksum-proven outputs | Core/macOS pass at6eb7c66; Apple/Windows fail. New owned API35 device controller/APK configuration and source-byte fixes still need immutable hosted execution. No blanket green or release-gate pass. |
| Publication identity | Exact artifact list/version, registry permissions/ownership, signing requirements if applicable, package visibility, no unintended deployment | GitHub Packages proposed; Central/signing credentials not observed |
| Post-publication consumer | Download **published** bytes into an independent consumer, compare digests to verified candidate, resolve every variant, execute selected consumer smoke/regressions | Not started; no package has been published by this development phase |

Latest [actual UIKit completion](checkpoint-native-ui-runtime-20261027.md) is
**121/121 at immutable202059 attempt2**,24 fresh XML, zero skips, all13 required
application methods/full cleanup. The unchanged image test completes20 GC calls/
final bytes, not ASan/Instruments or a diagnosis of its prior interruption.
14 dispositions gain partial class-scoped evidence:70implemented/81partial/
8unresolved/5verified, still nine closures. Current tab/remember regressions
compile at725 held inputs and desktop helper1/1 passes; new16-case immutable
native execution remains required. Navigation40528445496 is incomplete while
iPhone runs. No table gate is broadly promoted by this partial checkpoint.

The additive [2026-10-27 cache record](native-cache-security.md) preserves actual
Windows71 executions (66pass/5fail) and the subsequent immutable77/77 cache-suite
pass, with all five failed methods repaired, no removed cases and no unexpected
skips. Full-platform/loaded-DLL/native-owner requirements remain. The
[Android selection record](android-device-selection.md) preserves all three
zero-test hosted failures: run40430738675 atfa27c39f passes selector/report guards
and clean owned-emulator teardown but has no XML/testcases and an unknown
underlying UTP/device cause. Its early-diagnostics repair needs a fresh immutable
rerun. The [UIKit host investigation](native-ui-application-host.md) distinguishes
six actual generated Linux native fixture executions from zero library/iOS tests;
worker execution/failure propagation and genuine application hosting are pending.
Neither the812-method held preflight nor subsequent144-method synthetic CI checks
clear native, dependency, legal, ABI, consumer or stable-CI gates.

The additive [2026-10-27 repair checkpoint](checkpoint-verification-20261027.md)
retains the fourth failed Android run at569b1e16. Actual UTP XML filenames/hashes
exist in its public output while the declared intermediate/old collector is
empty: **zero parsed evidence does not prove zero native executions**. The
contents were not uploaded, so native counts and picker/WebView causes remain
unknown until a correctly collected immutable rerun. The source-held collector
regressions pass146 CI-tooling methods, not device tests. Actual Linux owned-worker
body/failure/termination diagnostics now pass their positive/negative contracts;
UIKit KLIB lowering succeeds separately. Neither proves Apple application hosting,
KGP JUnit integration, library-native behavior or any release/security gate.

[Held preflight005](evidence/ci-preflight-20261027-005/lead-review.json) separately
passes21 commands/826 Python-tooling methods, strict MkDocs and actionlint with
unchanged inputs. Counts reuse the146-method collector green; they are not
additional native/library/consumer executions or release verification.

The [subsequent actual Android review](checkpoint-android-runtime-20261027.md)
recounts67 executions (65pass/2fail) atab213b40. Picker fails at native hard-link
setup; WebView fails at its history precondition before replacement assertions.
The real-gesture repair and finite WebView-only rerun are not yet executed.
Neither root/SELinux bypass nor assumption skips are accepted. Actual Linux KGP
worker parsing now produces fresh positive/intentional-negative XML and correct
Gradle failure propagation despite protocol-controlled native result0; this is
four diagnostic executions, **zero library/iOS tests**. Genuine application
hosting and all native/dependency/legal/consumer/ABI gates remain open.

`verify_artifacts.py` always reports `release_readiness_certified=false`. Even
successful full static package inspection cannot certify behavior or legal
clearance. Its `complete_declared_artifact_matrix_requested` says what was asked
to be inspected, **not that the requested matrix passed**; inspect `success`,
failed checks and the linked runtime evidence separately.

The later [2026-10-26 tooling checkpoint](checkpoint-20261026.md) does not change
any gate: 737 offline Python methods passed, but strict documentation failed in
that full sweep. The separate link repair passes 73 development-tooling methods
and strict documentation with five generated-target checks; the two method
counts overlap. These are local tool/document checks, not new library, packaged
consumer, dependency-enforcement or hosted-CI results. Actions were disabled
at that checkpoint; the later owner decision authorizes verification CI.

## Credentials and destination assessment

Latest [contained continuation](checkpoint-verification-20261027-continuation.md):
Android40453976628 atbe32a7d6 passes25/25 emulator executions (one native history
method and24 common methods), no skips and clean owned teardown. Current native
navigator/history/identity assertions pass; complete state/callback/other-target/
minimum/provider scope remains. Actual007's six fixture invocations and12 client/
daemon observations with6 bindings pass; ordinary enforcement/acquisition/trust
and forced-daemon cleanup remain unverified. UIKit's initial run fails at runner
Rust DNS before testing; only its failed job is rerun at the same immutable SHA.
Reviewed attempt2 links/signs/installs/cleans up, but eager activation attachment
checking crashes before any testcase/XML. Its bounded startup-readiness repair
passes source guards and fresh full-test KLIB/model compilation, not Apple/native
execution; see [the additive application record](native-ui-application-host.md#actual-activation-attachment-failure-and-bounded-startup-repair).
Current ledger87implemented/69partial/8unresolved/0verified.
All native/device/legal/dependency/consumer/ABI and release gates remain; zero
strict packaged Kotlin consumers, no issue closure or publication.

Read-only preparation inspected **names/presence only**: no GitHub repository
secrets, no secrets in the existing `github-pages` environment, no named local
Maven Central/signing environment variables, and no global Gradle property file
containing available publishing configuration were observed. No values were
printed or harvested. This is a scoped observation, not proof the owner has no
credentials anywhere.

Central publication/signing is therefore **not presently configured through
those channels**. A first Maven destination can instead be **GitHub Packages** at
`https://maven.pkg.github.com/NativeCmpKit/NativeCmpKit`, using a separately
gated Actions job with `packages:write`, scoped to this repository and only the
verified candidate. A following GitHub prerelease can link the immutable package
coordinates, checksums, notices, changelog and verification receipts. Registry
access and package visibility must still be verified; authorization is not a
working credential/registry proof. Do not claim Maven Central availability.

GitHub Maven downloads generally require authentication even for public
packages. [Draft installation instructions](preview-installation.md) show a
read-only package token held outside source control; test that actual path after
publication. Never pass token values in command arguments/logs or commit Gradle
credentials. Token-scoped publication jobs must not run untrusted pull-request
code or inherited historical workflows.

## Producer-independent consumer design

The new `tests/consumer` build has its own settings/plugins/dependencies and
exclusive-content repository for the candidate group. It has **no project,
composite build, mavenLocal or producer source fallback**. All 21 identities are
explicit, including the permission aggregator and ten specialized permission
modules plus permission core. The three included unpublished prototypes/modules
(navigation, geo, maps) are not falsely promised as available Maven packages.

The initial fixture adds eight common executable contract methods, six desktop
filesystem/stream/concurrency methods and three packaged-JNI methods. These are
**test inventory, not passed counts**. The Composable probe compiles real public
APIs without pretending it exercised native presenters. JNI tests use real
artifact resources and isolated extraction/lookup paths; valid handle loops do
not certify GUI cancellation, invalid-pointer handling or memory sanitizers.
An additional Java fixture compiles against the old source-bound JARs and runs
unchanged class bytes on both old/new runtimes: six narrow cases / 31 assertions
passed [baseline-only fixture sanity](evidence/legacy-binary-baseline-sanity-20261024T195518Z/README.md),
then passed on both the first and repaired second **local-JAR** candidates with
identical baseline class hashes. That is six reused cases, not 12 independent
tests or a Maven consumer pass. A separate geo field probe failed the first
candidate and passed the repaired second with the original failed class bytes;
see [the complete paired evidence](evidence/jvm-diagnostic-20261024T224234Z-geo-repair/README.md).
**Zero of the 17 strict Maven Kotlin consumer methods have executed.** Python
fixtures only test the gate tools and synthetic inputs; their count is never a
Kotlin/Java/native behavior pass count.

All intended desktop slots remain: Linux glibc x64/Arm64, macOS x64/Arm64 and
Windows x64. Windows Arm64 had loader path strings but no working build/runtime
evidence in the original code; it is explicitly unsupported pending a tested
builder/runtime, not a removed known-working target. No musl/Intel-iOS/Node or
Kotlin/Native desktop support is newly claimed. Each intended slot still needs
its own evidence.

## ABI evidence provenance

The five preexisting audit JARs copied before source development are
**supplemental only**: their bytes and 180 javap-inspected classes were preserved
under `/tmp/nativecmpkit-abi-baseline`, with explicit provenance limitations.
They cannot alone close compatibility. A separate clean detached worktree at
`94d2492e` (the synchronization commit, before production fixes) **successfully
rebuilt all 21 published desktop JARs plus unpublished navigation/geo** with
bounded JDK17/Gradle9.7.1/Kotlin2.4.20/Rust1.98.0 inputs: 151 forced-rerun tasks,
exit 0, **zero tests**. The [completed receipt](evidence/abi-baseline-94d2492e/README.md)
binds fresh JAR hashes to 331 inspected classes / 295 exported class surfaces and
9,961 member records. It also proves equality of 369 selected production source
blobs to the original audit baseline, with build/identity/tests excluded.
Original build logic was retained; the formerly-unlocked generated Cargo graphs
are archived as observed offline resolutions, not retroactively called pinned
baseline inputs.

Two subsequent real local-JAR comparisons used held **dirty** input snapshots,
not an immutable release commit. The first 700 inputs / 23 JARs exposed a genuine
`LatLng.EarthRadius` Java-source/reflection regression despite the six-case
fixture's success. A minimal deprecated public-field repair and new regression
test changed exactly two source paths; the second 701 inputs / 23 JARs changed only
geo's JAR. The original baseline-compiled field fixture and separate Java-source
compilation then both passed, alongside 39 producer GEO desktop cases.

The raw JVM comparison remains **exit1, 18 removals / 311 additions** (first:19/311).
All remaining records have exact source-based classification: four synchronization
modifier-only records preserving invocation descriptors, four Kotlin-internal
removals, ten generated private/local implementation removals. No blanket
exclusion rewrote either failure. This is useful limited development feedback,
not universal Java/Kotlin compatibility or verified package consumption. Both
postchecks passed and their freezes were released; use preserved snapshots, not
later mutable output, to reproduce those results. **Maven/distribution/native/
release flags remain false.**

JVM `javap` public/protected signatures over-approximate Kotlin internals. A
changed declaration may need compatibility review even if descriptor linkage
still works; const values/default methods/constructors matter. Kotlin/Native,
Swift exports, Android platform-specific public types, nullability, inline bodies
and exact old Kotlin compiler compatibility need additional compiler/consumer
evidence. See [compatibility policy](compatibility.md).

## Prospective publication sequence after readiness and security gates pass

Verification Actions and local-only staging/consumer work are authorized now.
The publication steps below remain inert while gates are unsatisfied. Passing
local checks or enabling Actions does not authorize unverified distribution.

1. Freeze an additive commit and exact candidate version, with clean source and
   all baseline history/attribution preserved; no forced history/tag replacement.
2. Build every target/native slot once on its correct trusted host. Reuse only
   immutable successful input-bound outputs. Collect raw test reports and
   source/native/dependency/license provenance, then assemble the **same bytes**
   into an isolated candidate Maven repository.
3. Run static archive/metadata/license and full native/source matrix checks, then
   independent packaged consumers. Exercise minimum runtime/platform and native
   scenarios; reject source-compiled substitutes or missing reports.
4. Review every outstanding actionable issue, exact compatibility delta,
   changelog, license obligations and remaining limitations. No unverified
   platform is marked supported merely because its file exists.
5. Publish only the verified package set using the isolated, purpose-scoped job.
   Verify remote bytes and a fresh authenticated consumer. Reconcile partial
   registry failure before retrying; do not overwrite versions or pretend an
   incomplete set is successful.
6. Create the authorized GitHub **prerelease**, linking exact coordinates,
   verified installation and hash/notices/evidence receipts. Preserve failure
   observations as well as success. Keep unrelated publishing/Pages inert.

Until those steps have evidence, the correct state is an unpublished candidate,
not an announced first Preview Release.
