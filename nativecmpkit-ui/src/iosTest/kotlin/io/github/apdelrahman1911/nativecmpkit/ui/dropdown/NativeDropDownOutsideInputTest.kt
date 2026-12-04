// SPDX-License-Identifier: Apache-2.0
@file:OptIn(
    io.github.apdelrahman1911.nativecmpkit.ui.ExperimentalNativeCmpKitUiApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package io.github.apdelrahman1911.nativecmpkit.ui.dropdown

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.apdelrahman1911.nativecmpkit.ui.internal.nativeXcuiInput
import io.github.apdelrahman1911.nativecmpkit.ui.internal.requireOwnedApplicationWindow
import io.github.apdelrahman1911.nativecmpkit.ui.internal.runApplicationUiTest
import io.github.apdelrahman1911.nativecmpkit.ui.internal.sameNativeObject
import io.github.apdelrahman1911.nativecmpkit.ui.internal.waitForNative
import androidx.compose.ui.window.ComposeUIViewController
import androidx.compose.ui.viewinterop.UIKitViewController
import kotlinx.cinterop.useContents
import platform.UIKit.UIDevice
import platform.UIKit.UILabel
import platform.UIKit.UIView
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Requires the independent XCTest coordinate-input runner and an owned UIKit application. */
class NativeDropDownOutsideInputTest {
    @Test
    fun outsideTapCanReopenImmediatelyWithoutADuplicateDismissal() = runApplicationUiTest {
        val root = runOnIdle {
            assertTrue(supportsProgrammaticNativeMenu(UIDevice.currentDevice.systemVersion))
            checkNotNull(requireOwnedApplicationWindow().rootViewController).view
        }
        var expanded by mutableStateOf(true)
        var generation by mutableIntStateOf(1)
        val callbacks = mutableListOf<String>()
        setContent {
            Box(Modifier.fillMaxSize().padding(top = 90.dp, start = 32.dp)) {
                val current = generation
                Box(Modifier.size(100.dp, 44.dp)) {
                    AdaptiveDropDown(
                        expanded = expanded,
                        onDismissRequest = {
                            callbacks += "dismiss:$current"
                            if (current == 1) generation++ else expanded = false
                        },
                        iosItems = listOf(AdaptiveDropDownItem("Action $current", onClick = {
                            callbacks += "selected:$current"
                        })),
                    ) {}
                }
            }
        }
        waitForNative { root.dropDownButton()?.isMenuPresented == true }
        val button = runOnIdle { assertNotNull(root.dropDownButton()) }
        fun outsideTap() {
            nativeXcuiInput("tap", mapOf("case" to "outsideTapCanReopenImmediatelyWithoutADuplicateDismissal",
                "x" to 0.90, "y" to 0.85))
        }
        outsideTap()
        waitForNative { button.isMenuPresented && callbacks.isNotEmpty() }
        runOnIdle { assertEquals(listOf("dismiss:1"), callbacks) }
        outsideTap()
        waitForNative { !button.isMenuPresented }
        runOnIdle { assertEquals(listOf("dismiss:1", "dismiss:2"), callbacks) }
    }

    @Test
    fun selectingAfterOutsideDismissalAndRapidReopenDeliversCallbacksInOrder() = runApplicationUiTest {
        val window = runOnIdle {
            assertTrue(supportsProgrammaticNativeMenu(UIDevice.currentDevice.systemVersion))
            requireOwnedApplicationWindow()
        }
        var generation by mutableIntStateOf(1)
        var expanded by mutableStateOf(true)
        val callbacks = mutableListOf<String>()
        var nested: UIViewController? = null
        setContent {
            UIKitViewController(
                factory = {
                    ComposeUIViewController {
                        Box(Modifier.fillMaxSize().padding(top = 90.dp, start = 32.dp)) {
                            val current = generation
                            Box(Modifier.size(128.dp, 44.dp)) {
                                AdaptiveDropDown(
                                    expanded = expanded,
                                    onDismissRequest = {
                                        callbacks += "dismiss:$current"
                                        if (current == 1) generation++ else expanded = false
                                    },
                                    iosItems = listOf(AdaptiveDropDownItem("Fixture item $current", onClick = {
                                        callbacks += "selected:$current"
                                    })),
                                ) {}
                            }
                        }
                    }.also { nested = it }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        val case = "selectingAfterOutsideDismissalAndRapidReopenDeliversCallbacksInOrder"
        waitForNative { nested?.view?.dropDownButton()?.isMenuPresented == true }
        val button = runOnIdle {
            val child = assertNotNull(nested)
            assertNotNull(child.parentViewController)
            assertNotNull(child.view.dropDownButton()).also {
                assertTrue(sameNativeObject(it.window, window))
            }
        }
        nativeXcuiInput("tap", mapOf("case" to case, "x" to 0.92, "y" to 0.87))
        waitForNative { callbacks == listOf("dismiss:1") && button.isMenuPresented }

        // Resolve the UIKit label's live position, rather than guessing where the
        // OS placed the second menu. Only the independent XCTest runner taps it.
        val scene = runOnIdle { assertNotNull(window.windowScene) }
        fun target() = scene.windows.filterIsInstance<UIWindow>()
            .filter { !it.hidden }.flatMap { it.visibleLabels("Fixture item 2") }.singleOrNull()
        waitForNative { target() != null }
        val point = runOnIdle {
            val label = assertNotNull(target())
            val sourceWindow = assertNotNull(label.window)
            val localRect = label.convertRect(label.bounds, toView = sourceWindow)
            val rect = sourceWindow.convertRect(localRect, toWindow = window)
            val (width, height) = window.bounds.useContents { size.width to size.height }
            rect.useContents {
                mapOf("x" to (origin.x + size.width / 2) / width, "y" to (origin.y + size.height / 2) / height)
            }.also { coordinates -> assertTrue(coordinates.values.all { it in 0.01..0.99 }) }
        }
        nativeXcuiInput("tap", mapOf("case" to case) + point)
        waitForNative { !button.isMenuPresented && callbacks.size >= 3 }
        runOnIdle {
            assertEquals(listOf("dismiss:1", "selected:2", "dismiss:2"), callbacks)
        }
    }

    private fun UIView.visibleLabels(text: String): List<UILabel> {
        if (hidden || alpha <= 0.0) return emptyList()
        if (this is UILabel && this.text == text && bounds.useContents { size.width > 0 && size.height > 0 }) {
            return listOf(this)
        }
        return subviews.filterIsInstance<UIView>().flatMap { it.visibleLabels(text) }
    }

    private fun UIView.dropDownButton(): DropDownMenuButton? =
        if (this is DropDownMenuButton) this else subviews.filterIsInstance<UIView>().firstNotNullOfOrNull { it.dropDownButton() }
}
