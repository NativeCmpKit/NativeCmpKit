@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package io.github.apdelrahman1911.nativecmpkit.permissions

@JsFun("() => typeof navigator !== 'undefined' && !!navigator.contacts && typeof navigator.contacts.select === 'function'")
internal actual external fun browserContactPickerAvailable(): Boolean
