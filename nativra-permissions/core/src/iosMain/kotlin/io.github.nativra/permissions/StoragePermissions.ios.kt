package io.github.nativra.permissions

import io.github.nativra.permissions.helper.GrantedPermissionHelper
import io.github.nativra.permissions.helper.PermissionDelegateRegistry

internal actual fun registerReadStoragePermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission) {
        GrantedPermissionHelper()
    }
}

internal actual fun registerWriteStoragePermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission) {
        GrantedPermissionHelper()
    }
}

internal actual fun registerReadAudioPermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission) {
        GrantedPermissionHelper()
    }
}

internal actual fun registerCallPermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission) {
        GrantedPermissionHelper()
    }
}
