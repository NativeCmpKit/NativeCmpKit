// Modified for NativeCmpKit (2026-11-08): iOS export staging ownership.
package io.github.apdelrahman1911.nativecmpkit.picker

import io.github.apdelrahman1911.nativecmpkit.core.InternalNativeCmpKitApi
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.precomposedStringWithCanonicalMapping
import platform.Foundation.NSURL
import platform.Foundation.create
import kotlin.concurrent.AtomicInt

/**
 * Export names preserve canonical Unicode equivalence, not a particular UTF-16 spelling.
 * Foundation/APFS may return an NFD leaf for an NFC input. Normalize with Foundation NFC
 * when creating or comparing names at this boundary; never normalize the payload bytes.
 */
@OptIn(BetaInteropApi::class)
internal fun canonicalExportFileName(name: String): String =
    NSString.create(string = name).precomposedStringWithCanonicalMapping

/** One private export copy that can be removed or transferred to a delivered result. */
internal class StagedExport(val url: NSURL) {
    private val ownership = AtomicInt(OWNED)

    @OptIn(InternalNativeCmpKitApi::class)
    fun transferToResult(destination: NSURL): KmpFile {
        val result = KmpFile(url = url, originalUrl = destination, releaseTemporaryCopy = { removeStaging(url) })
        check(ownership.compareAndSet(OWNED, TRANSFERRED)) { "The export no longer owns its staged payload" }
        return result
    }

    fun remove(): Boolean = ownership.compareAndSet(OWNED, REMOVED) && removeStaging(url)

    /**
     * A successful result needs the local copy after UIKit releases it. Temporarily defer the
     * session cleanup while awaiting dismissal, restoring it if cancellation wins before dismissal.
     */
    suspend fun deliverAfterDismissal(
        session: IosDialogSession,
        destination: NSURL?,
        canDeliver: () -> Boolean,
        onResult: (KmpFile?) -> Unit,
    ) {
        val cleanup = session.cleanup
        if (destination != null) session.cleanup = {}
        try {
            session.finish()
            session.awaitFinished()
            currentCoroutineContext().ensureActive()
            if (!session.cancelled && canDeliver()) onResult(destination?.let(::transferToResult))
        } finally {
            if (session.phase == IosDialogPhase.Finished) remove()
            else session.cleanup = cleanup
        }
    }

    private companion object {
        const val OWNED = 0
        const val TRANSFERRED = 1
        const val REMOVED = 2
    }
}

@OptIn(BetaInteropApi::class, ExperimentalForeignApi::class)
internal fun stageExportBytes(bytes: ByteArray?, fileName: String): NSURL? {
    val data = if (bytes == null || bytes.isEmpty()) NSData() else bytes.usePinned {
        NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong())
    }
    return stageExportData(data, fileName)
}

/** Keep the allocation reachable when cancellation discards the I/O dispatcher's return value. */
internal suspend fun stageSaverExportForHandoff(stage: () -> StagedExport?): StagedExport {
    var staged: StagedExport? = null
    try {
        withContext(Dispatchers.IO) { staged = stage() }
        currentCoroutineContext().ensureActive()
        return staged ?: throw FilePickerException("Could not prepare the file to save")
    } catch (failure: Throwable) {
        staged?.remove()
        throw failure
    }
}

internal fun completeStaging(url: NSURL, write: () -> Boolean): NSURL? {
    var succeeded = false
    return try {
        succeeded = write()
        if (succeeded) url else null
    } finally {
        if (!succeeded) removeStaging(url)
    }
}

internal fun saverExportFileName(baseName: String, extension: String): String {
    require(extension.isEmpty() || extension.isNotBlank()) { "The extension must contain a non-blank character" }
    return suggestedFileName(baseName, extension)
}

internal fun saverInitialDirectory(launchDirectory: String?, settingsDirectory: String?): NSURL? {
    val directory = launchDirectory ?: settingsDirectory ?: return null
    if ('\u0000' in directory || !(directory.startsWith('/') || directory.startsWith("file:"))) return null
    return initialDirectoryUrl(directory)?.takeIf { it.path?.startsWith('/') == true }
}
