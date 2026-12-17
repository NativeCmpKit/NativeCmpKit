package io.github.nativra.picker.coil

import okio.FileSystem

internal actual val browserFileBuffering: Boolean = false

internal actual val localFileSystem: FileSystem? = FileSystem.SYSTEM
