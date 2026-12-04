package io.github.apdelrahman1911.nativecmpkit.permissions.helper

import io.github.apdelrahman1911.nativecmpkit.permissions.ExperimentalPermissionsApi
import io.github.apdelrahman1911.nativecmpkit.permissions.PermissionAccess
import io.github.apdelrahman1911.nativecmpkit.permissions.PermissionRequestOutcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalPermissionsApi::class)
class WifiPermissionHelperTest {
    @Test
    fun passiveReadsAndRefreshNeverCreateAProbeEvenAfterAGrant() {
        var probes = 0
        var stopped = false
        var completions = 0
        lateinit var complete: (PermissionRequestOutcome) -> Unit
        val helper = WifiPermissionHelper(
            createProbe = {
                probes++
                object : LocalNetworkProbe {
                    override fun start(onResult: (PermissionRequestOutcome) -> Unit) { complete = onResult }
                    override fun stop() { stopped = true }
                }
            },
            isConfigured = { true },
            isActive = { true },
            scheduleTimeout = { {} },
        )

        helper.getPermissionSnapshot { assertEquals(PermissionAccess.Unknown, it.details.access) }
        helper.onRefresh()
        assertEquals(0, probes)

        helper.launchPermissionRequest {
            assertTrue(it)
            assertTrue(stopped)
            completions++
        }
        helper.onRefresh()
        helper.getPermissionSnapshot { assertEquals(PermissionAccess.Unknown, it.details.access) }
        assertEquals(1, probes)
        assertEquals(0, completions)
        assertFalse(stopped)
        complete(PermissionRequestOutcome.Granted)
        assertEquals(1, completions)
        helper.getPermissionSnapshot { assertEquals(PermissionAccess.Full, it.details.access) }
        helper.onRefresh()
        helper.getPermissionSnapshot {
            assertEquals(PermissionAccess.Unknown, it.details.access)
            assertNull(it.details.lastRequest)
        }
        assertEquals(1, probes)
        helper.dispose()
    }

    @Test
    fun unavailablePrerequisitesPreventProbeCreationAndReportDistinctOutcomes() {
        var configured = false
        val helper = WifiPermissionHelper(
            createProbe = { error("probe created without prerequisites") },
            isConfigured = { configured },
            isActive = { false },
        )

        helper.launchPermissionRequest { assertFalse(it) }
        helper.getPermissionSnapshot {
            assertEquals(PermissionRequestOutcome.ConfigurationError, it.details.lastRequest)
        }
        configured = true

        helper.launchPermissionRequest { assertFalse(it) }
        helper.getPermissionSnapshot {
            assertEquals(PermissionRequestOutcome.AppInactive, it.details.lastRequest)
        }
        helper.dispose()
    }
}
