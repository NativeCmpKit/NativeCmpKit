@file:OptIn(io.github.nativra.permissions.ExperimentalPermissionsApi::class)

package io.github.nativra.permissions.helper

import io.github.nativra.permissions.*
import kotlin.test.*

class GalleryPermissionPolicyTest {
    @Test fun limitedAccessIsUsableButNeverReportedFull() {
        val snapshot = gallerySnapshot(GalleryAuthorization.Limited)
        assertTrue(snapshot.status.isGranted)
        assertEquals(PermissionAccess.Limited, snapshot.details.access)
        assertEquals(PermissionRequestability.NotRequired, snapshot.details.requestability)
    }
    @Test fun unknownAndNotDeterminedAreNotPermanentDenials() {
        listOf(GalleryAuthorization.Unknown, GalleryAuthorization.NotDetermined).forEach {
            assertFalse(gallerySnapshot(it).status.shouldShowRationale)
            assertEquals(PermissionAccess.Unknown, gallerySnapshot(it).details.access)
        }
    }
    @Test fun restrictedAndDeniedAreDistinct() {
        assertEquals(PermissionRequestability.Restricted, gallerySnapshot(GalleryAuthorization.Restricted).details.requestability)
        assertEquals(PermissionRequestability.SettingsOnly, gallerySnapshot(GalleryAuthorization.Denied).details.requestability)
    }
    @Test fun onlyFullAndLimitedStatesGrantLegacyAccess() {
        GalleryAuthorization.entries.forEach {
            assertEquals(it == GalleryAuthorization.Full || it == GalleryAuthorization.Limited, gallerySnapshot(it).status.isGranted)
        }
    }
}
