package io.github.nativra.permissions

@ExperimentalPermissionsApi
actual suspend fun requestTemporaryFullAccuracyAuthorization(purposeKey: String): PermissionSnapshot =
    unsupportedTemporaryLocationAccuracy()
