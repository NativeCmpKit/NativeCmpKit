@file:OptIn(ExperimentalPermissionsApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions

import io.github.apdelrahman1911.nativecmpkit.permissions.helper.foregroundLocationAuthorization
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IosTemporaryLocationAccuracyTest {
    @Test
    fun nativeCompletionReadsCurrentAccuracyExactlyOnce() = runTest {
        var precise = false
        lateinit var complete: (Boolean) -> Unit
        val results = mutableListOf<PermissionSnapshot>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            results += request({ precise }) { complete = it }
        }

        assertTrue(results.isEmpty())
        precise = true
        complete(true)
        complete(false)
        job.join()

        val result = results.single()
        assertEquals(PermissionStatus.Granted, result.status)
        assertEquals(PermissionAccess.Full, result.details.access)
        assertEquals(PermissionRequestOutcome.Granted, result.details.lastRequest)
    }

    @Test
    fun disposingTheCallerIgnoresLateNativeCompletion() = runTest {
        var accuracyReads = 0
        var deliveries = 0
        lateinit var complete: (Boolean) -> Unit
        val owner = launch(start = CoroutineStart.UNDISPATCHED) {
            request({ accuracyReads++; false }) { complete = it }
            deliveries++
        }
        owner.cancelAndJoin()
        complete(true)
        assertEquals(1, accuracyReads)
        assertEquals(0, deliveries)
    }

    private suspend fun request(
        hasPreciseAccuracy: () -> Boolean,
        launch: ((Boolean) -> Unit) -> Unit,
    ) = requestTemporaryLocationAccuracy(
        purposeKey = "MapPin",
        purposeDescriptions = mapOf("MapPin" to "Mark this location on the map."),
        authorization = { foregroundLocationAuthorization(kCLAuthorizationStatusAuthorizedWhenInUse) },
        hasPreciseAccuracy = hasPreciseAccuracy,
        isAppActive = { true },
        request = { awaitTemporaryLocationAccuracy(launch) },
    )
}
