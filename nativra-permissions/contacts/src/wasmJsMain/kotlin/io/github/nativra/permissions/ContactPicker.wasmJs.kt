@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package io.github.nativra.permissions

@JsFun("() => typeof navigator !== 'undefined' && !!navigator.contacts && typeof navigator.contacts.select === 'function'")
internal actual external fun browserContactPickerAvailable(): Boolean
