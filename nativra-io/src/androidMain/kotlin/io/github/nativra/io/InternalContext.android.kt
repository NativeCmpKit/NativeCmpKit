package io.github.nativra.io

import io.github.nativra.core.PlatformContext

internal actual fun resolveContext(): PlatformContext = AndroidContextHolder.context
