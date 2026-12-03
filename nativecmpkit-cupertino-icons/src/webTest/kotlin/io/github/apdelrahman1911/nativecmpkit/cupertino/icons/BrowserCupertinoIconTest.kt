// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.cupertino.icons

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.apdelrahman1911.nativecmpkit.nativecmpkit_cupertino_icons.generated.resources.Res
import io.github.apdelrahman1911.nativecmpkit.nativecmpkit_cupertino_icons.generated.resources.sf_symbols
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestResult
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.preloadFont
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@OptIn(ExperimentalTestApi::class)
internal expect fun runBrowserIconTest(block: suspend ComposeUiTest.() -> Unit): TestResult

@OptIn(ExperimentalTestApi::class)
class BrowserCupertinoIconTest {
    @Test
    fun decorativeAndLabelledIconsHideGlyphTextInBothSemanticsTrees(): TestResult = runBrowserIconTest {
        setContent {
            Row {
                CupertinoIcon(CupertinoIcons.house, Modifier.testTag("home"))
                CupertinoIcon(CupertinoIcons.heartFill, contentDescription = "Favorite")
            }
        }

        for (unmerged in listOf(false, true)) {
            val description = SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription)
            onAllNodes(description, useUnmergedTree = unmerged).assertCountEquals(1)
            onNodeWithContentDescription("Favorite", useUnmergedTree = unmerged)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Image))
            onNodeWithTag("home", useUnmergedTree = unmerged).assert(description.not())
            onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = unmerged)
                .assertCountEquals(0)
        }
    }

    @OptIn(ExperimentalResourceApi::class)
    @Test
    fun explicitAndInheritedTintRenderAtStableSizeAfterFontScaleChanges(): TestResult = runBrowserIconTest {
        val scale = mutableStateOf(1f)
        val explicitTint = mutableStateOf(Color.Red)
        val inheritedTint = mutableStateOf(Color.Green)
        var fontReady = false
        setContent {
            if (preloadFont(Res.font.sf_symbols).value != null) {
                SideEffect { fontReady = true }
            }
            CompositionLocalProvider(LocalDensity provides Density(1f, scale.value),
                LocalContentColor provides inheritedTint.value) {
                Row(Modifier.background(Color.White)) {
                    CupertinoIcon(CupertinoIcons.heartFill, Modifier.testTag("explicit"), 48.dp, explicitTint.value)
                    CupertinoIcon(CupertinoIcons.heartFill, Modifier.testTag("inherited"), 48.dp)
                    CupertinoIcon(CupertinoIcons.house, Modifier.testTag("different"), 48.dp)
                }
            }
        }

        fun solidInk(tag: String, color: Color): Set<IntOffset> {
            val node = onNodeWithTag(tag, useUnmergedTree = true)
                .assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
            val pixels = node.captureToImage().toPixelMap()
            return buildSet {
                for (y in 0 until pixels.height) {
                    for (x in 0 until pixels.width) {
                        if (pixels[x, y] == color) add(IntOffset(x, y))
                    }
                }
            }
        }

        // Alternate browser events with Compose frames while the bundled font loads.
        val deadline = TimeSource.Monotonic.markNow() + 10.seconds
        while (!runOnIdle { fontReady }) {
            assertTrue(deadline.hasNotPassedNow(), "The bundled browser font did not load")
            withContext(Dispatchers.Default) { delay(16) }
        }
        val original = solidInk("explicit", Color.Red)
        assertTrue(original.size > 100)
        assertEquals(original, solidInk("inherited", Color.Green))
        val different = solidInk("different", Color.Green)
        assertTrue(different.size > 100)
        assertTrue(original != different, "Distinct code points must not draw the same fallback box")

        runOnIdle {
            scale.value = 2f
            explicitTint.value = Color.Blue
            inheritedTint.value = Color.Magenta
        }
        assertEquals(original, solidInk("explicit", Color.Blue))
        assertEquals(original, solidInk("inherited", Color.Magenta))
    }
}
