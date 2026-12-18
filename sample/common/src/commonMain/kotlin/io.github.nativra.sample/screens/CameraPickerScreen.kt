@file:OptIn(io.github.nativra.core.ExperimentalNativraApi::class)

package io.github.nativra.sample.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.nativra.camerapicker.CameraPickerResult
import io.github.nativra.camerapicker.rememberCameraPickerResultLauncher
import io.github.nativra.core.LocalPlatformContext
import io.github.nativra.io.KmpFile
import io.github.nativra.io.getName
import io.github.nativra.io.getPath
import io.github.nativra.io.readByteArray
import io.github.nativra.io.releaseTemporaryCopy
import io.github.nativra.permissions.Camera
import io.github.nativra.permissions.ExperimentalPermissionsApi
import io.github.nativra.permissions.Permission
import io.github.nativra.permissions.isGranted
import io.github.nativra.permissions.rememberPermissionState
import io.github.nativra.sample.components.SampleScreenScaffold
import io.github.nativra.ui.button.AdaptiveButton
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun CameraPickerScreen(
    navigateBack: () -> Unit,
) {
    val context = LocalPlatformContext.current
    val scope = rememberCoroutineScope()

    var fileName by remember { mutableStateOf("") }
    var path by remember { mutableStateOf("") }
    var byteCount by remember { mutableStateOf<Int?>(null) }
    var latencyMs by remember { mutableStateOf<Long?>(null) }
    var lastOutcome by remember { mutableStateOf("Idle") }
    var capturedFile by remember { mutableStateOf<KmpFile?>(null) }
    var launchMark by remember { mutableStateOf<TimeSource.Monotonic.ValueTimeMark?>(null) }

    val cameraPickerLauncher = rememberCameraPickerResultLauncher(
        onResult = { result ->
            val elapsed = launchMark?.elapsedNow()?.inWholeMilliseconds
            launchMark = null
            when (result) {
                is CameraPickerResult.Captured -> {
                    capturedFile?.releaseTemporaryCopy(context)
                    capturedFile = result.file
                    fileName = result.file.getName(context).orEmpty()
                    path = result.file.getPath(context).orEmpty()
                    latencyMs = elapsed
                    lastOutcome = "Captured (${elapsed ?: 0} ms)"
                    scope.launch {
                        byteCount = runCatching { result.file.readByteArray(context).size }.getOrNull()
                    }
                }
                CameraPickerResult.Cancelled -> {
                    lastOutcome = "Cancelled (${elapsed ?: 0} ms)"
                }
                CameraPickerResult.Busy -> {
                    lastOutcome = "Busy (in-flight request active)"
                }
                is CameraPickerResult.Unavailable -> {
                    lastOutcome = "Unavailable: ${result.message}"
                }
                is CameraPickerResult.Failed -> {
                    lastOutcome = "Failed(${result.reason}): ${result.message}"
                }
            }
        },
    )

    val cameraPermissionState = rememberPermissionState(
        permission = Permission.Camera,
        onPermissionResult = { isGranted ->
            if (isGranted) {
                launchMark = TimeSource.Monotonic.markNow()
                cameraPickerLauncher.launch()
            } else {
                lastOutcome = "Permission denied"
            }
        },
    )

    SampleScreenScaffold(
        title = "Camera Picker",
        navigateBack = navigateBack,
    ) { padding ->
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Text(
                text = "Camera capture using native platform camera APIs. Requires camera permission.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(20.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AdaptiveButton(
                    onClick = {
                        if (cameraPermissionState.status.isGranted) {
                            launchMark = TimeSource.Monotonic.markNow()
                            cameraPickerLauncher.launch()
                        } else {
                            cameraPermissionState.launchPermissionRequest()
                        }
                    },
                ) {
                    Text("Open Camera")
                }

                if (capturedFile != null) {
                    OutlinedButton(
                        onClick = {
                            capturedFile?.releaseTemporaryCopy(context)
                            capturedFile = null
                            fileName = ""
                            path = ""
                            byteCount = null
                            latencyMs = null
                            lastOutcome = "Temporary capture released"
                        },
                    ) {
                        Text("Release File")
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Outcome: $lastOutcome",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Permission: ${cameraPermissionState.status}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    if (fileName.isEmpty()) {
                        Text(
                            text = "No photo captured",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = "Name: $fileName",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (byteCount != null) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Size: $byteCount bytes • Elapsed: ${latencyMs ?: 0} ms",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Path: $path",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}
