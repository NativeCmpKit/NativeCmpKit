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
 *   Uses the selected item appearance on iOS before 26 and the bar tint on iOS 26+.
 * @param unselectedItemColor The color for unselected tab bar items (icon + label).
 *   Uses the normal item appearance on iOS before 26.
 *   The iOS 26+ Liquid Glass appearance uses its system unselected tint even when UIKit stores this value.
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
