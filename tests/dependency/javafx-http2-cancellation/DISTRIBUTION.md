# Supported OpenJFX distribution, private preparation only

NativeCmpKit supports `io.github.apdelrahman1911.nativecmpkit.openjfx:javafx-{base,graphics,controls,media,web,swing}:21.0.13.1-nativecmpkit.1`
on `linux`, `linux-aarch64`, `mac`, `mac-aarch64`, and `win`. Public publication,
signing and release remain **DEFERRED** pending explicit final authorization.
A prepared archive is not a release approval.

## Application resolution

Declare all six classifier artifacts together. Producer WebView dependencies
are `compileOnly`: its POM/module metadata must remain host-neutral. Application
runtime coordinates use the adopted group/version, not the producer's OS.

For NativeCmpKit source builds and samples, use either:

```
./gradlew :nativecmpkit-webview:desktopTest -PnativecmpkitJavaFxRepositoryUrl=https://YOUR-HOST/maven/
./gradlew :nativecmpkit-webview:desktopTest -PnativecmpkitJavaFxFallbackRepository=stage/repository
```

The HTTPS repository must serve the full Maven files and six `-notices.zip`
classifier attachments at the paths in `fallback-sha256.tsv`. The verifier
extracts and pins every legal file from those attachments, including on Central. TLS verification, SHA-256 verification,
all six modules and all notices are mandatory. HTTP, redirects and embedded
credentials are rejected. Locally generated verified snapshots are caches,
not portable URLs; no consumer recipe contains a developer's machine path.
An explicit `-PnativecmpkitJavaFxDistribution=adopted` without a repository
selects Maven Central after publication. Until the coordinates and notice attachments
are available there, use a complete hosted repository. Maven Central supports
the notice classifier ZIPs; root-level `legal/` URLs are not required remotely.

Before release, an invocation without a repository or distribution property
uses `stock-prepublication` (`org.openjfx:21.0.13`) with a visible warning.
It preserves historical strict-verification and offline development builds.
It is not the supported transport-cancellation runtime. Adopted mode never
silently downgrades after a 404, TLS failure, missing notice or changed hash.
Do not advertise a stock-prepublication test as patched-runtime evidence.

Independent application Gradle:

```kotlin
repositories { maven { url = uri(providers.gradleProperty("javafxRepository").get()) } }
listOf("base", "graphics", "controls", "media", "web", "swing").forEach {
    dependencies.add("implementation", "io.github.apdelrahman1911.nativecmpkit.openjfx:javafx-$it:21.0.13.1-nativecmpkit.1:$classifier")
}
```

Use `distribution_consumer.py --repository-url https://YOUR-HOST/maven/`
(or `--repository stage/repository`) with `--classifier`, `--gradle ./gradlew`,
`--maven mvn`, and a new `--output`. It first verifies the complete pin/notice
set, runs independent Gradle strict verification and six-module API compilation,
then independent Maven compilation and checks the actual Maven classpath hashes.
Its generated POM uses `${javafxRepository}` and all six classifier dependencies.
This resolver check executes zero native cancellation cases; run the probe too.

## Build each host, then assemble all five

The registered `javafx-distribution.yml` has five `distribution-*` manual
choices. Dispatch only after coordinating the two-heavy-job project cap
(including queued/reserved jobs); it intentionally has no five-way matrix.
The job reuses the existing pinned source-SDK recipe from `build-native-libs.yml`,
including the native compilers, WebKit/Media, source-clock pin, HTTP/1 cases,
HTTP/2 sibling/recovery stream checks, lifecycle and API tests. The original
independent packaged WebView consumer runs on disposable qualification
coordinates; the added independent consumer runs on adopted coordinates.

Download each successful `openjfx-distribution-*` artifact. Failed jobs retain
`openjfx-rebuild-evidence-*`, including newly built JARs, strictly for comparison:
**do not publish those**. If rebuild bytes differ from `fallback-sha256.tsv`,
staging must fail. Review source/build differences, obtain fresh acceptance,
and allocate a distinct version/pins; never rewrite the held pins just to pass.

For each host's existing verified SDK/consumer stage:

```
python3 -B fallback_repository.py stage --classifier linux --source-stage sdk-evidence/javafx-maven --sdk-legal source/build/sdk/legal --repository stage/linux
python3 -B fallback_repository.py probe --classifier linux --repository stage/linux --output probe/linux
```

Use the corresponding classifier on its matching host. The probe runs four
HTTP/1 cases, one HTTP/2 `RST_STREAM(CANCEL)` with sibling/recovery traffic,
and sixteen repeated closures. It verifies copies before and after execution.

```
python3 -B distribution_packager.py combine --repositories stage/linux stage/linux-aarch64 stage/mac stage/mac-aarch64 stage/win --output stage/all
python3 -B distribution_packager.py bundle --repository stage/all --source-folder stage/source --receipts receipts --output openjfx-21.0.13.1-nativecmpkit.1.tar.gz
```

`receipts/` holds the exact historical GitHub artifact ZIPs named `linux.zip`,
`linux-aarch64.zip`, `mac.zip`, `mac-aarch64.zip`, `win.zip`; hashes and run/job
identities are in the generator. The bundle enforces 82 pinned repository files
(30 classified JARs, 6 POMs, 6 empty JARs, 6 notice ZIPs, 34 legal files). It also carries the
full source archive, GPLv2+CE, assembly/additional license texts, notices, SBOM,
unsigned provenance, and a SHA-256 manifest. Nothing uploads to Central. Recheck a retained archive with
`distribution_packager.py verify-bundle --archive openjfx-21.0.13.1-nativecmpkit.1.tar.gz`.

## Corresponding source and installation

Obtain the complete `openjdk/jfx21u` Git object tree at
`5497f2f46abff58bea405b310fb6c9670686709e` (tag `21.0.13.1+1`, tree
`da752df02e00bee383a8aa139d6eda2e3fd05e55`). Keep the Git checkout for the
build scripts: `verify_source_sdk.py` verifies the tag, commit, tree and patches.
The archive generator reads Git objects directly, includes every upstream Java
and native WebKit/Media file, and verifies archive blobs against the exact Git
tree. It does not substitute a Java sources JAR or an upstream download link.

Fetch the exact external native source archives listed in `source-sdk-lock.json`
(Libav 9.14/11.4/12.1, FFmpeg 3.3.3/4.0.2/5.1.2/6.0, ICU 77.1 source), then:

```
python3 -B distribution_packager.py source --source source/jfx21u --materials materials --output stage/source
```

The source tarball contains `upstream/openjfx.tar`, exact raw commit/tag objects, the complete Git tree
manifest, all patches, build/verification tooling, the lock, external native
source archives, these instructions and the hosted workflow recipe. Tar member
order, modes, ownership and gzip timestamp are deterministic. Its manifest
binds every member by SHA-256. Binary reproducibility is a separate, unproven
property; deterministic packaging does not prove deterministic compilers.

For an offline source checkout, unpack `corresponding-source.tar.gz` and run
`python3 tests/dependency/javafx-http2-cancellation/restore_source_checkout.py
--bundle-root . --output restored` (one command). This verifies every source
blob, restores the exact commit/tag objects and records a shallow boundary;
no upstream Git history or network is needed to reproduce the checked source
identity. The output is `restored/openjfx`. External toolchains/test inputs
still follow their locked acquisition recipe.

To rebuild, use the included workflow recipe on the matching OS with JDK 17.
Run `verify_source_sdk.py prepare` on a clean tagged Git checkout; it applies
`cancel-response-future.patch` everywhere, `macos-media-xcode26.patch` on macOS
and `windows-webkit-build.patch` on Windows after verifying exact input hashes.
Use the locked external build materials. Linux x64 runs `build_linux_x64.sh`
inside its digest-pinned manylinux image; Linux ARM64 uses the documented GCC
12.3.0/Jammy toolchain; macOS uses Xcode and pinned CMake; Windows uses the
pinned Cygwin inputs, MSVC/clang and `/Brepro` recipe. Preserve toolchain reports.
Then run `verify_source_sdk.py verify` and `compare-api`, stage the six JARs,
run `distribution_consumer.py` and `fallback_repository.py probe`. The recipe
also records ABI floors: Linux x64 glibc 2.17, Linux ARM64 glibc 2.35, macOS 11,
Windows 10. System codecs/fonts and their notices remain host-specific.

Applications install all six selected JARs and preserve the distribution's
legal directory and source-access information in their installer. OpenJFX
is GPLv2 with Classpath Exception; WebKit, GStreamer and other components have
additional licenses (including LGPL obligations). Do not relicense these under
NativeCmpKit's Apache-2.0 license. An incomplete advisory inventory, unsigned
provenance, absent final-coordinate host test, or absent source archive leaves
the external release gate open. See the dated distribution/security record.
