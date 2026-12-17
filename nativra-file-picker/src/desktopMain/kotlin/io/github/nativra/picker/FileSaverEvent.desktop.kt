package io.github.nativra.picker

import androidx.compose.runtime.Composable
import io.github.nativra.core.ExperimentalNativraApi

actual fun fileSaverCapability(): FileSaverCapability = FileSaverCapability.SaveDestination

@ExperimentalNativraApi
@Composable
actual fun rememberFileSaverEventLauncher(
    settings: FilePickerSettings,
    onEvent: (FileSaverEvent) -> Unit,
): FileSaverLauncher = rememberFileSaverLauncher(
    settings = settings,
    onError = { onEvent(FileSaverEvent.Failed(it)) },
    onResult = { onEvent(if (it == null) FileSaverEvent.Cancelled else FileSaverEvent.Saved(it)) },
)
