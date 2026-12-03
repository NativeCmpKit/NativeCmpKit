package io.github.apdelrahman1911.nativecmpkit.camerapicker

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.assertEquals
import kotlin.test.assertFalse

internal fun assertUnsupportedCameraLaunchers(expectedReason: String) {
    val recomposer = Recomposer(EmptyCoroutineContext)
    val composition = Composition(NoUiApplier(), recomposer)
    try {
        val results = mutableListOf<CameraPickerResult>()
        var legacySuccesses = 0
        lateinit var launcher: CameraPickerLauncher
        lateinit var legacy: CameraPickerLauncher
        composition.setContent {
            launcher = rememberCameraPickerResultLauncher { results += it }
            legacy = rememberCameraPickerLauncher { legacySuccesses++ }
        }
        assertFalse(isCameraPickerSupported)
        assertEquals(0, results.size)
        val unavailable = CameraPickerResult.Unavailable(expectedReason)
        launcher.launch()
        assertEquals<List<CameraPickerResult>>(listOf(unavailable), results)
        launcher.launch()
        assertEquals<List<CameraPickerResult>>(listOf(unavailable, unavailable), results)
        legacy.launch()
        assertEquals(0, legacySuccesses)
        assertEquals(2, results.size)
    } finally {
        try { composition.dispose() } finally { recomposer.cancel() }
    }
}

private class NoUiApplier : AbstractApplier<Unit>(Unit) {
    override fun insertTopDown(index: Int, instance: Unit) = error("No UI nodes expected")
    override fun insertBottomUp(index: Int, instance: Unit) = error("No UI nodes expected")
    override fun remove(index: Int, count: Int) = error("No UI nodes expected")
    override fun move(from: Int, to: Int, count: Int) = error("No UI nodes expected")
    override fun onClear() = Unit
}
