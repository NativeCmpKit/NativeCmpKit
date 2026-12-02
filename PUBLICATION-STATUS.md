# Publication status

[Exact 23-root inventory](docs/handover/PUBLICATION-ROOTS.md) lists Maven group and artifact, Gradle module, API, dependencies, source sets and tests for every root, including Geo and Navigation. All use `module.publication` and share declared Android, iOS device ARM64, iOS simulator ARM64, Desktop JVM, JS and Wasm targets, plus KMP root metadata. The JVM package identity is common, while its runtime classifier spans five host architectures. Compile coverage does not imply capability support; see [module limits](MODULE-INVENTORY.md).

The **renamed candidates are staged**, not promoted to Maven Central. Development version is `0.1.0-SNAPSHOT`. The historical [`v0.1.0-preview.1` release](https://github.com/NativeCmpKit/NativeCmpKit/releases/tag/v0.1.0-preview.1) is the distinct Kira-prefixed preview. Preserve the old release and tag.

| Slice | Actual evidence | Gate |
| --- | --- | --- |
| Android packaged AAR / host | 10/10 packaged host cases [46386648308](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46386648308); actual API23 emulator packaged WebView [46192082086](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46192082086) | Re-run required exact candidate emulator cases; complete actual permission/camera/restoration on hardware. |
| iOS simulator ARM64 | 10/10 packaged cases at `44537385`; owned focus cases [TEST-MATRIX.md](TEST-MATRIX.md) | Frozen candidate and exact app owner/action evidence still required. |
| iOS device ARM64 | Framework compiled and independent Swift link/binary identity on prior revisions | Physical runtime gate remains. |
| macOS Apple Silicon | Latest all-target package staging [46400713248](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46400713248), 23/945/99,595 and exact 9+9 JNI exports | Full independent runtime and OpenJFX integration; the same job's browser failure is separate. |
| macOS Intel | [46395852660](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46395852660), 23 roots, 230 files, 33,821 checks, 9+9 JNI; no browsers executed | Exact candidate real consumers and ordinary Desktop qualification. |
| Windows x64 / Linux x64 / Linux ARM64 | Earlier five-host package stages and exact native inspections; Windows repeat OpenJFX SDK is distinct | Refresh final SHA per-host package manifests, JNI declarations/exports and independent runtime. |
| JS / Wasm | Latest all-root stage passed inspection, each independent engine ran 11 and failed one outer Mocha timeout | Achieve 11/11 each with actual iframe disposal, then full 61-case combined package verification. |
| Unsupported dimensions | No Windows ARM64 packaged JNI, Intel iOS, macOS/Linux Kotlin/Native, watchOS or tvOS promise | Avoid implicit artifact advertising. |

Root coverage comes from artifact inspections. Consumer coverage is the set of named runtime/negative cases, not a proof of every variant or root API. No new physical hardware qualification was recorded. Desktop stop and JavaFX dependency trust apply notably to WebView; File Picker and Share need both JNI native package and real host ownership checks.

## Central acceptance sequence

1. Fix or explicitly disposition open runtime defects and independently verify the chosen ordinary JavaFX dependency. Freeze the candidate version and source; complete target-local ABI/package/NOTICE/license/security gates across all slices.
2. Run isolated `stageVerificationPublications` under the exact allowed workflow and compile/run two independent Gradle metadata and POM-only client forms; validate binary symbols, licenses, attested source, SBOM/provenance where applicable and immutable hashes. Run the full 23-root catalog audit. Local staging instructions are in [runbook](DEVELOPMENT-RUNBOOK.md).
3. Integrate the approved candidate and rerun the full pipeline on merged SHA. Finish [physical device checklist](docs/testing/nativecmpkit-physical-device-verification.md) before release decisions. Obtain explicit owner authorization for signing, version, tag and promotion. Current `release.yml` is manual read-only tag preflight.
4. On approval, verify the immutable tag points to the exact `main` ancestor, plan 23 roots with `scripts/migration/plan_tag_release.py`, then use a separately approved release job and secrets in the authorized store. Authorize release-only flags `nativeCmpkit.allowPublishing` and `nativeCmpkitNativeMode=release` only there. Validate Central metadata/variants, signatures, source/docs, legal assets and transfer plan before publishing. Freshly consume final Maven coordinates and retain digests. Keep Packages, Pages and deployments gated outside this decision.
