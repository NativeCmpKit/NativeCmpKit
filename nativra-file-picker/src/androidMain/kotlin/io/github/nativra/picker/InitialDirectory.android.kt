package io.github.nativra.picker

import io.github.nativra.io.KmpFile
import io.github.nativra.io.toUriString

/** The folder picker opens at a URI, and a picked folder is a `content:` tree URI with no path. */
internal actual fun KmpFile.toInitialDirectory(): String? = toUriString()
