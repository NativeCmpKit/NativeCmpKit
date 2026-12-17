// SPDX-License-Identifier: Apache-2.0
package io.github.nativra.consumer.unpublished

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import io.github.nativra.geo.LocationStartResult
import io.github.nativra.geo.LocationTracker
import io.github.nativra.geo.LocationTrackingSnapshot
import io.github.nativra.geo.createLocationTracker
import io.github.nativra.navigation.AdaptiveNavHost
import io.github.nativra.navigation.AdaptiveNavHostController
import io.github.nativra.navigation.NavHostController
import io.github.nativra.navigation.navigate as navigatePlatformBridge
import io.github.nativra.navigation.popBackStack as popPlatformBridge
import io.github.nativra.navigation.rememberAdaptiveNavController
import io.github.nativra.navigation.rememberNavController

/** Both factory identities remain adaptive on every target, unlike the legacy bridge. */
@Composable
fun PublicNavGeoHost(onOwners: (AdaptiveNavHostController, AdaptiveNavHostController, LocationTracker) -> Unit) {
    val explicit: AdaptiveNavHostController = rememberAdaptiveNavController()
    val compatibility: AdaptiveNavHostController = rememberNavController()
    val tracker: LocationTracker = remember { createLocationTracker() }
    DisposableEffect(tracker) { onDispose { tracker.close() } }
    SideEffect { onOwners(explicit, compatibility, tracker) }
    AdaptiveNavHost(explicit, startDestination = "home") {
        composable("home") { /* Public host/schema callback, no sample substitute. */ }
        composable("detail") { arguments -> require(arguments.isEmpty()) }
    }
}

/** Public expect/actual receiver must compile without declaring AndroidX separately. */
fun consumeLegacyBridge(controller: NavHostController): Boolean {
    controller.navigatePlatformBridge("detail")
    return controller.popPlatformBridge()
}

/** Unbound Android is not success; all other declared targets are explicitly unsupported. */
suspend fun consumeLocationResult(tracker: LocationTracker): Pair<LocationStartResult, LocationTrackingSnapshot> =
    tracker.startTrackingWithResult() to tracker.snapshotState.value

fun consumeLegacyNoFixView(tracker: LocationTracker): Boolean =
    tracker.fixState.value == null && tracker.locationState.value.latitude.isNaN() &&
        tracker.locationState.value.longitude.isNaN()
