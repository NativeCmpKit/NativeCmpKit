# BUILD-007 dependency SBOM and owner-approved dispositions — 2026-12-04

Implementation branch: `t3/build-007-dependency-sbom-signoff`, based on
`29984d6eef1ff53d33d43f259b4f7babdb7a6ca6`. Results below bind the changed
dependency bytes through their hashes, rather than claiming the baseline commit
already contains the changes. This is TASK-105 evidence for
[issue #40](https://github.com/NativeCmpKit/NativeCmpKit/issues/40).

**Owner approval is complete.** On 2026-12-04 the owner explicitly approved the
dependency/workflow trust review and authorized compatible upgrades and technical
decisions about documented residual risks, including the previously accepted
`org.sonatype.oss:oss-parent:4` uncertainty. The lead subsequently authorized the
additional exact `url` manifest pin change after the fresh scan found its advisory.

**The final merged-source five-host replay remains a lead-owned acceptance step.**
The lead confirmed it will dispatch that replay before closing #40. This worker
did not dispatch CI, change an issue, push, publish, sign, or deploy. Neither owner
approval nor the prior run below is a substitute for that new run. Ordinary KGP
task enforcement, independent release-consumer SBOMs, publisher signatures for
every input, and runtime reachability are not established by the source inventory
or raw Yarn install results in this document.

## Six approved review areas

The checks below record approved dispositions and the evidence actually obtained;
they do not turn an unexecuted verification into a pass. The original dated
[trust review](dependency-trust-review-20261203.md) and
[triage](dependency-advisory-triage-20261203.md) remain historical evidence.

- [x] **Publisher provenance:** owner-approved use of the documented publisher-repository/immutable-commit trust model. Fresh exact-download matches, the unsigned Kotlin Karma commit and remaining signature/SDK coverage limits are recorded below.
- [x] **Strict SHA-256 dependency verification:** current root/standalone policy checks pass; the prior five-host evidence is bound below, with its six-artifact difference explicitly retained pending the final replay.
- [x] **Maven license dispositions:** accept the eight identified declarations and retain `oss-parent:4` with the previously approved exact-version grant uncertainty. The parent is POM-only test metadata through Robolectric/sqlite4java; approval does not manufacture a missing historical grant or replace bundled-binary notices.
- [x] **SBOM:** generate and validate the reproducible [CycloneDX 1.5 inventory](sbom-20261204.cdx.json). Its eight inputs, artifact relationships, known lock edges, and explicit incomplete-composition boundary are recorded below.
- [x] **Security advisories:** remediate rustix and URL, and exercise the owner's delegated technical authority to retain the specifically documented upstream-owned build/test dependencies and zbus maintenance notices. Retention is risk acceptance for the current development/verification scope, not a claim of zero vulnerabilities or a blanket future-version approval.
- [x] **Workflow trust and permissions:** 154/154 local source-policy checks and 155/155 source plus live repository-policy checks pass. The selected 11-reference SHA allowlist, required SHA pinning, read-only default token and disabled workflow PR approval were observed without changing policy.

## Compatible native fixes and tests

`cargo update -p rustix --precise 1.1.6` resolved successfully against crates.io
(exit 0), changing only that package's version/checksum. The first bare `cargo`
attempt exited 127 because the toolchain directory was absent from PATH; using
the installed `/root/.cargo/bin` resolved it without installing another toolchain.

After the fresh scan identified `RUSTSEC-2026-0592`, the authorized manifest edit
changed `url = "=2.5.8"` to `url = "=2.5.9"`.
`cargo update -p url --precise 2.5.9` exited 0 and also selected the compatible
`form_urlencoded 1.2.3` dependency. No unrelated lock packages changed. All three
crate archives were freshly downloaded from `https://static.crates.io/crates/`
and matched Cargo's recorded SHA-256 (3/3). These are authenticated registry
consistency checks, not publisher signatures.

| Package | Before | After | Result |
|---|---|---|---|
| `rustix` | `1.1.5` | `1.1.6` | `RUSTSEC-2026-0486` no longer matches; exact OSV response `{}`. |
| `url` | `2.5.8` | `2.5.9` | `RUSTSEC-2026-0592` no longer matches; exact OSV response `{}`. |
| `form_urlencoded` | `1.2.2` | `1.2.3` | URL resolution's compatible transitive patch; exact OSV response `{}`. |

The URL advisory concerns recursive `Url::origin()` on nested `blob:` URLs.
Picker's portal path calls `Url::parse(...).to_file_path()` and rejects non-file
selections; no `origin()` call was found there. The patch was adopted anyway,
without relying on that source observation to excuse retaining the vulnerable pin.

Final Linux x64 native results used Rust/Cargo **1.98.0**, JDK 17, one Cargo worker,
disabled incremental compilation and debug information, and `vps-build`'s light
profile. Before starting Cargo, the commands required at least **8 GiB free disk**
and **9 GiB MemAvailable**, preserving the project's 6 GiB memory reserve alongside
the light profile's 3 GiB reservation. The initial Share admission using a 4 GiB
reservation timed out with exit **75**, running **zero tests**. The later admitted
light-profile run is the accepted result. Initial disk admission was also deferred
until the lead restored capacity; no shared caches were cleared by this worker.

| Final command within its native crate | Exit | Executed tests | Scope |
|---|---:|---:|---|
| `(cd nativecmpkit-file-picker/native && cargo test --locked)` | 0 | **17 passed, 0 failed, 0 ignored** | Final rustix + URL lock; Linux Rust and embedded JVM/JNI tests. |
| `(cd nativecmpkit-share/native && cargo test --locked)` | 0 | **9 passed, 0 failed, 0 ignored** | Linux Rust tests; Share lock unchanged. |

These runs do not establish an owned desktop/portal cancellation session,
AppKit behavior, Windows JNI behavior, or a packaged consumer result. Share has
47 registry packages and one unpublished root. It contains no `rustix`, and its
47 exact registry versions all returned zero OSV matches.

## SBOM generation and validation

The stdlib-only [generator](../../scripts/dependencies/generate_sbom.py) reads both
Gradle verification policies, both Cargo locks, both project Yarn locks, and the
two documentation locks used by `scripts/docs/verify_locked_environment.py`
(`requirements/docs-linux-py312.lock` and `requirements/docs-build.lock`). Python
3.11+ supplies TOML parsing; verification used Python **3.12.3**. No timestamp,
random UUID, absolute checkout path, network result, or Git HEAD enters its output.

```sh
python3 -B scripts/dependencies/generate_sbom.py --output docs/development/sbom-20261204.cdx.json
python3 -B scripts/dependencies/generate_sbom.py --check --output docs/development/sbom-20261204.cdx.json
python3 -B -m unittest discover -s scripts/dependencies -p 'test_*.py'
```

Generation and byte-for-byte `--check` both exited **0**. Unit discovery passed
**423 tests**, zero failures/errors/skips (402 existing plus 21 new). The new tests
cover canonical npm aliases, Git-vs-registry identity, Cargo multi-version edges,
optional Yarn dependencies, unresolved/duplicate inputs, digest decoding and
conflicts, stale-output rejection without overwrite, deterministic output, OSV
pagination, and rejection of partial/error responses.

| Inventory | Count |
|---|---:|
| Maven coordinate/version components | 1,486 |
| Nested Maven artifact files with individual SHA-256/PURLs | 2,740 |
| Cargo registry components | 179 |
| Unpublished local Cargo roots | 2 |
| npm registry components | 435 |
| Kotlin Karma Git component | 1 |
| Python documentation/build components | 41 |
| Top-level components, including local roots | **2,144** |
| Cargo/Yarn dependency records / edges | **617 / 1,198** |

Maven hashes are attached to their exact nested filenames, including classifiers,
POMs and module metadata, rather than conflated as hashes of one binary. The
standalone 400 entries merge into the root without losing their source scope.
Cargo and Yarn edges represent the union of the locks, including optional and
platform entries; they do not assert that all those edges execute on every host.
The locks do not establish Maven/Python edges, selected Maven variants or complete
release consumers, so the CycloneDX composition is explicitly **incomplete**.
The Git component uses the immutable commit as its version and preserves the
manifest's `6.4.4` separately. Its absent lock archive digest is explicit; a Git
commit is not mislabeled as SHA-256.

The output validated with **zero errors** against the official CycloneDX 1.5
Draft-07 JSON schema at
[`CycloneDX/specification` tag `1.5`](https://raw.githubusercontent.com/CycloneDX/specification/1.5/schema/bom-1.5.schema.json),
SHA-256 `067f7824b08653839ea050ae9e09ca48375eadc2652b0e2a299476e7db90335b`.
This separate validation used disposable `jsonschema==4.25.1`; neither the
generator nor its tests depend on it. SDK/tool distributions and the separately
embedded KGP Wasm graph are declared exclusions of this eight-input SBOM; the
latter is independently enumerated and scanned below. This is a build dependency
inventory, not a distribution-ready release SBOM or third-party-notice bundle.

## Exact-version OSV results

The [scanner](../../scripts/dependencies/scan_sbom_advisories.py) submits exact
ecosystem/name/version queries, canonicalizes scoped npm names, queries the Karma
Git commit independently, excludes unpublished roots, and follows pagination.
Missing/error responses fail rather than becoming zero-advisory results.

```sh
python3 -B scripts/dependencies/scan_sbom_advisories.py \
  --sbom docs/development/sbom-20261204.cdx.json \
  --output /tmp/nativecmpkit-task105-final-osv.json
```

Exit **0**, `2026-12-04T11:23:41.144936+00:00` through
`2026-12-04T11:24:07.637541+00:00`. No response required pagination. Distinct IDs
count OSV records, not alias-deduplicated root causes or reachable exploits.

| Ecosystem | Exact versions/commits queried | Matching versions | Advisory/version pairs | Distinct advisory IDs |
|---|---:|---:|---:|---:|
| Maven | 1,486 | 12 | 19 | 14 |
| Cargo | 179 | 3 | 3 | 3 |
| npm project locks | 435 | 12 | 17 | 15 |
| Karma Git commit | 1 | 0 | 0 | 0 |
| Python | 41 | 0 | 0 | 0 |
| **Eight-input SBOM total** | **2,142** | **27** | **39** | **32** |

The three Cargo matches are RustSec **informational unmaintained** notices,
not newly identified memory-safety or denial-of-service defects: `zbus_names
4.3.5` (`RUSTSEC-2026-0371`), `zvariant 5.15.1` (`RUSTSEC-2026-0370`) and
`zvariant_derive 5.15.1` (`RUSTSEC-2026-0372`). They enter Picker through exact
`zbus = "=5.19.0"`; name/wire types execute in the Linux portal path, while
derive macros execute at build time. No standalone patched release clears these
notices. Upstream's migration is **zbus 6**, a major API change. Under the owner's
authorized residual-risk decision, retain the tested zbus 5 line and schedule a
separate portal/API migration; do not call it a range-compatible lock patch.

`cross-spawn 7.0.6` also gained `GHSA-m6qr-m48x-3xhh` since the historical table.
It affects Windows `cmd.exe` argument quoting for backslashes before quotes; the
fixed release is `7.1.0`, also covering the earlier report. It remains in the
Mocha/Webpack build/test graph and the embedded graph, with no identified route
for untrusted command arguments in the reviewed project configuration. This is
documented risk acceptance, not proof of non-reachability.

### Upstream-owned selections and compatible-upgrade disposition

The detailed original paths/severities in the
[2026-12-03 triage](dependency-advisory-triage-20261203.md) still apply to the
unchanged Maven and project npm selections. The owner-authorized decision is to
retain those specific build/test versions while preserving strict verification
and toolchain compatibility, rather than applying untested global overrides.
Exact fixed-release candidate metadata was rechecked at Maven Central/npm:
**19/19 requests returned HTTP 200** (nine Maven POMs and ten npm versions).
Availability alone does not establish compatibility.

| Owning configuration | Exact retained findings and candidate | Technical disposition / residual risk |
|---|---|---|
| AGP 9.4.0 / lint 32.4.0 | Guava `33.4.0-jre` → `33.7.2-jre`; Commons Lang `3.16.0` → `3.18.0`; HttpClient `4.5.6` → `4.5.13`; jose4j `0.9.5` → `0.9.6`; JDOM `2.0.6` → `2.0.6.1`; Bouncy Castle `1.80.2` → aligned `1.85` | HttpClient/jose4j/JDOM have patch candidates, but tool-owned selections and companion modules need Android/lint/Bundletool/Jetifier verification and new strict artifact pins. Certificate parsing and build-input processing remain possible. No direct runtime consumer selection was seen in the recorded five-host graph. |
| KGP 2.4.20 Swift export and crypto tooling | OpenTelemetry API `1.41.0` → `1.67.0`; BC provider `1.84` → aligned `1.85` | No `1.41.x` fix; use a verified KGP tooling update/alignment, including macOS Swift export. Retain current pins with the documented parser/certificate scope. |
| Gradle 9.7.1 Kotlin DSL 6.7.3, standalone convention build | KGP `2.4.0` → `2.4.20` | Root KGP is already fixed; Gradle-owned standalone selection is separate. Retain pending coordinated Gradle/Kotlin DSL verification; do not trust arbitrary build-cache producers. |
| Robolectric 4.16.1 Android host tests | Guava `33.4.8-jre` → `33.7.2-jre`; BC `1.81` → aligned `1.85` | BC `1.81.1` alone does not clear all provider reports. Retain controlled host-test fixtures pending a tested parent/aligned upgrade. This is host-test, not Android device, scope. |
| Mocha 11.7.6 / Webpack JS tests | `cross-spawn 7.0.6` → `7.1.0`; `diff 7.0.0` → `8.0.3`; `glob 10.5.0` → `13.0.7`; `minimatch 9.0.9` → `11.0.8`; `serialize-javascript 6.0.2` → `7.1.3` | Cross-spawn is range-compatible; the other fixes cross parent major ranges. Retain the frozen graph until Windows command handling/browser tests and the owning tool changes are verified. |
| Kotlin Karma fork / Socket.IO | `engine.io 6.6.11` → `6.6.12`; `follow-redirects 1.16.1` → `1.16.2`; `ws 8.21.3` → `8.23.0` | The first two patches fit existing ranges; Engine.IO's `~8.21.0` does not admit the fixed ws. A partial patch would not clear the test-server socket risk. Retain pending tested parent-range/lock updates. Test-server peer access remains the relevant exposure. |
| Webpack Dev Server / minification | `http-proxy-middleware 4.2.1` → `4.2.2`; `terser 5.51.2` → `5.51.3`; `ws 8.22.0` → `8.23.0` | In-range candidates exist. Frozen lock regeneration and dev-server/source-map assertions are required; no npm lock/source ownership or browser CI changes were made in this task. |
| Ktor 3.5.2 Showcase npm request | exact `ws 8.20.1` → `8.23.0` | It is an exact sample/test request, not an in-range transitive update. Browser uses its native WebSocket; Node transport can be exposed to untrusted peers. Retain with that conditional runtime risk, pending Ktor/sample integration verification. No blanket “build-only” label is applied to this row. |
| KGP 2.4.20 embedded Wasm tooling | 32 matching versions / 67 IDs, detailed below | KGP owns the embedded lock. Replacing its JAR/resource would break the verified artifact identity. Retain as build/test tooling pending a verified KGP upgrade or separately reviewed tooling override; fresh installation is not advisory clearance. |

## Karma provenance and empty package-cache checks

Fresh GitHub API observations establish that `Kotlin/karma` is a fork of
`karma-runner/karma`; tag `6.4.5` points to
`239a8fc984584f0d96b1dd750e7a5e2c79da93a6`. Comparing against upstream `v6.4.4`
reports **one commit ahead, zero behind, one changed file (`lib/server.js`)**.
The change buffers incoming sockets between port binding and HTTP-server startup;
it is not a dependency/security backport series. The commit is **unsigned**
(`verification.verified=false`, reason `unsigned`). The archive manifest remains
`karma 6.4.4`, MIT, with the upstream repository field.

The exact [codeload archive](https://codeload.github.com/Kotlin/karma/tar.gz/239a8fc984584f0d96b1dd750e7a5e2c79da93a6)
was downloaded again: **2,375,296 bytes**, SHA-256
`59a8552439d86922c334eaa5ab35fc30a9341d6bcbd1d03fb6fa4b1a5ab08c70`, matching
the historical observation. Its LICENSE SHA-256 is
`1bd84faf849e97d9e3398293b2eaa8bbb5b4e6346e1e620c043734e6453ee7a9`.
The owner-authorized provenance disposition accepts the repository/commit/archive
binding with the unsigned-commit and absent lock-SRI limitations. No signed
publisher attestation is claimed. OSV returned no match for that Git commit;
its registry dependencies remain separately scanned and affected as listed.

KGP's installed `kotlin-gradle-plugin-2.4.20-gradle96.jar` matched the tracked
SHA-256 `6f49688f2c6715d60f5dc52d4c1ada992ce4bed6053d1bd6e579c9392d7ba0ed`.
Reading `org/jetbrains/kotlin/gradle/targets/js/yarn/yarn.lock` directly from that
JAR produced **160,311 bytes**, SHA-256
`52abe46477f1343005d5059baa218042f7555e03060f2a7f0f39645dfb996dcb`, matching
the archived cold-tooling input. Parsing yielded **489 lock stanzas**, **485
distinct registry versions plus the Git fork**, and **801 dependency edges**.
The project Wasm lock contains only two stanzas; it cannot stand in for this graph.

Each fixture used an empty package cache and empty `node_modules`, pinned Node
**24.16.0** and Yarn **1.22.22**, and the following exact argument pattern from
the fixture directory (the memory option bounds Node's heap):

```sh
/root/.gradle/nodejs/node-v24.16.0-linux-x64/bin/node --max-old-space-size=384 \
  /root/.gradle/yarn/yarn-v1.22.22/bin/yarn.js install \
  --cache-folder "$PWD/cache" --frozen-lockfile --ignore-scripts \
  --non-interactive --network-timeout 25000 --network-concurrency 3 --no-default-rc
```

| Fixture | Manifest input | Exit | Unchanged inputs | Elapsed |
|---|---|---:|---|---:|
| JS | `evidence/build/yarn-materialization-003/js/manifests` read from baseline Git objects | 0 | 63/63 manifests, project JS lock | 28.007 s |
| Wasm project | `evidence/build/yarn-materialization-003/wasm/manifests` from baseline Git objects | 0 | 61/61 manifests, project Wasm lock | 2.001 s |
| Embedded Wasm tooling | archived `evidence/wasm-tooling-001/generated/package.json`, exact JAR lock | 0 | 1/1 manifest, embedded lock | 31.007 s |

These are raw Yarn installs using archived manifests, **zero executed library
tests**. They do not claim newly generated current KGP manifests or an empty
Gradle/tool-distribution cache. The owned fixture directories were removed after
the checks; source archives, source locks and shared caches were preserved.
Ordinary KGP `KotlinNpmInstallTask`/`KotlinToolingSetupTask` enforcement remains a
separate integration concern: the archived bytecode review found distinct task
APIs and no automatic `--frozen-lockfile`. Accept that documented limitation in
the present trust disposition; do not describe the raw installs as closing it.

## Prior strict five-host evidence and final-replay boundary

Read-only GitHub API checks confirm
[run 47224828051, attempt 1](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/47224828051)
completed successfully at `9e0fe5aef810e85c328b8ee39cfc35006d89df90`.
The five verification host jobs passed; `sf-symbols-export` and `merge` were
skipped and supply zero executed tests.

| Host | Job | Artifact ID / name |
|---|---:|---|
| Linux x64 | 144676269094 | 15782494421 / `dependency-verify-1-linux-x64` |
| Linux arm64 | 144679736769 | 15785265253 / `dependency-verify-1-linux-arm64` |
| macOS x64 | 144684073526 | 15785534852 / `dependency-verify-1-macos-x64` |
| macOS arm64 | 144694633326 | 15785319119 / `dependency-verify-1-macos-arm64` |
| Windows x64 | 144701270977 | 15787194675 / `dependency-verify-1-windows-x64` |

That revision's root policy has **2,734** artifact records and SHA-256
`75b4c78cb8993d0c49488c647a10e6482bdd2f927fdaff58dab50cd4b74a1688`.
The implementation baseline already has **2,740**, SHA-256
`c3802bf08ebddc35bc3de8219e886018e6259a143196b365b24cf4d75ca39f98`:
**six additions, zero removals, zero changed existing hashes**. The additions are
the `1.9.2` `.module` files for `androidx.compose.ui:ui-{geometry,graphics,text,
unit,util}-android` and `org.jetbrains.kotlin:kotlin-stdlib-common:1.5.21`'s POM.
Fresh exact Google Maven/Central downloads matched all **6/6** hashes. The
standalone policy remains **400** records with SHA-256
`dcec7e5b7f3372a1c64b460b24ec720741047d23d1162fe6c8ee957e5413840b`.

Neither Gradle XML was modified by TASK-105. The earlier 5/5-host result remains
valid for its revision, but cannot certify this newer metadata, native lock or
merged application source. A final replay and any issue closure belong to the
lead. This document makes no publication-readiness claim.

## Verification receipt

| Command | Exit | Count / result |
|---|---:|---|
| `cargo update -p rustix --precise 1.1.6` in Picker native | 0 | One package updated. |
| `cargo update -p url --precise 2.5.9` in Picker native | 0 | URL and form_urlencoded updated. |
| `(cd nativecmpkit-file-picker/native && cargo test --locked)` | 0 | 17/17 final native host tests. |
| `(cd nativecmpkit-share/native && cargo test --locked)` | 0 | 9/9 native host tests. |
| `python3 -B scripts/dependencies/check_metadata.py --source .` | 0 | 2,740 root + 400 standalone artifact records; exact subset, no conflicts. |
| `python3 -B scripts/dependencies/generate_sbom.py --check --output docs/development/sbom-20261204.cdx.json` | 0 | Deterministic bytes; 2,144 top-level components and 2,740 artifact children. |
| `python3 -B -m unittest discover -s scripts/dependencies -p 'test_*.py'` | 0 | 423/423 tests, 0 failures/errors/skips. |
| `python3 -B scripts/migration/verify_migration.py --workflow-source-only` | 0 | 154/154 checks. |
| `python3 -B scripts/migration/verify_migration.py --actions-policy` | 0 | 155/155 checks, including live read-only token/selected SHA policy. |
| `sha256sum scripts/dependencies/integrity_model.py` | 0 | Unchanged `d58e953d7f94790ee59f8368d7773a9a90f9b526b05470778816a72073cb70fd`. |
| `git diff --check` | 0 | No whitespace errors. |

The two final native invocations used `PATH=/root/.cargo/bin:$PATH`,
`JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64`, `CARGO_BUILD_JOBS=1`,
`CARGO_INCREMENTAL=0`, `CARGO_PROFILE_DEV_DEBUG=0`, and
`CARGO_PROFILE_TEST_DEBUG=0`. Their gate commands were respectively
`vps-build run --profile light --label nativecmpkit-task105-picker-final --max-wait 900`
and `vps-build run --profile light --label nativecmpkit-task105-share --max-wait 900`.
Both executed this exact shell payload in their native directory:

```sh
bash -c 'python3 -B -c "import shutil; from pathlib import Path; assert shutil.disk_usage(Path.cwd()).free >= 8*1024**3; assert int(next(x.split()[1] for x in Path(\"/proc/meminfo\").read_text().splitlines() if x.startswith(\"MemAvailable:\")))*1024 >= 9*1024**3" && cargo test --locked'
```

Native `target/` directories created by these tests and the cold-install fixtures
were removed after the commands exited. No original evidence or shared cache was
deleted. New evidence tables below bind the source inputs and exact advisory
matches; historical receipt bytes were not rewritten.

## Input and receipt hash bindings

| Input | SHA-256 |
|---|---|
| `convention-plugins/gradle/verification-metadata.xml` | `dcec7e5b7f3372a1c64b460b24ec720741047d23d1162fe6c8ee957e5413840b` |
| `gradle/verification-metadata.xml` | `c3802bf08ebddc35bc3de8219e886018e6259a143196b365b24cf4d75ca39f98` |
| `kotlin-js-store/wasm/yarn.lock` | `adbdd5139676ebe26c65c09bb79e2b0c5c5928e971cfb015eba5086d9283d96c` |
| `kotlin-js-store/yarn.lock` | `ac890dfd9bcdd1828ce08b597d1d41ce80570f4867a45bda46b8af5126e9a245` |
| `nativecmpkit-file-picker/native/Cargo.lock` | `f4095e09a46757f866e51519b102d44d9404bcbb8e16582f2295297fed89273b` |
| `nativecmpkit-share/native/Cargo.lock` | `0bb3bb664076dda2133870fb4f2f5abb2c6f0dc7d266437f3a097813b4fbf5e8` |
| `requirements/docs-build.lock` | `26a2ab393ded7c27e8ca7307370d9f84497832e9175238515960f628cfac29a7` |
| `requirements/docs-linux-py312.lock` | `4ccb22efa3cfff6295ab48938576fd4bf9cbb57661bc1c52982da71152bc50b8` |
| `nativecmpkit-file-picker/native/Cargo.toml` | `61789fa3d5e683ea25cc0faea4d93fa89fdff2115f6471bc3ddbea2d5df95081` |
| `scripts/dependencies/generate_sbom.py` | `aa09fd58bc525b43d2ed5d3d9ea347ad79a0ba163156c81434fe865207b5db8c` |
| `scripts/dependencies/scan_sbom_advisories.py` | `94eebc7b104985ecf065ead9eb81c50c0fc2c89f97c2e8db4484bcf6faa00281` |
| `docs/development/sbom-20261204.cdx.json` | `4a0e0c0a6efb4df475f9b7ca7c01b86c6221b0ddbe700264826d7b704d22fab6` |

The following raw machine receipts were retained in the task-owned local `/tmp/nativecmpkit-task105-*` files for lead integration; these hashes identify those observations, not portable URLs or additional acceptance claims. The compact matching-version results are retained below in this document.

| Receipt basename | SHA-256 |
|---|---|
| `nativecmpkit-task105-upgrade-candidates.json` | `967b0e025c7dad5646e124aceee217a489ea20f7b7e3f4165c07ef9ef7f50aec` |
| `nativecmpkit-task105-final-osv.json` | `387d7ce24ab8bc041a1879a8b7e65fe06f5cc2c7197bc18714e96f5361aecf37` |
| `nativecmpkit-task105-wasm-osv.json` | `7d3145ae8a861fd599bbac4f8bf45ee975df23e8849baa1707d9d99eae45884f` |
| `nativecmpkit-task105-osv-records.json` | `32661fb2989db15f619b853d30c1c4fef0bcc9d9d710fd4fe821e736603c5615` |
| `nativecmpkit-task105-wasm-osv-records.json` | `1398e418d1decdfe1f7d25c26b67e375081be6b6418867c57282d2687ff64544` |
| `nativecmpkit-task105-karma-provenance.json` | `0c8ead779ff93befcf1ef6a66f3d0cf28b11e0cce22721202b8014537828f0d3` |
| `nativecmpkit-task105-crate-provenance.json` | `6ae0e9163c00cc5552d28652d9181e1abc254c7c4c12e6ca0a89e5678aabdb64` |
| `nativecmpkit-task105-additive-metadata.json` | `de0c97c613ee710481848a9ef9b8b1a2824ba654c2555f2b3f5467842f9efa19` |
| `nativecmpkit-task105-cold-yarn-receipt.json` | `e33c5e8487cd8c4e04decaa509fb0fb52cc27ddc39c4e20aac407330caad44a1` |
| `nativecmpkit-task105-workflows.json` | `ba932e9fd185bd5f6fa3d3e5f0ea76517ff98e7ef8f4fa97f0cc949b3211014c` |
| `nativecmpkit-task105-actions-policy.json` | `89e301a2eca9bacada4b3e5977ca8aabc19d61d814fe090644c51a908c5aeec3` |
| `nativecmpkit-task105-picker-final-test.log` | `29a941d140524df951f2b47c6ee33a903ce6aa9fa12bcf34fb7a6121b5390152` |
| `nativecmpkit-task105-share-test-2.log` | `f8e775eb4fca5bfd8ee460d387f829ce6515ef1bb7921fcb50ca6f4f467f16e2` |
| `nativecmpkit-task105-python-final-tests.log` | `7f6d9c349bb06b0ff1d9a015fb306cd7f8dd3b7ea1eebbda219d7e1c8919f559` |

## Current SBOM matching versions

All 27 matching components from the final exact-version scan are listed here; the remaining 2,115 queried registry versions/commits returned no matches. The Cargo rows are the three informational maintenance notices described above. Maven/npm disposition and exposure follow the tables above and the historical detailed triage.

| Exact component | Returned OSV IDs |
|---|---|
| `pkg:cargo/zbus_names@4.3.5` | [RUSTSEC-2026-0371](https://osv.dev/vulnerability/RUSTSEC-2026-0371) |
| `pkg:cargo/zvariant@5.15.1` | [RUSTSEC-2026-0370](https://osv.dev/vulnerability/RUSTSEC-2026-0370) |
| `pkg:cargo/zvariant_derive@5.15.1` | [RUSTSEC-2026-0372](https://osv.dev/vulnerability/RUSTSEC-2026-0372) |
| `pkg:maven/com.google.guava/guava@33.4.0-jre` | [GHSA-xxph-c9ww-hj94](https://osv.dev/vulnerability/GHSA-xxph-c9ww-hj94) |
| `pkg:maven/com.google.guava/guava@33.4.8-jre` | [GHSA-xxph-c9ww-hj94](https://osv.dev/vulnerability/GHSA-xxph-c9ww-hj94) |
| `pkg:maven/io.opentelemetry/opentelemetry-api@1.41.0` | [GHSA-ccrj-gw8r-854m](https://osv.dev/vulnerability/GHSA-ccrj-gw8r-854m), [GHSA-rcgg-9c38-7xpx](https://osv.dev/vulnerability/GHSA-rcgg-9c38-7xpx) |
| `pkg:maven/org.apache.commons/commons-lang3@3.16.0` | [GHSA-j288-q9x7-2f5v](https://osv.dev/vulnerability/GHSA-j288-q9x7-2f5v) |
| `pkg:maven/org.apache.httpcomponents/httpclient@4.5.6` | [GHSA-7r82-7xv7-xcpj](https://osv.dev/vulnerability/GHSA-7r82-7xv7-xcpj) |
| `pkg:maven/org.bitbucket.b_c/jose4j@0.9.5` | [GHSA-3677-xxcr-wjqv](https://osv.dev/vulnerability/GHSA-3677-xxcr-wjqv) |
| `pkg:maven/org.bouncycastle/bcpkix-jdk18on@1.80.2` | [GHSA-wg6q-6289-32hp](https://osv.dev/vulnerability/GHSA-wg6q-6289-32hp) |
| `pkg:maven/org.bouncycastle/bcprov-jdk18on@1.80.2` | [GHSA-9pwp-9qqc-pr26](https://osv.dev/vulnerability/GHSA-9pwp-9qqc-pr26), [GHSA-qp49-qgx5-5m26](https://osv.dev/vulnerability/GHSA-qp49-qgx5-5m26) |
| `pkg:maven/org.bouncycastle/bcprov-jdk18on@1.81` | [GHSA-574f-3g2m-x479](https://osv.dev/vulnerability/GHSA-574f-3g2m-x479), [GHSA-9pwp-9qqc-pr26](https://osv.dev/vulnerability/GHSA-9pwp-9qqc-pr26), [GHSA-c3fc-8qff-9hwx](https://osv.dev/vulnerability/GHSA-c3fc-8qff-9hwx), [GHSA-p93r-85wp-75v3](https://osv.dev/vulnerability/GHSA-p93r-85wp-75v3), [GHSA-qp49-qgx5-5m26](https://osv.dev/vulnerability/GHSA-qp49-qgx5-5m26) |
| `pkg:maven/org.bouncycastle/bcprov-jdk18on@1.84` | [GHSA-9pwp-9qqc-pr26](https://osv.dev/vulnerability/GHSA-9pwp-9qqc-pr26), [GHSA-qp49-qgx5-5m26](https://osv.dev/vulnerability/GHSA-qp49-qgx5-5m26) |
| `pkg:maven/org.jdom/jdom2@2.0.6` | [GHSA-2363-cqg2-863c](https://osv.dev/vulnerability/GHSA-2363-cqg2-863c) |
| `pkg:maven/org.jetbrains.kotlin/kotlin-gradle-plugin@2.4.0` | [GHSA-r937-wjx7-w2jp](https://osv.dev/vulnerability/GHSA-r937-wjx7-w2jp) |
| `pkg:npm/cross-spawn@7.0.6` | [GHSA-ghv9-86vm-4v8m](https://osv.dev/vulnerability/GHSA-ghv9-86vm-4v8m), [GHSA-m6qr-m48x-3xhh](https://osv.dev/vulnerability/GHSA-m6qr-m48x-3xhh) |
| `pkg:npm/diff@7.0.0` | [GHSA-73rr-hh4g-fpgx](https://osv.dev/vulnerability/GHSA-73rr-hh4g-fpgx) |
| `pkg:npm/engine.io@6.6.11` | [GHSA-v775-f652-7rv6](https://osv.dev/vulnerability/GHSA-v775-f652-7rv6) |
| `pkg:npm/follow-redirects@1.16.1` | [GHSA-mrwp-f3q8-3g9p](https://osv.dev/vulnerability/GHSA-mrwp-f3q8-3g9p) |
| `pkg:npm/glob@10.5.0` | [GHSA-3g3m-2fjr-6pw4](https://osv.dev/vulnerability/GHSA-3g3m-2fjr-6pw4) |
| `pkg:npm/http-proxy-middleware@4.2.1` | [GHSA-hvp5-3mrg-q5hg](https://osv.dev/vulnerability/GHSA-hvp5-3mrg-q5hg) |
| `pkg:npm/minimatch@9.0.9` | [GHSA-c859-jr93-m5j4](https://osv.dev/vulnerability/GHSA-c859-jr93-m5j4), [GHSA-g3hv-75wg-m249](https://osv.dev/vulnerability/GHSA-g3hv-75wg-m249) |
| `pkg:npm/serialize-javascript@6.0.2` | [GHSA-5c6j-r48x-rmvq](https://osv.dev/vulnerability/GHSA-5c6j-r48x-rmvq), [GHSA-m5mm-p8h7-m29v](https://osv.dev/vulnerability/GHSA-m5mm-p8h7-m29v), [GHSA-qj8w-gfj5-8c6v](https://osv.dev/vulnerability/GHSA-qj8w-gfj5-8c6v) |
| `pkg:npm/terser@5.51.2` | [GHSA-6jpm-p5cq-9q44](https://osv.dev/vulnerability/GHSA-6jpm-p5cq-9q44) |
| `pkg:npm/ws@8.20.1` | [GHSA-37g9-w4hg-h9qr](https://osv.dev/vulnerability/GHSA-37g9-w4hg-h9qr), [GHSA-96hv-2xvq-fx4p](https://osv.dev/vulnerability/GHSA-96hv-2xvq-fx4p) |
| `pkg:npm/ws@8.21.3` | [GHSA-37g9-w4hg-h9qr](https://osv.dev/vulnerability/GHSA-37g9-w4hg-h9qr) |
| `pkg:npm/ws@8.22.0` | [GHSA-37g9-w4hg-h9qr](https://osv.dev/vulnerability/GHSA-37g9-w4hg-h9qr) |

## Embedded Wasm tooling matching versions

A separate exact-version batch ran from `2026-12-04T11:20:19.834489+00:00` to `2026-12-04T11:20:27.501403+00:00`, exit **0**, no pagination: **485 npm versions + one Karma Git commit**, **32 matching versions, 78 advisory/version pairs, 67 distinct IDs**. This graph is separate from the eight-input SBOM; overlaps are not added twice. The combined inventory across both scopes has **2,289 distinct queried identities, 53 matching versions, 106 advisory/version pairs and 84 distinct IDs**.

Every row below belongs to KGP 2.4.20’s embedded build/browser-test tooling, not a newly identified NativeCmpKit library runtime dependency. Retention is the explicit upstream-owned-tooling risk disposition above. Parser/glob/minifier inputs, development HTTP/WebSocket peers, browser-database update inputs, and Windows child-command arguments are the relevant conditional exposure surfaces; this scan does not establish that every affected function executes. The scope-specific package/install checks do not justify marking these advisories fixed.

| Exact embedded component | Returned OSV IDs |
|---|---|
| `pkg:npm/baseline-browser-mapping@2.10.19` | [GHSA-w5vr-8v7q-w6rv](https://osv.dev/vulnerability/GHSA-w5vr-8v7q-w6rv) |
| `pkg:npm/body-parser@1.20.4` | [GHSA-27r3-jxmh-p828](https://osv.dev/vulnerability/GHSA-27r3-jxmh-p828), [GHSA-v422-hmwv-36x6](https://osv.dev/vulnerability/GHSA-v422-hmwv-36x6) |
| `pkg:npm/body-parser@2.3.0` | [GHSA-27r3-jxmh-p828](https://osv.dev/vulnerability/GHSA-27r3-jxmh-p828) |
| `pkg:npm/brace-expansion@1.1.14` | [GHSA-3jxr-9vmj-r5cp](https://osv.dev/vulnerability/GHSA-3jxr-9vmj-r5cp), [GHSA-6j4f-fj2g-mc7p](https://osv.dev/vulnerability/GHSA-6j4f-fj2g-mc7p), [GHSA-mh99-v99m-4gvg](https://osv.dev/vulnerability/GHSA-mh99-v99m-4gvg), [GHSA-q2hr-2g5m-vwhr](https://osv.dev/vulnerability/GHSA-q2hr-2g5m-vwhr), [GHSA-qhr7-859c-m2p7](https://osv.dev/vulnerability/GHSA-qhr7-859c-m2p7), [GHSA-rgw5-rvv9-x895](https://osv.dev/vulnerability/GHSA-rgw5-rvv9-x895) |
| `pkg:npm/brace-expansion@2.1.0` | [GHSA-3jxr-9vmj-r5cp](https://osv.dev/vulnerability/GHSA-3jxr-9vmj-r5cp), [GHSA-6j4f-fj2g-mc7p](https://osv.dev/vulnerability/GHSA-6j4f-fj2g-mc7p), [GHSA-mh99-v99m-4gvg](https://osv.dev/vulnerability/GHSA-mh99-v99m-4gvg), [GHSA-q2hr-2g5m-vwhr](https://osv.dev/vulnerability/GHSA-q2hr-2g5m-vwhr), [GHSA-qhr7-859c-m2p7](https://osv.dev/vulnerability/GHSA-qhr7-859c-m2p7), [GHSA-rgw5-rvv9-x895](https://osv.dev/vulnerability/GHSA-rgw5-rvv9-x895) |
| `pkg:npm/browserslist@4.28.2` | [GHSA-73wf-gq98-2v4g](https://osv.dev/vulnerability/GHSA-73wf-gq98-2v4g), [GHSA-c83g-rgw3-j3cx](https://osv.dev/vulnerability/GHSA-c83g-rgw3-j3cx) |
| `pkg:npm/compression@1.8.1` | [GHSA-vc2v-76pw-4v95](https://osv.dev/vulnerability/GHSA-vc2v-76pw-4v95) |
| `pkg:npm/cross-spawn@7.0.6` | [GHSA-ghv9-86vm-4v8m](https://osv.dev/vulnerability/GHSA-ghv9-86vm-4v8m), [GHSA-m6qr-m48x-3xhh](https://osv.dev/vulnerability/GHSA-m6qr-m48x-3xhh) |
| `pkg:npm/diff@7.0.0` | [GHSA-73rr-hh4g-fpgx](https://osv.dev/vulnerability/GHSA-73rr-hh4g-fpgx) |
| `pkg:npm/engine.io@6.6.8` | [GHSA-2gc4-cqfq-p2gv](https://osv.dev/vulnerability/GHSA-2gc4-cqfq-p2gv), [GHSA-v775-f652-7rv6](https://osv.dev/vulnerability/GHSA-v775-f652-7rv6) |
| `pkg:npm/fast-uri@3.1.4` | [GHSA-333x-w4r6-6crp](https://osv.dev/vulnerability/GHSA-333x-w4r6-6crp), [GHSA-5jgf-p345-68v8](https://osv.dev/vulnerability/GHSA-5jgf-p345-68v8), [GHSA-7p8r-x3mc-p8w7](https://osv.dev/vulnerability/GHSA-7p8r-x3mc-p8w7), [GHSA-f65p-4m7j-42xc](https://osv.dev/vulnerability/GHSA-f65p-4m7j-42xc), [GHSA-fph4-wmhf-6fwf](https://osv.dev/vulnerability/GHSA-fph4-wmhf-6fwf), [GHSA-hrr3-gc8f-f4qj](https://osv.dev/vulnerability/GHSA-hrr3-gc8f-f4qj), [GHSA-jqff-g426-hqxp](https://osv.dev/vulnerability/GHSA-jqff-g426-hqxp), [GHSA-qw65-cvwx-89v3](https://osv.dev/vulnerability/GHSA-qw65-cvwx-89v3), [GHSA-w74x-v6f9-j3xg](https://osv.dev/vulnerability/GHSA-w74x-v6f9-j3xg), [GHSA-wjr9-j795-jxcr](https://osv.dev/vulnerability/GHSA-wjr9-j795-jxcr), [GHSA-xhq7-xmqj-769h](https://osv.dev/vulnerability/GHSA-xhq7-xmqj-769h) |
| `pkg:npm/follow-redirects@1.16.0` | [GHSA-8r9p-f939-6h3c](https://osv.dev/vulnerability/GHSA-8r9p-f939-6h3c), [GHSA-mrwp-f3q8-3g9p](https://osv.dev/vulnerability/GHSA-mrwp-f3q8-3g9p), [GHSA-q3jh-wrc6-jgq8](https://osv.dev/vulnerability/GHSA-q3jh-wrc6-jgq8) |
| `pkg:npm/glob@10.5.0` | [GHSA-3g3m-2fjr-6pw4](https://osv.dev/vulnerability/GHSA-3g3m-2fjr-6pw4) |
| `pkg:npm/http-proxy-middleware@4.2.0` | [GHSA-hvp5-3mrg-q5hg](https://osv.dev/vulnerability/GHSA-hvp5-3mrg-q5hg), [GHSA-vp89-2qrg-8fwc](https://osv.dev/vulnerability/GHSA-vp89-2qrg-8fwc) |
| `pkg:npm/immutable@5.1.5` | [GHSA-v56q-mh7h-f735](https://osv.dev/vulnerability/GHSA-v56q-mh7h-f735), [GHSA-xvcm-6775-5m9r](https://osv.dev/vulnerability/GHSA-xvcm-6775-5m9r) |
| `pkg:npm/js-yaml@4.1.1` | [GHSA-2883-xcg3-v3hh](https://osv.dev/vulnerability/GHSA-2883-xcg3-v3hh), [GHSA-52cp-r559-cp3m](https://osv.dev/vulnerability/GHSA-52cp-r559-cp3m), [GHSA-5p4m-2wfm-xmqj](https://osv.dev/vulnerability/GHSA-5p4m-2wfm-xmqj), [GHSA-h67p-54hq-rp68](https://osv.dev/vulnerability/GHSA-h67p-54hq-rp68) |
| `pkg:npm/launch-editor@2.14.1` | [GHSA-587h-7wmj-h5pm](https://osv.dev/vulnerability/GHSA-587h-7wmj-h5pm), [GHSA-698v-4r3x-3vcv](https://osv.dev/vulnerability/GHSA-698v-4r3x-3vcv), [GHSA-r825-w8mm-5pxw](https://osv.dev/vulnerability/GHSA-r825-w8mm-5pxw) |
| `pkg:npm/minimatch@9.0.9` | [GHSA-c859-jr93-m5j4](https://osv.dev/vulnerability/GHSA-c859-jr93-m5j4), [GHSA-g3hv-75wg-m249](https://osv.dev/vulnerability/GHSA-g3hv-75wg-m249) |
| `pkg:npm/nanoid@3.3.11` | [GHSA-28wg-ghj8-5hjv](https://osv.dev/vulnerability/GHSA-28wg-ghj8-5hjv), [GHSA-2v37-7h3g-55p8](https://osv.dev/vulnerability/GHSA-2v37-7h3g-55p8), [GHSA-xwg4-73v4-xw9w](https://osv.dev/vulnerability/GHSA-xwg4-73v4-xw9w) |
| `pkg:npm/postcss-selector-parser@7.1.1` | [GHSA-rj75-hqrm-r3gf](https://osv.dev/vulnerability/GHSA-rj75-hqrm-r3gf), [GHSA-w9m9-85wc-3x92](https://osv.dev/vulnerability/GHSA-w9m9-85wc-3x92) |
| `pkg:npm/postcss@8.5.14` | [GHSA-fxqj-rqcc-2cmp](https://osv.dev/vulnerability/GHSA-fxqj-rqcc-2cmp), [GHSA-r28c-9q8g-f849](https://osv.dev/vulnerability/GHSA-r28c-9q8g-f849) |
| `pkg:npm/proxy-addr@2.0.7` | [GHSA-jqcg-44mw-7w3h](https://osv.dev/vulnerability/GHSA-jqcg-44mw-7w3h) |
| `pkg:npm/qs@6.14.2` | [GHSA-4mjr-xmp4-gh2g](https://osv.dev/vulnerability/GHSA-4mjr-xmp4-gh2g), [GHSA-6pq8-jhm2-2vcw](https://osv.dev/vulnerability/GHSA-6pq8-jhm2-2vcw), [GHSA-q8mj-m7cp-5q26](https://osv.dev/vulnerability/GHSA-q8mj-m7cp-5q26), [GHSA-x5fp-wj9c-mxmx](https://osv.dev/vulnerability/GHSA-x5fp-wj9c-mxmx) |
| `pkg:npm/qs@6.15.3` | [GHSA-4mjr-xmp4-gh2g](https://osv.dev/vulnerability/GHSA-4mjr-xmp4-gh2g), [GHSA-6pq8-jhm2-2vcw](https://osv.dev/vulnerability/GHSA-6pq8-jhm2-2vcw), [GHSA-x5fp-wj9c-mxmx](https://osv.dev/vulnerability/GHSA-x5fp-wj9c-mxmx) |
| `pkg:npm/serialize-javascript@6.0.2` | [GHSA-5c6j-r48x-rmvq](https://osv.dev/vulnerability/GHSA-5c6j-r48x-rmvq), [GHSA-m5mm-p8h7-m29v](https://osv.dev/vulnerability/GHSA-m5mm-p8h7-m29v), [GHSA-qj8w-gfj5-8c6v](https://osv.dev/vulnerability/GHSA-qj8w-gfj5-8c6v) |
| `pkg:npm/shell-quote@1.9.0` | [GHSA-pqg4-j6r4-53mv](https://osv.dev/vulnerability/GHSA-pqg4-j6r4-53mv) |
| `pkg:npm/socket.io-parser@4.2.6` | [GHSA-2m8v-j782-fhvr](https://osv.dev/vulnerability/GHSA-2m8v-j782-fhvr) |
| `pkg:npm/source-map-js@1.2.1` | [GHSA-68fv-2mgg-jv7q](https://osv.dev/vulnerability/GHSA-68fv-2mgg-jv7q) |
| `pkg:npm/terser@5.46.1` | [GHSA-6jpm-p5cq-9q44](https://osv.dev/vulnerability/GHSA-6jpm-p5cq-9q44) |
| `pkg:npm/webpack-dev-middleware@8.0.3` | [GHSA-g84c-rxfj-3j2c](https://osv.dev/vulnerability/GHSA-g84c-rxfj-3j2c) |
| `pkg:npm/ws@8.20.1` | [GHSA-37g9-w4hg-h9qr](https://osv.dev/vulnerability/GHSA-37g9-w4hg-h9qr), [GHSA-96hv-2xvq-fx4p](https://osv.dev/vulnerability/GHSA-96hv-2xvq-fx4p) |
| `pkg:npm/ws@8.21.0` | [GHSA-37g9-w4hg-h9qr](https://osv.dev/vulnerability/GHSA-37g9-w4hg-h9qr) |
