package io.github.apdelrahman1911.nativecmpkit.ui.navigation

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight

/**
 * Configuration for the iOS UINavigationBar appearance in [AdaptiveTopBar].
 *
 * Color properties default to [Color.Unspecified], which means the native iOS default
 * colors will be used. Only properties explicitly set by the caller are applied.
 *
 * @param prefersLargeTitles Whether the navigation bar should display large titles.
 * @param isTranslucent Whether the navigation bar is translucent.
 * @param titleColor The color of the navigation bar title text. When [Color.Unspecified],
 *   the default iOS title color is used.
 * @param tintColor The tint of the bar button items. When [Color.Unspecified], the original native tint is restored.
 * @param titleTypography The regular title's font. Null keeps the native font.
 * @param largeTitleTypography The large title's font. Null keeps the native font.
 */
@Immutable
data class UIKitNavigationBarConfiguration(
    val prefersLargeTitles: Boolean = false,
    val isTranslucent: Boolean = true,
    val titleColor: Color = Color.Unspecified,
    val tintColor: Color = Color.Unspecified,
    val titleTypography: UIKitNavigationBarTitleTypography? = null,
    val largeTitleTypography: UIKitNavigationBarTitleTypography? = null,
) {
    @Deprecated("Retains the original constructor ABI", level = DeprecationLevel.HIDDEN)
    constructor(
        prefersLargeTitles: Boolean = false,
        isTranslucent: Boolean = true,
        titleColor: Color = Color.Unspecified,
        tintColor: Color = Color.Unspecified,
    ) : this(prefersLargeTitles, isTranslucent, titleColor, tintColor, null, null)

    @Deprecated("Retains the original copy ABI", level = DeprecationLevel.HIDDEN)
    fun copy(
        prefersLargeTitles: Boolean = this.prefersLargeTitles,
        isTranslucent: Boolean = this.isTranslucent,
        titleColor: Color = this.titleColor,
        tintColor: Color = this.tintColor,
    ): UIKitNavigationBarConfiguration =
        copy(prefersLargeTitles, isTranslucent, titleColor, tintColor, titleTypography, largeTitleTypography)
}

/**
 * A UIKit title font for [AdaptiveTopBar] or [AdaptiveNavigationBar].
 *
 * [fontSizePoints] is a fixed UIKit point size. [fontName] is the name of a registered
 * UIKit font face, such as its PostScript name. Register bundled fonts with UIKit
 * before using them here. A null, blank or unknown name uses the system font at
 * the nearest UIKit weight to [fontWeight].
 */
@Immutable
data class UIKitNavigationBarTitleTypography(
    val fontSizePoints: Double,
    val fontWeight: FontWeight = FontWeight.Normal,
    val fontName: String? = null,
) {
    @Deprecated("Retains the original constructor ABI", level = DeprecationLevel.HIDDEN)
    constructor(fontSizePoints: Double, fontWeight: FontWeight = FontWeight.Normal) :
        this(fontSizePoints, fontWeight, null)

    @Deprecated("Retains the original copy ABI", level = DeprecationLevel.HIDDEN)
    fun copy(
        fontSizePoints: Double = this.fontSizePoints,
        fontWeight: FontWeight = this.fontWeight,
    ): UIKitNavigationBarTitleTypography = copy(fontSizePoints, fontWeight, fontName)

    init {
        require(fontSizePoints.isFinite() && fontSizePoints > 0) { "fontSizePoints must be finite and positive" }
    }
}
