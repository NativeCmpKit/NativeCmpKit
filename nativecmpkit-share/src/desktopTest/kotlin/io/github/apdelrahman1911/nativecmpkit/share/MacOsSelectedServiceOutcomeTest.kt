// SPDX-License-Identifier: Apache-2.0
@file:OptIn(io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi::class)
package io.github.apdelrahman1911.nativecmpkit.share

import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import io.github.apdelrahman1911.nativecmpkit.share.platform.NativeShareBridge
import java.awt.GraphicsEnvironment
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import javax.swing.JFrame
import javax.swing.SwingUtilities
import kotlinx.coroutines.*
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import kotlin.test.*

/** Real AppKit picker/service/delegates and production JNI polling. Terminal inputs are controlled;
 * these tests do not claim user selection, Mail delivery, or an external recipient's outcome. */
class MacOsSelectedServiceOutcomeTest {
    @Test fun selectedNativeServiceFailureReportsPlatformFailureOnce() = exercise(Terminal.Failure)
    @Test fun selectedNativeServiceCancellationErrorIsPlatformFailureNotSuccessfulDelivery() = exercise(Terminal.ServiceCancellation)
    @Test fun selectedNativeServiceTimeoutReportsTimedOutAndDetachesServiceDelegate() = exercise(Terminal.Timeout)
    @Test fun cancellingScopeAfterNativeServiceSelectionSuppressesLateDelivery() = exercise(Terminal.ScopeCancellation)
    @Test fun nativePickerDismissalBeforeSelectionReportsDismissedOnce() = exercise(Terminal.Dismissal)

    @Test fun actualNativeServiceSubjectPreservesAbsentEmptyAndUnicodeAcrossContentKinds() {
        requireHost()
        val root = Files.createTempDirectory("nck-share-subject-").toFile()
        try {
            val first = root.resolve("one.txt").apply { writeText("first payload") }
            val second = root.resolve("two.txt").apply { writeText("second payload") }
            for (subject in listOf(null, "", "Mail subject – π")) {
                val contents = listOf(ShareContent.Text("body", subject), ShareContent.Url("https://example.invalid/", subject),
                    ShareContent.File(KmpFile(first), "text/plain", subject),
                    ShareContent.Files(listOf(KmpFile(second), KmpFile(first), KmpFile(second)), "text/plain", subject))
                for (content in contents) exercise(Terminal.Failure, content, subject)
            }
        } finally { assertTrue(root.deleteRecursively()) }
    }

    private enum class Terminal { Failure, ServiceCancellation, Timeout, ScopeCancellation, Dismissal }

    private fun exercise(terminal: Terminal, content: ShareContent = ShareContent.Text("Owned service fixture", "Subject π"),
        subject: String? = "Subject π") {
        requireHost()
        AppKitShareWitness.load()
        NativeShareBridge.init()
        assertTrue(NativeShareBridge.isNativeShareSupported())
        assertNoOwners()
        val title = "NativeCmpKit-share-${UUID.randomUUID()}"
        val frame = edt { JFrame(title).apply { setSize(360, 160); isVisible = true; toFront(); requestFocus() } }
        val results = CopyOnWriteArrayList<ShareOutcome>()
        val failures = CopyOnWriteArrayList<Throwable>()
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.Default + CoroutineExceptionHandler { _, error -> failures += error })
        val options = ShareOptions(desktopTimeoutMillis = 15_000, allowClipboardFallback = false)
        val owner = DesktopShareOwner(scope, { options }, { results += it })
        try {
            await("Owned source window did not become active") { edt { frame.isActive } }
            AppKitShareWitness.install(title)
            owner.launch(content)
            await("Actual production AppKit picker/delegate was not observed") { AppKitShareWitness.captured() }
            assertTrue(results.isEmpty(), "Retaining/presenting a picker is not a terminal share outcome")
            if (terminal != Terminal.Dismissal) {
                assertTrue(AppKitShareWitness.select(subject), "Actual NSSharingService.subject or service delegate was lost")
                assertTrue(results.isEmpty(), "Selecting a native service is not completion")
                assertEquals(1, NativeShareBridge.activeRequestCount())
                assertEquals(1, NativeShareBridge.liveUiOperationCount())
            }
            when (terminal) {
                Terminal.Failure -> AppKitShareWitness.terminal(2)
                // Production intentionally classifies didFailToShareItems (including Cocoa
                // NSUserCancelledError) as Failed.Platform. Dismissed is reserved for nil picker selection.
                Terminal.ServiceCancellation -> AppKitShareWitness.terminal(1)
                Terminal.Dismissal -> AppKitShareWitness.terminal(0)
                Terminal.ScopeCancellation -> runBlocking { job.cancel(); withTimeout(3_000) { job.join() } }
                Terminal.Timeout -> Unit // Real production deadline, no virtual clock or replacement poller.
            }
            if (terminal != Terminal.ScopeCancellation) {
                await("Native outcome was not delivered", 20_000) { results.size == 1 }
                when (terminal) {
                    Terminal.Dismissal -> assertEquals(ShareOutcome.Dismissed, results.single())
                    Terminal.Timeout -> assertEquals(ShareFailureReason.TimedOut, assertIs<ShareOutcome.Failed>(results.single()).reason)
                    else -> assertEquals(ShareFailureReason.Platform, assertIs<ShareOutcome.Failed>(results.single()).reason)
                }
            }
            await("Production native owners were not released") {
                NativeShareBridge.activeRequestCount() == 0 && NativeShareBridge.liveUiOperationCount() == 0
            }
            assertTrue(AppKitShareWitness.detached(), "Cleanup must detach the actual selected-service and picker delegates on main")
            // Exercise a retained old delegate after cleanup. It must not create a second outcome.
            AppKitShareWitness.terminal(if (terminal == Terminal.Dismissal) 0 else 2)
            runBlocking { job.cancel(); withTimeout(3_000) { job.join() } }
            assertEquals(if (terminal == Terminal.ScopeCancellation) 0 else 1, results.size)
            assertTrue(failures.isEmpty())
            assertNoOwners()
            println("NATIVECMPKIT_APPKIT_SHARE terminal=$terminal selected=${terminal != Terminal.Dismissal} " +
                "result=${results.singleOrNull()} callbackCount=${results.size} delegatesDetached=true controlledNativeInput=true")
        } finally {
            runBlocking { job.cancel(); withTimeout(5_000) { job.join() } }
            try {
                await("Native cleanup failed") { NativeShareBridge.activeRequestCount() == 0 && NativeShareBridge.liveUiOperationCount() == 0 }
            } finally {
                AppKitShareWitness.reset()
                edt { frame.dispose() }
            }
        }
    }

    private fun requireHost() {
        assumeTrue("AppKit service tests are macOS-only", System.getProperty("os.name") == "Mac OS X")
        assumeFalse("A real graphical session is required", GraphicsEnvironment.isHeadless())
        assumeTrue("Native UI opt-in required; skips are zero executed native tests",
            System.getenv("NATIVECMPKIT_NATIVE_UI_TESTS") == "true" || java.lang.Boolean.getBoolean("nativecmpkit.test.nativeUi"))
    }
    private fun assertNoOwners() {
        assertEquals(0, NativeShareBridge.activeRequestCount())
        assertEquals(0, NativeShareBridge.liveUiOperationCount())
    }
    private fun await(reason: String, timeout: Long = 10_000, predicate: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeout)
        while (!predicate()) { assertTrue(System.nanoTime() < deadline, reason); Thread.sleep(20) }
    }
    private fun <T> edt(action: () -> T): T {
        val result = FutureTask(action)
        SwingUtilities.invokeAndWait(result)
        return result.get()
    }
}

internal object AppKitShareWitness {
    @JvmStatic external fun install(title: String)
    @JvmStatic external fun captured(): Boolean
    @JvmStatic external fun select(subject: String?): Boolean
    @JvmStatic external fun terminal(mode: Int)
    @JvmStatic external fun detached(): Boolean
    @JvmStatic external fun reset()
    private var loaded = false

    @Synchronized fun load() {
        if (loaded) return
        val root = Files.createTempDirectory("nck-appkit-share-witness-")
        root.toFile().deleteOnExit()
        val source = root.resolve("AppKitShareWitness.m")
        val library = root.resolve("libnck_appkit_share_witness.dylib")
        val log = root.resolve("compiler.log")
        val includes = Path.of(System.getProperty("java.home"), "include")
        checkNotNull(javaClass.getResourceAsStream("/AppKitShareWitness.m")).use { Files.copy(it, source) }
        val process = ProcessBuilder("xcrun", "clang", "-dynamiclib", "-fobjc-arc", "-fblocks", "-framework", "AppKit",
            "-I$includes", "-I${includes.resolve("darwin")}", source.toString(), "-o", library.toString())
            .redirectErrorStream(true).redirectOutput(log.toFile()).start()
        try {
            check(process.waitFor(45, TimeUnit.SECONDS)) { "AppKit witness compiler timed out" }
            check(process.exitValue() == 0) { Files.readString(log).take(16000) }
            System.load(library.toString())
            loaded = true
        } finally {
            if (process.isAlive) { process.destroyForcibly(); process.waitFor(5, TimeUnit.SECONDS) }
            Files.list(root).use { files -> files.forEach { it.toFile().deleteOnExit() } }
        }
    }
}
