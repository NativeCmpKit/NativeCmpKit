package io.github.apdelrahman1911.nativecmpkit.permissions

import io.github.apdelrahman1911.nativecmpkit.permissions.helper.BackgroundLocationPermissionHelper
import io.github.apdelrahman1911.nativecmpkit.permissions.helper.PermissionDelegateRegistry

internal actual fun registerBackgroundLocationPermission(permission: Permission) =
    registerBackgroundLocationPermission(permission) { BackgroundLocationPermissionHelper() }

internal fun registerBackgroundLocationPermission(
    permission: Permission,
    createHelper: () -> BackgroundLocationPermissionHelper,
) {
    PermissionDelegateRegistry.register(
        permission,
        authorizationKey = "nativecmpkit.location.always",
        afterAuthorization = setOf("nativecmpkit.location.whenInUse"),
        factory = createHelper,
    )
}
