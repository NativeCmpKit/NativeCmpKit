// SPDX-License-Identifier: Apache-2.0
@file:OptIn(ExperimentalPermissionsApi::class, kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlinx.cinterop.BetaInteropApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.apdelrahman1911.nativecmpkit.permissions.helper.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import platform.CoreLocation.*
import platform.EventKit.*
import platform.Foundation.*
import platform.Photos.*
import platform.posix.fflush
import platform.posix.stdout
import kotlin.test.*

/** Umbrella module supplies the actual calendar, photos and location registrations.
 * Simctl controls OS state. An owned LifecycleRegistry drives the library's ON_RESUME
 * effect; this is not evidence that a human opened Settings or accepted a prompt.
 */
class IosConfiguredPrivacyFlowTest {
    @Test fun configuredBatchCompletesAndResumeRefreshesRevocationInTheSameProcess() {
        assertTrue(NSThread.isMainThread)
        val requested = listOf(Permission.ReadCalendar, Permission.WriteCalendar, Permission.Gallery,
            Permission.CoarseLocation, Permission.FineLocation)
        // Ordinary iosSimulatorArm64Test still verifies non-prompting real registrations.
        requested.forEach { permission ->
            val helper = PermissionDelegateRegistry.getDelegate(permission)
            try { assertEquals(PermissionAvailability.Available, snapshot(helper).details.availability) }
            finally { (helper as? PermissionLifecycleHelper)?.dispose() }
        }
        val environment = NSProcessInfo.processInfo.environment
        val scenario = environment["NATIVECMPKIT_SIMCTL_PRIVACY_STATE"] as? String ?: return
        assertEquals("batch-resume", scenario)
        val nonce = assertNotNull(environment["NATIVECMPKIT_PRIVACY_NONCE"] as? String)
        assertTrue(Regex("[0-9a-f]{32}").matches(nonce))
        for (key in listOf("NSCalendarsFullAccessUsageDescription", "NSCalendarsWriteOnlyAccessUsageDescription",
            "NSLocationWhenInUseUsageDescription", "NSLocationAlwaysAndWhenInUseUsageDescription", "NSPhotoLibraryUsageDescription")) {
            assertTrue((NSBundle.mainBundle.objectForInfoDictionaryKey(key) as? String)?.isNotBlank() == true)
        }
        val pid = NSProcessInfo.processInfo.processIdentifier
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val recomposer = Recomposer(scope.coroutineContext)
        val composition = Composition(NoNodes(), recomposer)
        val lifecycleOwner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this).apply { currentState = Lifecycle.State.CREATED }
        }
        val results = mutableListOf<Map<Permission, Boolean>>()
        lateinit var batch: MultiplePermissionsState
        val accuracyManager = CLLocationManager()
        try {
            composition.setContent {
                CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                    batch = rememberMultiplePermissionsState(requested) { results += it }
                }
            }
            lifecycleOwner.lifecycle.currentState = Lifecycle.State.RESUMED
            listOf("granted", "denied").forEachIndexed { step, state ->
                if (step > 0) {
                    lifecycleOwner.lifecycle.currentState = Lifecycle.State.STARTED
                    emit("phase=ready step=$step state=$state pid=$pid nonce=$nonce")
                    awaitAcknowledgement(nonce, step)
                }
                val expectedLocation = if (step == 0) kCLAuthorizationStatusAuthorizedWhenInUse else kCLAuthorizationStatusDenied
                await("real location $state") { CLLocationManager.authorizationStatus() == expectedLocation }
                assertEquals(EKAuthorizationStatusAuthorized, EKEventStore.authorizationStatusForEntityType(EKEntityType.EKEntityTypeEvent))
                assertEquals(PHAuthorizationStatusAuthorized, PHPhotoLibrary.authorizationStatusForAccessLevel(PHAccessLevelReadWrite))
                assertEquals(pid, NSProcessInfo.processInfo.processIdentifier)
                // ON_RESUME invokes production refreshPermissionStatus on the existing states.
                lifecycleOwner.lifecycle.currentState = Lifecycle.State.RESUMED
                val precise = accuracyManager.accuracyAuthorization == CLAccuracyAuthorization.CLAccuracyAuthorizationFullAccuracy
                val expected = requested.associateWith { permission -> when (permission) {
                    Permission.CoarseLocation -> step == 0
                    Permission.FineLocation -> step == 0 && precise
                    else -> true
                } }
                await("public permission refresh") {
                    batch.permissions.all { it.status.isGranted == expected.getValue(it.permission) }
                }
                for (permission in batch.permissions) {
                    val details = permission.details
                    assertEquals(PermissionAvailability.Available, details.availability)
                    if (permission.permission in listOf(Permission.CoarseLocation, Permission.FineLocation)) {
                        assertEquals("foreground-location", details.capability)
                        assertEquals(if (step > 0) PermissionAccess.None else if (precise) PermissionAccess.Full
                            else PermissionAccess.Approximate, details.access)
                        assertEquals(if (expected.getValue(permission.permission)) PermissionRequestability.NotRequired
                            else PermissionRequestability.SettingsOnly, details.requestability)
                    } else {
                        assertEquals(PermissionAccess.Full, details.access)
                        assertEquals(PermissionRequestability.NotRequired, details.requestability)
                    }
                }
                // All native states are already terminal: real helpers must complete the
                // sequential public batch, including a denied location, without a dialog.
                batch.launchMultiplePermissionRequest()
                await("one batch completion") { results.size >= step + 1 }
                assertEquals(step + 1, results.size)
                assertEquals(expected, results.last())
                assertEquals(requested, results.last().keys.toList())
                assertEquals(expected.values.all { it }, batch.allPermissionsGranted)
                emit("phase=observed step=$step state=$state pid=$pid nonce=$nonce " +
                    "calendar=${EKEventStore.authorizationStatusForEntityType(EKEntityType.EKEntityTypeEvent)} " +
                    "photos=${PHPhotoLibrary.authorizationStatusForAccessLevel(PHAccessLevelReadWrite)} " +
                    "location=${CLLocationManager.authorizationStatus()} precise=$precise " +
                    "coarse=${expected.getValue(Permission.CoarseLocation)} fine=${expected.getValue(Permission.FineLocation)} " +
                    "callbacks=${results.size}")
            }
            composition.dispose()
            batch.launchMultiplePermissionRequest()
            NSRunLoop.mainRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.05))
            assertEquals(2, results.size, "Disposed public batch cannot deliver a late completion")
        } finally {
            composition.dispose()
            recomposer.cancel()
            scope.cancel()
        }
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
        await("owned driver acknowledgement") { NSFileManager.defaultManager.fileExistsAtPath(path) }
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
    private class NoNodes : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = error("Unexpected UI node")
        override fun insertBottomUp(index: Int, instance: Unit) = error("Unexpected UI node")
        override fun move(from: Int, to: Int, count: Int) = error("Unexpected UI node")
        override fun remove(index: Int, count: Int) = error("Unexpected UI node")
        override fun onClear() = Unit
    }
}
