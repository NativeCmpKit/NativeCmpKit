package io.github.apdelrahman1911.nativecmpkit.picker

/** Desktop-specific cause of a [FilePickerException] for a requested parent window. */
class DesktopPickerParentException internal constructor(
    val reason: Reason,
    message: String,
) : IllegalStateException(message) {
    enum class Reason {
        Unavailable,
        Stale,
        Unsupported,
    }
}
