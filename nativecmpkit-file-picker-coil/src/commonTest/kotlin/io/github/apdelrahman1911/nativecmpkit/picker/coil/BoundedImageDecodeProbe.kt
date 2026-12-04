package io.github.apdelrahman1911.nativecmpkit.picker.coil

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.Fetcher
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.Size
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import io.github.apdelrahman1911.nativecmpkit.io.source
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.io.Buffer
import kotlinx.io.RawSource
import okio.BufferedSource
import kotlin.coroutines.CoroutineContext
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** A 3-megapixel 24-bit BMP with no row padding or compression, shared across the test hosts. */
internal object DecodeRaster {
    const val WIDTH = 2048
    const val HEIGHT = 1536
    const val PIXEL_BYTES = WIDTH * HEIGHT * 3
    const val ENCODED_BYTES = 54 + PIXEL_BYTES
    const val TARGET_EDGE = 256
    const val TARGET_BYTES = TARGET_EDGE * TARGET_EDGE * 4

    fun header(): ByteArray = ByteArray(54).apply {
        fun writeLE(offset: Int, value: Int, count: Int = 4) {
            repeat(count) { this[offset + it] = (value ushr (8 * it)).toByte() }
        }
        this[0] = 'B'.code.toByte()
        this[1] = 'M'.code.toByte()
        writeLE(2, ENCODED_BYTES)
        writeLE(10, size)
        writeLE(14, 40)
        writeLE(18, WIDTH)
        writeLE(22, HEIGHT)
        writeLE(26, 1, count = 2)
        writeLE(28, 24, count = 2)
        writeLE(34, PIXEL_BYTES)
    }
}

/**
 * Measures the returned bitmap allocation and high-water buffering at the fetch/decoder boundary.
 * Coil and graphics runtimes may also allocate intermediate surfaces and encoded copies internally.
 */
internal class BoundedImageDecodeProbe(
    private val platform: PlatformContext,
    private val dispatcher: CoroutineContext,
) {
    suspend fun success(file: KmpFile) = withLoader { loader, metrics ->
        val image = assertIs<SuccessResult>(loader.execute(request(file).build())).image
        assertEquals(DecodeRaster.TARGET_EDGE, image.width)
        assertEquals(DecodeRaster.TARGET_EDGE * DecodeRaster.HEIGHT / DecodeRaster.WIDTH, image.height)
        assertTrue(image.size in 1L..DecodeRaster.TARGET_BYTES.toLong(), "Bitmap used ${image.size} bytes")
        assertTrue(image.size * 32 < DecodeRaster.ENCODED_BYTES)
        metrics.verify(DecodeRaster.ENCODED_BYTES)
        println("Coil bounded decode: ${DecodeRaster.ENCODED_BYTES} encoded bytes, " +
            "${metrics.peakEncoded} peak Okio bytes, ${metrics.peakChunk} peak raw chunk bytes, " +
            "${image.size} returned bitmap bytes (${image.width} x ${image.height})")
    }

    suspend fun corrupt(file: KmpFile, size: Int) = withLoader { loader, metrics ->
        assertIs<ErrorResult>(loader.execute(request(file).build()))
        metrics.verify(size)
    }

    suspend fun cancel(file: KmpFile) = withLoader { loader, metrics ->
        coroutineScope {
            val decoding = CompletableDeferred<Unit>()
            val request = request(file).decoderFactory(Decoder.Factory { result, _, _ ->
                Decoder {
                    assertEquals('B'.code, result.source.source().readByte().toInt())
                    decoding.complete(Unit)
                    awaitCancellation()
                }
            }).build()
            val job = async { loader.execute(request) }
            try {
                decoding.await()
                assertEquals(1, metrics.opens)
                assertEquals(0, metrics.closes)
            } finally {
                job.cancelAndJoin()
            }
            assertTrue(job.isCancelled)
            metrics.verify(DecodeRaster.ENCODED_BYTES)
        }
    }

    private fun request(file: KmpFile) = ImageRequest.Builder(platform)
        .data(file)
        .size(Size(DecodeRaster.TARGET_EDGE, DecodeRaster.TARGET_EDGE))
        .scale(Scale.FIT)
        .precision(Precision.EXACT)
        .coroutineContext(dispatcher)
        .memoryCachePolicy(CachePolicy.DISABLED)
        .diskCachePolicy(CachePolicy.DISABLED)

    private suspend fun withLoader(block: suspend (ImageLoader, Metrics) -> Unit) {
        val metrics = Metrics()
        val loader = ImageLoader.Builder(platform).components {
            add(Fetcher.Factory<KmpFile> { data, options, _ ->
                KmpFileFetcher.createForTest(
                    data,
                    options,
                    maxInMemoryBytes = DecodeRaster.ENCODED_BYTES,
                    wrapSource = { buffered ->
                        metrics.buffered = buffered
                        ImageSource(buffered, options.fileSystem)
                    },
                ) { context ->
                    val raw = data.source(context)
                    metrics.opens++
                    object : RawSource {
                        override fun readAtMostTo(sink: Buffer, byteCount: Long): Long {
                            // Observes the existing Okio buffer before each refill, including the EOF probe.
                            metrics.peakEncoded = maxOf(metrics.peakEncoded, metrics.buffered.buffer.size)
                            assertTrue(byteCount <= KmpFileOkioSource.READ_BUFFER_SIZE)
                            val read = raw.readAtMostTo(sink, byteCount)
                            if (read > 0) {
                                metrics.bytesRead += read
                                metrics.peakChunk = maxOf(metrics.peakChunk, sink.size)
                                metrics.peakEncoded = maxOf(metrics.peakEncoded, metrics.buffered.buffer.size + read)
                            }
                            return read
                        }

                        override fun close() {
                            raw.close()
                            metrics.closes++
                        }
                    }
                }
            })
        }.build()
        try {
            block(loader, metrics)
        } finally {
            loader.shutdown()
        }
    }

    private class Metrics {
        lateinit var buffered: BufferedSource
        var opens = 0
        var closes = 0
        var bytesRead = 0L
        var peakChunk = 0L
        var peakEncoded = 0L

        fun verify(encodedBytes: Int) {
            assertEquals(1, opens)
            assertEquals(1, closes)
            assertTrue(bytesRead in 1L..encodedBytes.toLong())
            assertTrue(peakChunk in 1L..KmpFileOkioSource.READ_BUFFER_SIZE.toLong())
            assertTrue(peakEncoded in peakChunk..encodedBytes.toLong())
            assertEquals(0L, buffered.buffer.size, "Closed Coil source still holds encoded bytes")
        }
    }
}
