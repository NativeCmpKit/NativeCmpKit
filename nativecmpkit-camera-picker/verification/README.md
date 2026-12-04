# Focused camera verification

The module-local init script adds the supplemental Android recreation fixture and
the iOS threading/output application task on request. Use an owned Android
Emulator with the emulated camera enabled or an owned booted arm64 iOS Simulator.

## Android recreation and cancellation

```sh
ANDROID_SERIAL="$EMULATOR_SERIAL" ./gradlew \
  -I nativecmpkit-camera-picker/verification/camera.init.gradle \
  -PnativecmpkitCameraScenario=true \
  -Pandroid.testInstrumentationRunnerArguments.class=io.github.apdelrahman1911.nativecmpkit.camerapicker.AndroidCameraScenarioTest \
  :nativecmpkit-camera-picker:connectedAndroidDeviceTest
```

The two tests call `ActivityScenario.recreate()` on the public Compose consumer.
The fixture holds the TakePicture request and dispatches a controlled result
through the restored ActivityResultRegistry. The original request code, saved
URI, readable output, exactly-once result, and cancellation cleanup are asserted
without depending on an installed camera app's UI. The existing hosted
restoration and callback-substitution profiles cover the separate-UID receiver
and genuine Android result delivery.

Use `:nativecmpkit-camera-picker:assembleAndroidDeviceTest` with the same init
script and scenario property for an APK-only check.

## iOS threading and output ownership

```sh
./gradlew -I nativecmpkit-camera-picker/verification/camera.init.gradle \
  -PnativecmpkitCameraApplication=true \
  -PnativecmpkitSimulatorDevice="$SIMULATOR_UUID" \
  :nativecmpkit-camera-picker:iosSimulatorArm64ApplicationTest
```

This selects one `IosCameraThreadingTest` method and three
`IosCameraOutputTest` methods. The task creates a disposable application from the
normal iOS test compilation, forwards the Kotlin/Native TeamCity stream to
Gradle through the shared UIKit console protocol, and uninstalls the application.
The threading test presents the system photo picker and cancels it without
selecting an asset. The output tests write temporary files in the app sandbox.
The supplemental app runs without a Photos privacy grant or PhotoKit readback.
Use the JUnit output under `build/test-results/cameraApplicationTest` in the
module to verify the four results. The
existing source-pinned ownership profile covers the fallback, competing modal,
missing image, and real PNG/JPEG encoding cases.
