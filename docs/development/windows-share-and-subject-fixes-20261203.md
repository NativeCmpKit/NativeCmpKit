# Windows Share cache, subject and completion verification

TASK-65 was based on `03ab8e8d2939a36d317b929bc98edc0d837b3218` on
`t3/windows-share-subject-fixes`. Verification used this base and the local Share
changes in this commit.

## Windows cache regression

The hosted failure was run `47170157530`, attempt `1`, job `144480988737` on
`d54fc25055fb2e8bf3cc65910895654e112702f0`. The Windows job's log reported
`foreignWritablePayloadIsRejectedWithoutReplacingOrLoadingIt` at the
`grantForeignCacheWrites(payload)` call. That is fixture setup, before
extraction is asked to reject the file. Share's cache class ran 13 tests with
one failure. File Picker's cache class passed all six and did not use the
foreign-writable payload fixture. The Share desktop task reported 57 tests,
one failure and four skipped. The Gradle step exited 1. The job log was
retrieved with
`gh api repos/NativeCmpKit/NativeCmpKit/actions/jobs/144480988737/logs` (exit 0),
and the job retained artifact `15757677406`.
[Windows job](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/47170157530/job/144480988737)
· [JUnit summary](https://github.com/NativeCmpKit/NativeCmpKit/actions/runs/47170157530/artifacts/15757677406)

The Windows fixture previously demanded readback of an entire mutation mask on
a regular file, including the directory-only Windows `FILE_DELETE_CHILD`
right. It now grants Everyone `WRITE_DATA` and verifies that specific grant
before testing cache rejection. The test still checks rejection,
preservation of the original ACL and bytes, and absence of extra cache entries.
Production continues to verify the cache path, owner, ACL and payload content.
[Windows file access rights](https://learn.microsoft.com/en-us/windows/win32/fileio/file-access-rights-constants)

## Share metadata and lifecycle

- Desktop JVM tests check the JNI argument mapping for text, URL, file and
  ordered multiple files with null, empty and nonempty subject. Clipboard tests
  check the original body or URL. AppKit applies the subject to the selected
  service through the picker delegate, and the existing controlled service
  harness checks readback on that service.
- Android host tests cover absent, empty and Unicode subjects independently of
  the original text, URL or stream URI payload. The Android launcher reports
  `Presented` at chooser launch. Existing device fixtures cover delayed reads
  and grant enforcement through an owned recipient.
- JS and Wasm share tests inspect Web Share title, text and URL fields and the
  original browser file objects. The iOS simulator sources include 12
  activity-item source cases for null, empty and nonempty subjects across text,
  URL, one file and multiple files. URL and file fixtures check Foundation
  URL payloads and file order through the item-source selectors.
- Desktop virtual-time tests exercise native Busy admission, service failure
  and dismissal, timeout and cancellation. Rust now schedules AppKit cleanup
  only for the first terminal callback and the first cancellation of a live
  request. The active slot stays reserved through Main cleanup. Repeated,
  completed and unknown requests cannot schedule additional cancellation work.

## Local verification

Environment for the commands below used JDK 17
(`JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64`) and `$HOME/.cargo/bin` on
`PATH`. Cargo used the repository's 1.98.0 toolchain.

```sh
vps-build run --profile normal --label nativeCmpKit-task65 -- ./gradlew \
  --no-daemon --offline --no-build-cache --dependency-verification strict --continue \
  :nativecmpkit-share:desktopTest --tests '*NativeLibCacheTest' \
  --tests '*DesktopShareTest' --tests '*DesktopFilePreviewTest' --tests '*ShareContractsTest' \
  :nativecmpkit-share:testAndroidHostTest :nativecmpkit-share:compileTestKotlinIosSimulatorArm64

vps-build run --profile normal --label nativeCmpKit-task65 -- ./gradlew \
  --no-daemon --offline --no-build-cache --dependency-verification strict \
  :nativecmpkit-share:desktopTest --tests '*NativeLibCacheTest' \
  --tests '*DesktopShareTest' --tests '*DesktopFilePreviewTest' --tests '*ShareContractsTest'

vps-build run --profile normal --label nativeCmpKit-task65 -- xvfb-run -a ./gradlew \
  --no-daemon --offline --no-build-cache --dependency-verification strict --continue \
  :nativecmpkit-share:jsBrowserTest --tests '*WebShareSubjectTest.*' \
  :nativecmpkit-share:wasmJsBrowserTest --tests '*WebShareSubjectTest.*'

(cd nativecmpkit-share/native && cargo test)
(cd nativecmpkit-share/native && cargo test --locked)
(cd nativecmpkit-share/native && cargo check --locked --target aarch64-apple-darwin --tests --features appkit-lifecycle-tests)
```

- Combined strict Gradle run exited 0. JUnit recorded 44/44 desktop and 23/23 Android host
  cases. `compileTestKotlinIosSimulatorArm64` executed and produced the simulator
  test KLIB. It executed zero iOS tests. The focused desktop repeat exited 0
  and passed 45/45 after adding the terminal-service result test. The 45 cases
  included 13 cache, 17 desktop share, seven preview and eight common contract tests.
- The first browser invocation used the same command with
  `--tests '*WebShareSubjectTest'` for both targets and exited 0 with zero
  executed tests. The runner's wildcard filter matches method names, so the
  corrected selector includes `.*`. That run exited 0, with 14/14 subject tests
  on JS and 14/14 on Wasm. The browser runs used Chrome
  153.0.8010.36 with a disposable `CHROME_BIN` wrapper executing
  `/usr/bin/google-chrome --no-sandbox "$@"` for the root-owned Linux process.
- Cargo test exited 0 with 9/9 Linux unit tests. The locked repeat on the final
  Rust changes also exited 0 with 9/9. The Apple arm64 Cargo check exited 0 and
  type-checked the AppKit code and lifecycle harness. It executed zero AppKit tests.

## Remaining platform evidence

Windows must rerun the ACL fixture to confirm the NTFS result. The Apple
cross-checks leave UIKit activity delivery, actual Mail subject use, and
AppKit service completion, cancellation, ASan and leak/stress observations
for owned Apple runtimes. Android still needs the native chooser dismissal
receipt and the designated recipient read evidence for the integrated revision.
