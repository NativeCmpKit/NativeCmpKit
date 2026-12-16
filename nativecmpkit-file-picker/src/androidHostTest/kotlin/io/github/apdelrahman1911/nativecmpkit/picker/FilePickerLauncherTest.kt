package io.github.apdelrahman1911.nativecmpkit.picker

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Devices can have the documents app disabled; picking must then fail without crashing. */
@RunWith(RobolectricTestRunner::class)
class FilePickerLauncherTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val registry = RecordingActivityResultRegistry()
    private var result: List<KmpFile>? = null
    private var error: FilePickerException? = null
    private lateinit var launcher: FilePickerLauncher

    @Test
    fun withOnErrorADeviceWithoutADocumentsAppIsAnError() {
        registry.hasDocumentsApp = false
        setContent(type = FilePickerFileType.Pdf, withOnError = true)

        composeRule.runOnIdle { launcher.launch() }
        composeRule.waitForIdle()

        assertNotNull(error)
        assertNull(result)
    }

    @Test
    fun withOnErrorTheFolderPickerReportsAMissingDocumentsApp() {
        registry.hasDocumentsApp = false
        setContent(type = FilePickerFileType.Folder, withOnError = true)

        composeRule.runOnIdle { launcher.launch() }
        composeRule.waitForIdle()

        assertNotNull(error)
    }

    @Test
    fun withoutOnErrorAMissingDocumentsAppDoesNotCrash() {
        registry.hasDocumentsApp = false
        setContent(type = FilePickerFileType.Pdf, withOnError = false)

        composeRule.runOnIdle { launcher.launch() }
        composeRule.waitForIdle()

        assertEquals(emptyList(), result)
    }

    @Test
    fun aPickedFileIsAResultNotAnError() {
        setContent(type = FilePickerFileType.Pdf, withOnError = true)
        val picked = Uri.parse("content://com.android.providers.downloads.documents/document/42")

        composeRule.runOnIdle { launcher.launch() }
        composeRule.runOnIdle { registry.dispatchLast(picked) }
        composeRule.waitForIdle()

        assertEquals(listOf(picked), result?.map { it.uri })
        assertNull(error)
    }

    @Test
    fun aPickedFolderPreservesTheGrantBearingTreeUri() {
        setContent(type = FilePickerFileType.Folder, withOnError = true)
        val tree = DocumentsContract.buildTreeDocumentUri(
            "com.android.externalstorage.documents",
            "primary:Documents",
        )

        composeRule.runOnIdle {
            launcher.launch()
            assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, registry.lastIntent().action)
            registry.dispatchLast(Activity.RESULT_OK, Intent().setData(tree))
        }
        composeRule.waitForIdle()

        assertEquals(listOf(tree), result?.map { it.uri })
        assertNull(error)
    }

    @Test
    fun singleDocumentPickForwardsInitialDirectoryExtra() {
        val initialTree = DocumentsContract.buildTreeDocumentUri(
            "com.android.externalstorage.documents",
            "primary:Documents/Reports",
        ).toString()
        setContent(
            type = FilePickerFileType.Pdf,
            selectionMode = FilePickerSelectionMode.Single,
            settings = FilePickerSettings(initialDirectory = initialTree),
            withOnError = true,
        )

        composeRule.runOnIdle {
            launcher.launch()
            val intent = registry.lastIntent()
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.action)
            assertEquals(false, intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
            @Suppress("DEPRECATION")
            val actualInitialUri = intent.getParcelableExtra<Uri>(DocumentsContract.EXTRA_INITIAL_URI)
            assertEquals(Uri.parse(initialTree), actualInitialUri)
            registry.dispatchLast(Activity.RESULT_CANCELED, Intent())
        }
        composeRule.waitForIdle()
        assertNull(error)
    }

    @Test
    fun multipleDocumentPickForwardsInitialDirectoryExtra() {
        val initialTree = DocumentsContract.buildTreeDocumentUri(
            "com.android.externalstorage.documents",
            "primary:Documents/Reports",
        ).toString()
        setContent(
            type = FilePickerFileType.Pdf,
            selectionMode = FilePickerSelectionMode.Multiple(),
            settings = FilePickerSettings(initialDirectory = initialTree),
            withOnError = true,
        )

        composeRule.runOnIdle {
            launcher.launch()
            val intent = registry.lastIntent()
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.action)
            assertEquals(true, intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
            @Suppress("DEPRECATION")
            val actualInitialUri = intent.getParcelableExtra<Uri>(DocumentsContract.EXTRA_INITIAL_URI)
            assertEquals(Uri.parse(initialTree), actualInitialUri)
            registry.dispatchLast(Activity.RESULT_CANCELED, Intent())
        }
        composeRule.waitForIdle()
        assertNull(error)
    }

    @Test
    fun dotPrefixedAndCommonFallbackExtensionsResolveValidMimeTypes() {
        setContent(
            type = FilePickerFileType.Extension(listOf(".pdf", " .MD ", "yaml", "toml", "gpx")),
            withOnError = true,
        )

        composeRule.runOnIdle {
            launcher.launch()
            val intent = registry.lastIntent()
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.action)
            val mimes = intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)?.toList().orEmpty()
            assertTrue(mimes.contains("application/pdf"), "Expected PDF MIME in $mimes")
            assertTrue(mimes.contains("text/markdown"), "Expected Markdown MIME in $mimes")
            assertTrue(mimes.contains("application/yaml"), "Expected YAML MIME in $mimes")
            assertTrue(mimes.contains("application/toml"), "Expected TOML MIME in $mimes")
            assertTrue(mimes.contains("application/gpx+xml"), "Expected GPX MIME in $mimes")
            registry.dispatchLast(Activity.RESULT_CANCELED, Intent())
        }
        composeRule.waitForIdle()
        assertNull(error)
    }

    @Test
    fun unregisteredExtensionReportsErrorInsteadOfLaunchingEmptyMimeArray() {
        setContent(
            type = FilePickerFileType.Extension(listOf("xnativecmpkitunregisteredext")),
            withOnError = true,
        )

        composeRule.runOnIdle { launcher.launch() }
        composeRule.waitForIdle()

        val reported = assertNotNull(error)
        assertIs<IllegalArgumentException>(reported.cause)
        assertNull(result)
    }

    private fun setContent(
        type: FilePickerFileType,
        withOnError: Boolean,
        selectionMode: FilePickerSelectionMode = FilePickerSelectionMode.Single,
        settings: FilePickerSettings = defaultFilePickerSettings(),
    ) {
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = registry
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                val onResult: (List<KmpFile>) -> Unit = { files -> result = files }
                launcher = if (withOnError) {
                    rememberFilePickerLauncher(
                        type = type,
                        selectionMode = selectionMode,
                        settings = settings,
                        onError = { error = it },
                        onResult = onResult,
                    )
                } else {
                    rememberFilePickerLauncher(
                        type = type,
                        selectionMode = selectionMode,
                        settings = settings,
                        onResult = onResult,
                    )
                }
            }
        }
    }
}
