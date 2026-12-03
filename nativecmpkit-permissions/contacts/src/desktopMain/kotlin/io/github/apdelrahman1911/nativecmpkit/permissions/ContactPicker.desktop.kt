package io.github.apdelrahman1911.nativecmpkit.permissions

import androidx.compose.runtime.Composable

@Composable
actual fun rememberContactPickerLauncher(onResult: (ContactPickerResult) -> Unit): ContactPickerLauncher =
    rememberUnsupportedContactPicker("System contact selection is unavailable on desktop", false, onResult)
