// SPDX-License-Identifier: Apache-2.0
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.ui.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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

/**
 * Override the system preferences for Liquid Glass controls in this composition subtree.
 *
 * Custom composables that want live UIKit accessibility updates with scoped observer cleanup
 * should call [rememberLiquidGlassEffectsPolicy]; reading this local directly reads the current
 * override or system value without registering a notification observer on its own.
 */
val LocalLiquidGlassEffectsPolicy = compositionLocalWithComputedDefaultOf { systemLiquidGlassEffectsPolicy() }

private val conservativeEffectsPolicy = LiquidGlassEffectsPolicy(reducedMotion = true, reducedTransparency = true)

internal fun systemLiquidGlassEffectsPolicy(): LiquidGlassEffectsPolicy =
    if (NSThread.isMainThread) systemEffectsPolicy.observedPolicy ?: readUIKitEffectsPolicy() else conservativeEffectsPolicy

private fun readUIKitEffectsPolicy() = LiquidGlassEffectsPolicy(
    reducedMotion = UIAccessibilityIsReduceMotionEnabled(),
    reducedTransparency = UIAccessibilityIsReduceTransparencyEnabled(),
)

/**
 * Observes [LocalLiquidGlassEffectsPolicy] while keeping UIKit Reduce Motion and Reduce
 * Transparency notification observers registered for the lifetime of this composition scope.
 */
@Composable
fun rememberLiquidGlassEffectsPolicy(): LiquidGlassEffectsPolicy {
    DisposableEffect(Unit) {
        systemEffectsPolicy.acquire()
        onDispose { systemEffectsPolicy.release() }
    }
    return LocalLiquidGlassEffectsPolicy.current
}

internal class LiquidGlassEffectsObservers<Token : Any>(
    private val readPolicy: () -> LiquidGlassEffectsPolicy,
    private val register: (() -> Unit) -> List<Token>,
    private val remove: (Token) -> Unit,
) {
    private var consumers = 0
    private var tokens = emptyList<Token>()
    private val policy = mutableStateOf<LiquidGlassEffectsPolicy?>(null)
    val observedPolicy: LiquidGlassEffectsPolicy? get() = policy.value

    fun acquire() {
        if (consumers == 0) {
            tokens = register { if (consumers > 0) policy.value = readPolicy() }
            policy.value = readPolicy()
        }
        consumers++
    }

    fun release() {
        check(consumers > 0)
        if (--consumers == 0) {
            tokens.forEach(remove)
            tokens = emptyList()
            policy.value = null
        }
    }
}

private val systemEffectsPolicy by lazy {
    val center = NSNotificationCenter.defaultCenter
    LiquidGlassEffectsObservers(
        readPolicy = ::readUIKitEffectsPolicy,
        register = { update ->
            listOfNotNull(
                UIAccessibilityReduceMotionStatusDidChangeNotification,
                UIAccessibilityReduceTransparencyStatusDidChangeNotification,
            ).map { name ->
                center.addObserverForName(name, null, NSOperationQueue.mainQueue) { update() }
            }
        },
        remove = { center.removeObserver(it) },
    )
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
