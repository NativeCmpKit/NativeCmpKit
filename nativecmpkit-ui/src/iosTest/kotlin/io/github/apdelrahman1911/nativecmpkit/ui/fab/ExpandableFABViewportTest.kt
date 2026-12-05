// SPDX-License-Identifier: Apache-2.0
@file:OptIn(
    io.github.apdelrahman1911.nativecmpkit.ui.ExperimentalNativeCmpKitUiApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class,
)

package io.github.apdelrahman1911.nativecmpkit.ui.fab

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import io.github.apdelrahman1911.nativecmpkit.ui.internal.requireOwnedApplicationWindow
import io.github.apdelrahman1911.nativecmpkit.ui.internal.runApplicationUiTest
import io.github.apdelrahman1911.nativecmpkit.ui.internal.waitForNative
import io.github.apdelrahman1911.nativecmpkit.ui.navigation.AdaptiveNavigationBar
import io.github.apdelrahman1911.nativecmpkit.ui.navigation.AdaptiveScaffold
import io.github.apdelrahman1911.nativecmpkit.ui.navigation.UIKitUITabBarItem
import io.github.apdelrahman1911.nativecmpkit.ui.utils.isIOS26OrAbove
import kotlinx.cinterop.useContents
import platform.UIKit.UIButton
import platform.UIKit.UIScrollView
import platform.UIKit.UITabBar
import platform.UIKit.UIView
import platform.UIKit.accessibilityLabel
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ExpandableFABViewportTest {
    @Test
    fun longNativeMenuFitsBetweenSafeAreaAndTheAttachedTabBar() = runApplicationUiTest {
        val window = runOnIdle {
            requireOwnedApplicationWindow()
        }
        val icon = ImageVector.Builder("Placeholder", 24.dp, 24.dp, 24f, 24f).build()
        val options = List(32) { UIKitExpandableFABItem("Option ${it + 1}") }
        var expanded by mutableStateOf(false)
        setContent {
            MaterialTheme {
                AdaptiveScaffold(
                    modifier = Modifier.fillMaxSize().safeDrawingPadding(),
                    bottomBar = {
                        AdaptiveNavigationBar(
                            iosItems = listOf(UIKitUITabBarItem("Inbox")),
                            content = {},
                        )
                    },
                    floatingActionButton = {
                        if (isIOS26OrAbove()) {
                            AdaptiveExpandableFAB(expanded, { expanded = it }, icon,
                                iosMainImage = UIKitExpandableFABItem(title = "Menu"), iosItems = options)
                        } else {
                            // The public pre26 control uses Material. Exercise the SAME
                            // native host/manager explicitly with its filled-button fallback;
                            // this is manager viewport coverage, not pre26 glass availability.
                            LiquidGlassExpandableFAB(expanded, { expanded = it },
                                UIKitExpandableFABItem(title = "Menu"), options, {}, Modifier)
                        }
                    },
                ) { padding -> Box(Modifier.padding(padding)) }
            }
        }
        waitForNative {
            window.findView<UITabBar>() != null &&
                window.findView<UIButton> { it.accessibilityLabel == "Menu" } != null
        }
        runOnIdle { expanded = true }
        waitForNative {
            val menu = window.findView<UIButton> { it.accessibilityLabel == "Menu" }?.superview
            val scroll = menu?.subviews?.filterIsInstance<UIScrollView>()?.singleOrNull()
            val tabs = window.findView<UITabBar>()
            if (menu == null || scroll == null || tabs == null) false else {
                val top = menu.convertRect(menu.bounds, toView = window).useContents { origin.y }
                val bottom = menu.convertRect(menu.bounds, toView = window).useContents { origin.y + size.height }
                val tabTop = tabs.convertRect(tabs.bounds, toView = window).useContents { origin.y }
                top >= window.safeAreaInsets.useContents { this.top } - 1.0 && bottom <= tabTop
            }
        }
        runOnIdle {
            val menu = checkNotNull(window.findView<UIButton> { it.accessibilityLabel == "Menu" }?.superview)
            val scroll = assertNotNull(menu.subviews.filterIsInstance<UIScrollView>().singleOrNull())
            assertTrue(scroll.contentSize.useContents { height } > scroll.bounds.useContents { size.height })
            assertTrue(scroll.subviews.filterIsInstance<UIButton>().size == options.size)
        }
    }

    private inline fun <reified T : UIView> UIView.findView(noinline matches: (T) -> Boolean = { true }): T? =
        findDescendant { (it as? T)?.takeIf(matches) }

    private fun <T : UIView> UIView.findDescendant(match: (UIView) -> T?): T? =
        match(this) ?: subviews.filterIsInstance<UIView>().firstNotNullOfOrNull { it.findDescendant(match) }
}
