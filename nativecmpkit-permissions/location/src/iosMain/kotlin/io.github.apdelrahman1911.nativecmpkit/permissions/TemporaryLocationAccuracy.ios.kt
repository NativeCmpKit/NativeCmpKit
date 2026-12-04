package io.github.apdelrahman1911.nativecmpkit.permissions

import io.github.apdelrahman1911.nativecmpkit.permissions.helper.foregroundLocationAuthorization
import io.github.apdelrahman1911.nativecmpkit.permissions.helper.hasFullLocationAccuracy
import io.github.apdelrahman1911.nativecmpkit.permissions.helper.supportsTemporaryLocationAccuracy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.CoreLocation.CLLocationManager
import platform.Foundation.NSBundle
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationState.UIApplicationStateActive
import kotlin.coroutines.resume

@ExperimentalPermissionsApi
actual suspend fun requestTemporaryFullAccuracyAuthorization(purposeKey: String): PermissionSnapshot =
    withContext(Dispatchers.Main.immediate) {
        if (!supportsTemporaryLocationAccuracy()) return@withContext unsupportedTemporaryLocationAccuracy()

        val manager = CLLocationManager()
        requestTemporaryLocationAccuracy(
            purposeKey = purposeKey,
            purposeDescriptions = NSBundle.mainBundle.objectForInfoDictionaryKey(
                "NSLocationTemporaryUsageDescriptionDictionary",
            ),
            authorization = { foregroundLocationAuthorization(manager.authorizationStatus) },
            hasPreciseAccuracy = manager::hasFullLocationAccuracy,
            isAppActive = { UIApplication.sharedApplication.applicationState == UIApplicationStateActive },
            request = { key ->
                awaitTemporaryLocationAccuracy { complete ->
                    manager.requestTemporaryFullAccuracyAuthorizationWithPurposeKey(key) { error ->
                        complete(error == null)
                    }
                }
            },
        )
    }

internal suspend fun awaitTemporaryLocationAccuracy(launch: ((Boolean) -> Unit) -> Unit): Boolean =
    suspendCancellableCoroutine { continuation ->
        if (continuation.isActive) {
            launch { success ->
                if (continuation.isActive) continuation.resume(success)
            }
        }
    }
