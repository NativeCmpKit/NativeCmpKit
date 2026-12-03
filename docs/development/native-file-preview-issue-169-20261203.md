# Native file preview for Issue #169

`nativecmpkit-share` exposes an experimental file-preview launcher in
`io.github.apdelrahman1911.nativecmpkit.share`. The existing share entry
points and native bridges continue to use their existing contracts.
[Issue #169](https://github.com/NativeCmpKit/NativeCmpKit/issues/169)

```kotlin
@OptIn(ExperimentalNativeCmpKitApi::class)
@Composable
fun PreviewButton(file: KmpFile, onResult: (PreviewResult) -> Unit) {
    val launcher = rememberFilePreviewLauncher(onResult)
    Button(
        onClick = { launcher.launch(PreviewContent(file, title = "Report")) },
        enabled = launcher.capabilities.isAvailable,
    ) {
        Text("Preview file")
    }
}
```

Use `launch(file)` to rely on platform metadata. An explicit MIME type must
be a concrete media type such as `application/pdf`. Android and the browser
use the hint for dispatch. Desktop and Quick Look infer the type from the
file and its name. Quick Look uses the optional title. Android passes it
as a viewer hint that a receiving app may ignore. Desktop and browser
viewers choose their own titles.

The launcher uses the latest callback on the UI thread. Leaving the
composition suppresses pending callbacks and dismisses an owned Quick Look
controller. External viewers and successfully opened browser tabs stay open.
`Opened` means dispatch succeeded. A viewer may still reject the file or
choose to download it. `Dismissed` means the owned native viewer closed.
`Cancelled` means `cancel()` closed an owned preview. Use
`observesDismissal` to discover where cancellation and dismissal are
available. `Unsupported` means the platform, file type, or installed viewer
cannot perform the handoff. `Error` covers invalid input, inaccessible
files, blocked tabs and launch failures, with a cause when available.

| Target | Viewer | Capability and result |
| --- | --- | --- |
| Android | Implicit `ACTION_VIEW` | API available. Success reports `Opened`. Missing viewer reports `Unsupported`. |
| Desktop JVM | `java.awt.Desktop.open` | Requires a graphical environment with `Desktop.Action.OPEN`. Success reports `Opened`. |
| iOS arm64 | `QLPreviewController` | Single owned presentation. Reports `Dismissed` or `Cancelled` after cleanup. |
| iOS Simulator arm64 | `QLPreviewController` | Same implementation as iOS arm64. |
| JS | Browser tab backed by a Blob URL | Requires `window.open`, the object URL APIs, and a direct user gesture. Success reports `Opened`. |
| WasmJS | Browser tab backed by a Blob URL | Same browser behavior as JS. |

## Platform ownership

- Android checks URI readability on the IO dispatcher. A local `file:` URI
  must be in a path shared by a FileProvider at `<applicationId>.provider`.
  Callers with another provider can pass its `content:` URI directly. The
  intent grants temporary read access and lets Android resolve the viewer.
  Calling `startActivity` directly avoids false negatives from Android's
  package visibility filtering. The launcher skips a superseded Compose
  context and refuses a finishing, destroyed, or recreating activity.
  [Android file intents and URI grants](https://developer.android.com/training/package-visibility/use-cases#open-file)
- Quick Look holds the original file URL, one data source, one delegate and
  one security-scope lease. A second launch while active reports an error.
  The lease survives presentation and dismissal. The terminal path clears
  the native associations, closes the lease and releases launcher ownership
  before delivering a result. A successful security-scope start is paired
  with one stop. A readable sandbox file can use Quick Look without obtaining
  a security scope. UIKit attachment and native dismissal evidence determine
  when files are released. If UIKit leaves a presentation unattached through
  the admission deadline, the launcher detaches the item before releasing it
  and dismisses any late empty presentation.
  [Apple Quick Look controller](https://developer.apple.com/documentation/quicklook/qlpreviewcontroller)
- Desktop validates a readable regular file before handing it to the OS file
  association. The launcher exposes an internal opener seam for deterministic
  host tests. Availability may differ for individual file associations.
- The browser opens a blank tab synchronously, clears its opener and navigates
  it to a Blob URL. The launcher accepts PDF, plain text and selected raster,
  audio and video types. It excludes HTML, SVG and XML because Blob URLs
  inherit the creating app's origin. A successful navigation gets a
  60-second cleanup timer. Setup failures close the tab and revoke any
  allocated URL immediately. Large files and viewers that request data after
  URL revocation may need a fresh launch.

## Verification

The tests exercise desktop opener dispatch and failures, Android URI validation
and intent grants under Robolectric, browser object URLs and popup policy under
the JS and WasmJS Karma suites, and Quick Look item and request ownership.
`IosFilePreviewPresentationTest` uses the existing owned simulator application
to call the remembered API and inspect the actual Quick Look controller. The
controlled iOS unit tests count lease releases. They cannot establish that an
external provider granted a security-scoped URL. The Android host tests inspect
the grant-bearing intent. Recipient access requires separate device evidence.

### Source receipts

The checked source was based on `b8a6e49cad34f3c2e7379c35a6b0d138e65d138e`
with the preview changes overlaid. The task worktree omits archived evidence
through sparse checkout. Its migration and audit commands exited 1. A
hydrated linked worktree exposed a pre-existing invalid reflog entry in the
shared Git store. The receipts below are from an independent clone with the
archived evidence materialized.

| Command | Exit | Result |
| --- | ---: | --- |
| `python3 scripts/migration/verify_migration.py` | 0 | 663 checks, including independent restoration of both upstream bundles |
| `python3 scripts/audit/validate_audit.py` | 0 | 164 findings, 424 checked locations, zero structural errors |
| `python3 scripts/audit/source_inventory.py --check` | 0 | 607 tracked files and 479 source files matched the pinned audit baseline |
| `python3 scripts/development/validate_resolutions.py --check` | 0 | 164 of 164 unique resolutions and mappings validated |

### Runtime receipts

The local runs used JDK 17, the repository wrapper and Android SDK platform
37.0. Chrome required a local `--no-sandbox` wrapper because the VPS
session ran as root. The first invocation below exited 75 before Gradle
started because of VPS memory admission.

```sh
vps-build run --profile normal --label task43-preview --memory-gib 5 --max-wait 180 -- \
  ./gradlew :nativecmpkit-share:desktopTest :nativecmpkit-share:testAndroidHostTest \
  :nativecmpkit-share:jsBrowserTest :nativecmpkit-share:wasmJsBrowserTest \
  --max-workers=2 --no-configuration-cache --continue --console=plain
```

The second invocation exited 1 after 144 task executions and 9 cache hits.
The desktop share main sources compiled. The share JNI task needed
`rustup` on `PATH`. Strict dependency verification stopped Android,
browser and iOS dependency resolution because the repository metadata did
not list `com.android.tools.build:aapt2:9.4.0-15978811` for Linux.

```sh
vps-build run --profile normal --label task43-preview --memory-gib 5 --max-wait 180 -- \
  ./gradlew :nativecmpkit-share:desktopTest :nativecmpkit-share:testAndroidHostTest \
  :nativecmpkit-share:jsBrowserTest :nativecmpkit-share:wasmJsBrowserTest \
  :nativecmpkit-share:compileKotlinIosArm64 :nativecmpkit-share:compileTestKotlinIosSimulatorArm64 \
  -Pkotlin.native.enableKlibsCrossCompilation=true \
  --max-workers=2 --no-configuration-cache --continue --console=plain
```

The third invocation added the installed pinned Rust toolchain to `PATH` and
selected the installed Kotlin/Native 2.4.20 distribution and Android SDK
36.0.0 AAPT2 binary. It kept strict dependency verification enabled. The
gate exited 75 before Gradle started with 7.7 GiB available against a
10.0 GiB admission requirement.

```sh
vps-build run --profile normal --label task43-preview --memory-gib 5 --max-wait 180 -- \
  ./gradlew :nativecmpkit-share:desktopTest :nativecmpkit-share:testAndroidHostTest \
  :nativecmpkit-share:jsBrowserTest :nativecmpkit-share:wasmJsBrowserTest \
  :nativecmpkit-share:compileKotlinIosArm64 :nativecmpkit-share:compileTestKotlinIosSimulatorArm64 \
  -Pkotlin.native.enableKlibsCrossCompilation=true \
  -Pkotlin.native.home=/root/.konan/kotlin-native-prebuilt-linux-x86_64-2.4.20 \
  -Pandroid.aapt2FromMavenOverride=/opt/android-sdk/build-tools/36.0.0/aapt2 \
  --max-workers=2 --no-configuration-cache --continue --console=plain
```

| Suite | Added cases | Executed |
| --- | ---: | ---: |
| Desktop JVM `desktopTest` | 5 | 0 |
| Android JVM `testAndroidHostTest` | 6 | 0 |
| JS Chrome `jsBrowserTest` | 6 | 0 |
| WasmJS Chrome `wasmJsBrowserTest` | 6 | 0 |
| iOS simulator Quick Look contract and owned UIKit application | 5 | 0 |

The local Apple attempt requested compilation only. Quick Look runtime
verification requires a macOS runner with a booted iOS simulator and the
`iosSimulatorArm64ApplicationTest` task. No hosted run was dispatched from
this implementation worktree.
