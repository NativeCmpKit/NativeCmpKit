package io.github.apdelrahman1911.nativecmpkit.sf.symbols

import io.github.apdelrahman1911.nativecmpkit.ui.utils.isIOSVersionAtLeast
import platform.UIKit.UIImage

/**
 * Loads [symbol], its recorded Apple alternatives, [fallback] and its alternatives, then
 * the baseline question-mark symbol. Pass null to stop after the requested symbol's names.
 * Returns null if UIKit cannot load any of the candidates.
 */
fun resolveSystemImage(symbol: String, fallback: String? = baselineSFSymbol): UIImage? =
    resolveSystemImage(symbol, fallback, SFSymbol::metadata)

internal fun resolveSystemImage(
    symbol: String,
    fallback: String?,
    metadata: (String) -> SFSymbolMetadata,
): UIImage? {
    if (!isIOSVersionAtLeast(13)) return null
    return systemImageCandidates(symbol, fallback, metadata).firstNotNullOfOrNull { name ->
        UIImage.systemImageNamed(name)
    }
}
