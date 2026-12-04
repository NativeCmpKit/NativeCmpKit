// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.io

import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsProvider
import java.io.FileNotFoundException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal const val CLOUD_FIXTURE_ROOT = "space:account/selected%folder"

internal data class IoTreeDocumentsFixture(val authority: String, val rootId: String) {
    val tree = DocumentsContract.buildTreeDocumentUri(authority, rootId)
    val root = KmpFile(tree)
    val rootDocument = KmpFile(document(rootId))
    val nested = KmpFile(document("$rootId/nested"))
    val empty = KmpFile(document("$rootId/empty"))
    val child = KmpFile(document("$rootId/nested/opaque%2Fentry"))
    val missing = KmpFile(document("$rootId/missing"))
    val single = KmpFile(DocumentsContract.buildDocumentUri(authority, DocumentsContract.getDocumentId(child.uri)))

    private fun document(id: String) = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    fun attachProvider(context: Context): IoTreeDocumentsProvider =
        IoTreeDocumentsProvider().apply {
            rootId = this@IoTreeDocumentsFixture.rootId
            attachInfo(context, ProviderInfo().apply {
                authority = this@IoTreeDocumentsFixture.authority
                exported = true
                grantUriPermissions = true
                readPermission = "android.permission.MANAGE_DOCUMENTS"
                writePermission = readPermission
            })
        }

    fun assertMetadata(context: Context, root: KmpFile = this.root) {
        for (reference in listOf(root, rootDocument)) {
            assertTrue(reference.exists(context))
            assertTrue(reference.isDirectory(context))
            assertFalse(reference.isFile(context))
            assertEquals("Selected folder", reference.getName(context))
            assertEquals(Document.MIME_TYPE_DIR, reference.getMimeType(context))
            assertNull(reference.getSize(context))
            assertNull(reference.getPath(context))
        }
        assertEquals(tree, root.uri)
        val children = assertNotNull(root.listTreeChildren(context))
        assertEquals(2, children.size)
        assertEquals(setOf(nested.uri, empty.uri), children.map { it.uri }.toSet())
        assertEquals(listOf(child.uri), assertNotNull(nested.listTreeChildren(context)).map { it.uri })
        assertTrue(nested.isDirectory(context))
        assertEquals("Nested folder", nested.getName(context))
        assertTrue(empty.exists(context))
        assertTrue(empty.isDirectory(context))
        assertEquals("Empty folder", empty.getName(context))
        assertEquals(emptyList(), empty.listTreeChildren(context))
        for (reference in listOf(child, single)) {
            assertTrue(reference.isFile(context))
            assertFalse(reference.isDirectory(context))
            assertEquals("Report.txt", reference.getName(context))
            assertEquals("application/pdf", reference.getMimeType(context))
            assertEquals(42L, reference.getSize(context))
        }
        assertUnavailable(context, missing)
    }

    fun assertUnavailable(context: Context, file: KmpFile) {
        assertFalse(file.exists(context))
        assertFalse(file.isFile(context))
        assertFalse(file.isDirectory(context))
        assertNull(file.getName(context))
        assertNull(file.getMimeType(context))
        assertNull(file.getSize(context))
        assertNull(file.listTreeChildren(context))
    }
}

/** Test DocumentsProvider with opaque IDs and no stream behind its metadata. */
internal class IoTreeDocumentsProvider : DocumentsProvider() {
    internal var rootId = CLOUD_FIXTURE_ROOT
    internal var denyMetadata = false
    internal var queryAttempts = 0
        private set
    internal var openAttempts = 0
        private set

    override fun onCreate() = true

    override fun queryRoots(projection: Array<out String>?): Cursor =
        MatrixCursor(projection ?: arrayOf(DocumentsContract.Root.COLUMN_ROOT_ID))

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean =
        documentId.startsWith("$parentDocumentId/")

    override fun getDocumentType(documentId: String): String? =
        if (denyMetadata) "application/octet-stream" else super.getDocumentType(documentId)

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor =
        documents(projection, listOf(documentId))

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val children = when (parentDocumentId) {
            rootId -> listOf("$rootId/nested", "$rootId/empty")
            "$rootId/nested" -> listOf("$rootId/nested/opaque%2Fentry")
            "$rootId/empty" -> emptyList()
            else -> throw FileNotFoundException(parentDocumentId)
        }
        return documents(projection, children)
    }

    private fun documents(projection: Array<out String>?, ids: List<String>): Cursor {
        queryAttempts++
        if (denyMetadata) throw SecurityException("Fixture grant was revoked")
        val columns = projection ?: arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_FLAGS,
        )
        // Resolve the rows before allocating a cursor, including when a document has disappeared.
        val rows = ids.map { id ->
            val name = when (id) {
                rootId -> "Selected folder"
                "$rootId/nested" -> "Nested folder"
                "$rootId/empty" -> "Empty folder"
                "$rootId/nested/opaque%2Fentry" -> "Report.txt"
                else -> throw FileNotFoundException(id)
            }
            val file = id == "$rootId/nested/opaque%2Fentry"
            columns.map<String, Any?> { column ->
                when (column) {
                    Document.COLUMN_DOCUMENT_ID -> id
                    Document.COLUMN_DISPLAY_NAME -> name
                    Document.COLUMN_MIME_TYPE -> if (file) "application/pdf" else Document.MIME_TYPE_DIR
                    Document.COLUMN_SIZE -> if (file) 42L else null
                    Document.COLUMN_FLAGS -> 0
                    else -> null
                }
            }.toTypedArray()
        }
        return MatrixCursor(columns).apply { rows.forEach { addRow(it) } }
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?,
    ): ParcelFileDescriptor {
        openAttempts++
        if (denyMetadata) throw SecurityException("Fixture grant was revoked")
        throw FileNotFoundException(documentId)
    }
}
