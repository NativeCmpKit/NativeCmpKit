package io.github.apdelrahman1911.nativecmpkit.sf.symbols

import io.github.apdelrahman1911.nativecmpkit.ui.utils.isIOSVersionAtLeast
import platform.UIKit.UIImage
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SFSymbolResolverTest {
    @Test
    fun primaryWinsOverFallback() {
        assertSystemImage(SFSymbol.checkmark, resolveSystemImage(SFSymbol.checkmark, SFSymbol._0Circle))
    }

    @Test
    fun missingPrimaryLoadsAliasBeforeExplicitFallback() {
        assertNull(UIImage.systemImageNamed(missing))
        val result = resolveSystemImage(missing, SFSymbol._0Circle) { name ->
            if (name == missing) {
                SFSymbolMetadata(SFSymbolAvailability.Unknown, listOf(secondMissing, SFSymbol.checkmark))
            } else {
                unknownSFSymbolMetadata
            }
        }
        assertSystemImage(SFSymbol.checkmark, result)
    }

    @Test
    fun pointerRenameUsesTheNameSupportedByThisIosRuntime() {
        val newer = SFSymbol.pointerArrow
        val older = "cursorarrow"
        val metadata = SFSymbol.metadata(newer)
        val expected = if (isIOSVersionAtLeast(26)) {
            newer
        } else {
            assertNull(UIImage.systemImageNamed(newer))
            older
        }
        val result = if (metadata.availability == SFSymbolAvailability.Unknown) {
            resolveSystemImage(newer, null) {
                SFSymbolMetadata(SFSymbolAvailability.Known(26, 0), listOf(older))
            }
        } else {
            assertTrue(older in metadata.fallbackNames)
            resolveSystemImage(newer, null)
        }
        assertSystemImage(expected, result)
    }

    @Test
    fun missingPrimaryLoadsExplicitFallback() {
        assertSystemImage(SFSymbol.checkmark, resolveSystemImage(missing, SFSymbol.checkmark))
    }

    @Test
    fun unavailableFallbackUsesBaselineUnlessCallerOptsOut() {
        assertSystemImage(baselineSFSymbol, resolveSystemImage(missing))
        assertSystemImage(baselineSFSymbol, resolveSystemImage(missing, secondMissing))
        assertNull(resolveSystemImage(missing, null))
    }

    private fun assertSystemImage(name: String, result: UIImage?) {
        val expected = assertNotNull(UIImage.systemImageNamed(name), name)
        assertTrue(expected.isEqual(assertNotNull(result)), name)
    }

    private companion object {
        const val missing = "nativecmpkit.test.invalid.symbol"
        const val secondMissing = "nativecmpkit.test.other.invalid.symbol"
    }
}
