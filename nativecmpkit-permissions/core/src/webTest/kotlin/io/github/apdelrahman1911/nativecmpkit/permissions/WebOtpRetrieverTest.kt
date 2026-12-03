package io.github.apdelrahman1911.nativecmpkit.permissions

import kotlinx.coroutines.test.TestResult
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

internal expect fun installWebOtpFixture(mode: String): () -> Unit

class WebOtpRetrieverTest {
    @Test fun validatesBrowserCodeWithoutClaimingAccessToRawSms(): TestResult = runTest {
        assertEquals(OtpRetrievalResult.Success("004321", null), retrieve("success"))
    }

    @Test fun convertsBrowserDenialAndTimeout(): TestResult = runTest {
        assertEquals(OtpRetrievalResult.Cancelled, retrieve("denied"))
        assertEquals(OtpRetrievalResult.TimedOut, retrieve("pending"))
    }

    @Test fun unsupportedBrowserAndExplicitCancellation(): TestResult = runTest {
        assertIs<OtpRetrievalResult.Unsupported>(retrieve("missing"))
        assertIs<OtpRetrievalResult.Unsupported>(
            retrieve("success", OtpCodeParser(keywordMatcher = { true })),
        )

        val restore = installWebOtpFixture("pending")
        val events = mutableListOf<OtpRetrievalResult>()
        val launcher = WebOtpRetrieverLauncher { events += it }
        try {
            launcher.launch()
            launcher.cancel()
            launcher.cancel()
            assertEquals(listOf<OtpRetrievalResult>(OtpRetrievalResult.Cancelled), events)
        } finally {
            launcher.dispose()
            restore()
        }
    }

    private suspend fun retrieve(mode: String, parser: OtpCodeParser = OtpCodeParser()): OtpRetrievalResult {
        val restore = installWebOtpFixture(mode)
        var launcher: WebOtpRetrieverLauncher? = null
        try {
            return suspendCoroutine { continuation ->
                val owner = WebOtpRetrieverLauncher { continuation.resume(it) }
                launcher = owner
                owner.launch(OtpRetrievalRequest(parser = parser, timeoutMillis = 100))
            }
        } finally {
            launcher?.dispose()
            restore()
        }
    }
}
