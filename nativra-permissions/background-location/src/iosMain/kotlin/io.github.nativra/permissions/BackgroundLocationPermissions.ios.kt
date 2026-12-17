package io.github.nativra.permissions

import io.github.nativra.permissions.helper.BackgroundLocationPermissionHelper
import io.github.nativra.permissions.helper.PermissionDelegateRegistry

internal actual fun registerBackgroundLocationPermission(permission: Permission) =
    registerBackgroundLocationPermission(permission) { BackgroundLocationPermissionHelper() }

internal fun registerBackgroundLocationPermission(
    permission: Permission,
    createHelper: () -> BackgroundLocationPermissionHelper,
) {
    PermissionDelegateRegistry.register(
        permission,
        authorizationKey = "nativra.location.always",
        afterAuthorization = setOf("nativra.location.whenInUse"),
        factory = createHelper,
    )
}
