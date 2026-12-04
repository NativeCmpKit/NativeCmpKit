// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.io

import android.content.ContentResolver
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.FileNotFoundException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Native framework routing for a metadata-only provider with cloud-style document IDs. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class AndroidIoCloudTreeMetadataTest {
    @Test fun cloudTreeMetadataDoesNotDependOnOpeningContent() = runBlocking(Dispatchers.IO) {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val fixture = IoTreeDocumentsFixture("${target.packageName}.io-cloud.documents", CLOUD_FIXTURE_ROOT)
        val provider = fixture.attachProvider(target)
        val resolver = ContentResolver.wrap(provider)
        val context = object : ContextWrapper(target) {
            override fun getContentResolver(): ContentResolver = resolver
        }

        fixture.assertMetadata(context)
        assertEquals(0, provider.openAttempts)
        assertFailsWith<FileNotFoundException> { fixture.child.readByteArray(context) }
        assertFailsWith<FileNotFoundException> { fixture.child.source(context).close() }
        assertEquals(2, provider.openAttempts)
        assertTrue(fixture.child.exists(context))
    }
}
