# TASK-90 Android IO verification, 2026-12-04

[Issue #55 / IO-019](https://github.com/NativeCmpKit/NativeCmpKit/issues/55) remains open.
The worktree was based on `cf62a0e4af01c796edfdd62c3439f5c1d8f13d59`.
The final command verified the IO sources delivered with this record.

## Provider behavior and coverage

- Android metadata queries normalize a bare tree URI to its root document and
  preserve the grant prefix and opaque ID when the URI already represents a
  descendant. Existence uses the presence of a cursor row. DocumentsProvider MIME
  lookup uses the grant-checked document column. Openable providers continue to
  supply MIME through `getType`. Child enumeration preserves the original tree
  grant and distinguishes an empty listing from an unavailable one.
- Robolectric registers real `DocumentsProvider` fixtures under the
  ExternalStorage and Downloads authorities and a synthetic cloud authority.
  The fixture exercises root and nested metadata, an empty directory, a single
  document, provider replacement with a persisted bookmark, grant revocation
  and renewal, missing documents, an absent provider client, and a document
  with readable metadata whose stream throws `FileNotFoundException`.
- The device suite adds cloud-style IDs and nested and empty folders through the
  framework's in-process provider wrapper. The existing independent cross-UID
  fixture supplies the actual grant-revocation, disabled-provider and
  secondary-process restart scenarios. Those checks now include MIME and child
  lookup, an explicit null client after component disable and Binder death, and
  metadata recovery after restore.
- The Downloads instrumentation requires the exact toolbar title from the
  installed Downloads provider resources before looking for the seeded folder.
  Android 15 reference DocumentsUI requires a root with child support for
  `OPEN_TREE`, and the reference Downloads provider omits
  `FLAG_SUPPORTS_IS_CHILD`. This explains a possible root-admission failure and
  leaves installed Downloads behavior to the emulator. The test still requires
  an actual owned tree result from the Downloads authority.
  [DocumentsUI root filter](https://android.googlesource.com/platform/packages/apps/DocumentsUI/+/refs/tags/android-15.0.0_r1/src/com/android/documentsui/roots/ProvidersAccess.java)
  [Downloads root flags](https://android.googlesource.com/platform/packages/providers/DownloadProvider/+/refs/tags/android-15.0.0_r1/src/com/android/providers/downloads/DownloadStorageProvider.java)

## Local evidence

```sh
vps-build status
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ANDROID_HOME=/opt/android-sdk \
  vps-build run --profile normal --memory-gib 5 --label nativeCmpKit-task90 \
  --project-lock /root/.local/state/vps-build/locks/nativeCmpKit.lock --max-wait 1200 \
  -- ./gradlew :nativecmpkit-io:desktopTest --rerun :nativecmpkit-io:testAndroidHostTest --rerun \
  :nativecmpkit-io:assembleAndroidDeviceTest --continue --max-workers=1 --no-configuration-cache \
  '-Dorg.gradle.jvmargs=-Xmx1536m -Dfile.encoding=UTF-8' -Pkotlin.compiler.execution.strategy=in-process \
  -Pandroid.aapt2FromMavenOverride=/opt/android-sdk/build-tools/36.0.0/aapt2
```

The command used the installed SDK AAPT2 because strict Gradle verification
previously rejected the pinned Linux AAPT2 POM and JAR on this host. Strict
dependency verification stayed enabled.
[Prior AAPT2 evidence](io-coil-verification-20261203.md#commands-and-results)

The first invocation exited 1 after 2m 3s. Desktop ran 29 tests with zero
failures. Both Android test compilers rejected the fixture's inferred
cursor-row type, leaving zero Android test executions. The final invocation
exited 0 after 1m 1s, including fresh device-test Kotlin compilation and APK
assembly. Counts come from fresh JUnit XML.

| Gradle task | XML suites | Executed | Failures | Errors | Skipped |
| --- | ---: | ---: | ---: | ---: | ---: |
| `:nativecmpkit-io:desktopTest` | 7 | 29 | 0 | 0 | 0 |
| `:nativecmpkit-io:testAndroidHostTest` | 10 | 40 | 0 | 0 | 0 |
| `:nativecmpkit-io:assembleAndroidDeviceTest` | 0 | 0 | 0 | 0 | 0 |

Local logs, test XML and the APK SHA-256 are retained outside the checkout.
Device execution, genuine Downloads and commercial cloud tree acquisition,
and named-provider restart evidence are pending.
