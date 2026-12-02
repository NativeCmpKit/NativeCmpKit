package io.github.apdelrahman1911.nativecmpkit.ui.utils

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VectorRasterSizeTest {
    @Test
    fun normalDimensionsRoundToTheNearestPixel() {
        assertEquals(48 to 32, vectorRasterSize(24f, 16f, 2f))
        assertEquals(4 to 6, vectorRasterSize(1.9f, 2.9f, 2f))
    }

    @Test
    fun emptyAndNegativeDimensionsAreRejected() {
        for (invalid in listOf(0f, -1f)) {
            assertNull(vectorRasterSize(invalid, 4f, 1f), "width=$invalid")
            assertNull(vectorRasterSize(4f, invalid, 1f), "height=$invalid")
        }
    }

    @Test
    fun positiveSubpixelDimensionsKeepOnePixelPerAxis() {
        assertEquals(1 to 1, vectorRasterSize(0.25f, 0.25f, 1f))
    }

    @Test
    fun nonFiniteDimensionsAndInvalidDensityAreRejected() {
        for (invalid in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            assertNull(vectorRasterSize(invalid, 4f, 1f))
            assertNull(vectorRasterSize(4f, invalid, 1f))
        }
        for (invalid in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertNull(vectorRasterSize(4f, 4f, invalid))
        }
    }

    @Test
    fun floatOverflowIntClampingAndHugePixelBuffersAreRejected() {
        assertNull(vectorRasterSize(Float.MAX_VALUE, 1f, 2f))
        assertNull(vectorRasterSize(1f, Float.MAX_VALUE, 2f))
        assertNull(vectorRasterSize(Int.MAX_VALUE.toFloat(), 1f, 1f))
        assertNull(vectorRasterSize(1f, Int.MAX_VALUE.toFloat(), 1f))
        assertNull(vectorRasterSize(65_536f, 8_192f, 1f))
        assertNull(vectorRasterSize(8_192f, 65_536f, 1f))
    }
}
