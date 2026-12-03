package io.github.apdelrahman1911.nativecmpkit.permissions

import androidx.compose.runtime.Composable

internal expect fun browserContactPickerAvailable(): Boolean

@Composable
actual fun rememberContactPickerLauncher(onResult: (ContactPickerResult) -> Unit): ContactPickerLauncher {
    val available = browserContactPickerAvailable()
    val reason = if (available) {
        "This browser exposes contact selection, which this launcher does not integrate"
    } else {
        "This browser does not expose a contact picker"
    }
    return rememberUnsupportedContactPicker(reason, available, onResult)
}
