package io.github.apdelrahman1911.nativecmpkit.permissions

import android.Manifest
import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.Data
import androidx.activity.result.contract.ActivityResultContracts.PickContact
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class AndroidContactPickerTest {
    private val app = RuntimeEnvironment.getApplication()
    private val picked = Contacts.CONTENT_LOOKUP_URI.buildUpon().appendPath("lookup-key").appendPath("11").build()
    private val entity = picked.buildUpon().appendPath(Contacts.Entity.CONTENT_DIRECTORY).build()
    private val provider = ContactProvider().apply {
        attachInfo(app, ProviderInfo().apply { authority = ContactsContract.AUTHORITY })
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, this)
    }

    @Test fun pickContactContractReadsBackOnlyTheGrantedContactRoutes() {
        val contract = PickContact()
        assertEquals(Intent.ACTION_PICK, contract.createIntent(app, null).action)
        grantPickedUri(includeEntity = true)
        assertEquals(ContactPickerResult.Success(contactWithData), readResult(contract))
        assertEquals(listOf(picked, entity), provider.queries)
    }

    @Test fun scopedDenialReturnsBasicFieldsWithoutQueryingGlobalData() {
        grantPickedUri(includeEntity = false)
        assertEquals(
            ContactPickerResult.Success(contactWithData.copy(phoneNumbers = emptyList(), emails = emptyList())),
            readResult(),
        )
        assertEquals(listOf(picked, entity), provider.queries)
    }

    @Test fun existingPermissionAllowsAnIdConstrainedFallback() {
        grantPickedUri(includeEntity = false)
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
        assertEquals(ContactPickerResult.Success(contactWithData), readResult())
        assertEquals(listOf(picked, entity, Data.CONTENT_URI), provider.queries)
    }

    @Test fun missingOrRevokedSelectedUriGrantReturnsAnErrorWithoutAdditionalQueries() {
        for (revoked in listOf(false, true)) {
            provider.queries.clear()
            if (revoked) {
                grantPickedUri(includeEntity = true)
                provider.grants -= picked
            }
            val result = assertIs<ContactPickerResult.Error>(readResult())
            assertIs<SecurityException>(result.cause)
            assertEquals(listOf(picked), provider.queries)
        }
    }

    @Test fun permittedEntityCanReturnEmptyOrPartialFields() {
        grantPickedUri(includeEntity = true)
        val optionalFields = listOf(
            emptyList<Pair<String, String?>>() to contactWithData.copy(phoneNumbers = emptyList(), emails = emptyList()),
            listOf(Phone.CONTENT_ITEM_TYPE to "5550100", Email.CONTENT_ITEM_TYPE to " ") to
                contactWithData.copy(emails = emptyList()),
            listOf(Phone.CONTENT_ITEM_TYPE to null, Email.CONTENT_ITEM_TYPE to "contact@example.com") to
                contactWithData.copy(phoneNumbers = emptyList()),
        )
        for ((fields, expected) in optionalFields) {
            provider.queries.clear()
            provider.fields = fields
            assertEquals(ContactPickerResult.Success(expected), readResult())
            assertEquals(listOf(picked, entity), provider.queries)
        }
    }

    @Test fun invalidAuthorityAndEmptySelectionFailSafely() {
        assertFailsWith<IllegalArgumentException> {
            readPickedContact(app.contentResolver, Uri.parse("content://other/42"), true)
        }
        assertEquals(emptyList(), provider.queries)
        grantPickedUri(includeEntity = true)
        provider.missing = true
        assertIs<IllegalStateException>(assertIs<ContactPickerResult.Error>(readResult()).cause)
        assertEquals(listOf(picked), provider.queries)
    }

    private fun readResult(contract: PickContact = PickContact()): ContactPickerResult {
        val intent = Intent().setData(picked).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val uri = assertNotNull(contract.parseResult(Activity.RESULT_OK, intent))
        return readContactPickerResult(app, uri)
    }

    // The provider models the per-URI grant an external picker would give the caller.
    private fun grantPickedUri(includeEntity: Boolean) {
        provider.grants += picked
        if (includeEntity) provider.grants += entity
    }

    private val contactWithData = PickedContact("42", "Contact Example", listOf("5550100"), listOf("contact@example.com"))

    private inner class ContactProvider : ContentProvider() {
        val queries = mutableListOf<Uri>()
        val grants = mutableSetOf<Uri>()
        var fields: List<Pair<String, String?>> = listOf(
            Phone.CONTENT_ITEM_TYPE to "5550100",
            Phone.CONTENT_ITEM_TYPE to "5550100",
            Email.CONTENT_ITEM_TYPE to "contact@example.com",
            "unrelated" to "private note",
        )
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
            if (uri != Data.CONTENT_URI && uri !in grants) throw SecurityException("URI read grant is missing")
            if (uri == picked) {
                return MatrixCursor(arrayOf(Contacts._ID, Contacts.DISPLAY_NAME)).apply {
                    if (!missing) addRow(arrayOf("42", "Contact Example"))
                }
            }
            if (uri == Data.CONTENT_URI) {
                app.enforceCallingOrSelfPermission(Manifest.permission.READ_CONTACTS, "Expected READ_CONTACTS")
                assertEquals("${Data.CONTACT_ID} = ?", selection)
                assertEquals(listOf("42"), selectionArgs?.toList())
            }
            return MatrixCursor(arrayOf(Data.MIMETYPE, Data.DATA1)).apply {
                for ((kind, value) in fields) addRow(arrayOf(kind, value))
            }
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = error("Unused")
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = error("Unused")
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = error("Unused")
    }
}
