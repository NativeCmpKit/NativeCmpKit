// SPDX-License-Identifier: Apache-2.0
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.ui.navigation

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import io.github.apdelrahman1911.nativecmpkit.ui.internal.runNativeUiTest
import io.github.apdelrahman1911.nativecmpkit.ui.utils.toUIColor
import platform.UIKit.NSFontAttributeName
import platform.UIKit.NSForegroundColorAttributeName
import platform.UIKit.UIColor
import platform.UIKit.UIFont
import platform.UIKit.UIFontWeightBold
import platform.UIKit.UINavigationBar
import platform.UIKit.UINavigationBarAppearance
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

class TopBarTypographyTest {
    @Test
    fun typographyAndColorComposeAndRestoreEachAppearanceDefaults() = runNativeUiTest {
        assertAppearanceOverrides(useLiquidGlass = false)
    }

    @Test
    fun liquidGlassAppearanceAppliesTintAndRestoresSystemTypography() = runNativeUiTest {
        assertAppearanceOverrides(useLiquidGlass = true)
    }

    private fun assertAppearanceOverrides(useLiquidGlass: Boolean) {
        val bar = UINavigationBar().apply { tintColor = UIColor.grayColor }
        val original = listOf(16.0, 17.0, 18.0).map { size ->
            UINavigationBarAppearance().apply {
                titleTextAttributes = mapOf(NSFontAttributeName to UIFont.systemFontOfSize(size))
                largeTitleTextAttributes = mapOf(NSFontAttributeName to UIFont.systemFontOfSize(size + 12.0))
            }
        }
        bar.standardAppearance = original[0]
        bar.scrollEdgeAppearance = original[1]
        bar.compactAppearance = original[2]
        val manager = TopBarManager(bar)
        val initial = UIKitNavigationBarConfiguration(prefersLargeTitles = true)
        val styled = initial.copy(
            titleColor = Color.Red,
            tintColor = Color.Blue,
            titleTypography = UIKitNavigationBarTitleTypography(21.0, FontWeight.Medium, "HelveticaNeue"),
            largeTitleTypography = UIKitNavigationBarTitleTypography(35.0, FontWeight.Bold, "NativeCmpKit-Unregistered-Font"),
        )
        fun update(configuration: UIKitNavigationBarConfiguration) {
            manager.update("Title", emptyList(), emptyList(), configuration, useLiquidGlass, 1f)
        }
        fun appearances() = listOf(bar.standardAppearance, assertNotNull(bar.scrollEdgeAppearance),
            assertNotNull(bar.compactAppearance))

        update(initial)
        assertEquals(UIColor.grayColor, bar.tintColor)
        update(styled)
        assertEquals(Color.Blue.toUIColor(), bar.tintColor)
        for (appearance in appearances()) {
            val custom = assertIs<UIFont>(appearance.titleTextAttributes[NSFontAttributeName])
            assertEquals(assertNotNull(UIFont.fontWithName("HelveticaNeue", 21.0)).fontName, custom.fontName)
            assertEquals(21.0, custom.pointSize)
            assertFont(35.0, UIFontWeightBold, appearance.largeTitleTextAttributes)
            assertEquals(Color.Red.toUIColor(), appearance.titleTextAttributes[NSForegroundColorAttributeName])
            assertEquals(Color.Red.toUIColor(), appearance.largeTitleTextAttributes[NSForegroundColorAttributeName])
        }

        update(styled.copy(titleTypography = null, largeTitleTypography = null))
        for ((appearance, baseline) in appearances().zip(original)) {
            assertEquals(baseline.titleTextAttributes[NSFontAttributeName], appearance.titleTextAttributes[NSFontAttributeName])
            assertEquals(baseline.largeTitleTextAttributes[NSFontAttributeName], appearance.largeTitleTextAttributes[NSFontAttributeName])
            assertEquals(Color.Red.toUIColor(), appearance.titleTextAttributes[NSForegroundColorAttributeName])
            assertEquals(Color.Red.toUIColor(), appearance.largeTitleTextAttributes[NSForegroundColorAttributeName])
        }

        update(initial)
        assertEquals(UIColor.grayColor, bar.tintColor)
        for ((appearance, baseline) in appearances().zip(original)) {
            assertEquals(baseline.titleTextAttributes, appearance.titleTextAttributes)
            assertEquals(baseline.largeTitleTextAttributes, appearance.largeTitleTextAttributes)
        }
    }

    private fun assertFont(size: Double, weight: Double, attributes: Map<Any?, *>) {
        val font = assertIs<UIFont>(attributes[NSFontAttributeName])
        assertEquals(size, font.pointSize)
        assertEquals(UIFont.systemFontOfSize(size, weight).fontName, font.fontName)
    }
}
