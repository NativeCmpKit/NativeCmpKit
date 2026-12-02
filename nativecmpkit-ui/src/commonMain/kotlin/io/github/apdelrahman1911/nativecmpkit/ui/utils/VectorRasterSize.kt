package io.github.apdelrahman1911.nativecmpkit.ui.utils

import kotlin.math.roundToInt

/** Validates the requested dimensions before conversion or allocation. */
internal fun vectorRasterSize(width: Float, height: Float, density: Float): Pair<Int, Int>? {
    if (!density.isFinite() || density <= 0f) return null
    val pixelWidth = width.toDouble() * density
    val pixelHeight = height.toDouble() * density
    if (!pixelWidth.isFinite() || !pixelHeight.isFinite() ||
        pixelWidth <= 0.0 || pixelHeight <= 0.0 ||
        pixelWidth > Int.MAX_VALUE || pixelHeight > Int.MAX_VALUE
    ) return null

    val rasterWidth = pixelWidth.roundToInt().coerceAtLeast(1)
    val rasterHeight = pixelHeight.roundToInt().coerceAtLeast(1)
    return if (validRasterSize(rasterWidth, rasterHeight)) rasterWidth to rasterHeight else null
}
