// Modified for NativeCmpKit (2026-10-29): actual GTK portal/JNI functionality regression.
package io.github.apdelrahman1911.nativecmpkit.picker

import io.github.apdelrahman1911.nativecmpkit.picker.platform.PlatformFilePicker
import io.github.apdelrahman1911.nativecmpkit.picker.platform.withPickerParent
import io.github.apdelrahman1911.nativecmpkit.picker.platform.withNativePicker
import io.github.apdelrahman1911.nativecmpkit.picker.internal.jodd.net.MimeTypes
import kotlinx.coroutines.Dispatchers
import java.awt.Toolkit
import javax.swing.JFrame
import javax.swing.SwingUtilities
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Production owning operations, packaged JNI and a real private GTK FileChooser.
 * No Compose/sample host, chooser substitute, borrowed parent or other user's bus.
 * Exact Linux-only cases are N/A on other desktop OS families, never passed there.
 */
class NativeLinuxPortalFunctionalityTest {
    @Test fun parentedPortalModernAndRegisteredCustomFiltersExcludeOtherVisibleFiles() = runBlocking {
        requirePortal()
        // XToolkit on a Wayland desktop is XWayland evidence, never an xdg-foreign export.
        assertEquals("sun.awt.X11.XToolkit", Toolkit.getDefaultToolkit().javaClass.name)
        println("NATIVECMPKIT_PICKER_BACKEND toolkit=${Toolkit.getDefaultToolkit().javaClass.name} " +
            "session=${System.getenv("XDG_SESSION_TYPE")} wayland=${System.getenv("WAYLAND_DISPLAY")} " +
            "display=${System.getenv("DISPLAY")} parent=x11 peerLifetime=admission-through-result")
        val root = Files.createTempDirectory("nck-portal-filters-").toFile()
        val expected = listOf("webp", "avif", "heic", "heif", "svg", "nckcustom").map {
            File(root, "selected.$it").apply { writeText("Synthetic extension-filter fixture: $it") }
        }
        val rejected = File(root, "must-not-be-visible.txt").apply { writeText("Not an image") }
        MimeTypes.registerMimeType("nckcustom", "application/x-nativecmpkit-portal-custom")
        val type = FilePickerFileType.Custom(listOf("image/webp", "image/avif", "image/heic", "image/heif",
            "image/svg+xml", "application/x-nativecmpkit-portal-custom"))
        var frame: JFrame? = null
        try {
            SwingUtilities.invokeAndWait {
                frame = JFrame(title()).apply { setSize(240, 160); isVisible = true }
            }
            val selectedTitle = title()
            val selected = dialog(selectedTitle, {
                withPickerParent(checkNotNull(frame)) { binding ->
                    withContext(Dispatchers.IO) {
                        withNativePicker(binding,
                            create = { PlatformFilePicker.createFilePickerHandle(root.path, type,
                                FilePickerSelectionMode.Multiple(), selectedTitle) },
                            destroy = PlatformFilePicker::destroyDialog,
                            standalone = { error("This must exercise parent/linux.rs") },
                            parented = { paths -> paths.map(::File) })
                    }
                }
            }) {
                focus(it)
                // Select every visible row in the real GTK chooser. Supplying exact file paths
                // would bypass the listing filter on some portals and prove no exclusion.
                ownedXdotool("key", "--window", "$it", "--clearmodifiers", "ctrl+a")
                ownedXdotool("key", "--window", "$it", "--clearmodifiers", "Return")
            }
            assertEquals(expected.map { it.canonicalFile }.toSet(), selected.map { it.canonicalFile }.toSet())
            assertEquals(expected.size, selected.size)
            assertTrue(rejected.canonicalFile !in selected.map { it.canonicalFile })
            assertEquals("Not an image", rejected.readText())
        } finally {
            SwingUtilities.invokeAndWait { frame?.dispose() }
            assertTrue(root.deleteRecursively())
        }
    }

    @Test fun singleAndMultipleOpenReturnExactRealFilesWithoutChangingTheirBytes() = runBlocking {
        requirePortal()
        val root = Files.createTempDirectory("nck-portal-open-").toFile()
        val content = byteArrayOf(0, 1, 127, -128, -1)
        val files = listOf("alpha.txt", "beta.txt", "gamma.txt").mapIndexed { index, name ->
            File(root, name).apply { writeBytes(content + index.toByte()) }
        }
        try {
            val singleTitle = title()
            val single = dialog(singleTitle, {
                PlatformFilePicker.pick(root.path, FilePickerFileType.All, FilePickerSelectionMode.Single, singleTitle, null)
            }) { selectPath(it, files.first()) }
            assertEquals(listOf(files.first().canonicalFile), single.map { it.canonicalFile })
            val multipleTitle = title()
            val multiple = dialog(multipleTitle, {
                PlatformFilePicker.pick(root.path, FilePickerFileType.All, FilePickerSelectionMode.Multiple(), multipleTitle, null)
            }) {
                focus(it)
                ownedXdotool("key", "--window", "$it", "--clearmodifiers", "ctrl+a")
                ownedXdotool("key", "--window", "$it", "--clearmodifiers", "Return")
            }
            assertEquals(files.map { it.canonicalFile }.toSet(), multiple.map { it.canonicalFile }.toSet())
            assertEquals(3, multiple.size)
            files.forEachIndexed { index, file -> assertContentEquals(content + index.toByte(), file.readBytes()) }
        } finally { assertTrue(root.deleteRecursively()) }
    }

    @Test fun folderAndSaveDialogsReturnTheSelectedDirectoryAndExactEmptyAndBinaryFiles() = runBlocking {
        requirePortal()
        val root = Files.createTempDirectory("nck-portal-save-").toFile()
        val directory = File(root, "selected-directory").apply { assertTrue(mkdir()) }
        try {
            val folderTitle = title()
            val selected = dialog(folderTitle, {
                PlatformFilePicker.pick(root.path, FilePickerFileType.Folder, FilePickerSelectionMode.Single, folderTitle, null)
            }) { selectPath(it, directory) }
            assertEquals(listOf(directory.canonicalFile), selected.map { it.canonicalFile })
            for ((name, content) in listOf("empty" to byteArrayOf(), "binary" to byteArrayOf(0, 1, 127, -128, -1))) {
                val saveTitle = title()
                val destination = File(root, "$name.bin")
                val saved = dialog(saveTitle, {
                    PlatformFilePicker.save(root.path, name, "bin", saveTitle, null, null, content)
                }) { selectSavePath(it, destination) }
                assertEquals(destination.canonicalFile, saved?.canonicalFile)
                assertTrue(destination.isFile)
                assertContentEquals(content, destination.readBytes())
            }
        } finally { assertTrue(root.deleteRecursively()) }
    }

    @Test fun cancellingEachDialogLeavesSourcesUntouchedAndAFreshNativeSessionCanStillOpen() = runBlocking {
        requirePortal()
        val root = Files.createTempDirectory("nck-portal-cancel-").toFile()
        val bytes = byteArrayOf(0, -1, -128, 127)
        val source = File(root, "source.bin").apply { writeBytes(bytes) }
        try {
            for (type in listOf(FilePickerFileType.All, FilePickerFileType.Folder)) {
                val cancelTitle = title()
                val cancelled = dialog(cancelTitle, {
                    PlatformFilePicker.pick(root.path, type, FilePickerSelectionMode.Single, cancelTitle, null)
                }) { escape(it) }
                assertTrue(cancelled.isEmpty())
                assertContentEquals(bytes, source.readBytes())
            }
            val saveTitle = title()
            assertNull(dialog(saveTitle, {
                PlatformFilePicker.save(root.path, "must-not-exist", "bin", saveTitle, null, source, null)
            }) { escape(it) })
            assertTrue(!File(root, "must-not-exist.bin").exists())
            assertEquals(setOf("source.bin"), root.listFiles()!!.map { it.name }.toSet())
            assertContentEquals(bytes, source.readBytes())
            val freshTitle = title()
            val fresh = dialog(freshTitle, {
                PlatformFilePicker.pick(root.path, FilePickerFileType.All, FilePickerSelectionMode.Single, freshTitle, null)
            }) { selectPath(it, source) }
            assertEquals(listOf(source.canonicalFile), fresh.map { it.canonicalFile })
        } finally { assertTrue(root.deleteRecursively()) }
    }

    private fun requirePortal() {
        assumeTrue("Actual GTK portal scenarios are Linux-only", System.getProperty("os.name") == "Linux")
        check(System.getenv("NATIVECMPKIT_PICKER_PORTAL_PID")?.toLongOrNull()?.let { it > 0 } == true)
        check(System.getenv("DISPLAY") == System.getenv("NATIVECMPKIT_PICKER_OWNED_DISPLAY"))
    }

    private fun title() = "NativeCmpKit-Portal-${UUID.randomUUID()}"

    private suspend fun <T> dialog(title: String, operation: suspend () -> T, input: suspend (Long) -> Unit): T = coroutineScope {
        val owner = async { operation() }
        try {
            var id: Long? = null
            withTimeout(20_000) {
                while (id == null) {
                    val windows = visible(title)
                    check(windows.size <= 1) { "One native session must not open duplicate dialogs" }
                    id = windows.singleOrNull()
                    if (id == null) delay(20)
                }
            }
            check(windowTitle(checkNotNull(id)) == title)
            input(checkNotNull(id))
            val result = withTimeout(20_000) { owner.await() }
            withTimeout(10_000) { while (visible(title).isNotEmpty()) delay(20) }
            result
        } finally {
            // A failed fixture must release its real OS dialog before joining the native owner.
            withContext(NonCancellable) {
                for (id in visible(title)) {
                    try { check(windowTitle(id) == title); escape(id) }
                    catch (failure: IllegalStateException) { if (visible(title).contains(id)) throw failure }
                }
                withTimeout(15_000) { owner.join() }
            }
        }
    }

    private fun visible(title: String): List<Long> {
        check(title.matches(Regex("NativeCmpKit-[A-Za-z0-9-]+")))
        return ownedXdotool("search", "--all", "--onlyvisible", "--pid", checkNotNull(System.getenv("NATIVECMPKIT_PICKER_PORTAL_PID")),
            "--name", "^$title$", allowEmpty = true).lines().filter { it.isNotBlank() }.map { it.toLong() }
    }

    private fun windowTitle(id: Long): String {
        assertEquals(System.getenv("NATIVECMPKIT_PICKER_PORTAL_PID"), ownedXdotool("getwindowpid", "$id"))
        return ownedXdotool("getwindowname", "$id")
    }

    private fun focus(id: Long) = ownedXdotool("windowfocus", "--sync", "$id")
    private fun escape(id: Long) {
        focus(id)
        assertEquals(id.toString(), ownedXdotool("getwindowfocus"), "Cancellation requires the owned dialog to hold input focus")
        // The display is owned by this test. Use XTEST input on the focused
        // dialog so that GTK receives an ordinary key rather than XSendEvent.
        ownedXdotool("key", "--clearmodifiers", "Escape")
    }

    private suspend fun selectSavePath(id: Long, file: File) {
        val title = windowTitle(id)
        focus(id)
        ownedXdotool("key", "--window", "$id", "--clearmodifiers", "ctrl+l")
        // GTK save edits initially select the basename, not its existing extension.
        // Replace the complete entry; never "fix" an OS-selected destination path.
        ownedXdotool("key", "--window", "$id", "--clearmodifiers", "ctrl+a")
        ownedXdotool("type", "--window", "$id", "--clearmodifiers", "--delay", "1", file.absolutePath)
        ownedXdotool("key", "--window", "$id", "--clearmodifiers", "Return")
        delay(200)
        if (visible(title).contains(id)) ownedXdotool("key", "--window", "$id", "--clearmodifiers", "Return")
    }

    private suspend fun selectPath(id: Long, file: File) {
        val title = windowTitle(id)
        focus(id)
        ownedXdotool("key", "--window", "$id", "--clearmodifiers", "ctrl+l")
        ownedXdotool("type", "--window", "$id", "--clearmodifiers", "--delay", "1", file.absolutePath)
        ownedXdotool("key", "--window", "$id", "--clearmodifiers", "Return")
        delay(200)
        if (visible(title).contains(id)) ownedXdotool("key", "--window", "$id", "--clearmodifiers", "Return")
    }

}
