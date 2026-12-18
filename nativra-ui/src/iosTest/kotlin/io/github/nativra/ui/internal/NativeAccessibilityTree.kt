// SPDX-License-Identifier: Apache-2.0
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.nativra.ui.internal

import platform.Foundation.NSNotFound
import platform.UIKit.*
import platform.darwin.NSObject

/** Query UIKit's exported accessibility containers, including Compose's non-view elements.
 * Bounds fail closed rather than silently claiming absence from a truncated tree.
 * This inspects the native tree/actions, not VoiceOver speech or user focus.
 */
internal fun visibleNativeAccessibilityElements(root: UIView): List<NSObject> {
    check(root.window != null) { "Accessibility inspection needs an attached root" }
    val visited = mutableListOf<NSObject>()
    val elements = mutableListOf<NSObject>()
    fun visit(node: NSObject) {
        if (visited.any { sameNativeObject(it, node) }) return
        check(visited.size < 2_048) { "Accessibility tree exceeded the inspection bound" }
        visited += node
        if (node.accessibilityElementsHidden) return
        if (node is UIView && (node.hidden || node.alpha <= 0.01 || node.window == null)) return
        if (node.isAccessibilityElement) {
            elements += node
            return
        }
        if (node is UINavigationBar) {
            // On iOS 26, UIBarButtonItem accessibilityLabel lives on the attached bar item
            // even when UIKit's private button wrapper delays exposing isAccessibilityElement
            // until VoiceOver attaches. Only visible, window-attached bars reach here.
            val itemLists = listOfNotNull(
                node.topItem?.leftBarButtonItems,
                node.topItem?.rightBarButtonItems,
            )
            itemLists.flatten().filterIsInstance<NSObject>().forEach { item ->
                if (!item.accessibilityLabel.isNullOrBlank()) elements += item
            }
        }
        if (node is UITabBar) {
            // On iOS 26 Liquid Glass tab bars, UITabBarItem exposes its accessibility label
            // on the attached bar item before VoiceOver activates private platter subviews.
            node.items.orEmpty().filterIsInstance<NSObject>().forEach { item ->
                if (!item.accessibilityLabel.isNullOrBlank()) elements += item
            }
        }
        val explicitChildren = node.accessibilityElements
        if (!explicitChildren.isNullOrEmpty()) {
            check(explicitChildren.size <= 512) { "Accessibility child list exceeded the inspection bound" }
            explicitChildren.forEach { visit(checkNotNull(it as? NSObject)) }
            if (node is UIView) {
                // ComposeUIViewController exports Compose semantics via accessibilityElements,
                // while embedded UIKitView hosts (UINavigationBar, UITabBar) live in subviews.
                node.subviews.filterIsInstance<UIView>().forEach(::visit)
            }
            return
        }
        val count = node.accessibilityElementCount()
        check(count <= 512 || count == NSNotFound) { "Accessibility container exceeded the inspection bound: $count" }
        if (count in 1L..512L) {
            for (index in 0L until count) {
                val child = checkNotNull(node.accessibilityElementAtIndex(index) as? NSObject) {
                    "Missing native accessibility child $index/$count"
                }
                visit(child)
            }
            if (node is UIView) {
                node.subviews.filterIsInstance<UIView>().forEach(::visit)
            }
        } else if (node is UIView) {
            if (!node.accessibilityLabel.isNullOrBlank()) {
                elements += node
            }
            node.subviews.filterIsInstance<UIView>().forEach(::visit)
        }
    }
    visit(root)
    return elements
}
