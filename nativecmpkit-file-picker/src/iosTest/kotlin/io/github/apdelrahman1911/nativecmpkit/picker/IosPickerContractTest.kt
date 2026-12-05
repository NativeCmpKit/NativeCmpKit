package io.github.apdelrahman1911.nativecmpkit.picker

import platform.PhotosUI.PHPickerConfigurationAssetRepresentationModeCompatible
import platform.PhotosUI.PHPickerConfigurationAssetRepresentationModeCurrent
import platform.PhotosUI.PHPickerViewController
import platform.UIKit.UIPresentationController
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Real UIKit/PhotosUI/UTType construction, not presentation or a cloud-provider integration. */
class IosPickerContractTest {
    @Test fun documentMeansDataNotAnApplicationBundleAndPdfStaysSpecific() {
        assertEquals(listOf(UTTypeData.identifier), iosDocumentContentTypes(FilePickerFileType.Document).map { it.identifier })
        assertEquals(listOf("com.adobe.pdf"), iosDocumentContentTypes(FilePickerFileType.Pdf).map { it.identifier })
        assertTrue(iosDocumentContentTypes(FilePickerFileType.Word).none { it.identifier == UTTypeData.identifier })
        assertTrue(iosDocumentContentTypes(FilePickerFileType.Spreadsheet).none { it.identifier == UTTypeData.identifier })
    }

    @Test fun emptyFiltersAndPathComponentsAreRejectedRatherThanWideningThePicker() {
        assertFailsWith<IllegalArgumentException> { iosDocumentContentTypes(FilePickerFileType.Custom(emptyList())) }
        assertFailsWith<IllegalArgumentException> { iosDocumentContentTypes(FilePickerFileType.Extension(listOf("folder/file"))) }
    }

    @Test fun knownOfficeAndArchiveTypesKeepSpecificExtensionsWhenMimeRegistrationIsMissing() {
        val types = FilePickerFileType.Word.value.toList() + FilePickerFileType.Spreadsheet.value.toList() +
            FilePickerFileType.Presentation.value.toList() + listOf("application/zip", "application/gzip", "application/x-tar")
        val extensions = listOf("odt", "doc", "docx", "ods", "xls", "xlsx", "odp", "ppt", "pptx", "zip", "gz", "tar")
        for ((mime, extension) in types.zip(extensions)) {
            val expected = UTType.typeWithFilenameExtension(extension)
                ?: UTType.typeWithFilenameExtension(extension, conformingToType = UTTypeData)
            assertEquals(expected?.identifier,
                iosMimeContentType(mime, resolveMime = { null }).identifier)
        }
        assertFailsWith<IllegalArgumentException> { iosMimeContentType("application/x-unregistered-nativecmpkit", { null }) }
        for (invalid in listOf("", "pdf", "application/pdf; bad", "application/../pdf", "*/pdf")) {
            assertFailsWith<IllegalArgumentException> { iosDocumentContentTypes(FilePickerFileType.Custom(listOf(invalid))) }
        }
    }

    @Test fun nativeSelectionLimitAndRepresentationUseTheLaunchArguments() {
        val first = createPHPickerConfiguration(FilePickerFileType.Image, FilePickerSelectionMode.Multiple(2), ImageRepresentationMode.Compatible)
        val next = createPHPickerConfiguration(FilePickerFileType.Image, FilePickerSelectionMode.Multiple(5), ImageRepresentationMode.Current)
        val unlimited = createPHPickerConfiguration(FilePickerFileType.Image, FilePickerSelectionMode.Multiple(), ImageRepresentationMode.Current)
        assertEquals(2L, first.selectionLimit)
        assertEquals(5L, next.selectionLimit)
        assertEquals(0L, unlimited.selectionLimit)
        assertEquals(PHPickerConfigurationAssetRepresentationModeCompatible, first.preferredAssetRepresentationMode)
        assertEquals(PHPickerConfigurationAssetRepresentationModeCurrent, next.preferredAssetRepresentationMode)
    }

    @Test fun nativePhotoAndDocumentConfigurationsAgreeOnSingleSelection() {
        for (invalid in listOf(-1, 0)) {
            assertFailsWith<IllegalArgumentException> { FilePickerSelectionMode.Multiple(invalid) }
        }
        val modes = listOf(
            FilePickerSelectionMode.Single to 1L,
            FilePickerSelectionMode.Multiple(1) to 1L,
            FilePickerSelectionMode.Multiple(2) to 2L,
            FilePickerSelectionMode.Multiple(Int.MAX_VALUE) to Int.MAX_VALUE.toLong(),
            FilePickerSelectionMode.Multiple to 0L,
        )
        for ((mode, expected) in modes) {
            val photo = createPHPickerConfiguration(FilePickerFileType.Image, mode, ImageRepresentationMode.Current)
            val document = createUIDocumentPickerViewController(FilePickerFileType.Document, mode, null)
            assertEquals(expected, photo.selectionLimit)
            assertEquals(expected != 1L, document.allowsMultipleSelection)
        }
    }

    @Test fun emptyPhotoResultAndSwipeHaveOnlyOneTerminalEvent() {
        val session = IosDialogSession()
        val picker = PHPickerViewController(createPHPickerConfiguration(FilePickerFileType.Image, FilePickerSelectionMode.Single, ImageRepresentationMode.Current))
        session.controller = picker
        var picked = 0
        var cancelled = 0
        val delegate = PhotoPickerDelegate(session, { picked++ }, { cancelled++ })
        delegate.picker(picker, emptyList<Any>())
        delegate.picker(picker, emptyList<Any>())
        delegate.presentationControllerDidDismiss(UIPresentationController(picker, null))
        assertEquals(1, picked)
        assertEquals(0, cancelled)
        session.finish()
    }

    @Test fun disposedPhotoSessionSuppressesCallbacksFromItsOldController() {
        val session = IosDialogSession()
        val picker = PHPickerViewController(createPHPickerConfiguration(FilePickerFileType.Image, FilePickerSelectionMode.Single, ImageRepresentationMode.Current))
        session.controller = picker
        var callbacks = 0
        val delegate = PhotoPickerDelegate(session, { callbacks++ }, { callbacks++ })
        session.cancel()
        delegate.picker(picker, emptyList<Any>())
        delegate.presentationControllerDidDismiss(UIPresentationController(picker, null))
        assertEquals(0, callbacks)
    }
}
