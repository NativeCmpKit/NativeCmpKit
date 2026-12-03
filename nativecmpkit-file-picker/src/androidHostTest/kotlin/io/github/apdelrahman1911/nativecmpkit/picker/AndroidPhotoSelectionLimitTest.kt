package io.github.apdelrahman1911.nativecmpkit.picker

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** Exercises the Photo Picker on API 35 and AndroidX's document fallback on API 28. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35])
class AndroidPhotoSelectionLimitTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val registry = RecordingActivityResultRegistry()
    private val limit = mutableStateOf<Int?>(null)
    private val results = mutableListOf<List<Uri>>()
    private var error: FilePickerException? = null
    private lateinit var launcher: FilePickerLauncher

    private val picked = (1..4).map { Uri.parse("content://picker.test/image/$it") }

    @Test
    fun zeroIsRejectedBeforeEitherPickerCanLaunch() {
        assertFailsWith<IllegalArgumentException> { FilePickerSelectionMode.Multiple(0) }
    }

    @Test
    fun negativeOneIsRejectedBeforeEitherPickerCanLaunch() {
        assertFailsWith<IllegalArgumentException> { FilePickerSelectionMode.Multiple(-1) }
    }

    @Test
    fun unlimitedReturnsEveryResult() {
        checkSelection(null, picked)
    }

    @Test
    fun oneUsesTheSingleResultContract() {
        checkSelection(1, picked.take(1))
    }

    @Test
    fun twoTruncatesAnOverdeliveredResultInOrder() {
        checkSelection(2, picked.take(2))
    }

    @Test
    fun oversizedLimitCapsTheNativeRequestAndKeepsEveryReturnedItem() {
        checkSelection(Int.MAX_VALUE, picked)
    }

    @Test
    fun missingPhotoActivityUsesDocumentFallbackAndRetainsItsLaunchLimit() {
        registry.hasPhotoPicker = false
        setContent(2)
        composeRule.runOnIdle {
            launcher.launch()
            val intent = registry.lastIntent()
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.action)
            assertEquals(true, intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
        }
        composeRule.runOnIdle { limit.value = 1 }
        deliverResult()
        composeRule.runOnIdle {
            launcher.launch()
            val intent = registry.lastIntent()
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.action)
            assertFalse(intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
        }
        deliverResult()
        assertEquals(listOf(picked.take(2), picked.take(1)), results)
        assertNull(error)
    }

    @Test
    fun pendingResultKeepsItsLimitAndTheNextLaunchUsesTheUpdatedLimit() {
        setContent(2)
        launchAndCheckIntent(2)
        composeRule.runOnIdle { limit.value = 3 }
        deliverResult()

        launchAndCheckIntent(3)
        deliverResult()

        assertEquals(listOf(picked.take(2), picked.take(3)), results)
        assertNull(error)
    }

    private fun checkSelection(requested: Int?, expected: List<Uri>) {
        setContent(requested)
        launchAndCheckIntent(requested)
        deliverResult()

        assertEquals(listOf(expected), results)
        assertNull(error)
    }

    private fun setContent(requested: Int?) {
        limit.value = requested
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = registry
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                launcher = rememberFilePickerLauncher(
                    type = FilePickerFileType.Image,
                    selectionMode = FilePickerSelectionMode.Multiple(limit.value),
                    onError = { error = it },
                    onResult = { files -> results += files.map { it.uri } },
                )
            }
        }
    }

    private fun launchAndCheckIntent(requested: Int?) {
        composeRule.runOnIdle {
            launcher.launch()
            val intent = registry.lastIntent()
            if (Build.VERSION.SDK_INT >= 33) {
                assertEquals(MediaStore.ACTION_PICK_IMAGES, intent.action)
                if (requested == 1) {
                    assertFalse(intent.hasExtra(MediaStore.EXTRA_PICK_IMAGES_MAX))
                } else {
                    val platformMaximum = MediaStore.getPickImagesMaxLimit()
                    assertEquals(
                        (requested ?: platformMaximum).coerceAtMost(platformMaximum),
                        intent.getIntExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, -1),
                    )
                }
            } else {
                assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.action)
                assertEquals(requested != 1, intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
            }
        }
    }

    private fun deliverResult() {
        val intent = Intent().apply {
            data = picked.first()
            clipData = ClipData.newRawUri("picked", picked.first()).apply {
                picked.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
        }
        composeRule.runOnIdle { registry.dispatchLast(Activity.RESULT_OK, intent) }
        composeRule.waitForIdle()
    }
}
