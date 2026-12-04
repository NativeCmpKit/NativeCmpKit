// SPDX-License-Identifier: Apache-2.0
@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
    io.github.apdelrahman1911.nativecmpkit.ui.ExperimentalNativeCmpKitUiApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class,
)

package io.github.apdelrahman1911.nativecmpkit.ui.navigation

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitView
import io.github.apdelrahman1911.nativecmpkit.ui.internal.requireOwnedApplicationWindow
import io.github.apdelrahman1911.nativecmpkit.ui.internal.runApplicationUiTest
import io.github.apdelrahman1911.nativecmpkit.ui.internal.sameNativeObject
import io.github.apdelrahman1911.nativecmpkit.ui.internal.waitForNative
import io.github.apdelrahman1911.nativecmpkit.ui.utils.isIOS26OrAbove
import kotlinx.cinterop.useContents
import platform.UIKit.UINavigationBar
import platform.UIKit.UITextField
import platform.UIKit.UIView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class NativeBarScrollAndKeyboardTest {
    @Test
    fun nestedScaffoldKeepsItsBarAttachedWhenContentScrollsAndKeyboardOpens() = runApplicationUiTest {
        var attachedField: UITextField? = null
        lateinit var scroll: ScrollState
        var imeBottom = 0
        val insets = WindowInsets(0, 0, 0, 0)
        val root = runOnIdle { checkNotNull(requireOwnedApplicationWindow().rootViewController).view }
        setContent {
            MaterialTheme {
                val scrollState = rememberScrollState()
                val behavior = TopAppBarDefaults.pinnedScrollBehavior(scrollableState = scrollState)
                AdaptiveScaffold(contentWindowInsets = insets) { outer ->
                    AdaptiveScaffold(
                        modifier = Modifier.padding(outer).nestedScroll(behavior.nestedScrollConnection),
                        contentWindowInsets = insets,
                        topBar = {
                            AdaptiveTopBar(iosTitle = "Inbox", windowInsets = insets, scrollBehavior = behavior)
                        },
                    ) { inner ->
                        val keyboardInset = WindowInsets.ime.getBottom(LocalDensity.current)
                        SideEffect {
                            scroll = scrollState
                            imeBottom = keyboardInset
                        }
                        Column(Modifier.padding(inner).verticalScroll(scrollState)) {
                            UIKitView(
                                factory = { UITextField().also { attachedField = it } },
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            )
                            Box(Modifier.height(1600.dp))
                        }
                    }
                }
            }
        }
        waitForNative { root.navigationBar()?.topItem?.title == "Inbox" && attachedField?.window != null }
        val field = runOnIdle { assertNotNull(attachedField) }
        val bar = runOnIdle {
            assertTrue(sameNativeObject(field.window, root.window))
            assertNotNull(root.navigationBar())
        }
        val top = runOnIdle { bar.convertRect(bar.bounds, toView = root).useContents { origin.y } }
        fun appearanceMatchesScroll(scrolled: Boolean) =
            isIOS26OrAbove() || (bar.standardAppearance.backgroundEffect != null) == scrolled
        waitForNative { appearanceMatchesScroll(scrolled = false) }
        try {
            runOnIdle { scroll.dispatchRawDelta(160f) }
            waitForNative { scroll.value > 0 && appearanceMatchesScroll(scrolled = true) && sameNativeObject(bar.window, root.window) }
            runOnIdle {
                assertTrue(sameNativeObject(bar, root.navigationBar()))
                assertEquals(top, bar.convertRect(bar.bounds, toView = root).useContents { origin.y }, 1.0)
                scroll.dispatchRawDelta(-scroll.value.toFloat())
            }
            waitForNative { scroll.value == 0 && appearanceMatchesScroll(scrolled = false) }
            runOnIdle { assertTrue(field.becomeFirstResponder()) }
            waitForNative { field.isFirstResponder() && imeBottom > 0 }
            runOnIdle {
                assertTrue(sameNativeObject(bar, root.navigationBar()))
                assertEquals(top, bar.convertRect(bar.bounds, toView = root).useContents { origin.y }, 1.0)
            }
        } finally {
            runOnIdle { field.resignFirstResponder() }
        }
    }

    private fun UIView.navigationBar(): UINavigationBar? =
        if (this is UINavigationBar) this else subviews.filterIsInstance<UIView>().firstNotNullOfOrNull { it.navigationBar() }
}
