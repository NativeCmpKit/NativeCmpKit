// SPDX-License-Identifier: Apache-2.0
@file:OptIn(io.github.apdelrahman1911.nativecmpkit.permissions.ExperimentalPermissionsApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions.helper

import io.github.apdelrahman1911.nativecmpkit.permissions.*
import platform.EventKit.*
import platform.Foundation.NSBundle
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSThread
import platform.UIKit.UIDevice
import platform.posix.fflush
import platform.posix.stdout
import kotlin.test.*

/** Selected alone by ios_privacy_simctl_fixture.py in a disposable configured app.
 * No request is made: simctl setup is not evidence of consent or an EventKit prompt.
 */
class IosCalendarConfiguredPrivacyTest {
    @Test fun configuredEventKitStateMatchesBothPublicCalendarCapabilities() {
        assertTrue(NSThread.isMainThread)
        // These passive checks also execute in the ordinary, unconfigured test binary.
        assertFalse(calendarUsageDescriptionValid(null))
        assertFalse(calendarUsageDescriptionValid(" "))
        assertTrue(calendarUsageDescriptionValid("Read synthetic calendar events"))
        val helpers = listOf(Permission.ReadCalendar, Permission.WriteCalendar)
            .associateWith(PermissionDelegateRegistry::getDelegate)
        try {
            val read = snapshot(helpers.getValue(Permission.ReadCalendar))
            val write = snapshot(helpers.getValue(Permission.WriteCalendar))
            assertEquals("calendar-events", read.details.capability)
            assertEquals("calendar-events", write.details.capability)
            assertEquals(PermissionAvailability.Available, read.details.availability)
            assertEquals(PermissionAvailability.Available, write.details.availability)
            assertNull(read.details.lastRequest)
            assertNull(write.details.lastRequest)

            val environment = NSProcessInfo.processInfo.environment
            val state = environment["NATIVECMPKIT_SIMCTL_PRIVACY_STATE"] as? String ?: return
            assertTrue((UIDevice.currentDevice.systemVersion.substringBefore('.').toIntOrNull() ?: 0) >= 17)
            for (kind in listOf(CalendarRequestKind.FullAccess, CalendarRequestKind.WriteOnly)) {
                assertTrue(calendarUsageDescriptionConfigured(kind, NSBundle.mainBundle))
            }
            val expectedNative = when (state) {
                "calendar-full" -> EKAuthorizationStatusAuthorized
                "calendar-write" -> EKAuthorizationStatusWriteOnly
                "calendar-denied" -> EKAuthorizationStatusDenied
                "calendar-undetermined" -> EKAuthorizationStatusNotDetermined
                else -> error("Unknown configured Calendar scenario: $state")
            }
            val native = EKEventStore.authorizationStatusForEntityType(EKEntityType.EKEntityTypeEvent)
            assertEquals(expectedNative, native, "Command acceptance alone is not an EventKit observation")
            val full = native == EKAuthorizationStatusAuthorized
            val writeOnly = native == EKAuthorizationStatusWriteOnly
            val denied = native == EKAuthorizationStatusDenied
            assertEquals(full, read.status.isGranted)
            assertEquals(full || writeOnly, write.status.isGranted)
            assertEquals(if (full) PermissionAccess.Full else if (writeOnly) PermissionAccess.WriteOnly
                else if (denied) PermissionAccess.None else PermissionAccess.Unknown, read.details.access)
            assertEquals(read.details.access, write.details.access)
            assertEquals(if (full) PermissionRequestability.NotRequired else if (denied) PermissionRequestability.SettingsOnly
                else PermissionRequestability.Requestable, read.details.requestability)
            assertEquals(if (full || writeOnly) PermissionRequestability.NotRequired else if (denied)
                PermissionRequestability.SettingsOnly else PermissionRequestability.Requestable, write.details.requestability)
            if (writeOnly) {
                assertEquals(PermissionStatus.Granted, write.status, "Writing does not require a full-access upgrade")
                assertEquals(PermissionStatus.Denied(false), read.status, "Reading still requires an upgrade")
            }
            val nonce = assertNotNull(environment["NATIVECMPKIT_PRIVACY_NONCE"] as? String)
            assertTrue(Regex("[0-9a-f]{32}").matches(nonce))
            println("NATIVECMPKIT_PRIVACY phase=observed step=0 state=$state " +
                "pid=${NSProcessInfo.processInfo.processIdentifier} nonce=$nonce calendar=$native " +
                "read=${read.status.isGranted} write=${write.status.isGranted}")
            fflush(stdout)
        } finally {
            helpers.values.forEach { (it as? PermissionLifecycleHelper)?.dispose() }
        }
    }

    private fun snapshot(helper: PermissionHelper): PermissionSnapshot {
        var result: PermissionSnapshot? = null
        var calls = 0
        helper.getPermissionSnapshotCompat { assertTrue(NSThread.isMainThread); calls++; result = it }
        assertEquals(1, calls)
        return assertNotNull(result)
    }
}
