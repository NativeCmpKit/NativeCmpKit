# Development and acceptance runbook

## Checkout and tools

Use the explicit engineering revision in [NEXT-AGENT-PROMPT.md](NEXT-AGENT-PROMPT.md). A fresh normal checkout is simplest away from the limited host. On the owner machine the sparse checkout retains source/build config and omits only five archive paths. [Sparse rules and restore](BACKUP-AND-RECOVERY.md)

- Gradle wrapper 9.7.1, Kotlin 2.4.20, Compose 1.12.0, AGP 9.4.0, Rust pinned `1.98.0`; consult `gradle/libs.versions.toml`, `gradle/gradle-daemon-jvm.properties` and `rust-toolchain.toml` at exact SHA. JDK 17 must already exist. Remote provisioning is intentionally disabled. Existing launcher used installed Java 21 with Java 17 daemon compatibility.
- Android SDK package `platforms;android-37.0` (library minSdk23, sample minSdk24), configured `ANDROID_HOME`/`ANDROID_SDK_ROOT`, platform tools, required build tools and emulator for exact profile. Pin target matrix rather than installing guessed literal `platforms;android-37`. NDK versions are shared; do not remove or globally rotate them. iOS build requires Xcode plus selected simulator runtime, `xcodebuild`, `xcrun simctl` and actual architecture. Keep Apple device vs simulator framework identity distinct.
- Linux browser/Desktop normally requires Chrome/`CHROME_BIN`, Xvfb, GTK/XDG/session bus as appropriate, Rust/pkg-config and Wayland development headers. Windows requires MSVC/clang-cl and exact Cygwin/native Python as required by the locked SDK route. Node v24.16.0 and Yarn 1.22.22 are preinstalled/verified in the Apple packaged browser route. Never relax `FAIL_ON_PROJECT_REPOS` to let Node inject its project-level repository.
- `JAVA_HOME` identifies the installed JDK; `GRADLE_USER_HOME` can isolate task state. `GITHUB_SHA`, `GITHUB_REF`, `RUNNER_TEMP`, `RUNNER_OS` and `RUNNER_ARCH` are workflow-bound. Use `nativecmpkitVerification`, `nativecmpkitVerificationTargets`, `nativeCmpkit.version`, `nativeCmpkit.allowPublishing`, `nativecmpkitNativeMode` with exact case. Release material, tokens, signing keys and broker/session credentials stay in the authorized runner secret store.

## Commands

From the migrated engineering checkout:

    git rev-parse HEAD
    git fsck --connectivity-only --no-reflogs --no-dangling
    python3 -B scripts/development/verify_namespace.py
    PYTHONPATH=scripts/development:tests/consumer python3 -B -m unittest test_current_identity test_gradle_module_identity test_nav_sample_contracts test_verify_native_test_results
    ./gradlew --offline --version

Previous execution confirmed 45 tests, 1,846-file namespace audit and Gradle wrapper startup. Full/configuration graph verification remains; request the lightweight admission gate before retrying on the shared machine:

    vps-build status
    vps-build run --profile light --max-wait 0 --label nativecmpkit-sparse-dry-run -- ./gradlew --offline --no-daemon --no-configuration-cache --max-workers=1 --dry-run :nativecmpkit-core:desktopTest

Previous command exited 75 before launching due occupied slots. Do not bypass the host gate or stop unrelated jobs. Despite dry-run checks, true target builds and native verification belong on GitHub Actions. Representative targeted commands in a target-aware environment:

    ./gradlew :nativecmpkit-core:desktopTest :nativecmpkit-io:desktopTest --no-configuration-cache
    ./gradlew :nativecmpkit-webview:jsBrowserTest :nativecmpkit-webview:wasmJsBrowserTest --no-configuration-cache
    ./gradlew :sample:android:assembleDebug --no-configuration-cache
    ./gradlew :sample:desktop:run
    ./gradlew stageVerificationPublications -PnativecmpkitVerification=true -PnativecmpkitVerificationTargets=all -PnativeCmpkit.version=0.1.0-preview.1 --max-workers=1 --no-parallel --no-configuration-cache --no-build-cache

Do not use `PublishToMavenLocal`. Independently resolve the file stage `build/verification-repo`, with producer and consumer Gradle invocations separate; the workflow sets exact package repository, version and scope. Starting packaged browser retry only after the finite runner-level patch:

    gh workflow run build-native-libs.yml -R NativeCmpKit/NativeCmpKit --ref <reviewed-engineering-branch> -f profile=identity-apple-consumer-package -f apple_browser_only=true

This selector stages all roots but runs only JS/Wasm packaged cases. Full later run omits `apple_browser_only=true`; package staging and test verdicts are reported independently. `gradle.yml` full CI:

    gh workflow run gradle.yml -R NativeCmpKit/NativeCmpKit --ref <frozen-candidate> -f profile=all

Review intentional omissions/refusals first. An earlier source-plan sweep produced 210/212 plans; broad `all` and `android-device` cannot indiscriminately admit unfiltered API35 work when provider/camera fixtures require specific setup. Use bounded owner-aware native profiles and reconcile coverage before representing an aggregate run as complete.

## Current workflow roles

| File | Scope, runner and admission |
| --- | --- |
| `.github/workflows/gradle.yml` | Manual bounded source/tooling, target libraries, Apple application, sample builds, WebView and consumer matrices, with `profile` and producer/reuse metadata. `ubuntu-24.04`, ARM Linux, macOS x64 and ARM, Windows and browser/device lanes as configured per job. |
| `.github/workflows/build-native-libs.yml` | Manual identity stages/consumers, UIKit and Android ownership, native locks, Picker/AppKit, independent SDK builds. `profile`, `ios_automation_backend`, `apple_browser_only`. Source SDK jobs explicitly `ubuntu-24.04`, `ubuntu-22.04-arm`, `macos-26`, `macos-26-intel`, `windows-2022`; distinct native-lock Windows uses `windows-2025`. |
| `.github/workflows/javafx-dependency-regression.yml` | Held-request diagnostic on Linux / Windows. Verifies dependency transport independently. Scope trigger/path guard and `platform` matter. |
| `.github/workflows/javafx-library-candidate.yml` | Candidate library real Stop/support/consumer checks across declared Desktop hosts. Manual and limited push path guards, independent from ordinary dependency adoption. |
| `.github/workflows/release.yml` | Manual tag preflight, `ubuntu-24.04`, exact repo/tag/main ancestry and 23 ordered coordinates. Read-only; no tag creation or upload. |
| Showcase branch `.github/workflows/showcase-ui.yml` | Android hosted KVM/x86_64 and macOS Apple simulator, modes `build` or `session`, target `both/android/ios`, phone/tablet class and bounded duration. Use original [session runbook](https://github.com/NativeCmpKit/NativeCmpKit/blob/a3e0254ce620387cee3cb9253905e794d0170240/showcase/evidence/session-runbook.md). Do not enable that branch's workflow in main until port and review. |

[Exact workflow dispatch, runner and SHA allowlist snapshot](docs/handover/WORKFLOW-INDEX.md) is derived from the real files. Live policy selected allowlist, full SHA pinning, read-only workflow default and disabled PR approval. Never widen action allowlist or add publishing/deploy/OIDC permissions without authorization. Use official secure hash-bound cache inputs. A Robolectric mirror is narrowly scoped to a single verified coordinate; no wholesale mirror substitution.

Count `requested`, `queued`, `waiting`, `pending` and `in_progress`, any other project reservation and nonexclusive runner load before dispatch. Maintain the two-hosted-heavy-job cap. Never cancel another workflow to reserve a slot. While waiting work on source, data, fixture provenance and CI review. No self-hosted runner was recorded. Reuse archived GitHub certificate only with exact declared SHA, run, attempt, job and artifact/digest plus module/OS scope. A docs-only SHA changes exact receipt identity; this explains why engineering continuation starts from the pinned source baseline. Rebuild any changed production/native/fixture input, independently verify exact frozen candidate and full post-merge SHA. Keep representative recovered archived fixtures separate from the sparse checkout to avoid dirty-state surprises.
