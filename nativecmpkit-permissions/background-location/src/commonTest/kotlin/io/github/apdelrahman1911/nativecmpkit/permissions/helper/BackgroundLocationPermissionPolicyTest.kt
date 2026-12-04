@file:OptIn(io.github.apdelrahman1911.nativecmpkit.permissions.ExperimentalPermissionsApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions.helper

import io.github.apdelrahman1911.nativecmpkit.permissions.*
import kotlin.test.*

class BackgroundLocationPermissionPolicyTest {
    @Test fun whenInUseIsAnExplicitlyRequestableAlwaysUpgrade() {
        val state = backgroundLocationSnapshot(BackgroundLocationAuthorization.WhenInUse)
        assertFalse(state.status.isGranted)
        assertFalse(state.status.shouldShowRationale)
        assertEquals(PermissionRequestability.Requestable, state.details.requestability)
        assertEquals(PermissionAccess.Limited, state.details.access)
    }
    @Test fun onlyAlwaysIsGranted() {
        BackgroundLocationAuthorization.entries.forEach {
            assertEquals(it == BackgroundLocationAuthorization.Always, backgroundLocationSnapshot(it).status.isGranted)
        }
    }
    @Test fun initialAndUnchangedUpgradeDelegateEventsAreNotTerminal() {
        assertFalse(backgroundLocationIsTerminal(BackgroundLocationAuthorization.NotDetermined))
        assertFalse(backgroundLocationIsTerminal(BackgroundLocationAuthorization.WhenInUse))
        assertTrue(backgroundLocationIsTerminal(BackgroundLocationAuthorization.Always))
        assertTrue(backgroundLocationIsTerminal(BackgroundLocationAuthorization.Denied))
    }
    @Test fun everyUnresolvedStageRemainsPendingAndOnlyDefinitiveStatusesComplete() {
        BackgroundLocationAuthorization.entries.forEach { current ->
            assertEquals(current in setOf(BackgroundLocationAuthorization.Always, BackgroundLocationAuthorization.Denied,
                BackgroundLocationAuthorization.Restricted), backgroundLocationIsTerminal(current), current.name)
        }
    }
    @Test fun deniedAndRestrictedRemainNonrequestable() {
        assertEquals(PermissionRequestability.SettingsOnly, backgroundLocationSnapshot(BackgroundLocationAuthorization.Denied).details.requestability)
        assertEquals(PermissionRequestability.Restricted, backgroundLocationSnapshot(BackgroundLocationAuthorization.Restricted).details.requestability)
    }
}
