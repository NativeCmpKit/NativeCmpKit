// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
package io.github.apdelrahman1911.nativecmpkit.sample.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.github.apdelrahman1911.nativecmpkit.core.LocalPlatformContext
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import io.github.apdelrahman1911.nativecmpkit.io.releaseTemporaryCopy
import io.github.apdelrahman1911.nativecmpkit.picker.FilePickerFileType
import io.github.apdelrahman1911.nativecmpkit.picker.FilePickerSelectionMode
import io.github.apdelrahman1911.nativecmpkit.picker.FilePickerSettings
import io.github.apdelrahman1911.nativecmpkit.picker.ImageRepresentationMode
import io.github.apdelrahman1911.nativecmpkit.picker.rememberFilePickerLauncher
import io.github.apdelrahman1911.nativecmpkit.sample.components.SampleImagePreview
import io.github.apdelrahman1911.nativecmpkit.sample.components.SampleScreenScaffold
import io.github.apdelrahman1911.nativecmpkit.sample.utils.MAX_PICKED_IMAGES
import io.github.apdelrahman1911.nativecmpkit.sample.utils.prepareSampleImage
import io.github.apdelrahman1911.nativecmpkit.ui.button.AdaptiveButton
import io.github.apdelrahman1911.nativecmpkit.ui.toggle.AdaptiveSwitch

@Composable
fun ImagePickerScreen(navigateBack: () -> Unit) {
    val context = LocalPlatformContext.current
    val selection = remember(context) { PickedImageSelection { it.releaseTemporaryCopy(context) } }
    DisposableEffect(selection) { onDispose { selection.dispose() } }
    val files = selection.files
    var isMultiple by remember { mutableStateOf(false) }

    val singlePickerLauncher = rememberFilePickerLauncher(
        type = FilePickerFileType.Image,
        selectionMode = FilePickerSelectionMode.Single,
        settings = FilePickerSettings(
            title = "Pick an image",
            imageRepresentationMode = ImageRepresentationMode.Compatible,
        ),
        onResult = selection::replace,
    )

    val multiplePickerLauncher = rememberFilePickerLauncher(
        type = FilePickerFileType.Image,
        selectionMode = FilePickerSelectionMode.Multiple(MAX_PICKED_IMAGES),
        settings = FilePickerSettings(
            title = "Pick images",
            imageRepresentationMode = ImageRepresentationMode.Compatible,
        ),
        onResult = selection::replace,
    )

    SampleScreenScaffold(
        title = "Image Picker",
        navigateBack = navigateBack,
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
        ) {
            item {
                Column {
                    Text(
                        text = "Select up to $MAX_PICKED_IMAGES images. Previews accept up to 8 MiB and 4 megapixels per image.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Select multiple images?",
                            modifier = Modifier.weight(1f),
                        )
                        AdaptiveSwitch(
                            checked = isMultiple,
                            onCheckedChange = { isMultiple = it },
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    AdaptiveButton(
                        onClick = {
                            if (isMultiple) {
                                multiplePickerLauncher.launch()
                            } else {
                                singlePickerLauncher.launch()
                            }
                        },
                    ) {
                        Text("Pick Image")
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    HorizontalDivider()

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = when {
                            files.isEmpty() -> "No images selected"
                            files.size == 1 -> "1 image picked:"
                            else -> "${files.size} images picked:"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                }
            }

            items(files) { file ->
                SampleImagePreview(
                    file = file,
                    load = { selection.read(file) { prepareSampleImage(file, circleCrop = false) } },
                    contentDescription = "Picked image",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .padding(vertical = 4.dp)
                        .clip(MaterialTheme.shapes.medium),
                )
            }
        }
    }
}

/** All bookkeeping stays on the UI thread; a reader retains its file across suspension. */
internal class PickedImageSelection(
    private val limit: Int = MAX_PICKED_IMAGES,
    private val release: (KmpFile) -> Unit,
) {
    var files by mutableStateOf<List<KmpFile>>(emptyList())
        private set
    private val readers = mutableMapOf<KmpFile, Int>()
    private var disposed = false

    fun replace(picked: List<KmpFile>) {
        val retained = if (disposed) emptyList() else picked.take(limit)
        val discarded = (files + picked).toSet() - retained.toSet()
        files = retained
        discarded.filterNot(readers::containsKey).forEach(release)
    }

    suspend fun <T> read(file: KmpFile, block: suspend () -> T): T {
        check(file in files) { "The image selection has changed." }
        readers[file] = (readers[file] ?: 0) + 1
        try {
            return block()
        } finally {
            val remaining = readers.getValue(file) - 1
            if (remaining == 0) {
                readers.remove(file)
                if (file !in files) release(file)
            } else readers[file] = remaining
        }
    }

    fun dispose() {
        disposed = true
        replace(emptyList())
    }
}
