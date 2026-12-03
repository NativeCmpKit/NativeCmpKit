@file:OptIn(ExperimentalWasmJsInterop::class)

package io.github.apdelrahman1911.nativecmpkit.share

import kotlin.js.ExperimentalWasmJsInterop

@JsFun("""
function() {
    return typeof window !== 'undefined' && typeof window.open === 'function' &&
        typeof URL !== 'undefined' && typeof URL.createObjectURL === 'function' &&
        typeof URL.revokeObjectURL === 'function';
}
""")
private external fun jsHasBrowserPreviewApis(): Boolean

internal actual fun hasBrowserPreviewApis(): Boolean = jsHasBrowserPreviewApis()
