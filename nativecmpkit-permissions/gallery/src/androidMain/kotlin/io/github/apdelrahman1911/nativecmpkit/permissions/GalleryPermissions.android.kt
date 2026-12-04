package io.github.apdelrahman1911.nativecmpkit.permissions

import android.Manifest
import android.os.Build

internal actual fun registerGalleryPermission(permission: Permission) {
    AndroidPermissionRegistry.register(
        permission,
        if (Build.VERSION.SDK_INT >= 33) AndroidPermissionMapping(
            permissionString = Manifest.permission.READ_MEDIA_IMAGES,
            additionalPermissions = listOf(Manifest.permission.READ_MEDIA_VIDEO),
        ) else AndroidPermissionMapping(
            permissionString = Manifest.permission.READ_EXTERNAL_STORAGE,
            maxSdkVersion = 32,
        ),
    )
}

internal actual fun registerReadImagePermission(permission: Permission) {
    AndroidPermissionRegistry.register(
        permission,
        AndroidPermissionMapping(
            permissionString = Manifest.permission.READ_MEDIA_IMAGES,
            minSdkVersion = 33,
        ),
    )
}

internal actual fun registerReadVideoPermission(permission: Permission) {
    AndroidPermissionRegistry.register(
        permission,
        AndroidPermissionMapping(
            permissionString = Manifest.permission.READ_MEDIA_VIDEO,
            minSdkVersion = 33,
        ),
    )
}
