package io.github.nativra.io

import io.github.nativra.core.PlatformContext

actual fun KmpFile.releaseTemporaryCopy(context: PlatformContext): Boolean = releaseOwnedTemporaryCopy()
