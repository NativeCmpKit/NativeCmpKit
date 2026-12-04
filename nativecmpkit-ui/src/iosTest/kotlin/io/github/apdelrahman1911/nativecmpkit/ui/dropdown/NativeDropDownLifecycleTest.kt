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
