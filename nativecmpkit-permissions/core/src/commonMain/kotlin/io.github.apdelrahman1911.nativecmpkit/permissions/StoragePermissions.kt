package io.github.apdelrahman1911.nativecmpkit.permissions

/**
 * Android legacy external-storage read permission through API 32. Actual file access
 * depends on scoped storage and the host's target SDK. Use the Storage Access Framework
 * for user-selected documents or scoped media permissions for shared media.
 */
val Permission.Companion.ReadStorage: Permission
    get() = PermissionReadStorage

/**
 * Android legacy external-storage write permission through API 28. On newer Android
 * versions use app-specific storage, MediaStore, or the Storage Access Framework.
 * The permission state can report that there is no runtime permission to request.
 */
val Permission.Companion.WriteStorage: Permission
    get() = PermissionWriteStorage

val Permission.Companion.ReadAudio: Permission
    get() = PermissionReadAudio

val Permission.Companion.Call: Permission
    get() = PermissionCall

internal expect fun registerReadStoragePermission(permission: Permission)

internal expect fun registerWriteStoragePermission(permission: Permission)

internal expect fun registerReadAudioPermission(permission: Permission)

internal expect fun registerCallPermission(permission: Permission)

internal object PermissionReadStorage : Permission("ReadStorage") {
    init {
        registerReadStoragePermission(this)
    }
}

internal object PermissionWriteStorage : Permission("WriteStorage") {
    init {
        registerWriteStoragePermission(this)
    }
}

internal object PermissionReadAudio : Permission("ReadAudio") {
    init {
        registerReadAudioPermission(this)
    }
}

internal object PermissionCall : Permission("Call") {
    init {
        registerCallPermission(this)
    }
}
