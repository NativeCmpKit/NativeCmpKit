# OpenJFX fallback integration for Desktop Stop

**2026-12-04 follow-up:** the supported distribution, pre-publication compatibility
mode, HTTPS/Central notice attachments, source packaging and remaining release
gates are defined in the [Option B distribution record](openjfx-option-b-distribution-20261204.md).
The remainder of this dated record preserves the original opt-in results.


The optional local Maven route for [Issue #64, NATIVE-005](https://github.com/NativeCmpKit/NativeCmpKit/issues/64)
uses the source-built OpenJFX candidate when configured. The ordinary runtime
remains OpenJFX 21.0.13 from Maven Central, preserving the existing offline
cache, dependency probe manifests and independent-consumer version assertions.
The stock loader can report worker cancellation while the transport is still
open. The library already calls `WebEngine.loadWorker.cancel()` on Stop. The
transport fix belongs to the loader that owns the asynchronous response.

## Upstream status on 2026-12-03

| Source inspected | `HTTP2Loader.fwkCancel()` |
| --- | --- |
| Maven 21.0.13 and 21.0.13.1, and `jfx21u` at `5de370a2bd9e7ca13d58c97891c0dc7ce2363870` | Flag only. Loader SHA-256 `e2413d1ac8cb78be77f97fc6add5e17bee1859e1c5fcbb97481444eb62eac43f`. |
| Maven 25.0.5.1, 27.0.1.1, 28-ea+12 and mainline 28+19 at `94168cc51fb449561248fe84184c088a324e7e0d` | Flag only. Loader SHA-256 `75ca409c2538cf6491ec736b7371c6dcd33f9d834a3639dbc29f7edbf6b0b98e`. |

Maven Central listed 21.0.13.1 as the newest 21u release by numeric version.
Gluon's notes identify the 21.0.13.1 libxml2 update. The 25, 27 and 28 lines
also raise the minimum JDK above NativeCmpKit's supported JDK 17.
[Central Maven versions](https://repo.maven.apache.org/maven2/org/openjfx/javafx-web/maven-metadata.xml) ·
[Gluon 21u release notes](https://gluonhq.com/products/javafx/openjfx-21-release-notes/) ·
[Gluon JDK requirements](https://gluonhq.com/products/javafx/) ·
[21u loader](https://github.com/openjdk/jfx21u/blob/5de370a2bd9e7ca13d58c97891c0dc7ce2363870/modules/javafx.web/src/main/java/com/sun/webkit/network/HTTP2Loader.java) ·
[Mainline loader](https://github.com/openjdk/jfx/blob/94168cc51fb449561248fe84184c088a324e7e0d/modules/javafx.web/src/main/java/com/sun/webkit/network/HTTP2Loader.java)

## Private Maven fallback

Each host stages a separate file-backed Maven repository with six aligned
`io.github.apdelrahman1911.nativecmpkit.openjfx:javafx-<module>:21.0.13.1-nativecmpkit.1:<classifier>`
coordinates. Use the recipe and SHA-256 preflight in the
[fallback staging instructions](../../tests/dependency/javafx-http2-cancellation/README.md).
Set `-PnativecmpkitJavaFxFallbackRepository=/absolute/path/to/private-javafx`
for repository desktop apps and WebView tests. The helper selects the running
host classifier, checks the pinned artifacts and legal inventory, then assigns
only the fallback group to the private repository. The selected distribution's
POMs refer to the same group and version throughout. Each application declares
all six classifier JARs. The common unclassified JARs are empty placeholders for
POM dependency edges. Keep the read-only stage and tracked pin file under
separate control. The WebView producer uses `compileOnly` with either choice.

The classified JAR pins in
[fallback-sha256.tsv](../../tests/dependency/javafx-http2-cancellation/fallback-sha256.tsv)
come from the five retained SDK receipts listed below. The receipt downloads
matched the SHA-256 digests reported by the GitHub Actions artifact API. All
five SDK legal inventories matched. A separate check verified all 34 legal
pins against the pinned upstream source and the local notice. Classified binaries are copied unchanged,
so names and POMs change while the original Java classes, JPMS descriptors,
resources and native library payloads stay byte-identical to the pinned input.
Pins also cover the generated POMs, empty JARs, the per-module upstream legal
files and the local modification notice. The fallback configuration rejects
stock OpenJFX and unexpected fallback coordinates on the same Gradle
configuration.

| Host | Run / attempt / job | Artifact |
| --- | --- | --- |
| Linux x64 | 46234408524 / 1 / 141257149169 | [15307571342](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46234408524/artifacts/15307571342) |
| Linux ARM64 | 46255812825 / 1 / 141324053900 | [15316275200](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46255812825/artifacts/15316275200) |
| macOS Intel | 46296045109 / 1 / 141450157452 | [15332822126](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46296045109/artifacts/15332822126) |
| macOS ARM64 | 46279064473 / 1 / 141396867404 | [15323206044](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46279064473/artifacts/15323206044) |
| Windows x64 | 46388718224 / 1 / 141745512654 | [15375791436](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46388718224/artifacts/15375791436) |

The archived SDK and disposable-coordinate consumer tests each recorded four
HTTP/1 cancellation cases, an HTTP/2 `RST_STREAM(CANCEL)` with sibling and
recovery traffic on the same connection, 16 repeated transport closures,
six module API comparisons and six independent consumer test executions across
two metadata modes. The archived artifacts contain receipts. A fresh runtime
pass on the owned Maven coordinates requires the exact classified JARs, the
legal files and the matching platform. A rebuild with different JAR bytes needs
its own reviewed pins and distinct candidate version.
[Prior qualification](openjfx-ordinary-qualification-20261202.md) ·
[SDK build and verification recipe](../testing/openjfx-source-qualification.md)

## Supply-chain and redistribution status

The source lock identifies OpenJFX tag `21.0.13.1+1`, revision
`5497f2f46abff58bea405b310fb6c9670686709e`, its tree, cancellation patch,
platform-specific patches and selected toolchain inputs. SHA-256 establishes
identity against the held receipts. External qualification still requires a
trusted, signed source-to-binary attestation, independent repeat builds of the
actual distributions, an inventory and advisory review for bundled WebKit,
Media and other native dependencies, and packaged consumer tests on all five
hosts using the final coordinates. The cancellation patch addresses the
response-future lifetime. It has no broader security certification.
[Source lock](../../tests/dependency/javafx-http2-cancellation/source-sdk-lock.json)

Carry the GPLv2 with Classpath exception, `ADDITIONAL_LICENSE_INFO`,
`ASSEMBLY_EXCEPTION`, `NOTICE.md` and module-specific third-party notices
alongside the approved binaries. The modified loader retains the original
header and Classpath exception. Before external binary redistribution, prepare
and review the complete matching Java and native corresponding source,
including WebKit and Media, modifications, relevant interfaces, and build and
installation scripts. Review the terms of every bundled component and preserve
the notices and source-access information in application packages. A Java
sources JAR covers only part of these obligations. Publication is postponed
and the original Issue #64 acceptance gate remains open.
[Modification notice](../../tests/dependency/javafx-http2-cancellation/NOTICE.md) ·
[OpenJFX license](https://github.com/openjdk/jfx21u/blob/5497f2f46abff58bea405b310fb6c9670686709e/LICENSE)

## Verification on this worktree

Source base `d3a318b2f1a3b69845612c28886945fa1a426160` plus the
implementation in this record. Local host was Linux x64, using the installed
OpenJDK 17.0.20 and Xvfb for the desktop tests.

| Command | Exit | Executed evidence |
| --- | --- | --- |
| `python3 -B -m unittest discover -s tests/dependency/javafx-http2-cancellation -p 'test_*.py'` | 0 | 91 Python tests, including five fallback repository tests |
| `python3 -B scripts/development/verify_namespace.py` | 0 | 1,919 files checked, zero findings |
| `vps-build status` | 0 | Capacity and running-job status |
| `vps-build run --profile normal --label nativecmpkit-task28 -- ./gradlew :nativecmpkit-webview:desktopTest '-Dorg.gradle.jvmargs=-Xmx2048m -XX:MaxMetaspaceSize=768m -Dfile.encoding=UTF-8' --max-workers=1 --no-configuration-cache` | 1 | 81 stock desktop tests, 79 passed, two failed, zero skipped |

The desktop command ran with `JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64`,
that installation's `bin` first on PATH, and `xvfb-run -a`. The public Stop
test recorded a single worker transition to `CANCELLED` with `peerEofs=0`,
`pending=1`, and zero response bytes before teardown. The lifetime test
timed out waiting for real WAV playback to start. Both failures occurred on
the ordinary Maven Central route. The producer's Gradle build logic and
desktop sources compiled successfully.

A JDK 17 fixture using the Gradle 9.7.1 `ProjectBuilder` resolved all six
classified fixture JARs and the four empty artifacts reached by the canonical
POM dependency graph. It rejected an injected stock `org.openjfx` dependency.
A direct JVM check of the same Gradle SHA-256 verifier accepted the intact
fixture and rejected a modified Web module notice. Both fixture commands
exited 0 and exercised resolution and integrity checks with synthetic JARs.

The new runtime probe rejected the absent exact-SDK stage before launching a
JVM, so it ran zero patched runtime cases in this worktree. The five hosted
receipts above remain the transport and runtime evidence for the source-built
candidate.
