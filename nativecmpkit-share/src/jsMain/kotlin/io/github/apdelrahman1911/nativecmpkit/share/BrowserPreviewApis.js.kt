package io.github.apdelrahman1911.nativecmpkit.share

internal actual fun hasBrowserPreviewApis(): Boolean =
    js("typeof window !== 'undefined' && typeof window.open === 'function' && typeof URL !== 'undefined' && typeof URL.createObjectURL === 'function' && typeof URL.revokeObjectURL === 'function'").unsafeCast<Boolean>()
