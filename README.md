# NativeCmpKit

[![Maven Central](https://img.shields.io/maven-central/v/io.github.nativecmpkit/nativecmpkit-core?label=Maven%20Central)](https://central.sonatype.com/namespace/io.github.nativecmpkit)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.20-7F52FF.svg)](https://kotlinlang.org)
[![Compose Multiplatform](https://img.shields.io/badge/Compose%20Multiplatform-1.12.0-4285F4.svg)](https://www.jetbrains.com/compose-multiplatform/)

An independent **Kotlin Multiplatform native component toolkit**, derived from
[Calf](https://github.com/MohamedRejeb/Calf). Imported Git history, authorship,
branches, tags and an extensive public GitHub metadata snapshot are preserved
here; [unavailable records and archive boundaries](docs/migration/metadata-coverage.md)
are documented explicitly.

**Status: early preview (`0.1.0-alpha.1`) published on Maven Central under `io.github.nativecmpkit`.**
All 23 multiplatform modules (`android`, `desktop`, `js`, `wasmJs`, `iosArm64`, `iosSimulatorArm64`)
are published at version **`0.1.0-alpha.1`** from tag
[`v0.1.0-alpha.1`](https://github.com/NativeCmpKit/NativeCmpKit/tree/v0.1.0-alpha.1)
(the earlier [0.1.0-preview.1 release](https://github.com/NativeCmpKit/NativeCmpKit/releases/tag/v0.1.0-preview.1)
belongs to the superseded Kira publication identity).
This is an **early preview release** while platform hardening and physical-device verification
continue; known defects and verification gaps remain tracked in the
[technical audit](docs/audit/README.md) and [roadmap](docs/roadmap/README.md).
Imported Calf tags retain their original history. GitHub Actions uses a selected action allowlist,
mandatory commit SHA pinning and read-only default workflow permissions.

## Installation

Add `mavenCentral()` to your repositories and declare the NativeCmpKit modules you need in
`commonMain.dependencies`:

```kotlin
repositories {
    mavenCentral()
    google()
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            val nativeCmpKitVersion = "0.1.0-alpha.1"

            implementation("io.github.nativecmpkit:nativecmpkit-ui:$nativeCmpKitVersion")
            implementation("io.github.nativecmpkit:nativecmpkit-file-picker:$nativeCmpKitVersion")
            implementation("io.github.nativecmpkit:nativecmpkit-file-picker-coil:$nativeCmpKitVersion")
            implementation("io.github.nativecmpkit:nativecmpkit-camera-picker:$nativeCmpKitVersion")
            implementation("io.github.nativecmpkit:nativecmpkit-share:$nativeCmpKitVersion")
            implementation("io.github.nativecmpkit:nativecmpkit-webview:$nativeCmpKitVersion")
            implementation("io.github.nativecmpkit:nativecmpkit-io:$nativeCmpKitVersion")
            implementation("io.github.nativecmpkit:nativecmpkit-core:$nativeCmpKitVersion")
            implementation("io.github.nativecmpkit:nativecmpkit-cupertino-icons:$nativeCmpKitVersion")
            implementation("io.github.nativecmpkit:nativecmpkit-navigation:$nativeCmpKitVersion")
            implementation("io.github.nativecmpkit:nativecmpkit-geo:$nativeCmpKitVersion")

            // Umbrella permissions module (or pick individual nativecmpkit-permissions-* feature modules)
            implementation("io.github.nativecmpkit:nativecmpkit-permissions:$nativeCmpKitVersion")
        }
    }
}
```

Or with a Gradle version catalog (`gradle/libs.versions.toml`):

```toml
[versions]
nativecmpkit = "0.1.0-alpha.1"

[libraries]
nativecmpkit-ui = { module = "io.github.nativecmpkit:nativecmpkit-ui", version.ref = "nativecmpkit" }
nativecmpkit-file-picker = { module = "io.github.nativecmpkit:nativecmpkit-file-picker", version.ref = "nativecmpkit" }
nativecmpkit-permissions = { module = "io.github.nativecmpkit:nativecmpkit-permissions", version.ref = "nativecmpkit" }
nativecmpkit-webview = { module = "io.github.nativecmpkit:nativecmpkit-webview", version.ref = "nativecmpkit" }
```

> **Package imports:** Maven coordinates use group `io.github.nativecmpkit`, while Kotlin package
> imports remain under `io.github.apdelrahman1911.nativecmpkit.*` for source compatibility.
> See [installation](docs/installation.md) for desktop WebView JavaFX setup, iOS framework export
> notes, and the full list of all 23 published modules in
> [current-identity.json](docs/migration/current-identity.json).

Current contained work: [verified iOS memory-safety and Coil lifecycle fix](docs/development/native-io-verification.md).
**17 issues closed** as observed on2026-10-27, including [#4](https://github.com/NativeCmpKit/NativeCmpKit/issues/4)
after reviewed47/47 native simulator tests and [#5's Android saver fix](docs/development/android-saver-verification.md).
This is a current development count;
the migration counts below are historical snapshots.
Specific verified fixes are not whole-library, native/device or release certification.

The audit records **164 findings (37 High)**. The [170 verified audit/history issues](docs/migration/issues-verification.json)
include six actionable historical topics; 167 are open and three migration fixes
are closed. A separate [Pages cleanup issue #171](https://github.com/NativeCmpKit/NativeCmpKit/issues/171)
brings the delivery snapshot to **171 issues (168 open, three closed)**; it is not
an additional baseline library finding. Counts are observations, not future issue state.

[Verified CI](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/40114966617)
passed **300 target/host test executions (86 distinct original functions)** across
desktop, Android-host, JS, Wasm and iOS simulator. Android/browser sample builds and
simulator framework linking also succeeded. These are not physical-device,
native-UI or ABI certifications; see the [execution ledger](docs/testing/README.md).

## Library identity

- Project and publication display name **NativeCmpKit**
- Kotlin namespace `io.github.apdelrahman1911.nativecmpkit.*`
- Gradle project paths `:nativecmpkit-*`
- Maven group `io.github.nativecmpkit` with 23 published modules such as
  `nativecmpkit-ui` and `nativecmpkit-file-picker`
- Latest Maven Central early-preview release: **`0.1.0-alpha.1`** (branch development version: `0.1.0-SNAPSHOT`)

See [installation](docs/installation.md) and the
[current artifact map](docs/migration/current-identity.json).

## Components

| Source module(s) | Implementation / qualification |
| --- | --- |
| `nativecmpkit-core`, `nativecmpkit-io` | Platform context, files and streaming; target-specific URI / URL / browser Blob semantics |
| `nativecmpkit-ui` | Adaptive Compose / UIKit widgets, dates, dialogs, sheets, gestures, liquid glass |
| `nativecmpkit-file-picker`, `nativecmpkit-file-picker-coil` | Native pick/save dialogs, Rust/JNI desktop bridge, Coil integration |
| `nativecmpkit-camera-picker`, `nativecmpkit-share` | Mobile capture, platform-dependent sharing and desktop fallbacks |
| `nativecmpkit-webview` | Android WebView, iOS WKWebView, desktop JavaFX, browser iframe; not equivalent APIs |
| `nativecmpkit-permissions` and 11 subprojects | Per-feature Android/iOS permissions; desktop/web stubs are not permission checks |
| `nativecmpkit-cupertino-icons` | Bundled MIT-licensed Cupertino icon font; distinct from Apple's SF Symbols |
| `nativecmpkit-navigation`, `nativecmpkit-geo` | Adaptive navigation and location APIs with platform-specific support. Both are included in Maven staging |
| `nativecmpkit-maps`, `nativecmpkit-media`, `nativecmpkit-notifications` | Empty / excluded prototypes, **not working features** |

Android, iOS, desktop JVM, JavaScript and Wasm targets are not promises of full
feature parity. Read the [source-evidenced platform matrix](docs/platforms/README.md).

## Build from source

```sh
git clone https://github.com/NativeCmpKit/NativeCmpKit.git
cd NativeCmpKit
# All tracked paths on main/development are kept <=180 chars for out-of-the-box Windows cloning.
# If checking out older pre-2026-12-16 historical tags on Windows, pass `-c core.longpaths=true`.
# JDK 17, SDK package platforms;android-37.0, Rust and host dependencies.
# Linux picker: cargo on PATH, pkg-config and libwayland-dev.
./gradlew :nativecmpkit-io:desktopTest :nativecmpkit-file-picker:desktopTest
```

The imported toolchain uses Kotlin **2.4.20**, Compose **1.12.0**, AGP **9.4.0**
and Gradle **9.7.1**; library Android minSdk is 23 (sample 24). These are configured
versions, not a claim every target passes. See [verified commands and limitations](docs/testing/README.md)
before building. No build requires the Calf repository to remain online, but
standard public dependency registries are still required for an uncached build.
Do **not** run publication / release / deployment tasks without explicit owner
authorization. Neither publishing credentials nor a Maven namespace claim are
created by this migration.

## Maintainer knowledge base

- [Architecture and execution flows](docs/architecture/README.md)
- [Detailed module reviews](docs/modules/README.md) and [platforms](docs/platforms/README.md)
- [Findings, evidence and review coverage](docs/audit/README.md)
- [Tests and reproduction procedures](docs/testing/README.md)
- [Design decisions](docs/decisions/README.md) and [prioritized roadmap](docs/roadmap/README.md)
- [Migration, Git archive and original GitHub metadata](docs/migration/README.md)
- [Instructions for future agents](AGENTS.md)
- [Final migration / audit report](docs/audit/final-report.md)

Feature usage guides are preserved under `docs/`; their historical examples do
not establish correctness. The source audit takes precedence where they disagree.
Use this repository's [issues](https://github.com/NativeCmpKit/NativeCmpKit/issues)
for development. No NativeCmpKit demo/documentation site was intentionally
deployed. An [unintended legacy Pages deployment](docs/migration/pages-incident.md)
from the imported historical branch was discovered. The owner completed Unpublish;
the [verified closure of #171](docs/development/evidence/pages-unpublishing-closure.json)
preserves that history. Pages redeployment remains prohibited.

## License and attribution

**Copyright 2023 Mohamed Rejeb.** Original copyrights and contributor history
are retained. Migration additions: copyright 2026 nativeCmpkit contributors.
Licensed under [Apache-2.0](LICENSE), with [NOTICE](NOTICE) and
[third-party notices](THIRD_PARTY_NOTICES.md). Thanks to the original Calf authors,
[compose-cupertino](https://github.com/alexzhirkevich/compose-cupertino),
[AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass), Jodd and the
Cupertino icon font authors. This project is independently maintained and does
not imply their endorsement. The [unmodified original README](docs/migration/legacy/README.upstream.md)
and all historical documentation remain archived.
