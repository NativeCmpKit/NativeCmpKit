# Cupertino icon rendering and sample image export verification

TASK-47 tested the worktree based on
`c9055e22e6528475ee3cdf9896007399a510820d` on Linux x86-64 with JDK 17.
The Gradle runs used the pinned wrapper and the VPS build gate.

## Issues 97 and 98

The desktop Compose tests capture the bundled Flutter Cupertino font at
48 dp. The house, filled heart, gear and search glyphs produce distinct
visible ink masks centered within their bounds at font scales 1.0 and 2.0.
The same heart mask renders in explicit red and blue, inherits green from
`LocalContentColor` when tint is omitted, and renders identically through
the legacy `heartSolid` alias. The existing tests also check decorative
and labeled semantics and the containing button's label and click action.

The generator validates the committed input data, alias relationships,
Unicode cmap coverage, and byte-for-byte equality of three generated files.
The command exited 0 with 1,322 Cupertino constants, 1,234 distinct
codepoints, 6,984 SF Symbol names, zero unknown availability rows and zero
mismatched outputs.

```sh
python3 scripts/development/generate_icon_catalogues.py --check
```

Apple SF Symbol lookup, missing-name fallback, and rendering on multiple
iOS versions require UIKit on an Apple test host. This run has no iOS
runtime or assistive-technology receipts. The Cupertino icon module has
no browser test sources, so the JS and Wasm browser tasks were omitted.

## Issue 100

File Saver now shares the image picker's bounded preparation path. The
sample reports an empty selection, corrupt or unsupported input,
unreadable or over-limit file input, and oversized decoded dimensions
through the existing failure status. The selected file's lease ends
when preparation completes or is cancelled. Each export uses the
prepared PNG and the save button admits one request until a terminal
event clears it.

The desktop suite exercises these paths through the real Compose screen.
It replaces the native picker and save dialog callbacks with controlled
fixtures. The rejection cases use real files, including a file one byte
over the encoded limit, a PNG with a 4,097-pixel side, and an unavailable
path representing revoked access. The repeated-click case sends ten
requests in a single UI turn, checks one launch, then deletes the source
and checks that a subsequent export reuses the same prepared PNG.
The navigation test holds a real stream open during an injected suspended
preparation. It clicks Back and checks that cancellation closes the stream
before releasing its file lease. Linux descriptor checks cover the
fixture files on failure, successful preparation, and cancellation.

These checks cover sample orchestration and file ownership on desktop.
Native save dialog cancellation, real provider revocation, device and
browser peak memory and responsiveness, and assistive-technology behavior
are outside this run's coverage.

## Gradle receipts

```sh
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ANDROID_HOME=/opt/android-sdk \
  vps-build run --profile normal --label task47-icons-export -- \
  ./gradlew :nativecmpkit-cupertino-icons:desktopTest \
  :nativecmpkit-cupertino-icons:testAndroidHostTest :sample:common:desktopTest \
  --max-workers=2 --no-configuration-cache

PATH="/root/.cargo/bin:$PATH" JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 \
  ANDROID_HOME=/opt/android-sdk \
  vps-build run --profile normal --memory-gib 5 --label task47-icons-export -- \
  ./gradlew :nativecmpkit-cupertino-icons:desktopTest \
  :nativecmpkit-cupertino-icons:testAndroidHostTest :sample:common:desktopTest \
  --max-workers=2 --no-configuration-cache --continue --console=plain

PATH="/root/.cargo/bin:$PATH" JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 \
  ANDROID_HOME=/opt/android-sdk \
  vps-build run --profile normal --memory-gib 5 --label task47-icons-export -- \
  ./gradlew :nativecmpkit-cupertino-icons:desktopTest \
  :nativecmpkit-cupertino-icons:testAndroidHostTest :sample:common:desktopTest \
  --max-workers=2 --no-configuration-cache --continue --console=plain --offline

PATH="/root/.cargo/bin:$PATH" JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 \
  ANDROID_HOME=/opt/android-sdk \
  vps-build run --profile normal --memory-gib 5 --label task47-icons-export -- \
  ./gradlew :nativecmpkit-cupertino-icons:desktopTest --rerun \
  :nativecmpkit-cupertino-icons:testAndroidHostTest :sample:common:desktopTest \
  --max-workers=2 --no-configuration-cache --continue --console=plain --offline
```

The initial command exited 1 because the picker native build could not
find `rustup` on `PATH`. Before that failure, the Cupertino desktop task
executed six tests with zero failures, errors, or skips. The Android host
task reported `NO-SOURCE` and executed zero tests. No sample tests ran in
that attempt. The second command used the installed Rust 1.98.0
toolchain and exited 1 on a sample release callback type error.
The callback now explicitly returns `Unit`. The icon desktop task was
up to date and the Android task again reported `NO-SOURCE`. Neither
desktop task executed tests on the second command.

The third command executed 44 sample desktop tests, including the three
new export tests. It exited 1 with 43 passes, one failure and zero skips.
The new valid-preview fixture had created Coil's default singleton before
the existing Showcase test initialized the app. The fixture now renders
under the app theme so Coil uses the app's normal image loader. The
Cupertino desktop task was up to date and the Android host task had no
test sources on the third command.

The gate declined the first invocation of the final command with exit
74 because it could not measure temporary disk usage at admission.
Gradle did not start. The same command then ran under gate receipt
`8682974a97ce` and exited 0 in 44 seconds.

| Final task | Executed | Passed | Failures | Errors | Skipped |
| --- | ---: | ---: | ---: | ---: | ---: |
| `:nativecmpkit-cupertino-icons:desktopTest` | 6 | 6 | 0 | 0 | 0 |
| `:nativecmpkit-cupertino-icons:testAndroidHostTest` (`NO-SOURCE`) | 0 | 0 | 0 | 0 | 0 |
| `:sample:common:desktopTest` | 44 | 44 | 0 | 0 | 0 |

The counts come from the final JUnit XML. Gradle logs and XML were
retained outside the checkout before removing disposable build outputs.
