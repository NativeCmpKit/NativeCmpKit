package io.github.nativra.ui.fab

import io.github.nativra.ui.uikit.UIKitImage

/**
 * Represents an item in the expandable FAB menu for iOS.
 *
 * On iOS 26+, each item is rendered as a native button with Liquid Glass styling.
 * Its title supplies the accessibility label; the API remains internal.
 *
 * @param title The label for the FAB item.
 * @param image The image for the FAB item. See [UIKitImage] for supported types.
 */
internal data class UIKitExpandableFABItem(
    val title: String,
    val image: UIKitImage? = null,
)
