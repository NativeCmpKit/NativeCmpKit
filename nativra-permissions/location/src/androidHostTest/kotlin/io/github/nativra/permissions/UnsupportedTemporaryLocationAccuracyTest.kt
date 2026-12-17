@file:OptIn(ExperimentalPermissionsApi::class)

package io.github.nativra.permissions

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class UnsupportedTemporaryLocationAccuracyTest {
    @Test
    fun publicRequestFailsClosedForAnyPurposeKey() = runTest {
        for (key in listOf("", "MapPin")) {
            val result = requestTemporaryFullAccuracyAuthorization(key)
            assertFalse(result.status.isGranted)
            assertEquals(PermissionAvailability.Unsupported, result.details.availability)
            assertEquals(PermissionAccess.None, result.details.access)
            assertEquals(PermissionRequestability.Unsupported, result.details.requestability)
            assertEquals(PermissionRequestOutcome.Unsupported, result.details.lastRequest)
        }
    }
}
