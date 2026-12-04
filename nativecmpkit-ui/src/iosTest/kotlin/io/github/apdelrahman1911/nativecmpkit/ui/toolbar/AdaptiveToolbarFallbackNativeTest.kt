// NativeCmpKit (2026-11-04): real OS-selected public Material fallback, no native-slot absence proxy.
@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class,
    io.github.apdelrahman1911.nativecmpkit.ui.ExperimentalNativeCmpKitUiApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class)

package io.github.apdelrahman1911.nativecmpkit.ui.toolbar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.UIKitView
import io.github.apdelrahman1911.nativecmpkit.ui.navigation.AdaptiveNavigationBar
import io.github.apdelrahman1911.nativecmpkit.ui.navigation.AdaptiveScaffold
import io.github.apdelrahman1911.nativecmpkit.ui.navigation.UIKitUITabBarItem
import kotlinx.cinterop.useContents
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import io.github.apdelrahman1911.nativecmpkit.ui.controls.AdaptiveControlBranch
import io.github.apdelrahman1911.nativecmpkit.ui.controls.requireAdaptiveControlHost
import io.github.apdelrahman1911.nativecmpkit.ui.controls.runAdaptiveControlUiTest
import io.github.apdelrahman1911.nativecmpkit.ui.internal.requireOwnedApplicationWindow
import io.github.apdelrahman1911.nativecmpkit.ui.internal.runApplicationUiTest
import io.github.apdelrahman1911.nativecmpkit.ui.internal.sameNativeObject
import io.github.apdelrahman1911.nativecmpkit.ui.internal.waitForNative
import io.github.apdelrahman1911.nativecmpkit.ui.navigation.UIKitUIBarButtonItem
import platform.UIKit.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AdaptiveToolbarFallbackNativeTest {
    @Test fun pre26EmptyAndPopulatedItemsRenderMaterialSlotsAndCallerPlacement() =
        fallback(AdaptiveControlBranch.Pre26, includePopulatedItems = true)

    @Test fun ios26EmptyItemsRenderMaterialSlotsAndCallerPlacement() =
        fallback(AdaptiveControlBranch.IOS26Plus, includePopulatedItems = false)

    @Test fun ios26PopulatedItemsReplaceFallbackAndRemovingItemsRestoresIt() {
        requireAdaptiveControlHost(AdaptiveControlBranch.IOS26Plus)
        runApplicationUiTest {
            val items = mutableStateOf(emptyList<UIKitUIBarButtonItem>())
            val expanded = mutableStateOf(true)
            var mainCompositions = 0
            var leadingCompositions = 0
            var trailingCompositions = 0
            val root = runOnIdle { requireNotNull(requireOwnedApplicationWindow().rootViewController).view }
            setContent {
                MaterialTheme {
                    // Reading the input in each slot makes unintended native-branch compositions observable.
                    AdaptiveToolbar(
                        expanded = expanded.value,
                        iosItems = items.value,
                        leadingContent = {
                            Text("Leading ${items.value.size}")
                            SideEffect { leadingCompositions++ }
                        },
                        trailingContent = {
                            Text("Trailing ${items.value.size}")
                            SideEffect { trailingCompositions++ }
                        },
                        content = {
                            Text("Main ${items.value.size}")
                            SideEffect { mainCompositions++ }
                        },
                    )
                }
            }
            waitForNative {
                mainCompositions > 0 && leadingCompositions > 0 && trailingCompositions > 0
            }
            val fallbackCounts = runOnIdle {
                assertTrue(root.nativeToolbars().isEmpty())
                listOf(mainCompositions, leadingCompositions, trailingCompositions).also {
                    items.value = listOf(UIKitUIBarButtonItem.title("Native action"))
                }
            }
            waitForNative {
                val toolbar = root.nativeToolbars().singleOrNull()
                (toolbar?.items?.singleOrNull() as? UIBarButtonItem)?.title == "Native action"
            }
            val nativeToolbar = runOnIdle {
                assertEquals(fallbackCounts, listOf(mainCompositions, leadingCompositions, trailingCompositions))
                expanded.value = false
                root.nativeToolbars().single()
            }
            waitForIdle()
            runOnIdle {
                assertTrue(sameNativeObject(nativeToolbar, root.nativeToolbars().single()))
                assertEquals(fallbackCounts, listOf(mainCompositions, leadingCompositions, trailingCompositions))
                expanded.value = true
                items.value = emptyList()
            }
            waitForNative {
                root.nativeToolbars().isEmpty() && mainCompositions > fallbackCounts[0] &&
                    leadingCompositions > fallbackCounts[1] && trailingCompositions > fallbackCounts[2]
            }
            runOnIdle { assertEquals(null, nativeToolbar.window) }
        }
    }

    @Test
    fun nativeToolbarAndTabBarFollowKeyboardAndWindowGeometry() {
        requireAdaptiveControlHost(AdaptiveControlBranch.IOS26Plus)
        runApplicationUiTest {
            val window = runOnIdle { requireOwnedApplicationWindow() }
            val controller = runOnIdle { checkNotNull(window.rootViewController) }
            val root = controller.view
            val scene = runOnIdle { checkNotNull(window.windowScene) }
            val initialOrientation = runOnIdle { scene.interfaceOrientation }
            assertEquals(UIInterfaceOrientationPortrait, initialOrientation)
            var field: UITextField? = null
            var imeBottom = 0
            val zeroInsets = WindowInsets(0, 0, 0, 0)

            setContent {
                val keyboardInset = WindowInsets.ime.getBottom(LocalDensity.current)
                SideEffect { imeBottom = keyboardInset }
                MaterialTheme {
                    AdaptiveScaffold(
                        modifier = Modifier.safeDrawingPadding(),
                        contentWindowInsets = zeroInsets,
                        bottomBar = {
                            Column {
                                AdaptiveToolbar(
                                    expanded = true,
                                    iosItems = listOf(UIKitUIBarButtonItem.title("Native action")),
                                    content = {},
                                )
                                AdaptiveNavigationBar(windowInsets = zeroInsets,
                                    iosItems = listOf(UIKitUITabBarItem("Home")), content = {})
                            }
                        },
                    ) { inner ->
                        Column(Modifier.padding(inner)) {
                            UIKitView(
                                factory = { UITextField().also { field = it } },
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            )
                        }
                    }
                }
            }

            waitForNative { root.nativeToolbars().size == 1 && root.tabBar() != null && field?.window != null }
            val toolbar = runOnIdle { root.nativeToolbars().single() }
            val tabBar = runOnIdle { assertNotNull(root.tabBar()) }
            val input = runOnIdle { assertNotNull(field) }
            fun UIView.top() = convertRect(bounds, toView = root).useContents { origin.y }
            fun UIView.bottom() = convertRect(bounds, toView = root).useContents { origin.y + size.height }
            fun width() = tabBar.bounds.useContents { size.width }
            fun assertAttached() {
                assertTrue(sameNativeObject(toolbar, root.nativeToolbars().single()))
                assertTrue(sameNativeObject(tabBar, root.tabBar()))
                assertTrue(sameNativeObject(toolbar.window, window))
                assertTrue(sameNativeObject(tabBar.window, window))
                assertEquals(toolbar.bottom(), tabBar.top(), 2.0)
            }
            fun requestOrientation(target: Long, mask: ULong) {
                var refusal: String? = null
                runOnIdle {
                    scene.requestGeometryUpdateWithPreferences(
                        UIWindowSceneGeometryPreferencesIOS(interfaceOrientations = mask),
                        errorHandler = { refusal = it?.localizedDescription ?: "Unknown UIKit geometry failure" },
                    )
                }
                waitForNative { scene.interfaceOrientation == target || refusal != null }
                runOnIdle { assertNull(refusal) }
            }
            val initialBottom = runOnIdle { tabBar.bottom() }
            val initialWidth = runOnIdle { width() }
            val initialExtraInsets = runOnIdle { controller.additionalSafeAreaInsets }
            try {
                runOnIdle { assertTrue(input.becomeFirstResponder()) }
                waitForNative { input.isFirstResponder() && imeBottom > 0 && tabBar.bottom() < initialBottom - 80.0 }
                runOnIdle {
                    assertAttached()
                    input.resignFirstResponder()
                }
                waitForNative { !input.isFirstResponder() && imeBottom == 0 && kotlin.math.abs(tabBar.bottom() - initialBottom) < 2.0 }
                runOnIdle {
                    assertAttached()
                    controller.additionalSafeAreaInsets = UIEdgeInsetsMake(0.0, 0.0, 20.0, 0.0)
                }
                waitForNative { kotlin.math.abs(tabBar.bottom() - (initialBottom - 20.0)) < 2.0 }
                requestOrientation(UIInterfaceOrientationLandscapeLeft, UIInterfaceOrientationMaskLandscapeLeft)
                waitForNative { width() > initialWidth + 30.0 }
                runOnIdle {
                    assertAttached()
                    val safeBottom = root.safeAreaInsets.useContents { bottom }
                    assertEquals(root.bounds.useContents { size.height } - safeBottom, tabBar.bottom(), 2.0)
                }
            } finally {
                runOnIdle {
                    input.resignFirstResponder()
                    controller.additionalSafeAreaInsets = initialExtraInsets
                }
                if (runOnIdle { scene.interfaceOrientation != initialOrientation }) {
                    requestOrientation(initialOrientation, UIInterfaceOrientationMaskPortrait)
                }
            }
            waitForNative { kotlin.math.abs(width() - initialWidth) < 2.0 }
            runOnIdle { assertAttached() }
        }
    }

    private fun UIView.tabBar(): UITabBar? =
        if (this is UITabBar) this else subviews.filterIsInstance<UIView>().firstNotNullOfOrNull { it.tabBar() }

    private fun UIView.nativeToolbars(): List<UIToolbar> =
        if (this is UIToolbar) listOf(this) else subviews.filterIsInstance<UIView>().flatMap { it.nativeToolbars() }

    private fun fallback(branch: AdaptiveControlBranch, includePopulatedItems: Boolean) {
        requireAdaptiveControlHost(branch)
        fun trace(phase: String) {
            if (branch == AdaptiveControlBranch.Pre26) println("NATIVECMPKIT_ADAPTIVE_TOOLBAR_PHASE $phase")
        }
        trace("compose-enter")
        runAdaptiveControlUiTest {
            val useUnmergedSlots = branch == AdaptiveControlBranch.Pre26
            val expanded = mutableStateOf(true)
            val revision = mutableStateOf(0)
            val items = mutableStateOf(emptyList<UIKitUIBarButtonItem>())
            var mainCompositions = 0; var leadingCompositions = 0; var trailingCompositions = 0
            trace("set-content-enter")
            setContent {
                MaterialTheme {
                    Column {
                        AdaptiveToolbar(expanded.value,
                            modifier = Modifier.testTag("toolbar")
                                .padding(start = 11.dp, top = 5.dp, end = 17.dp, bottom = 7.dp).width(240.dp),
                            iosItems = items.value,
                            leadingContent = { Text("Leading ${revision.value}", Modifier.testTag("leading"))
                                SideEffect { leadingCompositions++ } },
                            trailingContent = { Text("Trailing ${revision.value}", Modifier.testTag("trailing"))
                                SideEffect { trailingCompositions++ } },
                            content = { Text("Main ${revision.value}", Modifier.testTag("main"))
                                SideEffect { mainCompositions++ } })
                        // A separately allocated caller bottom row, not a root-level native overlay.
                        Box(Modifier.width(240.dp).height(32.dp).testTag("callerBottom"))
                    }
                }
            }
            trace("set-content-returned")
            for (populated in if (includePopulatedItems) listOf(false, true) else listOf(false)) {
                runOnIdle {
                    items.value = if (populated) listOf(UIKitUIBarButtonItem.title("Native fixture item")) else emptyList()
                    expanded.value = true
                    revision.value++
                }
                waitForIdle()
                if (!populated) trace("first-idle")
                onNodeWithTag("toolbar").assertWidthIsEqualTo(268.dp)
                if (!populated) trace("first-width-verified")
                onNodeWithTag("main", useUnmergedTree = useUnmergedSlots).assertIsDisplayed().assertTextEquals("Main ${revision.value}")
                onNodeWithTag("leading", useUnmergedTree = useUnmergedSlots).assertIsDisplayed().assertTextEquals("Leading ${revision.value}")
                onNodeWithTag("trailing", useUnmergedTree = useUnmergedSlots).assertIsDisplayed().assertTextEquals("Trailing ${revision.value}")
                assertTrue(mainCompositions > 0 && leadingCompositions > 0 && trailingCompositions > 0,
                    "The real public fallback must compose all three supplied slots")
                val toolbarBounds = onNodeWithTag("toolbar").fetchSemanticsNode().boundsInRoot
                val bottomBounds = onNodeWithTag("callerBottom").fetchSemanticsNode().boundsInRoot
                assertTrue(toolbarBounds.bottom <= bottomBounds.top,
                    "Public modifier/insets must allocate space, not overlap the separately owned bottom row")
                val beforeCollapsed = mainCompositions
                runOnIdle { expanded.value = false; revision.value++ }
                waitForIdle()
                onNodeWithTag("main", useUnmergedTree = useUnmergedSlots).assertIsDisplayed().assertTextEquals("Main ${revision.value}")
                assertTrue(mainCompositions > beforeCollapsed, "Collapsed fallback must keep current main content")
                runOnIdle { expanded.value = true; revision.value++ }
                waitForIdle()
                onNodeWithTag("leading", useUnmergedTree = useUnmergedSlots).assertIsDisplayed().assertTextEquals("Leading ${revision.value}")
                onNodeWithTag("trailing", useUnmergedTree = useUnmergedSlots).assertIsDisplayed().assertTextEquals("Trailing ${revision.value}")
                println("NATIVECMPKIT_ADAPTIVE_TOOLBAR_FALLBACK branch=${branch.label} populated=$populated " +
                    "mainCompositions=$mainCompositions leadingCompositions=$leadingCompositions " +
                    "trailingCompositions=$trailingCompositions callerPlacementVerified=true")
            }
        }
    }
}
