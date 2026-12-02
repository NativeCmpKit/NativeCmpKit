// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
package io.github.apdelrahman1911.nativecmpkit.ui.toolbar

import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import io.github.apdelrahman1911.nativecmpkit.ui.ExperimentalNativeCmpKitUiApi
import io.github.apdelrahman1911.nativecmpkit.ui.navigation.NativeBar
import io.github.apdelrahman1911.nativecmpkit.ui.navigation.UIKitUIBarButtonItem
import io.github.apdelrahman1911.nativecmpkit.ui.utils.isIOS26OrAbove

@ExperimentalNativeCmpKitUiApi
@Composable
actual fun AdaptiveToolbar(
    expanded: Boolean,
    modifier: Modifier,
    leadingContent: @Composable (RowScope.() -> Unit)?,
    trailingContent: @Composable (RowScope.() -> Unit)?,
    content: @Composable RowScope.() -> Unit,
    iosItems: List<UIKitUIBarButtonItem>,
) {
    AdaptiveToolbarContent(
        isIOS26OrAbove = isIOS26OrAbove(),
        expanded = expanded,
        modifier = modifier,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        content = content,
        iosItems = iosItems,
        nativeToolbar = { nativeModifier, items -> NativeToolbar(nativeModifier, items) },
    )
}

@Composable
private fun NativeToolbar(modifier: Modifier, items: List<UIKitUIBarButtonItem>) {
    val density = LocalDensity.current.density
    val direction = LocalLayoutDirection.current
    val manager = remember { ToolbarManager() }
    DisposableEffect(manager) { onDispose { manager.release() } }
    SideEffect {
        manager.applyLayoutDirection(direction)
        manager.update(items, density, direction)
    }
    NativeBar(manager.toolbar, 44.dp, modifier)
}
