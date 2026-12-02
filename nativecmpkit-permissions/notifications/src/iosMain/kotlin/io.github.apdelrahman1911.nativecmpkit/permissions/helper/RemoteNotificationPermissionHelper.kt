// Modified for nativeCmpkit (2026-10-24): permission safety, capability and request-lifecycle fixes.
package io.github.apdelrahman1911.nativecmpkit.permissions.helper

import platform.UIKit.UIApplication
import platform.UIKit.registerForRemoteNotifications

/** Permission authorization plus an APNs registration attempt, never a token-delivery promise. */
internal class RemoteNotificationPermissionHelper(
    notificationCenter: RemoteNotificationCenter = SystemRemoteNotificationCenter,
    register: () -> Unit = { UIApplication.sharedApplication.registerForRemoteNotifications() },
    onMainThread: (() -> Unit) -> Unit = ::runOnPermissionMainThread,
    authorization: NotificationAuthorizationOwner = SystemNotificationAuthorizationOwner,
) : LocalNotificationPermissionHelper(true, notificationCenter, register, onMainThread, authorization)
