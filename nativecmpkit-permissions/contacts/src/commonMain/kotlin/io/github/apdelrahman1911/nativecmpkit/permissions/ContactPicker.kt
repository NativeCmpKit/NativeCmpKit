package io.github.apdelrahman1911.nativecmpkit.permissions

import androidx.compose.runtime.Composable

/** Fields returned for the single selected contact. Providers may omit fields. */
data class PickedContact(
    val id: String?,
    val displayName: String?,
    val phoneNumbers: List<String>,
    val emails: List<String>,
)

sealed interface ContactPickerResult {
    data class Success(val contact: PickedContact) : ContactPickerResult
    data object Cancelled : ContactPickerResult
    data class Unsupported(val reason: String) : ContactPickerResult
    data class Error(val message: String, val cause: Throwable? = null) : ContactPickerResult
}

data class ContactPickerCapabilities(
    val canPickContact: Boolean,
    val browserContactPickerAvailable: Boolean = false,
)

interface ContactPickerLauncher {
    val capabilities: ContactPickerCapabilities

    /** Call on the UI thread. A launch while the picker is open is ignored. */
    fun launch()
}

/** Opens a system picker for one contact. The launcher is owned by this composition. */
@Composable
expect fun rememberContactPickerLauncher(onResult: (ContactPickerResult) -> Unit): ContactPickerLauncher
