package io.github.apdelrahman1911.nativecmpkit.picker.coil

import coil3.decode.DataSource
import coil3.fetch.SourceFetchResult
import com.sun.management.ThreadMXBean
import java.io.File
import java.lang.management.ManagementFactory
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Measures the encoded source stage with a bounded consumer, independent of decoder allocation. */
internal class EncodedImageStreamingProbe(private val file: File) {
    private val checksum = CRC32()

    init {
        // Valid uncompressed 24-bit BMP. The 4096-pixel rows need no BMP padding.
        val header = ByteBuffer.allocate(54).order(ByteOrder.LITTLE_ENDIAN)
            .put('B'.code.toByte()).put('M'.code.toByte())
            .putInt(FILE_BYTES).putInt(0).putInt(54)
            .putInt(40).putInt(WIDTH).putInt(HEIGHT).putShort(1).putShort(24)
            .putInt(0).putInt(PIXEL_BYTES).putInt(0).putInt(0).putInt(0).putInt(0)
            .array()
        val row = ByteArray(WIDTH * 3) { (it % 251).toByte() }
        file.outputStream().buffered().use { output ->
            output.write(header)
            checksum.update(header)
            repeat(HEIGHT) {
                output.write(row)
                checksum.update(row)
            }
        }
        assertEquals(FILE_BYTES.toLong(), file.length())
    }

    suspend fun verify(fetcher: KmpFileFetcher) {
        // Per-thread allocated bytes upper-bound newly live Java heap in this synchronous fetch.
        // Keep the tracked region short and avoid unrelated GC/heap sampling noise.
        val allocations = (ManagementFactory.getThreadMXBean() as? ThreadMXBean)
            ?.takeIf { it.isThreadAllocatedMemorySupported && it.isThreadAllocatedMemoryEnabled }
        val thread = Thread.currentThread().id
        val before = allocations?.getThreadAllocatedBytes(thread)
        val result = fetcher.fetch() as SourceFetchResult
        val fetchBytes = before?.let { checkNotNull(allocations).getThreadAllocatedBytes(thread) - it }

        result.source.use { image ->
            if (fetchBytes != null) {
                assertEquals(thread, Thread.currentThread().id)
                assertTrue(fetchBytes in 0..MAX_FETCH_BYTES, "Fetch allocated $fetchBytes bytes")
            }
            assertEquals(DataSource.DISK, result.dataSource)
            assertNull(image.fileOrNull(), "The probe must consume the actual stream")
            val source = image.source()
            assertEquals(0L, source.buffer.size)
            val scratch = ByteArray(8192)
            val actual = CRC32()
            var peakBuffered = 0L
            var size = 0L
            while (source.request(1)) {
                peakBuffered = maxOf(peakBuffered, source.buffer.size)
                assertTrue(peakBuffered <= scratch.size, "Buffered $peakBuffered encoded bytes")
                val read = source.read(scratch)
                assertTrue(read > 0)
                actual.update(scratch, 0, read)
                size += read
            }
            assertEquals(FILE_BYTES.toLong(), size)
            assertEquals(checksum.value, actual.value)
            println("Coil stream: $size encoded bytes, $peakBuffered peak buffered bytes, fetch allocated $fetchBytes bytes")
        }
    }

    companion object {
        private const val WIDTH = 4096
        private const val HEIGHT = 3072
        private const val PIXEL_BYTES = WIDTH * HEIGHT * 3
        private const val FILE_BYTES = 54 + PIXEL_BYTES
        private const val MAX_FETCH_BYTES = 4L * 1024 * 1024
    }
}
