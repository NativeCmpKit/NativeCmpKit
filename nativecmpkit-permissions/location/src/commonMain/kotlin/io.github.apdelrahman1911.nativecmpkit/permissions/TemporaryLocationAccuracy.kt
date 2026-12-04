package io.github.apdelrahman1911.nativecmpkit.permissions

import io.github.apdelrahman1911.nativecmpkit.permissions.helper.ForegroundLocationAuthorization
import io.github.apdelrahman1911.nativecmpkit.permissions.helper.foregroundLocationSnapshot

/**
 * Explicitly requests temporary precise foreground location on iOS 14 or later.
 *
 * The app must already have foreground location authorization and provide a nonblank
 * description for the exact [purposeKey] in its main bundle's
 * `NSLocationTemporaryUsageDescriptionDictionary`. Call from a scope owned by the
 * feature that needs precise location. Cancelling that scope stops result delivery.
 *
 * The snapshot describes the observed precision when the request completes, and
 * [PermissionDetails.lastRequest] describes the operation outcome. The grant can
 * expire. Use the ordinary location permission state for subsequent observations.
 */
@ExperimentalPermissionsApi
expect suspend fun requestTemporaryFullAccuracyAuthorization(purposeKey: String): PermissionSnapshot

@OptIn(ExperimentalPermissionsApi::class)
internal fun unsupportedTemporaryLocationAccuracy() = PermissionSnapshot(
    PermissionStatus.Denied(shouldShowRationale = false),
    PermissionDetails(
        availability = PermissionAvailability.Unsupported,
        access = PermissionAccess.None,
        requestability = PermissionRequestability.Unsupported,
        lastRequest = PermissionRequestOutcome.Unsupported,
        capability = "foreground-location",
    ),
)

internal fun hasTemporaryLocationPurposeDescription(purposeKey: String, dictionary: Any?): Boolean =
    purposeKey.isNotBlank() && ((dictionary as? Map<*, *>)?.get(purposeKey) as? String)?.isNotBlank() == true

@OptIn(ExperimentalPermissionsApi::class)
internal suspend fun requestTemporaryLocationAccuracy(
    purposeKey: String,
    purposeDescriptions: Any?,
    authorization: () -> ForegroundLocationAuthorization,
    hasPreciseAccuracy: () -> Boolean,
    isAppActive: () -> Boolean,
    request: suspend (String) -> Boolean,
): PermissionSnapshot {
    val currentAuthorization = authorization()
    val before = foregroundLocationSnapshot(currentAuthorization, hasPreciseAccuracy(), requirePrecise = true)
    val outcome = when {
        !hasTemporaryLocationPurposeDescription(purposeKey, purposeDescriptions) ->
            PermissionRequestOutcome.ConfigurationError
        before.status.isGranted -> PermissionRequestOutcome.NotRequired
        currentAuthorization == ForegroundLocationAuthorization.Restricted -> PermissionRequestOutcome.Restricted
        currentAuthorization == ForegroundLocationAuthorization.Denied -> PermissionRequestOutcome.RequiresSettings
        before.details.access != PermissionAccess.Approximate -> PermissionRequestOutcome.RequiresForeground
        !isAppActive() -> PermissionRequestOutcome.AppInactive
        else -> {
            val completed = request(purposeKey)
            val after = foregroundLocationSnapshot(authorization(), hasPreciseAccuracy(), requirePrecise = true)
            val result = when {
                !completed -> PermissionRequestOutcome.Failed
                after.status.isGranted -> PermissionRequestOutcome.Granted
                else -> PermissionRequestOutcome.Denied
            }
            return after.copy(details = after.details.copy(lastRequest = result))
        }
    }
    return before.copy(details = before.details.copy(lastRequest = outcome))
}
