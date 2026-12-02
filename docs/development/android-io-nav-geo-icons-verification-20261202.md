# TASK-11 Android host and desktop verification

2026-12-02 UTC. Requested baseline `8acd4a951`, with the isolated checkout
initially at `16d79c9f2`. Final test source revision
`22a0651ca06d28c83a7bdfa0c2c32d8f0983752d`.

## Selection limit reconciliation

`git show` of `c39b8018d` and `39f581545` was compared with the checked-out picker.
The current common constructor already rejects nonpositive counts, and `FileName.kt`
already provides `resultLimit()` and `limitedTo()`. Android already chooses a
single-result contract for one item, clamps its native request, and uses a saved
launch-time limit for both media and document results. The shared tests use the
existing helpers, and host tests exercise native clamping through the actual
AndroidX intent. The grant-bearing tree URI also has a picker result regression.

`commonMain` has no required logic delta. The `Multiple` KDoc can clarify that
zero and negative arguments throw `IllegalArgumentException`, native pickers can
impose a smaller UI cap, and the delivered result is also capped on native and
fallback paths.

## Cupertino icon semantics

The first execution at `295975d6f727933e7410039e87ce1d7c34bb4414` found
one failure across 331 tests and exited `1`. In the Cupertino
`labeledIconOnlyButtonKeepsOneLabelAndItsActionAtDifferentFontScales` test,
the unmerged tree exposed private-use glyph text from the child `Text`.
The existing wrapper cleared the glyph from the merged accessibility tree.
Clearing semantics on the glyph's own text node preserves its drawing and the
wrapper's label and role. The test assertions and font resource are unchanged.

## Commands

The Gradle run used the installed JDK 17, Android SDK platform 37, and an owned
Xvfb display. The VPS gate admitted it with the normal profile, one Gradle
worker and a 5 GiB reservation. Its subprocess checked the project disk and RAM
floors before starting Gradle.

```sh
python3 -B scripts/development/verify_namespace.py
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ANDROID_HOME=/opt/android-sdk \
  vps-build run --profile normal --memory-gib 5 --label nativecmpkit-task11-io-nav-geo -- \
  bash -c 'test "$(df -B1 --output=avail . | tail -1)" -ge 8589934592 && test "$(awk '\''/^MemAvailable:/ {print $2}'\'' /proc/meminfo)" -ge 6291456 || exit 75; exec xvfb-run -a "$@"' task11 \
  ./gradlew --continue --no-build-cache --console=plain --max-workers=1 --no-configuration-cache \
  '-Dorg.gradle.jvmargs=-Xmx2048m -XX:MaxMetaspaceSize=768m -Dfile.encoding=UTF-8' \
  :nativecmpkit-file-picker:testAndroidHostTest --rerun \
  :nativecmpkit-io:testAndroidHostTest --rerun \
  :nativecmpkit-cupertino-icons:desktopTest --rerun \
  :nativecmpkit-navigation:desktopTest --rerun \
  :nativecmpkit-navigation:testAndroidHostTest --rerun \
  :nativecmpkit-geo:desktopTest --rerun \
  :nativecmpkit-geo:testAndroidHostTest --rerun
```

The namespace audit exited `0` with 1,879 active files and 0 findings. The
first Gradle command exited `1` during task configuration because Gradle
rejected `--keep-going`. That invocation passed the seven task paths first,
then the same JVM argument and
`--max-workers=1 --no-configuration-cache --no-build-cache --console=plain --keep-going`.
It executed zero tests.
The first test execution used the command above without the seven
`--rerun` flags on a fresh worktree.

## JUnit XML

The final Gradle invocation exited `0`. Each requested test task executed,
and the counts below reconcile the XML suite attributes with the individual
test cases.

| Task | XML suites | Tests | Failures | Errors | Skipped |
| --- | ---: | ---: | ---: | ---: | ---: |
| `:nativecmpkit-file-picker:testAndroidHostTest` | 14 | 70 | 0 | 0 | 0 |
| `:nativecmpkit-io:testAndroidHostTest` | 8 | 28 | 0 | 0 | 0 |
| `:nativecmpkit-cupertino-icons:desktopTest` | 1 | 4 | 0 | 0 | 0 |
| `:nativecmpkit-navigation:desktopTest` | 7 | 59 | 0 | 0 | 0 |
| `:nativecmpkit-navigation:testAndroidHostTest` | 4 | 38 | 0 | 0 | 0 |
| `:nativecmpkit-geo:desktopTest` | 4 | 39 | 0 | 0 | 0 |
| `:nativecmpkit-geo:testAndroidHostTest` | 6 | 93 | 0 | 0 | 0 |
| **Total** | **44** | **331** | **0** | **0** | **0** |

The file-picker count includes 14 Android selection-limit cases across API 28
and 35, three common selection-limit cases, and the folder result regression.
The original reports are under each module's `build/test-results/<task>/`.
The isolated worktree retains logs, exit statuses and both sets of XML reports
under `.gradle/task11-evidence/`.

The Android host evidence covers picker contracts, tree URI delivery,
Robolectric bookmark bookkeeping, and in-process provider metadata.
Desktop evidence includes Cupertino icon semantics. Real Android picker UI,
OS grant persistence/restart, external providers, and assistive technology
checks remain device or platform acceptance work for #45, #54, #55, and #97.
