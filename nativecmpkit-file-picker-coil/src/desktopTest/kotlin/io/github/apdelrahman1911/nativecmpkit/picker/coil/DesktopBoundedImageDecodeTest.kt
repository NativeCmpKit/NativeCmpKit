package io.github.apdelrahman1911.nativecmpkit.picker.coil

import coil3.PlatformContext
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test

class DesktopBoundedImageDecodeTest {
    private val probe = BoundedImageDecodeProbe(PlatformContext.INSTANCE, Dispatchers.Unconfined)

    @Test
    fun boundedDecodeMeasuresTheRealSkiaResultAndClosesItsFile() = withFile { file ->
        file.writeDecodeRaster()
        measureDecodeThreadAllocation { probe.success(KmpFile(file)) }
    }

    @Test
    fun corruptDecodeClosesItsFile() = withFile { file ->
        val bytes = byteArrayOf(1, 2, 3, 4)
        file.writeBytes(bytes)
        probe.corrupt(KmpFile(file), bytes.size)
    }

    @Test
    fun cancellingAfterHandoffClosesTheFile() = withFile { file ->
        file.writeDecodeRaster()
        probe.cancel(KmpFile(file))
    }

    private fun withFile(block: suspend (File) -> Unit) = runBlocking {
        val file = File.createTempFile("coil-bounded-decode", ".bmp")
        try {
            withTimeout(10_000) { block(file) }
        } finally {
            file.delete()
        }
    }
}
