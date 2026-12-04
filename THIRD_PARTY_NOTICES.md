# Third-party notices

NativeCmpKit retains Calf's Apache-2.0 source license and attribution; see
`LICENSE` and `NOTICE`. Third-party components keep their own licenses. This
document is not a certification of every transitive dependency's licensing.

## Embedded Jodd utilities and MIME database

The `jodd` sources/resources in `nativecmpkit-file-picker` retain their complete
upstream two-clause BSD license headers:

- `src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/picker/internal/jodd/io/IOUtil.kt`
- `src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/picker/internal/jodd/net/MimeTypes.kt`
- `src/desktopMain/kotlin/io/github/apdelrahman1911/nativecmpkit/picker/internal/jodd/util/Wildcard.kt`
- `src/desktopMain/resources/io/github/apdelrahman1911/nativecmpkit/picker/internal/jodd/net/MimeTypes.properties`
- `src/desktopTest/kotlin/io/github/apdelrahman1911/nativecmpkit/picker/internal/jodd/net/MimeTypesTest.kt`

Copyright (c) 2003-present, Jodd Team (http://jodd.org).
The five existing headers were compared and have identical license text
(after removing Kotlin/properties comment prefixes). A convenient full copy
is in [licenses/jodd-BSD-2-Clause.txt](licenses/jodd-BSD-2-Clause.txt).
This migration preserves the headers; it does **not** report them as missing.
Binary redistribution requires reproduction of the copyright, conditions,
and disclaimer in the accompanying documentation/materials. Verify that
artifact notice packaging includes them before future publication.

## CESU-8 Rust dependency

The File Picker and Share Rust libraries lock `cesu8` 1.1.0. The verified crate
contains the Rust copyright notice and its README. The complete Apache 2.0 and
MIT texts preserved from the earlier publication are included with that README
under [`licenses/native-cargo/cesu8`](licenses/native-cargo/cesu8). The README
matches both the published crate and upstream source. The two license texts
match the Rust 1.0.0 source bytes. [CESU-8 source](https://github.com/emk/cesu8-rs/tree/f18962a9de5189f21600b7ff2898845157df4447) · [Rust source](https://github.com/rust-lang/rust/tree/a59de37e99060162a2674e3ff45409ac73595c0e)

## Cupertino Icons font

`nativecmpkit-cupertino-icons/src/commonMain/composeResources/font/sf_symbols.ttf` is
the **CupertinoIcons Version 1.08** font, not Apple's proprietary SF Symbols
font. On 2026-10-24 its 257,628 bytes were verified byte-for-byte against
Flutter's `cupertino_icons` package at commit
`23a05b6ad5d55bc0df5b9340623570b69064edf1`:

- [Pinned font source](https://github.com/flutter/packages/blob/23a05b6ad5d55bc0df5b9340623570b69064edf1/third_party/packages/cupertino_icons/assets/CupertinoIcons.ttf)
- [Pinned MIT license](https://github.com/flutter/packages/blob/23a05b6ad5d55bc0df5b9340623570b69064edf1/third_party/packages/cupertino_icons/LICENSE)
- SHA-256: `67c44fe9183b002e79dde7f6977e2988661c9a3e4a3c5fce968787efdbed823c`
- Copyright (c) 2016 Vladimir Kharlampidi
- Local, verbatim license: [licenses/cupertino-icons-MIT.txt](licenses/cupertino-icons-MIT.txt)
- Machine-readable verification: [licenses/cupertino-icons-provenance.json](licenses/cupertino-icons-provenance.json)

The MIT permission and copyright notice must accompany distributed copies
or substantial portions. Preserve the local license when packaging the font
in Android/JVM/Native/Web artifacts. **The migration adds source-tree notices;
packaged-artifact notice inclusion remains a pre-publication verification
gate.** No artifact publication was authorized or performed as part of this
notice addition.

## Apple SF Symbol name constants

`nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/sf/symbols/SFSymbol.kt`
contains string identifiers passed to Apple's system image APIs; it does
not contain the Apple SF Symbols font or image outlines. The identifier
catalogue and Cupertino Icons font are different components. System symbol
availability and permitted uses depend on Apple's platform and applicable
terms; the Apache-2.0 project license does not grant rights to Apple's system
artwork. The catalogue's generation source/version mapping has not been
independently reconstructed; see `docs/audit/navigation-core-icons-sample.md`.

## Compose Cupertino slider adaptation

The historical iOS `CupertinoSlider.kt` explicitly credits the Compose Cupertino
implementation at baseline lines 76–80.
The reference source at observation commit
`f66875aa6f3848b30c38e42a89fc99c9ac24a585` carries:

> Copyright (c) 2023-2024. Compose Cupertino project and open source contributors.

It is licensed under Apache License2.0. Preserve this source attribution along
with the Calf and NativeCmpKit adaptation history. The upstream license is retained
verbatim in
[licenses/compose-cupertino-Apache-2.0.txt](licenses/compose-cupertino-Apache-2.0.txt),
including its separate JetBrains2020-2021/respective-authors attribution.

- [Pinned source/header](https://github.com/alexzhirkevich/compose-cupertino/blob/f66875aa6f3848b30c38e42a89fc99c9ac24a585/cupertino/src/commonMain/kotlin/io/github/alexzhirkevich/cupertino/CupertinoSlider.kt)
- [Pinned license](https://github.com/alexzhirkevich/compose-cupertino/blob/f66875aa6f3848b30c38e42a89fc99c9ac24a585/LICENSE.txt)

This reference identifies observed attribution, **not** the exact version
originally copied into Calf. Retained Calf history establishes the slider
introduction. NativeCmpKit commit `6eb7c66eb01b390353100c63882cd102846c7b8d`
then adds the common path and deletes the historical iOS path. Git reports
separate A/D events, not a detected rename or byte-identical move. Neither
observation establishes the original third-party copy revision;
see [introduction trace](licenses/derived-apache-introduction-history.json).
The current adaptation is in `nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/slider/CupertinoSlider.kt`
and retains the known source copyright/license header and Calf change notice.

## Kyant AndroidLiquidGlass sample adaptations

The following `nativecmpkit-ui/src/iosMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/` files are
adapted from the AndroidLiquidGlass reference implementation:

- `button/LiquidGlassButton.kt`
- `slider/LiquidGlassSlider.kt`
- `utils/DragGestureInspector.kt`
- `utils/DampedDragAnimation.kt`
- `utils/InteractiveHighlight.kt`

Copyright2025 Kyant. Licensed under Apache License2.0; the original full
license/notice is preserved in
[licenses/android-liquid-glass-Apache-2.0.txt](licenses/android-liquid-glass-Apache-2.0.txt).
The component-default comments explicitly credit AndroidLiquidGlass. The drag
inspector matches the observed upstream source after package normalization;
the damping/highlight helpers are closely adapted, not asserted byte-identical.

- [Observed reference tree](https://github.com/Kyant0/AndroidLiquidGlass/tree/65ab177e90e5c1d8c62e70cf7755841982da65f6/app/src/commonMain/kotlin/com/kyant/backdrop/catalog)
- [Pinned license](https://github.com/Kyant0/AndroidLiquidGlass/blob/65ab177e90e5c1d8c62e70cf7755841982da65f6/LICENSE)
- [Source/license hashes and comparison scope](licenses/ui-derived-source-provenance.json)

The observation commit is `65ab177e90e5c1d8c62e70cf7755841982da65f6` on the
upstream `kmp` branch. It is **not** a claim that this exact revision was the one
originally imported. This copied-code notice is separate from the licensing and
version policy of the Backdrop/Shapes binary dependencies.

## AndroidX/AOSP navigation and bundle adaptations

The common navigation sources `NavArgument.kt`, `AdaptiveNavType.kt`,
`AdaptiveBaseBundle.kt` and `AdaptiveBundle.kt` preserve substantial AndroidX/AOSP
implementation/documentation structure. Relevant original reference notices are:

- NavArgument/NavType: Copyright2018 The Android Open Source Project.
- BaseBundle: Copyright(C)2014 The Android Open Source Project.
- Bundle: Copyright(C)2007 The Android Open Source Project.

These sources are licensed under Apache License2.0 (full text in `LICENSE`).
The original reference headers, including their license/disclaimer blocks, are
retained in
[licenses/androidx-aosp-NOTICE.txt](licenses/androidx-aosp-NOTICE.txt).
Pinned paths/hashes and scope are in
[licenses/navigation-aosp-provenance.json](licenses/navigation-aosp-provenance.json):
AndroidX reference commit `53bc2d6eef5ae5438d07f0071dc6f698428df978`;
AOSP frameworks-base reference commit `1cdfff555f4a21f71ccc978290e2e212e2f8b168`.

These are comparison snapshots observed2026-10-24, not verified original-copy
revisions. The adaptation's removed Android parcel/reflection features and Calf's
own changes remain attributable through preserved Git history. The four current
NAV adaptations retain the established original Apache headers and separate Calf
change notices; do not label all Calf code as authored by AOSP.
The [retained-Git introduction trace](licenses/derived-apache-introduction-history.json)
records exact introduced paths, rename events, commit authors/timestamps and source
blob hashes. Unknown third-party copy revisions are explicit nulls, not guessed
from comparison pins or Calf authorship.

**Distribution gate:** the source tree preserves these established attributions
and full license texts. The relocated Cupertino slider and three Kyant utilities
retain explicit source headers, while original Calf modification notices remain.
[NAV/UI notice verification](docs/development/derived-apache-notices.md) checks
source archives and JAR/AAR embedded notices; compiler KLIBs remain unmodified and
require exact same-coordinate companion notice ZIPs. Actual artifact-family
acceptance and any additional upstream obligations remain verification work
(`NAV-018`); source/fixture checks are not legal or release certification.
No release or package publication is authorized by adding these notices.

## Adopted OpenJFX desktop WebView runtime

The supported desktop runtime is the source-built
`io.github.apdelrahman1911.nativecmpkit.openjfx:javafx-*:21.0.13.1-nativecmpkit.1`
(six modules: base, graphics, controls, media, web and swing; Linux x64/ARM64,
macOS x64/ARM64 and Windows x64). Public distribution is deferred pending final
release authorization. The explicit stock-prepublication development mode is
not the supported cancellation-fixed runtime.

OpenJFX derives from OpenJDK `jfx21u`, tag `21.0.13.1+1`, commit
`5497f2f46abff58bea405b310fb6c9670686709e`. Copyright Oracle and/or its
affiliates and the respective OpenJFX contributors. NativeCmpKit's 2026 loader
cancellation modification retains the GPL version 2 with Classpath Exception.
The source lock also identifies the macOS Media and Windows WebKit build patches.
These dependencies are not relicensed under NativeCmpKit's Apache-2.0 license.

Preserve [GPLv2 with Classpath Exception](tests/dependency/javafx-http2-cancellation/LICENSE-GPLv2-Classpath.txt),
[ADDITIONAL_LICENSE_INFO](tests/dependency/javafx-http2-cancellation/ADDITIONAL_LICENSE_INFO),
[ASSEMBLY_EXCEPTION](tests/dependency/javafx-http2-cancellation/ASSEMBLY_EXCEPTION),
and the [original modification notice](tests/dependency/javafx-http2-cancellation/NOTICE.md).
Each module carries these and its complete third-party legal notices as a
SHA-256-pinned `-notices.zip` Maven attachment and in the distribution's
`legal/javafx.<module>/` directory.

WebKit has multiple licenses, including LGPL 2.1 and BSD-style terms; its full
`webkit.md` is authoritative. Media's GStreamer/GLib also carry LGPL terms,
and libffi, DirectShow, ICU, libxml2, libxslt, JPEG and other bundled components
retain their separate licenses and attribution. Do not reduce these obligations
to the Classpath Exception. Distributors must preserve all applicable notices
and provide matching Java **and native** corresponding source, modifications,
build/install scripts and any required relinking/source-access materials.
The [distribution instructions](tests/dependency/javafx-http2-cancellation/DISTRIBUTION.md)
and [engineering/security record](docs/development/openjfx-option-b-distribution-20261204.md)
describe packaging and the still-open release gates. Adding this notice does
not certify legal compliance or authorize public publication.
