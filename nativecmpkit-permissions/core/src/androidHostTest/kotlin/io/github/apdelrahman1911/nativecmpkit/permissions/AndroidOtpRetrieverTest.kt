package io.github.apdelrahman1911.nativecmpkit.permissions

import android.app.Activity
import android.content.Intent
import android.os.Looper
import androidx.compose.runtime.mutableStateOf
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class AndroidOtpRetrieverTest {
    private val app = RuntimeEnvironment.getApplication()
    private val results = mutableListOf<OtpRetrievalResult>()
    private val pending = mutableStateOf(false)
    private var starter: AndroidSmsUserConsentStarter? = AndroidSmsUserConsentStarter { _, _, started ->
        started(AndroidSmsUserConsentStartResult.Started)
    }
    private val launcher = AndroidOtpRetrieverLauncher(app, pending, { starter }) { results += it }

    @Test fun missingClientReturnsUnsupportedWithoutRegistration() {
        starter = null
        launcher.launch()
        assertIs<OtpRetrievalResult.Unsupported>(results.single())
        assertTrue(receivers().isEmpty())
    }

    @Test fun unavailableServiceUnregistersBeforeReportingUnsupported() {
        starter = AndroidSmsUserConsentStarter { _, _, started ->
            started(AndroidSmsUserConsentStartResult.Unavailable)
        }
        launcher.launch()
        shadowOf(Looper.getMainLooper()).idle()
        assertIs<OtpRetrievalResult.Unsupported>(results.single())
        assertTrue(receivers().isEmpty())
    }

    @Test fun registeredReceiverRequiresPlayServicesPermissionAndOnlyReadsConsentedResult() {
        val launches = mutableListOf<Intent>()
        launcher.launchConsent = { launches += it }
        launcher.launch(OtpRetrievalRequest(senderAddress = "+15555550100"))
        launcher.launch()
        val registration = receivers().single()
        assertEquals(SMS_RETRIEVER_SEND_PERMISSION, registration.broadcastPermission)
        val consent = Intent("fixture.consent")
        registration.broadcastReceiver.onReceive(
            app,
            Intent(SMS_RETRIEVED_ACTION).putExtra(SMS_CONSENT_INTENT, consent)
                .putExtra(SMS_CONSENT_MESSAGE, "OTP: 1111"),
        )
        assertEquals(listOf("fixture.consent"), launches.map { it.action })
        assertTrue(results.isEmpty())
        assertTrue(receivers().isEmpty())

        val data = Intent().putExtra(SMS_CONSENT_MESSAGE, "OTP: 093421")
        launcher.onConsentResult(Activity.RESULT_OK, data)
        launcher.onConsentResult(Activity.RESULT_OK, data)
        assertEquals(listOf<OtpRetrievalResult>(OtpRetrievalResult.Success("093421", "OTP: 093421")), results)
    }

    @Test fun denyingTheConsentScreenReturnsCancellation() {
        launcher.launchConsent = {}
        launcher.launch()
        receivers().single().broadcastReceiver.onReceive(
            app, Intent(SMS_RETRIEVED_ACTION).putExtra(SMS_CONSENT_INTENT, Intent("fixture.consent")),
        )
        launcher.onConsentResult(Activity.RESULT_CANCELED, Intent().putExtra(SMS_CONSENT_MESSAGE, "OTP: 1234"))
        assertEquals(OtpRetrievalResult.Cancelled, results.single())
        assertTrue(receivers().isEmpty())
    }

    @Test fun cancellationAndLateActivityResultDoNotCompleteTwice() {
        launcher.launchConsent = {}
        launcher.launch()
        receivers().single().broadcastReceiver.onReceive(
            app, Intent(SMS_RETRIEVED_ACTION).putExtra(SMS_CONSENT_INTENT, Intent("fixture.consent")),
        )
        launcher.cancel()
        launcher.launch()
        assertTrue(receivers().isEmpty())
        launcher.onConsentResult(Activity.RESULT_OK, Intent().putExtra(SMS_CONSENT_MESSAGE, "OTP: 1234"))
        assertEquals(listOf<OtpRetrievalResult>(OtpRetrievalResult.Cancelled), results)
    }

    @Test fun timeoutAndDisposalReleaseReceiverAndCallbacks() {
        launcher.launch(OtpRetrievalRequest(timeoutMillis = 10))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
        assertEquals(listOf<OtpRetrievalResult>(OtpRetrievalResult.TimedOut), results)
        assertTrue(receivers().isEmpty())

        launcher.launch(OtpRetrievalRequest(timeoutMillis = 10))
        launcher.dispose()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
        assertEquals(listOf<OtpRetrievalResult>(OtpRetrievalResult.TimedOut), results)
        assertTrue(receivers().isEmpty())
    }

    private fun receivers() = shadowOf(app).registeredReceivers.filter { it.intentFilter.hasAction(SMS_RETRIEVED_ACTION) }
}
