package io.github.nativra.picker

import io.github.nativra.io.KmpFile

/** Browsers cannot open a file dialog in a given folder. */
internal actual fun KmpFile.toInitialDirectory(): String? = null
