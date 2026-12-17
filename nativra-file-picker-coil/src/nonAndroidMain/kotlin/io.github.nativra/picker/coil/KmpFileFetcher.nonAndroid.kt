package io.github.nativra.picker.coil

import io.github.nativra.core.PlatformContext

actual fun coil3.PlatformContext.toNativraPlatformContext(): PlatformContext =
    PlatformContext.INSTANCE