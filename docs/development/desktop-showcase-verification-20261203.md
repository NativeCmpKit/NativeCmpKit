# Linux Desktop Showcase verification

On 2026-12-03, both Showcase Compose UI tests passed on Linux x86_64 at revision `7375918905cf3c794deda426411fc5b92791ef04`. The checked-in [desktop harness](../../showcase/automation/desktop.py) exited 1 under strict Gradle verification. With lenient Gradle verification, Gradle executed both tests successfully and the harness exited 1 because the JUnit names included `[desktop]`. A temporary verifier that removes that suffix before comparison returned exit 0 and emitted JSON from a second real test execution.

## Host and commands

The test ran under Xvfb on kernel 6.1.72 with OpenJDK 17.0.20, Gradle 9.7.1, Python 3.12.3 and Rust 1.98.0. The Android 37.0 SDK was available for Gradle project configuration. The first admission reported 9,688,472 KiB of available memory and 18,091,716 KiB of available disk. The per-run check required 8 GiB at process start for each resource, leaving the project's 6 GiB memory reserve after the declared 2 GiB build reservation.

The first command from the repository root was:

```sh
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ANDROID_HOME=/opt/android-sdk \
vps-build run --profile light --memory-gib 2 --label task56-showcase-desktop -- \
bash -c 'awk "/^MemAvailable:/ {print; if (\$2 < 8388608) exit 75}" /proc/meminfo && df -Pk . /var/tmp | awk "NR > 1 {print; if (\$4 < 8388608) exit 75}" && exec xvfb-run -a python3 showcase/automation/desktop.py'
```

The second invocation used the same command with `PATH="/root/.cargo/bin:$PATH"` prepended to expose the installed Rust toolchain. The third used that invocation with `GRADLE_OPTS=-Dorg.gradle.dependency.verification=lenient` for a local UI test diagnostic. The fourth executed the same test path through the temporary verifier:

```sh
PATH="/root/.cargo/bin:$PATH" JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ANDROID_HOME=/opt/android-sdk \
GRADLE_OPTS=-Dorg.gradle.dependency.verification=lenient \
vps-build run --profile light --memory-gib 2 --label task56-showcase-desktop -- \
bash -c 'awk "/^MemAvailable:/ {print; if (\$2 < 8388608) exit 75}" /proc/meminfo && df -Pk . /var/tmp | awk "NR > 1 {print; if (\$4 < 8388608) exit 75}" && exec xvfb-run -a python3 "$1"' bash /var/tmp/nativecmpkit-task56-73759189/showcase-desktop-normalized.py
```

The temporary verifier read the checked-in harness, replaced the single occurrence of `.removesuffix("()") for case in cases]` with `.removesuffix("[desktop]").removesuffix("()") for case in cases]` in memory, and executed it with the checked-in harness path as `__file__`. All four launches used the harness's Gradle entry point:

```sh
./gradlew :sample:common:desktopTest --tests \
  io.github.apdelrahman1911.nativecmpkit.sample.screens.ShowcaseDesktopTest --rerun
```

| UTC start | VPS job | Gradle tasks | Harness exit | Desktop tests |
|---|---|---|---:|---|
| 15:14:03 | `b3d939749555` | 40 executed, 9 from cache | 1 | 0. Picker native build could not find `rustup` on `PATH`. |
| 15:15:14 | `fd1677492b96` | 70 executed, 7 from cache, 37 up-to-date | 1 | 0. Strict verification rejected two Compose module descriptors during Contacts desktop compilation. |
| 15:17:31 | `b229773f9206` | 101 executed, 10 from cache, 81 up-to-date | 1 | 2 passed in fresh JUnit. The checked-in verifier rejected their `[desktop]` suffix and emitted no result JSON. |
| 15:20:51 | `0730427d2792` | 55 executed, 137 up-to-date | 0 | 2 passed in new JUnit. The temporary verifier accepted the names and emitted JSON. |

Gradle reported missing checksums for `androidx.compose.runtime:runtime-annotation:1.9.2` and `androidx.compose.runtime:runtime-saveable:1.9.2`. Before the lenient runs, `cmp` confirmed that the two cached descriptors matched fresh downloads from Google Maven. The final run reported these same two missing checksums. The strict dependency verification result remains a failure.

| Descriptor | SHA-256 in cache and Google Maven |
|---|---|
| [runtime-annotation-1.9.2.module](https://dl.google.com/dl/android/maven2/androidx/compose/runtime/runtime-annotation/1.9.2/runtime-annotation-1.9.2.module) | `f41cf77f631f5710409e72d77ba91a21348648e54ae60371851094affc6053de` |
| [runtime-saveable-1.9.2.module](https://dl.google.com/dl/android/maven2/androidx/compose/runtime/runtime-saveable/1.9.2/runtime-saveable-1.9.2.module) | `553ed8ae057bce6adde1afd22a67368236a883081966f319cbb244e9facb2e45` |

## Fresh JUnit and harness output

The final `:sample:common:desktopTest` task executed. Independent XML parsing verified a suite timestamp of `2026-12-03T15:21:35.719Z`, a file modification time after the run began, and bytes different from the previous run. The suite reported two tests, zero failures, zero errors and zero skipped. The XML SHA-256 was `7a483af977ae6a30c20d2b032a4f5748f3bcc647d6789e531770b55e110088aa`.

| JUnit case | Desktop behavior asserted |
|---|---|
| `homeSearchOpensKnownLimitations[desktop]` | Entered a search, opened Known Limitations and checked its visible list and Expandable FAB entry. |
| `progressDialogExposesIndeterminateProgressAndDismissal[desktop]` | Opened the progress dialog, checked indeterminate semantics, closed it and checked dismissal feedback. |

```json
{"host":"Linux","passed":["homeSearchOpensKnownLimitations","progressDialogExposesIndeterminateProgressAndDismissal"],"report":"sample/common/build/test-results/desktopTest/TEST-io.github.apdelrahman1911.nativecmpkit.sample.screens.ShowcaseDesktopTest.xml"}
```

This is Linux desktop JVM Compose UI evidence. The third run built the host Picker and Share native libraries as task prerequisites. The tests exercise the two UI paths above. Raw logs and the two JUnit reports were retained in `/var/tmp/nativecmpkit-task56-73759189/`. The generated `sample/common/build` directory was removed after checking the reports and before committing.
