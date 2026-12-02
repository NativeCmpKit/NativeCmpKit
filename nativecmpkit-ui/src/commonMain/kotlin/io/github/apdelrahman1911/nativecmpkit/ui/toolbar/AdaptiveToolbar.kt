package io.github.apdelrahman1911.nativecmpkit.ui.toolbar

import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.apdelrahman1911.nativecmpkit.ui.ExperimentalNativeCmpKitUiApi
import io.github.apdelrahman1911.nativecmpkit.ui.navigation.UIKitUIBarButtonItem

/**
 * An adaptive toolbar that uses a native UIToolbar with Liquid Glass on iOS 26+
 * and a Material 3 Expressive `HorizontalFloatingToolbar` on other platforms.
 *
 * This toolbar is intended for contextual action buttons (not navigation), similar
 * to a web browser's bottom toolbar with back, forward, share, and bookmark buttons.
 *
 * On iOS 26+ with nonempty [iosItems], a native UIToolbar is displayed in a
 * Compose-owned interop view. On older iOS versions, when [iosItems] is empty,
 * and on other platforms, Material 3 Expressive HorizontalFloatingToolbar is used.
 * Supply [content] even when supplying [iosItems] to support older iOS versions.
 *
 * The native branch uses [modifier] and [iosItems] only; [expanded] does not hide
 * or collapse native items, and the three composable content slots are not invoked.
 * Its layout fills the available bounded width, with a default height of 44 dp
 * unless the caller's constraints override it. It does not attach to the root
 * view or add safe-area, keyboard or scaffold insets. Place it in measured layout
 * and apply the owning scaffold's content padding and any required IME insets.
 *
 * @param expanded Whether the Material toolbar is expanded; ignored by the native branch.
 * @param modifier Applied to the Material toolbar or the Compose-owned native interop view.
 * @param leadingContent Optional leading content for the Material 3 Expressive floating toolbar.
 * @param trailingContent Optional trailing content for the Material 3 Expressive floating toolbar.
 * @param content The main content composable for the Material 3 Expressive floating toolbar.
 *   Typically a row of Material `IconButton` composables.
 * @param iosItems Native items on iOS 26+ only. An empty list selects Material content.
 *   See [UIKitUIBarButtonItem].
 */
@ExperimentalNativeCmpKitUiApi
@Composable
expect fun AdaptiveToolbar(
    expanded: Boolean,
    modifier: Modifier = Modifier,
    leadingContent: @Composable (RowScope.() -> Unit)? = null,
    trailingContent: @Composable (RowScope.() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit = {},
    iosItems: List<UIKitUIBarButtonItem> = emptyList(),
)
