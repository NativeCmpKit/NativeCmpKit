package io.github.apdelrahman1911.nativecmpkit.sample.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.size.Precision
import coil3.size.Scale
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import io.github.apdelrahman1911.nativecmpkit.sample.utils.IMAGE_OUTPUT_EDGE
import io.github.apdelrahman1911.nativecmpkit.sample.utils.SampleImageException
import kotlinx.coroutines.CancellationException

private sealed interface Preview {
    data object Loading : Preview
    data class Ready(val bytes: ByteArray) : Preview
    data class Failed(val message: String) : Preview
}

/** Only a composed lazy row opens its image; leaving composition cancels its queued/read work. */
@Composable
internal fun SampleImagePreview(
    file: KmpFile,
    load: suspend () -> ByteArray,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    key(file) {
        val preview by produceState<Preview>(Preview.Loading, file) {
            value = Preview.Loading
            value = try {
                Preview.Ready(load())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Preview.Failed((failure as? SampleImageException)?.message ?: "This image cannot be previewed.")
            }
        }
        var displayFailed by remember(file) { mutableStateOf(false) }
        val context = LocalPlatformContext.current
        Box(modifier, contentAlignment = Alignment.Center) {
            when (val current = preview) {
                Preview.Loading -> Text("Loading image…")
                is Preview.Failed -> Text(current.message)
                is Preview.Ready -> if (displayFailed) Text("This image cannot be previewed.") else AsyncImage(
                    model = remember(context, current.bytes) {
                        sampleImagePreviewRequest(context, current.bytes)
                    },
                    contentDescription = contentDescription,
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Fit,
                    onError = { displayFailed = true },
                )
            }
        }
    }
}

internal fun sampleImagePreviewRequest(context: coil3.PlatformContext, bytes: ByteArray): ImageRequest =
    ImageRequest.Builder(context)
        .data(bytes)
        .size(IMAGE_OUTPUT_EDGE)
        .scale(Scale.FIT)
        .precision(Precision.INEXACT)
        .memoryCachePolicy(CachePolicy.DISABLED)
        .diskCachePolicy(CachePolicy.DISABLED)
        .build()
