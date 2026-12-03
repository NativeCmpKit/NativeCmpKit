package io.github.apdelrahman1911.nativecmpkit.permissions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/**
 * Starts a short-lived retrieval session. [senderAddress] optionally restricts
 * Android SMS User Consent to that sender and is unsupported by WebOTP.
 */
data class OtpRetrievalRequest(
    val parser: OtpCodeParser = OtpCodeParser(),
    val timeoutMillis: Int = 300_000,
    val senderAddress: String? = null,
) {
    init {
        require(timeoutMillis in 1..300_000) { "Expected an OTP timeout between 1 ms and 5 minutes" }
        require(senderAddress == null || senderAddress.isNotBlank()) { "Sender address must not be blank" }
    }
}

sealed interface OtpRetrievalResult {
    /** [rawMessage] is available only when the user consented to sharing the SMS text. */
    data class Success(val code: String, val rawMessage: String?) : OtpRetrievalResult
    data object Cancelled : OtpRetrievalResult
    data object TimedOut : OtpRetrievalResult
    data class Unsupported(val reason: String) : OtpRetrievalResult
    data class Error(val message: String, val cause: Throwable? = null) : OtpRetrievalResult
}

enum class OtpAutofill {
    None,
    AndroidSmsOtpHint,
    IosKeyboardOneTimeCode,
    WebOneTimeCodeAutocomplete,
}

data class OtpCapabilities(val canRetrieveSms: Boolean, val autofill: OtpAutofill)

interface OtpRetrieverLauncher {
    val capabilities: OtpCapabilities

    /** Call on the UI thread. Concurrent launches from this launcher are ignored. */
    fun launch(request: OtpRetrievalRequest = OtpRetrievalRequest())

    /** Ends the current session. Call on the UI thread. */
    fun cancel()
}

/** Owns an OTP retrieval session for the lifetime of this composition. */
@Composable
expect fun rememberOtpRetrieverLauncher(onResult: (OtpRetrievalResult) -> Unit): OtpRetrieverLauncher

@Composable
internal fun rememberUnsupportedOtpRetriever(
    autofill: OtpAutofill,
    reason: String,
    onResult: (OtpRetrievalResult) -> Unit,
): OtpRetrieverLauncher {
    val callback by rememberUpdatedState(onResult)
    return remember(autofill, reason) {
        object : OtpRetrieverLauncher {
            override val capabilities = OtpCapabilities(canRetrieveSms = false, autofill = autofill)

            override fun launch(request: OtpRetrievalRequest) = callback(OtpRetrievalResult.Unsupported(reason))
            override fun cancel() = Unit
        }
    }
}

internal fun parseOtpResult(
    parser: OtpCodeParser,
    message: String,
    senderAddress: String?,
): OtpRetrievalResult = try {
    val code = parser.parse(message, sender = senderAddress)
    if (code == null) OtpRetrievalResult.Error("The message did not contain a matching one-time code")
    else OtpRetrievalResult.Success(code, message)
} catch (failure: Exception) {
    OtpRetrievalResult.Error("Could not parse the one-time code", failure)
}
