package io.github.nativra.io

import io.github.nativra.core.PlatformContext
import kotlinx.io.Buffer
import kotlinx.io.RawSource

actual suspend fun KmpFile.source(context: PlatformContext): RawSource =
    Buffer().apply { write(readFileAsBytes(file)) }
