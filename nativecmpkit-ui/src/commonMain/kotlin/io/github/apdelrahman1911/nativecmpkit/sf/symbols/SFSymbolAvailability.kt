package io.github.apdelrahman1911.nativecmpkit.sf.symbols

/** Recorded minimum iOS version for an exact system name. */
sealed interface SFSymbolAvailability {
    data object Unknown : SFSymbolAvailability

    data class Known(val major: Int, val minor: Int) : SFSymbolAvailability {
        init {
            require(major >= 0 && minor >= 0)
        }
    }

    /** Returns null when no minimum is recorded. UIKit determines actual runtime availability. */
    fun isAvailableOn(iosMajor: Int, iosMinor: Int): Boolean? {
        require(iosMajor >= 0 && iosMinor >= 0)
        return when (this) {
            Unknown -> null
            is Known -> iosMajor > major || (iosMajor == major && iosMinor >= minor)
        }
    }
}

/** Availability for a system name and the related Apple names to try after it. */
class SFSymbolMetadata internal constructor(
    val availability: SFSymbolAvailability,
    fallbackNames: List<String>,
) {
    // Return a copy so a caller cannot change the shared catalogue through a mutable cast.
    private val names = fallbackNames.toList()
    val fallbackNames: List<String> get() = names.toList()
}

internal val unknownSFSymbolMetadata = SFSymbolMetadata(SFSymbolAvailability.Unknown, emptyList())
internal const val baselineSFSymbol = SFSymbol.questionmarkCircle

internal fun systemImageCandidates(
    symbol: String,
    fallback: String?,
    metadata: (String) -> SFSymbolMetadata,
): Sequence<String> = sequence {
    yield(symbol)
    yieldAll(metadata(symbol).fallbackNames)
    if (fallback != null) {
        yield(fallback)
        yieldAll(metadata(fallback).fallbackNames)
        yield(baselineSFSymbol)
    }
}.filter(String::isNotBlank).distinct()
