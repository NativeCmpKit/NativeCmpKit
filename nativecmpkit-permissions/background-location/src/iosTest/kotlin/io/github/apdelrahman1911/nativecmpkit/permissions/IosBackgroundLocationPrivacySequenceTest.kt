// SPDX-License-Identifier: Apache-2.0
@file:OptIn(ExperimentalPermissionsApi::class, kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlinx.cinterop.BetaInteropApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions

import io.github.apdelrahman1911.nativecmpkit.permissions.helper.*
import platform.CoreLocation.*
import platform.Foundation.*
import platform.posix.fflush
import platform.posix.stdout
import kotlin.test.*

/** Real OS readbacks in one process; no injected manager, authorization result, or consent claim. */
class IosBackgroundLocationPrivacySequenceTest {
    @Test fun sameHelperObservesWhenInUseAlwaysAndRevocation() {
        assertTrue(NSThread.isMainThread)
        val helper = PermissionDelegateRegistry.getDelegate(Permission.BackgroundLocation)
        try {
            assertEquals("background-location", snapshot(helper).details.capability)
            val environment = NSProcessInfo.processInfo.environment
            val scenario = environment["NATIVECMPKIT_SIMCTL_PRIVACY_STATE"] as? String ?: return
            assertEquals("location-sequence", scenario)
            for (key in listOf("NSLocationWhenInUseUsageDescription", "NSLocationAlwaysAndWhenInUseUsageDescription")) {
                assertTrue((NSBundle.mainBundle.objectForInfoDictionaryKey(key) as? String)?.isNotBlank() == true)
            }
            val nonce = assertNotNull(environment["NATIVECMPKIT_PRIVACY_NONCE"] as? String)
            assertTrue(Regex("[0-9a-f]{32}").matches(nonce))
            val pid = NSProcessInfo.processInfo.processIdentifier
            val states = listOf("when-in-use" to kCLAuthorizationStatusAuthorizedWhenInUse,
                "always" to kCLAuthorizationStatusAuthorizedAlways, "denied" to kCLAuthorizationStatusDenied)
            states.forEachIndexed { step, (state, native) ->
                if (step > 0) {
                    emit("phase=ready step=$step state=$state pid=$pid nonce=$nonce")
                    awaitAcknowledgement(nonce, step)
                }
                await("real CoreLocation $state") { CLLocationManager.authorizationStatus() == native }
                assertEquals(pid, NSProcessInfo.processInfo.processIdentifier)
                (helper as PermissionLifecycleHelper).onRefresh()
                val value = snapshot(helper)
                assertEquals(native, CLLocationManager.authorizationStatus())
                assertEquals(PermissionAvailability.Available, value.details.availability)
                assertEquals("background-location", value.details.capability)
                assertEquals(state == "always", value.status.isGranted)
                assertEquals(when (state) {
                    "when-in-use" -> PermissionAccess.Limited
                    "always" -> PermissionAccess.Full
                    else -> PermissionAccess.None
                }, value.details.access)
                assertEquals(when (state) {
                    "when-in-use" -> PermissionRequestability.Requestable
                    "always" -> PermissionRequestability.NotRequired
                    else -> PermissionRequestability.SettingsOnly
                }, value.details.requestability)
                // Only terminal states are requested. WhenInUse remains upgrade-needed;
                // requesting Always there would require a separate system-dialog driver.
                if (step > 0) {
                    var calls = 0
                    var granted: Boolean? = null
                    helper.launchPermissionRequest { assertTrue(NSThread.isMainThread); calls++; granted = it }
                    await("terminal request completion") { calls > 0 }
                    assertEquals(1, calls)
                    assertEquals(state == "always", granted)
                }
                emit("phase=observed step=$step state=$state pid=$pid nonce=$nonce " +
                    "location=${CLLocationManager.authorizationStatus()} background=${value.status.isGranted} " +
                    "access=${value.details.access} requestability=${value.details.requestability}")
            }
        } finally { (helper as? PermissionLifecycleHelper)?.dispose() }
    }

    private fun snapshot(helper: PermissionHelper): PermissionSnapshot {
        var result: PermissionSnapshot? = null
        var calls = 0
        helper.getPermissionSnapshotCompat { assertTrue(NSThread.isMainThread); calls++; result = it }
        assertEquals(1, calls)
        return assertNotNull(result)
    }

    private fun awaitAcknowledgement(nonce: String, step: Int) {
        val path = NSHomeDirectory() + "/Documents/nativecmpkit-privacy-$nonce-$step.ack"
        await("owned driver acknowledgement") {
            NSFileManager.defaultManager.fileExistsAtPath(path)
        }
        assertEquals("$nonce:$step", NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null))
        assertTrue(NSFileManager.defaultManager.removeItemAtPath(path, null))
    }

    private fun await(phase: String, predicate: () -> Boolean) {
        val deadline = NSProcessInfo.processInfo.systemUptime + 30.0
        while (!predicate()) {
            check(NSProcessInfo.processInfo.systemUptime < deadline) { "Timed out awaiting $phase (no relaunch fallback)" }
            NSRunLoop.mainRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.01))
        }
    }
    private fun emit(fields: String) { println("NATIVECMPKIT_PRIVACY $fields"); fflush(stdout) }
}
