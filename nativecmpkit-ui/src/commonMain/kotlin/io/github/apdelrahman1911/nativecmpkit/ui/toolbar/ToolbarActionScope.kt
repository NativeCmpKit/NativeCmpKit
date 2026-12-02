package io.github.apdelrahman1911.nativecmpkit.ui.toolbar

import io.github.apdelrahman1911.nativecmpkit.ui.dropdown.AdaptiveDropDownItem
import io.github.apdelrahman1911.nativecmpkit.ui.navigation.UIKitUIBarButtonItem

internal class ToolbarActionScope {
    private val callbacks = mutableListOf<() -> Unit>()
    private var released = false

    fun wrap(items: List<UIKitUIBarButtonItem>): List<UIKitUIBarButtonItem> {
        check(!released)
        return items.map { item ->
            item.copy(
                onClick = retain(item.enabled && !item.hasMenu, item.onClick),
                menuItems = item.menuItems.map { wrapMenuItem(it, item.enabled) },
                menuSections = item.menuSections.map { section ->
                    section.copy(items = section.items.map { wrapMenuItem(it, item.enabled) })
                },
            )
        }
    }

    fun release() {
        released = true
        callbacks.clear()
    }

    private fun wrapMenuItem(item: AdaptiveDropDownItem, enabled: Boolean): AdaptiveDropDownItem =
        item.copy(onClick = retain(enabled && !item.isDisabled, item.onClick))

    private fun retain(enabled: Boolean, callback: () -> Unit): () -> Unit {
        if (!enabled) return {}
        val index = callbacks.size
        callbacks.add(callback)
        return { callbacks.getOrNull(index)?.invoke() }
    }
}
