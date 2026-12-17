package io.github.nativra.permissions

import io.github.nativra.permissions.helper.GalleryPermissionHelper
import io.github.nativra.permissions.helper.PermissionDelegateRegistry

internal actual fun registerGalleryPermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission, authorizationKey = "nativra.photos.readWrite") {
        GalleryPermissionHelper()
    }
}

internal actual fun registerReadImagePermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission, authorizationKey = "nativra.photos.readWrite") {
        GalleryPermissionHelper()
    }
}

internal actual fun registerReadVideoPermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission, authorizationKey = "nativra.photos.readWrite") {
        GalleryPermissionHelper()
    }
}
