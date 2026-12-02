# Exact workflow snapshot

Extracted from actual workflow source. Keep dispatches bounded by exact repo, profile, approved SHA and two-heavy-job capacity. Inputs below are source contracts, not permission to dispatch.

## build-native-libs.yml

[Exact workflow source](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/.github/workflows/build-native-libs.yml)

Dispatch/trigger/concurrency/permission declaration:

~~~yaml
# Modified for nativeCmpkit (2026-10-26): owner-authorized verification only.
# Manual native verification only. Reports-only recovery uploads; no native payload,
# signing, release or package publication.
name: NativeCmpKit native verification
on:
  workflow_dispatch:
    inputs:
      profile:
        description: Native scope; lock reproducibility and macOS recovery do not replay accepted UI suites
        type: choice
        required: true
        default: all
        options: [identity-linux, identity-linux-picker, identity-linux-picker-mime, identity-linux-webview, identity-linux-android, identity-linux-android-recovery, identity-linux-android-webview-device, identity-linux-android-webview-restore, identity-linux-android-consumer-webview, identity-linux-android-ownership, identity-linux-android-remote-io, identity-linux-android-remote-io-cancel, identity-linux-browser, identity-linux-browser-camera, identity-linux-package, identity-linux-arm64-package, identity-linux-consumer, identity-apple, identity-apple-app, identity-apple-ui, identity-apple-ui-pre26, identity-apple-ui-pre26-diagnostic, identity-apple-main-ui, identity-apple-ui-date-range, identity-apple-ui-bitmap-raster, identity-apple-ui-action-sheet, identity-apple-ui-ipad-popover, identity-apple-ui-ipad-rotation, identity-apple-camera, identity-apple-camera-disposal, identity-apple-ownership, identity-apple-appkit-share, identity-apple-webview, identity-apple-webview-restore, identity-apple-framework, identity-apple-sample, identity-linux-sample-automation, identity-apple-sample-automation, identity-apple-package, identity-apple-intel-package, identity-apple-consumer-package, identity-apple-consumer-desktop-package, identity-apple-consumer-wkwebview, identity-windows, identity-windows-share, identity-windows-package, openjfx-source-linux-x64, openjfx-source-linux-x64-compiler, openjfx-source-linux-arm64, openjfx-source-macos-x64, openjfx-source-macos-arm64, openjfx-source-windows-x64, webview-staging-linux-arm64, all, picker-jni-macos-domain, native-lock-reproducibility, native-lock-windows-source]
      ios_automation_backend:
        description: Native iPhone backend or an explicit UI Test Actions regression retest
        type: choice
        options: [axe-xctest, axe, xctest, retest, xctest-v440]
        default: axe-xctest
      apple_browser_only:
        description: For identity-apple-consumer-package, stage all roots and run only the packaged browser tests
        type: boolean
        default: false
permissions:
  contents: read
concurrency:
  group: nativecmpkit-native-${{ github.ref }}-${{ inputs.profile }}
  cancel-in-progress: false
~~~

Actual job/runner expressions:

~~~text
  openjfx-source-sdk:
    runs-on: ${{ fromJSON('{"openjfx-source-linux-x64":"ubuntu-24.04","openjfx-source-linux-x64-compiler":"ubuntu-24.04","openjfx-source-linux-arm64":"ubuntu-22.04-arm","openjfx-source-macos-x64":"macos-26-intel","openjfx-source-macos-arm64":"macos-26","openjfx-source-windows-x64":"windows-2022"}')[inputs.profile] }}
    timeout-minutes: 330
  webview-publication-staging:
    runs-on: ubuntu-22.04-arm
    timeout-minutes: 40
  native-check:
    runs-on: ${{ matrix.os }}
    timeout-minutes: 45
  native-lock-tooling:
    runs-on: ubuntu-24.04
    timeout-minutes: 5
  native-lock-reproducibility:
            runner: ubuntu-24.04
            runner: ubuntu-24.04-arm
            runner: macos-26
            runner: macos-26-intel
            runner: windows-2025
    runs-on: ${{ matrix.runner }}
    timeout-minutes: 45
  native-lock-windows-source:
    runs-on: windows-2025
    timeout-minutes: 45
  picker-jni-macos-domain:
    runs-on: macos-26
    timeout-minutes: 15
  identity-verification:
    runs-on: ${{ inputs.profile == 'identity-linux-arm64-package' && 'ubuntu-24.04-arm' || inputs.profile == 'identity-apple-intel-package' && 'macos-26-intel' || (inputs.profile == 'identity-apple-ui-pre26' || inputs.profile == 'identity-apple-ui-pre26-diagnostic') && 'macos-15' || (inputs.profile == 'identity-apple-camera' || inputs.profile == 'identity-apple-camera-disposal') && 'xcode-27' || startsWith(inputs.profile, 'identity-apple') && 'macos-26' || startsWith(inputs.profile, 'identity-windows') && 'windows-2025' || 'ubuntu-24.04' }}
    timeout-minutes: ${{ (inputs.profile == 'identity-apple-app' || inputs.profile == 'identity-apple-package' || inputs.profile == 'identity-apple-consumer-package' || inputs.profile == 'identity-apple-consumer-desktop-package' || inputs.profile == 'identity-apple-ownership' || inputs.profile == 'identity-apple-webview-restore' || startsWith(inputs.profile, 'identity-apple-ui') || inputs.profile == 'identity-apple-main-ui' || inputs.profile == 'identity-apple-framework' || startsWith(inputs.profile, 'identity-apple-sample') || inputs.profile == 'identity-linux-android-ownership') && 90 || 60 }}
~~~

## gradle.yml

[Exact workflow source](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/.github/workflows/gradle.yml)

Dispatch/trigger/concurrency/permission declaration:

~~~yaml
# Modified for nativeCmpkit (2026-10-26): owner-authorized, library-only verification.
# Verification only. Use Actions from the repository's SHA-pinned allowlist.
name: NativeCmpKit verification

on:
  workflow_dispatch:
    inputs:
      profile:
        description: Verification scope (targeted profiles preserve explicit incomplete coverage)
        type: choice
        required: true
        default: core
        options: [core, browser, browser-picker, browser-coil-io, browser-coil-io-js, browser-coil-io-wasm, webview-browser, webview-content-transitions, webview-request-state, webview-content-policy-linux, webview-content-policy-android, webview-content-policy-js, webview-content-policy-wasm, ios-webview-content-policy, webview-offline-destination, webview-desktop-request-state, webview-desktop-stop-windows-recovery, webview-desktop-security-regressions, webview-desktop-request-state-linux-pair, webview-desktop-request-state-macos-pair, webview-desktop-request-state-windows-single, webview-desktop-security-linux-arm64-windows-pair, webview-desktop-security-macos-pair, webview-desktop-policy-macos-recovery, webview-desktop-tls-windows-recovery, webview-wasm, share-browser, share-clipboard-native, share-clipboard-native-wasm, ui-dropdown-platforms, ui-dropdown-android-recovery, ui-date-platforms, ui-date-browser, ui-date-js, ui-date-wasm, ui-date-android, navigation-geo, navigation-desktop, webview-desktop, webview-identity, webview-identity-linux, webview-identity-browser, webview-identity-wasm, webview-identity-android, webview-identity-recovery, webview-identity-remount-recovery, webview-identity-ios-remount-recovery, webview-lifetime, webview-lifetime-android, webview-lifetime-android-media, webview-lifetime-linux, webview-lifetime-macos-arm64, webview-lifetime-macos-x64, webview-lifetime-macos-media, webview-lifetime-windows, picker-batch, picker-batch-recovery, picker-batch-linux, picker-batch-macos, picker-batch-windows, picker-saver-state, picker-linux-portal, picker-linux-portal-save, desktop-data-safety, android-resource-safety, android-coil-resource, android-permission-alias, permissions-unsupported, permissions-unsupported-windows, permissions-ios, permissions-ios-safety, permissions-ios-empty-batch, permissions-ios-calendar-configuration, macos-share-lifecycle, macos-share-missing-lifecycle, permissions-completion-android, navigation-geo-matrix, apple, ios, ios-ui, ios-ui-adaptive-pre26, ios-ui-adaptive-drag-shader-ios26plus, ios-secure-alert-input, ios-date-bounds, ios-date-replacement, ios-date-compact, ios-dates-important, ios-alert-date-important, ios-alert-important-recovery, ios-modal-ownership-batch, ios-modal-ownership-ipad, ios-modal-lifecycle-replacement, ios-modal-lifecycle-replacement-ipad, ios-modal-lifecycle-memory-recovery, ios-modal-worker-memory-recovery, ios-sheet-cancellation-repeat, ios-modal-completion-cancellation, ios-xctest-startup, ios-modal-xcui-batch, ios-modal-xcui-batch-ipad, ios-popover-anchor, ios-popover-anchor-ipad, ios-popover-bar-recovery, ios-popover-bar-ipad-recovery, ios-popover-geometry-iphone, ios-popover-geometry-ipad, ios-date-year-predicate-red, ios-io, ios-saver-write-failure, ios-picker-batch, ios-picker-recovery, ios-picker-admission, ios-picker-provider-cancellation, ios-camera-ownership-memory-callback, ios-share-presentation-disposal, ios-share-remembered-failure-observation, ios-switch-cancellation, ios-switch-ownership, ios-slider-numeric, ios-ui-state, ios-time-state-recovery, ios-slider-lifecycle, ios-slider-remaining, ios-slider-structure, ios-slider-tap, ios-slider-pair-structure, ios-vector-theme, ios-vector-theme-recovery, ios-vector-rendering-recovery, ios-vector-rendering-iphone-recovery, ios-vector-native-screen-pair, ios-slider-recovery, ios-image-memory, ios-image-memory-darwin, ios-image-profile-recovery, ios-appinfo-capability, ios-appinfo-shape, ios-webview-lifecycle, ios-webview-recovery, ios-webview-request-state, ios-webview-provisional-dns, ios-webview-request-dns, windows, windows-cache, windows-share-loader, windows-share-boundaries, extended, android-device, android-webview, android-webview-popups, android-webview-request-state, android-webview-stop-redirect-recovery, android-navigation-back, android-geo-ownership, android-geo-provider, android-geo-prerequisites, android-share-grants, android-camera-provider, android-camera-provider-minimum, android-camera-no-handler-minimum, android-camera-restoration, android-camera-restoration-dont-keep, android-camera-callback-substitution, android-io-provider-lifecycle, android-io-provider-unavailable, android-io-named-system-providers, android-io-named-external-storage, android-io-default-decode, android-io-oversize, android-saver-identity, android-saver-identity-missing, android-io-reference-regressions, android-io-controlled-remote, android-io-controlled-remote-positive, android-io-controlled-remote-cancel, android-permission-location-api35, android-permission-lifecycle-grant-api35, android-permission-lifecycle-revoke-api35, android-permission-demo, android-permission-demo-call-denial-recovery, android-permission-demo-denial-recovery, android-io-permission-storage-api35, android-permission-storage-api35-recovery, android-permission-storage-compatibility, android-storage-compatibility, android-media-selection-compatibility, android-media-selection-api33, android-media-selection-api34, android-storage-api28, android-storage-api29-target28, android-storage-api29-legacy, android-storage-api29-scoped, android-storage-api30-normal, android-storage-api30-all-files, android-storage-api35-normal, android-storage-api35-all-files, consumer-core-io, consumer-webview, consumer-webview-remaining, consumer-webview-linux-x64, consumer-webview-linux-arm64, consumer-webview-macos-arm64, consumer-webview-macos-x64, consumer-webview-windows-x64, sample-platforms-linux, sample-platforms-apple, sample-builds-linux, sample-builds-apple, all, ios-ui-related-nine-ios26plus, ios-ui-adaptive-customization-ios26plus, tooling]

      offline_tooling_mode:
        description: Explicit offline scopes mode; reuse never waives platform or security gates
        type: string
        required: false
        default: 'off'
      producer_run_id:
        description: Exact reviewed original producer run ID; reuse only
        type: string
        required: false
        default: ''
      producer_attempt:
        description: Exact reviewed original producer attempt; reuse only
        type: string
        required: false
        default: ''
      producer_job_id:
        description: Exact reviewed sole original successful tooling job ID; reuse only
        type: string
        required: false
        default: ''
      producer_artifact_id:
        description: Exact reviewed original signature receipt artifact ID; reuse only
        type: string
        required: false
        default: ''

permissions:
  contents: read

concurrency:
  group: nativecmpkit-library-${{ github.ref }}-${{ inputs.profile }}
  cancel-in-progress: false
~~~

Actual job/runner expressions:

~~~text
  tooling:
    runs-on: ubuntu-24.04
    timeout-minutes: 30
  apple-xctest-startup:
    runs-on: macos-26
    timeout-minutes: 18
  apple-appinfo-shape:
    runs-on: macos-26
    timeout-minutes: 35
  apple-appinfo-capability:
    runs-on: macos-26
    timeout-minutes: 5
  sample-platforms:
    runs-on: ${{ matrix.runner }}
    timeout-minutes: 90
  library-tests:
    runs-on: ${{ matrix.runner }}
    timeout-minutes: 90
        timeout-minutes: 10
  webview-consumer:
    runs-on: ${{ matrix.runner }}
    timeout-minutes: 85
  consumer-core-io:
    runs-on: ubuntu-24.04
    timeout-minutes: 90
~~~

## javafx-dependency-regression.yml

[Exact workflow source](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/.github/workflows/javafx-dependency-regression.yml)

Dispatch/trigger/concurrency/permission declaration:

~~~yaml
# Verification only. The dependency patch is not activated in library builds.
name: NativeCmpKit JavaFX cancellation regression

on:
  # Historical development registration trigger retained. Native jobs are now
  # manual-only: adding another classifier cannot replay accepted Windows/Linux.
  push:
    branches: [development/preview-hardening]
    paths:
      - tests/dependency/javafx-http2-cancellation/JavaFxPublicCancellationProbe.java
      - tests/dependency/javafx-http2-cancellation/cancel-response-future.patch
      - tests/dependency/javafx-http2-cancellation/artifacts.json
  workflow_dispatch:
    inputs:
      platform:
        description: Missing dependency-native platform only (accepted Linux evidence is reused)
        type: choice
        required: true
        default: windows
        options: [windows, linux]
      cases:
        description: Select unseen or failed cases; do not replay accepted unchanged cases
        type: choice
        required: true
        default: all
        options: [all, zero-header, plain-body, gzip-body, concurrent]

permissions:
  contents: read

concurrency:
  group: nativecmpkit-javafx-dependency-${{ github.ref }}-${{ inputs.platform || 'windows' }}
  cancel-in-progress: false
~~~

Actual job/runner expressions:

~~~text
  cancellation:
    runs-on: ${{ inputs.platform == 'linux' && 'ubuntu-24.04' || 'windows-2025' }}
    timeout-minutes: 10
~~~

## javafx-library-candidate.yml

[Exact workflow source](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/.github/workflows/javafx-library-candidate.yml)

Dispatch/trigger/concurrency/permission declaration:

~~~yaml
# Private artifact verification only. No default adoption or binary publication.
name: NativeCmpKit JavaFX library candidate

on:
  # Historical registration trigger retained. Native jobs are manual-only below:
  # adding another classifier must never replay the accepted Windows Stop case.
  push:
    branches: [development/preview-hardening]
    paths:
      - tests/dependency/javafx-http2-cancellation/build_runtime_candidate.py
      - tests/dependency/javafx-http2-cancellation/library-runtime-candidate.init.gradle.kts
  workflow_dispatch:
    inputs:
      platform:
        description: Failed-only exact host (accepted Windows result is reused)
        type: choice
        required: true
        default: linux-arm64
        options: [linux-arm64, macos-arm64, macos-x64, windows]

permissions:
  contents: read

concurrency:
  group: nativecmpkit-javafx-library-candidate-${{ github.ref }}-${{ inputs.platform || 'windows' }}
  cancel-in-progress: false
~~~

Actual job/runner expressions:

~~~text
  public-stop:
    runs-on: ${{ inputs.platform == 'linux-arm64' && 'ubuntu-24.04-arm' || inputs.platform == 'macos-arm64' && 'macos-26' || inputs.platform == 'macos-x64' && 'macos-26-intel' || 'windows-2025' }}
    timeout-minutes: 45
~~~

## release.yml

[Exact workflow source](https://github.com/NativeCmpKit/NativeCmpKit/blob/814f2d7961ef2f520f72f445776144270c0d680e/.github/workflows/release.yml)

Dispatch/trigger/concurrency/permission declaration:

~~~yaml
name: NativeCmpKit tag preflight

on:
  workflow_dispatch:

permissions:
  contents: read
~~~

Actual job/runner expressions:

~~~text
  preflight:
    runs-on: ubuntu-24.04
    timeout-minutes: 10
~~~

## showcase-ui.yml

[Exact workflow source](https://github.com/NativeCmpKit/NativeCmpKit/blob/a3e0254ce620387cee3cb9253905e794d0170240/.github/workflows/showcase-ui.yml)

Dispatch/trigger/concurrency/permission declaration:

~~~yaml
# NativeCmpKit showcase verification.
#
# Builds the real sample/showcase application on both mobile platforms and,
# when ci/showcase-mode contains "session", opens a live ui-test-actions
# session for the external agent. The ui-test-actions composite action is not
# on this repository's Actions allowlist, so the reviewed upstream scripts are
# cloned at a pinned commit and executed directly. Only allowlisted actions are
# used by this workflow.
name: Showcase UI verification

on:
  push:
    branches: [feature/showcase-ui-verification]
    paths:
      - 'ci/showcase-mode'
      - 'ci/showcase-trigger'
  workflow_dispatch:
    inputs:
      mode:
        description: build or session
        type: choice
        options: [build, session]
        default: build
      platform:
        description: both, android, or ios
        type: choice
        options: [both, android, ios]
        default: both
      device_class:
        description: phone or tablet
        type: choice
        options: [phone, tablet]
        default: phone
      duration_minutes:
        description: Live session minutes after readiness
        type: string
        default: '60'

permissions:
  contents: read

concurrency:
  group: showcase-ui-${{ github.ref }}-${{ github.event_name }}-${{ inputs.platform || 'push' }}
  cancel-in-progress: false

env:
  GRADLE_OPTS: >-
    -Dorg.gradle.internal.repository.max.retries=10
    -Dorg.gradle.internal.repository.initial.backoff=5000
  UI_TEST_ACTIONS_REF: 8d1fdc28f271bcc12778255d803723ab76a0c033
  ANDROID_APP_ID: io.github.apdelrahman1911.nativecmpkit.sample
  IOS_BUNDLE_ID: io.github.apdelrahman1911.nativecmpkit.sample
  AXE_VERSION: v2.1.1
  AXE_SHA256: 8788838b1b32059d143cf06541b72fcaead85c16274457cdbff086510a5b17fa
~~~

Actual job/runner expressions:

~~~text
  android:
    runs-on: ubuntu-24.04
    timeout-minutes: 150
  ios:
    runs-on: macos-26
    timeout-minutes: 180
~~~

## Live repository allowlist

SHA pinning required, selected repository mode, read-only workflow default.

~~~text
actions/checkout@d23441a48e516b6c34aea4fa41551a30e30af803
actions/setup-java@b6effb05e454b25005698d916606bdc6ffcbf961
gradle/actions/wrapper-validation@3f5f9adaf7d9fecd50b5935e54106014257a94e6
gradle/actions/setup-gradle@3f5f9adaf7d9fecd50b5935e54106014257a94e6
dtolnay/rust-toolchain@b725eda525362e7cf34af9a7243cac1e3f01a7ec
actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9
android-actions/setup-android@9fc6c4e9069bf8d3d10b2204b1fb8f6ef7065407
actions/setup-python@a26af69be951a213d495a4c3e4e4022e16d87065
actions/cache@55cc8345863c7cc4c66a329aec7e433d2d1c52a9
actions/cache/restore@55cc8345863c7cc4c66a329aec7e433d2d1c52a9
actions/cache/save@55cc8345863c7cc4c66a329aec7e433d2d1c52a9
~~~
