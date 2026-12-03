// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
package io.github.apdelrahman1911.nativecmpkit.picker

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile

/**
 * Remembers a [FilePickerLauncher] that lets the user pick files or a folder.
 *
 * Failures are reported through [onError]: no app on the device can pick files, the picker could
 * not be shown, or picked files could not be read. Exactly one outcome is delivered per launch.
 * Partial staging failures discard owned copies and report an error, never silent partial success.
 *
 * @param onError Called when picking fails. Cancelling the picker is not a failure.
 * @param onResult Called with the picked files, or an empty list if the user cancelled.
 */
@Composable
expect fun rememberFilePickerLauncher(
    type: FilePickerFileType = FilePickerFileType.All,
    selectionMode: FilePickerSelectionMode = FilePickerSelectionMode.Single,
    settings: FilePickerSettings = defaultFilePickerSettings(),
    onError: (FilePickerException) -> Unit,
    onResult: (List<KmpFile>) -> Unit,
): FilePickerLauncher

/**
 * Remembers a [FilePickerLauncher] that lets the user pick files or a folder. Failures map to an empty
 * list for compatibility; use the overload with `onError` to distinguish failure from cancellation.
 *
 * @param onResult Called with the picked files, or an empty list if the user cancelled.
 */
@Composable
expect fun rememberFilePickerLauncher(
    type: FilePickerFileType = FilePickerFileType.All,
    selectionMode: FilePickerSelectionMode = FilePickerSelectionMode.Single,
    settings: FilePickerSettings = defaultFilePickerSettings(),
    onResult: (List<KmpFile>) -> Unit,
): FilePickerLauncher

@Immutable
sealed class FilePickerFileType(vararg val value: String) {
    data object Image: FilePickerFileType(ImageContentType)
    data object Video: FilePickerFileType(VideoContentType)
    data object ImageVideo: FilePickerFileType(ImageContentType, VideoContentType)
    data object Audio: FilePickerFileType(AudioContentType)
    data object Document: FilePickerFileType(DocumentContentType)
    data object Presentation: FilePickerFileType(
        OpenDocumentPresentationContentType,
        PowerPointPresentationContentType,
        PowerPointOpenXmlPresentationContentType,
    )
    data object Spreadsheet: FilePickerFileType(
        OpenDocumentSpreadsheetContentType,
        ExcelSpreadsheetContentType,
        ExcelSpreadsheetOpenXmlContentType,
    )
    data object Word: FilePickerFileType(
        OpenDocumentTextContentType,
        WordDocumentContentType,
        WordOpenXmlDocumentContentType,
    )
    data object Pdf: FilePickerFileType(PdfContentType)
    data object Text: FilePickerFileType(TextContentType)
    data object Folder: FilePickerFileType(FolderContentType)
    data object All: FilePickerFileType(AllContentType)

    /**
     * MIME-type filter hints for the file dialog.
     *
     * On Desktop, every MIME type or wildcard must match a registered extension. An unsupported
     * entry, even in a mixed list, throws [IllegalArgumentException] before the dialog opens.
     * Use [Extension] for formats absent from the table. The caller validates file content and
     * decoder support.
     *
     * @param contentType MIME types and wildcards for this filter.
     */
    data class Custom(val contentType: List<String>): FilePickerFileType(*contentType.toTypedArray())

    /**
     * Custom file extensions
     *
     * @param extensions List of extensions
     */
    data class Extension(val extensions: List<String>): FilePickerFileType(*extensions.toTypedArray())

    companion object {
        const val FolderContentType = "folder"
        const val AudioContentType = "audio/*"
        const val ImageContentType = "image/*"
        const val VideoContentType = "video/*"
        const val PdfContentType = "application/pdf"

        // Presentations

        /**
         * OpenDocument presentation document
         *
         * Extension: .odp
         */
        const val OpenDocumentPresentationContentType = "application/vnd.oasis.opendocument.presentation"

        /**
         * PowerPoint presentation document
         *
         * Extension: .ppt
         */
        const val PowerPointPresentationContentType = "application/vnd.ms-powerpoint"

        /**
         * PowerPoint Open XML presentation document
         *
         * Extension: .pptx
         */
        const val PowerPointOpenXmlPresentationContentType = "application/vnd.openxmlformats-officedocument.presentationml.presentation"

        // Spreadsheets

        /**
         * OpenDocument spreadsheet document
         *
         * Extension: .ods
         */
        const val OpenDocumentSpreadsheetContentType = "application/vnd.oasis.opendocument.spreadsheet"

        /**
         * Excel spreadsheet document
         *
         * Extension: .xlsx
         */
        const val ExcelSpreadsheetContentType = "application/vnd.ms-excel"

        /**
         * Excel Open XML spreadsheet document
         *
         * Extension: .xlsx
         */
        const val ExcelSpreadsheetOpenXmlContentType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

        // Word

        /**
         * OpenDocument text document
         *
         * Extension: .odt
         */
        const val OpenDocumentTextContentType = "application/vnd.oasis.opendocument.text"

        /**
         * Word document
         *
         * Extension: .doc
         */
        const val WordDocumentContentType = "application/msword"

        /**
         * Word Open XML document
         *
         * Extension: .docx
         */
        const val WordOpenXmlDocumentContentType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

        const val TextContentType = "text/*"
        const val DocumentContentType = "application/*"
        const val AllContentType = "*/*"
    }
}

@Immutable
sealed class FilePickerSelectionMode {

    /**
     * Single file selection mode.
     */
    data object Single: FilePickerSelectionMode()

    /**
     * Multiple file selection mode.
     *
     * @param maxItems A positive upper bound on returned items, or null for no library limit.
     * A value of one uses a single-selection chooser. PHPicker applies the requested limit
     * in its UI. Android's native photo picker can apply a lower platform maximum.
     * Other choosers may allow extra selections; results are truncated in returned order.
     * Each launch uses the limit supplied when that launch started.
     */
    open class Multiple(val maxItems: Int? = null) : FilePickerSelectionMode() {
        init { require(maxItems == null || maxItems > 0) { "maxItems must be positive, or null for unlimited" } }
        /**
         * Default instance with no item limit.
         * Allows using [FilePickerSelectionMode.Multiple] without parentheses
         * for backward compatibility.
         */
        companion object : Multiple(null)
    }
}

@Stable
expect class FilePickerLauncher(
    type: FilePickerFileType,
    selectionMode: FilePickerSelectionMode,
    onLaunch: () -> Unit,
) {
    fun launch()
}
