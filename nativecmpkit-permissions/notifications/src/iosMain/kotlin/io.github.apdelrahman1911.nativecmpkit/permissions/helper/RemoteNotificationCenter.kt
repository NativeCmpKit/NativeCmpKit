// Modified for nativeCmpkit (2026-10-24): permission safety, capability and request-lifecycle fixes.
@file:OptIn(io.github.apdelrahman1911.nativecmpkit.permissions.ExperimentalPermissionsApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions.helper

import platform.UserNotifications.*

internal interface RemoteNotificationCenter {
    fun authorizationStatus(onResult: (NotificationAuthorization) -> Unit)
    fun requestAuthorization(onResult: (granted: Boolean, failed: Boolean) -> Unit)
}

internal object SystemRemoteNotificationCenter : RemoteNotificationCenter {
    override fun authorizationStatus(onResult: (NotificationAuthorization) -> Unit) {
        UNUserNotificationCenter.currentNotificationCenter().getNotificationSettingsWithCompletionHandler { settings ->
            val authorization = when (settings?.authorizationStatus) {
                UNAuthorizationStatusAuthorized -> NotificationAuthorization.Authorized
                UNAuthorizationStatusProvisional -> NotificationAuthorization.Provisional
                UNAuthorizationStatusEphemeral -> NotificationAuthorization.Ephemeral
                UNAuthorizationStatusNotDetermined -> NotificationAuthorization.NotDetermined
                UNAuthorizationStatusDenied -> NotificationAuthorization.Denied
                else -> NotificationAuthorization.Unknown
            }
            onResult(authorization)
        }
    }

    override fun requestAuthorization(onResult: (Boolean, Boolean) -> Unit) {
        val options = UNAuthorizationOptionSound.or(UNAuthorizationOptionAlert).or(UNAuthorizationOptionBadge)
        UNUserNotificationCenter.currentNotificationCenter().requestAuthorizationWithOptions(options) { granted, error ->
            onResult(granted, error != null)
        }
    }
}
