// SPDX-License-Identifier: Apache-2.0
@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.ui.test.ExperimentalTestApi::class,
    io.github.apdelrahman1911.nativecmpkit.ui.ExperimentalNativeCmpKitUiApi::class,
)

package io.github.apdelrahman1911.nativecmpkit.ui.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

class AdaptiveBarTransitionTest {
    @Test
    fun desktopTopBarClipsAndCompositesItsScrollColorsDuringPushAndPop() = runComposeUiTest {
        val route = mutableIntStateOf(0)
        val backdrop = Color.White
        setContent {
            MaterialTheme {
                Row(Modifier.size(240.dp, 84.dp).background(backdrop).testTag("viewport")) {
                    Box(Modifier.width(180.dp).clipToBounds()) {
                        AnimatedContent(
                            targetState = route.intValue,
                            modifier = Modifier.alpha(0.5f),
                            transitionSpec = {
                                val direction = if (targetState > initialState) 1 else -1
                                slideInHorizontally(tween(600, easing = LinearEasing)) { direction * it } togetherWith
                                    slideOutHorizontally(tween(600, easing = LinearEasing)) { -direction * it }
                            },
                        ) { screen ->
                            val scrollState = rememberTopAppBarState(
                                initialHeightOffsetLimit = -64f,
                                initialContentOffset = if (screen == 0) 0f else -100f,
                            )
                            AdaptiveTopBar(
                                modifier = Modifier.requiredWidth(220.dp),
                                windowInsets = WindowInsets(0, 0, 0, 0),
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = Color.Red,
                                    scrolledContainerColor = Color.Blue,
                                ),
                                scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(scrollState),
                            )
                        }
                    }
                }
            }
        }

        fun assertBars(red: Boolean, blue: Boolean) {
            val pixels = onNodeWithTag("viewport").captureToImage().toPixelMap()
            val y = pixels.height / 3
            val viewportWidth = pixels.width * 3 / 4
            val row = (0 until viewportWidth).map { pixels[it, y] }
            assertTrue(
                row.any { it.red > 0.9f && it.green in 0.4f..0.6f && it.blue in 0.4f..0.6f } == red,
                "Expected translucent edge color presence $red, sampled ${row.distinct().take(8)}",
            )
            assertTrue(
                row.any { it.blue > 0.9f && it.green in 0.4f..0.6f && it.red in 0.4f..0.6f } == blue,
                "Expected translucent scrolled color presence $blue, sampled ${row.distinct().take(8)}",
            )
            assertTrue((viewportWidth + 2 until pixels.width).all { pixels[it, y] == backdrop },
                "The bars must stay clipped to the viewport")
        }

        waitForIdle()
        assertBars(red = true, blue = false)
        mainClock.autoAdvance = false
        runOnIdle { route.intValue = 1 }
        mainClock.advanceTimeBy(320)
        assertBars(red = true, blue = true)
        mainClock.advanceTimeBy(800)
        assertBars(red = false, blue = true)
        runOnIdle { route.intValue = 0 }
        mainClock.advanceTimeBy(320)
        assertBars(red = true, blue = true)
        mainClock.advanceTimeBy(800)
        assertBars(red = true, blue = false)
    }
}
