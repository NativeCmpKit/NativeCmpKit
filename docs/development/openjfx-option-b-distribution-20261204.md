# Issue #64 Option B: adopted OpenJFX distribution preparation

Date: 2026-12-04. Implementation base: `29984d6eef1ff53d33d43f259b4f7babdb7a6ca6`.
Supported desktop dependency: the six
`io.github.apdelrahman1911.nativecmpkit.openjfx:javafx-*:21.0.13.1-nativecmpkit.1`
modules on `linux`, `linux-aarch64`, `mac`, `mac-aarch64`, and `win`.
**Public publication, signing and release are strictly deferred** until explicit
final release authorization. This change supplies the resolver, preparation
pipeline and review record. It does not claim completed five-host artifact
production, signed provenance, binary reproducibility or security clearance.
Issue #64's original acceptance gate remains open.

## Dependency architecture and consumer behavior

`DesktopJavaFx.kt` selects all six host-classified modules together, excludes
stock `org.openjfx` in adopted mode, and rejects unexpected adopted versions.
The library producer keeps `compileOnly` dependencies so its published POM
and module metadata never encode the producer's host classifier. Applications
supply the adopted distribution. Nothing rewrites published library metadata
to embed a private filesystem path.

| Configuration | Result |
| --- | --- |
| `-PnativecmpkitJavaFxRepositoryUrl=https://YOUR-HOST/maven/` | Adopted, HTTPS plus pinned artifact/legal preflight |
| `-PnativecmpkitJavaFxFallbackRepository=stage/repository` (also `file:` URI) | Adopted, local immutable verified snapshot; exact one-host or five-host stage |
| `-PnativecmpkitJavaFxDistribution=adopted` alone | Adopted from Maven Central, once authorized and published |
| No distribution/repository properties, or explicit `stock-prepublication` alone | Visible development compatibility warning; historical `org.openjfx:21.0.13` for offline/strict-verification builds |
| Stock mode with adopted repository, or both repository properties | Configuration error |

There is no network availability probe that silently changes coordinates.
An explicitly adopted build fails on missing artifacts, invalid TLS, notices
or hashes. The temporary stock mode is not a claim of fixed Stop semantics.
Stock remains pinned for historical tests; the six adopted components and all
five hosts are additionally pinned in `gradle/verification-metadata.xml`.

The remote route uses ordinary Maven-coordinate `-notices.zip` attachments.
It verifies their hashes, extracts the requested legal entries and verifies
each against the original notice pins. This works on Central without relying
on unsupported top-level `legal/` URLs. TLS validation remains enabled; HTTP,
redirects and embedded credentials are rejected. Verified snapshots are local
caches only. Pinned snapshots are rechecked on reuse. A combined local stage
checks other-host JARs too, rather than trusting them because this JVM cannot
execute them.

[Application/consumer recipes](../../tests/dependency/javafx-http2-cancellation/DISTRIBUTION.md)
include Gradle and Maven with a configurable HTTPS repository; no private
machine path is required. `distribution_consumer.py` independently compiles
references to six JavaFX APIs with Gradle and optionally Maven, verifies the
actual resolved JAR hashes, and rejects missing/unexpected/stock JARs. Native
regression execution is a separate `fallback_repository.py probe` step.

## Artifacts, source and provenance

The complete repository has **82 pinned files**: 30 classified JARs, six
unclassified placeholder JARs, six POMs, six deterministic notice ZIPs and 34
legal files. The original 76 pins are unchanged; the six ZIP pins append a
Central-compatible carrier for the exact held notices. All 34 notice contents
were rechecked against the pinned upstream source or retained local notice.
POM edges stay exclusively in the adopted group/version. Generated packaging
never changes the classified JAR payloads.

`distribution_packager.py combine` requires five exact host stages. `bundle`
requires all hosts, the matching corresponding-source archive and the five
exact historical receipt ZIPs. Missing bytes fail; there are no placeholder
binaries. Deterministic tar/gzip output fixes member order, modes, owner and
clock fields. Its SHA-256 manifest covers every member. The full archive is
private preparation, not Maven Central publication. Signatures, Central
publication metadata and release approval remain separate work.

Corresponding source is built from the complete Git object tree at OpenJFX
`21.0.13.1+1`, commit `5497f2f46abff58bea405b310fb6c9670686709e`, tree
`da752df02e00bee383a8aa139d6eda2e3fd05e55`. The verifier reconstructs the Git
tree from `ls-tree` and checks every archived blob/mode, including native
WebKit and Media. A manifest alone is insufficient. The archive includes
external Libav/FFmpeg/ICU native sources, three exact patches,
`source-sdk-lock.json`, build/install instructions, `build_linux_x64.sh`,
`verify_source_sdk.py`, support code, and the hosted recipe. Locked compiler
and test materials are recorded by URL/hash. Packaging determinism does not
establish binary build reproducibility.

The checked-in [CycloneDX 1.5 inventory](../../tests/dependency/javafx-http2-cancellation/distribution-manifests/sbom.cdx.json)
covers all 30 module/host artifacts plus 13 named native components. Unknown
host-library versions stay unknown. On a real complete bundle, the generator
also hashes every embedded `.so`, `.dylib` and `.dll` and binds it to the owning
module/classifier. Its composition is deliberately marked **incomplete** until
native host dependencies and reachability are fully reviewed.

The [in-toto/SLSA-style provenance statement](../../tests/dependency/javafx-http2-cancellation/distribution-manifests/provenance.intoto.json)
binds the exact source commit/tree, all three patch digests, source lock,
external material pins, historical run/attempt/job/artifact identities, and
output hashes. It explicitly disclaims signatures and a SLSA level. It is an
unsigned assembly statement from existing receipts, not a forged builder
attestation. Real packaging additionally binds the source archive digest;
`current-build.json` records the new run/revision and observed rebuilt JARs.

### Historical hosted receipts, freshly downloaded and hash-checked

| Classifier | Run / attempt / job | Artifact | Archive SHA-256 |
| --- | --- | --- | --- |
| `linux` | 46234408524 / 1 / 141257149169 | [15307571342](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46234408524/artifacts/15307571342) | `d00c2530b09016e6b76161c59c737fba902ee06ebb4f18a787a52da12d8a39a8` |
| `linux-aarch64` | 46255812825 / 1 / 141324053900 | [15316275200](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46255812825/artifacts/15316275200) | `323e2febc14fbf23122f0800f6b8613939e24ce927673a6de34f1642d6d4104c` |
| `mac` | 46296045109 / 1 / 141450157452 | [15332822126](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46296045109/artifacts/15332822126) | `43334c2b0f5a08705506d4f1ec26cc46a0fcf0035eddf3c81988879484dbc3f2` |
| `mac-aarch64` | 46279064473 / 1 / 141396867404 | [15323206044](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46279064473/artifacts/15323206044) | `0c564eed837505b61722d360165438d659cc5c62912752e169f9c5991d01d4d3` |
| `win` | 46388718224 / 1 / 141745512654 | [15375791436](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46388718224/artifacts/15375791436) | `0b5154557198638d15be24282abd520619218308c73e2ef9dc52c9a5f7abcedd` |

### Exact classified artifact SHA-256s

Version is `21.0.13.1-nativecmpkit.1` for every row.

| Host | Module | SHA-256 |
| --- | --- | --- |
| `linux` | `javafx-base` | `9bef4e778e26caf014dd1bb257400e24e676c078f5aab54862c9670e1e96999c` |
| `linux` | `javafx-graphics` | `81f690b0a19ae6ade019e17aa1c5e7814930c5fc9543d721eb94f6d138143f48` |
| `linux` | `javafx-controls` | `b430328e5cbc92e955656fb3dda2e77ad021bb48b1ba025edb78570562a3595b` |
| `linux` | `javafx-media` | `e8bd8cf3ee12f06697fda8a57d446a6472a711b67354e0530a66cad33be060a6` |
| `linux` | `javafx-web` | `bc14f7d9dd5fd4573b9376fc50de19583ebf57114da2203e168a7f356d403621` |
| `linux` | `javafx-swing` | `6eb72178c27a6aa835adae2ca6d7ff0335c7bd80ca6af49af5b9b32d2fdbc019` |
| `linux-aarch64` | `javafx-base` | `9bef4e778e26caf014dd1bb257400e24e676c078f5aab54862c9670e1e96999c` |
| `linux-aarch64` | `javafx-graphics` | `f7413f3541e509ee72b7fffbd8d0bd1b472777d4973c6e3e53e4cea41c3b8c84` |
| `linux-aarch64` | `javafx-controls` | `7e197162bd951d1c321251ee8c5832346ea1a7205ba99c2c0052af92a190c0cb` |
| `linux-aarch64` | `javafx-media` | `95f69da379d022aebad4d283be05dc2113888787871ccda1d3173f2a0f05d13f` |
| `linux-aarch64` | `javafx-web` | `491893c781ba2f3892935decf84b0fc64bcbf339b00f12a4751fe34a917db93a` |
| `linux-aarch64` | `javafx-swing` | `6eb72178c27a6aa835adae2ca6d7ff0335c7bd80ca6af49af5b9b32d2fdbc019` |
| `mac` | `javafx-base` | `ec5d6a0b74895437999696420bbec1689774a7a70aba589d87bd57dadb18bd1b` |
| `mac` | `javafx-graphics` | `44cdf2b79d2ab97f091e92d138707a93860ad4a26523a316bc195c0d45de6f05` |
| `mac` | `javafx-controls` | `530280da5d18fe00ff8d5962c7ee92d066524b1d84058507296f9bd15a255290` |
| `mac` | `javafx-media` | `2ee1844d5011f1c2f94e7d95fabdc9055322b72c87ffb45e4020566966db0621` |
| `mac` | `javafx-web` | `d7cca7b8e3e8711d872dcf0fa7ab5482e69763822dd5b08d9e047f18c0704fbf` |
| `mac` | `javafx-swing` | `8d2cd1d7b77b49e459034c4a8e2035922e3a7fe07c3bb002e68408c17586731a` |
| `mac-aarch64` | `javafx-base` | `9bef4e778e26caf014dd1bb257400e24e676c078f5aab54862c9670e1e96999c` |
| `mac-aarch64` | `javafx-graphics` | `48bf97aaa172379a2fd9accb1e70539f6c2dba6e2550ddd80d61de3be95acc0e` |
| `mac-aarch64` | `javafx-controls` | `05aae0adea039b3a069547b4a79e1025bfbb312c945204f9c047e5c5d5104bbd` |
| `mac-aarch64` | `javafx-media` | `a350f32172a6347c6a095d4f62a61e8ce7f7026279df248f5adbb7245906984a` |
| `mac-aarch64` | `javafx-web` | `79dbd1ed5a3707e97863c2a52a1acc59a2dc98122f12488e5163e25530704bc3` |
| `mac-aarch64` | `javafx-swing` | `6eb72178c27a6aa835adae2ca6d7ff0335c7bd80ca6af49af5b9b32d2fdbc019` |
| `win` | `javafx-base` | `ec5d6a0b74895437999696420bbec1689774a7a70aba589d87bd57dadb18bd1b` |
| `win` | `javafx-graphics` | `5d828cbc4ba88957019cd4c2f9867dc87214e4e8ebaadfb7cdec0216c3cea692` |
| `win` | `javafx-controls` | `54b0e388550aa9e944321649365e618ac5b70ee6cae42e4451c4bd936372c318` |
| `win` | `javafx-media` | `b69ffc6270768bc3659834b196e7366302166085468dcbee6177f476e356ec59` |
| `win` | `javafx-web` | `c77660cd593a8a5c92d3e9a5ec5cbcf2e52bc86b51c1ed9f227c214af7a71de5` |
| `win` | `javafx-swing` | `8d2cd1d7b77b49e459034c4a8e2035922e3a7fe07c3bb002e68408c17586731a` |

These artifacts intentionally contain receipts, not the original six JARs.
No exact binary stage is retained on this machine. Rebuilds therefore must
match the held pins or stop for review; a changed binary requires a distinct
reviewed candidate/version, not silently updated acceptance evidence.

## GPLv2 + Classpath Exception and additional licenses

| Obligation/preparation | Evidence and remaining gate |
| --- | --- |
| Retain license/exception and modification attribution | `LICENSE-GPLv2-Classpath.txt`, `ADDITIONAL_LICENSE_INFO`, `ASSEMBLY_EXCEPTION`, original `NOTICE.md`, root notices; retained inputs unchanged |
| All six module notices | 34 exact legal files; six deterministic classifier ZIPs; per-module directories in the complete bundle |
| Complete corresponding source | Builder/verifier includes complete Java/native tree, patches, external native source archives, interfaces and build/install scripts; actual source bundle produced by hosted job is still pending |
| WebKit/Media and system dependencies | Preserve complete WebKit and GStreamer/GLib LGPL/BSD and other license texts; review relinking, replacement, source access and installer carriage for each shipped application |
| Matching archive and binary identity | Pin verification and source-tree checks fail closed; actual five-host bundle not yet assembled |
| Public distribution | No upload, signing, release or approval performed; final compliance review and authorization still required |

The Classpath Exception is not a blanket exception for every bundled native
component. NativeCmpKit's Apache-2.0 license does not relicense OpenJFX, WebKit
or Media. Java sources JARs alone do not satisfy the full corresponding-source
preparation. This engineering checklist is not a legal certification.

## Security advisory review, as of 2026-12-04

The cancellation patch only forwards cancellation to the owned asynchronous
HTTP response future. Passing transport tests says nothing about renderer,
codec, font, XML or database vulnerabilities. Arbitrary web content reaches
native parsers inside the application; do not infer a modern browser sandbox
from the use of WebKit or from HTTPS alone.

Versions below come from the exact source revision's legal headers and source,
not the host operating system or the current head of an upstream branch.

| Component | Pinned version/evidence | Review disposition |
| --- | --- | --- |
| WebKit | 625.1, `javafx.web/src/main/legal/webkit.md` | OpenJFX 21.0.13 records WebKitGTK 2.52.5/2.52.6 backports. Later advisories require source-level applicability review; no blanket clean status. |
| libxml2 | 2.15.4, `libxml2.md` | 21.0.13.1 includes JDK-8392009 update. This is the upstream libxml2 security-update baseline; individual CVE coverage was not independently reconstructed. |
| libxslt | 1.1.45, `libxslt.md` | Exact source version recorded; newer advisories and local Java-port exposure still require triage. |
| SQLite | 3.49.1, pinned `Source/ThirdParty/sqlite/sqlite3.h` | Inventory confirmed; compare local patches, enabled SQL APIs and database input trust against current SQLite advisories. |
| GStreamer / GLib / libffi | 1.28.3 / 2.84.3 / 3.4.4, Media legal headers | OpenJFX uses gstreamer-lite, not every upstream plugin. Check actual enabled plugin sources/build flags before marking advisories applicable or excluded. |
| ICU | 77.1, notice plus source/data lock | Native source/data digests pinned; text-processing advisory review remains pending. |
| JPEG | IJG 10, `jpeg_fx.md` | Source/license identified; assess image decoder advisories independently of navigation tests. |
| HarfBuzz / FreeType / libpng / zlib | Host/source dependency inventory; exact linked versions vary or remain unresolved | Do not invent versions from a desktop installation. Populate per-host link/load inventories and installer notices from actual rebuilt artifacts. |

Primary baseline references: [Gluon OpenJFX 21u release notes](https://gluonhq.com/products/javafx/openjfx-21-release-notes/),
[pinned WebKit notice](https://github.com/openjdk/jfx21u/blob/5497f2f46abff58bea405b310fb6c9670686709e/modules/javafx.web/src/main/legal/webkit.md),
[pinned GStreamer notice](https://github.com/openjdk/jfx21u/blob/5497f2f46abff58bea405b310fb6c9670686709e/modules/javafx.media/src/main/legal/gstreamer.md),
[pinned SQLite header](https://github.com/openjdk/jfx21u/blob/5497f2f46abff58bea405b310fb6c9670686709e/modules/javafx.web/src/main/native/Source/ThirdParty/sqlite/sqlite3.h).

Specific open review items found during this pass:

- [WSA-2026-0007, 18 November](https://webkitgtk.org/security/WSA-2026-0007.html)
  lists newer WebKitGTK/WPE fixes, including use-after-free and code-execution
  cases fixed before 2.54.3. The Java port's 625.1 label and 2.52.x backports
  do not prove those fixes are present. Map the upstream patches to this tree
  and assess Java-port reachability before approving untrusted-content use.
- [GStreamer-SA-2026-0097 / CVE-2026-121629](https://gstreamer.freedesktop.org/security/sa-2026-0097.html)
  describes remote manifest references reaching local files in gst-plugins-good
  before 1.28.9. The OpenJFX notice says 1.28.3, but the affected adaptive-streaming
  framework's presence in gstreamer-lite is not established here. Status is
  **under investigation**, not affected/not-affected by version string alone.
  The [GStreamer advisory index](https://gstreamer.freedesktop.org/security/)
  includes additional October/November entries and explicitly is not exhaustive.
- [SQLite's advisory guidance](https://sqlite.org/cves.html) and
  [untrusted-input guidance](https://sqlite.org/security.html) require evaluating
  attacker-controlled SQL/database inputs. No application-specific SQLite
  reachability or resource-limit assessment was executed in this task.
- Direct libxml2 release pages were unavailable during this pass. The reviewed
  primary evidence for the 2.15.4 upgrade is Gluon's release note and the pinned
  source notice. This limitation prevents an independent claim that every
  libxml2 CVE is addressed.

Maintenance policy: review OpenJFX 21u and its component advisory feeds before
each proposed release and after relevant upstream security updates. Record
per-advisory affected functions, enabled features, patch identity and disposition
with a reviewer; lack of an observed exploit is not an exclusion. Track the next
21u update, rebase the narrowly scoped cancellation patch, rebuild all five
hosts, compare APIs/ABI, rerun HTTP/1+HTTP/2/lifecycle and independent packaged
consumers, regenerate SBOM/source/provenance, then obtain a fresh release
approval. Do not reuse these binary pins after changing source/toolchains.
A native-component update and security review are independent of Issue #64's
transport defect acceptance.

## Runtime evidence and hosted preparation

All five downloaded historical ZIPs match the recorded GitHub artifact hashes.
On **each host**, their receipts record: four passing HTTP/1 cancellation cases,
one HTTP/2 connection with cancelled stream 1 (`reset_code=8`, `CANCEL`) and
successful streams 3 and 5, sixteen repeated peer closures, six module API
comparisons, and six independent library consumer tests across module/POM modes.
These are retained native results for the source-built SDK and the historical
disposable coordinates, not new tests on the final adopted Maven coordinates.
Fresh final-coordinate native tests executed in this local worktree: **zero**.

The manual [distribution preparation workflow](../../.github/workflows/javafx-distribution.yml)
reuses the existing five-host source-SDK recipe and adds final-coordinate
staging, independent Gradle/Maven compilation and HTTP/1+HTTP/2 probes. It
retains actual JARs, notices, matching full source, SBOM/provenance and receipts
as workflow artifacts. On pin mismatch it retains raw rebuilt artifacts under
`openjfx-rebuild-evidence-*` for review without labeling them approved. It has
only `contents: read`, SHA-pinned actions, credential-free checkouts and no
publication steps. One host per dispatch allows the lead to enforce the
project-wide maximum of two hosted heavy jobs including queued/reserved work.
No workflow was dispatched by this implementation worker.

## Local verification

Host: Linux x64, OpenJDK 17.0.20. The exact task selections and results follow. Kotlin fixture tests exercise synthetic Maven bytes
and actual localhost TLS; they are resolver/integrity tests, not native tests.


| Command | Exit | Evidence |
| --- | --- | --- |
| `python3 -B -m unittest discover -s tests/dependency/javafx-http2-cancellation -p 'test_*.py'` | 0 | 104 tests, zero failures/skips; includes source/archive roundtrip, offline Git restore, all-host/HTTPS/consumer and tamper fixtures |
| `python3 -B scripts/migration/verify_migration.py --workflow-source-only` | 0 | 165 policy checks; new manual workflow registered |
| `python3 -B scripts/development/verify_namespace.py` | 0 | 2,081 tracked active source/configuration files, zero findings |
| Initial convention build: `./gradlew -p convention-plugins test --tests DesktopJavaFxTest` under normal-profile `vps-build`, 2 GiB heap / 768 MiB metaspace, one worker, no configuration cache | 0 | Initial four tests passed; superseded by the final five-test run below |

The requested `:sample:desktop:compileKotlin` selector failed before execution
(exit 1): it is ambiguous between `compileKotlinJvm` and `compileKotlinMetadata`.
The first exact-selector retry stopped at the native build (exit 1) because
`rustup` was absent from PATH. The final command added `/root/.cargo/bin` to
PATH. An intermediate normal-profile queue was cancelled before admission
(exit 130, zero tests) to use the smaller honest light reservation under the
shared VPS gate. No other job/cache was stopped or removed.

Final command (JDK 17 `bin` and Cargo `bin` first on PATH, installed JDK 17 as
`JAVA_HOME`):

```sh
vps-build run --profile light --project-lock /root/.local/state/vps-build/nativeCmpKit.lock --label nativecmpkit-task104-light -- xvfb-run -a ./gradlew :convention-plugins:test --tests DesktopJavaFxTest :nativecmpkit-webview:compileKotlinDesktop :nativecmpkit-webview:desktopTest --tests '*WebViewNavigatorTest*' :sample:desktop:compileKotlinJvm '-Dorg.gradle.jvmargs=-Xmx1536m -XX:MaxMetaspaceSize=512m -Dfile.encoding=UTF-8' --max-workers=1 --no-daemon --no-configuration-cache
```

The final convention JUnit report records **five executed, five passed, zero
skipped**, including actual localhost HTTPS with pinned notice ZIP extraction,
file-repository resolution, stock rejection, cache tamper and other-host pin
rejection. `WebViewNavigatorTest` records **six executed, six passed, zero
skipped** on the stock-prepublication compatibility route. These are host tests,
not cancellation/native-engine qualification. Skipped/no-source/up-to-date
Gradle tasks are not counted as tests.

Final combined Gradle command: **exit 0**, `BUILD SUCCESSFUL in 4m 39s`,
198 actionable tasks (187 executed, 11 up-to-date). The plugin, WebView desktop
sources/tests and `:sample:desktop:compileKotlinJvm` all completed. The default
strict verification policy was retained; no verification disabling or generated
trust exceptions were used. Test XML and complete command logs were preserved
outside Git before deleting this task's disposable build output. No binaries,
credentials, signing files or private traces are committed.
