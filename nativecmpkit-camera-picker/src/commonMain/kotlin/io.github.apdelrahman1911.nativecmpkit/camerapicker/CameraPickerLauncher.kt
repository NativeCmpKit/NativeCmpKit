// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
package io.github.apdelrahman1911.nativecmpkit.camerapicker

import androidx.compose.runtime.Composable
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile


/**
 * Whether this platform has a camera picker implementation. This is true on Android and iOS
 * and false on desktop and web. It does not check hardware, permission or presenter availability.
 * Use [rememberCameraPickerResultLauncher] for the outcome of a specific launch.
 */
expect val isCameraPickerSupported: Boolean

interface CameraPickerLauncher {
    fun launch()
}

/**
 * Legacy success-only adapter. For cancellation/unavailable/errors use
 * [rememberCameraPickerResultLauncher]. Successful cache files belong to the caller; copy them
 * for persistence and delete them when finished. The library deletes only failed/cancelled output.
 */
@Composable
expect fun rememberCameraPickerLauncher(
    onResult: (KmpFile) -> Unit,
): CameraPickerLauncher


