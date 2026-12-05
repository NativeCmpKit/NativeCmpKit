// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.picker.platform

import java.awt.GraphicsEnvironment
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import javax.swing.JFrame
import javax.swing.JTextField
import javax.swing.SwingUtilities
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import kotlin.test.*

/** Real packaged picker JNI + PID/title-owned Win32/AppKit observation. No chooser replacement. */
class NativeParentWindowBoundaryTest {
    @Test fun windowsDestroyedParentBeforeShowIsStale() = withHost("Windows") { frame ->
        request(frame) { show, _ ->
            edt { frame.dispose() }
            assertIs<NativePickerParentStale>(show().get(10, TimeUnit.SECONDS).exceptionOrNull())
        }
    }

    @Test fun windowsDestroyingParentWhileComDialogIsVisibleClosesTheActualDialog() = withHost("Windows") { frame ->
        request(frame) { show, title ->
            val result = show()
            await("Real owned COM dialog never became visible") { flags(title) and 2 != 0 }
            edt { frame.dispose() }
            assertIs<NativePickerParentStale>(result.get(10, TimeUnit.SECONDS).exceptionOrNull())
            println("NATIVECMPKIT_PICKER_PARENT platform=win32 destruction=during-visible-show outcome=Stale")
        }
    }

    @Test fun windowsCancelRestoresForegroundToTheStillLiveOwner() = withHost("Windows") { frame ->
        request(frame) { show, title ->
            val result = show()
            await("Real owned COM dialog never became visible") { flags(title) and 2 != 0 }
            assertTrue(flags(title, cancel = true) and 2 != 0)
            assertTrue(result.get(10, TimeUnit.SECONDS).getOrThrow().isEmpty())
            await("COM cancellation failed to restore the native owner focus") { flags(title) and 4 != 0 }
            assertTrue(edt { frame.isActive && frame.isDisplayable })
        }
    }

    @Test fun appKitPresentationFiltersAndDismissalRunOnActualMainThread() = withHost("Mac OS X") { frame ->
        request(frame) { show, title ->
            val result = show()
            await("Real owned AppKit sheet never became visible") { flags(title) and 2 != 0 }
            val visible = flags(title)
            assertEquals(8, visible and 8, "NSThread.isMainThread must hold inside actual sheet presentation")
            assertEquals(32, visible and 32, "NSOpenPanel must retain all modern/custom allowed file types")
            assertEquals(0, visible and 64, "A production AppKit callback ran off main")
            flags(title, cancel = true)
            assertTrue(result.get(10, TimeUnit.SECONDS).getOrThrow().isEmpty())
            await("Actual AppKit completion was not observed on main") { flags(title) and 16 != 0 }
            assertEquals(0, flags(title) and (2 or 64))
            println("NATIVECMPKIT_PICKER_APPKIT presentationMain=true completionMain=true " +
                "checkerInjected=${System.getenv("DYLD_INSERT_LIBRARIES")?.contains("libMainThreadChecker.dylib") == true}")
        }
    }

    private fun request(frame: JFrame, body: (() -> Future<Result<Array<String>>>, String) -> Unit) {
        val title = edt { frame.title }
        val lease = edt { PickerParentLease.acquire(frame) }
        var parent = 0L
        var config = 0L
        val executor = Executors.newSingleThreadExecutor()
        var pending: Future<Result<Array<String>>>? = null
        try {
            PickerWindowWitness.install(title)
            parent = edt { NativeFilePickerBridge.acquireParent(frame) }
            config = NativeFilePickerBridge.createFileDialog("Owned NativeCmpKit picker", null, extensions.split(',').toTypedArray(), false, 0)
            body({
                check(pending == null)
                executor.submit<Result<Array<String>>> {
                    runCatching { NativeFilePickerBridge.showParentedDialog(config, parent, PickerParentRequest(lease, null)) }
                }.also { pending = it }
            }, title)
        } finally {
            try {
                // Retire the actual owner even on an assertion failure, then wait for native teardown.
                edt { frame.dispose() }
                pending?.get(10, TimeUnit.SECONDS)
            } finally {
                if (config != 0L) NativeFilePickerBridge.destroyDialog(config)
                if (parent != 0L) NativeFilePickerBridge.releaseParent(parent)
                edt { lease.close() }
                executor.shutdownNow()
                PickerWindowWitness.reset()
            }
        }
    }

    private fun withHost(os: String, body: (JFrame) -> Unit) {
        assumeTrue("Real $os native UI evidence only", System.getProperty("os.name").startsWith(os))
        assumeFalse("A graphical session is required", GraphicsEnvironment.isHeadless())
        assumeTrue("Opt-in required; skipped is zero native tests", System.getenv("NATIVECMPKIT_NATIVE_UI_TESTS") == "true" ||
            java.lang.Boolean.getBoolean("nativecmpkit.test.nativeUi"))
        PickerWindowWitness.load()
        val frame = edt { JFrame("NativeCmpKit-parent-${UUID.randomUUID()}").apply {
            contentPane.add(JTextField("Owned focus target")); setSize(320, 180); isVisible = true; toFront(); requestFocus()
        } }
        try {
            await("Owned parent never became foreground") { flags(frame.title) and 4 != 0 }
            body(frame)
        } finally { edt { frame.dispose() } }
    }

    private fun flags(title: String, cancel: Boolean = false) = PickerWindowWitness.snapshot(title, extensions, cancel)
    private fun await(message: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        while (!condition()) { assertTrue(System.nanoTime() < deadline, message); Thread.sleep(20) }
    }
    private fun <T> edt(action: () -> T): T {
        val task = FutureTask(action)
        SwingUtilities.invokeAndWait(task)
        return task.get(10, TimeUnit.SECONDS)
    }
    private val extensions = "webp,avif,heic,heif,svg,nckcustom"
}

internal object PickerWindowWitness {
    @JvmStatic external fun install(title: String)
    @JvmStatic external fun snapshot(title: String, filters: String, cancel: Boolean): Int
    @JvmStatic external fun reset()
    private var loaded = false

    @Synchronized fun load() {
        if (loaded) return
        val mac = System.getProperty("os.name") == "Mac OS X"
        val root = Files.createTempDirectory("nck-picker-witness-")
        root.toFile().deleteOnExit()
        val source = root.resolve(if (mac) "PickerWindowWitness.m" else "PickerWindowWitness.c")
        val library = root.resolve(System.mapLibraryName("nck_picker_window_witness"))
        val includes = Path.of(System.getProperty("java.home"), "include")
        checkNotNull(javaClass.getResourceAsStream("/${source.fileName}")).use { Files.copy(it, source) }
        val command = if (mac) listOf("xcrun", "clang", "-dynamiclib", "-fobjc-arc", "-fblocks", "-framework", "AppKit",
            "-I$includes", "-I${includes.resolve("darwin")}", source.toString(), "-o", library.toString())
        else listOf("cl", "/nologo", "/LD", "/O1", "/I$includes", "/I${includes.resolve("win32")}",
            source.toString(), "/link", "/OUT:$library", "user32.lib")
        val log = root.resolve("compiler.log")
        val process = ProcessBuilder(command).directory(root.toFile()).redirectErrorStream(true).redirectOutput(log.toFile()).start()
        try {
            check(process.waitFor(45, TimeUnit.SECONDS)) { "Native witness compiler timed out" }
            check(process.exitValue() == 0) { Files.readString(log).take(16000) }
            System.load(library.toString())
            loaded = true
        } finally {
            if (process.isAlive) { process.destroyForcibly(); process.waitFor(5, TimeUnit.SECONDS) }
            // Windows cannot unlink a loaded DLL until JVM exit; keep every artifact outside the tree.
            Files.list(root).use { files -> files.forEach { it.toFile().deleteOnExit() } }
        }
    }
}
