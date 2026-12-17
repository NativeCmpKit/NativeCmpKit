// Modified for nativra (2026-10-24): permission safety, capability and request-lifecycle fixes.
package io.github.nativra.permissions

import io.github.nativra.permissions.helper.LocationPermissionHelper
import io.github.nativra.permissions.helper.PermissionDelegateRegistry

internal actual fun registerFineLocationPermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission, authorizationKey = "nativra.location.whenInUse") {
        LocationPermissionHelper(requirePrecise = true)
    }
}

internal actual fun registerCoarseLocationPermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission, authorizationKey = "nativra.location.whenInUse") {
        LocationPermissionHelper()
    }
}

