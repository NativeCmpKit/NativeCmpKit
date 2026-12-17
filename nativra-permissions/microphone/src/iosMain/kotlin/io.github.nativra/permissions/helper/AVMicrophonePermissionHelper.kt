// Modified for nativra (2026-10-24): permission safety, capability and request-lifecycle fixes.
@file:OptIn(io.github.nativra.permissions.ExperimentalPermissionsApi::class)

package io.github.nativra.permissions.helper

import io.github.nativra.permissions.*

import platform.AVFoundation.*

internal class AVMicrophonePermissionHelper(private val type: AVMediaType) : PermissionSnapshotHelper {
    override fun launchPermissionRequest(onPermissionResult: (Boolean) -> Unit) {
        handleLaunchPermissionRequest(onPermissionResult) {
            AVCaptureDevice.requestAccessForMediaType(type) { granted -> onPermissionResult(granted) }
        }
    }
    override fun getPermissionSnapshot(onResult: (PermissionSnapshot) -> Unit) {
        val authorization = when (AVCaptureDevice.authorizationStatusForMediaType(type)) {
            AVAuthorizationStatusAuthorized -> MicrophoneAuthorization.Authorized
            AVAuthorizationStatusNotDetermined -> MicrophoneAuthorization.NotDetermined
            AVAuthorizationStatusDenied -> MicrophoneAuthorization.Denied
            AVAuthorizationStatusRestricted -> MicrophoneAuthorization.Restricted
            else -> MicrophoneAuthorization.Unknown
        }
        onResult(microphoneSnapshot(authorization))
    }
}
