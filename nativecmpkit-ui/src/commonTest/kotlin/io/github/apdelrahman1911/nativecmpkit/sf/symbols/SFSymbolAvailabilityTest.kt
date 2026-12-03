package io.github.apdelrahman1911.nativecmpkit.sf.symbols

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SFSymbolAvailabilityTest {
    @Test
    fun knownMinimumComparesMajorAndMinorNumerically() {
        val minimum = SFSymbolAvailability.Known(18, 5)
        assertFalse(minimum.isAvailableOn(17, 10)!!)
        assertFalse(minimum.isAvailableOn(18, 4)!!)
        assertTrue(minimum.isAvailableOn(18, 5)!!)
        assertTrue(minimum.isAvailableOn(18, 10)!!)
        assertTrue(minimum.isAvailableOn(26, 0)!!)
    }

    @Test
    fun recordedCoreGlyphsMetadataProvidesVersionsAndAppleFallbacks() {
        assertEquals(SFSymbolAvailability.Known(13, 0), SFSymbol.metadata(SFSymbol._0Circle).availability)
        assertEquals(SFSymbolAvailability.Known(13, 0), SFSymbol.metadata(SFSymbol.checkmark).availability)
        val zipper = SFSymbol.metadata("zipper.page")
        assertEquals(SFSymbolAvailability.Known(18, 0), zipper.availability)
        assertTrue("doc.zipper" in zipper.fallbackNames)
    }

    @Test
    fun unrecordedNamesHaveUnknownAvailability() {
        val metadata = SFSymbol.metadata("nativecmpkit.test.invalid.symbol")
        assertEquals(SFSymbolAvailability.Unknown, metadata.availability)
        assertNull(metadata.availability.isAvailableOn(26, 0))
        assertEquals(emptyList(), metadata.fallbackNames)
    }

    @Test
    fun constantsStillWorkInCompileTimeStringExpressions() {
        assertEquals("0.circle/checkmark", constantString)
    }

    @Test
    fun candidatesKeepAppleAlternativesAheadOfCallerAndBaselineWithoutDuplicates() {
        val metadata = mapOf(
            "preferred" to SFSymbolMetadata(SFSymbolAvailability.Known(26, 0), listOf("oldest", "older")),
            "custom" to SFSymbolMetadata(SFSymbolAvailability.Unknown, listOf("older", "custom.old")),
        )
        val lookup = { name: String -> metadata[name] ?: unknownSFSymbolMetadata }
        assertEquals(
            listOf("preferred", "oldest", "older", "custom", "custom.old", baselineSFSymbol),
            systemImageCandidates("preferred", "custom", lookup).toList(),
        )
        assertEquals(
            listOf("preferred", "oldest", "older"),
            systemImageCandidates("preferred", null, lookup).toList(),
        )
    }

    private companion object {
        const val constantString: String = SFSymbol._0Circle + "/" + SFSymbol.checkmark
    }
}
