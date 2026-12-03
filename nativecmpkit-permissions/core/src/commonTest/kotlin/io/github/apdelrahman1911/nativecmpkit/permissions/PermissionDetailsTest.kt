// SPDX-License-Identifier: Apache-2.0
@file:OptIn(ExperimentalPermissionsApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PermissionDetailsTest {
    @Test
    fun legacyStatusCannotSupplyCapabilityDetails() {
        val state = object : PermissionState {
            override val permission = Permission("FineLocation")
            override var status: PermissionStatus = PermissionStatus.Denied(false)
            override fun launchPermissionRequest() = error("A details read must be passive")
            override fun openAppSettings() = error("A details read must be passive")
        }

        for (status in listOf(PermissionStatus.Denied(false), PermissionStatus.Denied(true), PermissionStatus.Granted)) {
            state.status = status
            assertEquals(PermissionAvailability.Unknown, state.details.availability)
            assertEquals(PermissionAccess.Unknown, state.details.access)
            assertEquals(PermissionRequestability.Unknown, state.details.requestability)
            assertNull(state.details.lastRequest)
            assertNull(state.details.capability)
        }
    }
}
