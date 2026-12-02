// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
package io.github.apdelrahman1911.nativecmpkit.cupertino.icons

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.apdelrahman1911.nativecmpkit.nativecmpkit_cupertino_icons.generated.resources.Res
import io.github.apdelrahman1911.nativecmpkit.nativecmpkit_cupertino_icons.generated.resources.sf_symbols
import org.jetbrains.compose.resources.Font

/**
 * Displays a Cupertino-style icon from the bundled MIT-licensed Flutter
 * CupertinoIcons font. This font is not Apple's SF Symbols font.
 *
 * Use [CupertinoIcons] constants for the [iconCode] parameter:
 * ```kotlin
 * CupertinoIcon(CupertinoIcons.house)
 * CupertinoIcon(CupertinoIcons.heartFill, tint = Color.Red)
 * ```
 *
 * @param iconCode The Unicode codepoint from [CupertinoIcons].
 * @param modifier Modifier to be applied to the icon.
 * @param size The size of the icon. Default is 24.dp.
 * @param tint The color to tint the icon. Default is [LocalContentColor].
 * @param contentDescription Accessibility description; null makes the glyph
 * decorative. Private-use glyph text is never an accessibility label.
 */
@Composable
fun CupertinoIcon(
    iconCode: Int,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = LocalContentColor.current,
    contentDescription: String? = null,
) {
    val fontFamily = rememberCupertinoIconsFontFamily()
    val density = LocalDensity.current
    val fontSize = with(density) { size.toSp() }
    val iconChar = remember(iconCode) { Char(iconCode).toString() }

    val semanticsModifier = Modifier.clearAndSetSemantics {
        if (contentDescription != null) {
            this.contentDescription = contentDescription
            this.role = Role.Image
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .then(semanticsModifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = iconChar,
            // The unmerged tree still sees the child of a semantics-clearing Box.
            modifier = Modifier.clearAndSetSemantics {},
            style = TextStyle(
                fontFamily = fontFamily,
                fontSize = fontSize,
                lineHeight = fontSize,
                color = tint,
                textAlign = TextAlign.Center,
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.Both,
                ),
            ),
        )
    }
}

@Composable
private fun rememberCupertinoIconsFontFamily(): FontFamily {
    val font = Font(Res.font.sf_symbols)
    return remember(font) { FontFamily(font) }
}
