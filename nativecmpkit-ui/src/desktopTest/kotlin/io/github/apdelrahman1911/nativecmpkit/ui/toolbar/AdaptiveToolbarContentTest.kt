package io.github.apdelrahman1911.nativecmpkit.ui.toolbar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import io.github.apdelrahman1911.nativecmpkit.ui.navigation.UIKitUIBarButtonItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AdaptiveToolbarContentTest {
    @Test
    fun pre26EmptyItemsUseMaterialContent() = assertRoute(
        isIOS26OrAbove = false,
        items = emptyList(),
        expectNative = false,
    )

    @Test
    fun pre26PopulatedItemsUseMaterialContent() = assertRoute(
        isIOS26OrAbove = false,
        items = listOf(UIKitUIBarButtonItem.title("Native action")),
        expectNative = false,
    )

    @Test
    fun ios26EmptyItemsUseMaterialContent() = assertRoute(
        isIOS26OrAbove = true,
        items = emptyList(),
        expectNative = false,
    )

    @Test
    fun ios26PopulatedItemsUseNativeItemsAndModifierOnly() = assertRoute(
        isIOS26OrAbove = true,
        items = listOf(UIKitUIBarButtonItem.title("Native action")),
        expectNative = true,
    )

    @Test
    fun fallbackExpansionAndUpdatedSlotsFollowInputs() = runComposeUiTest {
        var expanded by mutableStateOf(true)
        var revision by mutableStateOf(0)
        setContent {
            MaterialTheme {
                AdaptiveToolbarContent(
                    isIOS26OrAbove = false,
                    expanded = expanded,
                    modifier = Modifier,
                    leadingContent = { Text("Leading $revision", Modifier.testTag("leading")) },
                    trailingContent = { Text("Trailing $revision", Modifier.testTag("trailing")) },
                    content = { Text("Main $revision", Modifier.testTag("main")) },
                    iosItems = listOf(UIKitUIBarButtonItem.title("Ignored before 26")),
                    nativeToolbar = { _, _ -> error("Unexpected native branch") },
                )
            }
        }
        onNodeWithText("Leading 0").assertIsDisplayed()
        onNodeWithText("Trailing 0").assertIsDisplayed()

        expanded = false
        revision = 1
        waitForIdle()
        onNodeWithTag("leading", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag("trailing", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithText("Main 1").assertIsDisplayed()

        expanded = true
        revision = 2
        waitForIdle()
        onNodeWithText("Leading 2").assertIsDisplayed()
        onNodeWithText("Trailing 2").assertIsDisplayed()
        onNodeWithText("Main 2").assertIsDisplayed()
    }

    @Test
    fun fallbackModifierAndNullOptionalSlotsKeepMeasuredMainContent() = runComposeUiTest {
        setContent {
            MaterialTheme {
                AdaptiveToolbarContent(
                    isIOS26OrAbove = true,
                    expanded = false,
                    modifier = Modifier.testTag("toolbar")
                        .size(width = 280.dp, height = 80.dp)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    leadingContent = null,
                    trailingContent = null,
                    content = { Box(Modifier.size(40.dp).testTag("main")) },
                    iosItems = emptyList(),
                    nativeToolbar = { _, _ -> error("Unexpected native branch") },
                )
            }
        }
        onNodeWithTag("toolbar").assertWidthIsEqualTo(280.dp).assertHeightIsEqualTo(80.dp)
        onNodeWithTag("main", useUnmergedTree = true).assertIsDisplayed()
        val toolbarBounds = onNodeWithTag("toolbar").fetchSemanticsNode().boundsInRoot
        val mainBounds = onNodeWithTag("main", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(mainBounds.left > toolbarBounds.left)
        assertTrue(mainBounds.right < toolbarBounds.right)
        assertTrue(mainBounds.top > toolbarBounds.top)
        assertTrue(mainBounds.bottom < toolbarBounds.bottom)
    }

    @Test
    fun itemTransitionsDisposeThePreviousBranch() = runComposeUiTest {
        var items by mutableStateOf(emptyList<UIKitUIBarButtonItem>())
        var expanded by mutableStateOf(true)
        var shown by mutableStateOf(true)
        var materialActive = 0
        var nativeActive = 0
        var nativeDisposals = 0
        setContent {
            MaterialTheme {
                if (shown) {
                    AdaptiveToolbarContent(
                        isIOS26OrAbove = true,
                        expanded = expanded,
                        modifier = Modifier,
                        leadingContent = null,
                        trailingContent = null,
                        content = {
                            DisposableEffect(Unit) {
                                materialActive++
                                onDispose { materialActive-- }
                            }
                            Text("Material")
                        },
                        iosItems = items,
                        nativeToolbar = { modifier, _ ->
                            DisposableEffect(Unit) {
                                nativeActive++
                                onDispose {
                                    nativeActive--
                                    nativeDisposals++
                                }
                            }
                            Box(modifier) { Text("Native stand-in") }
                        },
                    )
                }
            }
        }
        waitForIdle()
        assertEquals(1, materialActive)
        assertEquals(0, nativeActive)

        items = listOf(UIKitUIBarButtonItem.title("Action"))
        waitForIdle()
        assertEquals(0, materialActive)
        assertEquals(1, nativeActive)

        expanded = false
        waitForIdle()
        assertEquals(1, nativeActive)
        assertEquals(0, nativeDisposals)

        items = emptyList()
        waitForIdle()
        assertEquals(1, materialActive)
        assertEquals(0, nativeActive)
        assertEquals(1, nativeDisposals)

        shown = false
        waitForIdle()
        assertEquals(0, materialActive)
        assertEquals(0, nativeActive)
    }

    @Test
    fun fallbackHonorsTheScaffoldContentPaddingAboveABottomBar() = runComposeUiTest {
        setContent {
            MaterialTheme {
                Scaffold(
                    modifier = Modifier.size(width = 320.dp, height = 360.dp),
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
                        Box(Modifier.fillMaxWidth().height(60.dp).testTag("bottom-bar"))
                    },
                ) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding)) {
                        AdaptiveToolbarContent(
                            isIOS26OrAbove = false,
                            expanded = true,
                            modifier = Modifier.align(Alignment.BottomCenter).testTag("toolbar"),
                            leadingContent = null,
                            trailingContent = null,
                            content = { Text("Main") },
                            iosItems = emptyList(),
                            nativeToolbar = { _, _ -> error("Unexpected native branch") },
                        )
                    }
                }
            }
        }
        val toolbarBounds = onNodeWithTag("toolbar").fetchSemanticsNode().boundsInRoot
        val bottomBarBounds = onNodeWithTag("bottom-bar").fetchSemanticsNode().boundsInRoot
        assertTrue(toolbarBounds.bottom <= bottomBarBounds.top)
    }

    private fun assertRoute(
        isIOS26OrAbove: Boolean,
        items: List<UIKitUIBarButtonItem>,
        expectNative: Boolean,
    ) = runComposeUiTest {
        var leadingCompositions = 0
        var mainCompositions = 0
        var trailingCompositions = 0
        var nativeCompositions = 0
        val requestedModifier = Modifier.testTag("toolbar").width(280.dp)
        var forwardedModifier: Modifier? = null
        var forwardedItems: List<UIKitUIBarButtonItem>? = null
        setContent {
            MaterialTheme {
                AdaptiveToolbarContent(
                    isIOS26OrAbove = isIOS26OrAbove,
                    expanded = true,
                    modifier = requestedModifier,
                    leadingContent = {
                        SideEffect { leadingCompositions++ }
                        Text("Leading")
                    },
                    trailingContent = {
                        SideEffect { trailingCompositions++ }
                        Text("Trailing")
                    },
                    content = {
                        SideEffect { mainCompositions++ }
                        Text("Main")
                    },
                    iosItems = items,
                    nativeToolbar = { modifier, nativeItems ->
                        SideEffect {
                            nativeCompositions++
                            forwardedModifier = modifier
                            forwardedItems = nativeItems
                        }
                        Box(modifier) { Text("Native stand-in") }
                    },
                )
            }
        }
        waitForIdle()
        onNodeWithTag("toolbar").assertWidthIsEqualTo(280.dp)
        if (expectNative) {
            assertTrue(nativeCompositions > 0)
            assertEquals(0, leadingCompositions)
            assertEquals(0, mainCompositions)
            assertEquals(0, trailingCompositions)
            assertSame(requestedModifier, forwardedModifier)
            assertSame(items, forwardedItems)
            onNodeWithText("Native stand-in").assertIsDisplayed()
            onNodeWithText("Main").assertDoesNotExist()
        } else {
            assertEquals(0, nativeCompositions)
            assertTrue(leadingCompositions > 0)
            assertTrue(mainCompositions > 0)
            assertTrue(trailingCompositions > 0)
            onNodeWithText("Leading").assertIsDisplayed()
            onNodeWithText("Main").assertIsDisplayed()
            onNodeWithText("Trailing").assertIsDisplayed()
            val leadingBounds = onNodeWithText("Leading").fetchSemanticsNode().boundsInRoot
            val mainBounds = onNodeWithText("Main").fetchSemanticsNode().boundsInRoot
            val trailingBounds = onNodeWithText("Trailing").fetchSemanticsNode().boundsInRoot
            assertTrue(leadingBounds.right <= mainBounds.left)
            assertTrue(mainBounds.right <= trailingBounds.left)
        }
    }
}
