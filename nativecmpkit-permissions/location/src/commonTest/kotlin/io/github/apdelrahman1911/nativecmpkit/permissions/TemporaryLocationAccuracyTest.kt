@file:OptIn(ExperimentalPermissionsApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions

import io.github.apdelrahman1911.nativecmpkit.permissions.helper.ForegroundLocationAuthorization
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TemporaryLocationAccuracyTest {
    private val purpose = "MapPin"
    private val descriptions = mapOf(purpose to "Show your position on the map.")
    private var authorization = ForegroundLocationAuthorization.WhenInUse
    private var precise = false
    private var active = true

    @Test
    fun purposeDescriptionMustMatchTheExactNonblankKeyAndBeANonblankString() = runTest {
        val invalid = listOf(
            "" to descriptions,
            " " to mapOf(" " to "description"),
            "mappin" to descriptions,
            " MapPin " to descriptions,
            purpose to null,
            purpose to "not a dictionary",
            purpose to mapOf(purpose to 12),
            purpose to mapOf(purpose to " "),
        )
        for ((key, dictionary) in invalid) {
            val result = request(key, dictionary) { error("Invalid purpose must never prompt") }
            assertEquals(PermissionRequestOutcome.ConfigurationError, result.details.lastRequest)
            assertEquals(PermissionAccess.Approximate, result.details.access)
            assertFalse(result.status.isGranted)
        }
    }

    @Test
    fun successfulRequestReadsBackFullAccuracyAndTheExactPurposeKey() = runTest {
        val result = request {
            assertEquals(purpose, it)
            precise = true
            true
        }
        assertEquals(PermissionStatus.Granted, result.status)
        assertEquals(PermissionAccess.Full, result.details.access)
        assertEquals(PermissionRequestOutcome.Granted, result.details.lastRequest)
        assertEquals(PermissionRequestability.NotRequired, result.details.requestability)
    }

    @Test
    fun deniedPromptKeepsReducedAccuracyAndNativeFailureHasItsOwnOutcome() = runTest {
        val denied = request { true }
        val failed = request { false }
        for (result in listOf(denied, failed)) {
            assertTrue(result.status is PermissionStatus.Denied)
            assertEquals(PermissionAccess.Approximate, result.details.access)
            assertEquals(PermissionRequestability.SettingsOnly, result.details.requestability)
        }
        assertEquals(PermissionRequestOutcome.Denied, denied.details.lastRequest)
        assertEquals(PermissionRequestOutcome.Failed, failed.details.lastRequest)
    }

    @Test
    fun permissionRevokedDuringPromptIsObservedEvenWhenTheNativeCallFails() = runTest {
        val result = request {
            authorization = ForegroundLocationAuthorization.Denied
            false
        }
        assertFalse(result.status.isGranted)
        assertEquals(PermissionAccess.None, result.details.access)
        assertEquals(PermissionRequestOutcome.Failed, result.details.lastRequest)
    }

    @Test
    fun alreadyPreciseOrMissingPrerequisitesDoNotPrompt() = runTest {
        suspend fun noPrompt() = request { error("Request must not prompt") }.details.lastRequest

        precise = true
        assertEquals(PermissionRequestOutcome.NotRequired, noPrompt())
        precise = false
        active = false
        assertEquals(PermissionRequestOutcome.AppInactive, noPrompt())
        active = true
        authorization = ForegroundLocationAuthorization.NotDetermined
        assertEquals(PermissionRequestOutcome.RequiresForeground, noPrompt())
        authorization = ForegroundLocationAuthorization.Denied
        assertEquals(PermissionRequestOutcome.RequiresSettings, noPrompt())
        authorization = ForegroundLocationAuthorization.Restricted
        assertEquals(PermissionRequestOutcome.Restricted, noPrompt())
    }

    private suspend fun request(
        key: String = purpose,
        dictionary: Any? = descriptions,
        nativeRequest: suspend (String) -> Boolean,
    ) = requestTemporaryLocationAccuracy(key, dictionary, { authorization }, { precise }, { active }, nativeRequest)
}
