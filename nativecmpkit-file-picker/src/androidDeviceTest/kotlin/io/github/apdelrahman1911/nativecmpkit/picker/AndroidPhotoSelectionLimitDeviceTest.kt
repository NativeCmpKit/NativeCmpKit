// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.picker

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.*

/** Real framework contracts/system picker launch; controlled overdelivery is labelled separately.
 * No Robolectric, shell media grant, fake MediaStore maximum, or claimed vendor UI selection. */
@RunWith(AndroidJUnit4::class)
class AndroidPhotoSelectionLimitDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    @Test fun invalidLimitsFailBeforeAnyNativeLaunch() {
        assertTrue(Build.VERSION.SDK_INT >= 34, "Acceptance requires API 34 or later")
        for (limit in listOf(0, -1, Int.MIN_VALUE)) {
            assertFailsWith<IllegalArgumentException> { FilePickerSelectionMode.Multiple(limit) }
        }
    }

    @Test fun photoPickerUsesActualSystemMaximumAndOpensTheNativeActivity() {
        assertTrue(ActivityResultContracts.PickVisualMedia.isPhotoPickerAvailable(context))
        val maximum = MediaStore.getPickImagesMaxLimit()
        assertTrue(maximum >= 2)
        for (requested in listOf(null, 2, Int.MAX_VALUE)) {
            val contract = ActivityResultContracts.PickMultipleVisualMedia(androidPhotoPickerLimit(requested))
            val intent = contract.createIntent(context, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            assertEquals(MediaStore.ACTION_PICK_IMAGES, intent.action)
            assertEquals((requested ?: maximum).coerceAtMost(maximum), intent.getIntExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, -1))
        }
        val single = ActivityResultContracts.PickVisualMedia().createIntent(context, PickVisualMediaRequest())
        assertFalse(single.hasExtra(MediaStore.EXTRA_PICK_IMAGES_MAX))
        val multiple = ActivityResultContracts.PickMultipleVisualMedia(androidPhotoPickerLimit(2))
            .createIntent(context, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        openAndCancelSystemPicker(multiple)
    }

    @Test fun openDocumentUsesNativeMultipleSelectionWithoutAnUnsupportedMaxExtra() {
        val intent = ActivityResultContracts.OpenMultipleDocuments().createIntent(context, arrayOf("image/*"))
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.action)
        assertTrue(intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
        // DocumentsUI has no maximum-count contract. The library must clamp its result.
        assertFalse(intent.hasExtra(MediaStore.EXTRA_PICK_IMAGES_MAX))
        openAndCancelSystemPicker(intent)
    }

    @Test fun bothPublicPickerRoutesClampOverdeliveryToTheLaunchTimeLimit() {
        var type by mutableStateOf<FilePickerFileType>(FilePickerFileType.Image)
        var limit by mutableStateOf<Int?>(2)
        val registry = DeviceResultRegistry()
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        lateinit var launcher: FilePickerLauncher
        val results = mutableListOf<List<Uri>>()
        val errors = mutableListOf<FilePickerException>()
        val picked = (1..4).map { Uri.parse("content://nativecmpkit.limit-fixture/item/$it") }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                launcher = rememberFilePickerLauncher(type, FilePickerSelectionMode.Multiple(limit),
                    onError = { errors += it }, onResult = { files -> results += files.map { it.uri } })
            }
        }
        for (route in listOf(FilePickerFileType.Image, FilePickerFileType.All)) {
            compose.runOnIdle { type = route; limit = 2 }
            compose.waitForIdle()
            compose.runOnIdle {
                launcher.launch()
                assertEquals(if (route == FilePickerFileType.Image) MediaStore.ACTION_PICK_IMAGES else Intent.ACTION_OPEN_DOCUMENT,
                    registry.intent?.action)
                limit = 3
            }
            compose.waitForIdle()
            compose.runOnIdle { registry.deliver(picked) }
            compose.runOnIdle { assertEquals(picked.take(2), results.last()) }
            compose.runOnIdle { launcher.launch(); registry.deliver(picked) }
            compose.runOnIdle { assertEquals(picked.take(3), results.last()) }
            compose.runOnIdle { limit = 1 }
            compose.waitForIdle()
            compose.runOnIdle { launcher.launch(); registry.deliver(picked) }
            compose.runOnIdle { assertEquals(picked.take(1), results.last()) }
            compose.runOnIdle { limit = null }
            compose.waitForIdle()
            compose.runOnIdle { launcher.launch(); registry.deliver(picked) }
            compose.runOnIdle { assertEquals(picked, results.last()) }
        }
        assertEquals(8, results.size)
        assertTrue(errors.isEmpty())
    }

    private fun openAndCancelSystemPicker(intent: Intent) {
        val resolved = assertNotNull(context.packageManager.resolveActivity(intent, 0))
        assertNotEquals(context.packageName, resolved.activityInfo.packageName)
        val automation = instrumentation.uiAutomation
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            compose.waitUntil(10_000) {
                automation.rootInActiveWindow?.packageName?.toString() == resolved.activityInfo.packageName
            }
        } finally {
            // Cancel the actual picker without selecting media or changing OS grants.
            instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            automation.waitForIdle(100, 5_000)
        }
    }

    /** Synthetic overdelivery only: actual contracts parse real framework Intent/ClipData.
     * This checks the public Compose callback, not an assertion about system picker UX. */
    private inner class DeviceResultRegistry : ActivityResultRegistry() {
        var intent: Intent? = null
        private var code = 0
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            code = requestCode
            intent = contract.createIntent(context, input)
        }
        fun deliver(uris: List<Uri>) {
            dispatchResult(code, Activity.RESULT_OK, Intent().apply {
                data = uris.first()
                clipData = ClipData.newRawUri("owned selection", uris.first()).apply {
                    uris.drop(1).forEach { addItem(ClipData.Item(it)) }
                }
            })
        }
    }
}
