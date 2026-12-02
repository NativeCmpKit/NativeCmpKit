# Desktop WebView Stop dependency qualification

NativeCmpKit currently resolves `org.openjfx` 21.0.13 for Desktop. `Worker.cancel()` can reach `CANCELLED` while the HTTP peer still waits. `HTTP2Loader.fwkCancel()` sets a flag used to suppress callbacks. A request waiting for response headers has no body subscriber to observe the flag. The tested source change also cancels the `HttpClient` response future. [Issue #64](https://github.com/NativeCmpKit/NativeCmpKit/issues/64) · [Earlier verification decision](../decisions/0013-private-javafx-cancellation-candidate.md)

## Distribution review

| Candidate | Exact observation |
| --- | --- |
| OpenJFX 17.0.21+1 | `HTTP2Loader.fwkCancel()` only sets the flag. [Tagged source](https://github.com/openjdk/jfx17u/blob/611a2b89281a81ff3ff534650244cba2162df1ed/modules/javafx.web/src/main/java/com/sun/webkit/network/HTTP2Loader.java) |
| OpenJFX 21.0.13+1 and 21.0.13.1+1 | Both Java loader files are identical between the two tags. The HTTP client loader and legacy loader both set flags without immediately terminating the exchange. [PSU source](https://github.com/openjdk/jfx21u/blob/ba6a406466297926dc39fa7df7b3ac3402fdda12/modules/javafx.web/src/main/java/com/sun/webkit/network/HTTP2Loader.java) · [CPU source](https://github.com/openjdk/jfx21u/blob/5497f2f46abff58bea405b310fb6c9670686709e/modules/javafx.web/src/main/java/com/sun/webkit/network/HTTP2Loader.java) |
| OpenJFX Maven 21.0.13.1, Linux x64 | Maven Central and its Google mirror served byte-identical classifier JARs with SHA-256 `dc650c3f5b4fe43a1138b301ed19c44e18d2f54dea54b91fa48ffa9e0aa85a46`. `javap -p -c` shows that `fwkCancel()` sets `canceled` and returns. [Central classifier](https://repo.maven.apache.org/maven2/org/openjfx/javafx-web/21.0.13.1/) |
| OpenJFX 25.0.5+1 and 25.0.5.1+1 | Both tags retain flag-only cancellation. JavaFX 25 requires JDK 23 or later. [PSU source](https://github.com/openjdk/jfx25u/blob/efe71c918f2256bd23bc38389eb759bd4c9cf525/modules/javafx.web/src/main/java/com/sun/webkit/network/HTTP2Loader.java) · [CPU source](https://github.com/openjdk/jfx25u/blob/66692302df426ed26782d7f2afacf21dcda71316/modules/javafx.web/src/main/java/com/sun/webkit/network/HTTP2Loader.java) · [Runtime requirements](https://docs.oracle.com/en/java/java-components/javafx/25/release-notes/) |
| OpenJFX 27.0.1 and 27.0.1.1 | Both tags retain flag-only cancellation. [PSU source](https://github.com/openjdk/jfx27u/blob/11cb6cba8ffaf3e2b16e6adbb3abdda133da66a0/modules/javafx.web/src/main/java/com/sun/webkit/network/HTTP2Loader.java) · [CPU source](https://github.com/openjdk/jfx27u/blob/9f42a138279b6666543a6863dcd7c0fc24cc8171/modules/javafx.web/src/main/java/com/sun/webkit/network/HTTP2Loader.java) |
| Azul Zulu FX JRE 21.0.13.1, Linux x64 | The vendor archive SHA-256 is `9ebf3b16283024c0411a1d54696bc736b48298179c52eeb270bbdcab45c35340`. The extracted `HTTP2Loader.class` SHA-256 is `445efe9b14152a6a6dc490f9722499839e539b3e4bc3f2f27af6df9a0b37a111`. `javap -p -c` shows a field assignment and return after logging. [Vendor package metadata](https://api.azul.com/metadata/v1/zulu/packages/8bcde9cc-323b-481b-b063-e86b53da7b40) · [Azul JavaFX licensing information](https://docs.azul.com/core/tpls/october-2026/zulu21_jfx_tpl.html) |
| BellSoft Liberica Full JRE 21.0.13+11, Linux x64 | The vendor archive SHA-256 is `c31a139b903f0154047041e9126366a688a89cec59593e77247b1aaaba2b8db9`. The extracted `HTTP2Loader.class` SHA-256 is `883ad54cc7bf77fa93386c1658cd03277beab485c758f3026726870a6e17bdcf`. `javap -p -c` shows the same flag-only cancellation. [Vendor release downloads](https://github.com/bell-sw/Liberica/releases/tag/21.0.13%2B11) · [Vendor release notes](https://docs.bell-sw.com/liberica-jdk/21.0.13b11/general/release-notes/) |
| XPipe JFX OpenBuild | The active release configuration builds JavaFX 28 early access with native WebKit and Media compilation disabled. Its separate WebView recipe enables both and uses upstream development source with an empty change list. The Linux recipe demonstrates a glibc 2.17 build environment and is useful for testing the JavaFX 21 ABI baseline. [Release](https://github.com/xpipe-io/jfx-openbuild/releases/tag/28-ea%2B19) · [WebView recipe](https://github.com/xpipe-io/jfx-openbuild/blob/f9beca24af0da6e5aebdbc846099ed8cf7d85a06/configs_sample/webview.md) · [Linux build](https://github.com/xpipe-io/jfx-openbuild/blob/f9beca24af0da6e5aebdbc846099ed8cf7d85a06/.github/workflows/build-linux.yml) |

The binary observations cover the exact vendor archives listed in the table. No production dependency is approved from this review.

## Full-source verification

The Linux x64, Linux ARM64, macOS x64, macOS ARM64 and Windows x64 profiles of the manual native verification workflow use the complete `jfx21u` 21.0.13.1+1 source tree and the previously tested cancellation patch. The lock binds the annotated tag object, commit, tree, original loader, patch, Gradle Wrapper configuration and every admitted external Ivy file. GitHub's OpenJDK tag and commit records report unsigned objects. The check ties the build to their immutable identities. The ICU data and source archive both match the Unicode release's SHA-512 manifest and are separately pinned by SHA-256. The ANTLR tool from ANTLR matches the Maven Central artifact byte for byte. The macOS and Windows profiles match CMake 3.31.12 to Kitware's release digests and checksum manifest. [Source lock](../../tests/dependency/javafx-http2-cancellation/source-sdk-lock.json) · [OpenJDK tag](https://github.com/openjdk/jfx21u/tree/21.0.13.1%2B1) · [ICU 77.1 release](https://github.com/unicode-org/icu/releases/tag/release-77-1) · [Kitware CMake release](https://github.com/Kitware/CMake/releases/tag/v3.31.12)

Each profile configures Gradle's local Ivy repository and enables compilation of native WebKit and Media. The artifact records the build command and exit code, source tree inventory, installed toolchain, SDK binary digests, ELF, Mach-O or PE headers, and cancellation bytecode. The four existing native cases run on the newly built SDK without module injection. They cover a pending response before headers, incomplete plain and gzip bodies, and an independent concurrent request. Each requires peer EOF before teardown and a successful recovery on the same engine. A separate fixture verifies navigation replacement, cancellation with stage detachment, and 16 repeated cancellations with real peer EOF and a bound on Unix file descriptors or Windows process handles. The job uploads evidence only. [Workflow](../../.github/workflows/build-native-libs.yml) · [Cancellation fixture](../../tests/dependency/javafx-http2-cancellation/JavaFxPublicCancellationProbe.java) · [Lifecycle fixture](../../tests/dependency/javafx-http2-cancellation/JavaFxCancellationLifecycleProbe.java)

The verifier sets the pinned JavaScriptCore bytecode-version source file's modification time to the upstream commit time. The Java port hashes `__TIMESTAMP__` into its bytecode cache version. GCC reads that value from the source file's metadata, and each fresh Git checkout otherwise supplies a different time. The source bytes remain bound to Git before the build and the verifier checks the timestamp again before testing the SDK. The Linux report also records section-level hashes of the resulting WebKit ELF so any remaining differences can be localized. [Pinned OpenJFX file](https://github.com/openjdk/jfx21u/blob/5497f2f46abff58bea405b310fb6c9670686709e/modules/javafx.web/src/main/native/Source/JavaScriptCore/runtime/JSCBytecodeCacheVersion.cpp) · [GCC macro documentation](https://gcc.gnu.org/onlinedocs/cpp/Common-Predefined-Macros.html)

A TLS fixture verifies the protocol-specific result. Two real WebViews start separate requests on one negotiated `h2` connection. Cancelling the first must send a peer-observed `RST_STREAM` with code `CANCEL`. The other stream and same-engine recovery must complete on that connection. The three pinned Python wheels serve the loopback peer only. A temporary certificate and trust store apply to the isolated Java process and are excluded from artifacts. [Native HTTP/2 fixture](../../tests/dependency/javafx-http2-cancellation/JavaFxHttp2CancellationProbe.java) · [Hyper-h2 releases](https://pypi.org/project/h2/4.3.0/)

The performance comparison pairs the candidate with verified OpenJFX 21.0.13 on the same runner and JDK. Each baseline JAR retains its exact size and SHA-256 if Maven Central returns 429 or 503 and the check fetches it from the Google mirror. The report records which endpoint served each artifact. Four fresh processes run in ordinary, candidate, candidate, ordinary order. Each performs four warm-up navigations and 20 timed local navigations on the same WebEngine. The report retains startup, process CPU, median and p95 times. Startup, median and p95 flag a material regression only when the candidate exceeds the baseline by both 50 percent and the respective absolute margin of 300, 20 or 50 milliseconds. These margins limit sensitivity to common hosted-runner jitter. [Performance fixture](../../tests/dependency/javafx-http2-cancellation/JavaFxNavigationPerformanceProbe.java)

The Windows route uses a pinned Cygwin 2.941 installer. Its SHA-512 matches the Cygwin checksum list and its detached signature verifies against the installation guide's fingerprint `56405CF6FCC81574682A5D561A698DE9E2E56300`. The workflow independently checks the official signed package index with that fingerprint and matches every cached package's size and SHA-512 to it. The run retains the compressed index and signature, the package receipt and installed versions. A clean replay needs access to the exact packages and the matching runner toolchain. The pinned Ruby `getoptlong` gem matches the published RubyGems checksum and installs from the verified local file. [Cygwin verification instructions](https://cygwin.com/install.html) · [Index format](https://sourceware.org/cygwin-apps/setup.ini.html) · [RubyGems release](https://rubygems.org/gems/getoptlong/versions/0.2.1)

The Windows build also checks that the 46 VC143 and UCRT runtime DLL names match the stock classifier. It binds each output byte for byte to an installed official x64 redistributable copy, records its version and Authenticode status, and requires a valid Microsoft signer for the core CRT. API-set shims without an embedded or registered catalog signature still require exact byte identity with the installed Windows SDK's retail redistributable. Review the Microsoft redistribution terms separately before shipping the verified binaries. [Visual Studio 2022 distributable files](https://learn.microsoft.com/en-us/visualstudio/releases/2022/redistribution) · [Universal CRT](https://learn.microsoft.com/en-us/cpp/porting/upgrade-your-code-to-the-universal-crt) · [Authenticode status](https://learn.microsoft.com/en-us/powershell/module/microsoft.powershell.security/get-authenticodesignature)

The upstream Gradle build resolves three Lucene 7.7.3 JARs for its Ensemble example during configuration of the SDK build. The pinned Apache release files match Maven Central and its Google mirror byte for byte. GnuPG verified all three Apache signatures using the archived project keys and primary fingerprint `CFCE5FBB920C3C745CEEE084C38FF5EC3FCFDB3E`. The profile builds the SDK and checks that its runtime contains only JavaFX JARs. It sets `SOURCE_DATE_EPOCH` to the pinned upstream commit timestamp for the upstream build's version metadata and reproducible archives. [Upstream build configuration](https://github.com/openjdk/jfx21u/blob/5497f2f46abff58bea405b310fb6c9670686709e/build.gradle#L633-L647) · [Apache Lucene archive](https://archive.apache.org/dist/lucene/java/7.7.3/)

The stock JavaFX 21.0.13 classifier binaries used as the comparison baseline require glibc symbol versions up to 2.17 on Linux x64 and 2.38 on Linux ARM64. The maximum Mach-O deployment target is macOS 11.0 for both Mac architectures and the maximum PE subsystem version is 10.0 on Windows x64. The workflow records the same measurements for the rebuilt SDK in `native-abi-floor.json` and fails qualification if any maximum increases. It enforces the result after the runtime and packaged consumer steps so the run can preserve their outcomes. These measurements cover native binary minimums. The independent consumer and native runtime tests cover platform behavior.

Both stock Linux classifiers have no dynamic dependency on `libstdc++` or
`libgcc_s`. The Linux verifier also checks ELF imports for those libraries and
their symbol versions, so a change in compiler cannot add a new shared runtime
requirement without failing qualification.

The ARM64 profile builds and runs the candidate SDK and library consumer on the hosted Ubuntu 22.04 ARM64 image with glibc 2.35 and the signed Ubuntu GCC 12.3 packages. This provides a build environment below the stock ARM64 floor and meets the pinned WebKit source's minimum GCC version of 12.2. On run 46207238767, the SDK build exited zero with all 148 actions executed. The candidate passed all four HTTP/1 cases, 16 repeated cancellations with 24 file descriptors before and after, and the HTTP/2 stream-reset check. The ordinary Maven JAR's GTK library could not load on Ubuntu 22.04 because it requires glibc 2.38. The performance gate failed before the independent consumer. [ARM64 run](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46207238767) · [Ubuntu 22.04 GCC package](https://packages.ubuntu.com/jammy-updates/gcc-12) · [Pinned WebKit compiler requirement](https://github.com/openjdk/jfx21u/blob/5497f2f46abff58bea405b310fb6c9670686709e/modules/javafx.web/src/main/native/Source/cmake/WebKitCommon.cmake#L70-L80)

The ARM64 timing probe preflights real navigation on stock JavaFX before building WebKit. It uses an Ubuntu 24.04 ARM64 container with glibc 2.39 and a digest-pinned Canonical base. The job records the derived image ID and the inventory of packages installed from signed Ubuntu repositories. The matched comparison runs the source and stock runtimes with that same image and boot JDK, and rechecks the stock JARs before timing. Each process receives its own home and uses container-local loopback. [Runtime recipe](../../tests/dependency/javafx-http2-cancellation/prepare_arm64_benchmark.sh) · [Canonical base manifest](https://github.com/docker-library/repo-info/blob/master/repos/ubuntu/remote/noble.md) · [Ubuntu 24.04 libc6](https://packages.ubuntu.com/noble/arm64/libc6)

The Linux x64 profile builds in PyPA's digest-pinned manylinux2014 root with glibc 2.17. The registry manifest matches the digest published by PyPA's x64 build job. The CentOS 7 userspace serves as a compatibility build target inside GitHub Actions. Both compilation and Gradle resolution run without network access after the RPM preparation and verified Gradle Wrapper download. The recipe builds GCC 13.5.0 from the GNU release tarball. GNU's release signature and the signed tarball's four prerequisite checksums were verified. Kitware's checksum matches the Linux CMake archive, and its binary uses glibc symbols through 2.17. The profile records the derived image, RPM versions and checksums, compiler and static runtime library hashes, and the GCC Runtime Library Exception. It runs the SDK and independent consumer on the hosted runner. A second clean run and a retained set of the exact signed preparation packages are required for source-build reproducibility evidence. [PyPA build](https://github.com/pypa/manylinux/actions/runs/46066666447/job/140733650104) · [GNU release](https://gcc.gnu.org/pub/gcc/releases/gcc-13.5.0/) · [Kitware release](https://github.com/Kitware/CMake/releases/tag/v3.31.12) · [Hosted build recipe](../../tests/dependency/javafx-http2-cancellation/build_linux_x64.sh)

The two Linux x64 builds downloaded the same 250 RPMs. The offline compiler
and SDK builds now check every RPM's SHA-256 against that repeated set before
compiling. Yum signature verification remains enabled during preparation.
[Exact RPM checksums](../../tests/dependency/javafx-http2-cancellation/linux-x64-rpm-sha256.txt)

The source pin carries libxml2 2.15.4, including the vendored version headers for Linux, macOS and Windows. Oracle's November security advisory lists JavaFX 21.0.13 as affected by CVE-2026-86144, and its 21.0.13.1 release notes identify the libxml2 update. Oracle's separately distributed JavaFX binaries have additional license terms beginning with 21.0.13. The source build uses the notices and exceptions in the OpenJDK repository. [Oracle advisory](https://www.oracle.com/security-alerts/cspunov2026.html) · [JavaFX release notes](https://docs.oracle.com/en/java/java-components/javafx/21/release-notes/index.html) · [Oracle download terms](https://www.oracle.com/java/technologies/downloads/javafx/) · [Pinned libxml2 notice](https://github.com/openjdk/jfx21u/blob/5497f2f46abff58bea405b310fb6c9670686709e/modules/javafx.web/src/main/legal/libxml2.md)

The stock 21.0.13 Linux archives carry eight `libavplugin` variants on each architecture. The source workflow now enables the upstream stub build so compatibility checks can require all eight output plugins. It pins four FFmpeg source archives whose signatures verified with `FCF986EA15E6E293A5644F10B4322F04D67658D8`, and three Libav archives whose full member contents matched their resolved Git commits. The historical stubs are build inputs with working codecs disabled. The SDK and staged JARs reject the stub libraries as runtime payloads. The verifier compares the generated SDK's notices for all six staged modules byte for byte with the pinned source. The reports retain the GPL, Classpath and Assembly Exceptions and the applicable third-party notices, including WebKit, ICU, GStreamer and libffi. Maven redistribution packaging must carry the required corresponding source and notices as part of production qualification. [FFmpeg release signatures](https://ffmpeg.org/download.html#releases) · [Libav source](https://github.com/libav/libav/tags) · [OpenJFX media build](https://github.com/openjdk/jfx21u/blob/5497f2f46abff58bea405b310fb6c9670686709e/build.gradle#L3086-L3110)

After the SDK tests pass, the workflow stages the six original upstream modular publication JARs in a file-only verification repository. It matches their native bytes against the tested SDK and checks that the WebView loader class is identical. The independent consumer verifies its NativeCmpKit publication using both Gradle module metadata and POM-only resolution. In each mode it checks all six JavaFX classifier hashes across the four classpaths, existing WebView behavior, and transport closure on public Stop, replacement navigation and Compose disposal. This file-only test stage uses explicit JavaFX classifiers and leaves production Maven metadata, signing and dependency selection for the production qualification. [Independent consumer](../../tests/consumer/webview-desktop/README.md)

The Java API check compares the same six staged classifier JARs against the exact ordinary Maven classifiers. It obtains the public package list from each JPMS module descriptor and uses `javap` to compare public and protected declarations, constants and JVM descriptors. It records module exports, transitive requirements, counts, artifact hashes and any differences. The five ordinary timing JARs are rechecked against their pins. The Swing comparator was independently matched byte for byte through Maven Central and its mirror for all five desktop architectures. [JVM comparison implementation](../../tests/consumer/jvm_abi.py) · [Ordinary Swing modules](https://repo.maven.apache.org/maven2/org/openjfx/javafx-swing/21.0.13/)

## First Linux x64 full-source result

On `fa37d36cfa1f362e61170e3eaa35a4b0e2578662`, the hosted Gradle `sdk` build used
`-PCOMPILE_WEBKIT=true -PCOMPILE_MEDIA=true` and Ubuntu's media headers. Gradle
exited 0 after executing all 145 tasks. The four real WebView cancellation
cases passed with peer EOF before cleanup and one same-engine recovery each.
The independent concurrent request completed. The lifecycle probe exited 0 and
observed replacement navigation, stage detachment after cancellation and 16
repeat peer closures. The open descriptor count was 22 before and after.
[Exact commands and results](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46153630862/artifacts/15272000032)

The generated binaries require glibc 2.38 and supply only one media plugin.
The stock Linux x64 baseline uses glibc 2.17 and supplies eight. Qualification
continues with the compatibility build, the multiplexed HTTP/2 and performance
checks, and the independent packaged consumer on every supported Desktop target.

## Portable Linux x64 result

On `64cfc5dfd6d51d6b7d4aad4c432cb1768d48c4d6`, the compatibility build exited
0 after all 148 tasks in 2h37m03s. The SDK contains eight JavaFX JARs and 22
ELF libraries, including all eight media plugin variants. Its maximum glibc
requirement is 2.17, and its ELF inventory contains no shared GCC or C++ runtime
requirement. Four public WebEngine cancellation cases passed. The lifecycle
probe observed 16 repeated peer closures with 22 file descriptors both before
and after. On one HTTP/2 connection, stream 1 reset with `CANCEL`, and streams
3 and 5 completed. The 40 timed small navigations per runtime showed no
regressions above the specified margins.
[Hosted SDK evidence](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46166437535/artifacts/15277757502)

The separately staged Gradle metadata consumer's first cancellation test
exited at `Platform.runLater` before JavaFX creation finished. The fixture now
waits for the packaged WebView's public `onCreated` callback. The clean replay
passed all six independent consumer tests across Gradle module metadata and
POM-only resolution. Both modes verified public Stop, navigation replacement,
and disposal against the staged library. [Clean replay evidence](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46186189005/artifacts/15288311245)

The replay matched 29 of the 30 SDK binary hashes. The native import inventory
and glibc floor matched. `libjfxwebkit.so` and the two compiler static archives,
`libgcc.a` and `libstdc++.a`, had different hashes. The
`openjfx-source-linux-x64-compiler` profile builds GCC twice at the same paths
inside the pinned compatibility image. Its report compares archive header and
member payload hashes to isolate the compiler difference before another full
WebKit rebuild. Production reproducibility remains pending.

## Timestamp-pinned Linux x64 build

Run `46234408524`, attempt 1, job `141257149169`, built the SDK at
`7759ffbbe926dc2e597c9a2ee054c6f8028267c0`. Gradle exited 0 in 3h53m15s with
148 tasks executed. The native ABI inspection confirmed glibc 2.17 and zero
shared GCC or C++ runtime dependencies. The six Linux JavaFX modules matched the
public and protected JVM declarations and JPMS exports and transitive requires
of ordinary 21.0.13. NativeCmpKit staged both isolated WebView publications and
passed 903 artifact checks. The independent Gradle-module and POM consumers
each executed and passed three tests, including public transport cancellation.
[Authenticated build and consumer artifact](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46234408524/artifacts/15307571342)

All four HTTP/1 cancellation cases passed. Sixteen repeated requests reached
peer EOF and the file-descriptor count held at 22. The HTTP/2 peer received
`RST_STREAM CANCEL` for stream 1 and completed streams 3 and 5 on the same
connection. Compared with ordinary OpenJFX, the candidate navigation median
was 14.89 ms versus 14.60 ms and the 95th percentile was 24.46 ms versus
24.15 ms. All measured results were within the checked performance margins.

The timestamp-pinned build recorded hashes for all 30 SDK binaries and the
first complete 39-section WebKit ELF inventory. `libjfxwebkit.so` alone differs
from the earlier pre-timestamp build. Compare this section report with the next
clean build from the same pinned inputs. The artifact ZIP SHA-256 is
`d00c2530b09016e6b76161c59c737fba902ee06ebb4f18a787a52da12d8a39a8`.

## Linux ARM64 retry

Run `46225273250` built the SDK at
`d52cd50f27cf315fdf6e9c68ccc65844c68b9a39`. Gradle exited 0 after all 148 tasks
in 3h35m36s. The SDK requires glibc 2.35, compared with glibc 2.38 for the
ordinary classifier. Its native imports contain zero shared GCC or C++ runtime
dependencies. The two ARM64 SDK builds matched 29 of 30 binary hashes.
`libjfxwebkit.so` is the remaining differing file.
[Authenticated ARM64 evidence](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46225273250/artifacts/15301874406)

All four HTTP/1 cancellation cases passed. The lifecycle probe observed 16
repeated peer closures with 24 file descriptors before and after. The HTTP/2
peer received `RST_STREAM` with `CANCEL` on stream 1. Streams 3 and 5 completed
on the same connection. The pinned Noble benchmark recorded zero suspect
regressions. The ordinary and candidate median navigation times were 13.74 ms
and 13.91 ms. Their 95th percentiles were 24.06 ms and 24.02 ms.
[ARM64 runtime evidence](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46225273250/artifacts/15301874406)

The job exited 1 during WebView producer staging. Gradle found zero publication
tasks where the fixture requires the WebView metadata and Desktop tasks.
Independent consumer execution remains pending. The narrow Ubuntu ARM64
staging run `46252972044` confirmed that deferred lookup also saw zero tasks.
The follow-up invokes the exact root and Desktop publication paths directly.
It checks each task's repository and coordinates before execution, then checks
both task markers and the staged artifacts.
[Narrow staging failure](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46252972044/artifacts/15306698345) · [Direct task selection](https://github.com/NativeCmpKit/NativeCmpKit/commit/21ca6cf6cef4248abe114de5e14274cb095bfab8)

The direct retry confirmed the root publication task was absent. The narrow
producer now supplies Kotlin's non-native publication opt-in on Linux ARM64,
matching the established 23-root staging workflow. Run `46255372876`, attempt
1, job `141322664917`, on `bd2b1a62` executed both local publication tasks and
exited 0 in 167.07 seconds. The metadata and Desktop artifacts passed all 903
checks, with identical before and after source and package inventories. The
full ARM64 SDK and independent consumer job has its own execution scope.
[Direct task failure](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46254891830/artifacts/15307199254) · [Successful staging](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46255372876/artifacts/15307653605) · [Full ARM64 run](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46255812825)

## Timestamp-pinned Linux ARM64 build and consumer

Run `46255812825`, attempt 1, job `141324053900`, built the SDK at
`bd2b1a621550eeae0971b17ad0893dfcc65c7fe0`. Gradle exited 0 in 3h38m48s after
executing all 148 tasks. The SDK emitted eight JavaFX JARs and 22 AArch64 ELF
libraries. The native ABI inspection confirmed glibc 2.35 and zero shared GCC
or C++ runtime dependencies. The six staged JavaFX modules matched the public
and protected JVM declarations and JPMS exports and transitive requires of
ordinary OpenJFX 21.0.13.

All four HTTP/1 tests passed. The peer observed cancellation before fixture
cleanup in each case. Sixteen repeat requests reached peer EOF, with 24 open
file descriptors both before and after. On one HTTP/2 connection, the peer
received `RST_STREAM CANCEL` for stream 1 and completed streams 3 and 5.
Navigation timings stayed within the specified performance margins.

Both WebView publication tasks executed. Static inspection passed all 903
checks. The Gradle Module Metadata and POM-only consumers each executed
and passed three tests with zero failures, errors or skips. Their actual runs
verified public Stop, navigation replacement and disposal of the staged WebView.

The first timestamp-pinned ARM64 build supplies 32 WebKit ELF section records.
The earlier ARM64 build used different source timestamps, and 29 of its 30 SDK
binary hashes match. A second matching-input build is required to verify
binary reproducibility. The artifact ZIP SHA-256 is
`323e2febc14fbf23122f0800f6b8613939e24ce927673a6de34f1642d6d4104c`.
[Authenticated build and consumer artifact](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46255812825/artifacts/15316275200)

## macOS Media build on Xcode 26

The first macOS ARM64 run exited 1 at `:media:buildMacGStreamer` after executing
36 Gradle tasks. OpenJFX used the proper `arm64` compiler target but passed
`ARCH=aarch64` to the Media makefiles. Their check for `arm64` consequently
enabled `-msse2`, which Apple Clang 21 rejected on ARM64. The setup verified
the pinned CMake, Xcode 26.6 and SDK 26.5. The run ended before native
cancellation and consumer tests.
[Failed run and source evidence](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/46277644375/artifacts/15316912809)

The macOS profile backports Kevin Rushforth's reviewed OpenJFX fix for
JDK-8393895. It removes the obsolete SSE2 flag from the three macOS Media
makefiles. The source lock binds the upstream patch, all exact 21u input
hashes, and all three resulting hashes. The SDK verifier checks those files
before and after compilation. Other Desktop hosts continue with the original
cancellation patch. Full SDK and packaged consumer qualification on macOS
requires a hosted retry.
[Upstream fix and review](https://github.com/openjdk/jfx/commit/3fd289f7bead5905d6fd947175e9f60e695d8685)

## Production qualification

Production qualification additionally requires a repeatable image and toolchain, matching native corresponding sources and notices for every shipped classifier, dependency provenance and security review, and ABI and packaged consumer results on Linux x64, Linux ARM64, macOS x64, macOS ARM64 and Windows x64. Verify public Stop, repeated loads, navigation replacement and disposal while work is pending. Observe peer termination, resource accounting after repeated use, concurrent isolation, and performance against the ordinary dependency. The physical-device and publication gates are required independently.
