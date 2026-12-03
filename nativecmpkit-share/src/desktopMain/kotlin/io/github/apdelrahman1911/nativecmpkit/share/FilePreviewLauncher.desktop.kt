@file:OptIn(io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi::class)

package io.github.apdelrahman1911.nativecmpkit.share

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.AWTError
import java.awt.Desktop
import java.awt.GraphicsEnvironment
import java.io.File

@ExperimentalNativeCmpKitApi
@Composable
actual fun rememberFilePreviewLauncher(onResult: (PreviewResult) -> Unit): FilePreviewLauncher {
    val scope = rememberCoroutineScope()
    val currentResult by rememberUpdatedState(onResult)
    return remember(scope) {
        FilePreviewLauncher({ PreviewCapabilities(isAvailable = desktopPreviewAvailable()) }) { content ->
            scope.launch {
                val result = withContext(Dispatchers.IO) { launchDesktopPreview(content) }
                currentResult(result)
            }
        }
    }
}

private fun desktopPreviewAvailable(): Boolean = try {
    !GraphicsEnvironment.isHeadless() && Desktop.isDesktopSupported() &&
        Desktop.getDesktop().isSupported(Desktop.Action.OPEN)
} catch (_: Exception) {
    false
} catch (_: AWTError) {
    false
} catch (_: LinkageError) {
    false
}

private val previewExtensions = setOf(
    "pdf", "txt", "md", "csv", "json", "rtf",
    "png", "jpg", "jpeg", "webp", "gif", "bmp", "tif", "tiff", "heic", "heif", "avif",
    "mp3", "wav", "m4a", "ogg", "flac", "mp4", "mov", "webm", "mkv",
    "docx", "xlsx", "pptx", "odt", "ods", "odp",
)

internal fun launchDesktopPreview(
    content: PreviewContent,
    isAvailable: () -> Boolean = ::desktopPreviewAvailable,
    open: (File) -> Unit = { Desktop.getDesktop().open(it) },
): PreviewResult = try {
    content.validateMimeType()
    val file = content.file.file
    require(file.isFile && file.canRead()) { "The preview file is missing, unreadable, or a directory" }
    val target = file.canonicalFile
    when {
        file.extension.lowercase() !in previewExtensions || target.extension.lowercase() !in previewExtensions ->
            PreviewResult.Unsupported("The desktop file preview supports only recognized document and media extensions")
        !isAvailable() -> PreviewResult.Unsupported("The desktop environment does not provide a file opener")
        else -> {
            open(target)
            PreviewResult.Opened
        }
    }
} catch (error: UnsupportedOperationException) {
    PreviewResult.Unsupported(error.message ?: "The desktop file opener is unavailable")
} catch (error: Exception) {
    PreviewResult.Error("Could not open the desktop file preview", error)
} catch (error: AWTError) {
    PreviewResult.Error("Could not initialize the desktop file viewer", error)
} catch (error: LinkageError) {
    PreviewResult.Unsupported(error.message ?: "The desktop file opener could not be loaded")
}
