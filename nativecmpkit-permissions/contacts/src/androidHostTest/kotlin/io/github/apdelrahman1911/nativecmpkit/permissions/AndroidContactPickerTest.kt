package io.github.apdelrahman1911.nativecmpkit.permissions

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.Data
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class AndroidContactPickerTest {
    private val app = RuntimeEnvironment.getApplication()
    private val picked = Contacts.CONTENT_LOOKUP_URI.buildUpon().appendPath("lookup-key").appendPath("42").build()
    private val entity = picked.buildUpon().appendPath(Contacts.Entity.CONTENT_DIRECTORY).build()
    private val provider = ContactProvider().apply {
        attachInfo(app, ProviderInfo().apply { authority = ContactsContract.AUTHORITY })
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, this)
    }

    @Test fun scopedAccessUsesOnlyTheSelectedContactRoutes() {
        assertEquals(contactWithData, readPickedContact(app.contentResolver, picked, false))
        assertEquals(listOf(picked, entity), provider.queries)
    }

    @Test fun scopedDenialReturnsPermittedFieldsWithoutQueryingGlobalData() {
        provider.denyScopedData = true
        assertEquals(contactWithData.copy(phoneNumbers = emptyList(), emails = emptyList()), readPickedContact(app.contentResolver, picked, false))
        assertEquals(listOf(picked, entity), provider.queries)
    }

    @Test fun existingPermissionAllowsAnIdConstrainedFallback() {
        provider.denyScopedData = true
        assertEquals(contactWithData, readPickedContact(app.contentResolver, picked, true))
        assertEquals(listOf(picked, entity, Data.CONTENT_URI), provider.queries)
    }

    @Test fun invalidAuthorityAndEmptySelectionFailSafely() {
        assertFailsWith<IllegalArgumentException> {
            readPickedContact(app.contentResolver, Uri.parse("content://other/42"), true)
        }
        assertEquals(emptyList(), provider.queries)
        provider.missing = true
        assertFailsWith<IllegalStateException> { readPickedContact(app.contentResolver, picked, false) }
        assertEquals(listOf(picked), provider.queries)
    }

    private val contactWithData = PickedContact("42", "Contact Example", listOf("5550100"), listOf("contact@example.com"))

    private inner class ContactProvider : ContentProvider() {
        val queries = mutableListOf<Uri>()
        var denyScopedData = false
        var missing = false

        override fun onCreate(): Boolean = true
        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            queries += uri
            if (uri == picked) {
                return MatrixCursor(arrayOf(Contacts._ID, Contacts.DISPLAY_NAME)).apply {
                    if (!missing) addRow(arrayOf("42", "Contact Example"))
                }
            }
            if (uri == entity && denyScopedData) throw SecurityException("Only the original URI is granted")
            if (uri == Data.CONTENT_URI) {
                assertEquals("${Data.CONTACT_ID} = ?", selection)
                assertEquals(listOf("42"), selectionArgs?.toList())
            }
            return MatrixCursor(arrayOf(Data.MIMETYPE, Data.DATA1)).apply {
                addRow(arrayOf(Phone.CONTENT_ITEM_TYPE, "5550100"))
                addRow(arrayOf(Phone.CONTENT_ITEM_TYPE, "5550100"))
                addRow(arrayOf(Email.CONTENT_ITEM_TYPE, "contact@example.com"))
                addRow(arrayOf("unrelated", "private note"))
            }
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = error("Unused")
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = error("Unused")
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = error("Unused")
    }
}
