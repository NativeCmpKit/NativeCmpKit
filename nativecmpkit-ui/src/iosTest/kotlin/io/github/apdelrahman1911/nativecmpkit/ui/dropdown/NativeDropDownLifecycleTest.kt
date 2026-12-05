@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class,
    io.github.apdelrahman1911.nativecmpkit.ui.ExperimentalNativeCmpKitUiApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.ui.dropdown

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import io.github.apdelrahman1911.nativecmpkit.ui.internal.runApplicationUiTest
import io.github.apdelrahman1911.nativecmpkit.ui.internal.onApplicationMain
import io.github.apdelrahman1911.nativecmpkit.ui.internal.nativeXcuiInput
import io.github.apdelrahman1911.nativecmpkit.ui.internal.requireOwnedApplicationWindow
import androidx.compose.ui.uikit.LocalUIViewController
import androidx.compose.ui.unit.dp
import io.github.apdelrahman1911.nativecmpkit.ui.internal.waitForNative
import io.github.apdelrahman1911.nativecmpkit.ui.internal.sameNativeObject
import kotlinx.cinterop.useContents
import platform.UIKit.*
import kotlin.test.*

class NativeDropDownLifecycleTest {
    private fun UIView.menuButtons(): List<DropDownMenuButton> = if (this is DropDownMenuButton) listOf(this)
        else subviews.filterIsInstance<UIView>().flatMap { it.menuButtons() }

    @Test fun nativeItemCallbackCanSetExpandedFalseWithoutDuplicateDismissal() = runApplicationUiTest {
        val window = runOnIdle { requireOwnedApplicationWindow() }
        var expanded by mutableStateOf(true)
        var selected = 0
        var dismissals = 0
        setContent {
            Box(Modifier.offset(32.dp, 90.dp).size(160.dp, 44.dp)) {
                AdaptiveDropDown(expanded, { dismissals++; expanded = false },
                    iosItems = listOf(AdaptiveDropDownItem("Select owned item", onClick = {
                        selected++
                        expanded = false
                    }))) {}
            }
        }
        val root = runOnIdle { checkNotNull(window.rootViewController).view }
        waitForNative { root.menuButtons().singleOrNull()?.isMenuPresented == true }
        val button = runOnIdle { root.menuButtons().single() }
        val scene = runOnIdle { assertNotNull(window.windowScene) }
        fun UIView.labels(): List<UILabel> = when {
            hidden || alpha <= 0.0 -> emptyList()
            this is UILabel && text == "Select owned item" -> listOf(this)
            else -> subviews.filterIsInstance<UIView>().flatMap { it.labels() }
        }
        fun target() = scene.windows.filterIsInstance<UIWindow>().filter { !it.hidden }
            .flatMap { it.labels() }.singleOrNull()
        waitForNative { target() != null }
        val point = runOnIdle {
            val label = assertNotNull(target())
            val sourceWindow = assertNotNull(label.window)
            val rect = sourceWindow.convertRect(label.convertRect(label.bounds, toView = sourceWindow), toWindow = window)
            val (width, height) = window.bounds.useContents { size.width to size.height }
            rect.useContents {
                mapOf("x" to (origin.x + size.width / 2) / width, "y" to (origin.y + size.height / 2) / height)
            }.also { assertTrue(it.values.all { coordinate -> coordinate in 0.01..0.99 }) }
        }
        nativeXcuiInput("tap", mapOf("case" to "nativeItemCallbackCanSetExpandedFalseWithoutDuplicateDismissal") + point)
        waitForNative { selected == 1 && !expanded && !button.isMenuPresented }
        runOnIdle {
            assertEquals(1, selected)
            // Programmatic closure from the item callback must not notify onDismissRequest.
            assertEquals(0, dismissals)
            expanded = true
        }
        waitForNative { button.isMenuPresented }
        runOnIdle { expanded = false }
        waitForNative { !button.isMenuPresented }
        runOnIdle { assertEquals(1, selected); assertEquals(0, dismissals) }
    }

    @Test fun expandedStateControlsActualMenuAndDismissalIsNotReportedAtOpen() = runApplicationUiTest {
        var expanded by mutableStateOf(false)
        var dismissals = 0
        var anchorOffset by mutableStateOf(0.dp)
        lateinit var parent: UIViewController
        val items = listOf(AdaptiveDropDownItem("One", onClick = {}))
        setContent {
            parent = LocalUIViewController.current
            Box(Modifier.size(260.dp, 140.dp)) {
                Box(Modifier.offset(x = 16.dp, y = anchorOffset).size(200.dp, 44.dp)) {
                    AdaptiveDropDown(expanded = expanded, onDismissRequest = { dismissals++; expanded = false },
                        iosItems = items) { Text("Fallback") }
                }
            }
        }
        waitForIdle()
        // Composition idle can precede the renderer's UIKit interop transaction.
        // Require the actual unique attached view,
        // not an elapsed delay or an empty-tree assumption.
        waitForNative {
            val button = parent.view.menuButtons().singleOrNull()
            button != null && sameNativeObject(button.window, parent.view.window)
        }
        val button = runOnIdle {
            assertTrue(supportsProgrammaticNativeMenu(UIDevice.currentDevice.systemVersion))
            parent.view.menuButtons().single().also { expanded = true }
        }
        var primary: Throwable? = null
        try {
            waitForNative { button.isMenuPresented }
            assertEquals(0, dismissals)
            runOnIdle { expanded = false }
            waitForNative { !button.isMenuPresented }
            assertEquals(0, dismissals)
            val firstY = runOnIdle {
                button.convertRect(button.bounds, toView = parent.view).useContents { origin.y }.also {
                    anchorOffset = 60.dp
                }
            }
            waitForNative {
                val y = button.convertRect(button.bounds, toView = parent.view).useContents { origin.y }
                y > firstY + 40.0
            }
            runOnIdle {
                assertTrue(sameNativeObject(button, parent.view.menuButtons().single()))
                expanded = true
            }
            waitForNative { button.isMenuPresented }
            assertEquals(0, dismissals)
            // Calls the public UIKit dismissal API, exercising its real willEnd callback.
            runOnIdle { button.contextMenuInteraction?.dismissMenu() }
            waitForNative { dismissals == 1 && !button.isMenuPresented }
        } catch (failure: Throwable) {
            primary = failure
            throw failure
        } finally {
            try {
                // Let UIKit finish dismissing before composition removes its anchor.
                // Disposal clears isMenuPresented, so it cannot witness dismissal.
                onApplicationMain { expanded = false }
                waitForIdle()
                waitForNative { !button.isMenuPresented }
                setContent {}
                waitForIdle()
                waitForNative { button.window == null }
            } catch (failure: Throwable) {
                val original = primary
                if (original == null) throw failure
                if (original !== failure) original.addSuppressed(failure)
            }
        }
    }
}
