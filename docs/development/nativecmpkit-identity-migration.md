# NativeCmpKit namespace migration

The owner approved a package and module rename across active code, including the
JVM and native interfaces. This supersedes the package-retention provisions of
ADR 0001 and ADR 0008. The public Kotlin root and Maven group are
`io.github.apdelrahman1911.nativecmpkit`. Gradle project paths and artifact IDs use
`nativecmpkit-*`. The sample Swift framework is `NativeCmpKit`. The native crate
and JNI loader identities use the same branding. See the
[current identity manifest](../migration/current-identity.json).

The original license, attribution, imported history and historical receipts keep
their original identities. The old JVM binary linkage fixture belongs to the
pre-rename baseline. The Android host-test shim in `android.webkit` must remain
in the platform package to invoke its package-private test constructor.

## Upstream PR review

The GitHub API returned five open pull requests at the review snapshot. The
comparison uses the starting development revision `d968257f`.

| PR and reviewed head | Decision |
| --- | --- |
| [#556](https://github.com/MohamedRejeb/Calf/pull/556) `482f517d` | The reported detached-coordinate crash uses three iOS `onPlaced` callbacks. Our dropdown uses a UIKit button, and the two bars use a UIKit host that measures and lays out its own view. The corresponding iOS implementations do not query detached Compose coordinates. No guard or upstream reproduction fixture was copied. |
| [#555](https://github.com/MohamedRejeb/Calf/pull/555) `cd14bf2e` | The equality fix targets the split-view tab controller introduced by #553. Our navigation module has no `IosTabController` or native list-detail tab host. The existing standalone tab-item delegate uses Objective-C pointer identity and checks current membership. |
| [#554](https://github.com/MohamedRejeb/Calf/pull/554) `68dbdfe5` | The default creation extras fix applies to the `NavEntryScope` introduced by #553. Our navigation module has no such entry owner. |
| [#553](https://github.com/MohamedRejeb/Calf/pull/553) `53f502a7` | The PR introduces a different Navigation 3 implementation, foldables, a bar host, a toolchain update, and a redesigned sample. Importing those changes would expand the task. The Material dropdown and minute validation, cross-origin requested-URL tracking, desktop inline HTML, and Android icon resource enablement already have independent implementations here. Our iOS bar layout, sheet/picker behavior, calendar semantics, and popover ownership differ. The upstream diff does not establish the corresponding device behavior on this branch. |
| [#552](https://github.com/MohamedRejeb/Calf/pull/552) `d7f022d8` | The bitmap color/alpha failure has an independent fix and native pixel tests. NativeCmpKit also invalidates images after density and layout-direction changes. Painter images and richer appearance are new APIs. Its positional reuse of equal-count tab items would invalidate our stale-selection test on reorder, so that implementation was not imported. |

The hosted `identity-*` profiles report results for separate desktop, Android
host, browser, package staging, iOS simulator and UIKit application scopes. Historical source-projection and full verification
profiles require separate results. The identity profiles do not issue an
offline-tooling reuse certificate.

`identity-apple-appkit-share` runs the six outstanding AppKit lifecycle cases on
macOS ARM64 and verifies their original Rust reports in the same job. It keeps
the broader historical-tooling qualification as a separate integration gate.

The [physical-device checklist](../testing/nativecmpkit-physical-device-verification.md)
covers manual Android, iPhone and iPad release verification.

The manual tag preflight on this branch targets `NativeCmpKit/NativeCmpKit`.
It checks the tag against the checked-out revision and the history of `main`,
then checks the identity manifest against the Gradle modules that apply the
publication plugin. All 23 roles from the published preview, including Geo
and Navigation, use the `nativecmpkit-*` artifact prefix for the migrated
candidate. The build-only Maps project is outside this publication set. Keep
the published preview tag and its history. Packages,
releases, Pages and deployments remain gated pending the physical-device check
and the existing release requirements.

The hosted staging checks read the JNI methods from both published Desktop
bridge classes and compare their names with the Rust declarations and the
actual exports in the matching native binaries. Each host keeps the results in
`ci-identity/jni-exports.json` for File Picker and Share.

## Integration review against `main`

The review uses `main` at `a2c48c0b9ebf3524192e680ecd4becc1f2880bb8`. The
integration candidate keeps the published preview available through its original
tag, with Git retaining the earlier release scripts, notes and coordinates.

| Main behavior | Migration disposition |
| --- | --- |
| UIKit bar tint and VoiceOver, action-sheet anchoring, and alerts with omitted empty text | Preserve these in the migrated native bar and alert managers. Their ownership and stale-event checks remain in place. |
| Range highlighting limited by the displayed month | Preserve the main-queue coalescing, latest rule and bound snapshots, and post-disposal suppression in the migrated backend. The simulator ran six UIKit cases and three OS-version cases. See the [hosted receipt and physical exercise](../testing/ios-range-highlighting.md). |
| Bitmap ownership and Cupertino icon accessibility | Preserve the migrated CoreGraphics-owned pixel allocation, explicit premultiplication, sRGB, and private-glyph semantics behavior. Adapt the main-only invalid-bitmap-dimension and icon-only button semantics cases. Retain the existing ownership and memory suites and the [accessibility scenarios](../testing/cupertino-icon-accessibility.md). |
| Desktop MIME filters and Coil streaming | Preserve main's rejection of unsupported entries in comma-separated filters, with the migration branch's explicit extension validation and locale-safe lookup. Coil uses the Kotlin IO to Okio stream adapter and keeps cancellation and source ownership coverage. |
| Foundation copies and Desktop cookie scope | Keep the migrated checked Foundation copies and duplicate-name cookie path/domain handling. These changes have separate native or runtime verification routes. |
| Native packaging and versioned release | The current 23-root stage and independent artifact verifier cover the native identity, licenses and generated metadata. The former tag-triggered deployment cannot establish current release eligibility. The destination tag preflight remains read-only and checks the migrated coordinates. |
| Desktop WebView runtime | The existing `main` dependency selects standard OpenJFX 21.0.13, where transport cancellation remains unresolved. Source and binary qualification runs separately until an adoptable dependency passes the matching desktop and independent consumer checks. |

## Desktop Cookie source planning

Run the migrated finite planner to check the current source inputs and get the
exact four common and JDK Cookie test selectors.

```sh
python3 -B scripts/ci/cookie_common_jdk_plan.py --focus common-jdk4 --module nativecmpkit-webview
```

The plan requires two original JUnit reports from the Desktop task. Network
cookie fixtures retain their own platform qualification and release gates.

## Android provider cancellation

The API 35 remote IO cancellation fixture opens the granted tree URI through
`ContentProviderClient.openFile`. Android 15 routes a read-only
`ContentResolver.openFileDescriptor` call through a wildcard typed-open path
that discards the cancellation signal in `DocumentsProvider`. The client passes
the signal directly to the provider's open operation. The fixture still requires
the actual resulting `OperationCanceledException`, no transferred descriptor,
and independent provider, socket and worker cleanup. The separate positive
case exercises the public `KmpFile` stream through `ContentResolver`. See the
[Android 15 resolver](https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-15.0.0_r1/core/java/android/content/ContentResolver.java#1741),
[DocumentsProvider](https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-15.0.0_r1/core/java/android/provider/DocumentsProvider.java#1366)
and [ContentProviderClient](https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-15.0.0_r1/core/java/android/content/ContentProviderClient.java#407).
