package io.github.apdelrahman1911.nativecmpkit.sample.utils

import coil3.PlatformContext
import coil3.request.CachePolicy
import coil3.size.Size
import io.github.apdelrahman1911.nativecmpkit.sample.components.sampleImagePreviewRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.IRect
import java.util.zip.CRC32
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Actual streaming and Skia calls on JVM; no GUI, device, memory or responsiveness evidence. */
class SampleImageWorkTest {
    @Test
    fun aCancelledQueuedPreviewDoesNotOpenAndFailureReleasesThePermit() = runBlocking {
        val queue = SampleImageWorkQueue(Dispatchers.Unconfined)
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val first = async { queue.run { entered.complete(Unit); release.await() } }
        entered.await()
        var secondOpened = false
        val second = launch(start = CoroutineStart.UNDISPATCHED) { queue.run { secondOpened = true } }
        // UNDISPATCHED entry proves this operation is queued behind the first owner.
        second.cancelAndJoin()
        release.complete(Unit)
        first.await()
        assertFalse(secondOpened)
        assertFailsWith<SampleImageException> { queue.run { throw SampleImageException("encoder failed") } }
        assertEquals(7, queue.run { 7 })
    }

    @Test
    fun cancellationDuringAnAtomicTransformNeverDeliversItsLateResult() = runBlocking {
        val queue = SampleImageWorkQueue(Dispatchers.Unconfined)
        lateinit var operation: Job
        var transformed = false
        var delivered = false
        operation = launch(start = CoroutineStart.LAZY) {
            queue.run { operation.cancel(); transformed = true; byteArrayOf(1) }
            delivered = true
        }
        operation.start()
        operation.join()
        assertTrue(transformed)
        assertFalse(delivered)
        assertEquals(9, queue.run { 9 })
    }

    @Test
    fun realSkiaCropEncodesBoundedPngWithTransparentCorners() {
        val source = solidPng(1200, 600) { bitmap ->
            bitmap.erase(0xffff0000.toInt())
            bitmap.erase(0xff00ff00.toInt(), IRect.makeLTRB(500, 0, 700, 600))
            bitmap.erase(0xff0000ff.toInt(), IRect.makeLTRB(700, 0, 1200, 600))
        }
        val png = encodeSampleImage(source, circleCrop = true)
        Data.makeFromBytes(png).use { data ->
            Codec.makeFromData(data).use { codec ->
                assertEquals(512, codec.size.x)
                assertEquals(512, codec.size.y)
                Bitmap().use { pixels ->
                    assertTrue(pixels.allocN32Pixels(512, 512))
                    codec.readPixels(pixels)
                    assertEquals(0, pixels.getColor(0, 0) ushr 24)
                    assertEquals(255, pixels.getColor(256, 256) ushr 24)
                    assertColorNear(0xffff0000.toInt(), pixels.getColor(64, 256))
                    assertColorNear(0xff00ff00.toInt(), pixels.getColor(256, 256))
                    assertColorNear(0xff0000ff.toInt(), pixels.getColor(448, 256))
                }
            }
        }
        val preview = encodeSampleImage(solidPng(600, 1200), circleCrop = false)
        Data.makeFromBytes(preview).use { data ->
            Codec.makeFromData(data).use { codec ->
                assertEquals(256, codec.size.x)
                assertEquals(512, codec.size.y)
            }
        }
    }

    @Test
    fun realSkiaAppliesJpegExifRotationBeforeThumbnailLayout() {
        val jpeg = solidPng(80, 40, EncodedImageFormat.JPEG) { bitmap ->
            bitmap.erase(0xffff0000.toInt(), IRect.makeLTRB(0, 0, 40, 20))
            bitmap.erase(0xff00ff00.toInt(), IRect.makeLTRB(40, 0, 80, 20))
            bitmap.erase(0xff0000ff.toInt(), IRect.makeLTRB(0, 20, 40, 40))
            bitmap.erase(0xffffff00.toInt(), IRect.makeLTRB(40, 20, 80, 40))
        }
        val exif = byteArrayOf(
            0x45, 0x78, 0x69, 0x66, 0, 0, // Exif header
            0x49, 0x49, 0x2a, 0, 8, 0, 0, 0, // TIFF little-endian IFD offset
            1, 0, 0x12, 1, 3, 0, 1, 0, 0, 0, 6, 0, 0, 0, // Orientation = 6
            0, 0, 0, 0,
        )
        val oriented = jpeg.copyOfRange(0, 2) + byteArrayOf(0xff.toByte(), 0xe1.toByte(), 0, 34) +
            exif + jpeg.copyOfRange(2, jpeg.size)
        val preview = encodeSampleImage(oriented, circleCrop = false)
        Data.makeFromBytes(preview).use { data ->
            Codec.makeFromData(data).use { codec ->
                assertEquals(40, codec.size.x)
                assertEquals(80, codec.size.y)
                Bitmap().use { pixels ->
                    assertTrue(pixels.allocN32Pixels(40, 80))
                    codec.readPixels(pixels)
                    assertColorNear(0xff0000ff.toInt(), pixels.getColor(10, 20))
                    assertColorNear(0xffff0000.toInt(), pixels.getColor(30, 20))
                    assertColorNear(0xffffff00.toInt(), pixels.getColor(10, 60))
                    assertColorNear(0xff00ff00.toInt(), pixels.getColor(30, 60))
                }
            }
        }
    }

    @Test
    fun realSkiaRejectsCorruptAndEmptyEncodedInput() {
        assertFailsWith<Exception> { encodeSampleImage(byteArrayOf(), circleCrop = true) }
        assertFailsWith<Exception> { encodeSampleImage(byteArrayOf(1, 2, 3, 4), circleCrop = false) }
    }

    @Test
    fun validPngHeaderWithExcessiveDimensionsIsRejectedBeforePixelDecode() {
        val bytes = solidPng(2, 2)
        // Rewrite IHDR plus its CRC, leaving bounded encoded pixel bytes. Metadata is valid;
        // attempting to decode it as 20 million pixels would be forbidden by the policy.
        fun writeInt(offset: Int, value: Int) {
            for (index in 0..3) bytes[offset + index] = (value ushr (24 - 8 * index)).toByte()
        }
        writeInt(16, 5000)
        writeInt(20, 4000)
        val crc = CRC32().apply { update(bytes, 12, 17) }.value.toInt()
        writeInt(29, crc)
        assertFailsWith<SampleImageException> { encodeSampleImage(bytes, circleCrop = true) }
    }

    @Test
    fun previewRequestsBoundDecodeSizeAndDoNotRetainOffscreenImagesInGlobalCaches() = runBlocking {
        val bytes = byteArrayOf(1, 2, 3)
        val request = sampleImagePreviewRequest(PlatformContext.INSTANCE, bytes)
        assertTrue(request.data === bytes)
        assertEquals(Size(IMAGE_OUTPUT_EDGE, IMAGE_OUTPUT_EDGE), request.sizeResolver.size())
        assertEquals(CachePolicy.DISABLED, request.memoryCachePolicy)
        assertEquals(CachePolicy.DISABLED, request.diskCachePolicy)
    }

    @Test
    fun realUnsupportedEncoderFailureClosesOutputAndAllowsTheNextImage() {
        val source = solidPng(20, 10)
        var failedOutput: Image? = null
        assertFailsWith<SampleImageException> {
            encodeSampleImage(source, circleCrop = true) { image ->
                failedOutput = image
                image.encodeToData(EncodedImageFormat.GIF)
            }
        }
        assertTrue(checkNotNull(failedOutput).isClosed)
        assertTrue(encodeSampleImage(source, circleCrop = false).isNotEmpty())
    }

    @Test
    fun hundredsOfQueuedImagesDoNotOpenBeforeTheirSinglePermit() = runBlocking {
        val queue = SampleImageWorkQueue(Dispatchers.Unconfined)
        val release = CompletableDeferred<Unit>()
        var active = 0
        var maximumActive = 0
        var opened = 0
        val jobs = List(300) { index ->
            launch(start = CoroutineStart.UNDISPATCHED) {
                queue.run {
                    active++
                    maximumActive = maxOf(maximumActive, active)
                    opened++
                    try {
                        if (index == 0) release.await()
                        yield()
                    } finally {
                        active--
                    }
                }
            }
        }
        assertEquals(1, opened)
        jobs[150].cancelAndJoin()
        release.complete(Unit)
        jobs.forEach { it.join() }
        assertEquals(299, opened)
        assertEquals(1, maximumActive)
        assertEquals(0, active)
    }

}

private fun solidPng(
    width: Int,
    height: Int,
    format: EncodedImageFormat = EncodedImageFormat.PNG,
    draw: (Bitmap) -> Unit = {},
): ByteArray = Bitmap().use { bitmap ->
    check(bitmap.allocN32Pixels(width, height))
    bitmap.erase(0xff336699.toInt())
    draw(bitmap)
    Image.makeFromBitmap(bitmap).use { image ->
        checkNotNull(image.encodeToData(format)).use { it.bytes }
    }
}

private fun assertColorNear(expected: Int, actual: Int) {
    assertEquals(255, actual ushr 24)
    for (shift in listOf(16, 8, 0)) {
        val difference = kotlin.math.abs(((expected ushr shift) and 255) - ((actual ushr shift) and 255))
        assertTrue(difference <= 25, "Color channel differs: expected=$expected actual=$actual")
    }
}
