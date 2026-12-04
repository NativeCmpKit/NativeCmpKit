// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
package io.github.apdelrahman1911.nativecmpkit.io

import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import io.github.apdelrahman1911.nativecmpkit.core.PlatformContext
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.util.Locale

actual class KmpFile(
    val uri: Uri,
) {
    actual companion object
}

actual fun KmpFile.exists(context: PlatformContext): Boolean {
    if (uri.scheme == ContentResolver.SCHEME_FILE) return uri.path?.let(::File)?.exists() == true
    return queryMetadata(context, metadataUri(), null) { it.moveToFirst() } == true
}

/**
 * Reads the content of the file as a byte array
 *
 * @param context the context to use to open the file
 * @throws FileNotFoundException if the file is not found
 * @return the content of the file as a byte array
 */
@Throws(FileNotFoundException::class)
actual suspend fun KmpFile.readByteArray(context: PlatformContext): ByteArray {
    val inputStream =
        context.contentResolver.openInputStream(uri)
            ?: throw FileNotFoundException("File not found")

    return inputStream.readAndClose()
}

internal fun InputStream.readAndClose(): ByteArray = use { it.readBytes() }

actual fun KmpFile.getName(context: PlatformContext): String? {
    if (uri.scheme == ContentResolver.SCHEME_FILE) return uri.path?.let(::File)?.name
    return queryString(context, OpenableColumns.DISPLAY_NAME)
}

/** A `content:` URI has no file system path, so only `file:` URIs have one. */
actual fun KmpFile.getPath(context: PlatformContext): String? =
    uri.takeIf { it.scheme == ContentResolver.SCHEME_FILE }?.path

actual fun KmpFile.toUriString(): String? = uri.toString()

actual fun KmpFile.Companion.fromUriString(uriString: String): KmpFile? = when {
    uriString.startsWith(PATH_SEPARATOR) -> KmpFile(Uri.fromFile(File(uriString)))
    else -> Uri.parse(uriString).takeIf { it.scheme in FILE_REFERENCE_SCHEMES }?.let(::KmpFile)
}

actual fun KmpFile.getSize(context: PlatformContext): Long? = when (uri.scheme) {
    ContentResolver.SCHEME_FILE -> uri.path?.let(::File)?.takeIf { it.isFile }?.length()
    else -> if (isDirectory(context)) null else queryProviderSize(context)
}

private fun KmpFile.queryProviderSize(context: PlatformContext): Long? =
    queryMetadata(context, metadataUri(), arrayOf(OpenableColumns.SIZE)) { cursor ->
        val column = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (column >= 0 && cursor.moveToFirst() && !cursor.isNull(column)) cursor.getLong(column) else null
    }

actual fun KmpFile.getMimeType(context: PlatformContext): String? {
    val providerType = if (uri.scheme == ContentResolver.SCHEME_CONTENT) providerMimeType(context) else null
    return providerType ?: mimeTypeFromName(context)
}

private fun KmpFile.providerMimeType(context: PlatformContext): String? =
    if (isDocumentsReference(context)) {
        // A document query enforces the grant. getType can expose an anonymous MIME type
        // even when the caller can no longer access the document.
        queryString(context, Document.COLUMN_MIME_TYPE)
    } else {
        providerMetadataOrNull { context.contentResolver.getType(uri) }
    }

private fun KmpFile.mimeTypeFromName(context: PlatformContext): String? {
    val name = if (uri.scheme == ContentResolver.SCHEME_FILE) uri.lastPathSegment else getName(context)
    val extension = name?.substringAfterLast('.', missingDelimiterValue = "")?.lowercase(Locale.ROOT)
    return extension?.takeIf { it.isNotEmpty() }?.let { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
}

private fun KmpFile.queryString(context: PlatformContext, columnName: String): String? =
    queryMetadata(context, metadataUri(), arrayOf(columnName)) { cursor ->
        val column = cursor.getColumnIndex(columnName)
        if (column >= 0 && cursor.moveToFirst()) cursor.getString(column) else null
    }

private const val PATH_SEPARATOR = "/"

private val FILE_REFERENCE_SCHEMES = setOf(ContentResolver.SCHEME_CONTENT, ContentResolver.SCHEME_FILE)

actual fun KmpFile.isDirectory(context: PlatformContext): Boolean {
    if (uri.scheme == ContentResolver.SCHEME_FILE) return uri.path?.let(::File)?.isDirectory == true
    return providerMimeType(context) == Document.MIME_TYPE_DIR
}

private fun KmpFile.isDocumentsReference(context: PlatformContext): Boolean =
    uri.scheme == ContentResolver.SCHEME_CONTENT &&
        (DocumentsContract.isTreeUri(uri) || DocumentsContract.isDocumentUri(context, uri))

/** Normalize only a bare tree. A descendant already carries both the grant and its own ID. */
private fun KmpFile.metadataUri(): Uri =
    if (uri.scheme == ContentResolver.SCHEME_CONTENT &&
        DocumentsContract.isTreeUri(uri) && uri.pathSegments.size == 2
    ) {
        DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
    } else {
        uri
    }

/** Returns an empty list for an empty directory, or null when its tree cannot be queried. */
internal fun KmpFile.listTreeChildren(context: PlatformContext): List<KmpFile>? {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT || !DocumentsContract.isTreeUri(uri)) return null
    val directory = metadataUri()
    val segments = directory.pathSegments
    if (segments.size != 4 || segments[2] != "document") return null
    val children = DocumentsContract.buildChildDocumentsUriUsingTree(directory, DocumentsContract.getDocumentId(directory))
    return queryMetadata(context, children, arrayOf(Document.COLUMN_DOCUMENT_ID)) { cursor ->
        val column = cursor.getColumnIndex(Document.COLUMN_DOCUMENT_ID)
        if (column < 0) return@queryMetadata null
        buildList {
            while (cursor.moveToNext()) {
                val id = cursor.getString(column)?.takeIf { it.isNotEmpty() } ?: return@queryMetadata null
                add(KmpFile(DocumentsContract.buildDocumentUriUsingTree(directory, id)))
            }
        }
    }
}

private inline fun <T> queryMetadata(
    context: PlatformContext,
    uri: Uri,
    projection: Array<String>?,
    read: (Cursor) -> T,
): T? = providerMetadataOrNull {
    val resolver = context.contentResolver
    val cursor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        resolver.query(uri, projection, null, null)
    } else {
        resolver.query(uri, projection, null, null, null)
    }
    cursor?.use(read)
}

private inline fun <T> providerMetadataOrNull(read: () -> T?): T? = try {
    read()
} catch (_: SecurityException) {
    null
} catch (_: IllegalArgumentException) {
    null
} catch (_: FileNotFoundException) {
    null
} catch (_: UnsupportedOperationException) {
    null
}

/**
 * Converts this [Uri] to a [KmpFile].
 */
fun Uri.toKmpFile(): KmpFile = KmpFile(this)

/**
 * Converts this [java.io.File] to a [KmpFile] by converting to a file [Uri].
 */
fun java.io.File.toKmpFile(): KmpFile = KmpFile(Uri.fromFile(this))
