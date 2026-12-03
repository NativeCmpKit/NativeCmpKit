// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.ui.navigation

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NativeBarMeasurementTest {
    @Test fun meaningfulHeightChangesStillReportAfterStableOrInvalidSamples() {
        val settled = 44.0
        for (height in listOf(settled, 44.005, 43.995, 0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertFalse(shouldReportNativeBarHeight(height, settled), "Unexpected report for $height")
        }
        assertTrue(shouldReportNativeBarHeight(96.0, settled))
        assertTrue(shouldReportNativeBarHeight(settled, 96.0))
        assertTrue(shouldReportNativeBarHeight(settled, 0.0))
    }
}
