// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
package io.github.apdelrahman1911.nativecmpkit.sample.utils

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.IOException

actual fun ImageBitmap.toByteArray(): ByteArray = ByteArrayOutputStream().use { output ->
    check(asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, output)) {
        "PNG encoding failed"
    }
    output.toByteArray()
}

internal actual fun ByteArray.decodeSampleImage(): ImageBitmap {
    require(size <= MAX_SAMPLE_IMAGE_BYTES) { "The selected image exceeds the 8 MiB demo limit" }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(this, 0, size, bounds)
    validateSampleImageDimensions(bounds.outWidth, bounds.outHeight)
    val bitmap = requireNotNull(BitmapFactory.decodeByteArray(this, 0, size,
        BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })) {
        "The selected file could not be decoded"
    }
    return bitmap.asImageBitmap()
}

internal actual fun ImageBitmap.releaseSampleBitmap() {
    asAndroidBitmap().recycle()
}

internal actual fun encodeSampleImage(bytes: ByteArray, circleCrop: Boolean): ByteArray {
    require(bytes.size <= MAX_SAMPLE_IMAGE_BYTES) { "The selected image exceeds the 8 MiB demo limit" }
    val metadata = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, metadata)
    requireSampleImageDimensions(metadata.outWidth, metadata.outHeight)
    val orientation = try {
        bytes.inputStream().use { stream ->
            ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }
    } catch (_: IOException) {
        // A valid decoder-supported image need not have a supported EXIF container.
        ExifInterface.ORIENTATION_NORMAL
    }
    val source = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
        inScaled = false
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }) ?: throw SampleImageException("The image is corrupt or unsupported.")
    try {
        val plan = sampleImageRenderPlan(source.width, source.height, orientation, circleCrop)
        val output = Bitmap.createBitmap(plan.width, plan.height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(output)
            try {
                if (circleCrop) canvas.clipPath(Path().apply {
                    addOval(RectF(0f, 0f, plan.width.toFloat(), plan.height.toFloat()), Path.Direction.CW)
                })
                val matrix = Matrix().apply { setValues(plan.matrix) }
                canvas.drawBitmap(source, matrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            } finally {
                canvas.setBitmap(null)
            }
            return ByteArrayOutputStream().use { stream ->
                if (!output.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                    throw SampleImageException("The image could not be encoded.")
                }
                stream.toByteArray()
            }
        } finally {
            output.recycle()
        }
    } finally {
        source.recycle()
    }
}
