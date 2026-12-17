package io.github.nativra.permissions

import io.github.nativra.permissions.helper.GrantedPermissionHelper
import io.github.nativra.permissions.helper.NotGrantedPermissionHelper
import io.github.nativra.permissions.helper.PermissionDelegateRegistry

internal actual fun registerReadSmsPermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission) {
        NotGrantedPermissionHelper()
    }
}

internal actual fun registerReceiveSmsPermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission) {
        NotGrantedPermissionHelper()
    }
}

internal actual fun registerSendSmsPermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission) {
        GrantedPermissionHelper()
    }
}
