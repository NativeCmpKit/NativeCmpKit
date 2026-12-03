package io.github.apdelrahman1911.nativecmpkit.permissions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/** Set the HTML input's autocomplete attribute to this value for OTP autofill. */
const val OTP_AUTOCOMPLETE = "one-time-code"

internal expect fun webOtpAvailable(): Boolean

internal expect fun requestWebOtp(
    timeoutMillis: Int,
    complete: (status: String, code: String, domain: String) -> Unit,
): () -> Unit

@Composable
actual fun rememberOtpRetrieverLauncher(onResult: (OtpRetrievalResult) -> Unit): OtpRetrieverLauncher {
    val callback by rememberUpdatedState(onResult)
    val launcher = remember { WebOtpRetrieverLauncher { callback(it) } }
    DisposableEffect(launcher) { onDispose { launcher.dispose() } }
    return launcher
}

internal class WebOtpRetrieverLauncher(
    private val onResult: (OtpRetrievalResult) -> Unit,
) : OtpRetrieverLauncher {
    private class Session(val request: OtpRetrievalRequest) {
        var abort: (() -> Unit)? = null
    }

    override val capabilities: OtpCapabilities
        get() = OtpCapabilities(webOtpAvailable(), OtpAutofill.WebOneTimeCodeAutocomplete)

    private var active: Session? = null
    private var disposed = false

    override fun launch(request: OtpRetrievalRequest) {
        if (disposed || active != null) return
        if (!capabilities.canRetrieveSms) {
            onResult(OtpRetrievalResult.Unsupported("WebOTP is unavailable in this browser"))
            return
        }
        if (request.senderAddress != null || request.parser.requiresMessageMetadata) {
            onResult(OtpRetrievalResult.Unsupported("WebOTP provides a code and origin without the sender or message"))
            return
        }
        val session = Session(request)
        active = session
        try {
            session.abort = requestWebOtp(request.timeoutMillis) { status, code, domain ->
                if (active === session) finish(session, parseResult(session.request, status, code, domain))
            }
        } catch (failure: Exception) {
            if (active !== session) throw failure
            finish(session, OtpRetrievalResult.Error("Could not start WebOTP", failure))
        }
    }

    private fun parseResult(
        request: OtpRetrievalRequest,
        status: String,
        code: String,
        domain: String,
    ): OtpRetrievalResult = when (status) {
        "timeout" -> OtpRetrievalResult.TimedOut
        "cancelled" -> OtpRetrievalResult.Cancelled
        "unsupported" -> OtpRetrievalResult.Unsupported("WebOTP is unavailable in this document")
        "success" -> try {
            if (request.parser.acceptsBrowserCredential(code, domain)) OtpRetrievalResult.Success(code, null)
            else OtpRetrievalResult.Error("The WebOTP credential did not match the request")
        } catch (failure: Exception) {
            OtpRetrievalResult.Error("Could not validate the WebOTP credential", failure)
        }
        else -> OtpRetrievalResult.Error("The browser could not retrieve a one-time code")
    }

    private fun finish(session: Session, result: OtpRetrievalResult) {
        if (active !== session) return
        active = null
        session.abort = null
        onResult(result)
    }

    override fun cancel() {
        val session = active ?: return
        active = null
        session.abort?.invoke()
        session.abort = null
        onResult(OtpRetrievalResult.Cancelled)
    }

    fun dispose() {
        disposed = true
        val session = active ?: return
        active = null
        session.abort?.invoke()
        session.abort = null
    }
}
