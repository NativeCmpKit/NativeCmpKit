// SPDX-License-Identifier: Apache-2.0
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.ui.utils

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalWithComputedDefaultOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSThread
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.UIAccessibilityIsReduceTransparencyEnabled
import platform.UIKit.UIAccessibilityReduceMotionStatusDidChangeNotification
import platform.UIKit.UIAccessibilityReduceTransparencyStatusDidChangeNotification

/** Independent iOS accessibility preferences for Liquid Glass effects. */
@Immutable
data class LiquidGlassEffectsPolicy(
    val reducedMotion: Boolean = false,
    val reducedTransparency: Boolean = false,
) {
    internal val usesBackdrop: Boolean get() = !reducedTransparency
    internal val animatesDeformation: Boolean get() = !reducedMotion
    internal val usesHighlightShader: Boolean get() = usesBackdrop && animatesDeformation
}

/** Override the system preferences for Liquid Glass controls in this composition subtree. */
val LocalLiquidGlassEffectsPolicy = compositionLocalWithComputedDefaultOf { systemLiquidGlassEffectsPolicy() }

private val conservativeEffectsPolicy = LiquidGlassEffectsPolicy(reducedMotion = true, reducedTransparency = true)

internal fun systemLiquidGlassEffectsPolicy(): LiquidGlassEffectsPolicy =
    if (NSThread.isMainThread) systemEffectsPolicy.value else conservativeEffectsPolicy

private fun readUIKitEffectsPolicy() = LiquidGlassEffectsPolicy(
    reducedMotion = UIAccessibilityIsReduceMotionEnabled(),
    reducedTransparency = UIAccessibilityIsReduceTransparencyEnabled(),
)

// One process-wide pair of observers, independent of the number of controls.
// The callbacks only retain shared state, and UIKit reads run on the main queue.
private val systemEffectsPolicy by lazy {
    val state = mutableStateOf(readUIKitEffectsPolicy())
    val center = NSNotificationCenter.defaultCenter
    for (name in listOfNotNull(
        UIAccessibilityReduceMotionStatusDidChangeNotification,
        UIAccessibilityReduceTransparencyStatusDidChangeNotification,
    )) {
        center.addObserverForName(name, null, NSOperationQueue.mainQueue) {
            state.value = readUIKitEffectsPolicy()
        }
    }
    state
}

internal fun Color.opaqueGlassColor(base: Color): Color =
    if (isSpecified) compositeOver(base.copy(alpha = 1f)) else base.copy(alpha = 1f)

internal fun Color.contrastingGlassContent(preferred: Color): Color {
    val backgroundLuminance = luminance()
    if (preferred.isSpecified) {
        val foregroundLuminance = preferred.copy(alpha = 1f).luminance()
        val contrast = (maxOf(backgroundLuminance, foregroundLuminance) + .05f) /
            (minOf(backgroundLuminance, foregroundLuminance) + .05f)
        if (contrast >= 4.5f) return preferred.copy(alpha = 1f)
    }
    return if (backgroundLuminance >= .179f) Color.Black else Color.White
}
