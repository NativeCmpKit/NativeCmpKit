// SPDX-License-Identifier: Apache-2.0
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.cupertino.icons

import io.github.apdelrahman1911.nativecmpkit.sf.symbols.SFSymbol
import io.github.apdelrahman1911.nativecmpkit.sf.symbols.SFSymbolAvailability
import io.github.apdelrahman1911.nativecmpkit.sf.symbols.resolveSystemImage
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.get
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextGetData
import platform.CoreGraphics.CGColorSpaceCreateWithName
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextClearRect
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Big
import platform.CoreGraphics.kCGColorSpaceSRGB
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSThread
import platform.UIKit.UIAccessibilityTraitButton
import platform.UIKit.UIButton
import platform.UIKit.UIButtonTypeCustom
import platform.UIKit.UIColor
import platform.UIKit.UIControlStateNormal
import platform.UIKit.UIImage
import platform.UIKit.UIImageRenderingMode
import platform.UIKit.UIGraphicsPopContext
import platform.UIKit.UIGraphicsPushContext
import platform.UIKit.accessibilityLabel
import platform.UIKit.accessibilityTraits
import platform.UIKit.isAccessibilityElement
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SFSymbolRuntimeTest {
    @Test
    fun generatedIntroductionVersionsMatchUIKitOnThisSimulator() {
        val (major, minor) = NSProcessInfo.processInfo.operatingSystemVersion.useContents {
            majorVersion.toInt() to minorVersion.toInt()
        }
        val symbols = listOf(
            SFSymbol.checkmark to SFSymbolAvailability.Known(13, 0),
            SFSymbol.questionmarkCircle to SFSymbolAvailability.Known(13, 0),
            SFSymbol.zipperPage to SFSymbolAvailability.Known(18, 0),
            SFSymbol._1Calendar to SFSymbolAvailability.Known(26, 0),
        )
        for ((name, introduction) in symbols) {
            val metadata = SFSymbol.metadata(name)
            assertEquals(introduction, metadata.availability, name)
            assertEquals(metadata.availability.isAvailableOn(major, minor),
                UIImage.systemImageNamed(name) != null, "$name on iOS $major.$minor")
        }
    }

    @Test
    fun renamedSymbolUsesTheCatalogueAliasWhenThePrimaryIsMissing() {
        val name = SFSymbol.pointerArrow
        val metadata = SFSymbol.metadata(name)
        assertEquals(SFSymbolAvailability.Known(26, 0), metadata.availability)
        assertEquals("cursorarrow", metadata.fallbackNames.first())
        val expected = UIImage.systemImageNamed(name) ?: UIImage.systemImageNamed("cursorarrow")
        assertTrue(assertNotNull(expected).isEqual(assertNotNull(resolveSystemImage(name, null))))
    }

    @Test
    fun missingNamesHonorExplicitDefaultAndNullableFallbacks() {
        assertEquals(SFSymbolAvailability.Unknown, SFSymbol.metadata(missing).availability)
        assertNull(UIImage.systemImageNamed(missing))
        assertNull(resolveSystemImage(missing, null))
        assertImage(SFSymbol.checkmark, resolveSystemImage(missing, SFSymbol.checkmark))
        assertImage(SFSymbol.questionmarkCircle, resolveSystemImage(missing))
        assertImage(SFSymbol.questionmarkCircle, resolveSystemImage(missing, "nativecmpkit.test.missing.fallback"))

        val newer = SFSymbol._1Calendar
        assertTrue(SFSymbol.metadata(newer).fallbackNames.isEmpty())
        val primary = UIImage.systemImageNamed(newer)
        if (primary == null) {
            assertNull(resolveSystemImage(newer, null))
            assertImage(SFSymbol.checkmark, resolveSystemImage(newer, SFSymbol.checkmark))
        } else {
            assertTrue(primary.isEqual(assertNotNull(resolveSystemImage(newer, SFSymbol.checkmark))))
        }
    }

    @Test
    fun primaryAndFallbackDrawCenteredWithTintAndKeepTheActionLabel() {
        assertTrue(NSThread.isMainThread)
        // This UIKit consumer owns its action label independently of the resolved image.
        val button = UIButton.buttonWithType(UIButtonTypeCustom)
        button.isAccessibilityElement = true
        button.accessibilityLabel = "Confirm selection"
        button.accessibilityTraits = UIAccessibilityTraitButton
        button.tintColor = UIColor.redColor
        fun render(name: String, fallback: String?): ByteArray {
            button.setImage(resolveSystemImage(name, fallback), forState = UIControlStateNormal)
            assertTrue(button.isAccessibilityElement)
            assertEquals("Confirm selection", button.accessibilityLabel)
            assertTrue(button.accessibilityTraits and UIAccessibilityTraitButton != 0UL)
            return draw(button.imageForState(UIControlStateNormal), assertNotNull(button.tintColor))
        }

        val primary = render(SFSymbol.checkmark, SFSymbol.questionmarkCircle)
        val fallback = render(missing, SFSymbol.checkmark)
        assertContentEquals(primary, fallback)
        val baseline = render(missing, SFSymbol.questionmarkCircle)
        assertFalse(primary.contentEquals(baseline), "Distinct glyphs must produce distinct pixels")

        for (pixels in listOf(primary, baseline)) {
            val ink = (0 until side * side).filter { (pixels[it * 4 + 3].toInt() and 255) > 127 }
            assertTrue(ink.size > 20, "The resolved symbol must draw visible ink")
            assertTrue(ink.all { pixel ->
                val offset = pixel * 4
                (pixels[offset].toInt() and 255) > 127 &&
                    (pixels[offset + 1].toInt() and 255) < 5 && (pixels[offset + 2].toInt() and 255) < 5
            }, "The glyph must use the consumer's red tint")
            assertTrue(ink.all { it % side in 10 until side - 10 && it / side in 10 until side - 10 })
            assertTrue(ink.minOf { it % side } < side / 2 && ink.maxOf { it % side } >= side / 2)
            assertTrue(ink.minOf { it / side } < side / 2 && ink.maxOf { it / side } >= side / 2)
        }
        assertTrue(render(missing, null).all { it == 0.toByte() })
    }

    private fun assertImage(name: String, actual: UIImage?) {
        assertTrue(assertNotNull(UIImage.systemImageNamed(name), name).isEqual(assertNotNull(actual)), name)
    }

    private fun draw(image: UIImage?, tint: UIColor): ByteArray {
        val colorSpace = assertNotNull(CGColorSpaceCreateWithName(kCGColorSpaceSRGB))
        try {
            val context = assertNotNull(CGBitmapContextCreate(null, side.toULong(), side.toULong(), 8u,
                (side * 4).toULong(), colorSpace,
                CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value or kCGBitmapByteOrder32Big))
            try {
                CGContextClearRect(context, CGRectMake(0.0, 0.0, side.toDouble(), side.toDouble()))
                if (image != null) {
                    val rect = image.size.useContents {
                        assertTrue(width > 0 && height > 0)
                        val scale = 36.0 / maxOf(width, height)
                        val w = width * scale
                        val h = height * scale
                        CGRectMake((side - w) / 2, (side - h) / 2, w, h)
                    }
                    UIGraphicsPushContext(context)
                    try {
                        image.imageWithTintColor(tint, UIImageRenderingMode.UIImageRenderingModeAlwaysOriginal)
                            .drawInRect(rect)
                    } finally {
                        UIGraphicsPopContext()
                    }
                }
                val bytes = assertNotNull(CGBitmapContextGetData(context)).reinterpret<UByteVar>()
                return ByteArray(side * side * 4) { bytes[it].toByte() }
            } finally {
                CGContextRelease(context)
            }
        } finally {
            CGColorSpaceRelease(colorSpace)
        }
    }

    private companion object {
        const val missing = "nativecmpkit.test.missing.symbol"
        const val side = 64
    }
}
