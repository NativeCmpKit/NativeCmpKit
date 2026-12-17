package io.github.nativra.permissions

import io.github.nativra.permissions.helper.LocalNotificationPermissionHelper
import io.github.nativra.permissions.helper.PermissionDelegateRegistry
import io.github.nativra.permissions.helper.RemoteNotificationPermissionHelper

internal actual fun registerNotificationPermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission, authorizationKey = "nativra.notifications.authorization") {
        LocalNotificationPermissionHelper()
    }
}

internal actual fun registerRemoteNotificationPermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission, authorizationKey = "nativra.notifications.authorization", priority = 1) {
        RemoteNotificationPermissionHelper()
    }
}
