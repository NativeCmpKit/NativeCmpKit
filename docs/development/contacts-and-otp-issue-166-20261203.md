# Issue #166 · Contacts picker and OTP

[Issue #166](https://github.com/NativeCmpKit/NativeCmpKit/issues/166) adds two APIs in `io.github.apdelrahman1911.nativecmpkit.permissions`. The contacts launcher returns one selected contact. The OTP launcher returns a code from a consented message or an origin-bound browser credential. Both launchers are owned by composition and accept one request at a time.

| Target | Contacts | OTP |
| --- | --- | --- |
| Android | `PickContact` uses the returned contact URI and reads supplementary fields when the provider permits it. An existing contacts permission allows a fallback query constrained to the selected ID. | The Play Services SMS User Consent flow uses a sender-permission-protected receiver and the activity result from the consent screen. Native views can use `enableSmsOtpAutofill()`. |
| iOS device and simulator | ContactsUI presents `CNContactPickerViewController` on the Compose view controller. The picker supplies the selected fields without requiring Contacts authorization. | The launcher reports `Unsupported` for SMS retrieval. `UITextField.enableOneTimeCodeAutofill()` enables the system keyboard's one-time-code suggestions. |
| JS and WasmJS | The launcher reports `Unsupported` and exposes whether the browser offers `navigator.contacts.select`. | WebOTP uses the browser's origin-bound credential and an abortable request. Set the HTML input's `autocomplete` attribute to `OTP_AUTOCOMPLETE`. |
| Desktop JVM | The launcher reports `Unsupported`. | SMS retrieval reports `Unsupported`. The parser can validate codes supplied by the host. |

## Host integration

- Android apps that already ship the Google Play Services SMS User Consent client can supply `LocalAndroidSmsUserConsentStarter`. In the adapter, call `SmsRetriever.getClient(context).startSmsUserConsent(senderAddress)` and report `Started`, `Unavailable`, or `Failed`. The default launcher returns `Unsupported` without an adapter. The library owns receiver registration, consent presentation, the deadline, and result delivery. The Android result includes SMS text only after activity consent. Cancelling an open consent request ends delivery and waits for the activity result before accepting a new launch. [SMS User Consent integration](https://developers.google.com/identity/sms-retriever/user-consent/request)
- On web, the credential supplies the code and the browser verifies the origin. `rawMessage` is null. Requests that require sender or message-body metadata return `Unsupported` before contacting WebOTP. [WebOTP integration](https://developer.chrome.com/docs/identity/web-apis/web-otp)
- `OtpCodeParser` defaults to 4–8 ASCII digits. It accepts a standalone code, a labelled OTP, or an origin footer. Alphanumeric mode requires at least one digit. Sender, domain, and keyword predicates apply when configured. A domain footer parsed from raw SMS is message content and requires server-side verification. Ambiguous labelled candidates, recognized dates, currency amounts, URLs, and phone numbers are excluded.
- Contacts and OTP stay in memory for the current request. Optional phone and email lists can be empty when a provider only grants basic contact fields. The feature uses the existing dependency catalog and adds no permission declarations.

## Verification

Base revision `b8a6e49cad34f3c2e7379c35a6b0d138e65d138e` on `t3/contacts-otp-issue-166`. The source checks ran against the base and the platform checks used the new feature sources. Local compiler checks used Kotlin 2.4.20, JDK 17, and dependency bytes matched against the existing Gradle SHA-256 policy.

| Check | Exit | Evidence |
| --- | ---: | --- |
| Full Gradle matrix, gate allocation `e7dc825ce01a` | 1 | Zero tests executed. Gradle reported 12 Google artifacts with missing checksums across 39 task failures. The Linux runner also disables Apple simulator tests. |
| Desktop and browser Gradle retry, gate request `e1ddbbe7bbd2` | 75 | Zero tests executed. The 25-second admission window expired before Gradle started. |
| Focused JVM JUnit | 0 | Eight passed, including seven parser/consent contract tests and one desktop contacts launcher test. |
| Android and iOS compile | 0 | The Android, iOS device, and iOS Simulator feature and test sources compiled independently. Zero Android host, device, or iOS simulator tests executed. |
| Kotlin/JS and Kotlin/WasmJS in headless Chrome | 0 each | 11 passed per target. Seven parser/consent contract tests, one contact capability test, and three WebOTP fixture tests ran in each engine. The fixture supplies browser credentials and does not receive real SMS. |
| `python3 scripts/audit/source_inventory.py --check` | 0 | 607 historical files and 479 source files matched. |
| `python3 scripts/development/validate_resolutions.py --check` | 0 | 164 of 164 resolution mappings matched. |
| `python3 scripts/audit/validate_audit.py` | 0 | 164 findings and 424 locations checked in a disposable, fully materialized snapshot. The original sparse worktree exits 1 with 109 missing evidence links. |
| `python3 scripts/migration/verify_migration.py` | 0 | All 663 checks passed in a disposable, fully materialized snapshot after recovering a missing Git commit from origin. The original sparse worktree exits 1 because it lacks `docs/migration/git/upstream-refs.txt`. |
| `python3 scripts/dependencies/check_metadata.py --source .` | 0 | 2,712 root SHA-256 artifact entries and 400 standalone convention-plugin entries. |

The admitted Gradle command used the following task list.

```sh
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk
export CHROME_BIN=/opt/google/chrome/chrome
contacts=:nativecmpkit-permissions:nativecmpkit-permissions-contacts
core=:nativecmpkit-permissions:nativecmpkit-permissions-core
vps-build run --profile normal --memory-gib 5 --max-wait 30 \
  --label task44-contacts-otp -- ./gradlew --max-workers=2 --no-configuration-cache --continue \
  "$contacts:desktopTest" "$core:desktopTest" \
  "$contacts:testAndroidHostTest" "$core:testAndroidHostTest" \
  "$contacts:jsBrowserTest" "$core:jsBrowserTest" \
  "$contacts:wasmJsBrowserTest" "$core:wasmJsBrowserTest" \
  "$contacts:iosSimulatorArm64Test" "$core:iosSimulatorArm64Test"
```

The retry used the same flags with `--max-wait 25` and only the desktop and browser tasks. The first admission request also exhausted its 25-second RAM window and exited 75. The focused JVM run compiled the added common and desktop sources with `K2JVMCompiler` and the Compose compiler plugin, then ran `JUnitCore` with `OtpCodeParserTest` and `DesktopContactPickerTest`. The standalone browser harness used the Kotlin JS/Wasm compiler with common, web, and target fragments and executed the test bodies in separate headless Chrome processes. The migration and audit checks used `git archive HEAD -- . ':(exclude)scripts/ci/test_javafx_ordinary_success_trace.py'` in a disposable detached worktree. The recovery command was `git fetch --no-tags --no-write-fetch-head origin ca6241c38928b7a5d6c93a390174da292ea34b86`. Native compilation used `kotlinc-native -produce library` for each iOS target and `K2JVMCompiler` with the SDK 37 Android jar for Android.

Real Android contact URI grants, the system consent prompt, and iOS ContactsUI presentation still require device or owned UIKit host verification.
