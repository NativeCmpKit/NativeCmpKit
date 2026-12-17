package io.github.nativra.permissions

internal actual fun browserContactPickerAvailable(): Boolean = js(
    "typeof navigator !== 'undefined' && !!navigator.contacts && typeof navigator.contacts.select === 'function'",
)
