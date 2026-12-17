package io.github.nativra.permissions

import io.github.nativra.permissions.helper.ContactPermissionHelper
import io.github.nativra.permissions.helper.PermissionDelegateRegistry

internal actual fun registerReadContactsPermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission) {
        ContactPermissionHelper()
    }
}

internal actual fun registerWriteContactsPermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission) {
        ContactPermissionHelper()
    }
}
