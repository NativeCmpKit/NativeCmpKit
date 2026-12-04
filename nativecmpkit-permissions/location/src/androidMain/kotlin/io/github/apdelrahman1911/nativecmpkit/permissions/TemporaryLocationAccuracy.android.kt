package io.github.apdelrahman1911.nativecmpkit.permissions

@ExperimentalPermissionsApi
actual suspend fun requestTemporaryFullAccuracyAuthorization(purposeKey: String): PermissionSnapshot =
    unsupportedTemporaryLocationAccuracy()
