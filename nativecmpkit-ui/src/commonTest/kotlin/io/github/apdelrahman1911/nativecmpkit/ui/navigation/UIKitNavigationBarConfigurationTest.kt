// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.ui.navigation

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class UIKitNavigationBarConfigurationTest {
    @Test
    fun originalConstructorCopyAndDestructuringRetainTheirSourceContract() {
        val configuration = UIKitNavigationBarConfiguration(true, false, Color.Red, Color.Blue)
        val (largeTitles, translucent, titleColor, tintColor) = configuration
        assertEquals(true, largeTitles)
        assertEquals(false, translucent)
        assertEquals(Color.Red, titleColor)
        assertEquals(Color.Blue, tintColor)
        assertNull(configuration.titleTypography)
        assertNull(configuration.largeTitleTypography)
        assertEquals(configuration, configuration.copy())
        assertEquals(Color.Green, configuration.copy(titleColor = Color.Green).titleColor)
        assertEquals(
            UIKitNavigationBarConfiguration(false, true, Color.Unspecified, Color.Unspecified),
            UIKitNavigationBarConfiguration(),
        )
    }

    @Test
    fun fontsAreIndependentAndCopyCanClearEitherOverride() {
        val regular = UIKitNavigationBarTitleTypography(20.0)
        val large = UIKitNavigationBarTitleTypography(34.0, FontWeight.Bold)
        val configuration = UIKitNavigationBarConfiguration(titleTypography = regular, largeTitleTypography = large)
        assertEquals(FontWeight.Normal, regular.fontWeight)
        assertEquals(large, configuration.copy(titleTypography = null).largeTitleTypography)
        assertEquals(regular, configuration.copy(largeTitleTypography = null).titleTypography)
        assertNull(configuration.copy(largeTitleTypography = null).largeTitleTypography)
    }

    @Test
    fun registeredFontNamesSurviveCopiesAndCanBeClearedIndependently() {
        val (size, weight) = UIKitNavigationBarTitleTypography(19.0, FontWeight.Medium)
        val named = UIKitNavigationBarTitleTypography(size, weight, fontName = "HelveticaNeue")
        val top = UIKitNavigationBarConfiguration(titleTypography = named)
        val tabs = UIKitTabBarConfiguration(Color.Red, Color.Blue, false).copy(titleTypography = named)

        assertEquals("HelveticaNeue", top.copy(tintColor = Color.Green).titleTypography?.fontName)
        assertEquals(named, tabs.copy(selectedItemColor = Color.Green).titleTypography)
        assertEquals(weight, named.copy(fontName = null).fontWeight)
        assertNull(tabs.copy(titleTypography = null).titleTypography)
        assertNull(named.copy(fontName = null).fontName)
    }

    @Test
    fun fontSizeMustBeFiniteAndPositive() {
        for (size in listOf(Double.NaN, Double.POSITIVE_INFINITY, -1.0, 0.0)) {
            assertFailsWith<IllegalArgumentException> { UIKitNavigationBarTitleTypography(size) }
        }
    }
}
