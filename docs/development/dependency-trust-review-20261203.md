# BUILD-007 dependency and workflow trust review

**2026-12-04 checkpoint:** The owner approved all six review areas and delegated
compatible upgrades and residual-risk dispositions. The [TASK-105 sign-off](dependency-sbom-and-signoff-20261204.md)
and [reproducible CycloneDX inventory](sbom-20261204.cdx.json) record the rustix/URL
fixes, fresh scans, cold raw Yarn checks and exact verification counts. Final
merged-source five-host replay remains lead-owned before issue closure. The
2026-12-03 observations below are preserved as historical evidence.

Reviewed on 2026-12-03 against `b8a6e49cad34f3c2e7379c35a6b0d138e65d138e`.
Strict Gradle verification rejected a one-byte change to a verified JAR. Fresh
frozen Yarn and hash-locked Python installations passed, and all seven active
workflows use the repository's read-only, SHA-pinned policy. OSV returned matches
for 25 versioned components. Independent provenance, license gaps and advisory
disposition remain open on [issue #40](https://github.com/NativeCmpKit/NativeCmpKit/issues/40).

## Gradle tamper fixture

Copied `org.jetbrains:annotations:23.0.0` from Gradle's local artifact cache
into a disposable file-backed Maven repository under
`/tmp/task45-tamper-fixture/repo`. The copied bytes and a separate download from
[Maven Central](https://repo.maven.apache.org/maven2/org/jetbrains/annotations/23.0.0/)
both matched the tracked SHA-256. The fixture used the checked-in wrapper and a
copy of the entire root verification XML. The only repository used
`metadataSources { artifact() }`. Configuration `fixture` declared
`org.jetbrains:annotations:23.0.0@jar`, and the single `resolveFixture` task
accessed `configurations.fixture.singleFile`.

The control ran from the repository root on Linux x64 with JDK 17.

```sh
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 \
  vps-build run --profile normal --label task45-picker --max-wait 45 -- \
  ./gradlew -p /tmp/task45-tamper-fixture --max-workers=2 --no-configuration-cache \
  --offline --no-daemon --dependency-verification=strict resolveFixture
```

The control exited **0**, with one task executed. For the negative control,
`--max-wait 100` replaced `--max-wait 45` and the fixture copy's final byte was
XORed with `1`. The negative exited **1**, with one task executed and the following Gradle diagnostic.

```text
Dependency verification failed for configuration ':fixture'
One artifact failed verification: annotations-23.0.0.jar (org.jetbrains:annotations:23.0.0) from repository maven
```

The HTML report recorded a mismatched SHA-256.

| Input | SHA-256 |
|---|---|
| Expected and control | `7b0f19724082cbfcbc66e5abea2b9bc92cf08a1ea11e191933ed43801eb3cd05` |
| Single-byte variation | `e167aafc26cbdf1d288af22d6938e909b761eadd5199c91a71fd5ba0fc86818d` |

The fixture was deleted. This covers byte integrity for an explicitly
verified dependency before use. The policy's digests still need independently
established origins across the full population.

## Frozen Yarn and hash-locked Python

The checked-in JS and Wasm locks exactly match the archived manifests' locks
in `docs/development/evidence/build/yarn-materialization-003`. For each graph,
the test extracted the matching `<js|wasm>/manifests` tree from the reviewed
revision into an empty directory, copied in the checked-in lock, and executed
the following from the fixture root. The cache directory and `node_modules`
started empty in each fixture. The two first attempts exited 1 on the full
shared `/tmp` filesystem. Repeating on disk-backed scratch produced the results
below.

```sh
/root/.gradle/nodejs/node-v24.16.0-linux-x64/bin/node \
  /root/.gradle/yarn/yarn-v1.22.22/bin/yarn.js install \
  --cache-folder "$PWD/cache" --frozen-lockfile --ignore-scripts \
  --non-interactive --network-timeout 25000 --network-concurrency 6
```

| Fixture | Exit | Tarball integrity | Unchanged lock SHA-256 |
|---|---:|---|---|
| JS | 0 | 438 SHA-512 entries matched cached tarball bytes. One Git commit archive has no SRI. | `ac890dfd9bcdd1828ce08b597d1d41ce80570f4867a45bda46b8af5126e9a245` |
| Wasm | 0 | 2 SHA-512 entries matched cached tarball bytes. | `adbdd5139676ebe26c65c09bb79e2b0c5c5928e971cfb015eba5086d9283d96c` |

JS directly requests a Kotlin Karma fork at `239a8fc984584f0d96b1dd750e7a5e2c79da93a6`
whose manifest reports version 6.4.4 and MIT. Its downloaded GitHub archive had
SHA-256 `59a8552439d86922c334eaa5ab35fc30a9341d6bcbd1d03fb6fa4b1a5ab08c70`.
That is an observation. The lock contains a commit reference and lacks an
archive digest. The fixture executed Yarn directly, separate from KGP's
ordinary install and its embedded Wasm tooling lock. The root policy pins
Yarn, disables lifecycle scripts, and fails lock mismatches.
[Existing KGP installation review](evidence/build/yarn-frozen-policy-review.md)

| Command from repository root | Exit | Result |
|---|---:|---|
| `python3 scripts/dependencies/check_metadata.py --source .` | 0 | 2,712 root artifacts and 400 standalone convention artifacts. The standalone artifact keys are a subset of the root. |
| `python3 -m unittest discover -s scripts/dependencies -p 'test_*.py'` | 0 | 402 tests, 0 failures, CPython 3.12.3. |
| `python3 -m unittest discover -s scripts/dependencies/yarn -p 'test_*.py'` | 0 | 67 tests, 0 failures. |
| `python3 scripts/docs/verify_locked_environment.py --output build/docs-verification/task45-20261203` | 0 | 41 exact distributions in a fresh Linux x64 Python 3.12 venv, `pip check` passed, one wrong hash rejected with exit 1, lock inputs unchanged. |

The dependency tooling imports Python's standard library and local modules.
The documentation tooling's separate lock uses 41 distinct distributions
including build tools. It downloaded the pinned hashes into a new local
wheelhouse, then installed offline under `--require-hashes`. The verification
scripts and lockfiles were read as inputs. The frozen `integrity_model.py`
SHA-256 was `d58e953d7f94790ee59f8368d7773a9a90f9b526b05470778816a72073cb70fd`.
Several workflows request Python `3.12`, which selects a patch version at
run time. Native builds request `3.12.16`.

## Workflow pin and permission inventory

Parsed each active `.github/workflows/*.yml` using Ruby Psych 5.0.1 with aliases
enabled. Counted literal references in the source and effective step or
reusable-workflow references after alias expansion. Each of the 133 effective
references used a 40-hex-digit SHA. All 30 checkout invocations set
`persist-credentials: false`.

| Workflow | Literal references | Expanded references | Permission blocks | Extra permission |
|---|---:|---:|---:|---|
| `build-native-libs.yml` | 32 | 32 | 1 | — |
| `dependency-verification.yml` | 12 | 36 | 2 | Merge job `actions: read` |
| `gradle.yml` | 37 | 37 | 2 | Tooling job `actions: read` |
| `javafx-dependency-regression.yml` | 4 | 4 | 1 | — |
| `javafx-library-candidate.yml` | 7 | 7 | 1 | — |
| `release.yml` | 1 | 1 | 1 | — |
| `showcase-ui.yml` | 16 | 16 | 3 | — |

All 11 explicit blocks set `contents: read`. The two additional read scopes
serve verification artifact reuse. There are zero explicit write scopes,
including packages, releases, deployments, and OIDC. The release-named
workflow performs tag preflight. `python3 scripts/migration/verify_migration.py
--actions-policy` exited **0** with **132 checks** and confirmed an exact
11-reference selected allowlist, required SHA pins, read-only default workflow
tokens and disabled workflow PR approval. GitHub's commit API returned all
eight distinct pinned commits in their owning repositories. It reported valid
signatures for seven and an unsigned commit for `android-actions/setup-android`
at `9fc6c4e9069bf8d3d10b2204b1fb8f6ef7065407`. These are repository-level controls.
Actions that run nested code, download SDKs or resolve tools have their own
provenance and version surfaces.

## Graph, license and advisory inventory

Parsed all 2,712 root artifact records and 400 standalone subset records.
Each record supplied a valid SHA-256. Gradle checks metadata and artifact
checksums under the current policy. Signature verification is disabled. Root artifact counts were 1,131 Gradle
module descriptors, 697 JARs, 343 KLIBs, 338 POMs, 177 AARs, 18 ZIPs and
8 GZIPs. The root XML SHA-256 is
`473df657be5558aaf4cd1a3b7d55f2b2c2bde6d11cb692af9fe22f6a7d7c1f5d`.
The standalone XML SHA-256 is
`dcec7e5b7f3372a1c64b460b24ec720741047d23d1162fe6c8ee957e5413840b`.
[Root metadata](../../gradle/verification-metadata.xml) ·
[Standalone metadata](../../convention-plugins/gradle/verification-metadata.xml)

Read the strict replay graphs from [run 47066445412, attempt 1](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/47066445412)
at `2bcb566b15dd42fa0821310c84e29fb5e374e4f8`. The only dependency input
difference in Gradle, the convention build, Yarn and the two native Cargo locks
between that revision and the reviewed input is additive root verification
metadata. These graph receipts predate the current installed checksum policy.

| Host | Job | Artifact ID | Configuration records | Selected Maven versions |
|---|---:|---:|---:|---:|
| Linux x64 | 144115736414 | 15700741070 | 11,004 | 1,091 |
| Linux arm64 | 144119376670 | 15700891167 | 10,954 | 1,090 |
| macOS x64 | 144123198139 | 15701868088 | 11,006 | 1,091 |
| macOS arm64 | 144132600265 | 15703740207 | 11,006 | 1,091 |
| Windows x64 | 144139811321 | 15703546797 | 11,004 | 1,091 |

Included each replay's 33 owner/root receipts for composite and standalone
builds. The union contains 1,099 Maven versions, all represented in current
verification metadata. The metadata adds 366 versions without a corresponding
selection in those receipts. This group includes artifacts resolved outside
the captured configurations, plugin markers and historical trust entries.
The appendix marks these entries as metadata only when graph roles are
unavailable. Project-origin and module-origin roles use selected non-constraint
edges. Of the 1,099 selected Maven versions, 59 have only project-origin
edges, 1,005 have only module-origin edges, and 35 have both. Cargo roles
follow both lockfiles' local root edges, and Yarn direct roles use the
archived workspace manifests.

| Population | Distinct versions or commits | Advisory matches |
|---|---:|---:|
| Maven verification inventory | 1,465 | 12 |
| Both Cargo locks | 92 third-party + 2 local roots | 1 |
| JS/Wasm npm | 435 | 12 |
| Kotlin Karma Git fork | 1 | 0 at the exact Git commit |
| Python docs lock | 41 | 0 |

OSV batch lookups submitted each ecosystem, canonical package name and exact
version, including the canonical npm target of each Yarn alias. The Kotlin
Karma fork was queried by Git commit. All responses completed without
pagination. Twenty-nine advisory records supplied 29 distinct IDs. The links
below show the returned records. Database coverage varies by ecosystem, and
the point-in-time results do not establish affected-code reachability or the
absence of undisclosed defects.
[OSV batch API](https://google.github.io/osv.dev/api/#tag/api/operation/OSV_QueryBatch)

Maven license labels came from local POMs or exact-version POMs retrieved from
Maven Central or Google Maven, using parent POM declarations where available.
Those labels are declared metadata and can differ from the license for a
specific classified binary or embedded component. The Cargo license labels
come from the crate manifests, and Yarn labels come from the cache packages
whose tarballs were checked above. The Node 24.16.0 distribution includes
Node's MIT terms and separate bundled dependency terms. Yarn 1.22.22 supplies a
BSD-2-Clause notice. Maven component rows with remaining license gaps are
explicitly marked in the appendix.

The owner explicitly approved retaining `org.sonatype.oss:oss-parent:4` on
2026-12-03 with its residual exact-version licensing uncertainty. The immutable
parent POM comes from `sqlite4java:1.0.392` in Robolectric's Android host-test
graph. Central lists `1.0.392` as the latest sqlite4java release, and
Robolectric `4.18` still uses it. The owner decision clears retention for
implementation. The exact grant and the remaining BUILD-007 acceptance items
stay open. [Dependency advisory and license triage](dependency-advisory-triage-20261203.md)

| Component | Observed role | OSV records and CVE aliases |
|---|---|---|
| `com.google.guava:guava 33.4.0-jre` | Maven, transitive | [GHSA-xxph-c9ww-hj94](https://osv.dev/vulnerability/GHSA-xxph-c9ww-hj94) (CVE-2026-102554) |
| `com.google.guava:guava 33.4.8-jre` | Maven, transitive | [GHSA-xxph-c9ww-hj94](https://osv.dev/vulnerability/GHSA-xxph-c9ww-hj94) (CVE-2026-102554) |
| `io.opentelemetry:opentelemetry-api 1.41.0` | Maven, transitive | [GHSA-ccrj-gw8r-854m](https://osv.dev/vulnerability/GHSA-ccrj-gw8r-854m) (CVE-2026-118259)<br>[GHSA-rcgg-9c38-7xpx](https://osv.dev/vulnerability/GHSA-rcgg-9c38-7xpx) (CVE-2026-45292) |
| `org.apache.commons:commons-lang3 3.16.0` | Maven, transitive | [GHSA-j288-q9x7-2f5v](https://osv.dev/vulnerability/GHSA-j288-q9x7-2f5v) (CVE-2025-48924) |
| `org.apache.httpcomponents:httpclient 4.5.6` | Maven, transitive | [GHSA-7r82-7xv7-xcpj](https://osv.dev/vulnerability/GHSA-7r82-7xv7-xcpj) (CVE-2020-13956) |
| `org.bitbucket.b_c:jose4j 0.9.5` | Maven, transitive | [GHSA-3677-xxcr-wjqv](https://osv.dev/vulnerability/GHSA-3677-xxcr-wjqv) (CVE-2024-29371) |
| `org.bouncycastle:bcpkix-jdk18on 1.80.2` | Maven, transitive | [GHSA-wg6q-6289-32hp](https://osv.dev/vulnerability/GHSA-wg6q-6289-32hp) (CVE-2026-5588) |
| `org.bouncycastle:bcprov-jdk18on 1.80.2` | Maven, transitive | [GHSA-9pwp-9qqc-pr26](https://osv.dev/vulnerability/GHSA-9pwp-9qqc-pr26) (CVE-2026-8763)<br>[GHSA-qp49-qgx5-5m26](https://osv.dev/vulnerability/GHSA-qp49-qgx5-5m26) (CVE-2026-13506) |
| `org.bouncycastle:bcprov-jdk18on 1.81` | Maven, transitive | [GHSA-574f-3g2m-x479](https://osv.dev/vulnerability/GHSA-574f-3g2m-x479) (CVE-2025-14813)<br>[GHSA-9pwp-9qqc-pr26](https://osv.dev/vulnerability/GHSA-9pwp-9qqc-pr26) (CVE-2026-8763)<br>[GHSA-c3fc-8qff-9hwx](https://osv.dev/vulnerability/GHSA-c3fc-8qff-9hwx) (CVE-2026-0636)<br>[GHSA-p93r-85wp-75v3](https://osv.dev/vulnerability/GHSA-p93r-85wp-75v3) (CVE-2026-5598)<br>[GHSA-qp49-qgx5-5m26](https://osv.dev/vulnerability/GHSA-qp49-qgx5-5m26) (CVE-2026-13506) |
| `org.bouncycastle:bcprov-jdk18on 1.84` | Maven, transitive | [GHSA-9pwp-9qqc-pr26](https://osv.dev/vulnerability/GHSA-9pwp-9qqc-pr26) (CVE-2026-8763)<br>[GHSA-qp49-qgx5-5m26](https://osv.dev/vulnerability/GHSA-qp49-qgx5-5m26) (CVE-2026-13506) |
| `org.jdom:jdom2 2.0.6` | Maven, transitive | [GHSA-2363-cqg2-863c](https://osv.dev/vulnerability/GHSA-2363-cqg2-863c) (CVE-2021-33813) |
| `org.jetbrains.kotlin:kotlin-gradle-plugin 2.4.0` | Maven, transitive | [GHSA-r937-wjx7-w2jp](https://osv.dev/vulnerability/GHSA-r937-wjx7-w2jp) (CVE-2026-53914) |
| `rustix 1.1.5` | crates.io, transitive | [RUSTSEC-2026-0486](https://osv.dev/vulnerability/RUSTSEC-2026-0486) |
| `cross-spawn 7.0.6` | npm, transitive | [GHSA-ghv9-86vm-4v8m](https://osv.dev/vulnerability/GHSA-ghv9-86vm-4v8m) (CVE-2026-137199) |
| `diff 7.0.0` | npm, transitive | [GHSA-73rr-hh4g-fpgx](https://osv.dev/vulnerability/GHSA-73rr-hh4g-fpgx) (CVE-2026-24001) |
| `engine.io 6.6.11` | npm, transitive | [GHSA-v775-f652-7rv6](https://osv.dev/vulnerability/GHSA-v775-f652-7rv6) (CVE-2026-137200) |
| `follow-redirects 1.16.1` | npm, transitive | [GHSA-mrwp-f3q8-3g9p](https://osv.dev/vulnerability/GHSA-mrwp-f3q8-3g9p) (CVE-2026-116689) |
| `glob 10.5.0` | npm, transitive | [GHSA-3g3m-2fjr-6pw4](https://osv.dev/vulnerability/GHSA-3g3m-2fjr-6pw4) (CVE-2026-118773) |
| `http-proxy-middleware 4.2.1` | npm, transitive | [GHSA-hvp5-3mrg-q5hg](https://osv.dev/vulnerability/GHSA-hvp5-3mrg-q5hg) (CVE-2026-140102) |
| `minimatch 9.0.9` | npm, transitive | [GHSA-c859-jr93-m5j4](https://osv.dev/vulnerability/GHSA-c859-jr93-m5j4) (CVE-2026-140006)<br>[GHSA-g3hv-75wg-m249](https://osv.dev/vulnerability/GHSA-g3hv-75wg-m249) (CVE-2026-118764) |
| `serialize-javascript 6.0.2` | npm, transitive | [GHSA-5c6j-r48x-rmvq](https://osv.dev/vulnerability/GHSA-5c6j-r48x-rmvq)<br>[GHSA-m5mm-p8h7-m29v](https://osv.dev/vulnerability/GHSA-m5mm-p8h7-m29v) (CVE-2026-115754, CVE-2026-115897)<br>[GHSA-qj8w-gfj5-8c6v](https://osv.dev/vulnerability/GHSA-qj8w-gfj5-8c6v) (CVE-2026-34043) |
| `terser 5.51.2` | npm, transitive | [GHSA-6jpm-p5cq-9q44](https://osv.dev/vulnerability/GHSA-6jpm-p5cq-9q44) (CVE-2026-140012) |
| `ws 8.20.1` | npm, manifest | [GHSA-37g9-w4hg-h9qr](https://osv.dev/vulnerability/GHSA-37g9-w4hg-h9qr) (CVE-2026-140009)<br>[GHSA-96hv-2xvq-fx4p](https://osv.dev/vulnerability/GHSA-96hv-2xvq-fx4p) (CVE-2026-48779) |
| `ws 8.21.3` | npm, transitive | [GHSA-37g9-w4hg-h9qr](https://osv.dev/vulnerability/GHSA-37g9-w4hg-h9qr) (CVE-2026-140009) |
| `ws 8.22.0` | npm, transitive | [GHSA-37g9-w4hg-h9qr](https://osv.dev/vulnerability/GHSA-37g9-w4hg-h9qr) (CVE-2026-140009) |

### Owner sign-off checklist

The owner’s **2026-12-04 approval** clears the decision gate for all six areas.
Checked items below record approved dispositions; see the [sign-off and remaining
technical boundaries](dependency-sbom-and-signoff-20261204.md), not the historical
unchecked checklist, for current status. Approval does not certify an unexecuted
final replay, a release-consumer SBOM, or ordinary KGP frozen-install enforcement.

- [x] Publisher provenance disposition approved; [exact provenance evidence and unsigned-fork limit](dependency-sbom-and-signoff-20261204.md#karma-provenance-and-empty-package-cache-checks).
- [x] Strict SHA-256 policy approved and source checks passed; [prior 5/5-host binding and final-replay requirement](dependency-sbom-and-signoff-20261204.md#prior-strict-five-host-evidence-and-final-replay-boundary).
- [x] Maven license dispositions approved, including the previously accepted `oss-parent:4` residual uncertainty; [six-area sign-off](dependency-sbom-and-signoff-20261204.md#six-approved-review-areas).
- [x] Reproducible SBOM disposition approved; [CycloneDX JSON](sbom-20261204.cdx.json) and [scope, hashes and validation](dependency-sbom-and-signoff-20261204.md#sbom-generation-and-validation).
- [x] Security advisory dispositions approved under delegated technical authority; rustix/URL patched and [current exact-version results and retained upstream tooling risks](dependency-sbom-and-signoff-20261204.md#exact-version-osv-results) recorded.
- [x] Workflow pin/read-only policy approved and rechecked; [154 source / 155 live-policy checks](dependency-sbom-and-signoff-20261204.md#verification-receipt).

<details>
<summary>Original 2026-12-03 checklist (historical, unchanged)</summary>

- [ ] Independently bind every accepted artifact hash to a trusted publisher signature, authenticated upstream digest or documented reproducible review. Require distinct review of the twelve additive Kotlin resource ZIPs and of downloaded SDK and tooling payloads.
- [ ] Review the nine unresolved Maven license declarations, the exact packaged licenses and notices, and obligations for bundled dependency contents. Approve the release SBOM against packaged consumers.
- [ ] For each advisory row, record the owning build/runtime configuration, shipped scope, affected execution path and upgrade or documented risk acceptance. Include `rustix 1.1.5` in the Picker lock and the npm test/build dependencies. Re-run the exact-version scan after remediation.
- [ ] Verify normal KGP JS and Wasm installs with empty caches and resolve the separate embedded Wasm tooling coverage. Establish independent provenance for the Karma commit archive and compare the fork against upstream advisory history.
- [ ] Re-run five-host strict verification against the final metadata and source revision. Bind the reports to host, run, attempt, job and artifact, and retain a generated SBOM with graph and variant relationships alongside the advisory dispositions.
- [ ] Verify the selected action commits and transitive execution inputs when changing Actions pins. Recheck repository token policy before release verification.

</details>

### Repository invariant checks

All commands below exited **0** on the reviewed baseline with the picker patch
applied. The migration and audit scripts require archived paths that were absent
from this sparse checkout. Their first attempts exited 1 on missing archive
paths. The recorded passes used temporary, byte-identical materialization of
the required tracked archive files, then restored the sparse checkout shape.

| Command | Result |
|---|---|
| `python3 scripts/migration/verify_migration.py` | 663 checks |
| `python3 scripts/audit/validate_audit.py` | 164 findings and 424 source locations |
| `python3 scripts/audit/source_inventory.py --check` | Baseline matched across 607 tracked files |
| `python3 scripts/development/validate_resolutions.py --check` | 164 of 164 mappings |
| `python3 scripts/development/verify_namespace.py` | 1,941 active source and config files, zero findings |

### Version-level inventory

Labels are direct/transitive roles in the captured graph or lock, declared
license text, and the queried version. Maven `selected` means a selection
was seen without a matching non-constraint edge. Maven `metadata` means
no selection appeared in the replay union. Yarn `manifest` identifies a
direct declaration in either archived workspace, and Cargo `local root`
identifies one of the two unpublished project crates. A single dependency
can be direct in one graph and transitive in another.

<details>
<summary>Maven version inventory</summary>

```text
Component | Version or commit | Observed role | Declared license
androidx.activity:activity | 1.13.0 | transitive | The Apache Software License, Version 2.0
androidx.activity:activity | 1.2.1 | transitive | The Apache Software License, Version 2.0
androidx.activity:activity | 1.7.0 | transitive | The Apache Software License, Version 2.0
androidx.activity:activity | 1.8.0 | transitive | The Apache Software License, Version 2.0
androidx.activity:activity | 1.8.2 | transitive | The Apache Software License, Version 2.0
androidx.activity:activity-compose | 1.13.0 | direct+transitive | The Apache Software License, Version 2.0
androidx.activity:activity-compose | 1.3.0 | metadata | The Apache Software License, Version 2.0
androidx.activity:activity-compose | 1.8.0 | transitive | The Apache Software License, Version 2.0
androidx.activity:activity-compose | 1.8.2 | transitive | The Apache Software License, Version 2.0
androidx.activity:activity-ktx | 1.13.0 | transitive | The Apache Software License, Version 2.0
androidx.activity:activity-ktx | 1.3.0 | metadata | The Apache Software License, Version 2.0
androidx.activity:activity-ktx | 1.7.0 | transitive | The Apache Software License, Version 2.0
androidx.activity:activity-ktx | 1.8.0 | transitive | The Apache Software License, Version 2.0
androidx.activity:activity-ktx | 1.8.2 | transitive | The Apache Software License, Version 2.0
androidx.annotation:annotation | 1.10.0 | transitive | The Apache Software License, Version 2.0
androidx.annotation:annotation | 1.7.0 | metadata | The Apache Software License, Version 2.0
androidx.annotation:annotation | 1.8.0 | metadata | The Apache Software License, Version 2.0
androidx.annotation:annotation | 1.8.1 | metadata | The Apache Software License, Version 2.0
androidx.annotation:annotation | 1.9.1 | transitive | The Apache Software License, Version 2.0
androidx.annotation:annotation-experimental | 1.0.0 | metadata | The Apache Software License, Version 2.0
androidx.annotation:annotation-experimental | 1.1.0 | metadata | The Apache Software License, Version 2.0
androidx.annotation:annotation-experimental | 1.4.0 | transitive | The Apache Software License, Version 2.0
androidx.annotation:annotation-experimental | 1.4.1 | transitive | The Apache Software License, Version 2.0
androidx.annotation:annotation-iosarm64 | 1.9.1 | transitive | The Apache Software License, Version 2.0
androidx.annotation:annotation-iossimulatorarm64 | 1.9.1 | transitive | The Apache Software License, Version 2.0
androidx.annotation:annotation-js | 1.9.1 | transitive | The Apache Software License, Version 2.0
androidx.annotation:annotation-jvm | 1.10.0 | transitive | The Apache Software License, Version 2.0
androidx.annotation:annotation-jvm | 1.7.0 | metadata | The Apache Software License, Version 2.0
androidx.annotation:annotation-jvm | 1.8.1 | metadata | The Apache Software License, Version 2.0
androidx.annotation:annotation-jvm | 1.9.1 | transitive | The Apache Software License, Version 2.0
androidx.annotation:annotation-wasm-js | 1.9.1 | transitive | The Apache Software License, Version 2.0
androidx.appcompat:appcompat | 1.8.0 | direct | The Apache Software License, Version 2.0
androidx.appcompat:appcompat-resources | 1.7.1 | transitive | The Apache Software License, Version 2.0
androidx.appcompat:appcompat-resources | 1.8.0 | transitive | The Apache Software License, Version 2.0
androidx.arch.core:core-common | 2.1.0 | metadata | The Apache Software License, Version 2.0
androidx.arch.core:core-common | 2.2.0 | transitive | The Apache Software License, Version 2.0
androidx.arch.core:core-runtime | 2.1.0 | metadata | The Apache Software License, Version 2.0
androidx.arch.core:core-runtime | 2.2.0 | transitive | The Apache Software License, Version 2.0
androidx.autofill:autofill | 1.0.0 | transitive | The Apache Software License, Version 2.0
androidx.collection:collection | 1.0.0 | transitive | The Apache Software License, Version 2.0
androidx.collection:collection | 1.1.0 | metadata | The Apache Software License, Version 2.0
androidx.collection:collection | 1.4.2 | metadata | The Apache Software License, Version 2.0
androidx.collection:collection | 1.4.5 | metadata | The Apache Software License, Version 2.0
androidx.collection:collection | 1.5.0 | transitive | The Apache Software License, Version 2.0
androidx.collection:collection-iosarm64 | 1.5.0 | transitive | The Apache Software License, Version 2.0
androidx.collection:collection-iossimulatorarm64 | 1.5.0 | transitive | The Apache Software License, Version 2.0
androidx.collection:collection-js | 1.5.0 | transitive | The Apache Software License, Version 2.0
androidx.collection:collection-jvm | 1.4.2 | metadata | The Apache Software License, Version 2.0
androidx.collection:collection-jvm | 1.5.0 | transitive | The Apache Software License, Version 2.0
androidx.collection:collection-ktx | 1.5.0 | transitive | The Apache Software License, Version 2.0
androidx.collection:collection-wasm-js | 1.5.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.animation:animation | 1.10.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.animation:animation | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.animation:animation | 1.7.2 | transitive | The Apache Software License, Version 2.0
androidx.compose.animation:animation-android | 1.10.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.animation:animation-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.animation:animation-android | 1.7.2 | metadata | The Apache Software License, Version 2.0
androidx.compose.animation:animation-core | 1.10.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.animation:animation-core | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.animation:animation-core | 1.12.0-alpha03 | metadata | The Apache Software License, Version 2.0
androidx.compose.animation:animation-core | 1.2.1 | metadata | The Apache Software License, Version 2.0
androidx.compose.animation:animation-core | 1.7.2 | transitive | The Apache Software License, Version 2.0
androidx.compose.animation:animation-core-android | 1.10.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.animation:animation-core-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.animation:animation-core-android | 1.12.0-alpha03 | metadata | The Apache Software License, Version 2.0
androidx.compose.animation:animation-core-android | 1.7.2 | metadata | The Apache Software License, Version 2.0
androidx.compose.foundation:foundation | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.foundation:foundation-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.foundation:foundation-layout | 1.10.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.foundation:foundation-layout | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.foundation:foundation-layout | 1.7.2 | transitive | The Apache Software License, Version 2.0
androidx.compose.foundation:foundation-layout-android | 1.10.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.foundation:foundation-layout-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.foundation:foundation-layout-android | 1.7.2 | metadata | The Apache Software License, Version 2.0
androidx.compose.material3:material3 | 1.3.1 | metadata | The Apache Software License, Version 2.0
androidx.compose.material3:material3 | 1.5.0-alpha22 | transitive | The Apache Software License, Version 2.0
androidx.compose.material3:material3-android | 1.3.1 | metadata | The Apache Software License, Version 2.0
androidx.compose.material3:material3-android | 1.5.0-alpha22 | transitive | The Apache Software License, Version 2.0
androidx.compose.material3:material3-desktop | 1.3.1 | metadata | The Apache Software License, Version 2.0
androidx.compose.material:material-icons-core | 1.7.6 | transitive | The Apache Software License, Version 2.0
androidx.compose.material:material-icons-core-android | 1.7.6 | transitive | The Apache Software License, Version 2.0
androidx.compose.material:material-icons-core-desktop | 1.7.6 | transitive | The Apache Software License, Version 2.0
androidx.compose.material:material-icons-extended | 1.7.6 | transitive | The Apache Software License, Version 2.0
androidx.compose.material:material-icons-extended-android | 1.7.6 | transitive | The Apache Software License, Version 2.0
androidx.compose.material:material-icons-extended-desktop | 1.7.6 | transitive | The Apache Software License, Version 2.0
androidx.compose.material:material-ripple | 1.12.0-alpha03 | metadata | The Apache Software License, Version 2.0
androidx.compose.material:material-ripple | 1.12.0-beta01 | transitive | The Apache Software License, Version 2.0
androidx.compose.material:material-ripple-android | 1.12.0-beta01 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime | 1.0.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime | 1.0.1 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime | 1.10.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime | 1.11.0-rc01 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime | 1.7.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime | 1.7.2 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime | 1.7.8 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime | 1.9.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime | 1.9.2 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-android | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-android | 1.7.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-android | 1.7.2 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-android | 1.9.2 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-annotation | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-annotation | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-annotation | 1.9.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-annotation-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-annotation-android | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-annotation-android | 1.9.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-annotation-iosarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-annotation-iosarm64 | 1.9.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-annotation-iossimulatorarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-annotation-iossimulatorarm64 | 1.9.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-annotation-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-annotation-jvm | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-annotation-jvm | 1.9.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-annotation-wasm-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-desktop | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-desktop | 1.7.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-iosarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-iossimulatorarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-retain | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-retain | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-retain-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-retain-android | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-retain-desktop | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-retain-iosarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-retain-iossimulatorarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-retain-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-retain-wasm-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-saveable | 1.0.1 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-saveable | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-saveable | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-saveable | 1.6.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-saveable | 1.7.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-saveable | 1.7.2 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-saveable | 1.9.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-saveable-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-saveable-android | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-saveable-android | 1.6.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-saveable-android | 1.7.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-saveable-android | 1.7.2 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-saveable-desktop | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-saveable-desktop | 1.7.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-saveable-iosarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-saveable-iossimulatorarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-saveable-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-saveable-wasm-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.runtime:runtime-wasm-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui | 1.0.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui | 1.10.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.ui:ui | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui | 1.7.2 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui | 1.7.8 | metadata | The Apache Software License, Version 2.0
androidx.compose.ui:ui | 1.9.2 | metadata | The Apache Software License, Version 2.0
androidx.compose.ui:ui-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-android | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-android | 1.7.2 | metadata | The Apache Software License, Version 2.0
androidx.compose.ui:ui-android | 1.9.2 | metadata | The Apache Software License, Version 2.0
androidx.compose.ui:ui-geometry | 1.0.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-geometry | 1.10.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.ui:ui-geometry | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-geometry | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-geometry | 1.7.2 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-geometry | 1.7.6 | metadata | The Apache Software License, Version 2.0
androidx.compose.ui:ui-geometry-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-geometry-android | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-geometry-android | 1.7.2 | metadata | The Apache Software License, Version 2.0
androidx.compose.ui:ui-graphics | 1.0.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-graphics | 1.10.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.ui:ui-graphics | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-graphics | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-graphics | 1.7.2 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-graphics | 1.7.6 | metadata | The Apache Software License, Version 2.0
androidx.compose.ui:ui-graphics-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-graphics-android | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-graphics-android | 1.7.2 | metadata | The Apache Software License, Version 2.0
androidx.compose.ui:ui-graphics-android | 1.7.6 | metadata | The Apache Software License, Version 2.0
androidx.compose.ui:ui-test | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-test-android | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-test-junit4 | 1.12.1 | direct | The Apache Software License, Version 2.0
androidx.compose.ui:ui-test-junit4-android | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-test-manifest | 1.12.1 | direct | The Apache Software License, Version 2.0
androidx.compose.ui:ui-text | 1.0.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-text | 1.10.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.ui:ui-text | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-text | 1.12.0-alpha03 | metadata | The Apache Software License, Version 2.0
androidx.compose.ui:ui-text | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-text | 1.7.2 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-text-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-text-android | 1.12.0-alpha03 | metadata | The Apache Software License, Version 2.0
androidx.compose.ui:ui-text-android | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-tooling | 1.12.1 | direct | The Apache Software License, Version 2.0
androidx.compose.ui:ui-tooling-android | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-tooling-data | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-tooling-data-android | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-tooling-preview | 1.12.1 | direct+transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-tooling-preview-android | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-unit | 1.0.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.ui:ui-unit | 1.0.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-unit | 1.10.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.ui:ui-unit | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-unit | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-unit | 1.7.2 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-unit | 1.7.6 | metadata | The Apache Software License, Version 2.0
androidx.compose.ui:ui-unit-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-unit-android | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-unit-android | 1.7.2 | metadata | The Apache Software License, Version 2.0
androidx.compose.ui:ui-util | 1.0.1 | metadata | The Apache Software License, Version 2.0
androidx.compose.ui:ui-util | 1.10.0 | metadata | The Apache Software License, Version 2.0
androidx.compose.ui:ui-util | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-util | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-util | 1.7.2 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-util-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-util-android | 1.12.1 | transitive | The Apache Software License, Version 2.0
androidx.compose.ui:ui-util-android | 1.7.2 | metadata | The Apache Software License, Version 2.0
androidx.concurrent:concurrent-futures | 1.0.0 | metadata | The Apache Software License, Version 2.0
androidx.concurrent:concurrent-futures | 1.1.0 | transitive | The Apache Software License, Version 2.0
androidx.concurrent:concurrent-futures | 1.2.0 | transitive | The Apache Software License, Version 2.0
androidx.concurrent:concurrent-futures-ktx | 1.2.0 | transitive | The Apache Software License, Version 2.0
androidx.core:core | 1.1.0 | transitive | The Apache Software License, Version 2.0
androidx.core:core | 1.13.0 | transitive | The Apache Software License, Version 2.0
androidx.core:core | 1.13.1 | metadata | The Apache Software License, Version 2.0
androidx.core:core | 1.16.0 | transitive | The Apache Software License, Version 2.0
androidx.core:core | 1.18.0 | transitive | The Apache Software License, Version 2.0
androidx.core:core | 1.19.1 | direct+transitive | The Apache Software License, Version 2.0
androidx.core:core | 1.7.0 | metadata | The Apache Software License, Version 2.0
androidx.core:core | 1.8.0 | metadata | The Apache Software License, Version 2.0
androidx.core:core | 1.9.0 | transitive | The Apache Software License, Version 2.0
androidx.core:core-ktx | 1.10.0 | metadata | The Apache Software License, Version 2.0
androidx.core:core-ktx | 1.12.0 | metadata | The Apache Software License, Version 2.0
androidx.core:core-ktx | 1.13.0 | metadata | The Apache Software License, Version 2.0
androidx.core:core-ktx | 1.13.1 | metadata | The Apache Software License, Version 2.0
androidx.core:core-ktx | 1.16.0 | transitive | The Apache Software License, Version 2.0
androidx.core:core-ktx | 1.18.0 | transitive | The Apache Software License, Version 2.0
androidx.core:core-ktx | 1.19.1 | transitive | The Apache Software License, Version 2.0
androidx.core:core-ktx | 1.2.0 | transitive | The Apache Software License, Version 2.0
androidx.core:core-ktx | 1.8.0 | metadata | The Apache Software License, Version 2.0
androidx.core:core-ktx | 1.9.0 | transitive | The Apache Software License, Version 2.0
androidx.core:core-viewtree | 1.0.0 | transitive | The Apache Software License, Version 2.0
androidx.cursoradapter:cursoradapter | 1.0.0 | transitive | The Apache Software License, Version 2.0
androidx.customview:customview | 1.0.0 | transitive | The Apache Software License, Version 2.0
androidx.customview:customview-poolingcontainer | 1.0.0 | transitive | The Apache Software License, Version 2.0
androidx.databinding:databinding-common | 9.4.0 | transitive | The Apache Software License, Version 2.0
androidx.databinding:databinding-compiler-common | 9.4.0 | transitive | The Apache Software License, Version 2.0
androidx.documentfile:documentfile | 1.1.0 | direct | The Apache Software License, Version 2.0
androidx.drawerlayout:drawerlayout | 1.0.0 | transitive | The Apache Software License, Version 2.0
androidx.emoji2:emoji2 | 1.3.0 | metadata | The Apache Software License, Version 2.0
androidx.emoji2:emoji2 | 1.4.0 | transitive | The Apache Software License, Version 2.0
androidx.emoji2:emoji2-views-helper | 1.2.0 | metadata | The Apache Software License, Version 2.0
androidx.emoji2:emoji2-views-helper | 1.3.0 | metadata | The Apache Software License, Version 2.0
androidx.emoji2:emoji2-views-helper | 1.4.0 | transitive | The Apache Software License, Version 2.0
androidx.exifinterface:exifinterface | 1.4.2 | direct+transitive | The Apache Software License, Version 2.0
androidx.fragment:fragment | 1.5.4 | transitive | The Apache Software License, Version 2.0
androidx.graphics:graphics-path | 1.0.1 | transitive | The Apache Software License, Version 2.0
androidx.graphics:graphics-shapes | 1.1.0 | transitive | The Apache Software License, Version 2.0
androidx.graphics:graphics-shapes-android | 1.1.0 | transitive | The Apache Software License, Version 2.0
androidx.graphics:graphics-shapes-desktop | 1.1.0 | transitive | The Apache Software License, Version 2.0
androidx.graphics:graphics-shapes-iosarm64 | 1.1.0 | transitive | The Apache Software License, Version 2.0
androidx.graphics:graphics-shapes-iossimulatorarm64 | 1.1.0 | transitive | The Apache Software License, Version 2.0
androidx.graphics:graphics-shapes-js | 1.1.0 | transitive | The Apache Software License, Version 2.0
androidx.graphics:graphics-shapes-wasm-js | 1.1.0 | transitive | The Apache Software License, Version 2.0
androidx.interpolator:interpolator | 1.0.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common | 2.10.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common | 2.2.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common | 2.3.1 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common | 2.5.1 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common | 2.6.1 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common | 2.6.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common | 2.8.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common | 2.9.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common | 2.9.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common-iosarm64 | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common-iossimulatorarm64 | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common-java8 | 2.10.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common-java8 | 2.3.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common-java8 | 2.6.1 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common-java8 | 2.6.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common-java8 | 2.9.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common-java8 | 2.9.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common-java8 | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common-js | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common-js | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common-jvm | 2.10.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common-jvm | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common-jvm | 2.9.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common-jvm | 2.9.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common-jvm | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common-wasm-js | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-common-wasm-js | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-extensions | 2.2.0 | direct | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata | 2.2.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata | 2.6.1 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata | 2.6.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata | 2.8.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata | 2.8.7 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata | 2.9.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata-core | 2.10.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata-core | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata-core | 2.3.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata-core | 2.5.1 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata-core | 2.6.1 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata-core | 2.6.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata-core | 2.8.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata-core | 2.8.7 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata-core | 2.9.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata-core | 2.9.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata-core | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata-core-ktx | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata-core-ktx | 2.8.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata-core-ktx | 2.8.7 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata-core-ktx | 2.9.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-livedata-core-ktx | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-process | 2.10.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-process | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-process | 2.2.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-process | 2.4.1 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-process | 2.6.1 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-process | 2.6.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-process | 2.8.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-process | 2.8.7 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-process | 2.9.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-process | 2.9.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-process | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime | 2.10.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime | 2.2.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime | 2.3.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime | 2.3.1 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime | 2.5.1 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime | 2.6.1 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime | 2.6.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime | 2.8.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime | 2.9.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime | 2.9.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-android | 2.10.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-android | 2.9.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-android | 2.9.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-android | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-compose | 2.10.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-compose | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-compose | 2.8.3 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-compose | 2.8.7 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-compose | 2.9.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-compose | 2.9.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-compose | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-compose-android | 2.10.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-compose-android | 2.8.3 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-compose-android | 2.8.7 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-compose-android | 2.9.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-compose-android | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-compose-desktop | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-compose-desktop | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-compose-iosarm64 | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-compose-iosarm64 | 2.9.4 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-compose-iossimulatorarm64 | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-compose-iossimulatorarm64 | 2.9.4 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-compose-js | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-compose-js | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-compose-wasm-js | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-compose-wasm-js | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-desktop | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-desktop | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-iosarm64 | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-iossimulatorarm64 | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-js | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-js | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-ktx | 2.10.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-ktx | 2.6.1 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-ktx | 2.8.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-ktx | 2.8.7 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-ktx | 2.9.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-ktx | 2.9.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-ktx | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-ktx-android | 2.10.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-ktx-android | 2.8.7 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-ktx-android | 2.9.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-ktx-android | 2.9.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-ktx-android | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-wasm-js | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-runtime-wasm-js | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-service | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-service | 2.2.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-service | 2.6.1 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-service | 2.6.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-service | 2.8.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-service | 2.8.7 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-service | 2.9.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-service | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel | 2.10.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel | 2.2.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel | 2.3.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel | 2.6.1 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel | 2.6.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel | 2.8.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel | 2.9.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel | 2.9.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-android | 2.10.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-android | 2.9.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-android | 2.9.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-android | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-compose | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-compose | 2.8.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-compose | 2.8.7 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-compose | 2.9.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-compose | 2.9.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-compose | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-compose-android | 2.8.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-compose-android | 2.9.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-compose-android | 2.9.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-compose-android | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-compose-desktop | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-compose-iosarm64 | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-compose-iossimulatorarm64 | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-compose-js | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-compose-wasm-js | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-desktop | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-desktop | 2.9.4 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-iosarm64 | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-iosarm64 | 2.9.4 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-iossimulatorarm64 | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-iossimulatorarm64 | 2.9.4 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-js | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-js | 2.9.4 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-ktx | 2.10.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-ktx | 2.6.1 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-ktx | 2.8.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-ktx | 2.8.7 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-ktx | 2.9.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-ktx | 2.9.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-ktx | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-savedstate | 2.10.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-savedstate | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-savedstate | 2.3.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-savedstate | 2.6.1 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-savedstate | 2.6.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-savedstate | 2.8.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-savedstate | 2.9.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-savedstate | 2.9.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-savedstate | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-savedstate-android | 2.10.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-savedstate-android | 2.9.0 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-savedstate-android | 2.9.2 | metadata | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-savedstate-android | 2.9.4 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-savedstate-desktop | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-savedstate-iosarm64 | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-savedstate-iossimulatorarm64 | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-savedstate-js | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-savedstate-wasm-js | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-wasm-js | 2.11.0 | transitive | The Apache Software License, Version 2.0
androidx.lifecycle:lifecycle-viewmodel-wasm-js | 2.9.4 | metadata | The Apache Software License, Version 2.0
androidx.loader:loader | 1.0.0 | transitive | The Apache Software License, Version 2.0
androidx.navigation:navigation-common | 2.9.7 | transitive | The Apache Software License, Version 2.0
androidx.navigation:navigation-common-android | 2.9.7 | transitive | The Apache Software License, Version 2.0
androidx.navigation:navigation-compose | 2.9.7 | direct | The Apache Software License, Version 2.0
androidx.navigation:navigation-compose-android | 2.9.7 | transitive | The Apache Software License, Version 2.0
androidx.navigation:navigation-runtime | 2.9.7 | transitive | The Apache Software License, Version 2.0
androidx.navigation:navigation-runtime-android | 2.9.7 | transitive | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent | 1.0.0 | transitive | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent | 1.0.1 | metadata | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent | 1.1.1 | transitive | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent-android | 1.0.0 | transitive | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent-android | 1.1.1 | transitive | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent-compose | 1.0.0 | transitive | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent-compose | 1.1.1 | transitive | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent-compose-android | 1.0.0 | transitive | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent-compose-android | 1.1.1 | transitive | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent-compose-desktop | 1.1.1 | transitive | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent-compose-iosarm64 | 1.1.1 | transitive | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent-compose-iossimulatorarm64 | 1.1.1 | transitive | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent-compose-js | 1.1.1 | transitive | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent-compose-wasm-js | 1.1.1 | transitive | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent-desktop | 1.0.1 | metadata | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent-desktop | 1.1.1 | transitive | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent-iosarm64 | 1.0.1 | metadata | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent-iosarm64 | 1.1.1 | transitive | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent-iossimulatorarm64 | 1.0.1 | metadata | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent-iossimulatorarm64 | 1.1.1 | transitive | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent-js | 1.0.1 | metadata | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent-js | 1.1.1 | transitive | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent-wasm-js | 1.0.1 | metadata | The Apache Software License, Version 2.0
androidx.navigationevent:navigationevent-wasm-js | 1.1.1 | transitive | The Apache Software License, Version 2.0
androidx.profileinstaller:profileinstaller | 1.3.0 | metadata | The Apache Software License, Version 2.0
androidx.profileinstaller:profileinstaller | 1.3.1 | metadata | The Apache Software License, Version 2.0
androidx.profileinstaller:profileinstaller | 1.4.0 | transitive | The Apache Software License, Version 2.0
androidx.profileinstaller:profileinstaller | 1.4.1 | transitive | The Apache Software License, Version 2.0
androidx.resourceinspection:resourceinspection-annotation | 1.0.1 | transitive | The Apache Software License, Version 2.0
androidx.savedstate:savedstate | 1.1.0 | metadata | The Apache Software License, Version 2.0
androidx.savedstate:savedstate | 1.2.1 | metadata | The Apache Software License, Version 2.0
androidx.savedstate:savedstate | 1.3.0 | metadata | The Apache Software License, Version 2.0
androidx.savedstate:savedstate | 1.3.1 | metadata | The Apache Software License, Version 2.0
androidx.savedstate:savedstate | 1.3.3 | metadata | The Apache Software License, Version 2.0
androidx.savedstate:savedstate | 1.4.0 | transitive | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-android | 1.3.0 | metadata | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-android | 1.3.1 | metadata | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-android | 1.4.0 | transitive | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-compose | 1.3.0 | metadata | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-compose | 1.3.1 | metadata | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-compose | 1.4.0 | transitive | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-compose-android | 1.3.0 | metadata | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-compose-android | 1.4.0 | transitive | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-compose-desktop | 1.4.0 | transitive | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-compose-iosarm64 | 1.4.0 | transitive | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-compose-iossimulatorarm64 | 1.4.0 | transitive | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-compose-js | 1.4.0 | transitive | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-compose-wasm-js | 1.4.0 | transitive | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-desktop | 1.3.3 | metadata | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-desktop | 1.4.0 | transitive | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-iosarm64 | 1.3.3 | metadata | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-iosarm64 | 1.4.0 | transitive | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-iossimulatorarm64 | 1.3.3 | metadata | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-iossimulatorarm64 | 1.4.0 | transitive | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-js | 1.4.0 | transitive | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-ktx | 1.2.1 | metadata | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-ktx | 1.3.0 | metadata | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-ktx | 1.3.1 | metadata | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-ktx | 1.4.0 | transitive | The Apache Software License, Version 2.0
androidx.savedstate:savedstate-wasm-js | 1.4.0 | transitive | The Apache Software License, Version 2.0
androidx.startup:startup-runtime | 1.0.0 | metadata | The Apache Software License, Version 2.0
androidx.startup:startup-runtime | 1.1.1 | transitive | The Apache Software License, Version 2.0
androidx.startup:startup-runtime | 1.2.0 | transitive | The Apache Software License, Version 2.0
androidx.test.espresso:espresso-core | 3.5.0 | transitive | The Apache Software License, Version 2.0
androidx.test.espresso:espresso-idling-resource | 3.5.0 | transitive | The Apache Software License, Version 2.0
androidx.test.espresso:espresso-idling-resource | 3.7.0 | transitive | The Apache Software License, Version 2.0
androidx.test.ext:junit | 1.1.5 | transitive | The Apache Software License, Version 2.0
androidx.test.ext:junit | 1.3.0 | direct+transitive | The Apache Software License, Version 2.0
androidx.test.services:storage | 1.4.2 | transitive | The Apache Software License, Version 2.0
androidx.test.services:storage | 1.6.0 | transitive | The Apache Software License, Version 2.0
androidx.test:annotation | 1.0.1 | transitive | The Apache Software License, Version 2.0
androidx.test:core | 1.5.0 | transitive | The Apache Software License, Version 2.0
androidx.test:core | 1.7.0 | direct+transitive | The Apache Software License, Version 2.0
androidx.test:monitor | 1.8.0 | transitive | The Apache Software License, Version 2.0
androidx.test:runner | 1.5.0 | transitive | The Apache Software License, Version 2.0
androidx.test:runner | 1.7.0 | direct+transitive | The Apache Software License, Version 2.0
androidx.tracing:tracing | 1.0.0 | metadata | The Apache Software License, Version 2.0
androidx.tracing:tracing | 1.1.0 | transitive | The Apache Software License, Version 2.0
androidx.tracing:tracing | 1.2.0 | transitive | The Apache Software License, Version 2.0
androidx.vectordrawable:vectordrawable | 1.1.0 | transitive | The Apache Software License, Version 2.0
androidx.vectordrawable:vectordrawable-animated | 1.1.0 | transitive | The Apache Software License, Version 2.0
androidx.versionedparcelable:versionedparcelable | 1.1.0 | transitive | The Apache Software License, Version 2.0
androidx.versionedparcelable:versionedparcelable | 1.1.1 | transitive | The Apache Software License, Version 2.0
androidx.viewpager:viewpager | 1.0.0 | transitive | The Apache Software License, Version 2.0
androidx.window:window | 1.5.0 | transitive | The Apache Software License, Version 2.0
androidx.window:window-core | 1.5.0 | transitive | The Apache Software License, Version 2.0
androidx.window:window-core-android | 1.5.0 | transitive | The Apache Software License, Version 2.0
com.almworks.sqlite4java:sqlite4java | 1.0.392 | transitive | The Apache Software License, Version 2.0
com.android.application:com.android.application.gradle.plugin | 9.4.0 | direct | The Apache Software License, Version 2.0
com.android.databinding:baseLibrary | 9.4.0 | transitive | The Apache Software License, Version 2.0
com.android.kotlin.multiplatform.library:com.android.kotlin.multiplatform.library.gradle.plugin | 9.4.0 | direct | The Apache Software License, Version 2.0
com.android.tools.analytics-library:crash | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.analytics-library:protos | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.analytics-library:shared | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.analytics-library:tracker | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.androidtest:android-test-engine | 1.0.1 | transitive | The Apache Software License, Version 2.0
com.android.tools.androidtest:android-test-engine-result-listener | 1.0.1 | transitive | The Apache Software License, Version 2.0
com.android.tools.androidtest:test-result-event-proto | 1.0.1 | transitive | The Apache Software License, Version 2.0
com.android.tools.androidtest:test-result-proto | 1.0.1 | transitive | The Apache Software License, Version 2.0
com.android.tools.build.jetifier:jetifier-core | 1.0.0-beta10 | transitive | The Apache Software License, Version 2.0
com.android.tools.build.jetifier:jetifier-processor | 1.0.0-beta10 | transitive | The Apache Software License, Version 2.0
com.android.tools.build:aapt2-proto | 9.4.0-15978811 | transitive | The Apache Software License, Version 2.0
com.android.tools.build:aaptcompiler | 9.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.build:apksig | 9.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.build:apkzlib | 9.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.build:builder | 9.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.build:builder-model | 9.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.build:builder-test-api | 9.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.build:bundletool | 1.18.3 | transitive | The Apache Software License, Version 2.0
com.android.tools.build:gradle | 9.4.0 | direct+transitive | The Apache Software License, Version 2.0
com.android.tools.build:gradle-api | 9.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.build:gradle-common-api | 9.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.build:gradle-settings-api | 9.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.build:manifest-merger | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.ddms:ddmlib | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.external.com-intellij:intellij-core | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.external.com-intellij:kotlin-compiler | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.external.org-jetbrains:uast | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.layoutlib:layoutlib-api | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.lint:lint | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.lint:lint-api | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.lint:lint-checks | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.lint:lint-gradle | 32.4.0 | direct | The Apache Software License, Version 2.0
com.android.tools.lint:lint-model | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.lint:lint-typedef-remover | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools.utp:gradle-work-action | 32.4.0 | direct | The Apache Software License, Version 2.0
com.android.tools.utp:gradle-work-action-api | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools:annotations | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools:common | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools:dvlib | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools:play-sdk-proto | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools:repository | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools:sdk-common | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android.tools:sdklib | 32.4.0 | transitive | The Apache Software License, Version 2.0
com.android:signflinger | 9.4.0 | transitive | The Apache Software License, Version 2.0
com.android:zipflinger | 9.4.0 | transitive | The Apache Software License, Version 2.0
com.github.ben-manes.caffeine:caffeine | 2.9.3 | transitive | Apache License, Version 2.0
com.google.accompanist:accompanist-drawablepainter | 0.37.3 | transitive | The Apache Software License, Version 2.0
com.google.android.gms:play-services-base | 18.9.0 | transitive | unresolved
com.google.android.gms:play-services-basement | 18.9.0 | transitive | unresolved
com.google.android.gms:play-services-location | 21.4.0 | direct | unresolved
com.google.android.gms:play-services-tasks | 18.4.0 | transitive | unresolved
com.google.auto.value:auto-value-annotations | 1.11.0 | transitive | Apache 2.0
com.google.auto.value:auto-value-annotations | 1.6.2 | transitive | Apache 2.0
com.google.auto.value:auto-value-parent | 1.11.0 | metadata | Apache 2.0
com.google.auto.value:auto-value-parent | 1.6.2 | metadata | Apache 2.0
com.google.auto:auto-parent | 6 | metadata | Apache 2.0
com.google.code.findbugs:jsr305 | 2.0.2 | transitive | The Apache Software License, Version 2.0
com.google.code.findbugs:jsr305 | 3.0.2 | transitive | The Apache Software License, Version 2.0
com.google.code.gson:gson | 2.11.0 | transitive | Apache-2.0
com.google.code.gson:gson-parent | 2.11.0 | metadata | Apache-2.0
com.google.crypto.tink:tink | 1.7.0 | transitive | Apache License, Version 2.0
com.google.dagger:dagger | 2.28.3 | transitive | Apache 2.0
com.google.errorprone:error_prone_annotation | 2.41.0 | transitive | Apache 2.0
com.google.errorprone:error_prone_annotations | 2.18.0 | metadata | Apache 2.0
com.google.errorprone:error_prone_annotations | 2.27.0 | transitive | Apache 2.0
com.google.errorprone:error_prone_annotations | 2.28.0 | transitive | Apache 2.0
com.google.errorprone:error_prone_annotations | 2.3.1 | metadata | Apache 2.0
com.google.errorprone:error_prone_annotations | 2.36.0 | transitive | Apache 2.0
com.google.errorprone:error_prone_parent | 2.18.0 | metadata | Apache 2.0
com.google.errorprone:error_prone_parent | 2.27.0 | metadata | Apache 2.0
com.google.errorprone:error_prone_parent | 2.28.0 | metadata | Apache 2.0
com.google.errorprone:error_prone_parent | 2.3.1 | metadata | Apache 2.0
com.google.errorprone:error_prone_parent | 2.36.0 | metadata | Apache 2.0
com.google.errorprone:error_prone_parent | 2.41.0 | metadata | Apache 2.0
com.google.flatbuffers:flatbuffers-java | 1.12.0 | transitive | Apache License V2.0
com.google.guava:failureaccess | 1.0.2 | transitive | The Apache Software License, Version 2.0
com.google.guava:failureaccess | 1.0.3 | transitive | Apache License, Version 2.0
com.google.guava:guava | 33.4.0-jre | transitive | Apache License, Version 2.0
com.google.guava:guava | 33.4.8-jre | transitive | Apache License, Version 2.0
com.google.guava:guava-parent | 26.0-android | metadata | The Apache Software License, Version 2.0
com.google.guava:guava-parent | 33.4.0-android | metadata | Apache License, Version 2.0
com.google.guava:guava-parent | 33.4.0-jre | metadata | Apache License, Version 2.0
com.google.guava:guava-parent | 33.4.8-jre | metadata | Apache License, Version 2.0
com.google.guava:listenablefuture | 1.0 | transitive | The Apache Software License, Version 2.0
com.google.guava:listenablefuture | 9999.0-empty-to-avoid-conflict-with-guava | transitive | The Apache Software License, Version 2.0
com.google.j2objc:j2objc-annotations | 2.8 | metadata | Apache License, Version 2.0
com.google.j2objc:j2objc-annotations | 3.0.0 | transitive | Apache License, Version 2.0
com.google.jimfs:jimfs | 1.1 | transitive | The Apache Software License, Version 2.0
com.google.jimfs:jimfs-parent | 1.1 | metadata | The Apache Software License, Version 2.0
com.google.protobuf:protobuf-bom | 3.25.5 | metadata | BSD-3-Clause
com.google.protobuf:protobuf-java | 3.25.5 | transitive | BSD-3-Clause
com.google.protobuf:protobuf-java-util | 3.25.5 | transitive | BSD-3-Clause
com.google.protobuf:protobuf-parent | 3.25.5 | metadata | BSD-3-Clause
com.google.testparameterinjector:test-parameter-injector | 1.18 | transitive | The Apache Software License, Version 2.0
com.google.testparameterinjector:test-parameter-injector-parent | 1.18 | metadata | The Apache Software License, Version 2.0
com.googlecode.juniversalchardet:juniversalchardet | 1.0.3 | transitive | Mozilla Public License 1.1 (MPL 1.1)
com.ibm.icu:icu4j | 77.1 | transitive | Unicode-3.0
com.squareup.moshi:moshi | 1.15.2 | transitive | The Apache Software License, Version 2.0
com.squareup.moshi:moshi-kotlin | 1.15.2 | transitive | The Apache Software License, Version 2.0
com.squareup.okhttp3:okhttp | 5.1.0 | transitive | The Apache Software License, Version 2.0
com.squareup.okhttp3:okhttp | 5.3.2 | transitive | The Apache Software License, Version 2.0
com.squareup.okhttp3:okhttp-android | 5.3.2 | transitive | The Apache Software License, Version 2.0
com.squareup.okhttp3:okhttp-jvm | 5.1.0 | transitive | The Apache Software License, Version 2.0
com.squareup.okhttp3:okhttp-jvm | 5.3.2 | transitive | The Apache Software License, Version 2.0
com.squareup.okio:okio | 3.10.2 | metadata | The Apache Software License, Version 2.0
com.squareup.okio:okio | 3.15.0 | transitive | The Apache Software License, Version 2.0
com.squareup.okio:okio | 3.17.0 | metadata | The Apache Software License, Version 2.0
com.squareup.okio:okio | 3.18.1 | transitive | The Apache Software License, Version 2.0
com.squareup.okio:okio | 3.7.0 | metadata | The Apache Software License, Version 2.0
com.squareup.okio:okio-iosarm64 | 3.10.2 | metadata | The Apache Software License, Version 2.0
com.squareup.okio:okio-iosarm64 | 3.18.1 | transitive | The Apache Software License, Version 2.0
com.squareup.okio:okio-iossimulatorarm64 | 3.10.2 | metadata | The Apache Software License, Version 2.0
com.squareup.okio:okio-iossimulatorarm64 | 3.18.1 | transitive | The Apache Software License, Version 2.0
com.squareup.okio:okio-js | 3.10.2 | metadata | The Apache Software License, Version 2.0
com.squareup.okio:okio-js | 3.18.1 | transitive | The Apache Software License, Version 2.0
com.squareup.okio:okio-jvm | 3.10.2 | metadata | The Apache Software License, Version 2.0
com.squareup.okio:okio-jvm | 3.15.0 | transitive | The Apache Software License, Version 2.0
com.squareup.okio:okio-jvm | 3.17.0 | metadata | The Apache Software License, Version 2.0
com.squareup.okio:okio-jvm | 3.18.1 | transitive | The Apache Software License, Version 2.0
com.squareup.okio:okio-wasm-js | 3.10.2 | metadata | The Apache Software License, Version 2.0
com.squareup.okio:okio-wasm-js | 3.18.1 | transitive | The Apache Software License, Version 2.0
com.squareup.retrofit2:converter-moshi | 3.0.0 | transitive | The Apache Software License, Version 2.0
com.squareup.retrofit2:converter-scalars | 3.0.0 | transitive | The Apache Software License, Version 2.0
com.squareup.retrofit2:retrofit | 3.0.0 | transitive | The Apache Software License, Version 2.0
com.squareup:javapoet | 1.13.0 | transitive | Apache 2.0
com.squareup:javawriter | 2.1.1 | transitive | Apache 2.0
com.squareup:javawriter | 2.5.0 | transitive | Apache 2.0
com.sun.activation:all | 1.2.1 | metadata | EDL 1.0
com.sun.istack:istack-commons | 3.0.8 | metadata | Eclipse Distribution License - v 1.0
com.sun.istack:istack-commons-runtime | 3.0.8 | transitive | Eclipse Distribution License - v 1.0
com.sun.xml.bind.mvn:jaxb-parent | 2.3.2 | metadata | Eclipse Distribution License - v 1.0
com.sun.xml.bind.mvn:jaxb-runtime-parent | 2.3.2 | metadata | Eclipse Distribution License - v 1.0
com.sun.xml.bind.mvn:jaxb-txw-parent | 2.3.2 | metadata | Eclipse Distribution License - v 1.0
com.sun.xml.bind:jaxb-bom-ext | 2.3.2 | metadata | Eclipse Public License v. 2.0 / GNU General Public License, version 2 with the GNU Classpath Exception
com.sun.xml.fastinfoset:FastInfoset | 1.2.16 | transitive | Apache License, Version 2.0 / Eclipse Distribution License - v 1.0
com.sun.xml.fastinfoset:fastinfoset-project | 1.2.16 | metadata | Apache License, Version 2.0 / Eclipse Distribution License - v 1.0
com.typesafe:config | 1.4.5 | transitive | Apache-2.0
com.vanniktech.maven.publish:com.vanniktech.maven.publish.gradle.plugin | 0.37.0 | direct | Apache-2.0
com.vanniktech:central-portal | 0.37.0 | transitive | Apache-2.0
com.vanniktech:gradle-maven-publish-plugin | 0.37.0 | transitive | Apache-2.0
com.yarnpkg:yarn | 1.22.22 | metadata | BSD-2-Clause (distribution LICENSE)
commons-codec:commons-codec | 1.17.1 | transitive | Apache-2.0
commons-io:commons-io | 2.16.1 | transitive | Apache-2.0
commons-logging:commons-logging | 1.2 | transitive | The Apache Software License, Version 2.0
io.coil-kt.coil3:coil | 3.6.2 | direct+transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-android | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-compose | 3.6.2 | direct | The Apache License, Version 2.0
io.coil-kt.coil3:coil-compose-android | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-compose-core | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-compose-core-android | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-compose-core-iosarm64 | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-compose-core-iossimulatorarm64 | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-compose-core-js | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-compose-core-jvm | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-compose-core-wasm-js | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-compose-iosarm64 | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-compose-iossimulatorarm64 | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-compose-js | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-compose-jvm | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-compose-wasm-js | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-core | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-core-android | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-core-iosarm64 | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-core-iossimulatorarm64 | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-core-js | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-core-jvm | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-core-wasm-js | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-iosarm64 | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-iossimulatorarm64 | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-js | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-jvm | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-network-core | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-network-core-android | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-network-core-iosarm64 | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-network-core-iossimulatorarm64 | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-network-core-js | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-network-core-jvm | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-network-core-wasm-js | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-network-ktor3 | 3.6.2 | direct | The Apache License, Version 2.0
io.coil-kt.coil3:coil-network-ktor3-android | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-network-ktor3-iosarm64 | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-network-ktor3-iossimulatorarm64 | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-network-ktor3-js | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-network-ktor3-jvm | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-network-ktor3-wasm-js | 3.6.2 | transitive | The Apache License, Version 2.0
io.coil-kt.coil3:coil-wasm-js | 3.6.2 | transitive | The Apache License, Version 2.0
io.github.kyant0:backdrop | 2.0.1 | direct | The Apache License, Version 2.0
io.github.kyant0:backdrop-iosarm64 | 2.0.1 | transitive | The Apache License, Version 2.0
io.github.kyant0:backdrop-iossimulatorarm64 | 2.0.1 | transitive | The Apache License, Version 2.0
io.github.kyant0:shapes | 1.2.1 | direct+transitive | The Apache License, Version 2.0
io.github.kyant0:shapes-iosarm64 | 1.2.1 | transitive | The Apache License, Version 2.0
io.github.kyant0:shapes-iossimulatorarm64 | 1.2.1 | transitive | The Apache License, Version 2.0
io.github.oshai:kotlin-logging | 8.0.03 | transitive | The Apache Software License, Version 2.0
io.github.oshai:kotlin-logging-jvm | 8.0.03 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-client-core | 3.5.2 | direct+transitive | The Apache Software License, Version 2.0
io.ktor:ktor-client-core-iosarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-client-core-iossimulatorarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-client-core-js | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-client-core-jvm | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-client-core-wasm-js | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-client-darwin | 3.5.2 | direct | The Apache Software License, Version 2.0
io.ktor:ktor-client-darwin-iosarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-client-darwin-iossimulatorarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-client-js | 3.5.2 | direct | The Apache Software License, Version 2.0
io.ktor:ktor-client-js-js | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-client-js-wasm-js | 3.5.2 | direct | The Apache Software License, Version 2.0
io.ktor:ktor-client-okhttp | 3.5.2 | direct | The Apache Software License, Version 2.0
io.ktor:ktor-client-okhttp-jvm | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-events | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-events | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-events-iosarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-events-iossimulatorarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-events-js | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-events-jvm | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-events-jvm | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-events-wasm-js | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-http | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-http | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-http-cio | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-http-cio | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-http-cio-iosarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-http-cio-iossimulatorarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-http-cio-js | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-http-cio-jvm | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-http-cio-jvm | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-http-cio-wasm-js | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-http-iosarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-http-iossimulatorarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-http-js | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-http-jvm | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-http-jvm | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-http-wasm-js | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-io | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-io | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-io-iosarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-io-iossimulatorarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-io-js | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-io-jvm | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-io-jvm | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-io-wasm-js | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-network | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-network | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-network-iosarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-network-iossimulatorarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-network-jvm | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-network-jvm | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-network-tls | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-network-tls-iosarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-network-tls-iossimulatorarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-serialization | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-serialization | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-serialization-iosarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-serialization-iossimulatorarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-serialization-js | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-serialization-jvm | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-serialization-jvm | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-serialization-kotlinx | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-serialization-kotlinx-json | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-serialization-kotlinx-json-jvm | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-serialization-kotlinx-jvm | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-serialization-wasm-js | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-server-content-negotiation | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-server-content-negotiation-jvm | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-server-core | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-server-core-jvm | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-server-sse | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-server-sse-jvm | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-server-websockets | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-server-websockets-jvm | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-sse | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-sse | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-sse-iosarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-sse-iossimulatorarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-sse-js | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-sse-jvm | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-sse-jvm | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-sse-wasm-js | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-utils | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-utils | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-utils-iosarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-utils-iossimulatorarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-utils-js | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-utils-jvm | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-utils-jvm | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-utils-wasm-js | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-websocket-serialization | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-websocket-serialization | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-websocket-serialization-iosarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-websocket-serialization-iossimulatorarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-websocket-serialization-js | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-websocket-serialization-jvm | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-websocket-serialization-jvm | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-websocket-serialization-wasm-js | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-websockets | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-websockets | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-websockets-iosarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-websockets-iossimulatorarm64 | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-websockets-js | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-websockets-jvm | 3.4.3 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-websockets-jvm | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.ktor:ktor-websockets-wasm-js | 3.5.2 | transitive | The Apache Software License, Version 2.0
io.modelcontextprotocol:kotlin-sdk-core | 0.13.0 | transitive | MIT License
io.modelcontextprotocol:kotlin-sdk-core-jvm | 0.13.0 | transitive | MIT License
io.modelcontextprotocol:kotlin-sdk-server | 0.13.0 | transitive | MIT License
io.modelcontextprotocol:kotlin-sdk-server-jvm | 0.13.0 | transitive | MIT License
io.opentelemetry:opentelemetry-api | 1.41.0 | transitive | The Apache License, Version 2.0
io.opentelemetry:opentelemetry-context | 1.41.0 | transitive | The Apache License, Version 2.0
jakarta.activation:jakarta.activation-api | 1.2.1 | transitive | EDL 1.0
jakarta.xml.bind:jakarta.xml.bind-api | 2.3.2 | transitive | Eclipse Distribution License - v 1.0
jakarta.xml.bind:jakarta.xml.bind-api-parent | 2.3.2 | metadata | Eclipse Distribution License - v 1.0
javax.annotation:javax.annotation-api | 1.3.2 | transitive | CDDL + GPLv2 with classpath exception
javax.inject:javax.inject | 1 | transitive | The Apache Software License, Version 2.0
junit:junit | 4.13.2 | direct+transitive | Eclipse Public License 1.0
net.java.dev.jna:jna | 5.6.0 | transitive | Apache License v2.0 / LGPL, version 2.1
net.java.dev.jna:jna-platform | 5.6.0 | transitive | Apache License v2.0 / LGPL, version 2.1
net.java:jvnet-parent | 3 | metadata | unresolved
net.sf.jopt-simple:jopt-simple | 4.9 | transitive | The MIT License
net.sf.kxml:kxml2 | 2.3.0 | transitive | BSD style / Public Domain
org.apache.commons:commons-compress | 1.27.1 | transitive | Apache-2.0
org.apache.commons:commons-lang3 | 3.16.0 | transitive | Apache-2.0
org.apache.commons:commons-parent | 34 | metadata | The Apache Software License, Version 2.0
org.apache.commons:commons-parent | 69 | metadata | Apache-2.0
org.apache.commons:commons-parent | 71 | metadata | Apache-2.0
org.apache.commons:commons-parent | 72 | metadata | Apache-2.0
org.apache.groovy:groovy | 4.0.29 | transitive | The Apache Software License, Version 2.0
org.apache.groovy:groovy-bom | 4.0.29 | transitive | The Apache Software License, Version 2.0
org.apache.httpcomponents:httpclient | 4.5.14 | transitive | Apache License, Version 2.0
org.apache.httpcomponents:httpclient | 4.5.6 | transitive | Apache License, Version 2.0
org.apache.httpcomponents:httpcomponents-client | 4.5.14 | metadata | Apache License, Version 2.0
org.apache.httpcomponents:httpcomponents-client | 4.5.6 | metadata | Apache License, Version 2.0
org.apache.httpcomponents:httpcomponents-core | 4.4.16 | metadata | Apache License, Version 2.0
org.apache.httpcomponents:httpcomponents-parent | 10 | metadata | Apache License, Version 2.0
org.apache.httpcomponents:httpcomponents-parent | 11 | metadata | Apache License, Version 2.0
org.apache.httpcomponents:httpcore | 4.4.16 | transitive | Apache License, Version 2.0
org.apache.httpcomponents:httpmime | 4.5.6 | transitive | Apache License, Version 2.0
org.apache:apache | 13 | metadata | The Apache Software License, Version 2.0
org.apache:apache | 18 | metadata | Apache License, Version 2.0
org.apache:apache | 21 | metadata | Apache License, Version 2.0
org.apache:apache | 31 | metadata | Apache-2.0
org.apache:apache | 32 | metadata | Apache-2.0
org.apache:apache | 33 | metadata | Apache-2.0
org.bitbucket.b_c:jose4j | 0.9.5 | transitive | The Apache Software License, Version 2.0
org.bouncycastle:bcpg-jdk18on | 1.84 | direct | Apache Software License, Version 2.0 / Bouncy Castle Licence
org.bouncycastle:bcpkix-jdk18on | 1.80.2 | transitive | Bouncy Castle Licence
org.bouncycastle:bcpkix-jdk18on | 1.84 | direct | Bouncy Castle Licence
org.bouncycastle:bcprov-jdk18on | 1.80.2 | transitive | Bouncy Castle Licence
org.bouncycastle:bcprov-jdk18on | 1.81 | transitive | Bouncy Castle Licence
org.bouncycastle:bcprov-jdk18on | 1.84 | transitive | Bouncy Castle Licence
org.bouncycastle:bcutil-jdk18on | 1.80.2 | transitive | Bouncy Castle Licence
org.bouncycastle:bcutil-jdk18on | 1.84 | transitive | Bouncy Castle Licence
org.checkerframework:checker-qual | 2.5.8 | metadata | The MIT License
org.checkerframework:checker-qual | 3.43.0 | transitive | The MIT License
org.conscrypt:conscrypt-openjdk-uber | 2.5.2 | transitive | Apache 2
org.eclipse.ee4j:project | 1.0.2 | metadata | Eclipse Public License v. 2.0 / GNU General Public License, version 2 with the GNU Classpath Exception
org.eclipse.ee4j:project | 1.0.5 | metadata | Eclipse Public License v. 2.0 / GNU General Public License, version 2 with the GNU Classpath Exception
org.fusesource.jansi:jansi | 2.4.2 | transitive | Apache License, Version 2.0
org.fusesource:fusesource-pom | 1.12 | metadata | The Apache Software License, Version 2.0
org.glassfish.jaxb:jaxb-bom | 2.3.2 | metadata | Eclipse Public License v. 2.0 / GNU General Public License, version 2 with the GNU Classpath Exception
org.glassfish.jaxb:jaxb-runtime | 2.3.2 | transitive | Eclipse Distribution License - v 1.0
org.glassfish.jaxb:txw2 | 2.3.2 | transitive | Eclipse Distribution License - v 1.0
org.gradle.kotlin.kotlin-dsl:org.gradle.kotlin.kotlin-dsl.gradle.plugin | 6.7.3 | direct | unresolved
org.gradle.kotlin:gradle-kotlin-dsl-plugins | 6.7.3 | transitive | The Apache License, Version 2.0
org.hamcrest:hamcrest-core | 1.3 | transitive | New BSD License
org.hamcrest:hamcrest-integration | 1.3 | transitive | New BSD License
org.hamcrest:hamcrest-library | 1.3 | transitive | New BSD License
org.hamcrest:hamcrest-parent | 1.3 | metadata | New BSD License
org.jdom:jdom2 | 2.0.6 | transitive | Similar to Apache License but with the acknowledgment clause removed
org.jetbrains.androidx.lifecycle:lifecycle-common | 2.9.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.lifecycle:lifecycle-common-js | 2.9.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.lifecycle:lifecycle-common-wasm-js | 2.9.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.lifecycle:lifecycle-runtime | 2.9.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose | 2.9.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose-desktop | 2.9.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose-js | 2.9.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose-uikitarm64 | 2.9.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose-uikitsimarm64 | 2.9.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose-wasm-js | 2.9.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.lifecycle:lifecycle-runtime-js | 2.9.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.lifecycle:lifecycle-runtime-wasm-js | 2.9.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.lifecycle:lifecycle-viewmodel | 2.9.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-js | 2.9.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-savedstate | 2.9.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-savedstate-js | 2.9.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-savedstate-wasm-js | 2.9.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-wasm-js | 2.9.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.navigationevent:navigationevent-compose | 1.1.0 | direct+transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.navigationevent:navigationevent-compose-desktop | 1.1.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.navigationevent:navigationevent-compose-iosarm64 | 1.1.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.navigationevent:navigationevent-compose-iossimulatorarm64 | 1.1.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.navigationevent:navigationevent-compose-js | 1.1.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.navigationevent:navigationevent-compose-wasm-js | 1.1.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.savedstate:savedstate | 1.3.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.savedstate:savedstate-compose | 1.3.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.savedstate:savedstate-compose-desktop | 1.3.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.savedstate:savedstate-compose-js | 1.3.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.savedstate:savedstate-compose-uikitarm64 | 1.3.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.savedstate:savedstate-compose-uikitsimarm64 | 1.3.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.savedstate:savedstate-compose-wasm-js | 1.3.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.savedstate:savedstate-js | 1.3.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.androidx.savedstate:savedstate-wasm-js | 1.3.6 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.animation:animation | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.animation:animation-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.animation:animation-core | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.animation:animation-core | 1.12.0-beta01 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.animation:animation-core-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.animation:animation-core-android | 1.12.0-beta01 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.animation:animation-core-desktop | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.animation:animation-core-desktop | 1.12.0-beta01 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.animation:animation-core-iosarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.animation:animation-core-iosarm64 | 1.12.0-beta01 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.animation:animation-core-iossimulatorarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.animation:animation-core-iossimulatorarm64 | 1.12.0-beta01 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.animation:animation-core-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.animation:animation-core-js | 1.12.0-beta01 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.animation:animation-core-wasm-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.animation:animation-core-wasm-js | 1.12.0-beta01 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.animation:animation-desktop | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.animation:animation-iosarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.animation:animation-iossimulatorarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.animation:animation-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.animation:animation-wasm-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.annotation-internal:annotation | 1.10.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.annotation-internal:annotation | 1.7.3 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.annotation-internal:annotation-js | 1.10.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.annotation-internal:annotation-wasm-js | 1.10.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.collection-internal:collection | 1.10.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.collection-internal:collection | 1.7.3 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.collection-internal:collection-js | 1.10.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.collection-internal:collection-wasm-js | 1.10.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.components:components-resources | 1.12.0 | direct | The Apache Software License, Version 2.0
org.jetbrains.compose.components:components-resources-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.components:components-resources-desktop | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.components:components-resources-iosArm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.components:components-resources-iosSimulatorArm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.components:components-resources-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.components:components-resources-wasmJs | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.desktop:desktop | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.desktop:desktop-jvm | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.desktop:desktop-jvm-linux-arm64 | 1.12.0 | direct | The Apache Software License, Version 2.0
org.jetbrains.compose.desktop:desktop-jvm-linux-x64 | 1.12.0 | direct | The Apache Software License, Version 2.0
org.jetbrains.compose.desktop:desktop-jvm-macos-arm64 | 1.12.0 | direct | The Apache Software License, Version 2.0
org.jetbrains.compose.desktop:desktop-jvm-macos-x64 | 1.12.0 | direct | The Apache Software License, Version 2.0
org.jetbrains.compose.desktop:desktop-jvm-windows-x64 | 1.12.0 | direct | The Apache Software License, Version 2.0
org.jetbrains.compose.foundation:foundation | 1.12.0 | direct+transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.foundation:foundation-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.foundation:foundation-desktop | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.foundation:foundation-iosarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.foundation:foundation-iossimulatorarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.foundation:foundation-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.foundation:foundation-layout | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.foundation:foundation-layout-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.foundation:foundation-layout-desktop | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.foundation:foundation-layout-iosarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.foundation:foundation-layout-iossimulatorarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.foundation:foundation-layout-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.foundation:foundation-layout-wasm-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.foundation:foundation-wasm-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.hot-reload:hot-reload-annotations | 1.2.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.hot-reload:hot-reload-annotations-jvm | 1.2.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.hot-reload:hot-reload-core | 1.2.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.hot-reload:hot-reload-devtools-api | 1.2.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.hot-reload:hot-reload-gradle-plugin | 1.2.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.hot-reload:hot-reload-mcp | 1.2.0 | direct | The Apache Software License, Version 2.0
org.jetbrains.compose.hot-reload:hot-reload-orchestration | 1.2.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.hot-reload:hot-reload-runtime-api | 1.2.0 | direct | The Apache Software License, Version 2.0
org.jetbrains.compose.hot-reload:hot-reload-runtime-api-jvm | 1.2.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.hot-reload:hot-reload-runtime-jvm | 1.2.0 | direct | The Apache Software License, Version 2.0
org.jetbrains.compose.material3:material3 | 1.12.0-alpha03 | direct | The Apache Software License, Version 2.0
org.jetbrains.compose.material3:material3-android | 1.12.0-alpha03 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material3:material3-desktop | 1.12.0-alpha03 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material3:material3-iosarm64 | 1.12.0-alpha03 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material3:material3-iossimulatorarm64 | 1.12.0-alpha03 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material3:material3-js | 1.12.0-alpha03 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material3:material3-wasm-js | 1.12.0-alpha03 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material-desktop | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material-icons-core | 1.7.3 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material-icons-core-desktop | 1.7.3 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material-icons-core-js | 1.7.3 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material-icons-core-uikitarm64 | 1.7.3 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material-icons-core-uikitsimarm64 | 1.7.3 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material-icons-core-wasm-js | 1.7.3 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material-icons-extended | 1.7.3 | direct | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material-icons-extended-desktop | 1.7.3 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material-icons-extended-js | 1.7.3 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material-icons-extended-uikitarm64 | 1.7.3 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material-icons-extended-uikitsimarm64 | 1.7.3 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material-icons-extended-wasm-js | 1.7.3 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material-ripple | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material-ripple | 1.12.0-beta01 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material-ripple-android | 1.12.0-beta01 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material-ripple-desktop | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material-ripple-desktop | 1.12.0-beta01 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material-ripple-iosarm64 | 1.12.0-beta01 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material-ripple-iossimulatorarm64 | 1.12.0-beta01 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material-ripple-js | 1.12.0-beta01 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.material:material-ripple-wasm-js | 1.12.0-beta01 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.runtime:runtime | 1.10.0 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.runtime:runtime | 1.11.0 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.runtime:runtime | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.runtime:runtime-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.runtime:runtime-desktop | 1.10.0 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.runtime:runtime-desktop | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.runtime:runtime-iosarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.runtime:runtime-iossimulatorarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.runtime:runtime-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.runtime:runtime-saveable | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.runtime:runtime-saveable-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.runtime:runtime-saveable-desktop | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.runtime:runtime-saveable-iosarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.runtime:runtime-saveable-iossimulatorarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.runtime:runtime-saveable-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.runtime:runtime-saveable-wasm-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.runtime:runtime-wasm-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui | 1.12.0 | direct+transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui | 1.7.3 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-backhandler | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-backhandler | 1.12.0-beta01 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-backhandler-desktop | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-backhandler-desktop | 1.12.0-beta01 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-backhandler-iosarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-backhandler-iosarm64 | 1.12.0-beta01 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-backhandler-iossimulatorarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-backhandler-iossimulatorarm64 | 1.12.0-beta01 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-backhandler-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-backhandler-js | 1.12.0-beta01 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-backhandler-wasm-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-backhandler-wasm-js | 1.12.0-beta01 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-desktop | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-geometry | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-geometry | 1.7.3 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-geometry-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-geometry-desktop | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-geometry-iosarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-geometry-iossimulatorarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-geometry-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-geometry-wasm-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-graphics | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-graphics | 1.7.3 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-graphics-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-graphics-desktop | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-graphics-desktop | 1.7.3 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-graphics-iosarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-graphics-iossimulatorarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-graphics-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-graphics-js | 1.7.3 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-graphics-uikitarm64 | 1.7.3 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-graphics-uikitsimarm64 | 1.7.3 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-graphics-wasm-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-graphics-wasm-js | 1.7.3 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-iosarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-iossimulatorarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-test | 1.12.0 | direct | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-test-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-test-desktop | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-test-iosarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-test-iossimulatorarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-test-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-test-wasm-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-text | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-text | 1.12.0-beta01 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-text-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-text-android | 1.12.0-beta01 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-text-desktop | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-text-desktop | 1.12.0-beta01 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-text-iosarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-text-iossimulatorarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-text-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-text-js | 1.12.0-beta01 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-text-wasm-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-text-wasm-js | 1.12.0-beta01 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-tooling-preview | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-tooling-preview-desktop | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-uikit | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-uikit-iosarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-uikit-iossimulatorarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-unit | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-unit | 1.7.3 | metadata | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-unit-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-unit-desktop | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-unit-iosarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-unit-iossimulatorarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-unit-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-unit-wasm-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-util | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-util-android | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-util-desktop | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-util-iosarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-util-iossimulatorarm64 | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-util-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-util-wasm-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose.ui:ui-wasm-js | 1.12.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.compose:compose-gradle-plugin | 1.12.0 | direct+transitive | The Apache License, Version 2.0 / The Apache Software License, Version 2.0
org.jetbrains.compose:org.jetbrains.compose.gradle.plugin | 1.12.0 | direct | The Apache Software License, Version 2.0
org.jetbrains.kotlin.jvm:org.jetbrains.kotlin.jvm.gradle.plugin | 2.4.20 | direct | Apache-2.0
org.jetbrains.kotlin.multiplatform:org.jetbrains.kotlin.multiplatform.gradle.plugin | 2.4.20 | direct | Apache-2.0
org.jetbrains.kotlin.plugin.compose:org.jetbrains.kotlin.plugin.compose.gradle.plugin | 2.4.20 | direct | Apache-2.0
org.jetbrains.kotlin.plugin.serialization:org.jetbrains.kotlin.plugin.serialization.gradle.plugin | 2.4.20 | direct | Apache-2.0
org.jetbrains.kotlin:compose-compiler-gradle-plugin | 2.4.20 | direct+transitive | Apache-2.0
org.jetbrains.kotlin:compose-group-mapping | 2.4.20 | direct | Apache-2.0
org.jetbrains.kotlin:fus-statistics-gradle-plugin | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:fus-statistics-gradle-plugin | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-assignment | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-assignment-compiler-plugin-embeddable | 2.4.0 | direct | Apache-2.0
org.jetbrains.kotlin:kotlin-build-statistics | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-build-statistics | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-build-tools-api | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-build-tools-api | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-build-tools-api | 2.4.21 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-build-tools-compat | 2.4.0 | direct | Apache-2.0
org.jetbrains.kotlin:kotlin-build-tools-compat | 2.4.20 | direct | Apache-2.0
org.jetbrains.kotlin:kotlin-build-tools-cri-impl | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-build-tools-cri-impl | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-build-tools-cri-impl | 2.4.21 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-build-tools-impl | 2.4.0 | direct | Apache-2.0
org.jetbrains.kotlin:kotlin-build-tools-impl | 2.4.20 | direct | Apache-2.0
org.jetbrains.kotlin:kotlin-build-tools-impl | 2.4.21 | direct | Apache-2.0
org.jetbrains.kotlin:kotlin-compiler-embeddable | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-compiler-embeddable | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-compiler-embeddable | 2.4.21 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-compiler-runner | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-compiler-runner | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-compiler-runner | 2.4.21 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-compose-compiler-plugin-embeddable | 2.4.20 | direct | Apache-2.0
org.jetbrains.kotlin:kotlin-daemon-client | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-daemon-client | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-daemon-client | 2.4.21 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-daemon-embeddable | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-daemon-embeddable | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-daemon-embeddable | 2.4.21 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-dom-api-compat | 2.4.20 | direct+transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-gradle-plugin | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-gradle-plugin | 2.4.20 | direct+transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-gradle-plugin-annotations | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-gradle-plugin-annotations | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-gradle-plugin-api | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-gradle-plugin-api | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-gradle-plugin-idea | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-gradle-plugin-idea | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-gradle-plugin-idea-proto | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-gradle-plugin-idea-proto | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-gradle-plugins-bom | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-gradle-plugins-bom | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-klib-commonizer-api | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-klib-commonizer-api | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-klib-commonizer-embeddable | 2.4.0 | direct | Apache-2.0
org.jetbrains.kotlin:kotlin-klib-commonizer-embeddable | 2.4.20 | direct | Apache-2.0
org.jetbrains.kotlin:kotlin-native-prebuilt | 2.4.20 | direct | Apache-2.0
org.jetbrains.kotlin:kotlin-native-utils | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-native-utils | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-reflect | 1.6.10 | transitive | The Apache License, Version 2.0
org.jetbrains.kotlin:kotlin-reflect | 2.2.10 | transitive | The Apache License, Version 2.0
org.jetbrains.kotlin:kotlin-reflect | 2.3.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-reflect | 2.4.0 | direct+transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-sam-with-receiver | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-sam-with-receiver-compiler-plugin-embeddable | 2.4.0 | direct | Apache-2.0
org.jetbrains.kotlin:kotlin-script-runtime | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-script-runtime | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-script-runtime | 2.4.21 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-scripting-common | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-scripting-common | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-scripting-compiler-embeddable | 2.4.0 | direct | Apache-2.0
org.jetbrains.kotlin:kotlin-scripting-compiler-embeddable | 2.4.20 | direct | Apache-2.0
org.jetbrains.kotlin:kotlin-scripting-compiler-impl-embeddable | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-scripting-compiler-impl-embeddable | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-scripting-jvm | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-scripting-jvm | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-serialization | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-stdlib | 1.9.21 | metadata | The Apache License, Version 2.0
org.jetbrains.kotlin:kotlin-stdlib | 2.1.20 | metadata | The Apache License, Version 2.0
org.jetbrains.kotlin:kotlin-stdlib | 2.1.21 | transitive | The Apache License, Version 2.0
org.jetbrains.kotlin:kotlin-stdlib | 2.2.10 | transitive | The Apache License, Version 2.0
org.jetbrains.kotlin:kotlin-stdlib | 2.2.20 | metadata | Apache-2.0
org.jetbrains.kotlin:kotlin-stdlib | 2.2.21 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-stdlib | 2.3.20 | metadata | Apache-2.0
org.jetbrains.kotlin:kotlin-stdlib | 2.3.21 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-stdlib | 2.4.0 | direct+transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-stdlib | 2.4.20 | direct+transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-stdlib | 2.4.21 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-stdlib-common | 1.8.22 | metadata | The Apache License, Version 2.0
org.jetbrains.kotlin:kotlin-stdlib-common | 1.9.24 | transitive | The Apache License, Version 2.0
org.jetbrains.kotlin:kotlin-stdlib-common | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-stdlib-jdk7 | 1.8.20 | metadata | The Apache License, Version 2.0
org.jetbrains.kotlin:kotlin-stdlib-jdk7 | 2.2.10 | transitive | The Apache License, Version 2.0
org.jetbrains.kotlin:kotlin-stdlib-jdk8 | 1.8.20 | metadata | The Apache License, Version 2.0
org.jetbrains.kotlin:kotlin-stdlib-jdk8 | 2.2.10 | transitive | The Apache License, Version 2.0
org.jetbrains.kotlin:kotlin-stdlib-js | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-stdlib-wasm-js | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-test | 2.4.20 | direct+transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-test-js | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-test-junit | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-test-wasm-js | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-tooling-core | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-tooling-core | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-tooling-core | 2.4.21 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-util-io | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-util-io | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-util-klib | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-util-klib | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-util-klib-metadata | 2.4.0 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlin-util-klib-metadata | 2.4.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlinx-atomicfu-runtime | 2.3.20 | transitive | Apache-2.0
org.jetbrains.kotlin:kotlinx-atomicfu-runtime | 2.4.10 | transitive | Apache-2.0
org.jetbrains.kotlin:swift-export-embeddable | 2.4.20 | direct | Apache-2.0
org.jetbrains.kotlinx:atomicfu | 0.23.1 | metadata | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:atomicfu | 0.23.2 | metadata | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:atomicfu | 0.28.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:atomicfu | 0.32.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:atomicfu | 0.33.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:atomicfu-iosarm64 | 0.28.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:atomicfu-iosarm64 | 0.32.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:atomicfu-iosarm64 | 0.33.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:atomicfu-iossimulatorarm64 | 0.28.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:atomicfu-iossimulatorarm64 | 0.32.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:atomicfu-iossimulatorarm64 | 0.33.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:atomicfu-js | 0.28.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:atomicfu-js | 0.32.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:atomicfu-js | 0.33.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:atomicfu-jvm | 0.28.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:atomicfu-wasm-js | 0.28.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:atomicfu-wasm-js | 0.32.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:atomicfu-wasm-js | 0.33.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-browser | 0.5.0 | direct+transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-browser-js | 0.5.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-browser-wasm-js | 0.5.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-collections-immutable | 0.4.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-collections-immutable-jvm | 0.4.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-coroutines-android | 1.11.0 | direct+transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-coroutines-android | 1.5.0 | metadata | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-android | 1.6.4 | metadata | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-android | 1.7.3 | metadata | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-android | 1.8.1 | metadata | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-android | 1.9.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-bom | 1.11.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-coroutines-bom | 1.6.4 | metadata | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-bom | 1.7.3 | metadata | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-bom | 1.8.0 | metadata | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-bom | 1.8.1 | transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-bom | 1.9.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-core | 1.11.0 | direct+transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-coroutines-core | 1.7.3 | metadata | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-core | 1.8.0 | metadata | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-core | 1.9.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-core-iosarm64 | 1.11.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-coroutines-core-iosarm64 | 1.8.0 | metadata | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-core-iosarm64 | 1.9.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-core-iossimulatorarm64 | 1.11.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-coroutines-core-iossimulatorarm64 | 1.8.0 | metadata | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-core-iossimulatorarm64 | 1.9.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-core-js | 1.11.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-coroutines-core-js | 1.8.0 | metadata | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-core-js | 1.9.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm | 1.11.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm | 1.7.3 | metadata | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm | 1.8.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm | 1.8.1 | transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm | 1.9.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-core-wasm-js | 1.11.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-coroutines-core-wasm-js | 1.8.0 | metadata | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-core-wasm-js | 1.9.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-slf4j | 1.11.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-coroutines-swing | 1.11.0 | direct | Apache-2.0
org.jetbrains.kotlinx:kotlinx-coroutines-test | 1.11.0 | direct+transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-coroutines-test | 1.9.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-test-iosarm64 | 1.11.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-coroutines-test-iossimulatorarm64 | 1.11.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-coroutines-test-js | 1.11.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-coroutines-test-jvm | 1.11.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-coroutines-test-jvm | 1.9.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-coroutines-test-wasm-js | 1.11.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-datetime | 0.7.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-datetime | 0.8.0 | direct+transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-datetime-iosarm64 | 0.7.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-datetime-iosarm64 | 0.8.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-datetime-iossimulatorarm64 | 0.7.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-datetime-iossimulatorarm64 | 0.8.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-datetime-js | 0.7.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-datetime-js | 0.8.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-datetime-jvm | 0.7.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-datetime-jvm | 0.8.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-datetime-wasm-js | 0.7.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-datetime-wasm-js | 0.8.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-io-bytestring | 0.9.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-io-bytestring | 0.9.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-io-bytestring-iosarm64 | 0.9.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-io-bytestring-iossimulatorarm64 | 0.9.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-io-bytestring-js | 0.9.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-io-bytestring-jvm | 0.9.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-io-bytestring-jvm | 0.9.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-io-bytestring-wasm-js | 0.9.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-io-core | 0.9.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-io-core | 0.9.1 | direct+transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-io-core-iosarm64 | 0.9.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-io-core-iossimulatorarm64 | 0.9.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-io-core-js | 0.9.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-io-core-jvm | 0.9.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-io-core-jvm | 0.9.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-io-core-wasm-js | 0.9.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-io-okio | 0.9.1 | direct+transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-io-okio-iosarm64 | 0.9.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-io-okio-iossimulatorarm64 | 0.9.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-io-okio-js | 0.9.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-io-okio-jvm | 0.9.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-io-okio-wasm-js | 0.9.1 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-serialization-bom | 1.11.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-serialization-bom | 1.6.2 | metadata | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-serialization-bom | 1.7.3 | transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-serialization-bom | 1.9.0 | metadata | Apache-2.0
org.jetbrains.kotlinx:kotlinx-serialization-core | 1.11.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-serialization-core | 1.6.2 | metadata | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-serialization-core | 1.7.3 | transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-serialization-core-iosarm64 | 1.11.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-serialization-core-iosarm64 | 1.6.2 | metadata | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-serialization-core-iosarm64 | 1.7.3 | transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-serialization-core-iossimulatorarm64 | 1.11.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-serialization-core-iossimulatorarm64 | 1.6.2 | metadata | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-serialization-core-iossimulatorarm64 | 1.7.3 | transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-serialization-core-js | 1.11.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-serialization-core-js | 1.6.2 | metadata | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-serialization-core-js | 1.7.3 | transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-serialization-core-jvm | 1.11.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-serialization-core-jvm | 1.7.3 | transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-serialization-core-wasm-js | 1.11.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-serialization-core-wasm-js | 1.6.2 | metadata | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-serialization-core-wasm-js | 1.7.3 | transitive | The Apache Software License, Version 2.0
org.jetbrains.kotlinx:kotlinx-serialization-json | 1.11.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-serialization-json-io | 1.11.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-serialization-json-io | 1.9.0 | metadata | Apache-2.0
org.jetbrains.kotlinx:kotlinx-serialization-json-io-jvm | 1.11.0 | transitive | Apache-2.0
org.jetbrains.kotlinx:kotlinx-serialization-json-io-jvm | 1.9.0 | metadata | Apache-2.0
org.jetbrains.kotlinx:kotlinx-serialization-json-jvm | 1.11.0 | transitive | Apache-2.0
org.jetbrains.runtime:jbr-api | 1.5.0 | metadata | The Apache License, Version 2.0
org.jetbrains.runtime:jbr-api | 1.9.0 | transitive | The Apache License, Version 2.0
org.jetbrains.skiko:skiko | 0.150.1 | transitive | The Apache License, Version 2.0
org.jetbrains.skiko:skiko-awt | 0.150.1 | transitive | The Apache License, Version 2.0
org.jetbrains.skiko:skiko-awt-runtime-linux-arm64 | 0.150.1 | transitive | The Apache License, Version 2.0
org.jetbrains.skiko:skiko-awt-runtime-linux-x64 | 0.150.1 | transitive | The Apache License, Version 2.0
org.jetbrains.skiko:skiko-awt-runtime-macos-arm64 | 0.150.1 | transitive | The Apache License, Version 2.0
org.jetbrains.skiko:skiko-awt-runtime-macos-x64 | 0.150.1 | transitive | The Apache License, Version 2.0
org.jetbrains.skiko:skiko-awt-runtime-windows-x64 | 0.150.1 | transitive | The Apache License, Version 2.0
org.jetbrains.skiko:skiko-iosarm64 | 0.150.1 | transitive | The Apache License, Version 2.0
org.jetbrains.skiko:skiko-iossimulatorarm64 | 0.150.1 | transitive | The Apache License, Version 2.0
org.jetbrains.skiko:skiko-js | 0.150.1 | transitive | The Apache License, Version 2.0
org.jetbrains.skiko:skiko-js-wasm-runtime | 0.150.1 | direct+transitive | The Apache License, Version 2.0
org.jetbrains.skiko:skiko-wasm-js | 0.150.1 | transitive | The Apache License, Version 2.0
org.jetbrains:annotations | 13.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains:annotations | 23.0.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains:annotations | 26.1.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains:annotations-iosArm64 | 26.1.0 | transitive | The Apache Software License, Version 2.0
org.jetbrains:annotations-iosSimulatorArm64 | 26.1.0 | transitive | The Apache Software License, Version 2.0
org.jspecify:jspecify | 1.0.0 | transitive | The Apache License, Version 2.0
org.junit.platform:junit-platform-commons | 1.13.3 | transitive | Eclipse Public License v2.0
org.junit.platform:junit-platform-engine | 1.13.3 | transitive | Eclipse Public License v2.0
org.junit.platform:junit-platform-launcher | 1.13.3 | transitive | Eclipse Public License v2.0
org.junit:junit-bom | 5.10.2 | metadata | Eclipse Public License v2.0
org.junit:junit-bom | 5.11.0-M2 | metadata | Eclipse Public License v2.0
org.junit:junit-bom | 5.13.3 | transitive | Eclipse Public License v2.0
org.jvnet.staxex:stax-ex | 1.8.1 | transitive | Eclipse Distribution License - v 1.0
org.nodejs:node | 24.16.0 | metadata | MIT + bundled notices (distribution LICENSE)
org.openjfx:javafx | 21.0.13 | metadata | GPLv2+CE
org.openjfx:javafx-base | 21.0.13 | direct+transitive | GPLv2+CE
org.openjfx:javafx-controls | 21.0.13 | direct+transitive | GPLv2+CE
org.openjfx:javafx-graphics | 21.0.13 | direct+transitive | GPLv2+CE
org.openjfx:javafx-media | 21.0.13 | direct+transitive | GPLv2+CE
org.openjfx:javafx-swing | 21.0.13 | direct | GPLv2+CE
org.openjfx:javafx-web | 21.0.13 | direct | GPLv2+CE
org.opentest4j:opentest4j | 1.3.0 | transitive | The Apache License, Version 2.0
org.ow2.asm:asm | 9.8 | transitive | BSD-3-Clause
org.ow2.asm:asm | 9.9 | transitive | BSD-3-Clause
org.ow2.asm:asm | 9.9.1 | transitive | BSD-3-Clause
org.ow2.asm:asm-analysis | 9.9 | transitive | BSD-3-Clause
org.ow2.asm:asm-commons | 9.8 | transitive | BSD-3-Clause
org.ow2.asm:asm-commons | 9.9 | transitive | BSD-3-Clause
org.ow2.asm:asm-tree | 9.8 | transitive | BSD-3-Clause
org.ow2.asm:asm-tree | 9.9 | transitive | BSD-3-Clause
org.ow2.asm:asm-tree | 9.9.1 | transitive | BSD-3-Clause
org.ow2.asm:asm-util | 9.9 | transitive | BSD-3-Clause
org.ow2:ow2 | 1.5.1 | metadata | The Apache Software License, Version 2.0
org.robolectric:annotations | 4.16.1 | transitive | The MIT License
org.robolectric:junit | 4.16.1 | transitive | The MIT License
org.robolectric:nativeruntime | 4.16.1 | transitive | The MIT License
org.robolectric:nativeruntime-dist-compat | 1.0.18 | transitive | Apache 2.0
org.robolectric:pluginapi | 4.16.1 | transitive | The MIT License
org.robolectric:plugins-maven-dependency-resolver | 4.16.1 | transitive | The MIT License
org.robolectric:resources | 4.16.1 | transitive | The MIT License
org.robolectric:robolectric | 4.16.1 | direct | The MIT License
org.robolectric:sandbox | 4.16.1 | transitive | The MIT License
org.robolectric:shadowapi | 4.16.1 | transitive | The MIT License
org.robolectric:shadows-framework | 4.16.1 | transitive | The MIT License
org.robolectric:utils | 4.16.1 | transitive | The MIT License
org.robolectric:utils-reflector | 4.16.1 | transitive | The MIT License
org.slf4j:slf4j-api | 1.7.30 | metadata | MIT License
org.slf4j:slf4j-api | 2.0.17 | transitive | MIT
org.slf4j:slf4j-api | 2.0.18 | transitive | MIT
org.slf4j:slf4j-bom | 2.0.17 | metadata | MIT
org.slf4j:slf4j-bom | 2.0.18 | metadata | MIT
org.slf4j:slf4j-parent | 1.7.30 | metadata | MIT License
org.slf4j:slf4j-parent | 2.0.17 | metadata | MIT
org.slf4j:slf4j-parent | 2.0.18 | metadata | MIT
org.sonatype.oss:oss-parent | 4 | parent POM for sqlite4java 1.0.392 | exact grant unresolved, retention approved by owner 2026-12-03
org.sonatype.oss:oss-parent | 7 | metadata | unresolved
org.sonatype.oss:oss-parent | 9 | metadata | unresolved
org.tensorflow:tensorflow-lite-metadata | 0.2.0 | transitive | The Apache Software License, Version 2.0
org.yaml:snakeyaml | 2.4 | transitive | Apache License, Version 2.0
```

</details>

<details>
<summary>crates.io version inventory</summary>

```text
Component | Version or commit | Observed role | Declared license
bitflags | 2.13.2 | transitive | MIT OR Apache-2.0
block2 | 0.6.2 | direct+transitive | MIT
bumpalo | 3.20.3 | transitive | MIT OR Apache-2.0
bytes | 1.12.1 | transitive | MIT
cc | 1.10.0 | transitive | MIT OR Apache-2.0
cesu8 | 1.1.0 | transitive | Apache-2.0/MIT
cfg-if | 1.0.5 | transitive | MIT OR Apache-2.0
combine | 4.6.9 | transitive | MIT
dispatch2 | 0.3.1 | transitive | Zlib OR Apache-2.0 OR MIT
dlib | 0.5.3 | transitive | MIT
downcast-rs | 1.2.1 | transitive | MIT/Apache-2.0
errno | 0.3.14 | transitive | MIT OR Apache-2.0
find-msvc-tools | 0.1.15 | transitive | MIT OR Apache-2.0
futures-core | 0.3.34 | transitive | MIT OR Apache-2.0
futures-task | 0.3.34 | transitive | MIT OR Apache-2.0
futures-util | 0.3.34 | transitive | MIT OR Apache-2.0
glob | 0.3.4 | transitive | MIT OR Apache-2.0
java-locator | 0.1.9 | transitive | MIT/Apache-2.0
jni | 0.21.1 | direct | MIT/Apache-2.0
jni-sys | 0.3.1 | transitive | MIT OR Apache-2.0
jni-sys | 0.4.1 | transitive | MIT OR Apache-2.0
jni-sys-macros | 0.4.1 | transitive | MIT OR Apache-2.0
js-sys | 0.3.106 | transitive | MIT OR Apache-2.0
libc | 0.2.191 | transitive | MIT OR Apache-2.0
libloading | 0.7.4 | transitive | ISC
libloading | 0.8.9 | transitive | ISC
linux-raw-sys | 0.12.1 | transitive | Apache-2.0 WITH LLVM-exception OR Apache-2.0 OR MIT
log | 0.4.34 | transitive | MIT OR Apache-2.0
memchr | 2.8.3 | transitive | Unlicense OR MIT
nativecmpkit-filepicker-native | 0.1.0 | local root | Apache-2.0
nativecmpkit-share-native | 0.1.0 | local root | Apache-2.0
objc2 | 0.6.5 | direct | MIT
objc2-app-kit | 0.3.2 | direct | Zlib OR Apache-2.0 OR MIT
objc2-cloud-kit | 0.3.2 | transitive | Zlib OR Apache-2.0 OR MIT
objc2-core-data | 0.3.2 | transitive | Zlib OR Apache-2.0 OR MIT
objc2-core-foundation | 0.3.2 | transitive | Zlib OR Apache-2.0 OR MIT
objc2-core-graphics | 0.3.2 | transitive | Zlib OR Apache-2.0 OR MIT
objc2-core-image | 0.3.2 | transitive | Zlib OR Apache-2.0 OR MIT
objc2-core-text | 0.3.2 | transitive | Zlib OR Apache-2.0 OR MIT
objc2-core-video | 0.3.2 | transitive | Zlib OR Apache-2.0 OR MIT
objc2-encode | 4.1.0 | transitive | MIT
objc2-foundation | 0.3.2 | direct+transitive | MIT
objc2-io-surface | 0.3.2 | transitive | Zlib OR Apache-2.0 OR MIT
objc2-quartz-core | 0.3.2 | transitive | Zlib OR Apache-2.0 OR MIT
once_cell | 1.21.4 | transitive | MIT OR Apache-2.0
percent-encoding | 2.3.2 | transitive | MIT OR Apache-2.0
pin-project-lite | 0.2.17 | transitive | Apache-2.0 OR MIT
pkg-config | 0.3.34 | transitive | MIT OR Apache-2.0
pollster | 0.4.0 | transitive | Apache-2.0/MIT
proc-macro2 | 1.0.107 | transitive | MIT OR Apache-2.0
quick-xml | 0.41.0 | transitive | MIT
quote | 1.0.47 | transitive | MIT OR Apache-2.0
raw-window-handle | 0.6.2 | direct | MIT OR Apache-2.0 OR Zlib
rfd | 0.17.2 | direct | MIT
rustix | 1.1.5 | transitive | Apache-2.0 WITH LLVM-exception OR Apache-2.0 OR MIT
rustversion | 1.0.23 | transitive | MIT OR Apache-2.0
same-file | 1.0.6 | transitive | Unlicense/MIT
scoped-tls | 1.0.1 | transitive | MIT/Apache-2.0
shlex | 2.0.1 | transitive | MIT OR Apache-2.0
slab | 0.4.12 | transitive | MIT
smallvec | 1.16.4 | transitive | MIT OR Apache-2.0
syn | 2.0.119 | transitive | MIT OR Apache-2.0
syn | 3.0.9 | transitive | MIT OR Apache-2.0
thiserror | 1.0.69 | transitive | MIT OR Apache-2.0
thiserror-impl | 1.0.69 | transitive | MIT OR Apache-2.0
tokio | 1.54.1 | transitive | MIT
unicode-ident | 1.0.27 | transitive | (MIT OR Apache-2.0) AND Unicode-3.0
walkdir | 2.5.0 | transitive | Unlicense/MIT
wasm-bindgen | 0.2.129 | transitive | MIT OR Apache-2.0
wasm-bindgen-futures | 0.4.79 | transitive | MIT OR Apache-2.0
wasm-bindgen-macro | 0.2.129 | transitive | MIT OR Apache-2.0
wasm-bindgen-macro-support | 0.2.129 | transitive | MIT OR Apache-2.0
wasm-bindgen-shared | 0.2.129 | transitive | MIT OR Apache-2.0
wayland-backend | 0.3.17 | transitive | MIT
wayland-client | 0.31.15 | transitive | MIT
wayland-protocols | 0.32.13 | transitive | MIT
wayland-scanner | 0.31.11 | transitive | MIT
wayland-sys | 0.31.11 | transitive | MIT
web-sys | 0.3.106 | transitive | MIT OR Apache-2.0
winapi | 0.3.9 | transitive | MIT/Apache-2.0
winapi-i686-pc-windows-gnu | 0.4.0 | transitive | MIT/Apache-2.0
winapi-util | 0.1.11 | transitive | Unlicense OR MIT
winapi-x86_64-pc-windows-gnu | 0.4.0 | transitive | MIT/Apache-2.0
windows-link | 0.2.1 | transitive | MIT OR Apache-2.0
windows-sys | 0.45.0 | transitive | MIT OR Apache-2.0
windows-sys | 0.61.2 | transitive | MIT OR Apache-2.0
windows-targets | 0.42.2 | transitive | MIT OR Apache-2.0
windows_aarch64_gnullvm | 0.42.2 | transitive | MIT OR Apache-2.0
windows_aarch64_msvc | 0.42.2 | transitive | MIT OR Apache-2.0
windows_i686_gnu | 0.42.2 | transitive | MIT OR Apache-2.0
windows_i686_msvc | 0.42.2 | transitive | MIT OR Apache-2.0
windows_x86_64_gnu | 0.42.2 | transitive | MIT OR Apache-2.0
windows_x86_64_gnullvm | 0.42.2 | transitive | MIT OR Apache-2.0
windows_x86_64_msvc | 0.42.2 | transitive | MIT OR Apache-2.0
```

</details>

<details>
<summary>npm version inventory</summary>

```text
Component | Version or commit | Observed role | Declared license
@colors/colors | 1.5.0 | transitive | MIT
@discoveryjs/json-ext | 1.1.0 | transitive | MIT
@isaacs/cliui | 8.0.2 | transitive | ISC
@jridgewell/gen-mapping | 0.3.13 | transitive | MIT
@jridgewell/resolve-uri | 3.1.2 | transitive | MIT
@jridgewell/source-map | 0.3.11 | transitive | MIT
@jridgewell/sourcemap-codec | 1.6.0 | transitive | MIT
@jridgewell/trace-mapping | 0.3.31 | transitive | MIT
@js-joda/core | 3.2.0 | manifest | BSD-3-Clause
@jsonjoy.com/base64 | 1.1.2 | transitive | Apache-2.0
@jsonjoy.com/base64 | 17.67.0 | transitive | Apache-2.0
@jsonjoy.com/buffers | 1.2.1 | transitive | Apache-2.0
@jsonjoy.com/buffers | 17.67.0 | transitive | Apache-2.0
@jsonjoy.com/codegen | 1.0.0 | transitive | Apache-2.0
@jsonjoy.com/codegen | 17.67.0 | transitive | Apache-2.0
@jsonjoy.com/fs-core | 4.80.0 | transitive | Apache-2.0
@jsonjoy.com/fs-fsa | 4.80.0 | transitive | Apache-2.0
@jsonjoy.com/fs-node | 4.80.0 | transitive | Apache-2.0
@jsonjoy.com/fs-node-builtins | 4.80.0 | transitive | Apache-2.0
@jsonjoy.com/fs-node-to-fsa | 4.80.0 | transitive | Apache-2.0
@jsonjoy.com/fs-node-utils | 4.80.0 | transitive | Apache-2.0
@jsonjoy.com/fs-print | 4.80.0 | transitive | Apache-2.0
@jsonjoy.com/fs-snapshot | 4.80.0 | transitive | Apache-2.0
@jsonjoy.com/json-pack | 1.21.0 | transitive | Apache-2.0
@jsonjoy.com/json-pack | 17.67.0 | transitive | Apache-2.0
@jsonjoy.com/json-pointer | 1.0.2 | transitive | Apache-2.0
@jsonjoy.com/json-pointer | 17.67.0 | transitive | Apache-2.0
@jsonjoy.com/util | 1.9.0 | transitive | Apache-2.0
@jsonjoy.com/util | 17.67.0 | transitive | Apache-2.0
@leichtgewicht/ip-codec | 2.0.5 | transitive | MIT
@noble/hashes | 1.8.0 | transitive | MIT
@peculiar/asn1-cms | 2.11.0 | transitive | MIT
@peculiar/asn1-csr | 2.11.0 | transitive | MIT
@peculiar/asn1-ecc | 2.11.0 | transitive | MIT
@peculiar/asn1-pfx | 2.11.0 | transitive | MIT
@peculiar/asn1-pkcs8 | 2.11.0 | transitive | MIT
@peculiar/asn1-pkcs9 | 2.11.0 | transitive | MIT
@peculiar/asn1-rsa | 2.11.0 | transitive | MIT
@peculiar/asn1-schema | 2.11.0 | transitive | MIT
@peculiar/asn1-x509 | 2.11.0 | transitive | MIT
@peculiar/asn1-x509-attr | 2.11.0 | transitive | MIT
@peculiar/utils | 2.0.3 | transitive | MIT
@peculiar/x509 | 1.14.3 | transitive | MIT
@pkgjs/parseargs | 0.11.0 | transitive | MIT
@socket.io/component-emitter | 3.1.2 | transitive | MIT
@types/body-parser | 1.19.6 | transitive | MIT
@types/bonjour | 3.5.13 | transitive | MIT
@types/connect | 3.4.38 | transitive | MIT
@types/connect-history-api-fallback | 1.5.4 | transitive | MIT
@types/cors | 2.8.19 | transitive | MIT
@types/estree | 1.0.9 | transitive | MIT
@types/express | 5.0.6 | transitive | MIT
@types/express-serve-static-core | 5.1.3 | transitive | MIT
@types/http-errors | 2.0.5 | transitive | MIT
@types/json-schema | 7.0.15 | transitive | MIT
@types/node | 26.6.5 | transitive | MIT
@types/qs | 6.15.1 | transitive | MIT
@types/range-parser | 1.2.7 | transitive | MIT
@types/send | 1.2.1 | transitive | MIT
@types/serve-index | 1.9.4 | transitive | MIT
@types/serve-static | 2.2.0 | transitive | MIT
@types/ws | 8.18.2 | transitive | MIT
@webassemblyjs/ast | 1.14.1 | transitive | MIT
@webassemblyjs/floating-point-hex-parser | 1.13.2 | transitive | MIT
@webassemblyjs/helper-api-error | 1.13.2 | transitive | MIT
@webassemblyjs/helper-buffer | 1.14.1 | transitive | MIT
@webassemblyjs/helper-numbers | 1.13.2 | transitive | MIT
@webassemblyjs/helper-wasm-bytecode | 1.13.2 | transitive | MIT
@webassemblyjs/helper-wasm-section | 1.14.1 | transitive | MIT
@webassemblyjs/ieee754 | 1.13.2 | transitive | MIT
@webassemblyjs/leb128 | 1.13.2 | transitive | Apache-2.0
@webassemblyjs/utf8 | 1.13.2 | transitive | MIT
@webassemblyjs/wasm-edit | 1.14.1 | transitive | MIT
@webassemblyjs/wasm-gen | 1.14.1 | transitive | MIT
@webassemblyjs/wasm-opt | 1.14.1 | transitive | MIT
@webassemblyjs/wasm-parser | 1.14.1 | transitive | MIT
@webassemblyjs/wast-printer | 1.14.1 | transitive | MIT
@xtuc/ieee754 | 1.2.0 | transitive | BSD-3-Clause
@xtuc/long | 4.2.2 | transitive | Apache-2.0
accepts | 1.3.8 | transitive | MIT
accepts | 2.0.0 | transitive | MIT
acorn | 8.19.0 | transitive | MIT
acorn-import-phases | 1.0.4 | transitive | MIT
ajv | 8.20.0 | transitive | MIT
ajv-formats | 3.0.1 | transitive | MIT
ajv-keywords | 5.1.0 | transitive | MIT
ansi-html-community | 0.0.8 | transitive | Apache-2.0
ansi-regex | 5.0.1 | transitive | MIT
ansi-regex | 6.4.0 | transitive | MIT
ansi-styles | 4.3.0 | transitive | MIT
ansi-styles | 6.2.3 | transitive | MIT
anymatch | 3.1.3 | transitive | ISC
argparse | 2.0.1 | transitive | Python-2.0
asn1js | 3.1.0 | transitive | BSD-3-Clause
balanced-match | 1.0.2 | transitive | MIT
baseline-browser-mapping | 2.11.32 | transitive | Apache-2.0
batch | 0.6.1 | transitive | MIT
binary-extensions | 2.3.0 | transitive | MIT
body-parser | 1.20.9 | transitive | MIT
body-parser | 2.4.0 | transitive | MIT
bonjour-service | 1.4.4 | transitive | MIT
brace-expansion | 1.1.21 | transitive | MIT
brace-expansion | 2.1.7 | transitive | MIT
braces | 3.0.3 | transitive | MIT
browser-stdout | 1.3.1 | transitive | ISC
browserslist | 4.29.4 | transitive | MIT
buffer-from | 1.1.2 | transitive | MIT
bundle-name | 4.1.1 | transitive | MIT
bytes | 3.1.2 | transitive | MIT
bytestreamjs | 2.0.1 | transitive | BSD-3-Clause
call-bind-apply-helpers | 1.0.2 | transitive | MIT
call-bound | 1.0.4 | transitive | MIT
camelcase | 6.3.0 | transitive | MIT
caniuse-lite | 1.0.30001819 | transitive | CC-BY-4.0
chalk | 4.1.2 | transitive | MIT
chokidar | 3.6.0 | transitive | MIT
chokidar | 4.0.3 | transitive | MIT
chokidar | 5.0.0 | transitive | MIT
chrome-trace-event | 1.0.4 | transitive | MIT
cliui | 7.0.4 | transitive | ISC
cliui | 8.0.1 | transitive | ISC
clone-deep | 4.0.1 | transitive | MIT
color-convert | 2.0.1 | transitive | MIT
color-name | 1.1.4 | transitive | MIT
commander | 14.0.3 | transitive | MIT
commander | 2.20.3 | transitive | MIT
compressible | 2.0.18 | transitive | MIT
compression | 1.8.2 | transitive | MIT
concat-map | 0.0.1 | transitive | MIT
connect | 3.7.0 | transitive | MIT
connect-history-api-fallback | 2.0.0 | transitive | MIT
content-disposition | 2.0.1 | transitive | MIT
content-type | 1.0.5 | transitive | MIT
content-type | 2.1.0 | transitive | MIT
cookie | 0.7.2 | transitive | MIT
cookie-signature | 1.2.2 | transitive | MIT
cors | 2.8.6 | transitive | MIT
cross-spawn | 7.0.6 | transitive | MIT
custom-event | 1.0.1 | transitive | MIT
date-format | 4.0.14 | transitive | MIT
debug | 2.6.9 | transitive | MIT
debug | 4.4.3 | transitive | MIT
decamelize | 4.0.0 | transitive | MIT
default-browser | 5.5.1 | transitive | MIT
default-browser-id | 5.0.1 | transitive | MIT
define-lazy-prop | 3.0.0 | transitive | MIT
depd | 1.1.2 | transitive | MIT
depd | 2.0.0 | transitive | MIT
destroy | 1.2.0 | transitive | MIT
di | 0.0.1 | transitive | MIT
diff | 7.0.0 | transitive | BSD-3-Clause
dns-packet | 5.6.1 | transitive | MIT
dom-serialize | 2.2.1 | transitive | MIT
dunder-proto | 1.0.1 | transitive | MIT
eastasianwidth | 0.2.0 | transitive | MIT
ee-first | 1.1.1 | transitive | MIT
electron-to-chromium | 1.5.464 | transitive | ISC
emoji-regex | 8.0.0 | transitive | MIT
emoji-regex | 9.2.2 | transitive | MIT
encodeurl | 1.0.2 | transitive | MIT
encodeurl | 2.0.0 | transitive | MIT
engine.io | 6.6.11 | transitive | MIT
engine.io-parser | 5.2.3 | transitive | MIT
enhanced-resolve | 5.26.0 | transitive | MIT
ent | 2.2.2 | transitive | MIT
envinfo | 7.21.0 | transitive | MIT
es-define-property | 1.0.1 | transitive | MIT
es-errors | 1.3.0 | transitive | MIT
es-module-lexer | 2.3.2 | transitive | MIT
es-object-atoms | 1.1.2 | transitive | MIT
escalade | 3.2.0 | transitive | MIT
escape-html | 1.0.3 | transitive | MIT
escape-string-regexp | 4.0.0 | transitive | MIT
eslint-scope | 5.1.1 | transitive | BSD-2-Clause
esrecurse | 4.3.0 | transitive | BSD-2-Clause
estraverse | 4.3.0 | transitive | BSD-2-Clause
estraverse | 5.3.0 | transitive | BSD-2-Clause
etag | 1.8.1 | transitive | MIT
eventemitter3 | 4.0.7 | transitive | MIT
events | 3.3.0 | transitive | MIT
express | 5.3.0 | transitive | MIT
extend | 3.0.2 | transitive | MIT
fast-deep-equal | 3.1.3 | transitive | MIT
fast-uri | 3.1.9 | transitive | BSD-3-Clause
fdir | 6.5.0 | transitive | MIT
fill-range | 7.1.1 | transitive | MIT
finalhandler | 1.1.2 | transitive | MIT
finalhandler | 2.1.1 | transitive | MIT
find-up | 4.1.0 | transitive | MIT
find-up | 5.0.0 | transitive | MIT
flat | 5.0.2 | transitive | BSD-3-Clause
flatted | 3.4.4 | transitive | ISC
follow-redirects | 1.16.1 | transitive | MIT
foreground-child | 3.3.1 | transitive | ISC
format-util | 1.0.5 | transitive | MIT
forwarded | 0.2.0 | transitive | MIT
fresh | 2.0.0 | transitive | MIT
fs-extra | 8.1.0 | transitive | MIT
fs.realpath | 1.0.0 | transitive | ISC
fsevents | 2.3.3 | transitive | MIT
function-bind | 1.1.2 | transitive | MIT
get-caller-file | 2.0.5 | transitive | ISC
get-intrinsic | 1.3.0 | transitive | MIT
get-proto | 1.0.1 | transitive | MIT
glob | 10.5.0 | transitive | ISC
glob | 7.2.3 | transitive | ISC
glob-parent | 5.1.2 | transitive | ISC
glob-to-regex.js | 1.3.1 | transitive | Apache-2.0
gopd | 1.2.0 | transitive | MIT
graceful-fs | 4.2.11 | transitive | ISC
has-flag | 4.0.0 | transitive | MIT
has-symbols | 1.1.0 | transitive | MIT
has-tostringtag | 1.0.2 | transitive | MIT
hasown | 2.0.4 | transitive | MIT
he | 1.2.0 | transitive | MIT
http-errors | 1.8.1 | transitive | MIT
http-errors | 2.0.1 | transitive | MIT
http-proxy | 1.18.1 | transitive | MIT
http-proxy-middleware | 4.2.1 | transitive | MIT
httpxy | 0.5.6 | transitive | MIT
hyperdyperid | 1.2.0 | transitive | MIT
iconv-lite | 0.4.24 | transitive | MIT
iconv-lite | 0.6.3 | transitive | MIT
iconv-lite | 0.7.3 | transitive | MIT
import-local | 3.2.0 | transitive | MIT
inflight | 1.0.6 | transitive | ISC
inherits | 2.0.4 | transitive | ISC
interpret | 3.1.1 | transitive | MIT
ipaddr.js | 1.9.1 | transitive | MIT
ipaddr.js | 2.5.0 | transitive | MIT
is-binary-path | 2.1.0 | transitive | MIT
is-core-module | 2.17.0 | transitive | MIT
is-docker | 3.0.0 | transitive | MIT
is-extglob | 2.1.1 | transitive | MIT
is-fullwidth-code-point | 3.0.0 | transitive | MIT
is-glob | 4.0.3 | transitive | MIT
is-in-ssh | 1.0.0 | transitive | MIT
is-inside-container | 1.0.0 | transitive | MIT
is-network-error | 1.3.2 | transitive | MIT
is-number | 7.0.0 | transitive | MIT
is-path-inside | 3.0.3 | transitive | MIT
is-plain-obj | 2.1.0 | transitive | MIT
is-plain-obj | 4.1.0 | transitive | MIT
is-plain-object | 2.0.4 | transitive | MIT
is-promise | 4.0.0 | transitive | MIT
is-regex | 1.2.1 | transitive | MIT
is-unicode-supported | 0.1.0 | transitive | MIT
is-wsl | 3.1.1 | transitive | MIT
isbinaryfile | 4.0.10 | transitive | MIT
isexe | 2.0.0 | transitive | ISC
isobject | 3.0.1 | transitive | MIT
jackspeak | 3.4.3 | transitive | BlueOak-1.0.0
jest-worker | 27.5.1 | transitive | MIT
js-yaml | 4.3.2 | transitive | MIT
json-schema-traverse | 1.0.0 | transitive | MIT
jsonfile | 4.0.0 | transitive | MIT
karma-chrome-launcher | 3.2.0 | manifest | MIT
karma-mocha | 2.0.1 | manifest | MIT
karma-sourcemap-loader | 0.4.0 | manifest | MIT
karma-webpack | 5.0.1 | manifest | MIT
kind-of | 6.0.3 | transitive | MIT
kotlin-web-helpers | 3.3.0 | manifest | Apache-2.0
launch-editor | 2.14.2 | transitive | MIT
loader-runner | 4.3.2 | transitive | MIT
locate-path | 5.0.0 | transitive | MIT
locate-path | 6.0.0 | transitive | MIT
lodash | 4.18.1 | transitive | MIT
log-symbols | 4.1.0 | transitive | MIT
log4js | 6.9.1 | transitive | Apache-2.0
lru-cache | 10.4.3 | transitive | ISC
math-intrinsics | 1.1.0 | transitive | MIT
media-typer | 0.3.0 | transitive | MIT
media-typer | 1.1.1 | transitive | MIT
memfs | 4.80.0 | transitive | Apache-2.0
merge-descriptors | 2.0.0 | transitive | MIT
merge-stream | 2.0.0 | transitive | MIT
micromatch | 4.0.8 | transitive | MIT
mime | 2.6.0 | transitive | MIT
mime-db | 1.52.0 | transitive | MIT
mime-db | 1.54.0 | transitive | MIT
mime-types | 2.1.35 | transitive | MIT
mime-types | 3.0.2 | transitive | MIT
minimatch | 3.1.5 | transitive | ISC
minimatch | 9.0.9 | transitive | ISC
minimist | 1.2.8 | transitive | MIT
minimizer-webpack-plugin | 5.13.1 | transitive | MIT
minipass | 7.1.3 | transitive | BlueOak-1.0.0
mkdirp | 0.5.6 | transitive | MIT
mocha | 11.7.6 | manifest | MIT
ms | 2.0.0 | transitive | MIT
ms | 2.1.3 | transitive | MIT
multicast-dns | 7.2.5 | transitive | MIT
negotiator | 0.6.3 | transitive | MIT
negotiator | 0.6.4 | transitive | MIT
negotiator | 1.1.0 | transitive | MIT
neo-async | 2.6.2 | transitive | MIT
node-releases | 2.0.60 | transitive | MIT
normalize-path | 3.0.0 | transitive | MIT
object-assign | 4.1.1 | transitive | MIT
object-inspect | 1.13.4 | transitive | MIT
on-finished | 2.3.0 | transitive | MIT
on-finished | 2.4.2 | transitive | MIT
on-headers | 1.1.0 | transitive | MIT
once | 1.4.0 | transitive | ISC
open | 11.0.4 | transitive | MIT
p-limit | 2.3.0 | transitive | MIT
p-limit | 3.1.0 | transitive | MIT
p-locate | 4.1.0 | transitive | MIT
p-locate | 5.0.0 | transitive | MIT
p-retry | 8.0.1 | transitive | MIT
p-try | 2.2.0 | transitive | MIT
package-json-from-dist | 1.0.1 | transitive | BlueOak-1.0.0
parseurl | 1.3.3 | transitive | MIT
path-exists | 4.0.0 | transitive | MIT
path-is-absolute | 1.0.1 | transitive | MIT
path-key | 3.1.1 | transitive | MIT
path-parse | 1.0.7 | transitive | MIT
path-scurry | 1.11.1 | transitive | BlueOak-1.0.0
path-to-regexp | 8.4.2 | transitive | MIT
picocolors | 1.1.1 | transitive | ISC
picomatch | 2.3.2 | transitive | MIT
picomatch | 4.0.7 | transitive | MIT
pkg-dir | 4.2.0 | transitive | MIT
pkijs | 3.4.3 | transitive | BSD-3-Clause
powershell-utils | 0.2.1 | transitive | MIT
proxy-addr | 2.0.8 | transitive | MIT
punycode | 1.4.1 | transitive | MIT
pvtsutils | 1.3.6 | transitive | MIT
pvutils | 1.2.0 | transitive | MIT
qjobs | 1.2.0 | transitive | MIT
qs | 6.16.1 | transitive | BSD-3-Clause
randombytes | 2.1.0 | transitive | MIT
range-parser | 1.3.0 | transitive | MIT
raw-body | 2.5.3 | transitive | MIT
raw-body | 3.0.2 | transitive | MIT
readdirp | 3.6.0 | transitive | MIT
readdirp | 4.1.2 | transitive | MIT
readdirp | 5.1.1 | transitive | MIT
rechoir | 0.8.0 | transitive | MIT
reflect-metadata | 0.2.2 | transitive | Apache-2.0
require-directory | 2.1.1 | transitive | MIT
require-from-string | 2.0.2 | transitive | MIT
requires-port | 1.0.0 | transitive | MIT
resolve | 1.22.13 | transitive | MIT
resolve-cwd | 3.0.0 | transitive | MIT
resolve-from | 5.0.0 | transitive | MIT
rfdc | 1.4.1 | transitive | MIT
rimraf | 3.0.2 | transitive | ISC
router | 2.2.0 | transitive | MIT
run-applescript | 7.1.0 | transitive | MIT
safe-buffer | 5.2.1 | transitive | MIT
safe-regex-test | 1.1.0 | transitive | MIT
safer-buffer | 2.1.2 | transitive | MIT
schema-utils | 4.8.1 | transitive | MIT
selfsigned | 5.5.0 | transitive | MIT
send | 1.2.1 | transitive | MIT
serialize-javascript | 6.0.2 | transitive | BSD-3-Clause
serve-index | 1.9.2 | transitive | MIT
serve-static | 2.2.1 | transitive | MIT
setprototypeof | 1.2.0 | transitive | ISC
shallow-clone | 3.0.1 | transitive | MIT
shebang-command | 2.0.0 | transitive | MIT
shebang-regex | 3.0.0 | transitive | MIT
shell-quote | 1.12.0 | transitive | MIT
side-channel | 1.1.1 | transitive | MIT
side-channel-list | 1.0.1 | transitive | MIT
side-channel-map | 1.0.1 | transitive | MIT
side-channel-weakmap | 1.0.2 | transitive | MIT
signal-exit | 4.1.0 | transitive | ISC
socket.io | 4.8.4 | transitive | MIT
socket.io-adapter | 2.5.8 | transitive | MIT
socket.io-parser | 4.2.7 | transitive | MIT
source-map | 0.6.1 | transitive | BSD-3-Clause
source-map-js | 1.2.2 | transitive | BSD-3-Clause
source-map-loader | 5.0.0 | manifest | MIT
source-map-support | 0.5.21 | transitive | MIT
statuses | 1.5.0 | transitive | MIT
statuses | 2.0.2 | transitive | MIT
streamroller | 3.1.5 | transitive | MIT
string-width | 4.2.3 | transitive | MIT
string-width | 5.1.2 | transitive | MIT
strip-ansi | 6.0.1 | transitive | MIT
strip-ansi | 7.2.0 | transitive | MIT
strip-json-comments | 3.1.1 | transitive | MIT
supports-color | 7.2.0 | transitive | MIT
supports-color | 8.1.1 | transitive | MIT
supports-preserve-symlinks-flag | 1.0.0 | transitive | MIT
tapable | 2.3.3 | transitive | MIT
terser | 5.51.2 | transitive | BSD-2-Clause
thingies | 2.6.1 | transitive | MIT
thunky | 1.1.0 | transitive | MIT
tinyglobby | 0.2.17 | transitive | MIT
tmp | 0.2.7 | transitive | MIT
to-regex-range | 5.0.1 | transitive | MIT
toidentifier | 1.0.1 | transitive | MIT
tree-dump | 1.1.0 | transitive | Apache-2.0
tslib | 1.14.1 | transitive | 0BSD
tslib | 2.8.1 | transitive | 0BSD
tsyringe | 4.10.0 | transitive | MIT
type-is | 1.6.18 | transitive | MIT
type-is | 2.1.0 | transitive | MIT
ua-parser-js | 0.7.41 | transitive | MIT
undici-types | 8.9.0 | transitive | MIT
universalify | 0.1.2 | transitive | MIT
unpipe | 1.0.0 | transitive | MIT
update-browserslist-db | 1.3.4 | transitive | MIT
utils-merge | 1.0.1 | transitive | MIT
vary | 1.1.2 | transitive | MIT
void-elements | 2.0.1 | transitive | MIT
watchpack | 2.6.3 | transitive | MIT
webpack | 5.108.1 | manifest | MIT
webpack-cli | 7.2.1 | manifest | MIT
webpack-dev-middleware | 8.5.0 | transitive | MIT
webpack-dev-server | 6.0.0 | manifest | MIT
webpack-merge | 4.2.2 | transitive | MIT
webpack-merge | 6.0.1 | transitive | MIT
webpack-sources | 3.6.0 | transitive | MIT
which | 1.3.1 | transitive | ISC
which | 2.0.2 | transitive | ISC
wildcard | 2.0.1 | transitive | MIT
workerpool | 9.3.4 | transitive | Apache-2.0
wrap-ansi | 7.0.0 | transitive | MIT
wrap-ansi | 8.1.0 | transitive | MIT
wrappy | 1.0.2 | transitive | ISC
ws | 8.20.1 | manifest | MIT
ws | 8.21.3 | transitive | MIT
ws | 8.22.0 | transitive | MIT
wsl-utils | 1.0.1 | transitive | MIT
y18n | 5.0.8 | transitive | ISC
yargs | 16.2.2 | transitive | MIT
yargs | 17.7.3 | transitive | MIT
yargs-parser | 20.2.9 | transitive | ISC
yargs-parser | 21.1.1 | transitive | ISC
yargs-unparser | 2.0.0 | transitive | MIT
yocto-queue | 0.1.0 | transitive | MIT
```

</details>

<details>
<summary>Git version inventory</summary>

```text
Component | Version or commit | Observed role | Declared license
Kotlin/karma | 239a8fc984584f0d96b1dd750e7a5e2c79da93a6 | manifest | MIT
```

</details>

<details>
<summary>PyPI version inventory</summary>

```text
Component | Version or commit | Observed role | Declared license
babel | 2.18.0 | transitive | BSD License
backrefs | 8.1 | transitive | MIT
certifi | 2026.10.23 | transitive | Mozilla Public License 2.0 (MPL 2.0)
charset-normalizer | 3.5.2 | transitive | MIT
click | 8.5.0 | transitive | BSD-3-Clause
colorama | 0.4.6 | transitive | BSD License
csscompressor | 0.9.5 | transitive | BSD License
ghp-import | 2.1.0 | transitive | Apache Software License
hjson | 3.1.0 | transitive | MIT License / Academic Free License (AFL)
htmlmin2 | 0.1.13 | transitive | BSD License
idna | 3.20 | transitive | BSD-3-Clause
jinja2 | 3.1.6 | transitive | BSD License
jsmin | 3.0.1 | transitive | MIT License
markdown | 3.11.2 | transitive | BSD-3-Clause
markupsafe | 3.0.4 | transitive | BSD-3-Clause
mergedeep | 1.3.4 | transitive | MIT License
mkdocs | 1.6.1 | direct | BSD-2-Clause
mkdocs-get-deps | 0.2.2 | transitive | MIT
mkdocs-macros-plugin | 1.5.0 | direct | MIT License
mkdocs-material | 9.8.0 | direct | MIT
mkdocs-material-extensions | 1.3.1 | transitive | MIT
mkdocs-minify-plugin | 0.8.0 | direct | MIT License
packaging | 26.3 | direct | Apache-2.0 OR BSD-2-Clause
paginate | 0.5.7 | transitive | MIT License
pathspec | 1.1.1 | transitive | Mozilla Public License 2.0 (MPL 2.0)
pip | 26.2.2 | direct | MIT
platformdirs | 4.13.5 | transitive | MIT
pygments | 2.21.0 | transitive | BSD-2-Clause
pymdown-extensions | 12.3 | transitive | MIT
python-dateutil | 3.0.0 | transitive | BSD License / Apache Software License
pyyaml | 6.0.3 | transitive | MIT License
pyyaml-env-tag | 1.1 | transitive | MIT
requests | 2.34.2 | transitive | Apache Software License
setuptools | 84.2.1 | direct | MIT
six | 1.17.0 | transitive | MIT License
super-collections | 0.6.2 | transitive | MIT License
termcolor | 3.3.0 | transitive | MIT
tzdata | 2026.5 | transitive | Apache-2.0
urllib3 | 2.8.0 | transitive | MIT
watchdog | 6.0.0 | transitive | Apache Software License
wheel | 0.48.0 | direct | MIT
```

</details>
