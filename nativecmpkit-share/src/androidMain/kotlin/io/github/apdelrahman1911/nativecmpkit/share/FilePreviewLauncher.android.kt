@file:OptIn(io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi::class)

package io.github.apdelrahman1911.nativecmpkit.share

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import io.github.apdelrahman1911.nativecmpkit.io.getMimeType
import io.github.apdelrahman1911.nativecmpkit.io.isDirectory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@ExperimentalNativeCmpKitApi
@Composable
actual fun rememberFilePreviewLauncher(onResult: (PreviewResult) -> Unit): FilePreviewLauncher {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentContext by rememberUpdatedState(context)
    val currentResult by rememberUpdatedState(onResult)
    return remember(scope) {
        FilePreviewLauncher({ PreviewCapabilities(isAvailable = true) }) { content ->
            scope.launch {
                val requestContext = currentContext
                val prepared = try {
                    Result.success(withContext(Dispatchers.IO) { content.toPreviewIntent(requestContext) })
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Result.failure(error)
                }
                ensureActive()
                if (requestContext !== currentContext) return@launch
                val result = prepared.fold(
                    onSuccess = { dispatchAndroidPreview(requestContext, it) },
                    onFailure = { PreviewResult.Error("Could not prepare the Android file preview", it) },
                )
                currentResult(result)
            }
        }
    }
}

internal fun PreviewContent.toPreviewIntent(context: Context): Intent {
    validateMimeType()
    val source = file.uri
    val uri = when (source.scheme) {
        "content" -> {
            require(!source.authority.isNullOrBlank() && !source.path.isNullOrBlank() && source.path != "/") {
                "A preview content URI needs an authority and a file path"
            }
            require(!file.isDirectory(context)) { "A preview needs a file" }
            source
        }
        "file" -> {
            require(source.authority.isNullOrEmpty()) { "A preview file URI must be local" }
            val path = requireNotNull(source.path) { "A preview file URI needs a path" }
            val localFile = File(path)
            require(localFile.isAbsolute && localFile.isFile && localFile.canRead()) { "The preview file is missing or unreadable" }
            FileProvider.getUriForFile(context, "${context.packageName}.provider", localFile)
        }
        else -> throw IllegalArgumentException("Android preview requires a content or local file URI")
    }
    // Open and close the provider's descriptor without reading the payload. This catches
    // missing files and revoked grants even when the provider cannot supply query metadata.
    val resolver = context.contentResolver
    requireNotNull(resolver.openAssetFileDescriptor(uri, "r")) { "The preview URI is unreadable" }.close()
    val mime = mimeType?.let(::previewMimeType)
        ?: file.getMimeType(context)?.let(::previewMimeType)
        ?: "application/octet-stream"

    return Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mime)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        clipData = ClipData.newRawUri(title ?: "File preview", uri)
        title?.let { putExtra(Intent.EXTRA_TITLE, it) }
    }
}

internal fun dispatchAndroidPreview(context: Context, intent: Intent): PreviewResult {
    val activity = context.findActivity()
    if (activity != null && (activity.isFinishing || activity.isDestroyed || activity.isChangingConfigurations)) {
        return PreviewResult.Error("The Android preview activity is no longer available")
    }
    if (activity == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return try {
        // The system resolves implicit intents at startActivity. Pre-querying can hide installed
        // viewers under Android 11+ package visibility rules.
        context.startActivity(intent)
        PreviewResult.Opened
    } catch (_: ActivityNotFoundException) {
        PreviewResult.Unsupported("No installed Android app can preview this file type")
    } catch (error: Exception) {
        PreviewResult.Error("Could not open the Android file preview", error)
    }
}
