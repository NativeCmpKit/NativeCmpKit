// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
// Named copy export and document delegate derived from MohamedRejeb/Calf PR #551.
package io.github.apdelrahman1911.nativecmpkit.picker

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.uikit.LocalUIViewController
import io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi
import io.github.apdelrahman1911.nativecmpkit.core.InternalNativeCmpKitApi
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSThread
import platform.Foundation.NSURL
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.presentationController

@ExperimentalNativeCmpKitApi
@Composable
actual fun rememberFileSaverLauncher(settings: FilePickerSettings, onResult: (KmpFile?) -> Unit): FileSaverLauncher =
    rememberFileSaverLauncher(settings, { onResult(null) }, onResult)

@OptIn(InternalNativeCmpKitApi::class, ExperimentalForeignApi::class)
@ExperimentalNativeCmpKitApi
@Composable
actual fun rememberFileSaverLauncher(
    settings: FilePickerSettings,
    onError: (FilePickerException) -> Unit,
    onResult: (KmpFile?) -> Unit,
): FileSaverLauncher {
    return rememberIosFileSaverLauncher(settings, onError, onResult)
}

/** Per-composition staging boundary: tests can own a directory without changing global temp state. */
@OptIn(InternalNativeCmpKitApi::class, ExperimentalForeignApi::class)
@ExperimentalNativeCmpKitApi
@Composable
internal fun rememberIosFileSaverLauncher(
    settings: FilePickerSettings,
    onError: (FilePickerException) -> Unit,
    onResult: (KmpFile?) -> Unit,
    stageBytes: (ByteArray?, String) -> NSURL? = ::stageExportBytes,
    stageFile: (NSURL, String) -> NSURL? = ::stageExportFile,
    stageData: (NSData, String) -> NSURL? = ::stageExportData,
): FileSaverLauncher {
    val scope = rememberCoroutineScope()
    val viewController = LocalUIViewController.current
    val currentOnResult by rememberUpdatedState(onResult)
    val currentOnError by rememberUpdatedState(onError)
    val currentSettings by rememberUpdatedState(settings)
    val owner = remember(viewController) { IosDialogOwner() }
    DisposableEffect(owner) { onDispose { owner.close() } }

    val launchStaged: (String, String, String?, (String) -> NSURL?) -> Unit = launch@{ name, extension, directory, stage ->
        if (!scope.isActive) return@launch
        val prepared = try {
            check(NSThread.isMainThread) { "Launch the iOS saver from the main thread" }
            check(viewController.presentedViewController == null) { "The presenter already has a presented controller" }
            saverExportFileName(name, extension) to owner.begin()
        } catch (failure: Exception) {
            currentOnError(FilePickerException("Could not begin the save operation", failure))
            return@launch
        }
        val (fileName, session) = prepared
        val settingsDirectory = currentSettings.initialDirectory
        session.job = scope.launch {
            var staged: StagedExport? = null
            var ownedBySession = false
            var presentationStarted = false
            val failure = try {
                // No presentation is reachable until a complete private copy exists. The leaf
                // name is canonically equivalent to the requested name (APFS may return NFD).
                val export = stageSaverExportForHandoff { stage(fileName)?.let(::StagedExport) }
                staged = export
                withContext(Dispatchers.Main.immediate) {
                    currentCoroutineContext().ensureActive()
                    if (session.cancelled) throw CancellationException("Saver disposed")
                    fun deliverResult(destination: NSURL?) {
                        if (!session.claimResult()) return
                        session.job = scope.launch {
                            export.deliverAfterDismissal(
                                session, destination, canDeliver = { !owner.isClosed }, onResult = { currentOnResult(it) },
                            )
                        }
                    }

                    val picker = UIDocumentPickerViewController(forExportingURLs = listOf(export.url), asCopy = true)
                    picker.directoryURL = saverInitialDirectory(directory, settingsDirectory)
                    val delegate = DocumentPickerDelegate(
                        onPicked = { urls -> deliverResult(urls.firstOrNull()) },
                        onCancelled = { deliverResult(null) },
                        onDismissed = session::dismissalCompleted,
                    )
                    session.controller = picker
                    session.detachDelegate = { delegate.close() }
                    session.cleanup = { export.remove() }
                    ownedBySession = true
                    delegate.attachTo(picker)
                    // Revalidate the attached, idle presenter HERE, not only before staging.
                    // From admission to present there is no suspension or unrelated UI dispatch.
                    presentIosDialog(viewController, session)
                    if (session.controller === picker) picker.presentationController?.delegate = delegate
                    presentationStarted = true
                }
                null
            } catch (cancelled: CancellationException) {
                session.cancel()
                throw cancelled
            } catch (failure: Exception) {
                if (failure is FilePickerException) failure else FilePickerException("Could not save the file", failure)
            } finally {
                if (!ownedBySession) staged?.remove()
                // After the handoff, only the session may delete staging, at native completion.
                if (!presentationStarted) owner.end(session)
            }
            if (failure != null) {
                session.awaitFinished()
                if (!session.cancelled && !owner.isClosed) currentOnError(failure)
            }
        }
    }
    return remember(owner) {
        FileSaverLauncher(
            onLaunch = { bytes, name, extension, directory ->
                // Create NSData on the worker as part of staging, not on the UI launch path.
                launchStaged(name, extension, directory) { fileName ->
                    stageBytes(bytes, fileName)
                }
            },
            onLaunchFile = { file, name, extension, directory ->
                launchStaged(name, extension, directory) { stageFile(file.url, it) }
            },
            onLaunchData = { data, name, extension, directory ->
                launchStaged(name, extension, directory) { stageData(data, it) }
            },
        )
    }
}

/**
 * Saves a private export copy, leaving a caller-supplied source in place. No picker is created
 * after a staging-write failure. Exported filenames are canonically equivalent to the requested
 * Unicode name; Foundation/APFS may return a decomposed spelling. Compare Foundation NFC forms
 * (`precomposedStringWithCanonicalMapping`) when checking a returned filename.
 */
@ExperimentalNativeCmpKitApi
@Stable
actual class FileSaverLauncher(
    private val onLaunch: (
        bytes: ByteArray?,
        baseName: String,
        extension: String,
        initialDirectory: String?,
    ) -> Unit,
    private val onLaunchFile: (
        file: KmpFile,
        baseName: String,
        extension: String,
        initialDirectory: String?,
    ) -> Unit,
    private val onLaunchData: (
        data: NSData,
        baseName: String,
        extension: String,
        initialDirectory: String?,
    ) -> Unit,
) {
    actual fun launch(
        bytes: ByteArray?,
        baseName: String,
        extension: String,
        initialDirectory: String?,
    ) {
        onLaunch(bytes, baseName, extension, initialDirectory)
    }

    actual fun launch(
        file: KmpFile,
        baseName: String,
        extension: String,
        initialDirectory: String?,
    ) {
        onLaunchFile(file, baseName, extension, initialDirectory)
    }

    /**
     * Launches the platform save dialog using an iOS [NSURL] as the source.
     *
     * @param url The source file URL to save.
     * @param baseName The suggested file name without extension (e.g. "document").
     * @param extension The file extension without dot (e.g. "pdf").
     * @param initialDirectory Optional initial directory for the save dialog.
     */
    fun launch(
        url: NSURL,
        baseName: String,
        extension: String,
        initialDirectory: String? = null,
    ) {
        launch(KmpFile(url), baseName, extension, initialDirectory)
    }

    /**
     * Launches the platform save dialog using [NSData] as the source.
     *
     * The data is written to a temporary file and presented via the export picker.
     *
     * @param data The raw data to save.
     * @param baseName The suggested file name without extension (e.g. "document").
     * @param extension The file extension without dot (e.g. "pdf").
     * @param initialDirectory Optional initial directory for the save dialog.
     */
    fun launch(
        data: NSData,
        baseName: String,
        extension: String,
        initialDirectory: String? = null,
    ) {
        onLaunchData(data, baseName, extension, initialDirectory)
    }
}
