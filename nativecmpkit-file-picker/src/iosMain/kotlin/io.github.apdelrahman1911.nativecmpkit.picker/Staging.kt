// Modified for NativeCmpKit (2026-10-28): independently testable native staging write ownership.
package io.github.apdelrahman1911.nativecmpkit.picker

import io.github.apdelrahman1911.nativecmpkit.core.InternalNativeCmpKitApi
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import io.github.apdelrahman1911.nativecmpkit.io.releaseTemporaryCopy
import io.github.apdelrahman1911.nativecmpkit.io.withSecurityScopedAccess
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.URLByDeletingLastPathComponent
import platform.Foundation.writeToURL

/**
 * Files NativeCmpKit copies to or from a system sheet are staged in the app's temporary directory, each in
 * a directory of its own, so they keep their real name without colliding with each other.
 */
@OptIn(ExperimentalForeignApi::class)
private fun stagingUrl(area: String, fileName: String): NSURL? {
    suggestedFileName(fileName, "") // Enforce one name component even for internal/native overloads.
    val directory = "${NSTemporaryDirectory().removeSuffix("/")}/$area/${NSUUID().UUIDString}"
    val created = NSFileManager.defaultManager.createDirectoryAtPath(
        directory,
        withIntermediateDirectories = true,
        attributes = null,
        error = null,
    )
    if (!created) return null
    return NSURL.fileURLWithPath("$directory/$fileName")
}

/**
 * Copies a picked file while the picker still grants access to it. The copy keeps the picked
 * file's name, so `KmpFile.url` is readable for as long as the app needs it and its path still
 * ends in the real name.
 *
 * @return The copy, or `null` if [source] could not be copied.
 */
internal fun stagePickedFile(source: NSURL): NSURL? {
    if (!source.isFileURL()) return null
    val fileName = source.lastPathComponent ?: return null
    return copyToStaging(source, stagingUrl(PICKER_STAGING_AREA, fileName) ?: return null)
}

/** The picked files that could be staged, and the failure to report for those that could not. */
internal class StagedPick(val files: List<KmpFile>, val failure: FilePickerException?)

/** Stages each picked URL; see [stagePickedFile]. */
internal fun stagePickedUrls(
    urls: List<NSURL>,
    selectionMode: FilePickerSelectionMode = FilePickerSelectionMode.Multiple(),
    checkActive: () -> Unit = {},
): StagedPick {
    val selected = urls.limitedTo(selectionMode)
    val files = mutableListOf<KmpFile>()
    try {
        for (url in selected) {
            checkActive()
            url.toStagedKmpFile()?.let(files::add)
        }
        checkActive()
        return StagedPick(files, partialPickFailure(failed = selected.size - files.size, picked = selected.size))
    } catch (failure: Throwable) {
        // Nothing was returned to a caller, so every copy is still ours.
        files.forEach { it.releaseTemporaryCopy() }
        throw failure
    }
}

/** A [KmpFile] that reads from a staged copy of this picked URL and reports the URL as its origin. */
@OptIn(InternalNativeCmpKitApi::class)
internal fun NSURL.toStagedKmpFile(): KmpFile? =
    stagePickedFile(this)?.let { copy ->
        KmpFile(url = copy, originalUrl = this, releaseTemporaryCopy = { removeStaging(copy) })
    }

/**
 * Writes [data] to a fresh export staging directory as [fileName]. The export picker shows, and
 * saves under, the staged file's own name. It is canonically equivalent to the requested name;
 * see [canonicalExportFileName] for the Foundation/APFS normalization boundary.
 *
 * @return The staged file, or `null` if it could not be written.
 */
internal fun stageExportData(data: NSData, fileName: String): NSURL? {
    val url = stagingUrl(SAVER_STAGING_AREA, canonicalExportFileName(fileName)) ?: return null
    return writeExportDataToStaging(data, url)
}

/** Finalize a write to this operation's private staging URL; never return a failed native write. */
internal fun writeExportDataToStaging(data: NSData, url: NSURL): NSURL? {
    return completeStaging(url) { data.writeToURL(url, atomically = true) }
}

/**
 * Copies [source] into a fresh export staging directory as [fileName]; the source is left in place.
 *
 * @return The staged copy, or `null` if [source] could not be copied.
 */
internal fun stageExportFile(source: NSURL, fileName: String): NSURL? {
    if (!source.isFileURL()) return null
    val destination = stagingUrl(SAVER_STAGING_AREA, canonicalExportFileName(fileName)) ?: return null
    return copyToStaging(source, destination)
}

@OptIn(ExperimentalForeignApi::class, InternalNativeCmpKitApi::class)
internal fun copyToStaging(source: NSURL, destination: NSURL): NSURL? {
    return completeStaging(destination) {
        source.withSecurityScopedAccess {
            NSFileManager.defaultManager.copyItemAtURL(source, toURL = destination, error = null)
        }
    }
}

/** Removes a staged file together with its private directory. */
@OptIn(ExperimentalForeignApi::class)
internal fun removeStaging(stagedUrl: NSURL): Boolean {
    if (!stagedUrl.isFileURL()) return false
    val directory = stagedUrl.URLByDeletingLastPathComponent ?: return false
    val area = directory.URLByDeletingLastPathComponent?.path ?: return false
    val root = NSTemporaryDirectory().removeSuffix("/")
    // Never delete a caller's original directory, even if this internal cleanup is misused.
    if (area != "$root/$PICKER_STAGING_AREA" && area != "$root/$SAVER_STAGING_AREA") return false
    return NSFileManager.defaultManager.removeItemAtURL(directory, error = null)
}

private const val PICKER_STAGING_AREA = "nativecmpkit-file-picker"
private const val SAVER_STAGING_AREA = "nativecmpkit-file-saver"
