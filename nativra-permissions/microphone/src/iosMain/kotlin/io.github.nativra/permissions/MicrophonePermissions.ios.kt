package io.github.nativra.permissions

import io.github.nativra.permissions.helper.AVMicrophonePermissionHelper
import io.github.nativra.permissions.helper.PermissionDelegateRegistry
import platform.AVFoundation.AVMediaTypeAudio

internal actual fun registerRecordAudioPermission(permission: Permission) {
    PermissionDelegateRegistry.register(permission) {
        AVMicrophonePermissionHelper(AVMediaTypeAudio)
    }
}
