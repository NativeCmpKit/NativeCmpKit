// SPDX-License-Identifier: Apache-2.0
package io.github.nativra.ui.progress

import kotlin.test.Test
import kotlin.test.assertEquals

class AdaptiveCircularProgressIndicatorTest {
    @Test
    fun sanitizeProgressFractionClampsNonFiniteAndOutOfBoundsValues() {
        assertEquals(0f, sanitizeProgressFraction(Float.NaN))
        assertEquals(0f, sanitizeProgressFraction(Float.NEGATIVE_INFINITY))
        assertEquals(0f, sanitizeProgressFraction(-0.5f))
        assertEquals(0f, sanitizeProgressFraction(0f))
        assertEquals(0.42f, sanitizeProgressFraction(0.42f))
        assertEquals(1f, sanitizeProgressFraction(1f))
        assertEquals(1f, sanitizeProgressFraction(1.75f))
        assertEquals(1f, sanitizeProgressFraction(Float.POSITIVE_INFINITY))
    }
}
