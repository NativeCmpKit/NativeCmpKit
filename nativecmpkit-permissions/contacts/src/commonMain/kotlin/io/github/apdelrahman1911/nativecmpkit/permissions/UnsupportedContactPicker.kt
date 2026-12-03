package io.github.apdelrahman1911.nativecmpkit.permissions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

@Composable
internal fun rememberUnsupportedContactPicker(
    reason: String,
    browserContactPickerAvailable: Boolean,
    onResult: (ContactPickerResult) -> Unit,
): ContactPickerLauncher {
    val callback by rememberUpdatedState(onResult)
    return remember(reason, browserContactPickerAvailable) {
        object : ContactPickerLauncher {
            override val capabilities = ContactPickerCapabilities(
                canPickContact = false,
                browserContactPickerAvailable = browserContactPickerAvailable,
            )

            override fun launch() = callback(ContactPickerResult.Unsupported(reason))
        }
    }
}
