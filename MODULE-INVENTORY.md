# Module inventory

Compiled-source inventory at `814f2d7961ef2f520f72f445776144270c0d680e`. [Public declaration index](docs/handover/PUBLIC-API-INDEX.md) lists accessible-looking top-level Kotlin declarations; public members and binary compatibility require exact API/ABI review. [Publication status](PUBLICATION-STATUS.md) and [test outcomes](TEST-MATRIX.md) bind evidence to exact runs.

## nativecmpkit-camera-picker

rememberCameraPickerLauncher and camera configuration. Android intent/ActivityResult and UIKit camera/photo fallback. Desktop and browser are unsupported/stub. A simulator lifecycle receipt does not exercise physical hardware.

- `:nativecmpkit-camera-picker` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-camera-picker/src) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-camera-picker/build.gradle.kts).
- Main source sets (files): `androidMain` (1), `commonMain` (2), `desktopMain` (1), `iosMain` (1), `webMain` (1). Test source sets (Kotlin files): `androidDeviceTest` (8), `androidHostTest` (4), `commonTest` (3), `iosTest` (3).
- Gradle dependency expressions including test scopes: `libs.activity.compose`, `libs.androidx.compose.ui.test.junit4`, `libs.androidx.compose.ui.test.manifest`, `libs.androidx.test.core`, `libs.androidx.test.junit`, `libs.androidx.test.runner`, `libs.compose.foundation`, `libs.junit`, `libs.kotlin.test`, `libs.kotlinx.coroutines.core`, `libs.kotlinx.coroutines.test`, `libs.robolectric`, `projects.nativecmpkitIo`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## nativecmpkit-core

PlatformContext, LocalPlatformContext and opt-in markers. Android Context versus non-Android abstraction.

- `:nativecmpkit-core` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-core/src) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-core/build.gradle.kts).
- Main source sets (files): `androidMain` (2), `commonMain` (4), `nonAndroidMain` (2). Test source sets (Kotlin files): no dedicated test files in this leaf.
- Gradle dependency expressions including test scopes: `libs.compose.foundation`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## nativecmpkit-cupertino-icons

CupertinoIcon, CupertinoIcons and typed symbol catalogues. Generated Compose font resources and accessibility semantics. Resource packaging needs installed-app pixel and metadata checks.

- `:nativecmpkit-cupertino-icons` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-cupertino-icons/src) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-cupertino-icons/build.gradle.kts).
- Main source sets (files): `commonMain` (5). Test source sets (Kotlin files): `desktopTest` (1).
- Gradle dependency expressions including test scopes: `compose.desktop.currentOs`, `libs.compose.components.resources`, `libs.compose.foundation`, `libs.compose.material3`, `libs.compose.ui.test`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## nativecmpkit-file-picker

rememberFilePickerLauncher, rememberFileSaverLauncher, MIME/extension/folder and settings. Android SAF/photo picker, iOS document/photo UI, browser file input/download and Desktop Rust/JNI. Backend constraints differ.

- `:nativecmpkit-file-picker` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-file-picker/src) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-file-picker/build.gradle.kts).
- Main source sets (files): `androidMain` (7), `commonMain` (7), `desktopMain` (18), `iosMain` (10), `jsMain` (4), `wasmJsMain` (4), `webMain` (3). Test source sets (Kotlin files): `androidDeviceTest` (6), `androidHostTest` (13), `commonTest` (1), `desktopTest` (19), `iosTest` (16), `jsTest` (3), `wasmJsTest` (3), `webTest` (4).
- Gradle dependency expressions including test scopes: `compose.desktop.currentOs`, `libs.activity.compose`, `libs.androidx.compose.ui.test.junit4`, `libs.androidx.compose.ui.test.manifest`, `libs.androidx.core`, `libs.androidx.test.core`, `libs.androidx.test.junit`, `libs.androidx.test.runner`, `libs.compose.foundation`, `libs.junit`, `libs.kotlin.test`, `libs.kotlinx.browser`, `libs.kotlinx.coroutines.core`, `libs.kotlinx.coroutines.test`, `libs.robolectric`, `projects.nativecmpkitIo`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## nativecmpkit-file-picker-coil

KmpFileFetcher and Coil registration. Stream, memory bounds and cancel/error ownership depend on the backend.

- `:nativecmpkit-file-picker-coil` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-file-picker-coil/src) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-file-picker-coil/build.gradle.kts).
- Main source sets (files): `androidMain` (2), `commonMain` (1), `desktopMain` (1), `iosMain` (1), `nonAndroidMain` (1), `webMain` (1). Test source sets (Kotlin files): `androidHostTest` (1), `desktopTest` (2), `iosTest` (1), `jsTest` (1), `wasmJsTest` (1), `webTest` (1).
- Gradle dependency expressions including test scopes: `compose.desktop.currentOs`, `libs.coil`, `libs.junit`, `libs.kotlinx.coroutines.core`, `libs.kotlinx.coroutines.test`, `libs.kotlinx.io.okio`, `libs.robolectric`, `projects.nativecmpkitCore`, `projects.nativecmpkitIo`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## nativecmpkit-geo

Coordinates, deterministic geometry/distance and location tracking. Android Play Services and Apple CoreLocation are distinct from portable math or provider-unavailable paths.

- `:nativecmpkit-geo` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-geo/src) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-geo/build.gradle.kts).
- Main source sets (files): `androidMain` (3), `commonMain` (9), `desktopMain` (1), `iosMain` (1), `jsMain` (1), `wasmJsMain` (1). Test source sets (Kotlin files): `androidDeviceTest` (3), `androidHostTest` (4), `commonTest` (2), `desktopTest` (1), `nonAndroidTest` (1).
- Gradle dependency expressions including test scopes: `libs.androidx.test.core`, `libs.androidx.test.junit`, `libs.androidx.test.runner`, `libs.appcompat`, `libs.compose.foundation`, `libs.junit`, `libs.kotlinx.coroutines.android`, `libs.kotlinx.coroutines.core`, `libs.kotlinx.coroutines.test`, `libs.lifecycle.extensions`, `libs.play.services.location`, `libs.robolectric`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## nativecmpkit-io

KmpFile, metadata, source and byte access. Android URI provider lifetimes, Foundation ownership, JVM streams and browser File/Blob.

- `:nativecmpkit-io` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-io/src) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-io/build.gradle.kts).
- Main source sets (files): `androidMain` (6), `commonMain` (6), `desktopMain` (5), `iosMain` (7), `jsMain` (1), `wasmJsMain` (1), `webMain` (6). Test source sets (Kotlin files): `androidDeviceTest` (18), `androidHostTest` (7), `commonTest` (1), `desktopTest` (5), `iosTest` (6), `jsTest` (1), `wasmJsTest` (1), `webTest` (2).
- Gradle dependency expressions including test scopes: `libs.androidx.core`, `libs.androidx.test.core`, `libs.androidx.test.junit`, `libs.androidx.test.runner`, `libs.coil`, `libs.documentfile`, `libs.junit`, `libs.kotlin.test`, `libs.kotlinx.browser`, `libs.kotlinx.coroutines.core`, `libs.kotlinx.coroutines.test`, `libs.kotlinx.io.core`, `libs.robolectric`, `projects.nativecmpkitCore`, `projects.nativecmpkitFilePickerCoil`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## nativecmpkit-navigation

Adaptive navigation host, routes, state and restore. Compose navigation integration. The Navigation 3 split-view entry owner from upstream #553 is absent.

- `:nativecmpkit-navigation` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-navigation/src) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-navigation/build.gradle.kts).
- Main source sets (files): `androidMain` (2), `commonMain` (14), `desktopMain` (2), `iosMain` (2), `jsMain` (2), `wasmJsMain` (2). Test source sets (Kotlin files): `androidDeviceTest` (1), `commonTest` (4), `desktopTest` (3), `iosTest` (1).
- Gradle dependency expressions including test scopes: `compose.desktop.currentOs`, `libs.android.navigation.compose`, `libs.androidx.compose.ui.test.junit4`, `libs.androidx.compose.ui.test.manifest`, `libs.androidx.test.core`, `libs.androidx.test.junit`, `libs.androidx.test.runner`, `libs.compose.foundation`, `libs.compose.material3`, `libs.compose.ui.test`, `libs.junit`, `libs.kotlin.test`, `libs.kotlinx.coroutines.test`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## nativecmpkit-permissions-background-location

Background/Always transitions. Real OS grants and unsupported-target results remain separate gates.

- `:nativecmpkit-permissions:nativecmpkit-permissions-background-location` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/background-location/src) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/background-location/build.gradle.kts).
- Main source sets (files): `androidMain` (1), `commonMain` (2), `desktopMain` (1), `iosMain` (2), `jsMain` (1), `wasmJsMain` (1). Test source sets (Kotlin files): `commonTest` (1).
- Gradle dependency expressions including test scopes: `projects.nativecmpkitPermissions.nativecmpkitPermissionsCore`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## nativecmpkit-permissions-bluetooth

Bluetooth request. Real OS grants and unsupported-target results remain separate gates.

- `:nativecmpkit-permissions:nativecmpkit-permissions-bluetooth` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/bluetooth/src) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/bluetooth/build.gradle.kts).
- Main source sets (files): `androidMain` (1), `commonMain` (3), `desktopMain` (1), `iosMain` (2), `jsMain` (1), `wasmJsMain` (1). Test source sets (Kotlin files): `commonTest` (2).
- Gradle dependency expressions including test scopes: `projects.nativecmpkitPermissions.nativecmpkitPermissionsCore`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## nativecmpkit-permissions

Umbrella re-exports permissions core and all ten feature registrations.

- `:nativecmpkit-permissions` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/build.gradle.kts).
- Main source sets (files): `commonMain` (1). Test source sets (Kotlin files): no dedicated test files in this leaf.
- Gradle dependency expressions including test scopes: `projects.nativecmpkitPermissions.nativecmpkitPermissionsBackgroundLocation`, `projects.nativecmpkitPermissions.nativecmpkitPermissionsBluetooth`, `projects.nativecmpkitPermissions.nativecmpkitPermissionsCalendar`, `projects.nativecmpkitPermissions.nativecmpkitPermissionsCamera`, `projects.nativecmpkitPermissions.nativecmpkitPermissionsContacts`, `projects.nativecmpkitPermissions.nativecmpkitPermissionsCore`, `projects.nativecmpkitPermissions.nativecmpkitPermissionsGallery`, `projects.nativecmpkitPermissions.nativecmpkitPermissionsLocation`, `projects.nativecmpkitPermissions.nativecmpkitPermissionsMicrophone`, `projects.nativecmpkitPermissions.nativecmpkitPermissionsNotifications`, `projects.nativecmpkitPermissions.nativecmpkitPermissionsWifi`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## nativecmpkit-permissions-calendar

Calendar access. Real OS grants and unsupported-target results remain separate gates.

- `:nativecmpkit-permissions:nativecmpkit-permissions-calendar` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/calendar/src) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/calendar/build.gradle.kts).
- Main source sets (files): `androidMain` (1), `commonMain` (2), `desktopMain` (1), `iosMain` (2), `jsMain` (1), `wasmJsMain` (1). Test source sets (Kotlin files): `commonTest` (2), `iosTest` (1).
- Gradle dependency expressions including test scopes: `projects.nativecmpkitPermissions.nativecmpkitPermissionsCore`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## nativecmpkit-permissions-camera

Camera authorization. Real OS grants and unsupported-target results remain separate gates.

- `:nativecmpkit-permissions:nativecmpkit-permissions-camera` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/camera/src) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/camera/build.gradle.kts).
- Main source sets (files): `androidMain` (1), `commonMain` (2), `desktopMain` (1), `iosMain` (2), `jsMain` (1), `wasmJsMain` (1). Test source sets (Kotlin files): `commonTest` (1).
- Gradle dependency expressions including test scopes: `projects.nativecmpkitPermissions.nativecmpkitPermissionsCore`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## nativecmpkit-permissions-contacts

Contacts permission. Real OS grants and unsupported-target results remain separate gates.

- `:nativecmpkit-permissions:nativecmpkit-permissions-contacts` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/contacts/src) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/contacts/build.gradle.kts).
- Main source sets (files): `androidMain` (1), `commonMain` (2), `desktopMain` (1), `iosMain` (2), `jsMain` (1), `wasmJsMain` (1). Test source sets (Kotlin files): `commonTest` (1).
- Gradle dependency expressions including test scopes: `projects.nativecmpkitPermissions.nativecmpkitPermissionsCore`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## nativecmpkit-permissions-core

Permission types/status, registration, lifecycle and request operations. Real OS grants, sequencing, aliases and stale callbacks need native evidence.

- `:nativecmpkit-permissions:nativecmpkit-permissions-core` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/core/src) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/core/build.gradle.kts).
- Main source sets (files): `androidMain` (7), `commonMain` (11), `desktopMain` (4), `iosMain` (9), `jsMain` (4), `wasmJsMain` (4). Test source sets (Kotlin files): `androidDeviceTest` (10), `androidHostTest` (7), `commonTest` (4), `desktopTest` (2), `iosTest` (3), `jsTest` (1), `nonAndroidTest` (2), `wasmJsTest` (1).
- Gradle dependency expressions including test scopes: `libs.activity.compose`, `libs.androidx.test.core`, `libs.androidx.test.junit`, `libs.androidx.test.runner`, `libs.compose.foundation`, `libs.junit`, `libs.kotlinx.coroutines.core`, `libs.kotlinx.coroutines.test`, `libs.robolectric`, `projects.nativecmpkitPermissions.nativecmpkitPermissionsGallery`, `projects.nativecmpkitPermissions.nativecmpkitPermissionsNotifications`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## nativecmpkit-permissions-gallery

Media library authorization. Real OS grants and unsupported-target results remain separate gates.

- `:nativecmpkit-permissions:nativecmpkit-permissions-gallery` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/gallery/src) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/gallery/build.gradle.kts).
- Main source sets (files): `androidMain` (1), `commonMain` (2), `desktopMain` (1), `iosMain` (2), `jsMain` (1), `wasmJsMain` (1). Test source sets (Kotlin files): `commonTest` (1).
- Gradle dependency expressions including test scopes: `projects.nativecmpkitPermissions.nativecmpkitPermissionsCore`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## nativecmpkit-permissions-location

Foreground location. Real OS grants and unsupported-target results remain separate gates.

- `:nativecmpkit-permissions:nativecmpkit-permissions-location` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/location/src) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/location/build.gradle.kts).
- Main source sets (files): `androidMain` (1), `commonMain` (2), `desktopMain` (1), `iosMain` (2), `jsMain` (1), `wasmJsMain` (1). Test source sets (Kotlin files): `commonTest` (1).
- Gradle dependency expressions including test scopes: `projects.nativecmpkitPermissions.nativecmpkitPermissionsCore`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## nativecmpkit-permissions-microphone

Microphone authorization. Real OS grants and unsupported-target results remain separate gates.

- `:nativecmpkit-permissions:nativecmpkit-permissions-microphone` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/microphone/src) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/microphone/build.gradle.kts).
- Main source sets (files): `androidMain` (1), `commonMain` (2), `desktopMain` (1), `iosMain` (2), `jsMain` (1), `wasmJsMain` (1). Test source sets (Kotlin files): `commonTest` (1).
- Gradle dependency expressions including test scopes: `projects.nativecmpkitPermissions.nativecmpkitPermissionsCore`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## nativecmpkit-permissions-notifications

Notification authorization and registration. Real OS grants and unsupported-target results remain separate gates.

- `:nativecmpkit-permissions:nativecmpkit-permissions-notifications` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/notifications/src) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/notifications/build.gradle.kts).
- Main source sets (files): `androidMain` (2), `commonMain` (2), `desktopMain` (1), `iosMain` (3), `jsMain` (1), `wasmJsMain` (1). Test source sets (Kotlin files): `commonTest` (1).
- Gradle dependency expressions including test scopes: `projects.nativecmpkitPermissions.nativecmpkitPermissionsCore`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## nativecmpkit-permissions-wifi

Wi-Fi permission and iOS path handling. Real OS grants and unsupported-target results remain separate gates.

- `:nativecmpkit-permissions:nativecmpkit-permissions-wifi` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/wifi/src) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-permissions/wifi/build.gradle.kts).
- Main source sets (files): `androidMain` (1), `commonMain` (3), `desktopMain` (1), `iosMain` (2), `jsMain` (1), `wasmJsMain` (1). Test source sets (Kotlin files): `commonTest` (2).
- Gradle dependency expressions including test scopes: `projects.nativecmpkitPermissions.nativecmpkitPermissionsCore`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## nativecmpkit-share

Share item/content and launch. Android intent/URI grants, UIKit activity, AppKit/JNI and browser capability detection. Sharing availability differs from external activity completion.

- `:nativecmpkit-share` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-share/src) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-share/build.gradle.kts).
- Main source sets (files): `androidMain` (1), `commonMain` (4), `desktopMain` (4), `iosMain` (2), `jsMain` (1), `wasmJsMain` (1), `webMain` (2). Test source sets (Kotlin files): `androidDeviceTest` (3), `androidHostTest` (1), `commonTest` (1), `desktopTest` (7), `iosTest` (7), `jsTest` (2), `wasmJsTest` (2), `webTest` (2).
- Gradle dependency expressions including test scopes: `libs.activity.compose`, `libs.androidx.test.core`, `libs.androidx.test.junit`, `libs.androidx.test.runner`, `libs.compose.foundation`, `libs.junit`, `libs.kotlinx.browser`, `libs.kotlinx.coroutines.core`, `libs.kotlinx.coroutines.test`, `libs.robolectric`, `projects.nativecmpkitIo`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## nativecmpkit-ui

Adaptive and Cupertino buttons, switches, sliders, gestures, progress indicators, calendar/date/time, dialogs/action sheets, sheets, menus, scaffolds and bars. UIKit hosts on Apple, Material/Compose elsewhere, and experimental iOS 26 Liquid Glass.

- `:nativecmpkit-ui` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-ui/src) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-ui/build.gradle.kts).
- Main source sets (files): `androidMain` (2), `commonMain` (60), `desktopMain` (1), `iosMain` (55), `jsMain` (1), `materialMain` (21), `nonAndroidMain` (1), `wasmJsMain` (1). Test source sets (Kotlin files): `androidDeviceTest` (3), `androidHostTest` (2), `commonTest` (14), `desktopTest` (21), `iosGeometryTest` (2), `iosTest` (51), `jsTest` (3), `materialTest` (2), `wasmJsTest` (3).
- Gradle dependency expressions including test scopes: `compose.desktop.currentOs`, `libs.activity.compose`, `libs.androidx.compose.ui.test.junit4`, `libs.androidx.compose.ui.test.manifest`, `libs.androidx.test.core`, `libs.androidx.test.junit`, `libs.androidx.test.runner`, `libs.compose.foundation`, `libs.compose.material3`, `libs.compose.ui.test`, `libs.jetbrains.navigationevent.compose`, `libs.junit`, `libs.kotlin.test`, `libs.kotlinx.coroutines.android`, `libs.kotlinx.coroutines.core`, `libs.kotlinx.coroutines.swing`, `libs.kotlinx.coroutines.test`, `libs.kyant.backdrop`, `libs.kyant.shapes`, `libs.robolectric`, `projects.nativecmpkitCore`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## nativecmpkit-webview

WebView, WebViewState, WebViewNavigator, WebContent, request state, JS and cookies. Android WebView, WKWebView, Desktop JavaFX/WebKit and browser iframe. Browser sandbox and normal JavaFX cancels are distinct release gates.

- `:nativecmpkit-webview` · [source](https://github.com/NativeCmpKit/NativeCmpKit/tree/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-webview/src) · [build](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/nativecmpkit-webview/build.gradle.kts).
- Main source sets (files): `androidMain` (2), `commonMain` (7), `desktopMain` (2), `iosMain` (4), `jsMain` (2), `wasmJsMain` (2), `webMain` (4). Test source sets (Kotlin files): `androidDeviceTest` (8), `androidHostTest` (6), `commonTest` (5), `desktopTest` (21), `iosTest` (10), `jsTest` (1), `wasmJsTest` (1), `webTest` (10).
- Gradle dependency expressions including test scopes: `compose.desktop.currentOs`, `it`, `libs.activity.compose`, `libs.androidx.compose.ui.test.junit4`, `libs.androidx.compose.ui.test.manifest`, `libs.androidx.core`, `libs.androidx.test.core`, `libs.androidx.test.junit`, `libs.androidx.test.runner`, `libs.compose.foundation`, `libs.compose.material3`, `libs.junit`, `libs.kotlinx.browser`, `libs.kotlinx.coroutines.android`, `libs.kotlinx.coroutines.core`, `libs.kotlinx.coroutines.swing`, `libs.kotlinx.coroutines.test`, `libs.robolectric`.
- Production state: source implemented and root staged historically. Platform and consumer acceptance remains qualified only for the recorded scenarios.

## Samples, infrastructure and dormant code

- `sample:common`, `sample:android`, `sample:desktop`, `sample:web-js`, `sample:web-wasm` are sample/consumer applications. `sample/ios` owns Swift/Xcode host integration.
- `nativecmpkit-maps` is an included build-file placeholder, outside the 23 roots. Top-level `nativecmpkit-media` and `nativecmpkit-notifications` are dormant and excluded. The active permissions notifications module is separate.
- `convention-plugins` wires KMP and Android, JavaFX application runtime, Rust/native qualification, Maven variants and NOTICE carriage.
