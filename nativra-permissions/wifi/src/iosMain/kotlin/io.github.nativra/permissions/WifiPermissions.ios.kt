package io.github.nativra.permissions

import io.github.nativra.permissions.helper.PermissionDelegateRegistry
import io.github.nativra.permissions.helper.WifiPermissionHelper

internal actual fun registerWifiAccessStatePermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission) {
        WifiPermissionHelper()
    }
}

internal actual fun registerWifiChangeStatePermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission) {
        WifiPermissionHelper()
    }
}

internal actual fun registerWifiNearbyDevicesPermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission) {
        WifiPermissionHelper()
    }
}
