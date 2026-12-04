// NativeCmpKit (2026-11-04): real OS-selected public Material fallback, no native-slot absence proxy.
@file:OptIn(io.github.apdelrahman1911.nativecmpkit.ui.ExperimentalNativeCmpKitUiApi::class,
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.apdelrahman1911.nativecmpkit.ui.controls.AdaptiveControlBranch
import io.github.apdelrahman1911.nativecmpkit.ui.controls.requireAdaptiveControlHost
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
            println("NATIVECMPKIT_ADAPTIVE_TOOLBAR_PHASE $phase")
        }
        trace("compose-enter")
        // Exercise the public fallback in the owned window with UIKit's frame clock.
        runApplicationUiTest {
            val expanded = mutableStateOf(true)
            val revision = mutableStateOf(0)
            val items = mutableStateOf(emptyList<UIKitUIBarButtonItem>())
            val main = FallbackSlot("Main")
            val leading = FallbackSlot("Leading")
            val trailing = FallbackSlot("Trailing")
            var toolbarBounds = Rect.Zero
            var bottomBounds = Rect.Zero
            lateinit var density: Density
            val root = runOnIdle { checkNotNull(requireOwnedApplicationWindow().rootViewController).view }
            trace("set-content-enter")
            setContent {
                density = LocalDensity.current
                MaterialTheme {
                    Column {
                        AdaptiveToolbar(
                            expanded = expanded.value,
                            modifier = Modifier.onGloballyPositioned { toolbarBounds = it.boundsInRoot() }
                                .padding(start = 11.dp, top = 5.dp, end = 17.dp, bottom = 7.dp)
                                .width(240.dp),
                            iosItems = items.value,
                            leadingContent = { leading.Content(revision.value) },
                            trailingContent = { trailing.Content(revision.value) },
                            content = { main.Content(revision.value) },
                        )
                        Box(Modifier.width(240.dp).height(32.dp)
                            .onGloballyPositioned { bottomBounds = it.boundsInRoot() })
                    }
                }
            }
            trace("set-content-returned")
            for (populated in if (includePopulatedItems) listOf(false, true) else listOf(false)) {
                val expandedRevision = runOnIdle {
                    items.value = if (populated) listOf(UIKitUIBarButtonItem.title("Native fixture item")) else emptyList()
                    expanded.value = true
                    ++revision.value
                }
                waitForIdle()
                if (!populated) trace("first-idle")
                runOnIdle {
                    assertEquals(with(density) { 268.dp.roundToPx().toFloat() }, toolbarBounds.width, 1f)
                    if (!populated) trace("first-width-verified")
                    assertTrue(root.nativeToolbars().isEmpty())
                    for (slot in listOf(main, leading, trailing)) {
                        slot.assertDisplayed(expandedRevision, toolbarBounds)
                        assertTrue(slot.compositions > 0, "The public fallback must compose ${slot.name}")
                    }
                    assertTrue(!bottomBounds.isEmpty && toolbarBounds.bottom <= bottomBounds.top,
                        "Public modifier/insets must allocate space without overlapping the caller's bottom row")
                }

                val (beforeCollapsed, collapsedRevision) = runOnIdle {
                    expanded.value = false
                    main.compositions to ++revision.value
                }
                runOnIdle {
                    main.assertDisplayed(collapsedRevision, toolbarBounds)
                    assertTrue(main.compositions > beforeCollapsed, "Collapsed fallback must keep current main content")
                }

                val reopenedRevision = runOnIdle {
                    expanded.value = true
                    ++revision.value
                }
                // The optional slots enter with a size animation on the real frame clock.
                waitForNative { leading.isDisplayedIn(toolbarBounds) && trailing.isDisplayedIn(toolbarBounds) }
                runOnIdle {
                    leading.assertDisplayed(reopenedRevision, toolbarBounds)
                    trailing.assertDisplayed(reopenedRevision, toolbarBounds)
                    println("NATIVECMPKIT_ADAPTIVE_TOOLBAR_FALLBACK branch=${branch.label} populated=$populated " +
                        "mainCompositions=${main.compositions} leadingCompositions=${leading.compositions} " +
                        "trailingCompositions=${trailing.compositions} callerPlacementVerified=true")
                }
            }
        }
    }

    private class FallbackSlot(val name: String) {
        var compositions = 0
            private set
        private var laidOutText: String? = null
        private var coordinates: LayoutCoordinates? = null

        @Composable
        fun Content(revision: Int) {
            Text(
                text = "$name $revision",
                modifier = Modifier.onGloballyPositioned { coordinates = it },
                onTextLayout = { laidOutText = it.layoutInput.text.text },
            )
            SideEffect { compositions++ }
        }

        fun isDisplayedIn(toolbarBounds: Rect): Boolean {
            val layout = coordinates ?: return false
            return layout.isAttached && !layout.boundsInRoot().intersect(toolbarBounds).isEmpty
        }

        fun assertDisplayed(revision: Int, toolbarBounds: Rect) {
            assertEquals("$name $revision", laidOutText)
            assertTrue(isDisplayedIn(toolbarBounds), "$name must be laid out within the visible toolbar")
        }
    }
}
