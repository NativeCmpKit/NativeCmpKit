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
import java.nio.file.Files
import java.nio.file.LinkOption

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

private val forbiddenIntermediateExtensions = setOf(
    "exe", "bat", "cmd", "com", "msi", "msp", "ps1", "psm1", "vbs", "vbe",
    "js", "jse", "wsf", "wsh", "scr", "pif", "lnk", "hta", "cpl", "dll",
    "sh", "bash", "zsh", "csh", "ksh", "command", "app", "jar", "dmg",
    "pkg", "desktop", "run", "bin", "out", "elf", "html", "htm", "svg",
    "py", "pyw", "rb", "pl", "php", "lua", "awk", "tcl", "kts", "groovy",
    "swift", "scpt", "applescript", "reg", "inf", "xhtml", "mhtml", "xml",
    "iso", "img", "vhd", "vhdx",
)

private val macOsRootSymlinks = setOf("/var", "/tmp", "/etc")

private fun containsDisallowedSymlink(path: java.nio.file.Path): Boolean {
    val isMacOs = System.getProperty("os.name").orEmpty().contains("mac", ignoreCase = true)
    val abs = path.toAbsolutePath().normalize()
    var current: java.nio.file.Path? = abs
    while (current != null && current.nameCount > 0) {
        if (Files.isSymbolicLink(current)) {
            if (!(isMacOs && current.toString() in macOsRootSymlinks)) {
                return true
            }
        }
        current = current.parent
    }
    return false
}

private fun hasAllowedPreviewName(file: File): Boolean {
    val name = file.name
    val parts = name.split('.')
    if (parts.size < 2) return false
    val ext = parts.last().lowercase()
    if (ext !in previewExtensions) return false
    val intermediate = parts.subList(1, parts.lastIndex)
    return intermediate.none { it.lowercase() in forbiddenIntermediateExtensions }
}

internal fun launchDesktopPreview(
    content: PreviewContent,
    isAvailable: () -> Boolean = ::desktopPreviewAvailable,
    open: (File) -> Unit = { Desktop.getDesktop().open(it) },
): PreviewResult = try {
    content.validateMimeType()
    val file = content.file.file
    val path = file.toPath()
    if (path.any { it.toString() == ".." }) {
        PreviewResult.Unsupported("The desktop file preview rejects paths containing parent directory traversal segments")
    } else if (Files.isSymbolicLink(path) || containsDisallowedSymlink(path)) {
        PreviewResult.Unsupported("The desktop file preview does not follow symbolic links")
    } else {
        require(Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) && file.canRead()) {
            "The preview file is missing, unreadable, or a directory"
        }
        val target = path.toRealPath().toFile()
        require(target.isFile && target.canRead()) {
            "The preview file is missing, unreadable, or a directory"
        }
        when {
            !hasAllowedPreviewName(file) || !hasAllowedPreviewName(target) ->
                PreviewResult.Unsupported("The desktop file preview supports only recognized document and media extensions")
            !isAvailable() -> PreviewResult.Unsupported("The desktop environment does not provide a file opener")
            else -> {
                open(target)
                PreviewResult.Opened
            }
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
