package io.github.apdelrahman1911.nativecmpkit.ui.toolbar

import io.github.apdelrahman1911.nativecmpkit.ui.dropdown.AdaptiveDropDownItem
import io.github.apdelrahman1911.nativecmpkit.ui.dropdown.AdaptiveDropDownSection
import io.github.apdelrahman1911.nativecmpkit.ui.navigation.UIKitUIBarButtonItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ToolbarActionScopeTest {
    @Test
    fun enabledActionInvokesTheOriginalCallback() {
        var calls = 0
        val scope = ToolbarActionScope()
        val original = UIKitUIBarButtonItem.title("Action") { calls++ }
        val wrapped = scope.wrap(listOf(original)).single()

        wrapped.onClick()
        assertEquals(1, calls)
        scope.release()
        original.onClick()
        assertEquals(2, calls)
    }

    @Test
    fun menusSuppressTheItemActionAndPreserveSectionCallbacks() {
        val calls = mutableListOf<String>()
        val scope = ToolbarActionScope()
        val wrapped = scope.wrap(
            listOf(
                UIKitUIBarButtonItem(
                    title = "Menu",
                    onClick = { calls.add("item") },
                    menuItems = listOf(AdaptiveDropDownItem("First", onClick = { calls.add("first") })),
                    menuSections = listOf(
                        AdaptiveDropDownSection(
                            title = "Section",
                            items = listOf(AdaptiveDropDownItem("Second", onClick = { calls.add("second") })),
                        ),
                    ),
                ),
            ),
        ).single()

        wrapped.onClick()
        wrapped.menuItems.single().onClick()
        wrapped.menuSections.single().items.single().onClick()
        assertEquals(listOf("first", "second"), calls)
        assertEquals("Menu", wrapped.title)
        assertEquals("Section", wrapped.menuSections.single().title)
        scope.release()
    }

    @Test
    fun disabledItemsAndDisabledMenuActionsCannotDispatch() {
        var calls = 0
        val scope = ToolbarActionScope()
        val wrapped = scope.wrap(
            listOf(
                UIKitUIBarButtonItem.title("Disabled", enabled = false) { calls++ },
                UIKitUIBarButtonItem.withMenu(
                    enabled = false,
                    menuItems = listOf(AdaptiveDropDownItem("Child", onClick = { calls++ })),
                ),
                UIKitUIBarButtonItem.withMenu(
                    menuSections = listOf(
                        AdaptiveDropDownSection(
                            items = listOf(
                                AdaptiveDropDownItem("Disabled child", isDisabled = true, onClick = { calls++ }),
                            ),
                        ),
                    ),
                ),
            ),
        )

        wrapped[0].onClick()
        wrapped[1].menuItems.single().onClick()
        wrapped[2].menuSections.single().items.single().onClick()
        assertEquals(0, calls)
        scope.release()
    }

    @Test
    fun releaseRevokesSavedDirectAndNestedMenuCallbacks() {
        var calls = 0
        val scope = ToolbarActionScope()
        val wrapped = scope.wrap(
            listOf(
                UIKitUIBarButtonItem.title("Direct") { calls++ },
                UIKitUIBarButtonItem.withMenu(
                    menuItems = listOf(AdaptiveDropDownItem("Menu", onClick = { calls++ })),
                    menuSections = listOf(
                        AdaptiveDropDownSection(
                            items = listOf(AdaptiveDropDownItem("Section", onClick = { calls++ })),
                        ),
                    ),
                ),
            ),
        )
        val savedCallbacks = listOf(
            wrapped[0].onClick,
            wrapped[1].menuItems.single().onClick,
            wrapped[1].menuSections.single().items.single().onClick,
        )

        savedCallbacks.forEach { it() }
        assertEquals(3, calls)
        scope.release()
        scope.release()
        savedCallbacks.forEach { it() }
        assertEquals(3, calls)
    }

    @Test
    fun releasedScopeCannotBeRepopulated() {
        val scope = ToolbarActionScope()
        scope.release()

        assertFailsWith<IllegalStateException> {
            scope.wrap(listOf(UIKitUIBarButtonItem.title("New")))
        }
    }

    @Test
    fun replacementScopeDoesNotReactivateRetiredCallbacks() {
        val calls = mutableListOf<String>()
        val oldScope = ToolbarActionScope()
        val oldCallback = oldScope.wrap(
            listOf(UIKitUIBarButtonItem.title("Action") { calls.add("old") }),
        ).single().onClick
        val newScope = ToolbarActionScope()
        val newCallback = newScope.wrap(
            listOf(UIKitUIBarButtonItem.title("Action") { calls.add("new") }),
        ).single().onClick

        oldScope.release()
        oldCallback()
        newCallback()
        assertEquals(listOf("new"), calls)
        newScope.release()
        oldCallback()
        newCallback()
        assertEquals(listOf("new"), calls)
    }
}
