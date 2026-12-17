@file:OptIn(io.github.nativra.permissions.ExperimentalPermissionsApi::class)

package io.github.nativra.permissions.helper

import io.github.nativra.permissions.*

import kotlin.test.*

class CameraPermissionPolicyTest {
    @Test fun onlyAuthorizedGrantsAccess() {
        CameraAuthorization.entries.forEach {
            assertEquals(it == CameraAuthorization.Authorized, cameraSnapshot(it).status.isGranted)
        }
    }
    @Test fun restrictedAndNotDeterminedAreNotConflated() {
        val unknown = cameraSnapshot(CameraAuthorization.NotDetermined)
        assertFalse(unknown.status.shouldShowRationale)
        assertEquals(PermissionRequestability.Requestable, unknown.details.requestability)
        assertEquals(PermissionRequestability.Restricted, cameraSnapshot(CameraAuthorization.Restricted).details.requestability)
    }
}
