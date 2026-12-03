package io.github.apdelrahman1911.nativecmpkit.permissions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

class OtpCodeParserTest {
    private val parser = OtpCodeParser()

    @Test fun acceptsBothOrdersAndRetainsLeadingZeroes() {
        assertEquals("041279", parser.parse("Your verification code is 041279."))
        assertEquals("123456", parser.parse("123456 is your Example one-time code."))
        assertEquals("0047", parser.parse(" 0047 "))
    }

    @Test fun rejectsOtherKindsOfCodeInEitherOrder() {
        assertNull(parser.parse("Your postal code is 90210"))
        val labels = listOf("zip", "area", "country", "promo", "coupon", "discount", "referral",
            "product", "order", "color", "error", "status")
        for (label in labels) {
            assertNull(parser.parse("Your $label code is 90210"), label)
            assertNull(parser.parse("90210 is your $label code"), label)
        }
        assertEquals("123456", parser.parse("Postal code: 90210. OTP: 123456."))
        assertEquals("123456", parser.parse("Your OTP is 123456 and your postal code is 90210."))
    }

    @Test fun acceptsCodesInParenthesesBracketsAndQuotes() {
        assertEquals("123456", parser.parse("(123456)"))
        assertEquals("123456", parser.parse("[123456]"))
        assertEquals("123456", parser.parse("\"123456\""))
        assertEquals("123456", parser.parse("Your verification code is (123456)"))
        assertEquals("123456", parser.parse("Your verification code is [123456]"))
        assertEquals("123456", parser.parse("Your verification code is \"123456\""))
        assertEquals("123456", parser.parse("‘123456’ is your one-time code"))
        assertEquals("123456", parser.parse("Code: 123-456"))
        assertEquals("123456", parser.parse("OTP:123456"))
        assertEquals("123456", parser.parse("Code=(123456)"))
        assertEquals("123456", parser.parse("Your verification code is 123-456."))
        assertEquals("654321", parser.parse("OTP: 333333\r@example.com #654321"))
        assertNull(parser.parse("Postal code: 123-456"))
        assertNull(parser.parse("Order 123-456"))
        assertNull(parser.parse("Code: 555-0123"))
        assertNull(parser.parse("Code: 1234, USD"))
        assertNull(parser.parse("Code: 1234     USD"))
        assertNull(parser.parse("Code: 1234     %"))
        assertNull(parser.parse("Code: 1234 , USD"))
        assertNull(parser.parse("Code: 1234  : %"))
        assertNull(parser.parse("Code: 1234., EUR"))
        assertEquals("1234", parser.parse("Your verification code is 1234...\n\nUSD accounts only."))
        assertEquals("1234", parser.parse("Your verification code is 1234.\nUSD accounts only."))
    }

    @Test fun rejectsCurrencyAndPercentBeyondTheKeywordContextWindow() {
        for (gap in 79..81) {
            for (suffix in listOf("USD", "%")) {
                assertNull(parser.parse("Code: 1234" + " ".repeat(gap) + suffix), "$gap spaces before $suffix")
            }
        }
        assertNull(parser.parse("Code: 1234" + " ".repeat(200) + "EUR"))
    }

    @Test fun stopsTheCurrencyScanAtLineAndPunctuationBoundaries() {
        for (lineBreak in listOf("\n", "\r", "\r\n")) {
            val message = "Your verification code is 1234" + " ".repeat(85) + lineBreak + "USD accounts only."
            assertEquals("1234", parser.parse(message))
        }
        assertEquals("1234", parser.parse("Code: 1234.. USD"))
        assertEquals("1234", parser.parse("Code: 1234,;: %"))
        assertEquals("1234", parser.parse("Your verification code is 1234 USD_only."))
    }

    @Test fun longMessagesParseInLinearTimeWithoutBacktrackingStalls() {
        val longToken = "a".repeat(20_000)
        val longWords = "hello ".repeat(3_500) + "Verification code: 482910"
        val start = TimeSource.Monotonic.markNow()
        assertNull(parser.parse(longToken))
        assertEquals("482910", parser.parse(longWords))
        assertNull(parser.parse("Code: 1234" + " ".repeat(20_000) + "EUR"))
        assertTrue(start.elapsedNow() < 500.milliseconds, "Long OTP parsing took ${start.elapsedNow()}")
    }

    @Test fun respectsLengthAndCodeMode() {
        assertEquals("AB12", OtpCodeParser(4..4, OtpCodeMode.Alphanumeric).parse("OTP: AB12"))
        assertNull(parser.parse("OTP: AB12"))
        assertNull(parser.parse("OTP: 123"))
        assertNull(parser.parse("OTP: 123456789"))
        assertNull(OtpCodeParser(mode = OtpCodeMode.Alphanumeric).parse("OTP: ABCD"))
        assertFailsWith<IllegalArgumentException> { OtpCodeParser(8..4) }
        assertFailsWith<IllegalArgumentException> { OtpRetrievalRequest(timeoutMillis = 0) }
    }

    @Test fun excludesDatesAmountsLinksAndUnlabelledReferences() {
        listOf(
            "Verification code: 2026-12-03",
            "Verification code: 03/12/2026",
            "Verification code: 1234.99",
            "Verification code: $1234",
            "Verification code: 1234 USD",
            "Verification code: December 3, 2026",
            "Verify at https://example.com/a/1234",
            "Verify at example.com/path/1234",
            "Call +1 234 555 0531",
            "Order ref 1234",
        ).forEach { assertNull(parser.parse(it), it) }
        assertEquals("0471", parser.parse("Invoice: $1234.99. Verification code: 0471."))
    }

    @Test fun rejectsAmbiguityAndAcceptsRepeatedIdenticalCodes() {
        assertNull(parser.parse("OTP: 1234. Verification code: 4321."))
        assertEquals("1234", parser.parse("OTP: 1234. Verification code: 1234."))
    }

    @Test fun requiresRequestedSenderDomainAndKeyword() {
        val filtered = OtpCodeParser(
            senderMatcher = { it == "+15555550100" },
            domainMatcher = { it == "example.com" },
            keywordMatcher = { "Example" in it },
        )
        val sms = "Example verification code: 101010\n@example.com #451278"
        assertEquals("451278", filtered.parse(sms, "+15555550100"))
        assertNull(filtered.parse(sms))
        assertNull(filtered.parse(sms, "+15555550101"))
        assertNull(filtered.parse(sms, "+15555550100", "other.example"))
        assertNull(filtered.parse(sms.removePrefix("Example "), "+15555550100"))
    }

    @Test fun browserCredentialAppliesOnlyVerifiableConditions() {
        val domain = OtpCodeParser(domainMatcher = { it == "example.com" })
        assertEquals(true, domain.acceptsBrowserCredential("111222", "EXAMPLE.COM"))
        assertEquals(false, domain.acceptsBrowserCredential("111222", "other.example"))
        assertEquals(false, OtpCodeParser(senderMatcher = { true }).acceptsBrowserCredential("111222", "example.com"))
        assertEquals(false, OtpCodeParser(keywordMatcher = { true }).acceptsBrowserCredential("111222", "example.com"))
    }

    @Test fun consentedMessagePreservesBodyOnlyOnSuccess() {
        assertEquals(OtpRetrievalResult.Success("1234", "OTP: 1234"), parseOtpResult(parser, "OTP: 1234", null))
        val error = parseOtpResult(parser, "Invoice: 1234", null)
        assertEquals(OtpRetrievalResult.Error("The message did not contain a matching one-time code"), error)
    }
}
