@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.nativra.geo

import kotlinx.coroutines.test.runTest
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLLocationCoordinate2DMake
import platform.Foundation.NSDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IosLocationTrackerTest {
    @Test fun factoryExposesForegroundCapabilityWithoutFakeFix() = runTest {
        val tracker = createLocationTracker()
        try {
            assertEquals(LocationTrackingCapability.Foreground, tracker.capability)
            assertEquals(LocationTrackingPhase.Idle, tracker.snapshotState.value.phase)
            assertNull(tracker.fixState.value)
            assertTrue(tracker.locationState.value.latitude.isNaN())
        } finally {
            tracker.close()
        }
    }

    @Test fun closedIosTrackerRejectsStart() = runTest {
        val tracker = createLocationTracker()
        tracker.close()
        tracker.close()
        val result = assertIs<LocationStartResult.Failed>(tracker.startTrackingWithResult())
        assertEquals(LocationTrackingFailure.Closed, result.error.reason)
        assertEquals(LocationTrackingPhase.Closed, tracker.snapshotState.value.phase)
    }

    @Test fun clLocationConversionPreservesValidMeasurementsAndRejectsNegativeUncertainty() {
        val valid = CLLocation(
            coordinate = CLLocationCoordinate2DMake(30.0444, 31.2357),
            altitude = 42.5,
            horizontalAccuracy = 6.5,
            verticalAccuracy = 3.0,
            course = 180.0,
            speed = 4.2,
            timestamp = NSDate(),
        )
        val fix = assertNotNull(valid.toLocationFix())
        assertEquals(30.0444, fix.coordinates.latitude, 0.0001)
        assertEquals(31.2357, fix.coordinates.longitude, 0.0001)
        assertEquals(6.5, fix.coordinatesAccuracyMeters)
        assertEquals(42.5, fix.altitudeMeters)
        assertEquals(3.0, fix.altitudeAccuracyMeters)
        assertEquals(4.2, fix.speedMps)
        assertEquals(180.0, fix.courseDegrees)
        assertNotNull(fix.timestampMs)

        val negativeAccuracy = CLLocation(
            coordinate = CLLocationCoordinate2DMake(30.0444, 31.2357),
            altitude = 42.5,
            horizontalAccuracy = -1.0,
            verticalAccuracy = -1.0,
            course = -1.0,
            speed = -1.0,
            timestamp = NSDate(),
        )
        val partialFix = assertNotNull(negativeAccuracy.toLocationFix())
        assertNull(partialFix.coordinatesAccuracyMeters)
        assertNull(partialFix.altitudeMeters)
        assertNull(partialFix.altitudeAccuracyMeters)
        assertNull(partialFix.speedMps)
        assertNull(partialFix.courseDegrees)
    }
}
