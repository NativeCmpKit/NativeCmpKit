package io.github.apdelrahman1911.nativecmpkit.share

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile

/** A local or platform-provided file and optional viewer hints. */
@ExperimentalNativeCmpKitApi
data class PreviewContent(
    val file: KmpFile,
    val title: String? = null,
    val mimeType: String? = null,
)

@ExperimentalNativeCmpKitApi
sealed interface PreviewResult {
    /** The platform accepted the handoff to an external viewer or browser tab. */
    data object Opened : PreviewResult
    /** The owned native viewer closed. */
    data object Dismissed : PreviewResult
    /** An active owned preview was cancelled by [FilePreviewLauncher.cancel]. */
    data object Cancelled : PreviewResult
    data class Unsupported(val reason: String) : PreviewResult
    data class Error(val message: String, val cause: Throwable? = null) : PreviewResult
}

/** Availability describes the mechanism. The viewer may still reject an individual file. */
@ExperimentalNativeCmpKitApi
data class PreviewCapabilities(
    val isAvailable: Boolean,
    val observesDismissal: Boolean = false,
    val requiresUserGesture: Boolean = false,
)

/**
 * Returns a launcher scoped to the current composition. Results arrive on the UI thread using
 * the latest [onResult]. Leaving the composition releases any owned viewer and suppresses pending
 * callbacks. On browsers, call launch directly from the user gesture.
 */
@ExperimentalNativeCmpKitApi
@Composable
expect fun rememberFilePreviewLauncher(onResult: (PreviewResult) -> Unit): FilePreviewLauncher

@ExperimentalNativeCmpKitApi
@Stable
class FilePreviewLauncher internal constructor(
    private val readCapabilities: () -> PreviewCapabilities,
    private val onCancel: () -> Unit = {},
    private val onLaunch: (PreviewContent) -> Unit,
) {
    val capabilities: PreviewCapabilities get() = readCapabilities()

    fun launch(file: KmpFile) = launch(PreviewContent(file))

    fun launch(content: PreviewContent) = onLaunch(content)

    /** Cancels the active owned viewer where [PreviewCapabilities.observesDismissal] is true. */
    fun cancel() = onCancel()
}

// Concrete media types only. MIME parameters and wildcards do not identify a file type.
private val mimeToken = Regex("[A-Za-z0-9!#\$%&'+.^_`|~-]+")
internal fun previewMimeType(value: String): String? {
    val trimmed = value.trim()
    val parts = trimmed.split('/')
    return trimmed.lowercase().takeIf { parts.size == 2 && parts.all(mimeToken::matches) }
}

@OptIn(ExperimentalNativeCmpKitApi::class)
internal fun PreviewContent.validateMimeType() {
    require(mimeType == null || previewMimeType(mimeType) != null) {
        "The preview MIME type must be a concrete type/subtype"
    }
}
