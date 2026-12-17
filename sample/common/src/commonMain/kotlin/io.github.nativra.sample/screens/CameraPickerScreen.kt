package io.github.nativra.sample.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import io.github.nativra.ui.button.AdaptiveButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.nativra.camerapicker.rememberCameraPickerLauncher
import io.github.nativra.core.LocalPlatformContext
import io.github.nativra.io.getName
import io.github.nativra.io.getPath
import io.github.nativra.permissions.ExperimentalPermissionsApi
import io.github.nativra.permissions.Camera
import io.github.nativra.permissions.Permission
import io.github.nativra.permissions.isGranted
import io.github.nativra.permissions.rememberPermissionState
import io.github.nativra.sample.components.SampleScreenScaffold

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun CameraPickerScreen(
    navigateBack: () -> Unit,
) {
    val context = LocalPlatformContext.current

    var fileName by remember { mutableStateOf("") }
    var path by remember { mutableStateOf("") }

    val cameraPickerLauncher = rememberCameraPickerLauncher(
        onResult = { file ->
            fileName = file.getName(context).orEmpty()
            path = file.getPath(context).orEmpty()
        },
    )

    val cameraPermissionState = rememberPermissionState(
        permission = Permission.Camera,
        onPermissionResult = { isGranted ->
            if (isGranted)
                cameraPickerLauncher.launch()
        }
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
                .padding(16.dp)
        ) {
            Text(
                text = "Camera capture using native platform camera APIs. Requires camera permission.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(24.dp))

            AdaptiveButton(
                onClick = {
                    if (cameraPermissionState.status.isGranted) {
                        cameraPickerLauncher.launch()
                    } else {
                        cameraPermissionState.launchPermissionRequest()
                    }
                }
            ) {
                Text("Open Camera")
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "Captured file:",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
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
