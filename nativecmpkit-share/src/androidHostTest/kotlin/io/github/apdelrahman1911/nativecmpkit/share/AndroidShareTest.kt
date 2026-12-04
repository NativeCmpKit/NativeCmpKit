@file:OptIn(io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi::class)

package io.github.apdelrahman1911.nativecmpkit.share

import android.app.Activity
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ProviderInfo
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import kotlin.test.*

/** Real library intents/FileProvider/cache files under Robolectric, not recipient-device grants. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidShareTest {
    private val providerId = java.util.UUID.randomUUID().toString().replace("-", "")
    private val application: Application get() = RuntimeEnvironment.getApplication()
    private val authority: String get() = "${application.packageName}.nativecmpkit.test.$providerId"
    private val options: ShareOptions get() = ShareOptions(androidFileProviderAuthority = authority)

    private fun installProvider(providerAuthority: String = authority, provider: FileProvider = FileProvider()) {
        val resources = application.resources
        val xml = sequenceOf(application.packageName, "io.github.apdelrahman1911.nativecmpkit.nativecmpkitshare")
            .map { resources.getIdentifier("nativecmpkit_share_test_paths", "xml", it) }.firstOrNull { it != 0 }
        assertNotNull(xml, "Android host test resources must be merged for the real FileProvider test")
        val info = ProviderInfo().apply {
            name = FileProvider::class.java.name
            packageName = application.packageName
            authority = providerAuthority
            exported = false
            grantUriPermissions = true
            metaData = Bundle().apply { putInt("android.support.FILE_PROVIDER_PATHS", xml) }
        }
        shadowOf(application.packageManager).addOrUpdateProvider(info)
        provider.attachInfo(application, info)
        ShadowContentResolver.registerProviderInternal(providerAuthority, provider)
    }

    private fun withFile(action: (File) -> Unit) {
        val directory = File(application.cacheDir, "nativecmpkit-share-test").apply { mkdirs() }
        val file = File.createTempFile("share-", ".txt", directory).apply { writeText("recipient fixture") }
        try { action(file) } finally { file.delete() }
    }

    @Test fun previewPreservesContentUriAndAddsOnlyReadAccess() {
        installProvider()
        withFile { file ->
            val uri = FileProvider.getUriForFile(application, authority, file)
            val intent = PreviewContent(KmpFile(uri), "Preview", " Text/Plain ").toPreviewIntent(application)
            assertEquals(Intent.ACTION_VIEW, intent.action)
            assertEquals(uri, intent.data)
            assertEquals(uri, intent.clipData!!.getItemAt(0).uri)
            assertEquals("text/plain", intent.type)
            assertEquals("Preview", intent.getStringExtra(Intent.EXTRA_TITLE))
            assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
            assertEquals(PreviewResult.Opened, dispatchAndroidPreview(application, intent))
            assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        }
    }

    @Test fun previewConvertsLocalFileUsingProviderAndInfersMime() {
        val defaultAuthority = "${application.packageName}.provider"
        installProvider(defaultAuthority)
        withFile { file ->
            val intent = PreviewContent(KmpFile(Uri.fromFile(file))).toPreviewIntent(application)
            assertEquals(defaultAuthority, intent.data?.authority)
            assertEquals("text/plain", intent.type)
            val contents = application.contentResolver.openInputStream(assertNotNull(intent.data))
            assertEquals("recipient fixture", contents!!.bufferedReader().use { it.readText() })
        }
    }

    @Test fun previewRejectsWrongSchemeMissingLocalFileAndMalformedMime() {
        withFile { file ->
            assertFailsWith<IllegalArgumentException> {
                PreviewContent(KmpFile(Uri.fromFile(file)), mimeType = "text/*").toPreviewIntent(application)
            }
            assertTrue(file.delete())
            assertFailsWith<IllegalArgumentException> {
                PreviewContent(KmpFile(Uri.fromFile(file))).toPreviewIntent(application)
            }
        }
        assertFailsWith<IllegalArgumentException> {
            PreviewContent(KmpFile(Uri.parse("https://example.invalid/file.txt"))).toPreviewIntent(application)
        }
    }

    @Test fun previewRejectsMissingProviderFile() {
        installProvider()
        withFile { file ->
            val uri = FileProvider.getUriForFile(application, authority, file)
            assertTrue(file.delete())
            assertFailsWith<java.io.FileNotFoundException> {
                PreviewContent(KmpFile(uri)).toPreviewIntent(application)
            }
        }
    }

    @Test fun previewRejectsLocalFileWhenOnlyAnUnrelatedAuthorityIsRegistered() {
        installProvider()
        val host = object : ContextWrapper(application) {
            override fun getPackageName(): String = "${application.packageName}.${providerId}"
        }
        withFile { file ->
            val failure = assertFailsWith<IllegalArgumentException> {
                PreviewContent(KmpFile(Uri.fromFile(file))).toPreviewIntent(host)
            }
            assertContains(failure.message.orEmpty(), "${host.packageName}.provider")
            assertNull(shadowOf(application).nextStartedActivity)
        }
    }

    @Test fun previewRechecksReadAccessDuringPreparation() {
        var readable = true
        val revoked = SecurityException("fixture URI read access revoked")
        installProvider(provider = object : FileProvider() {
            override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
                if (!readable) throw revoked
                return super.openFile(uri, mode)
            }
        })
        withFile { file ->
            val uri = FileProvider.getUriForFile(application, authority, file)
            val content = PreviewContent(KmpFile(uri))
            assertEquals(uri, content.toPreviewIntent(application).data)

            readable = false
            assertSame(revoked, assertFailsWith<SecurityException> { content.toPreviewIntent(application) })
            assertNull(shadowOf(application).nextStartedActivity)
        }
    }

    @Test fun previewReportsNoViewerAndRevokedAccess() {
        val notFound = object : ContextWrapper(application) {
            override fun startActivity(intent: Intent) { throw ActivityNotFoundException("fixture") }
        }
        assertIs<PreviewResult.Unsupported>(dispatchAndroidPreview(notFound, Intent(Intent.ACTION_VIEW)))
        val denied = SecurityException("fixture")
        val inaccessible = object : ContextWrapper(application) {
            override fun startActivity(intent: Intent) { throw denied }
        }
        assertSame(denied, assertIs<PreviewResult.Error>(dispatchAndroidPreview(inaccessible, Intent(Intent.ACTION_VIEW))).cause)
    }

    @Test fun previewRefusesToLaunchFromFinishingActivity() {
        val host = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val activity = host.get()
            activity.finish()
            assertIs<PreviewResult.Error>(dispatchAndroidPreview(activity, Intent(Intent.ACTION_VIEW)))
            assertNull(shadowOf(activity).nextStartedActivity)
        } finally {
            host.pause().stop().destroy()
        }
    }

    @Test fun previewRejectsDestroyedActivityAndCanLaunchFromRecreatedActivity() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val original = host.get()
            val prepared = Intent(Intent.ACTION_VIEW)
            host.recreate()
            val replacement = host.get()
            assertNotSame(original, replacement)
            assertTrue(original.isDestroyed)

            assertIs<PreviewResult.Error>(dispatchAndroidPreview(ContextWrapper(original), prepared))
            assertNull(shadowOf(original).nextStartedActivity)

            val freshIntent = Intent(Intent.ACTION_VIEW)
            assertEquals(PreviewResult.Opened, dispatchAndroidPreview(ContextWrapper(replacement), freshIntent))
            assertEquals(Intent.ACTION_VIEW, shadowOf(replacement).nextStartedActivity.action)
            assertEquals(0, freshIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    @Test fun localFileIsConvertedToAReadableContentUriWithReadGrant() {
        installProvider()
        withFile { file ->
            val intent = ShareContent.File(KmpFile(Uri.fromFile(file)), "text/plain", "subject").toShareIntent(application, options)
            val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
            assertEquals("content", uri.scheme)
            assertEquals(authority, uri.authority)
            assertEquals(uri, intent.clipData!!.getItemAt(0).uri)
            assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            assertEquals("subject", intent.getStringExtra(Intent.EXTRA_SUBJECT))
            assertEquals("recipient fixture", application.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() })
        }
    }

    @Test @Config(sdk = [23]) fun api23AlsoUsesTheConfiguredFileProvider() = localFileIsConvertedToAReadableContentUriWithReadGrant()

    @Test fun existingContentUrisArePreservedInAllMultiFileGrants() {
        installProvider()
        withFile { first -> withFile { second ->
            val uris = listOf(first, second).map { FileProvider.getUriForFile(application, authority, it) }
            val intent = ShareContent.Files(uris.map(::KmpFile), "text/plain").toShareIntent(application, options)
            assertEquals(Intent.ACTION_SEND_MULTIPLE, intent.action)
            assertEquals(uris, assertNotNull(intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)).toList())
            assertEquals(uris, (0 until intent.clipData!!.itemCount).map { intent.clipData!!.getItemAt(it).uri })
            assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        } }
    }

    @Test fun everyShareIntentKeepsOptionalSubjectSeparateFromItsPayload() {
        installProvider()
        withFile { first -> withFile { second ->
            val uris = listOf(second, first).map { FileProvider.getUriForFile(application, authority, it) }
            for (subject in listOf(null, "", "Mail subject – π")) {
                val text = "original body"
                val url = "https://example.invalid/path?query=%20"
                val textIntent = ShareContent.Text(text, subject).toShareIntent(application, options)
                val urlIntent = ShareContent.Url(url, subject).toShareIntent(application, options)
                val fileIntent = ShareContent.File(KmpFile(uris[0]), "text/plain", subject).toShareIntent(application, options)
                val filesIntent = ShareContent.Files(uris.map(::KmpFile), "text/plain", subject).toShareIntent(application, options)
                for (intent in listOf(textIntent, urlIntent, fileIntent, filesIntent)) {
                    assertEquals(subject != null, intent.hasExtra(Intent.EXTRA_SUBJECT))
                    assertEquals(subject, intent.getStringExtra(Intent.EXTRA_SUBJECT))
                }
                assertEquals(text, textIntent.getStringExtra(Intent.EXTRA_TEXT))
                assertEquals(url, urlIntent.getStringExtra(Intent.EXTRA_TEXT))
                assertEquals(uris[0], fileIntent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
                assertEquals(uris, filesIntent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.toList())
            }
        } }
    }

    @Test fun missingProviderAndOutsideConfiguredRootAreExplicitFailures() {
        withFile { file ->
            val content = ShareContent.File(KmpFile(Uri.fromFile(file)), "text/plain")
            val absent = launchAndroidShare(application, content, ShareOptions(androidFileProviderAuthority = "missing.provider"))
            assertEquals(ShareFailureReason.Configuration, assertIs<ShareOutcome.Failed>(absent).reason)
        }
        installProvider()
        val outside = File.createTempFile("not-shared-", ".txt", application.cacheDir)
        try {
            val result = launchAndroidShare(application, ShareContent.File(KmpFile(Uri.fromFile(outside)), "text/plain"), options)
            assertEquals(ShareFailureReason.Configuration, assertIs<ShareOutcome.Failed>(result).reason)
            assertTrue(outside.exists())
        } finally { outside.delete() }
    }

    @Test fun presentedStageAndApplicationContextFlagsAreTruthful() {
        assertEquals(ShareOutcome.Presented, launchAndroidShare(application, ShareContent.Text("fixture"), options))
        val chooser = shadowOf(application).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertTrue(chooser.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test fun throwingApplicationResultCallbackIsNotReclassifiedOrInvokedTwice() {
        var calls = 0
        val expected = IllegalStateException("application result")
        val thrown = assertFailsWith<IllegalStateException> {
            deliverAndroidShareResult(application, ShareContent.Text("fixture"), options) {
                calls++
                assertEquals(ShareOutcome.Presented, it)
                throw expected
            }
        }
        assertSame(expected, thrown)
        assertEquals(1, calls)
    }

    @Test fun platformLaunchFailureIsOneFailureInsteadOfACompletedShare() {
        val context = object : ContextWrapper(application) {
            override fun startActivity(intent: Intent) { throw ActivityNotFoundException("no chooser") }
        }
        val results = mutableListOf<ShareOutcome>()
        deliverAndroidShareResult(context, ShareContent.Text("fixture"), options, results::add)
        assertEquals(ShareFailureReason.Platform, assertIs<ShareOutcome.Failed>(results.single()).reason)
    }

    @Test fun invalidSchemesAndEmptyCollectionsNeverStartAnActivity() {
        val invalid = ShareContent.File(KmpFile(Uri.parse("https://example.invalid/file")), "text/plain")
        assertIs<ShareOutcome.Failed>(launchAndroidShare(application, invalid, options))
        assertIs<ShareOutcome.Failed>(launchAndroidShare(application, ShareContent.Files(emptyList(), "text/plain"), options))
        assertNull(shadowOf(application).nextStartedActivity)
    }
}
