package io.github.nativra.permissions

import io.github.nativra.permissions.helper.AVCameraPermissionHelper
import io.github.nativra.permissions.helper.PermissionDelegateRegistry
import platform.AVFoundation.AVMediaTypeVideo

internal actual fun registerCameraPermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission) {
        AVCameraPermissionHelper(AVMediaTypeVideo)
    }
}
