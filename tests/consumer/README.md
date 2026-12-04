# Independent package consumer and release checks

This is **not a sample application or an included producer project**. It resolves
all 23 NativeCmpKit candidate publication roots from an explicitly supplied **local
Maven repository**. It never uses `project(...)`, `includeBuild`, `mavenLocal`, a
producer source directory, or a remote fallback for `io.github.apdelrahman1911.nativecmpkit`.
Missing artifacts must fail. Third-party dependencies still come from Google,
Maven Central and the Gradle Plugin Portal.

**Status:** infrastructure under development. Tests added to this directory are
not execution evidence until the named command, revision and result are recorded
in [`docs/development/evidence/`](../../docs/development/evidence/).

## Scope

| Check | What it does | What it does not prove |
|---|---|---|
| `verify_artifacts.py` | POM/module identity, exact internal versions, target redirects, file hashes/sizes, safe archives, notices, no duplicate desktop classes, native byte/header/independent revision/clean-producer contract | Correct runtime behavior, trusted-builder attestation, signing identity, legal clearance, release readiness |
| `verifyCandidateResolution` | Resolves all 23 Maven roots on the selected classpaths and rejects project substitution | Runtime behavior |
| `PublicApiConsumer.kt` and `PublishedAndroidBindings.kt` | Compile representative library APIs, including the Navigation host and Geo tracker. The Android probe exercises dependency resolution for AndroidX navigation and the public Geo binding types | Native rendering, permissions, or exhaustive ABI coverage |
| `PublishedCommonContractTest` | Ten packaged value, API-linking and state tests, including Geo coordinates and Navigation back-stack entries | Native feature parity |
| `PublishedIoConsumerTest` | Six real filesystem/stream boundary, empty, Unicode, independent-concurrency and repeated-close tests | iOS security scope, Android providers, native save-dialog outcomes, exhaustive leak/sanitizer campaign |
| `PublishedNativeConsumerTest` | Three tests require exact staged loaded-bridge JAR names/hashes and same-owning-JAR native resources, then initialize bridges, query native share capability and create/destroy 100 valid picker configurations | Displaying/cancelling a dialog, real AppKit sharing, stale/invalid handles, physical device behavior; the full packaged run is still pending |
| `verifyNativeConsumerResults` / `verify_native_test_results.py` | Native-only focus requires a fresh invocation directory and exactly the three original class/method identities, zero fail/error/skip and no foreign XML; preserves original JVM assertions | Synthetic XML/source controls are not actual JNI execution, binary authenticity, native minima or release readiness; actual Gradle/finalizer wiring is pending |
| `jvm_abi.py` | Public/protected JVM descriptors, class declarations and constants from actual JARs; reviewable before/after delta | Kotlin metadata/nullability/default/inline semantics, Swift ABI, Android/JS/Wasm/Native ABI |
| `binary_linkage.py` | Compiles a six-case Java fixture against source-bound baseline JARs; runs unchanged class bytes on baseline and staged artifacts, or explicitly separate receipt-bound local-JAR diagnostics | Complete Kotlin/default/inline/Compose or non-JVM ABI certification; two local candidates passed 6 cases / 31 assertions, but staged Maven execution remains pending |
| `collect_native_licenses.py` | Raw texts from checksum-verified public `.crate` archives; optional explicit reviewed pinned-VCS missing-text supplements retain exact origin/proofs | Signed authenticity, native functionality, or a legal determination that every obligation has been discharged |

There are **19 intended desktop test methods**, including the ten common methods
also exercised on each selected mobile and browser target. Native test reflection intentionally crosses Kotlin
`internal` to verify retained JNI entry points from a real external artifact.
The test JVM has `-Xcheck:jni`, a task-owned empty `java.library.path`, and an
isolated user home; an installed old binary must not satisfy the test.

### Packaged WebView on mobile and web

The full consumer adds one real iframe test to each browser target. The test
checks the default isolated policy, explicitly loads trusted inline HTML,
evaluates JavaScript, and observes Compose disposal of the actual iframe.

The `identity-linux-android-consumer-webview` and
`identity-apple-consumer-wkwebview` profiles stage the WebView root plus the
selected platform variant in the local verification repository. Their
independent apps compare the resolved AAR or KLIB with the staged bytes and
exercise HTML loading, the public JavaScript result, and native disposal on an
API 23 emulator or an iPhone simulator. Each profile records its source
revision and actual test result. The desktop consumer has its own qualification
route for JavaFX and transport cancellation. [Desktop consumer](webview-desktop/README.md)

### Separate, deliberately partial Core/IO diagnostic

The [new standalone JVM fixture](io-desktop/README.md) selects only Core/IO
metadata+desktop and reuses all six IO methods **byte-identically**, plus one new
actual loaded-class JAR-origin/hash method. Finite `consumer-core-io` verification
stages four actual publications and copies that fixture independently; all seven
named methods/two fresh XML, four exact resolved classpaths and source/staging/
runtime bindings are mandatory. No project/composite/source/old-NativeCmpKit/Maven-local
or remote candidate-group fallback is allowed. The records for this diagnostic
cover its two selected publication roots.

At [the contained2026-10-27 checkpoint](../../docs/development/checkpoint-consumer-uikit-20261027.md),
the adapter/Kotlin consumer remains uncompiled/unexecuted. Scoped201 Python
methods/actionlint and308 corrected static checks on older partial staging are
**not consumer execution or release evidence**. The partial controller bounds
its process group, not detached daemons or ordinary dependency trust. A future
partial pass does not replace the full native/KMP/ABI/legal/consumer gates.

The [2026-10-28 important Core/IO run](../../docs/development/evidence/consumer-core-io-important-20261028/README.md)
is now accepted **7/7 actual methods/two fresh XML** at immutable1ceb9d68,
run40666901460. Four actual metadata+desktop publications and four independent
classpaths, exact loaded staged-JAR origins/hashes,806 own-Git held inputs and376
partial static checks pass. This does not execute the full21-root/17-method/native
fixture or clear ABI/legal/security/dependency/release gates. No registry packages.

## Local candidate consumption

Schedule Gradle with the lead. First populate the **isolated verification Maven
repository** using the producer's local-only staging tasks. See the build-owner
procedure in [`docs/development/BUILD.md`](../../docs/development/BUILD.md); never replace this with a remote publish
or `publishToMavenLocal`. A local candidate can use `0.1.0-preview.1` without
stamping a release/tag or sending artifacts to a registry.

The coordinated producer contract is the following (**not yet executed as
consumer evidence**). It stages metadata + desktop only, with unsigned output
allowed solely in the isolated local repository:

```sh
./gradlew stageVerificationPublications \
  -PnativecmpkitVerification=true \
  -PnativecmpkitVerificationTargets=desktop \
  -PnativeCmpkit.version=0.1.0-preview.1 \
  --max-workers=2 --no-configuration-cache
```

`nativecmpkitVerificationTargets=all` requires suitable trusted producer hosts
and the full target/native assembly described by the build owner. No remote or
Central publication may bypass signing/verification using this local-only flag.

From the repository root, after successful staging and independent review of
the clean producer revision/source root, run **only the missing three native
methods on one intended host**:

```sh
./gradlew -p tests/consumer verifyCandidateResolution verifyNativeConsumerResults \
  -PnativecmpkitRepository="$PWD/build/verification-repo" \
  -PnativecmpkitVersion=0.1.0-preview.1 \
  -PconsumerTargets=desktop -PnativecmpkitConsumerTestFocus=native \
  -PnativecmpkitExpectedNativeRevision="$REVIEWED_PRODUCER_REVISION" \
  -PnativecmpkitProducerSourceRoot="$REVIEWED_PRODUCER_ROOT" \
  --no-build-cache --max-workers=2 --no-configuration-cache
```

This is the **prepared task contract, not an executed Gradle/JNI pass**. The
fixture resolves all 23 roots and compiles the public API probes. The native
focus selects the original three JNI methods. Omit
`nativecmpkitConsumerTestFocus=native` and use `desktopTest` for the full
19-method inventory, with the same independent producer properties. Do not
replay accepted methods merely to fill a report; the lead checks applicability.

Every desktop Test now depends on `verifyCandidateNativePackages`, which first
depends on `verifyCandidateResolution` and then invokes the source-bound static
checker **before test/JNI initialization**. It requires an explicit independent
producer root matching the supplied full revision and a clean Git checkout;
neither is read/inferred from the candidate artifact. Inspecting producer source
provenance is not a project/composite dependency or a compiler substitution.
Copied consumers must retain the checker and its native notice/helper modules.
All native/material/notice checks remain strict and no dirty diagnostic or
reduced-module flag enters this task's command.

Use `native_consumer_carriage.py` to prepare an independently copied full fixture
without silently omitting the lazy schema3 checker helper:

```sh
python3 -B tests/consumer/native_consumer_carriage.py \
  --source-root "$REVIEWED_CARRIER_SOURCE_ROOT" \
  --expected-source-revision "$REVIEWED_CARRIER_SOURCE_REVISION" \
  --output "$FRESH_EXTERNAL_INDEPENDENT_BUNDLE"
```

This copies 19 consumer, configuration and checker files, including
`native_license_legacy_winapi.py`, the active schema4 reader and its unchanged
inert-v2 primitive dependency, without altering the full21 dependency or
original17 desktop-method source. Its separate `inert-material-context/` contains
only the exact20 legacy catalog files and original clean7d6 full93/48 metadata;
that archival context is **not** a native producer source root or a complete
current collection. Point the copied consumer's native preflight at the actual
independently reviewed clean producer checkout, never this inert directory.
The carrier source revision is not inferred from metadata or a candidate.
Preparation/readback imports no native code or material loader, stages nothing,
and leaves every consumer/native/material/legal/security/readiness gate open.
See [the bounded carriage and remaining15 source prerequisites](../../docs/development/evidence/current-platform-recovery-20261101/native-carriage20261104/README.md).

The separately reviewed [schema4 notice material and exact-original
carry-forward procedure](../../docs/testing/native-license-schema4.md) preserve
the original failed93/48 reports and their17/15 gaps. Its NEW controls and
verification-only original captures are not actual complete material derivation,
staging, consumer/native acceptance, legal clearance or release readiness. The
active public catalog is producer-source material, not part of the carriage's
22-file inert context. Do not rerun the original ordinary registry payload scans
to repair these gaps, and do not infer a producer revision from the carrier.

Native-only focus disables UP-TO-DATE/build-cache reuse and uses a new UUID XML
directory. The result checker is both an explicit task depending on desktopTest
and its finalizer: missing/NO-SOURCE, failed, skipped, foreign or stale directory
results must not silently pass. Its report is bounded/flat, contains one owning
XML and exactly the original3 methods. Original JNI checks, staged/loaded
JAR-origin binding, serial forks and 100-handle `finally` disposal remain intact.
The task stores package and result JSON receipts under
`build/reports/native-consumer/<invocation>/`, without publishing anything.

Independent **static-only** package inspection can also be run separately below.
Do not needlessly repeat it after an accepted unchanged auto-preflight; this
standalone command never initializes JNI:

```sh
python3 tests/consumer/verify_artifacts.py \
  --source-root "$REVIEWED_PRODUCER_ROOT" \
  --repository "$PWD/build/verification-repo" --version 0.1.0-preview.1 \
  --target desktop --native-platform linux-x64 \
  --expected-native-revision "$REVIEWED_PRODUCER_REVISION" \
  --output build/consumer-static-linux.json
```

The static command is a **partial Linux/desktop scope**, not a release pass. It
still checks every publication root. Omit target/native-platform filters for the
full static 23 × 7-coordinate / five-native-slot matrix, after all host artifacts
are assembled. Timestamped SNAPSHOT repositories are deliberately excluded from
the static release check; use an exact non-SNAPSHOT local candidate version.

`REVIEWED_PRODUCER_REVISION` must be the full commit independently obtained from
the inspected producer source/run/input receipt, **not read from the candidate's
manifest**. Native desktop inspection now fails if it is absent, any selected
slot records a different revision, or the producer records a dirty tree. The
source inventory and bytes must still match; these checks establish consistency,
not builder authenticity. Nonnative Core/IO and WebView partial controllers do
not need this option and retain their existing accepted scopes.
`REVIEWED_PRODUCER_ROOT` must be the independently inspected absolute clean
producer source checkout, not a candidate manifest/path claim. The native focus
is desktop-only and maps the existing five intended JavaFX/native host slots;
Windows ARM64 and musl remain unclaimed. Actual Gradle configuration/task order,
fresh real XML, loaded JNI behavior and minimum-platform compatibility still
require verified staging and host execution before any acceptance/closure.

For a specifically authorized **local dirty diagnostic**, add
`--allow-dirty-native-diagnostic` and explicitly select fewer than all five native
slots. The dirty provenance is retained and the receipt identifies that mode;
the flag is refused for a complete native matrix. Such a diagnostic is not a
trusted producer/full packaged consumer/release pass. Never supply it to an
actual release-readiness consumer or reuse its receipt as a clean producer.

[Batch606](../../docs/development/evidence/current-platform-recovery-20261101/native-package-provenance606/README.md)
records NEW15 + affected2 packaged-source controls, NEW6 runtime-wiring controls
and compilation of the exact modified reflective Kotlin test. These are **not**
executions of any of its three JNI methods. The Gradle runtime-property wiring,
real candidate origins, full21 consumer and native/minimum-platform cells remain
to be executed after genuine producer/notice/material prerequisites.

Additional target selection (same repository/version arguments):

```sh
# Android compileSdk37/minSdk23 fixture plus Android-host common assertions.
./gradlew -p tests/consumer verifyCandidateResolution allTests \
  -PconsumerTargets=android <same-repository-and-version-properties>

# Real browser runners; provide an installed Chrome suitable for this host.
./gradlew -p tests/consumer jsBrowserTest wasmJsBrowserTest \
  -PconsumerTargets=web <same-repository-and-version-properties>

# macOS/Apple SDK required; device framework linking is not device execution.
./gradlew -p tests/consumer iosSimulatorArm64Test linkDebugFrameworkIosSimulatorArm64 \
  -PconsumerTargets=ios <same-repository-and-version-properties>
```

The angle-bracket placeholders above are explanatory, not executable shell
fragments. Task names must be checked against the configured AGP/KGP version;
`allTests` on the Android-only fixture must produce populated XML, not `NO-SOURCE`.
No sample application participates. An Android-host test is **not** an emulator
test; an API23 emulator/consumer APK and actual native mobile interactions remain
separate acceptance gates. Likewise common browser/iOS assertions do not test
picker/security-scope/UI integration by themselves.

Desktop JavaFX **21.0.13** and Skiko are consumer-selected runtime dependencies.
The fixture's explicit five-classifier mapping is part of the documented
[dependency migration](../../docs/development/compatibility.md), not a workaround
that conceals producer-host classifier metadata. The static check rejects that
producer-host defect independently.

## ABI snapshots

The snapshot inspects JVM declarations in the current NativeCmpKit namespace.
Use the auditor from the historical revision when inspecting the old namespace.

```sh
python3 tests/consumer/jvm_abi.py snapshot \
  --jar nativecmpkit-io-desktop=/absolute/candidate/nativecmpkit-io-desktop-0.1.0-preview.1.jar \
  --revision <full-source-commit> --provenance '<inspected-build-receipt>' \
  --output build/candidate-jvm-abi.json

python3 tests/consumer/jvm_abi.py compare \
  --before /absolute/source-bound-baseline.json --after build/candidate-jvm-abi.json \
  --output build/jvm-abi-delta.json
```

Supply every selected artifact using repeated `--jar`. An artifact omitted from
the candidate is a removal. New methods are retained in the delta; removing or
changing exported surface fails the command. Do not use a broad exclusion list
to erase compatibility changes. `javap` includes JVM-public Kotlin internals, so
class/member deltas need a reviewed public/internal classification in addition to
compiler-generated Kotlin ABI checks. Merely asserting a source SHA in this tool
does not prove the supplied binary was built from it: retain the actual source
cleanliness/build/input/output receipt.

The [separate old-binary fixture](binary/README.md) prevents recompilation against
the candidate from masquerading as binary compatibility. Its six Java cases /
31 assertions passed baseline sanity and **two real local-JAR candidate
diagnostics**, and are separate from the 17 unexecuted Kotlin Maven consumer
methods. The same six cases repeated are not 12 independent tests. Its
**staged-artifact mode** requires successful all-module
desktop static inspection; the separate explicitly labeled local-JAR diagnostic
mode does not clear artifact/distribution gates. Both keep exactly the same
third-party dependencies on the old/new runtime. See its README for the exact
source/receipt/JAR binding and limitations.

The [first actual raw delta](../../docs/development/evidence/jvm-diagnostic-20261024T223018Z/README.md)
failed with 19 removals and revealed a confirmed Java-source/reflection regression
for unpublished geo's `EarthRadius` field. The [second diagnostic](../../docs/development/evidence/jvm-diagnostic-20261024T224234Z-geo-repair/README.md)
verified its minimal repair using the original failing class bytes and separate
Java-source compilation. Its raw delta still exits1 with 18 individually reviewed
internal/generated/synchronization records; no whole-API claim follows. Both
diagnostics used receipt-bound dirty source snapshots, **not staged Maven
artifacts**, and preserved all original failures. The strict Maven build here
was not weakened or replaced with alternative source scaffolding.

## Rust dependency notice collection

After the native owner settles and fetches the exact lockfiles, export metadata
with `scripts/native/artifacts.py metadata --module nativecmpkit-file-picker` (repeat for
share). This is locked/offline metadata, not a build. Then:

```sh
python3 tests/consumer/collect_native_licenses.py \
  --metadata build/native-metadata/nativecmpkit-file-picker.json \
  --registry-cache /absolute/public-cargo-cache/registry/cache/<crates-io-index> \
  --output build/native-notices/nativecmpkit-file-picker
```

Repeat for share. The output must be empty/new; no unrelated files are deleted.
The complete output directory is merged at the **root of that module's notices
ZIP**, not flattened. Missing archives/license text, altered checksums, links,
traversals and unreviewed sources fail; gaps remain in the report. Cache paths are
not exported. The collector reads bounded members without extracting tar archives
or executing their code. The report explicitly leaves legal review incomplete.
The exact sanitized metadata schema is validated **before any copying**; raw
Cargo fields (including manifest paths), unknown graph/package fields, filtered
target graphs and outside-package license paths are rejected. The static package
gate independently reconciles report, metadata, candidate Cargo hashes and every
locked registry package before checking the collected text bytes.

The [explicit pinned-VCS adapter](../../docs/development/native-license-supplements.md)
may be requested with `--vcs-supplements /absolute/reviewed/public/catalog`
(the source catalog is `licenses/native-dependency-supplements`). Default remains
archive-only. Only a validated missing-text gap may use this boundary; checksum,
declared-file, encoding, path/link and other errors never fall back. Every external
text and full crate/VCS/catalog proof is independently compared with reviewed
source bytes. Use canonical non-symlink public paths, not machine/private roots.
The fresh actual JNI supplement resolves one material identity only: both
collections still exit1 with15 shared objc2 gaps each, not legal clearance.
No incomplete output was installed into live `build/native-notices`.

The catalog is byte-bound public evidence: `.gitattributes` prevents newline
conversion. One exact author's Apache file retains its observed extra EOF LF
through a file-specific blank-at-EOF exception, not altered/rehashed text. Real
Git fixtures verify index/checkout bytes with `core.autocrlf=true` and retain
the other whitespace guards; this is not Windows runtime verification.

Accompanying ZIPs use `META-INF/nativecmpkit/{LICENSE,NOTICE,...}`. Embedded
JAR/AAR copies use `META-INF/nativecmpkit/<retained-project-name>/{LICENSE,NOTICE,...}`
to avoid introducing duplicate legal resource paths when several libraries are
packaged together. Native dependency texts are already scoped by owning module.

The [first actual locked collection](../../docs/development/evidence/native-license-material-20261024T193225Z/README.md)
is **blocked**, with preserved corrected text bytes and complete observations:
16 archive-text gaps per native module; pinned JNI supplemental material available
for one; 15 objc2-family material gaps and an upstream SDK/licensing ambiguity
remain. There is no live notice installation or legal clearance. The command
above describes the eventual installation location, **not authorization to copy
an incomplete collection there**. Further attempts must use new staged output
paths and retain their original failures.

## Tooling regressions

```sh
python3 -m unittest discover -s tests/consumer -p 'test_*.py' -v
```

These are adversarial **gate-tooling** fixtures, not Kotlin/native tests. They
exercise missing/tampered artifacts, classifier regressions, unsafe archive paths,
DTD/entities, checksum and notice loss, native object headers and JVM API deltas.
Fixture JAR/ELF/PE contents are synthetic; their successful inspection never
counts as successful consumer or native behavior.

## BUILD-006 runtime inventory and API anchors

Run the full library test lane from a clean report tree with test caching
disabled. Summarize the fresh reports and select the lane run by that job.

```sh
python3 scripts/audit/summarize_junit.py --require-reports --output build/junit-summary.json
python3 scripts/ci/check_module_test_inventory.py build/junit-summary.json --lane androidHostTest
```

The other lane names are `desktop`, `jsBrowserTest` and `wasmJsBrowserTest`.
Omitting `--lane` requires all four lanes in one summary. Focused runs that
select individual modules or tests use their own narrower acceptance criteria.
Check the Gradle task outcomes for fresh execution.

For the offline API anchor check, supply the four locally staged JVM JARs, the
Picker and Share JNI export listings from those native builds, and the generated
`NativeCmpKit.h` from linking the `:sample:common` framework on an Apple host.
Generate the listings using `nm -D --defined-only` on Linux, `nm -gU` on macOS
or `dumpbin /exports` on Windows.

```sh
python3 tests/consumer/check_public_api_contract.py \
  --core-jar "$core_desktop_jar" --io-jar "$io_desktop_jar" \
  --file-picker-jar "$picker_desktop_jar" --share-jar "$share_desktop_jar" \
  --file-picker-exports "$picker_export_table" --share-exports "$share_export_table" \
  --framework-header "$nativecmpkit_header"
```

The gate checks the public namespace and representative JVM signatures, both
JNI bridges' required exports, the Swift app's framework entry point, and the
independent consumer's JDK 17, Android API 23/compile SDK 37, Kotlin 2.4.20 and
Compose 1.12.0 baseline pins. Use the independent Gradle consumer on the same
staged revision to exercise that toolchain. Full JVM member deltas are covered
by the separate snapshot command above. Run
`cargo test --locked --test appkit_stress_post_task65` in
`nativecmpkit-share/native`. On macOS the standalone executable also stresses
the production main-queue cancellation path without requiring a key window.
Set `NATIVECMPKIT_STRESS_LIVE_PICKER=1` in an interactive macOS session with a
supported picker to include the live-window case.
