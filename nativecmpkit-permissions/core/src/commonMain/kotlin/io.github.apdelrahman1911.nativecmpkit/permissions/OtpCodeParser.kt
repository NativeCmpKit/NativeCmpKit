package io.github.apdelrahman1911.nativecmpkit.permissions

enum class OtpCodeMode { Numeric, Alphanumeric }

/**
 * Extracts one unambiguous code from a message or a standalone code. Alphanumeric
 * codes use ASCII letters and digits and must contain at least one digit.
 *
 * Sender and domain matchers require metadata when specified. An origin footer
 * can supply a domain for text parsing. A footer in raw text is a format signal,
 * and only the browser can attest that a WebOTP credential belongs to its origin.
 */
class OtpCodeParser(
    val codeLength: IntRange = 4..8,
    val mode: OtpCodeMode = OtpCodeMode.Numeric,
    private val senderMatcher: ((String) -> Boolean)? = null,
    private val domainMatcher: ((String) -> Boolean)? = null,
    private val keywordMatcher: ((String) -> Boolean)? = null,
) {
    init {
        require(!codeLength.isEmpty() && codeLength.first > 0) { "Expected a positive OTP length range" }
    }

    fun parse(message: String, sender: String? = null, domain: String? = null): String? {
        val footer = originFooter.matchEntire(message.lineSequence().lastOrNull { it.isNotBlank() }?.trim().orEmpty())
        val origin = domain?.lowercase() ?: footer?.groupValues?.get(1)?.lowercase()
        if (!acceptsMetadata(sender, origin) || keywordMatcher?.invoke(message) == false) return null

        if (footer != null) return footer.groupValues[2].takeIf(::acceptsCode)
        val text = message.trim()
        if (acceptsCode(text)) return text

        val excluded = nonCodeFields.findAll(message).map { it.range }.toList()
        return token.findAll(message)
            .filter { candidate ->
                acceptsCode(candidate.value) &&
                    excluded.none { candidate.range.first <= it.last && candidate.range.last >= it.first } &&
                    hasOtpContext(message, candidate.range)
            }
            .map { it.value }
            .distinct()
            .toList()
            .singleOrNull()
    }

    internal val requiresMessageMetadata: Boolean
        get() = senderMatcher != null || keywordMatcher != null

    /** WebOTP exposes an origin-bound code, with no sender or message body. */
    internal fun acceptsBrowserCredential(code: String, domain: String): Boolean =
        !requiresMessageMetadata && acceptsMetadata(null, domain.lowercase()) && acceptsCode(code)

    private fun acceptsMetadata(sender: String?, domain: String?): Boolean =
        (senderMatcher == null || sender != null && senderMatcher.invoke(sender)) &&
            (domainMatcher == null || domain != null && domainMatcher.invoke(domain))

    private fun acceptsCode(code: String): Boolean =
        code.length in codeLength && code.any { it in '0'..'9' } && code.all {
            it in '0'..'9' || mode == OtpCodeMode.Alphanumeric && (it in 'a'..'z' || it in 'A'..'Z')
        }

    private fun hasOtpContext(message: String, range: IntRange): Boolean {
        val before = message.substring(maxOf(0, range.first - 80), range.first)
        val after = message.substring(range.last + 1, minOf(message.length, range.last + 81))
        if (nonOtpBefore.containsMatchIn(before)) return false
        if (keywordBefore.containsMatchIn(before)) return true
        return !nonOtpAfter.containsMatchIn(after) &&
            (keywordAfter.containsMatchIn(after) || keywordMatcher != null)
    }

    private companion object {
        val originFooter = Regex("@([A-Za-z0-9.-]+) +#([A-Za-z0-9]+)(?: +@[A-Za-z0-9.-]+)?")
        val token = Regex("[A-Za-z0-9_]+")
        const val otpLabel = "(?:otp|passcode|(?:one[- ]time |verification |security |confirmation )?code)"
        const val nonOtpLabel = "(?:postal|zip|area|country|promo|coupon|discount|referral|product|order|color|error|status)\\s+code"
        const val beforeSuffix = """(?:\s+(?:is|equals))?[\s:=#*('“‘"\[\-]*$"""
        const val afterPrefix = """^[)'”’"\]]*\s+(?:is +)?(?:your +)?(?:[A-Za-z]+ +){0,3}?"""
        val keywordBefore = Regex("\\b$otpLabel$beforeSuffix", RegexOption.IGNORE_CASE)
        val keywordAfter = Regex("$afterPrefix$otpLabel\\b", RegexOption.IGNORE_CASE)
        val nonOtpBefore = Regex("\\b$nonOtpLabel$beforeSuffix", RegexOption.IGNORE_CASE)
        val nonOtpAfter = Regex("$afterPrefix$nonOtpLabel\\b", RegexOption.IGNORE_CASE)
        val nonCodeFields = Regex(
            """(?:[a-z][a-z0-9+.-]*://|www\.)\S+|[a-z0-9.-]+\.[a-z]{2,}/\S*|\S+@\S+|""" +
                """(?:\b(?:USD|EUR|GBP)\s*|[$€£]\s*)\d[\d,.]*|\d[\d,.]*\s*(?:%|USD\b|EUR\b|GBP\b)|""" +
                """\d+(?:[.,/:–-]\d+)+|\+\d+(?:[ ()-]+\d+)*|""" +
                """\b(?:Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|Jun(?:e)?|Jul(?:y)?|Aug(?:ust)?|""" +
                """Sep(?:tember)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?)\s+\d{1,2},?\s+\d{4}\b""",
            RegexOption.IGNORE_CASE,
        )
    }
}
