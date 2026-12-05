// SPDX-License-Identifier: Apache-2.0
@file:OptIn(
    io.github.apdelrahman1911.nativecmpkit.ui.ExperimentalNativeCmpKitUiApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class,
)

package io.github.apdelrahman1911.nativecmpkit.ui.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import io.github.apdelrahman1911.nativecmpkit.ui.internal.requireOwnedApplicationWindow
import io.github.apdelrahman1911.nativecmpkit.ui.internal.runApplicationUiTest
import io.github.apdelrahman1911.nativecmpkit.ui.internal.waitForNative
import io.github.apdelrahman1911.nativecmpkit.ui.uikit.UIKitImage
import io.github.apdelrahman1911.nativecmpkit.ui.utils.isIOS26OrAbove
import io.github.apdelrahman1911.nativecmpkit.ui.utils.toUIColor
import kotlinx.cinterop.convert
import kotlinx.cinterop.get
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.useContents
import platform.CoreGraphics.*
import platform.UIKit.*
import kotlin.test.*

class TabBarAppearanceTest {
    @Test
    fun attachedBarRendersSelectedTintAndLegacyUnselectedTintAndRestoresDefaults() = runApplicationUiTest {
        val root = runOnIdle { checkNotNull(requireOwnedApplicationWindow().rootViewController).view }
        val configuration = mutableStateOf(UIKitTabBarConfiguration())
        val items = listOf(
            UIKitUITabBarItem("Mailbox", UIKitImage.SystemName("tray.fill")),
            UIKitUITabBarItem("Favorites", UIKitImage.SystemName("heart.fill")),
        )
        setContent {
            AdaptiveNavigationBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                iosItems = items,
                iosConfiguration = configuration.value,
                content = {},
            )
        }
        waitForNative { root.tabBar()?.selectedItem?.title == "Mailbox" }
        val bar = runOnIdle { assertNotNull(root.tabBar()) }
        waitForNative { bar.renderedTintCounts() != null }
        val baseline = runOnIdle { assertNotNull(bar.renderedTintCounts()) }
        val baselineFont = runOnIdle { bar.standardAppearance.stackedLayoutAppearance.normal.titleTextAttributes[NSFontAttributeName] }
        val font = assertNotNull(UIFont.fontWithName("HelveticaNeue", 14.0))
        val selectedTint = Color(0xFFD90099)
        val unselectedTint = Color(0xFF00B24E)
        runOnIdle {
            configuration.value = UIKitTabBarConfiguration(
                selectedItemColor = selectedTint,
                unselectedItemColor = unselectedTint,
                titleTypography = UIKitNavigationBarTitleTypography(14.0, fontName = font.fontName),
            )
        }
        waitForNative { bar.tintColor == selectedTint.toUIColor() }
        runOnIdle {
            val appearance = bar.standardAppearance
            for (layout in listOf(appearance.stackedLayoutAppearance, appearance.inlineLayoutAppearance,
                appearance.compactInlineLayoutAppearance)) {
                assertEquals(font, layout.normal.titleTextAttributes[NSFontAttributeName])
                assertEquals(font, layout.selected.titleTextAttributes[NSFontAttributeName])
                run {
                    assertEquals(selectedTint.toUIColor(), layout.selected.iconColor)
                    assertEquals(unselectedTint.toUIColor(), layout.normal.iconColor)
                    assertEquals(selectedTint.toUIColor(), layout.selected.titleTextAttributes[NSForegroundColorAttributeName])
                    assertEquals(unselectedTint.toUIColor(), layout.normal.titleTextAttributes[NSForegroundColorAttributeName])
                }
            }
        }
        waitForNative {
            val (selectedPixels, unselectedPixels) = bar.renderedTintCounts() ?: return@waitForNative false
            // iOS 26's glass renderer has shipped builds which ignore the public
            // normal-state tint despite retaining the appearance values. Do not
            // REQUIRE that OS limitation: a runtime that honors tint is better.
            selectedPixels > baseline.first + 8 &&
                (isIOS26OrAbove() || unselectedPixels > baseline.second + 8)
        }
        runOnIdle {
            val (selectedPixels, normalPixels) = assertNotNull(bar.renderedTintCounts())
            assertEquals(unselectedTint.toUIColor(), bar.unselectedItemTintColor)
            println("NATIVECMPKIT_TAB_TINT ios26=${isIOS26OrAbove()} selectedPixels=$selectedPixels " +
                "unselectedPixels=$normalPixels baselineUnselected=${baseline.second} " +
                "normalAppearanceConfigured=true unselectedTintRendered=${normalPixels > baseline.second + 8}")
            configuration.value = UIKitTabBarConfiguration()
        }
        waitForNative {
            val (selectedPixels, unselectedPixels) = bar.renderedTintCounts() ?: return@waitForNative false
            selectedPixels <= baseline.first + 4 && unselectedPixels <= baseline.second + 4
        }
        runOnIdle {
            assertEquals(baselineFont, bar.standardAppearance.stackedLayoutAppearance.normal.titleTextAttributes[NSFontAttributeName])
        }
    }

    private fun UIView.tabBar(): UITabBar? =
        if (this is UITabBar) this else subviews.filterIsInstance<UIView>().firstNotNullOfOrNull { it.tabBar() }

    private fun UITabBar.renderedTintCounts(): Pair<Int, Int>? {
        layoutIfNeeded()
        val size = bounds.useContents { CGSizeMake(size.width, size.height) }
        if (size.useContents { width < 1 || height < 1 }) return null
        UIGraphicsBeginImageContextWithOptions(size, false, 1.0)
        try {
            if (!drawViewHierarchyInRect(bounds, afterScreenUpdates = false)) return null
            val image = UIGraphicsGetImageFromCurrentImageContext()?.CGImage ?: return null
            val width = CGImageGetWidth(image).toInt()
            val height = CGImageGetHeight(image).toInt()
            val space = assertNotNull(CGColorSpaceCreateWithName(kCGColorSpaceSRGB))
            try {
                val bitmap = assertNotNull(CGBitmapContextCreate(null, width.convert(), height.convert(), 8u,
                    (width * 4).convert(), space, CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value or kCGBitmapByteOrder32Big))
                try {
                    CGContextDrawImage(bitmap, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()), image)
                    val pixels = assertNotNull(CGBitmapContextGetData(bitmap)).reinterpret<UByteVar>()
                    var magenta = 0
                    var green = 0
                    for (index in 0 until width * height * 4 step 4) {
                        val red = pixels[index].toInt()
                        val g = pixels[index + 1].toInt()
                        val blue = pixels[index + 2].toInt()
                        if (red > g + 65 && blue > g + 45) magenta++
                        if (g > red + 55 && g > blue + 45) green++
                    }
                    return magenta to green
                } finally { CGContextRelease(bitmap) }
            } finally { CGColorSpaceRelease(space) }
        } finally { UIGraphicsEndImageContext() }
    }
}
