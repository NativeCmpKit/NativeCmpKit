// SPDX-License-Identifier: Apache-2.0
@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")

package io.github.apdelrahman1911.nativecmpkit.camerapicker

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.SideEffect
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.*

class CameraScenarioActivity : ComponentActivity() {
    data class Capture(val requestCode: Int, val uri: Uri)

    var launcher: CameraPickerLauncher? = null
        private set
    val captures = mutableListOf<Capture>()
    val results = mutableListOf<CameraPickerResult>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val current = rememberCameraPickerResultLauncher(
                CameraPickerOptions(androidFileProviderAuthority = "$packageName.camera-files"),
            ) {
                assertSame(Looper.getMainLooper(), Looper.myLooper())
                results += it
            }
            SideEffect { launcher = current }
        }
    }

    // Hold the actual TakePicture request so recreation is deterministic. ComponentActivity
    // still saves and restores its real registry alongside the library's Compose state.
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        assertEquals(MediaStore.ACTION_IMAGE_CAPTURE, intent.action)
        val uri = assertNotNull(intent.getParcelableExtra<Uri>(MediaStore.EXTRA_OUTPUT))
        assertEquals("content", uri.scheme)
        assertEquals("$packageName.camera-files", uri.authority)
        captures += Capture(requestCode, uri)
    }
}

@RunWith(AndroidJUnit4::class)
class AndroidCameraScenarioTest {
    @Test fun recreateRestoresTheOriginalReadableCaptureUri() = verifyRestoration(Activity.RESULT_OK)
    @Test fun recreateThenCancelRemovesOnlyTheRestoredOutput() = verifyRestoration(Activity.RESULT_CANCELED)

    private fun verifyRestoration(resultCode: Int) {
        ActivityScenario.launch(CameraScenarioActivity::class.java).use { scenario ->
            lateinit var original: CameraScenarioActivity
            lateinit var originalLauncher: CameraPickerLauncher
            lateinit var capture: CameraScenarioActivity.Capture
            var ownedOutput: File? = null
            var sibling: File? = null
            val expectedBytes = byteArrayOf(2, 3, 5, 7)
            val controlBytes = byteArrayOf(11, 13, 17)
            try {
                awaitLauncher(scenario)
                scenario.onActivity { activity ->
                    original = activity
                    originalLauncher = assertNotNull(activity.launcher)
                    originalLauncher.launch()
                    assertTrue(activity.results.isEmpty())
                    capture = activity.captures.single()
                    val directory = File(activity.cacheDir, "nativecmpkit-camera").canonicalFile
                    val output = File(directory, assertNotNull(capture.uri.lastPathSegment))
                    assertEquals(directory, output.canonicalFile.parentFile)
                    ownedOutput = output
                    assertTrue(output.isFile)
                    sibling = File.createTempFile("capture-control-", ".jpg", directory)
                    checkNotNull(sibling).writeBytes(controlBytes)
                }

                scenario.recreate()
                awaitLauncher(scenario)
                scenario.onActivity { restored ->
                    assertTrue(original.isDestroyed)
                    assertNotSame(original, restored)
                    val restoredLauncher = assertNotNull(restored.launcher)
                    assertNotSame(originalLauncher, restoredLauncher)
                    assertTrue(restored.captures.isEmpty())
                    assertTrue(restored.results.isEmpty())
                    val output = checkNotNull(ownedOutput)
                    assertTrue(output.isFile)
                    restoredLauncher.launch()
                    assertEquals(CameraPickerResult.Busy, restored.results.single())
                    assertTrue(restored.captures.isEmpty())

                    restored.contentResolver.openOutputStream(capture.uri)!!.use { it.write(expectedBytes) }
                    assertTrue(restored.activityResultRegistry.dispatchResult(capture.requestCode, resultCode, Intent()))
                    // A repeated result must not consume the request or deliver a second callback.
                    restored.activityResultRegistry.dispatchResult(capture.requestCode, resultCode, Intent())
                    assertEquals(2, restored.results.size)
                    assertTrue(original.results.isEmpty())
                    if (resultCode == Activity.RESULT_OK) {
                        val result = assertIs<CameraPickerResult.Captured>(restored.results.last())
                        assertEquals(capture.uri, result.file.uri)
                        val bytes = restored.contentResolver.openInputStream(result.file.uri)!!.use { it.readBytes() }
                        assertContentEquals(expectedBytes, bytes)
                    } else {
                        assertEquals(CameraPickerResult.Cancelled, restored.results.last())
                        assertFalse(output.exists())
                    }
                    assertContentEquals(controlBytes, checkNotNull(sibling).readBytes())
                }
            } finally {
                ownedOutput?.delete()
                sibling?.delete()
            }
        }
    }

    private fun awaitLauncher(scenario: ActivityScenario<CameraScenarioActivity>) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = SystemClock.uptimeMillis() + 10_000
        do {
            instrumentation.waitForIdleSync()
            var ready = false
            scenario.onActivity { ready = it.launcher != null }
            if (ready) return
            SystemClock.sleep(20)
        } while (SystemClock.uptimeMillis() < deadline)
        fail("Timed out waiting for the public camera launcher to compose")
    }
}
