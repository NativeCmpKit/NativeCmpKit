package io.github.apdelrahman1911.nativecmpkit.picker

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.window.FrameWindowScope

/**
 * CompositionLocal for providing a parent [ComposeWindow] to all file pickers
 * in the composition tree.
 *
 * When provided, [rememberFilePickerLauncher] and [rememberFileSaverLauncher] request a
 * chooser owned by this window, unless overridden via [FilePickerSettings.parentWindow].
 * The error callback receives a [DesktopPickerParentException] as its cause when the
 * backend cannot honor that request.
 *
 * Use [ProvideFilePickerParentWindow] for convenient setup.
 */
val LocalFilePickerParentWindow = staticCompositionLocalOf<ComposeWindow?> { null }

/**
 * Provides the current [FrameWindowScope.window] to all file pickers in [content].
 *
 * Usage:
 * ```
 * Window(title = "My App", onCloseRequest = ::exitApplication) {
 *     ProvideFilePickerParentWindow {
 *         App()
 *     }
 * }
 * ```
 */
@Composable
fun FrameWindowScope.ProvideFilePickerParentWindow(
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalFilePickerParentWindow provides window) {
        content()
    }
}
