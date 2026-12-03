package io.github.apdelrahman1911.nativecmpkit.permissions

/**
 * Precise foreground location. With iOS reduced accuracy, the associated state
 * reports [PermissionAccess.Approximate] and [PermissionRequestability.SettingsOnly].
 * The permission helper does not make Core Location temporary full-accuracy
 * requests or use the app's temporary purpose-key dictionary.
 */
val Permission.Companion.FineLocation: Permission
    get() = PermissionFineLocation

val Permission.Companion.CoarseLocation: Permission
    get() = PermissionCoarseLocation

internal expect fun registerFineLocationPermission(permission: Permission)

internal expect fun registerCoarseLocationPermission(permission: Permission)

internal object PermissionFineLocation : Permission("FineLocation") {
    init {
        registerFineLocationPermission(this)
    }
}

internal object PermissionCoarseLocation : Permission("CoarseLocation") {
    init {
        registerCoarseLocationPermission(this)
    }
}

