# TASK-108 verification entry points

These helpers distinguish source/helper tests, package builds, and actual native
execution. None authorizes publishing or substitutes for device acceptance.

## iOS saver boundary

`FileSaverStagingTest` independently checks nonempty, empty and null payloads,
including exact byte readback and NFC/NFD-equivalent filenames. The separate
`FileSaverStagingFailurePresentationTest` requires the real owned UIKit host:
it uses an overlong valid leaf to make Foundation actually refuse a write/copy,
then exercises each public launcher, requires one error with no presented
controller/result, and reads back the caller's unchanged source. KLIB compilation
alone does not execute those UIKit assertions.

## Publication notices and BUILD-006

`run_platform_acceptance_lane.py`'s BUILD-006 path previously invoked staging
without preparing the native dependency license reports required by
`verifyPublicationNotices`. The module build scripts both use the shared native
configuration; changing their publications or removing the notice gate would
hide the missing prerequisite. The Share build script is also source-pinned.

Use the explicit preflight before the unchanged staging invocation (inside the
build gate, with JDK17 and the pinned Rust toolchain on PATH):

```sh
python3 -B tests/consumer/stage_verification_publications.py \
  --registry-cache /absolute/public-cargo-cache/registry/cache/crates-io-index \
  --targets desktop
```

The driver uses locked/offline metadata and the existing checksum-bound crate
collector, including the reviewed source supplement catalog. Both complete
collections must exist before Gradle snapshots the notice archives. Missing
archives, changed lock bindings, or missing texts fail closed. The driver never
fetches alternative versions, rewrites license evidence, or overwrites an old
collection. `--prepare-only` installs complete reports without running Gradle.
Material completeness is not legal clearance or full publication readiness.
CI integration of this entry point belongs to the workflow/lane owner.

## Independent Android API23 build contract

```sh
python3 -B tests/consumer/run_android_min_sdk23.py \
  --repository /absolute/candidate/verification-repo --version 0.1.0-preview.1 \
  --scratch /absolute/new/disposable-consumer \
  --gradlew /absolute/producer/gradlew --aapt /absolute/android-sdk/build-tools/37.0.0/aapt
```

This copies a finite standalone app fixture into a new directory. Its exclusive
candidate repository supplies all 23 library roots; Gradle checks exact resolved
artifact bytes and rejects project substitution. Java compiles public Picker,
Share, IO and WebView types. `assembleDebug` runs the real manifest merger, then
`aapt dump badging` verifies the produced APK still declares exactly API23.
There are no manifest overrideLibrary waivers. Desktop-only staging cannot
supply this check: Android publications are required. An APK build is not a
permission, lifecycle, or content-provider test on an API23 device.

## Swift-import API comparison

```sh
python3 -B tests/consumer/compare_swift_framework_api.py \
  --baseline /absolute/baseline/NativeCmpKit.framework \
  --candidate /absolute/candidate/NativeCmpKit.framework \
  --arch arm64 --output /absolute/evidence/swift-api.json
```

Run on macOS against actual separately linked frameworks for the same platform,
architecture and build configuration. The helper compares the generated ObjC
header exposed to Swift and actual defined global exports (`xcrun nm -gUj`). It
retains file hashes and reports removals/additions. It conservatively rejects
any header line change, addition or reordering, including changed Swift names,
availability, nullability and preprocessor context; formatting/comment changes
may therefore require review. Added exports alone pass. This is not a Swift compiler/client execution or a platform ABI proof.

## Cross-origin Authorization

Historical fixture and acceptance sources remain hash-pinned. New
`AndroidCrossOriginAuthorizationTest` and `IosCrossOriginAuthorizationTest`
exercise the public state and navigator paths with an initial dummy credential,
a real redirect to a different loopback port, and a real second-origin document
and subresources. They require zero Authorization observations at that origin,
even if both public entry points behave identically. Select each new test in a
fresh owned platform process; the iOS test needs an owned content-policy fixture
with the `headers` method and its existing environment bindings. It must not
share the single-use `headers` lease with the historical header test.

For an existing authenticated iOS policy receipt, add the stricter gate:

```sh
python3 -B tests/consumer/verify_cross_origin_authorization.py /absolute/content-policy-receipt.json
```

This checks positive initial auth, complete destination traffic, and zero leaked
auth. Original source/JUnit/process/receipt validation remains mandatory. Raw
counter fixtures in Python tests are source controls, never native evidence.
The production Android and iOS loaders supply additional headers only on explicit
loads; they do not implement redirect forwarding/reinjection. Redirect behavior
is owned by the actual platform engines, so neither source inspection nor a host
unit test alone establishes the cross-origin runtime contract.

## AppKit failure and owner balance stress

The existing `appkit_stress_post_task65` macOS process-main entry now always runs
`no_key_window` and `missing_content_view` alongside `operation_stress` and
`appkit_main_queue_stress`. Each unavailable-parent case runs 32 cycles, verifies
UNAVAILABLE without preemptive cancellation, drains the main queue, and checks
zero live UI owners, zero registry entries and released weak Completion owners.
The nil-content case also checks that its owned NSWindow is eventually released.
It requires a real graphical macOS session that grants an owned key window;
failure to acquire one is a failed precondition, not a skip/pass. The existing
optional live-picker stress remains separately selectable. These assertions
complement ASan execution; they are not a report of an ASan/leaks run.
