// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.ui.navigation

import kotlin.math.abs

internal fun shouldReportNativeBarHeight(fitted: Double, lastReported: Double): Boolean =
    fitted.isFinite() && fitted > 0.0 && abs(fitted - lastReported) >= 0.01
