@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.ui.utils

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import io.github.apdelrahman1911.nativecmpkit.ui.internal.sameNativeObject
import io.github.apdelrahman1911.nativecmpkit.ui.uikit.UIKitImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ImageVectorConversionOwnershipTest {
    @Test
    fun publicVectorConversionReturnsNullForInvalidDimensionsOrDensity() {
        val vector = leftRectangleVector()
        for (invalid in listOf(0f, -1f, Float.MAX_VALUE, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertNull(UIKitImage.Vector(vector, invalid.dp, 4.dp).toUIImage(1f))
            assertNull(UIKitImage.Vector(vector, 4.dp, invalid.dp).toUIImage(1f))
        }
        for (invalid in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertNull(UIKitImage.Vector(vector, 4.dp, 4.dp).toUIImage(invalid))
        }
    }

    @Test
    fun repeatedNormalVectorConversionsKeepReturningIndependentNativeImages() {
        val vector = UIKitImage.Vector(leftRectangleVector(), 4.dp, 4.dp)
        val first = assertNotNull(vector.toUIImage(2f))
        repeat(12) {
            val image = assertNotNull(vector.toUIImage(2f))
            assertFalse(sameNativeObject(first, image))
            assertEquals(2.0, image.scale)
        }
        assertEquals(2.0, first.scale)
        assertNotNull(first.CGImage)
    }

    @Test
    fun overflowingViewportScaleIsRejectedBeforeNativeAllocation() {
        for (vector in listOf(
            leftRectangleVector(viewportWidth = Float.MIN_VALUE),
            leftRectangleVector(viewportHeight = Float.MIN_VALUE),
        )) {
            assertNull(vector.rasterize(8, 8))
            assertNull(UIKitImage.Vector(vector, 4.dp, 4.dp).toUIImage(2f))
        }
    }

    private fun leftRectangleVector(
        viewportWidth: Float = 4f,
        viewportHeight: Float = 4f,
    ): ImageVector =
        ImageVector.Builder(
            name = "left-rectangle",
            defaultWidth = 4.dp,
            defaultHeight = 4.dp,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(0f, 0f)
                lineTo(2f, 0f)
                lineTo(2f, 4f)
                lineTo(0f, 4f)
                close()
            }
        }.build()
}
