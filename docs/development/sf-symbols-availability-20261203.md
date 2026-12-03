# SF Symbols availability and fallback (NAV-011)

The catalogue retains all 6,984 public Kotlin string constants. The current
snapshot supplies `Unknown` for all of them pending a first-party CoreGlyphs
import. The Flutter Cupertino icon font catalogue uses its existing data and
generator path.

## Extract and replay on macOS

Use the installed CoreGlyphs bundle from a `macos-26` runner or an owned
Apple Silicon Mac with Xcode selected. The example uses the macOS system bundle.
An installed iOS simulator runtime's CoreGlyphs bundle is also supported.
For that source, capture its exact runtime identifier and build in addition to
the SDK version.

```sh
export DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer
sf_bundle=/System/Library/CoreServices/CoreGlyphs.bundle
python3 -B scripts/development/generate_icon_catalogues.py --import-sf-availability "$sf_bundle"
python3 -B scripts/development/generate_icon_catalogues.py --verify-sf-availability "$sf_bundle"
python3 -B scripts/development/generate_icon_catalogues.py --write
python3 -B scripts/development/generate_icon_catalogues.py --check
git diff -- tools/icon-catalogues/manifest.json tools/icon-catalogues/sf-symbols.json \
  nativecmpkit-ui/src/commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/sf/symbols/SFSymbol.kt
```

Keep the Apple files on the source host. Import writes the derived JSON and a
manifest receipt with the bundle identifier, version and Info.plist SHA-256,
host macOS version and build, selected Xcode and macOS/iOS Simulator SDK
versions, hashes of the availability file and any optional alias files, source
and matched counts, the original release identifiers mapped to iOS versions,
and a digest of the derived records. `--check` validates the checked-in bytes
against the manifest offline. `--verify-sf-availability` reads the original
bundle again and compares its hashes and recomputed records. Review both when
accepting the first import or a metadata refresh.

The extractor reads `symbols` and the iOS column of `year_to_release` from
`name_availability.plist`. It preserves minor release distinctions. Names absent
from that table remain unknown even when a rename points to a known name. Each
Apple alias entry is an old-to-new edge. The extractor follows old and newer
edges across both tables, deduplicates connected names and emits alternatives
that appear in Apple's availability table or the existing public catalogue.
An earlier recorded name becomes the preferred fallback. Other predecessor
names come next, followed by remaining related names. Each group is ordered
by recorded minimum iOS version and then by name, with unknown versions last.

Before accepting the data import, update the legacy
`test_unverified_os_versions_cannot_turn_into_support_promises` in
`scripts/development/test_icon_catalogues.py` to validate a deliberately
unproven fixture instead of requiring every current catalogue row to be
unknown. The new generator tests already cover both checked-in states and
exercise byte-for-byte regeneration of the derived sources in a temporary checkout copy.

The parser fixture uses selected real names and release keys from this
[pinned CoreGlyphs mirror](https://github.com/SFSafeSymbols/SFSafeSymbols/tree/cb2e670a213ff42ae08528ee2c401bfb1d799675/SymbolsGenerator/Sources/SymbolsGenerator/Resources).
A full mirror diagnostic parsed 9,155 Apple name records, 23 release keys,
966 current alias pairs and 56 legacy alias pairs. It matched all 6,984
catalogue names and found 701 with a known earlier candidate. This diagnostic
tested file formats and the join. The mirror was used only in temporary
verification and supplies no checked-in provenance.

## Kotlin behavior

`SFSymbol.metadata(SFSymbol.pointerArrow).availability` returns
`Known(major, minor)` when the exact name has a recorded introduction.
`isAvailableOn(major, minor)` compares that minimum numerically and returns
`null` for `Unknown`. UIKit still determines whether a name works on the device.
Apple documents that names can change between releases.
[Displaying symbol images in UIKit](https://developer.apple.com/documentation/uikit/configuring-and-displaying-symbol-images-in-your-ui)

`resolveSystemImage(SFSymbol.pointerArrow, fallback = SFSymbol.checkmark)`
first asks UIKit for the requested name, then probes its Apple alternatives,
the caller's fallback and its alternatives, and finally `questionmark.circle`.
The baseline is also the default fallback. Passing `fallback = null` tries
only the requested name and its Apple alternatives. The resolver returns the
first non-null UIKit image, or null if all candidates miss.

The current library call site in `ui/utils/ImageUtils.kt` receives raw
`UIKitImage.SystemName` names and owns its null behavior. Routing that site
through the resolver is a separate caller change. It can opt into Apple
alternatives with `fallback = null` and preserve null when every candidate
misses. A baseline placeholder is a separate UI choice.

## Apple runtime verification

Use the pinned Gradle wrapper and Xcode on Apple Silicon, selecting the actual
simulator UUID for each run. The iOS library tests cover primary lookup, alias
ordering, caller fallback, baseline, and the nullable path. They also check the
`cursorarrow` to `pointer.arrow` rename across the iOS 26 boundary. That case
uses a test-only rename record until the checked-in Apple import is available.

```sh
xcrun simctl list runtimes
xcrun simctl list devices available
./gradlew :nativecmpkit-ui:iosSimulatorArm64Test --device "$SF_SIMULATOR_UDID" \
  --tests '*SFSymbol*' --no-configuration-cache
```

Run on the project's pre-26 iOS 18.5 baseline and on an iOS 26.x simulator.
Include the oldest supported runtime if available on an owned compatible
Xcode host. Kotlin 2.4's default minimum is iOS 15.
[Kotlin Apple target requirements](https://kotlinlang.org/docs/whatsnew24.html#changes-to-apple-target-support)
Record missing simulator runtimes as coverage gaps. The iOS 13 entries
describe UIKit name history. They carry no library deployment promise.
Use the test XML under
`nativecmpkit-ui/build/test-results/iosSimulatorArm64Test/` to confirm four
common tests and five UIKit tests ran for each device. Record the source
revision, Xcode, runtime build, simulator UUID, exit status and counts.
For hosted evidence, record the run, attempt, job and artifact.

[Issue #98](https://github.com/NativeCmpKit/NativeCmpKit/issues/98)
also calls for rendering evidence. Capture representative primary and fallback
glyphs in the consuming UI on both runtimes. Check alignment and tint, and
verify the accessibility label still describes the action when the image falls
back or is omitted.

## Local verification on 2026-12-03

The implementation worktree was based on
`d3a318b2f1a3b69845612c28886945fa1a426160`. The Linux host ran these
checks with exit status 0.

| Command | Result |
| --- | --- |
| `python3 -B scripts/development/generate_icon_catalogues.py --check` | 1,322 Cupertino constants, 6,984 SF names, zero mismatched outputs |
| `python3 -B -m unittest discover -s scripts/development -p 'test_*.py'` | 105 Python tests passed, including seven availability pipeline tests |
| `python3 -B scripts/development/verify_namespace.py` | 1,922 active source and configuration files, zero findings |
| `vps-build status` | Gate and resource inspection completed |

The exact desktop command was

```sh
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 vps-build run --profile normal \
  --memory-gib 5 --label nativecmpkit-task30 -- ./gradlew :nativecmpkit-ui:desktopTest \
  --tests '*SFSymbol*' '-Dorg.gradle.jvmargs=-Xmx2048m -XX:MaxMetaspaceSize=768m -Dfile.encoding=UTF-8' \
  --max-workers=1 --no-configuration-cache
```

It exited 0 with four executed tests, zero skips, and zero failures. The
5 GiB gate reservation accounted for the project's additional 1 GiB memory
headroom over the installed gate default. The local JUnit receipt was
preserved before removing the worktree's generated build directories.

First-party extraction, iOS runtime tests and rendering evidence remain
pending. This run supplied zero simulator or device test results.
