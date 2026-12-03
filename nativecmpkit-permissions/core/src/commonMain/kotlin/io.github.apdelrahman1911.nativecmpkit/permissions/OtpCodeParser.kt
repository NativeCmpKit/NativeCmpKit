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
        val lastLine = lastNonBlankLine(message)
        val footer = if (lastLine.length <= 512) originFooter.matchEntire(lastLine) else null
        val origin = domain?.lowercase() ?: footer?.groupValues?.get(1)?.lowercase()
        if (!acceptsMetadata(sender, origin) || keywordMatcher?.invoke(message) == false) return null

        if (footer != null) return footer.groupValues[2].takeIf(::acceptsCode)
        unwrapStandalone(message.trim())?.takeIf(::acceptsCode)?.let { return it }

        var matched: String? = null
        var i = 0
        val n = message.length
        while (i < n) {
            while (i < n && message[i].isWhitespace()) i++
            if (i >= n) break
            val wordStart = i
            while (i < n && !message[i].isWhitespace()) i++
            val wordEnd = i
            val word = message.substring(wordStart, wordEnd)
            if (isSkippedWord(word)) continue

            val candidate = extractWordCandidate(word, wordStart) ?: continue
            val before = message.substring(maxOf(0, candidate.start - 80), candidate.start)
            if (currencyOrPhoneBefore.containsMatchIn(before) || monthDateBefore.containsMatchIn(before) ||
                hasCurrencyOrPercentAfter(message, candidate.endExclusive)
            ) continue
            val validContext = if (candidate.hyphenated) {
                !nonOtpBefore.containsMatchIn(before) && keywordBefore.containsMatchIn(before)
            } else {
                val after = message.substring(candidate.endExclusive, minOf(n, candidate.endExclusive + 80))
                hasOtpContext(before, after)
            }
            if (!validContext) continue

            if (matched == null) {
                matched = candidate.value
            } else if (matched != candidate.value) {
                return null
            }
        }
        return matched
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

    private fun unwrapStandalone(text: String): String? {
        if (text.isEmpty()) return null
        if (acceptsCode(text)) return text
        if (text.length >= 2) {
            val first = text.first()
            val last = text.last()
            val isMatchedPair = (first == '(' && last == ')') ||
                (first == '[' && last == ']') ||
                (first == '"' && last == '"') ||
                (first == '\'' && last == '\'') ||
                (first == '“' && last == '”') ||
                (first == '‘' && last == '’')
            if (isMatchedPair) {
                val inner = text.substring(1, text.length - 1).trim()
                if (inner.isNotEmpty()) return inner
            }
        }
        return null
    }

    private data class Candidate(val value: String, val start: Int, val endExclusive: Int, val hyphenated: Boolean)

    private fun extractWordCandidate(word: String, wordStart: Int): Candidate? {
        var left = 0
        var right = word.length
        // Allow compact label prefixes such as "OTP:123456" or "Code=(123456)" while ignoring times like "12:34".
        val sepIdx = word.indexOfLast { it == ':' || it == '=' }
        if (sepIdx > 0 && word[sepIdx - 1] in 'A'..'Z' || (sepIdx > 0 && word[sepIdx - 1] in 'a'..'z')) {
            left = sepIdx + 1
        }
        while (left < right && word[left] in leadingWrappers) left++
        while (right > left && word[right - 1] in trailingWrappers) right--
        if (left >= right) return null

        val core = word.substring(left, right)
        // Single-hyphen symmetric numeric OTP like 123-456 or 1234-5678 (rejects 3-4 phone shapes like 555-0123).
        val dashIdx = core.indexOfFirst { it == '-' || it == '–' }
        if (dashIdx > 0 && dashIdx < core.lastIndex && core.indexOfLast { it == '-' || it == '–' } == dashIdx) {
            val part1 = core.substring(0, dashIdx)
            val part2 = core.substring(dashIdx + 1)
            if (part1.length == part2.length && part1.length in 3..4 &&
                part1.all { it in '0'..'9' } && part2.all { it in '0'..'9' }) {
                val combined = part1 + part2
                if (acceptsCode(combined)) {
                    return Candidate(combined, wordStart + left, wordStart + right, hyphenated = true)
                }
            }
            return null
        }

        if (!acceptsCode(core)) return null
        return Candidate(core, wordStart + left, wordStart + right, hyphenated = false)
    }

    private fun hasOtpContext(before: String, after: String): Boolean {
        if (nonOtpBefore.containsMatchIn(before)) return false
        if (keywordBefore.containsMatchIn(before)) return true
        return !nonOtpAfter.containsMatchIn(after) &&
            (keywordAfter.containsMatchIn(after) || keywordMatcher != null)
    }

    private fun hasCurrencyOrPercentAfter(message: String, candidateEnd: Int): Boolean {
        var i = candidateEnd
        var punct = 0
        var dots = 0
        while (i < message.length) {
            when (message[i]) {
                '\r', '\n' -> return false
                ' ', '\t' -> i++
                ',', ';', ':' -> {
                    if (++punct > 2) return false
                    i++
                }
                '.' -> {
                    if (++dots > 1 || ++punct > 2) return false
                    i++
                }
                else -> break
            }
        }
        if (i >= message.length) return false
        if (message[i] == '%') return true
        for (code in currencyCodes) {
            if (message.startsWith(code, startIndex = i, ignoreCase = true)) {
                val end = i + code.length
                if (end == message.length || (!message[end].isLetterOrDigit() && message[end] != '_')) return true
            }
        }
        return false
    }

    private companion object {
        val currencyCodes = arrayOf("USD", "EUR", "GBP")
        val originFooter = Regex("@([A-Za-z0-9.-]+) +#([A-Za-z0-9]+)(?: +@[A-Za-z0-9.-]+)?")
        val leadingWrappers = charArrayOf('(', '[', '"', '\'', '“', '‘', '#', '*')
        val trailingWrappers = charArrayOf(')', ']', '"', '\'', '”', '’', '.', ',', ';', ':', '!', '?', '*')
        const val otpLabel = "(?:otp|passcode|(?:one[- ]time |verification |security |confirmation )?code)"
        const val nonOtpLabel = "(?:postal|zip|area|country|promo|coupon|discount|referral|product|order|color|error|status)\\s+code"
        const val beforeSuffix = """(?:\s+(?:is|equals))?[\s:=#*('“‘"\[\-]{0,16}$"""
        const val afterPrefix = """^[)'”’"\]]{0,4}\s+(?:is\s+)?(?:your\s+)?(?:[A-Za-z]+\s+){0,3}"""
        val keywordBefore = Regex("\\b$otpLabel$beforeSuffix", RegexOption.IGNORE_CASE)
        val keywordAfter = Regex("$afterPrefix$otpLabel\\b", RegexOption.IGNORE_CASE)
        val nonOtpBefore = Regex("\\b$nonOtpLabel$beforeSuffix", RegexOption.IGNORE_CASE)
        val nonOtpAfter = Regex("$afterPrefix$nonOtpLabel\\b", RegexOption.IGNORE_CASE)
        val currencyOrPhoneBefore = Regex(
            """(?:\b(?:USD|EUR|GBP)\s+|[$€£]\s*|\+\d+(?:[ ()-]+\d+)*[ ()-]+)$""",
            RegexOption.IGNORE_CASE,
        )
        val monthDateBefore = Regex(
            """\b(?:Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|Jun(?:e)?|Jul(?:y)?|Aug(?:ust)?|""" +
                """Sep(?:tember)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?)\s+\d{1,2},?\s+$""",
            RegexOption.IGNORE_CASE,
        )

        fun lastNonBlankLine(message: String): String {
            var end = message.length
            while (end > 0) {
                var start = end - 1
                while (start >= 0 && message[start] != '\n' && message[start] != '\r') start--
                val line = message.substring(start + 1, end).trim()
                if (line.isNotEmpty()) return line
                if (start < 0) break
                end = start
            }
            return ""
        }

        fun isSkippedWord(word: String): Boolean {
            if (word.isEmpty()) return true
            if (word.contains("://") || word.contains('@')) return true
            if (word.startsWith("www.", ignoreCase = true)) return true
            if (word.startsWith('+') && word.length > 1 && word[1] in '0'..'9') return true
            val slash = word.indexOf('/')
            if (slash > 0) {
                val dot = word.indexOf('.')
                if (dot in 1 until slash) return true
            }
            return false
        }
    }
}
