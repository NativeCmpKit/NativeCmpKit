@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions

import android.app.Activity
import android.content.Intent
import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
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
        assertEquals("com.google.android.gms.auth.api.phone.permission.SEND", registration.broadcastPermission)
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

    @Test fun compositionLocalStarterUsesLatestAdapterAndReportsEachStartOutcome() = runTest {
        val host = AndroidPermissionCompositionTest.PermissionComposition(this)
        val starts = mutableListOf<String?>()
        var suppliedStarter by mutableStateOf<AndroidSmsUserConsentStarter?>(null)
        lateinit var publicLauncher: OtpRetrieverLauncher
        val deliveries = mutableListOf<OtpRetrievalResult>()
        val looper = shadowOf(Looper.getMainLooper())
        try {
            host.setContent {
                CompositionLocalProvider(LocalAndroidSmsUserConsentStarter provides suppliedStarter) {
                    publicLauncher = rememberOtpRetrieverLauncher { deliveries += it }
                }
            }
            assertFalse(publicLauncher.capabilities.canRetrieveSms)
            publicLauncher.launch()
            assertIs<OtpRetrievalResult.Unsupported>(deliveries.removeAt(0))
            assertTrue(receivers().isEmpty())

            val failure = IllegalStateException("fixture Play Services failure")
            val states = listOf(
                AndroidSmsUserConsentStartResult.Unavailable,
                AndroidSmsUserConsentStartResult.Failed(failure),
                AndroidSmsUserConsentStartResult.Started,
            )
            val original = publicLauncher
            for (state in states) {
                suppliedStarter = AndroidSmsUserConsentStarter { context, sender, result ->
                    assertSame(app, context)
                    starts += sender
                    assertEquals(SMS_RETRIEVER_SEND_PERMISSION, receivers().single().broadcastPermission)
                    result(state)
                }
                host.recompose()
                assertSame(original, publicLauncher)
                assertTrue(publicLauncher.capabilities.canRetrieveSms)
                publicLauncher.launch(OtpRetrievalRequest(senderAddress = "+15555550100"))
                looper.idle()
                when (state) {
                    AndroidSmsUserConsentStartResult.Unavailable -> {
                        assertIs<OtpRetrievalResult.Unsupported>(deliveries.removeAt(0))
                        assertTrue(receivers().isEmpty())
                    }
                    is AndroidSmsUserConsentStartResult.Failed -> {
                        assertSame(failure, assertIs<OtpRetrievalResult.Error>(deliveries.removeAt(0)).cause)
                        assertTrue(receivers().isEmpty())
                    }
                    AndroidSmsUserConsentStartResult.Started -> assertTrue(deliveries.isEmpty())
                }
            }
            assertEquals(List<String?>(3) { "+15555550100" }, starts)
            sendConsentBroadcast()
            assertEquals("fixture.consent", host.registry.launches.single().intent.action)
            assertTrue(deliveries.isEmpty())
            host.registry.deliver(0, Activity.RESULT_OK, Intent().putExtra(SMS_CONSENT_MESSAGE, "OTP: 093421"))
            assertEquals(listOf<OtpRetrievalResult>(OtpRetrievalResult.Success("093421", "OTP: 093421")), deliveries)
            assertTrue(receivers().isEmpty())
        } finally {
            host.close()
        }
    }

    @Test fun compositionDisposalDropsAnAlreadyLaunchedConsentResult() = runTest {
        val host = AndroidPermissionCompositionTest.PermissionComposition(this)
        val deliveries = mutableListOf<OtpRetrievalResult>()
        lateinit var publicLauncher: OtpRetrieverLauncher
        try {
            host.setContent {
                CompositionLocalProvider(LocalAndroidSmsUserConsentStarter provides starter) {
                    publicLauncher = rememberOtpRetrieverLauncher { deliveries += it }
                }
            }
            publicLauncher.launch()
            sendConsentBroadcast()
            assertEquals("fixture.consent", host.registry.launches.single().intent.action)
            host.disposeComposition()
            host.registry.deliver(0, Activity.RESULT_OK, Intent().putExtra(SMS_CONSENT_MESSAGE, "OTP: 093421"))
            publicLauncher.launch()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(5))
            assertTrue(deliveries.isEmpty())
            assertTrue(receivers().isEmpty())
            assertEquals(1, host.registry.launches.size)
        } finally {
            host.close()
        }
    }

    @Test fun deadlineIncludesConsentActivityAndIgnoresItsLateResult() {
        launcher.launchConsent = {}
        val looper = shadowOf(Looper.getMainLooper())
        launcher.launch(OtpRetrievalRequest(timeoutMillis = 20))
        looper.idleFor(Duration.ofMillis(9))
        sendConsentBroadcast()
        looper.idleFor(Duration.ofMillis(10))
        assertTrue(results.isEmpty())
        looper.idleFor(Duration.ofMillis(1))
        assertEquals(listOf<OtpRetrievalResult>(OtpRetrievalResult.TimedOut), results)
        launcher.launch()
        assertTrue(receivers().isEmpty())
        launcher.onConsentResult(Activity.RESULT_OK, Intent().putExtra(SMS_CONSENT_MESSAGE, "OTP: 1234"))
        assertEquals(listOf<OtpRetrievalResult>(OtpRetrievalResult.TimedOut), results)
        launcher.launch()
        assertEquals(1, receivers().size)
        launcher.dispose()
    }

    private fun sendConsentBroadcast() {
        // A simulated Play Services delivery after asserting the registration's sender permission.
        receivers().single().broadcastReceiver.onReceive(
            app,
            Intent(SMS_RETRIEVED_ACTION).putExtra(SMS_CONSENT_INTENT, Intent("fixture.consent")),
        )
    }

    private fun receivers() = shadowOf(app).registeredReceivers.filter { it.intentFilter.hasAction(SMS_RETRIEVED_ACTION) }
}
