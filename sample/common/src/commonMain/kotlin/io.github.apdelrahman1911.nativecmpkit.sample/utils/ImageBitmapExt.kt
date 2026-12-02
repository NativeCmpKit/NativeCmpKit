// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
package io.github.apdelrahman1911.nativecmpkit.sample.utils

import androidx.compose.ui.graphics.ImageBitmap

/** Encodes a PNG without taking ownership of the caller's bitmap; fails on encoding errors. */
expect fun ImageBitmap.toByteArray(): ByteArray

internal const val MAX_SAMPLE_IMAGE_BYTES = 8 * 1024 * 1024
internal const val MAX_SAMPLE_IMAGE_PIXELS = 8_000_000L
internal const val MAX_SAMPLE_IMAGE_DIMENSION = 4096
internal const val SAMPLE_AVATAR_SIZE = 512

/** Check decoder header dimensions before allocating pixel storage, using non-overflowing arithmetic. */
internal fun validateSampleImageDimensions(width: Int, height: Int) {
    require(width > 0 && height > 0) { "The selected file is not a decodable image" }
    require(width <= MAX_SAMPLE_IMAGE_DIMENSION && height <= MAX_SAMPLE_IMAGE_DIMENSION &&
        width.toLong() * height.toLong() <= MAX_SAMPLE_IMAGE_PIXELS
    ) { "This demo accepts images up to 8 megapixels and 4096 pixels per side" }
}

/**
 * Header-checks before full decode. Returns a privately owned software bitmap;
 * the sample must call [releaseSampleBitmap] after its synchronous work completes.
 */
internal expect fun ByteArray.decodeSampleImage(): ImageBitmap

/** Only for bitmaps privately allocated by this sample, never an AsyncImage/Coil-owned bitmap. */
internal expect fun ImageBitmap.releaseSampleBitmap()

internal const val MAX_IMAGE_PIXELS = 4_000_000L
internal const val IMAGE_OUTPUT_EDGE = 512
internal const val MAX_PICKED_IMAGES = 200

internal class SampleImageException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Validate metadata before allocating decoded pixels; multiply as Long to avoid overflow. */
internal fun requireSampleImageDimensions(width: Int, height: Int) {
    if (width <= 0 || height <= 0) {
        throw SampleImageException("The image is empty or its dimensions cannot be read.")
    }
    if (width > MAX_SAMPLE_IMAGE_DIMENSION || height > MAX_SAMPLE_IMAGE_DIMENSION ||
        width.toLong() * height.toLong() > MAX_IMAGE_PIXELS) {
        throw SampleImageException("Choose an image with at most 4 million pixels and 4096 pixels per side.")
    }
}

/** Decode one frame, render at most 512 x 512 pixels, encode PNG, and release owned resources. */
internal expect fun encodeSampleImage(bytes: ByteArray, circleCrop: Boolean): ByteArray

/** Row-major source-to-output transform, including EXIF orientation and a centered crop. */
internal data class SampleImageRenderPlan(val width: Int, val height: Int, val matrix: FloatArray)

internal fun sampleImageRenderPlan(
    width: Int,
    height: Int,
    orientation: Int,
    circleCrop: Boolean,
): SampleImageRenderPlan {
    requireSampleImageDimensions(width, height)
    val swapped = orientation in 5..8
    val uprightWidth = if (swapped) height else width
    val uprightHeight = if (swapped) width else height
    val cropWidth = if (circleCrop) minOf(uprightWidth, uprightHeight) else uprightWidth
    val cropHeight = if (circleCrop) cropWidth else uprightHeight
    val scale = minOf(1.0, IMAGE_OUTPUT_EDGE.toDouble() / maxOf(cropWidth, cropHeight))
    val outputWidth = maxOf(1, (cropWidth * scale).toInt())
    val outputHeight = maxOf(1, (cropHeight * scale).toInt())
    val scaleX = outputWidth.toFloat() / cropWidth
    val scaleY = outputHeight.toFloat() / cropHeight
    val cropLeft = (uprightWidth - cropWidth) / 2f
    val cropTop = (uprightHeight - cropHeight) / 2f
    val sourceWidth = width.toFloat()
    val sourceHeight = height.toFloat()
    val affine = when (orientation) {
        2 -> floatArrayOf(-1f, 0f, sourceWidth, 0f, 1f, 0f)
        3 -> floatArrayOf(-1f, 0f, sourceWidth, 0f, -1f, sourceHeight)
        4 -> floatArrayOf(1f, 0f, 0f, 0f, -1f, sourceHeight)
        5 -> floatArrayOf(0f, 1f, 0f, 1f, 0f, 0f)
        6 -> floatArrayOf(0f, -1f, sourceHeight, 1f, 0f, 0f)
        7 -> floatArrayOf(0f, -1f, sourceHeight, -1f, 0f, sourceWidth)
        8 -> floatArrayOf(0f, 1f, 0f, -1f, 0f, sourceWidth)
        else -> floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f)
    }
    return SampleImageRenderPlan(outputWidth, outputHeight, floatArrayOf(
        scaleX * affine[0], scaleX * affine[1], scaleX * (affine[2] - cropLeft),
        scaleY * affine[3], scaleY * affine[4], scaleY * (affine[5] - cropTop),
        0f, 0f, 1f,
    ))
}
