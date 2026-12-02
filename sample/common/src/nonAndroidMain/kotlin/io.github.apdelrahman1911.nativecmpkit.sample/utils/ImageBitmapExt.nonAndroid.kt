// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
package io.github.apdelrahman1911.nativecmpkit.sample.utils

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.EncodedOrigin
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.RRect
import org.jetbrains.skia.impl.Managed

actual fun ImageBitmap.toByteArray(): ByteArray {
    val image = Image.makeFromBitmap(asSkiaBitmap())
    try {
        val data = checkNotNull(image.encodeToData(EncodedImageFormat.PNG, 100)) { "PNG encoding failed" }
        try {
            return data.bytes
        } finally {
            data.close()
        }
    } finally {
        image.close()
    }
}

internal actual fun ByteArray.decodeSampleImage(): ImageBitmap {
    require(size <= MAX_SAMPLE_IMAGE_BYTES) { "The selected image exceeds the 8 MiB demo limit" }
    val data = Data.makeFromBytes(this)
    try {
        val codec = Codec.makeFromData(data)
        try {
            validateSampleImageDimensions(codec.width, codec.height)
            val bitmap = Bitmap()
            var delivered = false
            try {
                // Use fixed 32-bit software pixels rather than decoder-selected large/HDR formats.
                check(bitmap.allocN32Pixels(codec.width, codec.height)) { "Image pixel allocation failed" }
                codec.readPixels(bitmap)
                return bitmap.asComposeImageBitmap().also { delivered = true }
            } finally {
                if (!delivered) bitmap.close()
            }
        } finally {
            codec.close()
        }
    } finally {
        data.close()
    }
}

internal actual fun ImageBitmap.releaseSampleBitmap() {
    asSkiaBitmap().close()
}

/** Each native allocation is closed even when decoding/drawing/encoding throws. */
private inline fun <T : Managed, R> T.withOwnedSkia(block: (T) -> R): R =
    try { block(this) } finally { close() }

internal actual fun encodeSampleImage(bytes: ByteArray, circleCrop: Boolean): ByteArray =
    encodeSampleImage(bytes, circleCrop) { image -> image.encodeToData(EncodedImageFormat.PNG) }

internal fun encodeSampleImage(
    bytes: ByteArray,
    circleCrop: Boolean,
    encode: (Image) -> Data?,
): ByteArray {
    require(bytes.size <= MAX_SAMPLE_IMAGE_BYTES) { "The selected image exceeds the 8 MiB demo limit" }
    return Data.makeFromBytes(bytes).withOwnedSkia { data ->
        Codec.makeFromData(data).withOwnedSkia { codec ->
            // size reads dimensions without creating an owned color-space wrapper.
            val size = codec.size
            val width = size.x
            val height = size.y
            requireSampleImageDimensions(width, height)
            Bitmap().withOwnedSkia { source ->
                // Force four-byte pixels rather than accepting an HDR/float format from metadata.
                if (!source.allocPixels(ImageInfo.makeN32Premul(width, height))) {
                    throw SampleImageException("The image could not be allocated.")
                }
                codec.readPixels(source)
                val orientation = when (codec.encodedOrigin) {
                    EncodedOrigin.TOP_RIGHT -> 2
                    EncodedOrigin.BOTTOM_RIGHT -> 3
                    EncodedOrigin.BOTTOM_LEFT -> 4
                    EncodedOrigin.LEFT_TOP -> 5
                    EncodedOrigin.RIGHT_TOP -> 6
                    EncodedOrigin.RIGHT_BOTTOM -> 7
                    EncodedOrigin.LEFT_BOTTOM -> 8
                    else -> 1
                }
                val plan = sampleImageRenderPlan(width, height, orientation, circleCrop)
                val outputWidth = plan.width
                val outputHeight = plan.height
                Bitmap().withOwnedSkia { output ->
                    if (!output.allocN32Pixels(outputWidth, outputHeight)) {
                        throw SampleImageException("The export could not be allocated.")
                    }
                    output.erase(0)
                    Canvas(output).withOwnedSkia { canvas ->
                        if (circleCrop) canvas.clipRRect(
                            RRect.makeOvalXYWH(0f, 0f, outputWidth.toFloat(), outputHeight.toFloat()), true,
                        )
                        Image.makeFromBitmap(source).withOwnedSkia { image ->
                            val values = plan.matrix
                            canvas.concat(Matrix33(values[0], values[1], values[2], values[3], values[4], values[5], values[6], values[7], values[8]))
                            canvas.drawImage(image, 0f, 0f)
                        }
                    }
                    Image.makeFromBitmap(output).withOwnedSkia { image ->
                        val encoded = try {
                            encode(image)
                        } catch (failure: RuntimeException) {
                            throw SampleImageException("The image could not be encoded.", failure)
                        } ?: throw SampleImageException("The image could not be encoded.")
                        encoded.withOwnedSkia { it.bytes }
                    }
                }
            }
        }
    }
}
