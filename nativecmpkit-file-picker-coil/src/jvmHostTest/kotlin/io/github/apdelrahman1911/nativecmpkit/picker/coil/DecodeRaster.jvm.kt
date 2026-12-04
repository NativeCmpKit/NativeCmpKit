package io.github.apdelrahman1911.nativecmpkit.picker.coil

import com.sun.management.ThreadMXBean
import java.io.File
import java.lang.management.ManagementFactory
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal fun File.writeDecodeRaster() {
    outputStream().buffered().use { output ->
        output.write(DecodeRaster.header())
        val row = ByteArray(DecodeRaster.WIDTH * 3)
        repeat(DecodeRaster.HEIGHT) { output.write(row) }
    }
    assertEquals(DecodeRaster.ENCODED_BYTES.toLong(), length())
}

/** Cumulative allocation bounds newly live Java heap on this thread, excluding native graphics. */
internal suspend fun measureDecodeThreadAllocation(block: suspend () -> Unit) {
    val bean = ManagementFactory.getThreadMXBean() as? ThreadMXBean
    val thread = Thread.currentThread()
    val before = bean?.getThreadAllocatedBytes(thread.id) ?: -1L
    block()
    assertEquals(thread, Thread.currentThread())
    if (before >= 0) {
        val allocated = checkNotNull(bean).getThreadAllocatedBytes(thread.id) - before
        // Desktop Skia stages the encoded input, including the adapter copy and readByteArray.
        val ceiling = 4L * DecodeRaster.ENCODED_BYTES + 4 * 1024 * 1024
        assertTrue(allocated in 0..ceiling, "Coil allocated $allocated Java bytes (ceiling $ceiling)")
        println("Coil bounded decode: $allocated cumulative Java bytes on the request thread (ceiling $ceiling)")
    }
}
