# TASK-102 iOS 26.5 focused acceptance

Implementation base `f7f3d7dc55fbb45ef5ee7b64a861035c99166043`. The reported
timeout was in the `macos-ios26-uikit-apps` lane at `43549eb1b`, run
`47258403347`, job `144791475528`. The transport identified the unfinished
drag-removal test but supplied no blocked-thread stack or failing phase within
the test.

Compose UI Test 1.12.0 dispatches off-main Skiko operations through
`NSRunLoop.mainRunLoop.performBlock` followed by `runMode`. TASK-99 bypassed
this path for native toolbar fallback by using the owned application window.
The drag and shader tests need a virtual frame clock and Skiko input and pixel
capture, so they enter the main thread once and run the virtual scene there.
While its clock is frozen, Skiko idle processing cannot deliver the recomposition
frames required to remove and replace the drag modifier. The regression now
advances until disposal and replacement are observed. Scene cancellation still
resets actual pointer input after resetting the injector.

The two toolbar failures used Kotlin reference equality on UIKit objects
retrieved through Objective-C interop. The assertions now compare retained
native pointers for reuse, rebuild, and retention through deactivation. The
toolbar and UIImage object tests enter the main thread directly.

The manual `macos-ios26-focused` lane runs WebView cookie tests in the simulator
library runner, the selected suites in the UIKit application runner, and the
file-picker application tests. It attempts all three commands and propagates
the first failure.

| Check | Exit | Evidence |
| --- | ---: | --- |
| `PYTHONPATH=scripts/ci python3 -B -m unittest test_platform_acceptance_workflow -v` | 0 | 9 workflow source and orchestration tests |
| iOS test-source cross-compile below | 0 | `compileTestKotlinIosSimulatorArm64` executed on Linux. Gradle reported 20 executed tasks and 8 from cache. |
| `git diff --check` | 0 | Patch whitespace |

```sh
vps-build run --profile normal --memory-gib 5 --project-lock /root/.local/state/vps-build/locks/nativeCmpKit.lock --label nativeCmpKit-task102 -- env JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :nativecmpkit-ui:compileTestKotlinIosSimulatorArm64 --no-daemon --no-configuration-cache --max-workers=2 -Pandroid.aapt2FromMavenOverride=/opt/android-sdk/build-tools/36.0.0/aapt2
```

The compile produced a Kotlin library. Zero native tests executed, and iOS 26.5
runtime confirmation remains pending. No remote actions were taken.
