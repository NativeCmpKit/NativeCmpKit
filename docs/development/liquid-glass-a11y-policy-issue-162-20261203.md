# Liquid Glass accessibility effects for issue 162

The iOS Liquid Glass button, slider and switch use UIKit’s Reduce Motion and Reduce Transparency settings. Two shared main-queue observers update existing compositions when UIKit posts a change. A composition can supply `LocalLiquidGlassEffectsPolicy` to select either preference independently. Reads outside the UIKit main thread select the conservative policy. A directly constructed `InteractiveHighlight` captures its initial system policy. `LiquidGlassButton` retires its helper when the effective policy changes. [UIKit accessibility preferences](https://developer.apple.com/documentation/UIKit/UIAccessibility)

| UIKit preferences | Button surface and feedback | Standalone drawing highlight |
| --- | --- | --- |
| Neither | Glass with spring-driven press and drag deformation | Lazy SkSL effect on the first visible press |
| Reduce Motion | Glass with immediate color feedback and fixed geometry | Immediate flat press feedback with zero drag offset |
| Reduce Transparency | Opaque surface and immediate color feedback | Flat press feedback with no SkSL effect |
| Both | Opaque surface and immediate color feedback | Immediate flat press feedback with zero drag offset |

Opaque controls skip backdrop capture and drawing. Button fallback colors blend a supplied surface or tint into the theme surface and provide a default content color with at least 4.5:1 contrast against the resulting fill. The slider and switch use solid tracks and outlined solid thumbs. Reduce Motion also stops slider and switch thumb deformation and makes switch state changes immediate. Dragging still tracks the pointer.

The button’s normal path consumes gesture feedback from the helper and never installs its shader drawing modifier. The optional standalone drawing modifier attempts compilation only for a visible, nonzero press in normal mode. Each draw releases its transient native shader. Disposal cancels helper-owned work and releases its native builder. The caller’s coroutine scope remains active.

## Verification

Local baseline `d0316e389f91cd7e1b61ab090402ac7c6eb32bc0` plus the TASK-46 source changes. Linux x86-64, JDK 17, Gradle 9.7.1, Kotlin 2.4.20. The local Xvfb and VPS build gates wrapped the requested command.

```sh
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 xvfb-run -a \
  vps-build run --profile normal --label task46-ui-a11y -- ./gradlew \
  :nativecmpkit-ui:compileKotlinIosSimulatorArm64 \
  :nativecmpkit-ui:compileTestKotlinIosSimulatorArm64 \
  :nativecmpkit-ui:desktopTest --max-workers=2 --no-configuration-cache
```

Exit 0. Two UI iOS simulator arm64 Kotlin compilation tasks executed successfully, one for production and one for tests. Gradle reported 45 actionable tasks, with 34 executed and 11 restored from cache. The desktop test task was restored from cache and contributed zero executed tests in this run.

The test KLIB contains four new policy tests and the two updated lifecycle tests. The new tests exercise 100 real normal-mode buttons, both theme variants of the opaque surface with a supplied backdrop that fails if drawn, a real highlight under all four policy combinations, a normal-mode Skia builder released on policy change, and reduced-motion button feedback. The production KLIB exports the original `InteractiveHighlight` constructor with its default position argument.

A separate desktop run requested fresh execution.

```sh
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 xvfb-run -a \
  vps-build run --profile normal --label task46-ui-a11y -- ./gradlew \
  :nativecmpkit-ui:desktopTest --rerun --max-workers=2 --no-configuration-cache
```

Exit 130 after canceling the queued retry. The VPS gate required 9.0 GiB of available memory and reported 7.7 GiB at cancellation. The desktop cache contained 206 passing cases across 37 suites, with zero failures, errors or skips. The requested command and retry together executed zero fresh desktop tests.

Zero Apple links and zero UIKit tests executed on this host. The iOS runtime cases, an Instruments allocation comparison and frame-time and overdraw measurements on older and current Apple hardware remain open for issue 162.
