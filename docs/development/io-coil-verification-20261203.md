# IO and Coil host verification, 2026-12-03

TASK-48 covers IO-008 (#45), IO-019 (#55) and IO-021 (#57) on
`t3/task-48-io-coil-fixes`. The changes were tested in the worktree based on
`e39c0d1e60d5048559e4055ee5b89b448fdb2069`, with Gradle 9.7.1, Kotlin 2.4.20,
Coil 3.6.2 and OpenJDK 17.

## Behavior and test coverage

- IO-021. Native and JVM fetches transfer a streaming source to Coil.
  The fetcher retains ownership through MIME lookup and image-source creation.
  A cancellation check before handoff closes the resource currently owned by
  the fetcher. Desktop tests cover this handoff and exercise an injected failing
  or suspended decoder through the actual Coil pipeline. Android host tests
  exercise the latter two paths with real JVM file descriptors supplied through
  a controlled resolver. Both suites have byte-for-byte parity checks.
- IO-021. The additive `KmpFileKeyer` can be registered alongside the existing
  fetcher factory. It adds keying for regular local files with a known size
  and mtime. The desktop default decoder test verifies a memory-cache hit,
  replaces a PNG with an equal-length PNG, advances the mtime and verifies
  fresh pixels under a different cache key. The Android host keyer test varies
  timestamp and size independently and checks that a content URI has no
  automatic key. When a write can preserve both metadata fields, provide an
  application-owned revision in the request key or disable memory caching.
- IO-021. The host streaming probe writes a 4096 × 3072, 24-bit BMP from a
  reusable row and reads all 37,748,790 bytes with a fixed scratch buffer and
  checksum. It asserts an 8,192-byte high-water mark for the consumer's
  encoded Okio buffer and, where supported, a 4 MiB upper bound on
  per-thread allocation during the synchronous fetch. This measures encoded
  staging through the actual file or provider stream. Decoded bitmap, native
  heap, process RSS and browser memory are outside the measurement. Use a
  background dispatcher for blocking file reads and choose a bounded request
  size for decoding.
- IO-008. The iOS stream owns a separate lease from the bookmark. The
  platform-neutral ownership tests cover overlapping leases, close ordering,
  open and close failures, and cancellation. They use controlled leases.
  Apple security-scope and bookmark behavior still need native execution.
- IO-019. A pure Android tree URI now uses the root document URI for MIME
  lookup as it already does for other metadata. Metadata falls back when a
  provider denies the MIME query or rejects the URI. Android host cases cover
  file and folder URIs, root and child metadata, a single document, controlled
  metadata permission denial and an unavailable provider. Robolectric uses
  controlled provider behavior. Device grants, Binder lifecycle and named
  providers require their own evidence.

## Commands and results

The VPS gate admitted each Gradle attempt at 2 GiB and one CPU slot. Commands
below share these environment values and flags.

```sh
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ANDROID_HOME=/opt/android-sdk
run_task48() {
  vps-build run --profile light --memory-gib 2 --label task48-io-coil \
    --max-wait 180 -- ./gradlew "$@" --max-workers=1 --no-configuration-cache \
    '-Dorg.gradle.jvmargs=-Xmx1536m -Dfile.encoding=UTF-8' \
    -Pkotlin.compiler.execution.strategy=in-process
}

run_task48 :nativecmpkit-io:desktopTest :nativecmpkit-file-picker-coil:desktopTest

run_task48 :nativecmpkit-io:desktopTest --rerun \
  :nativecmpkit-file-picker-coil:desktopTest --rerun \
  :nativecmpkit-io:testAndroidHostTest --rerun \
  :nativecmpkit-file-picker-coil:testAndroidHostTest --rerun --continue

run_task48 :nativecmpkit-io:desktopTest --rerun \
  :nativecmpkit-file-picker-coil:desktopTest --rerun \
  :nativecmpkit-io:testAndroidHostTest --rerun \
  :nativecmpkit-file-picker-coil:testAndroidHostTest --rerun \
  -Pandroid.aapt2FromMavenOverride=/opt/android-sdk/build-tools/36.0.0/aapt2 \
  --continue
```

The first command exited 1 after Gradle configured before the shared test
source-directory edit. IO ran 25 tests and Coil reached test compilation.
The second command exited 1. IO ran 29 tests with zero failures. Coil
ran seven tests successfully and reported a JUnit initialization failure for a
new test whose JVM return type needed to be `Unit`. Both Android host suites
executed zero tests. Gradle's strict verification rejected the cached
`com.android.tools.build:aapt2:9.4.0-15978811` Linux jar and POM because the
checksums are missing from the verification metadata. The SDK override in the
third command uses the installed AAPT2 for local diagnostics and keeps strict
verification enabled.

The third command exited 0. All four requested tasks executed, with these
counts from their JUnit XML.

| Host | Gradle task | XML suites | Executed | Failures | Errors | Skipped |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| Linux JVM | `:nativecmpkit-io:desktopTest` | 7 | 29 | 0 | 0 | 0 |
| Linux JVM | `:nativecmpkit-file-picker-coil:desktopTest` | 4 | 26 | 0 | 0 | 0 |
| Android host JVM | `:nativecmpkit-io:testAndroidHostTest` | 9 | 35 | 0 | 0 | 0 |
| Android host JVM | `:nativecmpkit-file-picker-coil:testAndroidHostTest` | 1 | 7 | 0 | 0 | 0 |

Both streaming probes consumed the entire image and recorded 8,192 peak
buffered bytes. The synchronous fetch allocated 294,312 bytes on desktop and
1,984 bytes in the Android host fixture. These per-thread allocation totals
bound newly allocated heap during fetch and exclude the decoder.

The stdout logs, JUnit XML and pinned-AAPT2 verification report are retained in
the VPS evidence directory for TASK-48. This run provides local host evidence.
Apple, Android device, browser and independent packaged consumer execution
counts are all zero. Issue closure still depends on the original acceptance
criteria.
