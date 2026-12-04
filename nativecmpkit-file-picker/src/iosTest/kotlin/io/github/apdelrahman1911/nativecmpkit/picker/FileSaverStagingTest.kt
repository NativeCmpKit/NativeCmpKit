package io.github.apdelrahman1911.nativecmpkit.picker

import io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import io.github.apdelrahman1911.nativecmpkit.io.readByteArray
import io.github.apdelrahman1911.nativecmpkit.io.releaseTemporaryCopy
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.URLByDeletingLastPathComponent
import platform.Foundation.dataWithBytes
import platform.Foundation.writeToURL
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * The export picker shows, and saves under, the staged file's own name, so the staged file has to
 * carry the name the caller asked for. Uniqueness comes from the directory, not from the name.
 */
@OptIn(ExperimentalForeignApi::class)
class FileSaverStagingTest {
    @Test
    fun stagedFileKeepsTheRequestedName() {
        val url = assertNotNull(stageExportData(NSData(), "profile_picture.png"))
        assertEquals("profile_picture.png", url.lastPathComponent)
        removeStaging(url)
    }

    @Test
    fun twoStagingsOfTheSameNameDoNotCollide() {
        val first = assertNotNull(stageExportData(NSData(), "report.pdf"))
        val second = assertNotNull(stageExportData(NSData(), "report.pdf"))
        assertNotEquals(first.path, second.path)
        removeStaging(first)
        removeStaging(second)
    }

    @Test
    fun stagedFileLivesUnderTheTemporaryDirectoryAndIsWritten() {
        val bytes = byteArrayOf(1, 2, 3)
        val data = bytes.usePinnedData()
        val url = assertNotNull(stageExportData(data, "bytes.bin"))
        assertTrue(url.path!!.startsWith(NSTemporaryDirectory().removeSuffix("/")))
        assertTrue(NSFileManager.defaultManager.fileExistsAtPath(url.path!!))
        removeStaging(url)
        assertTrue(!NSFileManager.defaultManager.fileExistsAtPath(url.path!!))
    }

    @Test
    fun stagingAnExistingFileCopiesItUnderTheRequestedName() {
        val source = assertNotNull(stageExportData(byteArrayOf(9).usePinnedData(), "source.tmp"))
        val staged = assertNotNull(stageExportFile(source, "photo.png"))
        assertEquals("photo.png", staged.lastPathComponent)
        assertTrue(NSFileManager.defaultManager.fileExistsAtPath(staged.path!!))
        assertTrue(NSFileManager.defaultManager.fileExistsAtPath(source.path!!), "the source is left in place")
        removeStaging(source)
        removeStaging(staged)
    }

    @Test
    fun stagingAMissingFileFails() {
        val missing = NSURL.fileURLWithPath("${NSTemporaryDirectory().removeSuffix("/")}/nativecmpkit-missing-source.pdf")
        assertNull(stageExportFile(missing, "photo.png"))
    }

    @Test
    fun aNonFileUrlCannotStageOrRemoveTheLocalFileWithItsPath() {
        val source = assertNotNull(stageExportData(byteArrayOf(6).usePinnedData(), "source.bin"))
        try {
            val remote = NSURL(string = "https://127.0.0.1:1${source.path}")
            assertEquals(source.path, remote.path)
            assertNull(stageExportFile(remote, "copy.bin"))
            assertNull(stagePickedFile(remote))
            assertFalse(removeStaging(remote))
            assertTrue(NSFileManager.defaultManager.fileExistsAtPath(source.path!!))
        } finally { removeStaging(source) }
    }

    /** Actual Foundation file ownership with synthetic phase callbacks, NOT a UIKit animation test. */
    @Test
    fun exportCopyRemainsUntilDismissalCompletionButNeverDeletesTheOriginal() {
        val source = assertNotNull(stageExportData(byteArrayOf(4, 3).usePinnedData(), "source.bin"))
        val staged = assertNotNull(stageExportFile(source, "export.bin"))
        val session = IosDialogSession()
        var completeDismissal: (() -> Unit)? = null
        session.cleanup = { removeStaging(staged) }
        try {
            session.beginPresentation { completeDismissal = it }
            session.cancel()
            assertTrue(NSFileManager.defaultManager.fileExistsAtPath(staged.path!!))
            session.presentationCompleted()
            assertTrue(NSFileManager.defaultManager.fileExistsAtPath(staged.path!!))
            assertNotNull(completeDismissal).invoke()
            assertFalse(NSFileManager.defaultManager.fileExistsAtPath(staged.path!!))
            assertTrue(NSFileManager.defaultManager.fileExistsAtPath(source.path!!))
        } finally { removeStaging(source); removeStaging(staged) }
    }

    @Test
    fun cancellationBeforeStagingHandoffRemovesTheCompletedAllocation() = runBlocking {
        val staged = StagedExport(assertNotNull(stageExportData(NSData(), "cancelled-before-handoff.bin")))
        var cancelled = false
        try {
            val worker = launch {
                val job = assertNotNull(currentCoroutineContext()[Job])
                try {
                    stageSaverExportForHandoff {
                        job.cancel()
                        staged
                    }
                    error("A cancelled staging operation must not hand off its allocation")
                } catch (_: CancellationException) {
                    cancelled = true
                }
            }
            worker.join()
            assertTrue(cancelled)
            assertFalse(fileExists(staged.url))
        } finally {
            staged.remove()
        }
    }

    @Test
    fun byteStagingKeepsCanonicallyEquivalentUnicodeAndExactNonEmptyBytes() = runBlocking {
        assertStagedPayload(byteArrayOf(1, 0, -1, 42))
    }

    @Test
    fun emptyByteStagingKeepsCanonicalFilenameAndReadsBackEmpty() = runBlocking {
        assertStagedPayload(byteArrayOf())
    }

    @Test
    fun nullByteStagingKeepsCanonicalFilenameAndReadsBackEmpty() = runBlocking {
        assertStagedPayload(null)
    }

    private suspend fun assertStagedPayload(input: ByteArray?) {
        // Both spellings must work; compare the actual Foundation leaf at the APFS boundary.
        for (name in listOf("Résumé 你好.bin", "Re\u0301sume\u0301 你好.bin")) {
            val url = assertNotNull(stageExportBytes(input, name))
            try {
                assertEquals("Résumé 你好.bin", canonicalExportFileName(assertNotNull(url.lastPathComponent)))
                assertContentEquals(input ?: byteArrayOf(), KmpFile(url).readByteArray())
            } finally {
                removeStaging(url)
            }
        }
    }

    @Test
    fun internalStagingRejectsUnsafeLeafNamesBeforeCreatingAFile() {
        for (name in listOf("", "../escape.bin", "a/b.bin")) {
            assertFailsWith<IllegalArgumentException> { stageExportData(NSData(), name) }
        }
    }

    @Test
    fun saverNamesPreserveExactUnicodeAndRejectWhitespaceOnlyExtensions() {
        assertEquals("e\u0301.tar.gz", saverExportFileName("e\u0301.tar", "gz"))
        assertEquals("README", saverExportFileName("README", ""))
        assertFailsWith<IllegalArgumentException> { saverExportFileName("name", " ") }
        assertFailsWith<IllegalArgumentException> { saverExportFileName("name", "\u007f") }
    }

    @OptIn(ExperimentalNativeCmpKitApi::class)
    @Test
    fun launcherOverloadsForwardTheExactSourceNameAndDirectory() {
        val bytes = byteArrayOf(1, 2, 3)
        val data = bytes.usePinnedData()
        val file = KmpFile(NSURL.fileURLWithPath("/tmp/source.bin"))
        val url = NSURL.fileURLWithPath("/tmp/another-source.bin")
        val calls = mutableListOf<String>()
        val launcher = FileSaverLauncher(
            onLaunch = { input, name, ext, directory ->
                assertSame(bytes, input)
                calls += "bytes:${saverExportFileName(name, ext)}:$directory"
            },
            onLaunchFile = { input, name, ext, directory ->
                val kind = if (input === file) "file" else "url"
                assertEquals(if (kind == "file") file.url.path else url.path, input.url.path)
                calls += "$kind:${saverExportFileName(name, ext)}:$directory"
            },
            onLaunchData = { input, name, ext, directory ->
                assertSame(data, input)
                calls += "data:${saverExportFileName(name, ext)}:$directory"
            },
        )
        launcher.launch(bytes, "Résumé 你好", "bin", "/tmp/bytes")
        launcher.launch(data, "Résumé 你好", "bin", "/tmp/data")
        launcher.launch(file, "Résumé 你好", "bin", "/tmp/file")
        launcher.launch(url, "Résumé 你好", "bin", "/tmp/url")
        assertEquals(
            listOf(
                "bytes:Résumé 你好.bin:/tmp/bytes",
                "data:Résumé 你好.bin:/tmp/data",
                "file:Résumé 你好.bin:/tmp/file",
                "url:Résumé 你好.bin:/tmp/url",
            ),
            calls,
        )
    }

    @Test
    fun initialDirectoryPrefersTheLaunchHintAndAcceptsFileUrls() {
        assertEquals("/tmp/launch", saverInitialDirectory("file:///tmp/launch", "/tmp/settings")?.path)
        assertEquals("/tmp/settings", saverInitialDirectory(null, "/tmp/settings")?.path)
        assertNull(saverInitialDirectory(null, null))
        assertNull(saverInitialDirectory("relative", "/tmp/settings"))
        assertNull(saverInitialDirectory(null, "relative"))
        assertNull(saverInitialDirectory("/tmp/a\u0000b", "/tmp/settings"))
    }

    @Test
    fun transferredPayloadAndRemovedPayloadCannotBeTransferredAgain() {
        val staged = StagedExport(assertNotNull(stageExportData(NSData(), "transferred.bin")))
        val removed = StagedExport(assertNotNull(stageExportData(NSData(), "removed.bin")))
        try {
            val result = staged.transferToResult(destinationUrl())
            assertFalse(staged.remove())
            assertFailsWith<IllegalStateException> { staged.transferToResult(destinationUrl()) }
            assertTrue(result.releaseTemporaryCopy())
            assertFalse(result.releaseTemporaryCopy())

            assertTrue(removed.remove())
            assertFalse(removed.remove())
            assertFailsWith<IllegalStateException> { removed.transferToResult(destinationUrl()) }
        } finally {
            removeStaging(staged.url)
            removed.remove()
        }
    }

    @Test
    fun throwingStagingCompletionRemovesOnlyItsPrivateAllocation() {
        val failed = assertNotNull(stageExportData(NSData(), "throwing.bin"))
        val other = assertNotNull(stageExportData(NSData(), "preserved.bin"))
        val failure = IllegalStateException("simulated native write failure")
        try {
            assertSame(failure, assertFailsWith<IllegalStateException> {
                completeStaging(failed) { throw failure }
            })
            assertFalse(fileExists(assertNotNull(failed.URLByDeletingLastPathComponent)))
            assertTrue(fileExists(other))
        } finally {
            removeStaging(failed)
            removeStaging(other)
        }
    }

    @Test
    fun cleanupLeavesAnExistingForeignDirectoryAndFileAlone() {
        val manager = NSFileManager.defaultManager
        val directory = destinationUrl()
        val path = assertNotNull(directory.path)
        assertTrue(manager.createDirectoryAtURL(directory, withIntermediateDirectories = false,
            attributes = null, error = null))
        val foreign = NSURL.fileURLWithPath("$path/keep.bin")
        try {
            assertTrue(NSData().writeToURL(foreign, atomically = true))
            assertFalse(removeStaging(foreign))
            assertTrue(fileExists(foreign))
        } finally {
            manager.removeItemAtURL(directory, error = null)
        }
    }

    @Test
    fun deliveredResultKeepsItsBytesWhenCallerSourceAndDestinationAreRemoved() = runBlocking {
        val bytes = byteArrayOf(8, 6, 7, -1)
        val source = assertNotNull(stageExportBytes(bytes, "source.bin"))
        val staged = StagedExport(assertNotNull(stageExportFile(source, "requested.bin")))
        val destination = destinationUrl()
        val manager = NSFileManager.defaultManager
        val owner = IosDialogOwner()
        val session = owner.begin().apply { cleanup = { staged.remove() } }
        var retained: KmpFile? = null
        var dismiss: (() -> Unit)? = null
        try {
            assertTrue(manager.copyItemAtURL(staged.url, toURL = destination, error = null))
            session.beginPresentation { dismiss = it }
            assertTrue(session.claimResult())
            val delivery = launch(start = CoroutineStart.UNDISPATCHED) {
                staged.deliverAfterDismissal(session, destination, { !owner.isClosed }) { retained = it }
            }
            assertTrue(fileExists(staged.url))
            assertNull(retained)
            session.presentationCompleted()
            assertNotNull(dismiss).invoke()
            delivery.join()

            val result = assertNotNull(retained)
            assertNull(owner.current)
            assertEquals(destination.absoluteString, result.originalUrl.absoluteString)
            assertEquals(staged.url.absoluteString, result.url.absoluteString)
            assertEquals("requested.bin", result.url.lastPathComponent)
            assertContentEquals(bytes, KmpFile(source).readByteArray())
            assertContentEquals(bytes, KmpFile(destination).readByteArray())
            assertTrue(removeStaging(source))
            assertTrue(manager.removeItemAtURL(destination, error = null))
            assertContentEquals(bytes, result.readByteArray())
            assertTrue(result.releaseTemporaryCopy())
        } finally {
            owner.close()
            removeStaging(source)
            removeStaging(staged.url)
            manager.removeItemAtURL(destination, error = null)
        }
    }

    @Test
    fun retainedResultSurvivesCallbackReentryDisposalAndException() = runBlocking {
        val staged = StagedExport(assertNotNull(stageExportData(NSData(), "throwing-callback.bin")))
        val owner = IosDialogOwner()
        val session = owner.begin().apply { cleanup = { staged.remove() } }
        val failure = IllegalStateException("callback failed after retaining the result")
        var retained: KmpFile? = null
        try {
            assertTrue(session.claimResult())
            assertSame(failure, assertFailsWith<IllegalStateException> {
                staged.deliverAfterDismissal(session, destinationUrl(), { !owner.isClosed }) {
                    retained = assertNotNull(it)
                    val successor = owner.begin()
                    session.finish()
                    assertSame(successor, owner.current)
                    owner.close()
                    throw failure
                }
            })
            assertTrue(fileExists(assertNotNull(retained).url))
            assertNull(owner.current)
            assertFalse(staged.remove())
        } finally {
            owner.close()
            removeStaging(staged.url)
        }
    }

    @Test
    fun cancelledDeliveryLetsNativeDismissalRemoveStaging() = runBlocking {
        val staged = StagedExport(assertNotNull(stageExportData(NSData(), "cancelled.bin")))
        val owner = IosDialogOwner()
        val session = owner.begin().apply { cleanup = { staged.remove() } }
        var dismiss: (() -> Unit)? = null
        try {
            session.beginPresentation { dismiss = it }
            session.presentationCompleted()
            assertTrue(session.claimResult())
            val delivery = async(start = CoroutineStart.UNDISPATCHED) {
                staged.deliverAfterDismissal(session, destinationUrl(), { !owner.isClosed }) {
                    error("A cancelled result must not be delivered")
                }
            }
            delivery.cancelAndJoin()
            assertTrue(fileExists(staged.url))
            assertNotNull(dismiss).invoke()
            assertFalse(fileExists(staged.url))
            assertNull(owner.current)
        } finally {
            owner.close()
            dismiss?.invoke()
            staged.remove()
        }
    }

    @Test
    fun nativeCancellationRemovesStagingBeforeReportingNull() = runBlocking {
        val staged = StagedExport(assertNotNull(stageExportData(NSData(), "native-cancel.bin")))
        val owner = IosDialogOwner()
        val session = owner.begin().apply { cleanup = { staged.remove() } }
        var delivered = false
        try {
            assertTrue(session.claimResult())
            staged.deliverAfterDismissal(session, null, { !owner.isClosed }) { result ->
                assertNull(result)
                assertFalse(fileExists(staged.url))
                assertNull(owner.current)
                delivered = true
            }
            assertTrue(delivered)
        } finally {
            owner.close()
            staged.remove()
        }
    }

    @Test
    fun resultSuppressedAfterNativeDismissalStillRemovesStaging() = runBlocking {
        val staged = StagedExport(assertNotNull(stageExportData(NSData(), "suppressed.bin")))
        val owner = IosDialogOwner()
        val session = owner.begin().apply { cleanup = { staged.remove() } }
        try {
            assertTrue(session.claimResult())
            staged.deliverAfterDismissal(session, destinationUrl(), canDeliver = {
                assertNull(owner.current)
                owner.close()
                !owner.isClosed
            }) { error("A disposed owner must not receive the result") }
            assertFalse(fileExists(staged.url))
        } finally {
            owner.close()
            staged.remove()
        }
    }

    private fun destinationUrl(): NSURL =
        NSURL.fileURLWithPath("${NSTemporaryDirectory().removeSuffix("/")}/nativecmpkit-destination-${NSUUID().UUIDString}.bin")

    private fun fileExists(url: NSURL): Boolean = NSFileManager.defaultManager.fileExistsAtPath(assertNotNull(url.path))

    /** A real Foundation write returns false on a directory; no injected Boolean or mock NSData. */
    @Test
    fun nativeWriteFalseCleansOnlyPrivateStagingAndNeverReturnsSuccess() = runBlocking {
        val bytes = byteArrayOf(8, 0, -1, 4)
        val source = assertNotNull(stageExportData(bytes.usePinnedData(), "preserved-source.bin"))
        val rejected = assertNotNull(stageExportData(NSData(), "rejected-export.bin"))
        val manager = NSFileManager.defaultManager
        val rejectedParent = assertNotNull(rejected.URLByDeletingLastPathComponent)
        try {
            assertTrue(manager.removeItemAtURL(rejected, error = null))
            assertTrue(manager.createDirectoryAtURL(rejected, withIntermediateDirectories = false,
                attributes = null, error = null))
            assertTrue(manager.fileExistsAtPath(rejected.path!!))
            assertFalse(NSData().writeToURL(rejected, atomically = true), "Calibrate an actual native false result")

            var presentations = 0
            assertFailsWith<FilePickerException> {
                // This is the production handoff gate immediately preceding picker creation.
                stageSaverExportForHandoff {
                    writeExportDataToStaging(NSData(), rejected)?.let(::StagedExport)
                }
                presentations++
            }
            assertEquals(0, presentations, "A failed native write must never reach picker presentation")

            assertFalse(manager.fileExistsAtPath(rejectedParent.path!!), "The private staging directory is removed")
            assertTrue(manager.fileExistsAtPath(source.path!!), "Another operation's source remains owned by its caller")
            assertContentEquals(bytes, KmpFile(source).readByteArray())
        } finally { removeStaging(source); removeStaging(rejected) }
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun ByteArray.usePinnedData(): NSData =
    usePinned { pinned -> NSData.dataWithBytes(pinned.addressOf(0), size.toULong()) }
