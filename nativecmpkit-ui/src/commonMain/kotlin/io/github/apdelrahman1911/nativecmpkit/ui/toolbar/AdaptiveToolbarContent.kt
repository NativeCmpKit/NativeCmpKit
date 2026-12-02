package io.github.apdelrahman1911.nativecmpkit.ui.toolbar

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.apdelrahman1911.nativecmpkit.ui.navigation.UIKitUIBarButtonItem

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AdaptiveToolbarContent(
    isIOS26OrAbove: Boolean,
    expanded: Boolean,
    modifier: Modifier,
    leadingContent: @Composable (RowScope.() -> Unit)?,
    trailingContent: @Composable (RowScope.() -> Unit)?,
    content: @Composable RowScope.() -> Unit,
    iosItems: List<UIKitUIBarButtonItem>,
    nativeToolbar: @Composable (Modifier, List<UIKitUIBarButtonItem>) -> Unit,
) {
    if (isIOS26OrAbove && iosItems.isNotEmpty()) {
        nativeToolbar(modifier, iosItems)
    } else {
        HorizontalFloatingToolbar(
            expanded = expanded,
            modifier = modifier,
            colors = FloatingToolbarDefaults.standardFloatingToolbarColors(),
            leadingContent = leadingContent,
            trailingContent = trailingContent,
            content = content,
        )
    }
}
