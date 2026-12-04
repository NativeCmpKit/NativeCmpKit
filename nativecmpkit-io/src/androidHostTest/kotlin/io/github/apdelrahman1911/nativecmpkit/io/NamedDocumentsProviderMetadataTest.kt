// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.io

import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowContentResolver
import java.io.FileNotFoundException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class NamedDocumentsProviderMetadataTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test fun externalStorageTreeAndDescendantsUseTheirOwnDocumentMetadata() {
        assertProviderMetadata(IoTreeDocumentsFixture("com.android.externalstorage.documents", "primary:Download/selected"))
    }

    @Test fun downloadsTreeAndDescendantsUseTheirOwnDocumentMetadata() {
        assertProviderMetadata(IoTreeDocumentsFixture("com.android.providers.downloads.documents", "raw:/storage/emulated/0/Download/selected"))
    }

    @Test fun cloudTreeRecoversFromGrantRevocationAndProviderReplacement() {
        val fixture = IoTreeDocumentsFixture("nativecmpkit.io.test.cloud.documents", CLOUD_FIXTURE_ROOT)
        val first = register(fixture)
        fixture.assertMetadata(context)
        val bookmark = assertNotNull(fixture.root.createBookmark(context))
        assertEquals(fixture.tree.toString(), bookmark)

        // A new provider instance starts with fresh state while the persisted tree grant survives.
        val replacement = register(fixture)
        fixture.assertMetadata(context, assertNotNull(KmpFile.fromBookmark(bookmark, context)))
        assertTrue(replacement.queryAttempts > 0)
        assertEquals(0, first.openAttempts)

        replacement.denyMetadata = true
        fixture.root.releaseBookmark(context)
        assertNull(KmpFile.fromBookmark(bookmark, context))
        assertEquals("application/octet-stream", context.contentResolver.getType(fixture.child.uri))
        val queriesBeforeDenial = replacement.queryAttempts
        for (file in listOf(fixture.root, fixture.nested, fixture.child)) {
            fixture.assertUnavailable(context, file)
        }
        assertTrue(replacement.queryAttempts > queriesBeforeDenial)
        assertEquals(0, replacement.openAttempts)

        replacement.denyMetadata = false
        assertEquals(bookmark, fixture.root.createBookmark(context))
        fixture.assertMetadata(context, assertNotNull(KmpFile.fromBookmark(bookmark, context)))
        assertTrue(replacement.queryAttempts > 0)
        assertEquals(0, replacement.openAttempts)
        fixture.root.releaseBookmark(context)
    }

    @Test fun uninstalledProviderHasNoClientOrDocumentMetadata() {
        val fixture = IoTreeDocumentsFixture("nativecmpkit.io.test.uninstalled.documents", "missing:root")
        assertNull(context.contentResolver.acquireUnstableContentProviderClient(fixture.authority))
        for (file in listOf(fixture.root, fixture.rootDocument, fixture.child)) {
            fixture.assertUnavailable(context, file)
        }
    }

    @Test fun missingStreamDoesNotMakeProviderMetadataUnavailable() = runTest {
        val fixture = IoTreeDocumentsFixture("nativecmpkit.io.test.metadata-only.documents", CLOUD_FIXTURE_ROOT)
        val provider = register(fixture)
        fixture.assertMetadata(context)
        assertEquals(0, provider.openAttempts)
        assertFailsWith<FileNotFoundException> { fixture.child.readByteArray(context) }
        assertFailsWith<FileNotFoundException> { fixture.child.source(context).close() }
        assertEquals(2, provider.openAttempts)
        assertTrue(fixture.child.exists(context))
    }

    private fun assertProviderMetadata(fixture: IoTreeDocumentsFixture) {
        val provider = register(fixture)
        fixture.assertMetadata(context)
        assertTrue(provider.queryAttempts > 0)
        assertEquals(0, provider.openAttempts, "Document metadata must never open a stream")
    }

    private fun register(fixture: IoTreeDocumentsFixture): IoTreeDocumentsProvider {
        val provider = fixture.attachProvider(context)
        ShadowContentResolver.registerProviderInternal(fixture.authority, provider)
        return provider
    }
}
