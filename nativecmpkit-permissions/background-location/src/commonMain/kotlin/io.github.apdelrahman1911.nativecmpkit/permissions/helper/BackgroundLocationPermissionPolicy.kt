@file:OptIn(io.github.apdelrahman1911.nativecmpkit.permissions.ExperimentalPermissionsApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions.helper

import io.github.apdelrahman1911.nativecmpkit.permissions.*

internal enum class BackgroundLocationAuthorization { Unknown, NotDetermined, Denied, Restricted, WhenInUse, Always }
internal fun backgroundLocationSnapshot(authorization: BackgroundLocationAuthorization): PermissionSnapshot {
    val requestability = when (authorization) {
        BackgroundLocationAuthorization.Always -> PermissionRequestability.NotRequired
        BackgroundLocationAuthorization.WhenInUse, BackgroundLocationAuthorization.NotDetermined -> PermissionRequestability.Requestable
        BackgroundLocationAuthorization.Denied -> PermissionRequestability.SettingsOnly
        BackgroundLocationAuthorization.Restricted -> PermissionRequestability.Restricted
        BackgroundLocationAuthorization.Unknown -> PermissionRequestability.Unknown
    }
    return PermissionSnapshot(if (authorization == BackgroundLocationAuthorization.Always) PermissionStatus.Granted
        else PermissionStatus.Denied(requestability == PermissionRequestability.SettingsOnly || requestability == PermissionRequestability.Restricted),
        PermissionDetails(PermissionAvailability.Available, when (authorization) {
            BackgroundLocationAuthorization.Always -> PermissionAccess.Full
            BackgroundLocationAuthorization.WhenInUse -> PermissionAccess.Limited
            BackgroundLocationAuthorization.Unknown, BackgroundLocationAuthorization.NotDetermined -> PermissionAccess.Unknown
            else -> PermissionAccess.None
        }, requestability, capability = "background-location"))
}
/** WhenInUse also represents Allow Once and an unresolved deferred Always upgrade.
 * Core Location cannot distinguish these here, so only Always/Denied/Restricted close
 * the generation. The helper bounds unresolved upgrades with a timeout.
 */
internal fun backgroundLocationIsTerminal(current: BackgroundLocationAuthorization): Boolean = when (current) {
    BackgroundLocationAuthorization.Always, BackgroundLocationAuthorization.Denied,
    BackgroundLocationAuthorization.Restricted -> true
    else -> false
}
