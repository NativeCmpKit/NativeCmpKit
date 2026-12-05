package io.github.apdelrahman1911.nativecmpkit.ui.navigation

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Configuration for the iOS UITabBar appearance in [AdaptiveNavigationBar].
 *
 * All color properties default to [Color.Unspecified], which means the native iOS default
 * colors will be used. Only properties explicitly set by the caller are applied.
 *
 * @param selectedItemColor The tint color for selected tab bar items (icon + label).
 *   Sets both the selected item appearance and the bar tint on every supported iOS version.
 * @param unselectedItemColor The color for unselected tab bar items (icon + label).
 *   Sets both the normal item appearance (all three layouts) and unselectedItemTintColor.
 *   Some iOS 26 Liquid Glass runtimes retain these values but render unselected icons/labels
 *   with system contrast colors. Setting a value does not guarantee that those renderers honor it;
 *   the library does not replace UIKit's labels or alter private tab-bar views to force a color.
 * @param isTranslucent Whether the tab bar is translucent.
 * @param titleTypography The title font supplied to UIKit for selected and unselected labels.
 *   Null keeps the native font. On iOS 26+, Liquid Glass controls final rendering.
 */
@Immutable
data class UIKitTabBarConfiguration(
    val selectedItemColor: Color = Color.Unspecified,
    val unselectedItemColor: Color = Color.Unspecified,
    val isTranslucent: Boolean = true,
    val titleTypography: UIKitNavigationBarTitleTypography? = null,
) {
    @Deprecated("Retains the original constructor ABI", level = DeprecationLevel.HIDDEN)
    constructor(
        selectedItemColor: Color = Color.Unspecified,
        unselectedItemColor: Color = Color.Unspecified,
        isTranslucent: Boolean = true,
    ) : this(selectedItemColor, unselectedItemColor, isTranslucent, null)

    @Deprecated("Retains the original copy ABI", level = DeprecationLevel.HIDDEN)
    fun copy(
        selectedItemColor: Color = this.selectedItemColor,
        unselectedItemColor: Color = this.unselectedItemColor,
        isTranslucent: Boolean = this.isTranslucent,
    ): UIKitTabBarConfiguration =
        copy(selectedItemColor, unselectedItemColor, isTranslucent, titleTypography)
}
