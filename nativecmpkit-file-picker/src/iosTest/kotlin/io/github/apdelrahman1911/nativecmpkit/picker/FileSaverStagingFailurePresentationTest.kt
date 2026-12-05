@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi::class)

package io.github.apdelrahman1911.nativecmpkit.picker

import androidx.compose.runtime.SideEffect
import androidx.compose.ui.uikit.LocalUIViewController
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import io.github.apdelrahman1911.nativecmpkit.io.readByteArray
import io.github.apdelrahman1911.nativecmpkit.picker.internal.*
import kotlinx.coroutines.runBlocking
import platform.Foundation.*
import platform.posix.chmod
import platform.UIKit.UIViewController
import kotlin.test.*

/** Actual Foundation failure and public Compose launcher in the owned UIKit application. */
class FileSaverStagingFailurePresentationTest {
    @Test fun failedNativeByteWriteReportsErrorWithoutPresentingAPicker() = verifyFailure(copySource = false)

    @Test fun failedNativeCopyReportsErrorWithoutPresentingOrDeletingTheCallerSource() = verifyFailure(copySource = true)

    @Test fun readOnlyStagingDirectoryRejectsNativeWriteWithoutPresentationOrPartialFiles() =
        verifyReadOnlyDirectory(copySource = false)

    @Test fun readOnlyStagingDirectoryRejectsNativeCopyWithoutPresentationOrSourceLoss() =
        verifyReadOnlyDirectory(copySource = true)

    private fun verifyReadOnlyDirectory(copySource: Boolean) = runApplicationUiTest {
        val manager = NSFileManager.defaultManager
        val root = "${NSTemporaryDirectory().removeSuffix("/")}/nativecmpkit-readonly-${NSUUID().UUIDString}"
        val directory = "$root/staging"
        val destination = NSURL.fileURLWithPath("$directory/export.bin")
        val bytes = byteArrayOf(9, 0, -1, 42)
        val source = assertNotNull(stageExportBytes(bytes, "caller-owned.bin"))
        val data = assertNotNull(NSData.dataWithContentsOfURL(source))
        val errors = mutableListOf<FilePickerException>()
        var results = 0
        lateinit var presenter: UIViewController
        lateinit var launcher: FileSaverLauncher
        try {
            assertTrue(manager.createDirectoryAtPath(directory, true, null, null))
            assertEquals(0, chmod(directory, 0x16Du.toUShort())) // POSIX 0555, no write bits.
            // Calibrate actual Foundation denial, not a synthetic stage failure or a long leaf.
            assertFalse(data.writeToURL(destination, atomically = true))
            assertFalse(manager.copyItemAtURL(source, toURL = destination, error = null))
            assertEquals(emptyList<Any?>(), manager.contentsOfDirectoryAtPath(directory, null))
            setContent {
                presenter = LocalUIViewController.current
                val current = rememberIosFileSaverLauncher(FilePickerSettings(),
                    onError = { assertNull(presenter.presentedViewController); errors += it },
                    onResult = { results++ },
                    stageBytes = { _, _ -> writeExportDataToStaging(data, destination) },
                    stageFile = { url, _ -> copyToStaging(url, destination) },
                )
                SideEffect { launcher = current }
            }
            runOnIdle {
                assertNotNull(presenter.view.window)
                assertNull(presenter.presentedViewController)
                if (copySource) launcher.launch(KmpFile(source), "export", "bin", null)
                else launcher.launch(bytes, "export", "bin", null)
            }
            waitForNative { assertNull(presenter.presentedViewController); errors.isNotEmpty() }
            runOnIdle {
                assertEquals(1, errors.size)
                assertEquals("Could not prepare the file to save", errors.single().message)
                assertEquals(0, results)
                assertNull(presenter.presentedViewController)
            }
            assertEquals(emptyList<Any?>(), manager.contentsOfDirectoryAtPath(directory, null))
            assertFalse(manager.fileExistsAtPath(destination.path!!))
            assertContentEquals(bytes, runBlocking { KmpFile(source).readByteArray() })
        } finally {
            try {
                if (manager.fileExistsAtPath(directory)) assertEquals(0, chmod(directory, 0x1C0u.toUShort())) // 0700
                if (manager.fileExistsAtPath(root)) assertTrue(manager.removeItemAtPath(root, null))
            } finally { removeStaging(source) }
        }
    }

    private fun verifyFailure(copySource: Boolean) = runApplicationUiTest {
        val bytes = byteArrayOf(9, 0, -1, 42)
        val source = assertNotNull(stageExportBytes(bytes, "caller-owned.bin"))
        // A valid single leaf, beyond APFS NAME_MAX. This fails in Foundation's actual write/copy,
        // not name validation, a substituted Boolean, an unavailable presenter, or injected NSData.
        val baseName = "x".repeat(1024)
        val name = saverExportFileName(baseName, "bin")
        val errors = mutableListOf<FilePickerException>()
        var results = 0
        lateinit var presenter: UIViewController
        lateinit var launcher: FileSaverLauncher
        try {
            assertNull(if (copySource) stageExportFile(source, name) else stageExportBytes(bytes, name))
            setContent {
                presenter = LocalUIViewController.current
                val current = rememberFileSaverLauncher(FilePickerSettings(),
                    onError = { failure ->
                        assertNull(presenter.presentedViewController)
                        errors += failure
                    },
                    onResult = { results++ })
                SideEffect { launcher = current }
            }
            waitForIdle()
            runOnIdle {
                assertNotNull(presenter.view.window, "Require an actual attached UIKit presenter")
                assertNull(presenter.presentedViewController)
                if (copySource) launcher.launch(KmpFile(source), baseName, "bin", null)
                else launcher.launch(bytes, baseName, "bin", null)
            }
            waitForNative {
                assertNull(presenter.presentedViewController, "A failed staging operation must not present")
                errors.isNotEmpty()
            }
            runOnIdle {
                assertEquals(1, errors.size)
                assertEquals("Could not prepare the file to save", errors.single().message)
                assertEquals(0, results)
                assertNull(presenter.presentedViewController)
            }
            assertTrue(NSFileManager.defaultManager.fileExistsAtPath(assertNotNull(source.path)))
            assertContentEquals(bytes, runBlocking { KmpFile(source).readByteArray() })
        } finally { removeStaging(source) }
    }
}
