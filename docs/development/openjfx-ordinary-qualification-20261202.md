# OpenJFX ordinary dependency qualification for NC-P0-03

**2026-12-02 · Baseline `814f2d7961ef2f520f72f445776144270c0d680e`**

Use a maintained JavaFX 21 distribution once it passes the Desktop Stop gate on all
five supported hosts. The checked releases and development builds still leave the
HTTP response future running. The concrete alternative is a separately versioned,
audited build from corresponding OpenJFX 21u source. Its five-host verification
candidate has passed the cancellation and independent consumer checks. A
redistributable dependency, production resolution and package verification are
still required for the Desktop Stop portion of #64.
[Issue #64](https://github.com/NativeCmpKit/NativeCmpKit/issues/64) ·
[Private candidate decision](../decisions/0013-private-javafx-cancellation-candidate.md)

## Upstream status

The check extracted `com/sun/webkit/network/HTTP2Loader.java` from the listed
Maven source JARs and read the same file at the two OpenJDK branch heads. Each
`fwkCancel()` logs and sets `canceled = true` without cancelling the response
future. Equal hashes below refer to the extracted loader source.

| Checked distribution or revision | Observation |
| --- | --- |
| Maven 21.0.13 and 21.0.13.1, the latest published 21u update, and `jfx21u` head `73836ce974a395e7a457fb3216ff50c2c2d10557` | Identical loader SHA-256 `e2413d1ac8cb78be77f97fc6add5e17bee1859e1c5fcbb97481444eb62eac43f`. JavaFX 21 preserves the JDK 17 floor. [Maven versions](https://repo.maven.apache.org/maven2/org/openjfx/javafx-web/maven-metadata.xml) · [21u source](https://github.com/openjdk/jfx21u/blob/73836ce974a395e7a457fb3216ff50c2c2d10557/modules/javafx.web/src/main/java/com/sun/webkit/network/HTTP2Loader.java) · [21 release notes](https://gluonhq.com/products/javafx/openjfx-21-release-notes/) |
| Maven 17.0.21, 25.0.5/25.0.5.1, 27.0.1/27.0.1.1, and 28-ea+12 | Flag-only cancellation in each source JAR. Gluon's published minimum JDK is 23 for JavaFX 25 and 25 for JavaFX 27 and 28 EA. [Maven versions](https://repo.maven.apache.org/maven2/org/openjfx/javafx-web/maven-metadata.xml) · [Gluon roadmap](https://gluonhq.com/products/javafx/) |
| Gluon 28-ea+19 and OpenJDK mainline head tagged 28+19 at `94168cc51fb449561248fe84184c088a324e7e0d` | Source at the matching tag has SHA-256 `75ca409c2538cf6491ec736b7371c6dcd33f9d834a3639dbc29f7edbf6b0b98e` and still sets only the flag. [EA downloads](https://gluonhq.com/products/javafx/) · [Tagged loader](https://github.com/openjdk/jfx/blob/94168cc51fb449561248fe84184c088a324e7e0d/modules/javafx.web/src/main/java/com/sun/webkit/network/HTTP2Loader.java) |

Maven Central returned HTTP 200 for all 30 21.0.13.1 classifier JAR URLs in the
matrix below. The SHA-256 sidecar URLs returned 404. Availability is an inventory
check, and byte-level qualification requires acquiring and independently
authenticating the artifacts. Prior bytecode checks of the Central Linux x64
21.0.13.1 JAR, Azul Zulu FX 21.0.13.1 and BellSoft Liberica Full 21.0.13+11 found
the same flag-only method. Gluon lists Linux ARM64 as provided without standard
support, so require a named maintainer and the ARM64 acceptance results for any
vendor route. Evaluate terms for the exact distribution. Oracle's separately
distributed 21.0.13+ SDK downloads use Oracle's OTN terms.
[Distribution and bytecode evidence](../testing/openjfx-source-qualification.md#distribution-review) ·
[Gluon platforms](https://gluonhq.com/products/javafx/) ·
[Oracle download terms](https://www.oracle.com/java/technologies/downloads/javafx/)

## Artifact and maintenance plan

1. Recheck each OpenJFX 21u release and its development branch during dependency
   updates. Pursue the upstream change and a 21u backport using the existing
   cancellation probe. For a vendor candidate, require a stable immutable
   release, an update and security support policy, source-to-binary provenance,
   redistribution terms, all six modules for each supported host, and a working
   JavaFX 21/JDK 17 runtime. Inspect the candidate loader bytecode or the
   equivalent cancellation path, then verify the public behavior below.
2. For the corresponding-source route, start with `jfx21u` tag
   `21.0.13.1+1`, revision `5497f2f46abff58bea405b310fb6c9670686709e`.
   The lock binds the tag object, tree, loader, wrapper, source changes and build
   materials. Apply the three-line cancellation change that invokes
   `response.cancel(true)` for a non-null response future. Include the pinned
   macOS Media backport and Windows WebKit reproducible-build changes in their
   respective build recipes. Build all six modules, including native WebKit
   and Media, with each host's pinned toolchain. The release maintainer should
   assign an artifact owner to track OpenJFX 21u, bundled WebKit, Media and
   native dependencies, triage advisories at each upstream update and out-of-band
   security notice, and own rebuilds, rollback and the eventual upstream
   handoff. Retire the fork after a qualified upstream release takes over.
   [Source lock](../../tests/dependency/javafx-http2-cancellation/source-sdk-lock.json) ·
   [Cancellation patch](../../tests/dependency/javafx-http2-cancellation/cancel-response-future.patch)
3. Give the source-built distribution its own group in an owned repository.
   Proposed coordinates are
   `io.github.apdelrahman1911.nativecmpkit.openjfx:javafx-<module>:21.0.13.1-nativecmpkit.1:<classifier>`,
   subject to repository ownership and release approval. Keep the upstream
   `javafx.*` JPMS names and runtime packages. Publish the complete aligned set,
   including Maven POMs and required unclassified artifacts, and verify that
   intra-distribution edges resolve to the same owned group and version. Record
   native and class-file identities, build inputs, source archive, SBOM and
   signed provenance for each release and classifier. The existing
   `org.openjfx` verification staging coordinates belong to the disposable
   test repository.
4. Before distributing binaries, ship the complete matching corresponding
   source for each classifier alongside the binaries. Include the Java and
   native/WebKit/Media source, all modifications, build and installation scripts,
   relevant interface definitions and the pinned inputs needed to reproduce the
   package. Preserve upstream file headers, GPLv2 and Classpath exception
   text, `ADDITIONAL_LICENSE_INFO`, `ASSEMBLY_EXCEPTION`, SDK legal notices,
   component-specific license terms and dated modification notices. Retain the
   extension of the Classpath exception for the modified loader. Carry those
   notices and source access details through each redistributed standalone
   runtime and application package. Review the Microsoft CRT/UCRT, WebKit,
   Media and other third-party components against their own terms. A Maven
   Java sources JAR alone lacks the native corresponding source. The
   NativeCmpKit test tooling retains its Apache-2.0 license. Have the
   distributor review and approve the actual source and notice package before
   release. [Patch NOTICE](../../tests/dependency/javafx-http2-cancellation/NOTICE.md) ·
   [Pinned upstream license](https://github.com/openjdk/jfx21u/blob/5497f2f46abff58bea405b310fb6c9670686709e/LICENSE)

## Consumer wiring and verification gate

The catalog pins `javafx = "21.0.13"`. `DesktopJavaFx.kt` derives a
classifier from the current JVM's OS and architecture and returns aligned
`base`, `graphics`, `controls`, `media`, `web` and `swing` coordinates.
The WebView producer uses `compileOnly` and its desktop tests supply the
runtime. Keep this publication contract. After qualification, update the
ordinary dependency definition, desktop app convention, independent consumer
and installation instructions together. Select the application's target
classifier explicitly for cross-packaging. Use one immutable group/version
across all six modules. For an owned distribution restrict the app repository
to its owned group and reject a resolved classpath containing both stock and
owned JavaFX modules. Confirm that the published NativeCmpKit POM and Gradle
module metadata carry no producer-host JavaFX dependency. Use clean,
artifact-only consumer projects with ordinary JavaFX resolution for the final
gate. Resolve JavaFX from its release repository without the disposable
JavaFX verification repository, init-script override or module injection.
[Version catalog](../../gradle/libs.versions.toml) ·
[Classifier helper](../../convention-plugins/src/main/kotlin/DesktopJavaFx.kt) ·
[WebView build](../../nativecmpkit-webview/build.gradle.kts) ·
[Independent consumer](../../tests/consumer/webview-desktop/build.gradle.kts)

| Host | Classifier | Native ABI ceiling from stock 21.0.13 | Retained verification run, attempt, job and artifact |
| --- | --- | --- | --- |
| Linux x64 | `linux` | glibc 2.17 | 46234408524 / 1 / 141257149169 / [15307571342](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46234408524/artifacts/15307571342) |
| Linux ARM64 | `linux-aarch64` | glibc 2.38 (candidate measured 2.35) | 46255812825 / 1 / 141324053900 / [15316275200](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46255812825/artifacts/15316275200) |
| macOS Intel | `mac` | macOS deployment target 11.0 | 46296045109 / 1 / 141450157452 / [15332822126](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46296045109/artifacts/15332822126) |
| macOS ARM64 | `mac-aarch64` | macOS deployment target 11.0 | 46279064473 / 1 / 141396867404 / [15323206044](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46279064473/artifacts/15323206044) |
| Windows x64 | `win` | PE subsystem 10.0 | 46388718224 / 1 / 141745512654 / [15375791436](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46388718224/artifacts/15375791436) |

The retained SDK and staged consumer jobs succeeded. Each host recorded four
HTTP/1 cancellation cases, one multiplexed HTTP/2 reset with code `CANCEL`,
16 repeated peer closures, six JPMS/API module comparisons and six passing
consumer test executions (three with Gradle module metadata and three with
POM-only resolution). Treat them as verification-candidate evidence.

For the final distribution, verify the exact published bytes and matching
source, toolchain, signatures and advisory review. A source-built release
needs independent repeat builds and a named policy for any differing output.
On each host verify JDK 17 class loading, JPMS exports and transitive requires,
JVM API/ABI, native loader and media behavior, ABI floor and absence of new
Linux compiler runtime dependencies. Test a real packaged Compose application
through the public WebView Stop API. Require HTTP/1 peer EOF before teardown,
an HTTP/2 `RST_STREAM(CANCEL)` with sibling and recovery streams completing
on the same connection, replacement navigation, disposal with pending work,
same-engine recovery and bounded resource use over at least 16 repetitions.
Run the matched navigation performance checks against the ordinary control
and both independent consumer metadata modes against the final coordinates.
Record revision, exact resolved digests, commands, exit codes and counts for
each run, attempt, job and artifact before adoption. Apply the existing
publication and original issue acceptance gates. [Source qualification and fixtures](../testing/openjfx-source-qualification.md)

## Windows repeat receipt verification

The baseline has no checked-in strict repeat comparator. The SDK verifier now
exposes a receipt-specific command for that comparison. Use it for
`windows-brepro-preflight.json` while retaining raw-byte comparisons for the
other strict repeat inputs and binary manifests. The command validates the six
fields and nested flags, records both raw SHA-256 digests, reports any
differences in parsed values and exits 1 on mismatch or invalid schema.

```sh
python3 -B tests/dependency/javafx-http2-cancellation/verify_source_sdk.py compare-windows-preflight \
  --reference /path/to/first/openjfx-source-verification \
  --output /path/to/second/openjfx-source-verification
```

Replayed on the authenticated run artifacts. The command exited 0 with
`semantic_equal: true` and zero mismatched fields. The read-only byte
comparison of their `sdk-binaries.json` manifests matched all 66 entries.
The first build was run 46375895941, attempt 1, job 141703206052 at
`2e84f66399f7de3ba62dc65f60d93bd1cc210f7b`. The second was run 46388718224,
attempt 1, job 141745512654 at `44537385200df73cf45eab1cec71a7ab76513019`.
Their preflight digests are, respectively,
`b5a94c2daa16b27ff39e23f47c1533f068d89ac41151b51664231f7e323a3c30` and
`36824084becef2bf938479b7938b2b467bb28e8abf7be36f56dff71cd126e7ef`.
[First artifact](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46375895941/artifacts/15361262691) ·
[Second artifact](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46388718224/artifacts/15375791436)

## NATIVE-018 (#75) read-only audit

The reported synchronous `remember { JFXPanel() }` path is gone.
`WebView` enters a state-keyed `LaunchedEffect` and posts construction via
`SwingUtilities.invokeLater`. The composable remembers a nullable panel,
then hands the completed panel to `SwingPanel` and registers the disposable
owner. The queued EDT task checks coroutine activity. The owner queues
native `WebView` and `Scene` creation on JavaFX, aborts creation for an
already disposed owner and releases listeners, worker and scene on disposal.
`Platform.setImplicitExit(false)` keeps the toolkit shared across windows.
`isDesktopWebViewAvailable()` checks AWT headlessness and class visibility
without initialising JavaFX. A constructor failure becomes an
`IllegalStateException` from the launch effect. The capability probe cannot
detect a broken native SDK or graphics startup on a graphical host.
[Issue #75](https://github.com/NativeCmpKit/NativeCmpKit/issues/75) ·
[Desktop source](../../nativecmpkit-webview/src/desktopMain/kotlin/io.github.apdelrahman1911.nativecmpkit/ui/web/WebView.desktop.kt#L20)

The remaining acceptance gap is a fresh-process test of the first public mount
triggered by Compose recomposition with JavaFX initially untouched. The
existing public identity test exercises asynchronous creation, replacement and
remount, but the shared test JVM does not guarantee a cold toolkit. Schedule
isolated real-window runs on macOS AWT/Metal and Linux X11 and Wayland (record
whether the JavaFX window uses XWayland). Capture EDT and FX failures, verify
creation callbacks and correct owner disposal, and exercise rapid unmount
before queued initialization, remount and a second window. Add separate
fresh-process headless and missing-runtime cases that verify the capability
result and actionable mount error. Exercise a broken native or graphical
startup to confirm whether the current exception is observable by the host or
a dedicated error path is needed. These checks close the gap between the
source change and the issue's runtime acceptance criteria.
[Public identity tests](../../nativecmpkit-webview/src/desktopTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/web/DesktopWebViewIdentityAcceptanceTest.kt#L19)

## Local checks

| Command from the repository root | Exit | Result |
| --- | --- | --- |
| `python3 -B -m unittest discover -s tests/dependency/javafx-http2-cancellation -p 'test_*.py'` | 0 | 85 Python tests, including four new receipt tests |
| `python3 -B scripts/development/verify_namespace.py` | 0 | 1,846 active source/configuration files, zero findings |
| `git diff --check` | 0 | No whitespace errors |
