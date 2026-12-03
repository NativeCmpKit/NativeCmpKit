package io.github.apdelrahman1911.nativecmpkit.picker.coil

import okio.FileSystem

internal actual val browserFileBuffering: Boolean = false

internal actual val localFileSystem: FileSystem? = FileSystem.SYSTEM
