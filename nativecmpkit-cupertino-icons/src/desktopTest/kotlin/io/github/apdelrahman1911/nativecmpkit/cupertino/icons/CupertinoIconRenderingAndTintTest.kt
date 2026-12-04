package io.github.apdelrahman1911.nativecmpkit.cupertino.icons

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class CupertinoIconRenderingAndTintTest {
    @Test
    fun catalogIconsHaveDistinctCenteredInkAtBothFontScales() = runComposeUiTest {
        val icons = mapOf(
            "house" to CupertinoIcons.house,
            "heartFill" to CupertinoIcons.heartFill,
            "gear" to CupertinoIcons.gear,
            "search" to CupertinoIcons.search,
        )
        val fontScale = mutableStateOf(1f)
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale.value)) {
                Row {
                    icons.forEach { (tag, code) ->
                        Box(Modifier.testTag(tag).background(Color.White).padding(4.dp)) {
                            CupertinoIcon(code, Modifier.testTag("$tag-icon"), 48.dp, Color.Black)
                        }
                    }
                }
            }
        }

        val originalShapes = mutableMapOf<String, Set<IntOffset>>()
        for (scale in listOf(1f, 2f)) {
            runOnIdle { fontScale.value = scale }
            icons.keys.forEach { tag ->
                onNodeWithTag("$tag-icon", useUnmergedTree = true)
                    .assertWidthIsEqualTo(48.dp)
                    .assertHeightIsEqualTo(48.dp)
                val pixels = onNodeWithTag(tag).captureToImage().toPixelMap()
                assertEquals(56, pixels.width)
                assertEquals(56, pixels.height)
                val ink = buildSet {
                    for (y in 0 until pixels.height) {
                        for (x in 0 until pixels.width) {
                            if (pixels[x, y] != Color.White) add(IntOffset(x, y))
                        }
                    }
                }
                assertTrue(ink.size > 100, "$tag has insufficient ink at font scale $scale")
                val left = ink.minOf { it.x }
                val right = ink.maxOf { it.x }
                val top = ink.minOf { it.y }
                val bottom = ink.maxOf { it.y }
                assertTrue(left >= 4 && top >= 4 && right < 52 && bottom < 52,
                    "$tag draws outside its icon at font scale $scale: [$left,$top]–[$right,$bottom]")
                // Measure optical ink around the centered font line, not identical glyph bearings.
                // CoreText places the bundled Flutter CupertinoIcons gear one pixel lower than
                // FreeType (macOS: y=10..51). A 6px vertical margin difference is a 3px
                // center offset. Keep horizontal tolerance at 5px and containment unchanged;
                // neither renderer may clip, change shape at font scale 2, or lose tint.
                assertTrue(abs(left - (55 - right)) <= 5 && abs(top - (55 - bottom)) <= 6,
                    "$tag is off center at font scale $scale: [$left,$top]–[$right,$bottom]")

                if (scale == 1f) originalShapes[tag] = ink
                else assertEquals(originalShapes.getValue(tag), ink, "$tag changed shape with font scale")
            }
        }
        // A shared missing-glyph box would produce the same mask for these four code points.
        assertEquals(icons.size, originalShapes.values.toSet().size)
    }

    @Test
    fun explicitTintOverridesContentColorAndOmittedTintInheritsIt() = runComposeUiTest {
        val tint = mutableStateOf(Color.Red)
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f), LocalContentColor provides Color.Green) {
                Row(Modifier.background(Color.White)) {
                    CupertinoIcon(CupertinoIcons.heartFill, Modifier.testTag("explicit"), 48.dp, tint.value)
                    CupertinoIcon(CupertinoIcons.heartFill, Modifier.testTag("inherited"), 48.dp)
                    CupertinoIcon(CupertinoIcons.heartSolid, Modifier.testTag("legacy"), 48.dp)
                }
            }
        }

        fun assertInk(tag: String, expected: Color): Set<IntOffset> {
            val pixels = onNodeWithTag(tag).captureToImage().toPixelMap()
            return buildSet {
                for (y in 0 until pixels.height) {
                    for (x in 0 until pixels.width) {
                        if (pixels[x, y] == expected) add(IntOffset(x, y))
                    }
                }
                assertTrue(size > 100, "$tag does not contain solid $expected ink")
            }
        }
        val red = assertInk("explicit", Color.Red)
        runOnIdle { tint.value = Color.Blue }
        assertEquals(red, assertInk("explicit", Color.Blue))
        assertEquals(red, assertInk("inherited", Color.Green))
        assertEquals(red, assertInk("legacy", Color.Green))
        val explicit = onNodeWithTag("explicit").captureToImage().toPixelMap()
        val inherited = onNodeWithTag("inherited").captureToImage().toPixelMap()
        val ink = red.first()
        assertNotEquals(explicit[ink.x, ink.y], inherited[ink.x, ink.y])
    }
}
