// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
package io.github.apdelrahman1911.nativecmpkit.picker

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import io.github.apdelrahman1911.nativecmpkit.core.InternalNativeCmpKitApi
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import io.github.apdelrahman1911.nativecmpkit.io.initializeKmpFileContext
import java.util.Locale

@Composable
actual fun rememberFilePickerLauncher(
    type: FilePickerFileType,
    selectionMode: FilePickerSelectionMode,
    settings: FilePickerSettings,
    onResult: (List<KmpFile>) -> Unit,
): FilePickerLauncher = rememberFilePickerLauncher(type, selectionMode, settings, { onResult(emptyList()) }, onResult)

@OptIn(InternalNativeCmpKitApi::class)
@Composable
actual fun rememberFilePickerLauncher(
    type: FilePickerFileType,
    selectionMode: FilePickerSelectionMode,
    settings: FilePickerSettings,
    onError: (FilePickerException) -> Unit,
    onResult: (List<KmpFile>) -> Unit,
): FilePickerLauncher {
    initializeKmpFileContext(LocalContext.current.applicationContext)
    val currentType by rememberUpdatedState(type)
    val currentMode by rememberUpdatedState(selectionMode)
    val currentSettings by rememberUpdatedState(settings)
    val currentOnResult by rememberUpdatedState(onResult)
    val currentOnError by rememberUpdatedState(onError)
    val pending = rememberSaveable(saver = PendingPickRequest.Saver) { PendingPickRequest() }
    val receive: (List<Uri>) -> Unit = { uris ->
        val request = pending.consume()
        if (request != null) {
            val result = (request.limit?.let { uris.take(it) } ?: uris).map(::KmpFile)
            currentOnResult(result)
        }
    }
    // Register stable launchers outside mode/type branches: recomposition cannot remove an
    // in-flight ActivityResult registration. All callbacks use its saved launch-time limit.
    val singleDocument = rememberLauncherForActivityResult(OpenDocumentWithInitialDirectory()) { receive(listOfNotNull(it)) }
    val multipleDocuments = rememberLauncherForActivityResult(OpenMultipleDocumentsWithInitialDirectory(), receive)
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { receive(listOfNotNull(it)) }
    val singleMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { receive(listOfNotNull(it)) }
    val nativeLimit = androidPhotoPickerLimit((selectionMode as? FilePickerSelectionMode.Multiple)?.maxItems)
    val multipleMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(nativeLimit), receive)

    return remember {
        FilePickerLauncher(type, selectionMode) launch@{
            val launchType = currentType
            val launchMode = currentMode
            val initialDir = currentSettings.initialDirectory
            var accepted = false
            val failure = try {
                pending.begin(launchMode)
                accepted = true
                val single = !launchMode.allowsMultipleSelection()
                when {
                    launchType == FilePickerFileType.Folder -> folder.launch(initialDir?.takeIf(String::isNotBlank)?.let(Uri::parse))
                    launchType.isVisualMedia() -> {
                        try {
                            if (single) singleMedia.launch(launchType.toPickVisualMediaRequest())
                            else multipleMedia.launch(launchType.toPickVisualMediaRequest())
                        } catch (_: ActivityNotFoundException) {
                            val fallbackInput = OpenDocumentInput(launchType.toVisualMediaMimeTypes(), initialDir)
                            if (single) singleDocument.launch(fallbackInput)
                            else multipleDocuments.launch(fallbackInput)
                        }
                    }
                    single -> singleDocument.launch(OpenDocumentInput(launchType.toMimeTypes(), initialDir))
                    else -> multipleDocuments.launch(OpenDocumentInput(launchType.toMimeTypes(), initialDir))
                }
                null
            } catch (error: Exception) {
                if (accepted) pending.consume()
                FilePickerException("Could not open the file picker", error)
            }
            if (failure != null) currentOnError(failure)
        }
    }
}

internal fun androidPhotoPickerLimit(requested: Int?): Int {
    val platformMaximum = if (Build.VERSION.SDK_INT >= 33) MediaStore.getPickImagesMaxLimit() else Int.MAX_VALUE
    // The multiple contract requires >=2; a requested count of one uses the single contract.
    return (requested ?: platformMaximum).coerceIn(2, platformMaximum.coerceAtLeast(2))
}

internal class PendingPickRequest {
    private var current: Request? = null
    fun begin(mode: FilePickerSelectionMode) {
        check(current == null) { "A picker is already open" }
        current = Request(mode.resultLimit())
    }
    fun consume(): Request? = current.also { current = null }
    class Request(val limit: Int?)
    companion object {
        val Saver: Saver<PendingPickRequest, List<Int>> = Saver(
            save = { listOf(if (it.current == null) 0 else 1, it.current?.limit ?: 0) },
            restore = { saved -> PendingPickRequest().apply { if (saved[0] == 1) current = Request(saved[1].takeIf { it > 0 }) } },
        )
    }
}

internal class OpenDocumentInput(
    val mimeTypes: Array<String>,
    val initialDirectory: String?,
)

private fun Intent.applyInitialDirectory(initialDirectory: String?): Intent = apply {
    val trimmed = initialDirectory?.trim().orEmpty()
    if (Build.VERSION.SDK_INT >= 26 && trimmed.isNotEmpty()) {
        putExtra(DocumentsContract.EXTRA_INITIAL_URI, Uri.parse(trimmed))
    }
}

internal class OpenDocumentWithInitialDirectory : ActivityResultContract<OpenDocumentInput, Uri?>() {
    private val delegate = ActivityResultContracts.OpenDocument()

    override fun createIntent(context: Context, input: OpenDocumentInput): Intent =
        delegate.createIntent(context, input.mimeTypes).applyInitialDirectory(input.initialDirectory)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        delegate.parseResult(resultCode, intent)
}

internal class OpenMultipleDocumentsWithInitialDirectory : ActivityResultContract<OpenDocumentInput, List<Uri>>() {
    private val delegate = ActivityResultContracts.OpenMultipleDocuments()

    override fun createIntent(context: Context, input: OpenDocumentInput): Intent =
        delegate.createIntent(context, input.mimeTypes).applyInitialDirectory(input.initialDirectory)

    override fun parseResult(resultCode: Int, intent: Intent?): List<Uri> =
        delegate.parseResult(resultCode, intent)
}

/**
 * Additional MIME type mappings for extensions where [MimeTypeMap] may
 * return only one variant or omit common developer/modern formats, causing
 * files to be missing in the picker.
 */
private val extensionMimeTypeFallbacks = mapOf(
    "avif" to listOf("image/avif"),
    "csv" to listOf("text/csv", "text/comma-separated-values", "application/csv"),
    "gpx" to listOf("application/gpx+xml", "application/xml", "text/xml"),
    "heic" to listOf("image/heic"),
    "heif" to listOf("image/heif"),
    "json" to listOf("application/json"),
    "markdown" to listOf("text/markdown", "text/plain"),
    "md" to listOf("text/markdown", "text/plain"),
    "pdf" to listOf("application/pdf"),
    "svg" to listOf("image/svg+xml"),
    "toml" to listOf("application/toml", "text/plain"),
    "txt" to listOf("text/plain"),
    "webp" to listOf("image/webp"),
    "xml" to listOf("application/xml", "text/xml"),
    "yaml" to listOf("application/yaml", "application/x-yaml", "text/yaml", "text/plain"),
    "yml" to listOf("application/yaml", "application/x-yaml", "text/yaml", "text/plain"),
    "zip" to listOf("application/zip"),
)

/**
 * Resolves MIME types for a [FilePickerFileType], handling extensions that need
 * multiple MIME type variants to work reliably across devices.
 *
 * For [FilePickerFileType.Extension], leading dots and surrounding whitespace are
 * normalized and unregistered extensions that resolve to no MIME types fail fast
 * with [IllegalArgumentException] instead of passing an empty MIME array to SAF.
 */
internal fun FilePickerFileType.toMimeTypes(): Array<String> {
    if (this is FilePickerFileType.Extension) {
        val mimeTypeMap = MimeTypeMap.getSingleton()
        val unresolved = mutableListOf<String>()
        val resolved = value.flatMap { rawExt ->
            val lowerExt = rawExt.trim().removePrefix(".").lowercase(Locale.ROOT)
            require(lowerExt.isNotEmpty() && lowerExt.none { it == '/' || it == '\\' || it == '*' || it.isWhitespace() }) {
                "Invalid file extension filter: '$rawExt'"
            }
            val systemType = mimeTypeMap.getMimeTypeFromExtension(lowerExt)
            val fallbacks = extensionMimeTypeFallbacks[lowerExt]
            val types = ((fallbacks ?: emptyList()) + listOfNotNull(systemType)).distinct()
            if (types.isEmpty()) {
                unresolved += rawExt
            }
            types
        }.distinct()
        require(resolved.isNotEmpty()) {
            "No Android MIME types registered for extension(s): ${unresolved.ifEmpty { extensions }.joinToString(", ")}"
        }
        return resolved.toTypedArray()
    }
    val types = value.map(String::trim).filter(String::isNotEmpty)
    require(types.isNotEmpty()) { "At least one MIME type is required." }
    return types.toTypedArray()
}

internal fun FilePickerFileType.toVisualMediaMimeTypes(): Array<String> {
    return when (this) {
        FilePickerFileType.Image -> arrayOf(FilePickerFileType.ImageContentType)
        FilePickerFileType.Video -> arrayOf(FilePickerFileType.VideoContentType)
        else -> arrayOf(FilePickerFileType.ImageContentType, FilePickerFileType.VideoContentType)
    }
}

internal fun FilePickerFileType.toPickVisualMediaRequest(): PickVisualMediaRequest {
    return when (this) {
        FilePickerFileType.Image -> PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        FilePickerFileType.Video -> PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
        else -> PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
    }
}

internal fun FilePickerFileType.isVisualMedia(): Boolean {
    return when (this) {
        FilePickerFileType.Image -> true
        FilePickerFileType.Video -> true
        FilePickerFileType.ImageVideo -> true
        else -> false
    }
}

@Stable
actual class FilePickerLauncher actual constructor(
    type: FilePickerFileType,
    selectionMode: FilePickerSelectionMode,
    private val onLaunch: () -> Unit,
) {
    actual fun launch() {
        onLaunch()
    }
}
