package io.github.nativra.picker

import io.github.nativra.io.KmpFile

/** The native dialogs open at a path. */
internal actual fun KmpFile.toInitialDirectory(): String? = file.path
