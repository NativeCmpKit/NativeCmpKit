# TASK-52 · Permissions audit and TASK-44 verification

Reviewed the 12 issue records in [PERM-permissions.json](resolutions/PERM-permissions.json) against their current source and regressions. The source base was `09fe95c817f7aa882585f4ee53399a04b62a40c6` on `t3/task-52-permission-issues-audit`. The commands below used that base with the permission changes in this commit. The host ran Linux x86_64 with JDK 17, Gradle wrapper 9.7.1, Android SDK platform 37.0, and Kotlin/Native 2.4.20.

## Issue results

“Per JVM target” counts the same common cases once on desktop and once on the Android host. The rows overlap and cannot be summed. iOS references in this table identify simulator test sources included in Kotlin/Native compilation. Device procedures use the [P1–P7 acceptance matrix](../testing/nativecmpkit-physical-device-verification.md#permissions-and-lifecycle).

| Issue | Automated coverage and disposition | Physical-device or owned-host evidence still required |
| --- | --- | --- |
| #19 · PERM-004 | Android planner and runner cover API 29 staging, API 30 Settings-only behavior, and API 31 fine+coarse and approximate results. A cancelled foreground stage now completes the full map from current grants and skips the second dialog. The new host regression supplies an existing coarse grant while cancelling a fine upgrade on API 29. | P1 · API/target SDK and manifest matrix, OS prompt order, approximate choice, and the Settings route for background access. |
| #20 · PERM-008 | The production serial coordinator has 27 cases per JVM target for order, aliases, mixed grant/deny, overlap, empty completion, stale replies, and disposal. The iOS public batch and empty-batch fixtures exercise the Compose owner and callback isolation. | P3 · Actual iOS prompt order and mixed outcomes for the specified pairs, repeated launch, and scene replacement. |
| #21 · PERM-009 | Four background-location policy cases per JVM target cover Always-only grant and the explicit WhenInUse upgrade. The iOS helper suite covers the 60-second deadline with a controlled timer, repeated WhenInUse, and a retired timer firing during a later request. A new regression covers a deadline that completes while its cancellation handle is being installed. | P4 · Actual Always upgrade, deferred prompt, Allow Once, Settings recovery, denial, restriction, and timing. |
| #22 · PERM-011 | Calendar policy and configuration suites have eight cases per JVM target. The iOS dispatch and native configuration fixtures keep the iOS 16 legacy selector and exact purpose key separate from the iOS 17+ APIs. They cover unavailable version information and invalid or missing key values. | P5 · Minimum-OS link and install plus legacy-key-only grant, denial, restriction, and Settings. |
| #23 · PERM-013 | Nine local-network policy and request-owner cases per JVM target cover timeout, native error, cleanup, and passive uncertainty. Two new iOS helper tests assert that reads and refreshes create zero probes, and that missing configuration and an inactive app prevent publication with distinct outcomes. | P6 · Native Bonjour and privacy prompt, advertisement cleanup, slow response versus refusal, inactivity, and alias handling. |
| #107 · PERM-006 | The SDK 34 Robolectric composition regression covers revocation on resume and observer disposal. The shared state and operation-owner regressions cover revocation of a previously granted snapshot and suppression of stale reads. | P1/P3 · One-time grants, real Settings revocation and resume, process recreation where the OS restarts the app, and Apple scene refresh. |
| #109 · PERM-010 | Four foreground-location policy cases per JVM target cover terminal-state and precision policy. Both iOS location helpers now confirm that the delegate event still matches current authorization before consuming a pending callback. Added one stale-event and one immediate-timeout regression per helper. Existing iOS fixtures cover modern/deprecated duplicate callbacks, reentry, independent owners, and disposal. | P4 · Actual Core Location delegate order, races between owners, late signals, and cleanup across prompt and app lifecycle changes. |
| #110 · PERM-012 | The eight Calendar cases per JVM target also cover write-only authorization as usable for WriteCalendar and requestable for ReadCalendar. iOS dispatch fixtures check the full-access upgrade and distinct modern usage keys. | P5 · Real write-only grant, creating an event, explicit read upgrade, and reading it back with correctly configured keys. |
| #111 · PERM-014 | Nine Bluetooth cases per JVM target cover authorization independent of power, slow polling, deadline, disposal, and cleanup even when a callback throws. Source review confirmed the native adapter retains its Objective-C delegate and clears the forwarding closure on stop. | P6 · Weak delegate survival through GC, real manager queues and hardware states, and native scan and timer cleanup. |
| #112 · PERM-015 | Five notification policy cases per JVM target include registration-before-result for eligible authorization and zero attempts for denied or local-only requests. iOS fixtures cover already authorized, provisional, ephemeral, and freshly granted status. A new test covers a synchronous application callback throwing after reentering a fresh remote request. | P7 · Signed-host Main-thread APNs attempts, AppDelegate token/error callbacks, and entitlement control. |
| #113 · PERM-016 | Android host tests distinguish approximate location and selected-media scope. Common policy cases cover restricted, approximate, limited, write-only, provisional, and ephemeral access. The legacy two-case status and optional details provider remain compatible at the source level. | P1/P3/P4 · Native version and scope transitions, temporary precision, an App Clip for ephemeral status, and the independent binary compatibility fixtures. |
| #118 · PERM-024 | A new Android host regression uses the real registrations at API 28, 29, 30, 32, 33 and 37. It checks the end of the legacy write gate, the legacy read and audio boundaries, and the absence of any all-files request. Storage accessor KDoc directs hosts to scoped access. | P2 · Real legacy/scoped variants and shared-storage operations, app-owned and SAF access, and the dedicated all-files variant. |

TASK-44 (#166) uses an SDK 34 Robolectric fixture for scoped contact-provider queries, and a separate one for sender-permission-protected SMS broadcasts and the consent activity result. Real contact URI grant behavior, the Play Services consent prompt and SMS delivery, and iOS ContactsUI presentation remain device or owned UIKit host checks.

## Reproduction

The first pass used Gradle's strict dependency verification and the following Bash commands. Each `--rerun` applies to the immediately preceding task.

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk
export PATH="$JAVA_HOME/bin:$PATH"
modules=(core camera gallery location background-location bluetooth contacts calendar notifications wifi microphone)
host_tasks=()
ios_tasks=()
for module in "${modules[@]}"; do
  project=":nativecmpkit-permissions:nativecmpkit-permissions-$module"
  host_tasks+=("$project:desktopTest" --rerun "$project:testAndroidHostTest" --rerun)
  ios_tasks+=("$project:compileKotlinIosSimulatorArm64" --rerun "$project:compileTestKotlinIosSimulatorArm64" --rerun)
done
common=(--max-workers=1 --no-configuration-cache '-Dorg.gradle.jvmargs=-Xmx1536m -Dfile.encoding=UTF-8' -Pkotlin.compiler.execution.strategy=in-process --continue --console=plain)
ios=(-Pkotlin.native.enableKlibsCrossCompilation=true -Pkotlin.native.home=/root/.konan/kotlin-native-prebuilt-linux-x86_64-2.4.20 )
vps-build run --profile light --memory-gib 2 --label task52-perms -- ./gradlew "${common[@]}" "${host_tasks[@]}"
vps-build run --profile light --memory-gib 2 --label task52-perms -- ./gradlew "${common[@]}" "${ios[@]}" "${ios_tasks[@]}"
```

Both strict commands exited 1. The host run (`70215943c6cf`) passed 110 desktop and 141 Android-host cases in 34 fresh XML reports with zero failures, errors or skips. The six passing OTP tests are included in the Android count. Contacts, Calendar, Notifications, Wi-Fi and Microphone host suites produced zero case reports. The strict iOS run (`6950b041d094`) completed six production and six test KLIB compilations before dependency verification blocked the other five modules. It executed zero tests.

Gradle reported ten distinct missing checksums for Google Maven `.module` files in the two strict attempts. For the diagnostic pass, every reported cached file was byte-compared with its HTTPS download from `https://dl.google.com/dl/android/maven2/` and the SHA-256 of the matching bytes was captured. The Android host run used the Maven-provided Linux `aapt2:9.4.0-15978811` daemon. Its jar SHA-256 was `f5bebd466ecf14d341fd465f2756a16d86052f29eb4532003d5ff7bcffd08de5`, which matches the tracked entry, and the binary reported `2.20-15978811`.

```bash
vps-build run --profile light --memory-gib 2 --label task52-perms -- ./gradlew "${common[@]}" --offline --dependency-verification lenient "${host_tasks[@]}"
vps-build run --profile light --memory-gib 2 --label task52-perms -- ./gradlew "${common[@]}" --offline --dependency-verification lenient "${ios[@]}" "${ios_tasks[@]}"
```

## Diagnostic results

The offline host command exited 0 (gate `c63f8d6fda20`). Fresh JUnit reports
show 139 desktop cases across 22 XML files and 173 Android-host cases across
28 XML files, with zero failures, errors or skips.

| Permission subproject | Desktop JVM | Android host |
| --- | ---: | ---: |
| core | 87 | 118 |
| camera | 2 | 2 |
| gallery | 4 | 4 |
| location | 4 | 4 |
| background-location | 4 | 4 |
| bluetooth | 9 | 9 |
| contacts | 5 | 8 |
| calendar | 8 | 8 |
| notifications | 5 | 5 |
| wifi | 9 | 9 |
| microphone | 2 | 2 |
| **Total** | **139** | **173** |

The TASK-44 subset passed `AndroidContactPickerTest` 4/4,
`AndroidOtpRetrieverTest` 6/6, `DesktopContactPickerTest` 1/1, and
`OtpCodeParserTest` 7/7 on each JVM target. The new API 29 cancellation and
storage mapping regressions are included in the Android core total. These
counts exclude repeat executions from the first pass.

The offline iOS command exited 0 (gate `7f9a0155ba76`). All 11
`compileKotlinIosSimulatorArm64` and all 11
`compileTestKotlinIosSimulatorArm64` tasks executed and produced KLIB manifests.
The seven new iOS cases were compiled. This Linux build performed zero
iOS links, simulator or device test executions. No hosted run was dispatched.

The diagnostic warnings covered the same ten missing metadata files as the
strict attempts. Each cached file matched Google's published bytes before
and after the offline runs. The diagnostic pass leaves the repository's
strict verification failure reproducible until those missing checksums are
resolved. The P1–P7 acceptance rows and TASK-44 device checks remain open.

## Changed files

- `docs/development/permissions-audit-verification-20261203.md`
- [BackgroundLocationPermissionHelper.kt](../../nativecmpkit-permissions/background-location/src/iosMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/helper/BackgroundLocationPermissionHelper.kt)
- [BackgroundLocationPermissionHelperTest.kt](../../nativecmpkit-permissions/background-location/src/iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/helper/BackgroundLocationPermissionHelperTest.kt)
- [AndroidPermissionRequestTest.kt](../../nativecmpkit-permissions/core/src/androidHostTest/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/AndroidPermissionRequestTest.kt)
- [AndroidPermissionRequestPlan.kt](../../nativecmpkit-permissions/core/src/androidMain/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/AndroidPermissionRequestPlan.kt)
- [StoragePermissions.kt](../../nativecmpkit-permissions/core/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/StoragePermissions.kt)
- [LocationPermissionHelper.kt](../../nativecmpkit-permissions/location/src/iosMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/helper/LocationPermissionHelper.kt)
- [LocationPermissionHelperTest.kt](../../nativecmpkit-permissions/location/src/iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/helper/LocationPermissionHelperTest.kt)
- [NotificationAuthorizationOwner.kt](../../nativecmpkit-permissions/notifications/src/iosMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/helper/NotificationAuthorizationOwner.kt)
- [RemoteNotificationPermissionHelperTest.kt](../../nativecmpkit-permissions/notifications/src/iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/helper/RemoteNotificationPermissionHelperTest.kt)
- [WifiPermissionHelper.kt](../../nativecmpkit-permissions/wifi/src/iosMain/kotlin/io.github.apdelrahman1911.nativecmpkit/permissions/helper/WifiPermissionHelper.kt)
- [WifiPermissionHelperTest.kt](../../nativecmpkit-permissions/wifi/src/iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/permissions/helper/WifiPermissionHelperTest.kt)
