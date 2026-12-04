package io.github.apdelrahman1911.nativecmpkit.picker.coil

import coil3.PlatformContext
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.w3c.files.File
import org.w3c.files.FileReader
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

internal expect fun browserRasterFile(headerBase64: String, pixelBytes: Int): File

class BrowserBoundedImageDecodeTest {
    @Test
    fun boundedDecodeMeasuresTheRealBrowserBitmapAndClosesItsSource() = withProbe(DecodeRaster.ENCODED_BYTES) { probe ->
        probe.success(raster())
    }

    @Test
    fun corruptDecodeClosesItsSource() = withProbe(4) { probe ->
        probe.corrupt(KmpFile(browserCoilFile("corrupt.bmp", 4)), 4)
    }

    @Test
    fun cancellingAfterHandoffClosesTheSource() = withProbe(DecodeRaster.ENCODED_BYTES) { probe ->
        probe.cancel(raster())
    }

    private fun raster() = KmpFile(browserRasterFile(Base64.encode(DecodeRaster.header()), DecodeRaster.PIXEL_BYTES))

    private fun withProbe(
        encodedBytes: Int,
        block: suspend TestScope.(BoundedImageDecodeProbe) -> Unit,
    ) = runTest {
        val readers = BrowserReaderProbe("")
        try {
            block(BoundedImageDecodeProbe(PlatformContext.INSTANCE, StandardTestDispatcher(testScheduler)))
            assertEquals(1, readers.createdCount)
            assertEquals(1, readers.readCount)
            assertEquals(encodedBytes, readers.resultBytes)
            println("Browser FileReader staged ${readers.resultBytes} bytes in one ArrayBuffer")
            val reader = assertNotNull(readers.lastReader)
            assertEquals(FileReader.DONE, reader.readyState)
            assertNull(reader.onload)
            assertNull(reader.onerror)
            assertNull(reader.onabort)
        } finally {
            readers.close()
        }
    }
}
