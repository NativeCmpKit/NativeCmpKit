package io.github.apdelrahman1911.nativecmpkit.sample.utils

import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SampleImageRenderPlanTest {
    @Test
    fun decodedPixelBudgetAcceptsItsBoundaryAndRejectsOverflowingDimensions() {
        requireSampleImageDimensions(2000, 2000)
        requireSampleImageDimensions(1, 4096)
        assertFailsWith<SampleImageException> { requireSampleImageDimensions(1, 4097) }
        assertFailsWith<SampleImageException> { requireSampleImageDimensions(2001, 2000) }
        assertFailsWith<SampleImageException> { requireSampleImageDimensions(Int.MAX_VALUE, Int.MAX_VALUE) }
    }

    @Test
    fun invalidMetadataIsRejectedByThePixelBudget() {
        for ((width, height) in listOf(0 to 1, 1 to 0, -1 to 1, 1 to -1)) {
            assertFailsWith<SampleImageException> { requireSampleImageDimensions(width, height) }
        }
    }

    @Test
    fun everyExifOrientationMapsSourceCornersIntoTheUprightOutput() {
        for (orientation in 1..8) {
            val plan = sampleImageRenderPlan(80, 40, orientation, circleCrop = false)
            assertEquals(if (orientation in 5..8) 40 else 80, plan.width)
            assertEquals(if (orientation in 5..8) 80 else 40, plan.height)
            val corners = listOf(0f to 0f, 80f to 0f, 0f to 40f, 80f to 40f).map { (x, y) ->
                val m = plan.matrix
                (m[0] * x + m[1] * y + m[2]) to (m[3] * x + m[4] * y + m[5])
            }
            val expectedOrigin = when (orientation) {
                2 -> 80f to 0f
                3 -> 80f to 40f
                4 -> 0f to 40f
                6 -> 40f to 0f
                7 -> 40f to 80f
                8 -> 0f to 80f
                else -> 0f to 0f
            }
            assertEquals(expectedOrigin, corners.first())
            assertEquals(setOf(0f to 0f, plan.width.toFloat() to 0f,
                0f to plan.height.toFloat(), plan.width.toFloat() to plan.height.toFloat()), corners.toSet())
        }
        val cropped = sampleImageRenderPlan(1200, 600, 6, circleCrop = true)
        assertEquals(512, cropped.width)
        assertEquals(512, cropped.height)
        assertTrue(cropped.matrix.all { it.isFinite() })
    }

}
