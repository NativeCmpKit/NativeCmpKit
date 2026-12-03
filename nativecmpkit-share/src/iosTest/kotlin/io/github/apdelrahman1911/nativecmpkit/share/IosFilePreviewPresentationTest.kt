@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi::class,
)

package io.github.apdelrahman1911.nativecmpkit.share

import androidx.compose.runtime.SideEffect
import androidx.compose.ui.uikit.LocalUIViewController
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import io.github.apdelrahman1911.nativecmpkit.share.internal.onApplicationMain
import io.github.apdelrahman1911.nativecmpkit.share.internal.requireOwnedApplicationWindow
import io.github.apdelrahman1911.nativecmpkit.share.internal.runApplicationUiTest
import io.github.apdelrahman1911.nativecmpkit.share.internal.waitForNative
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSThread
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.QuickLook.QLPreviewController
import platform.UIKit.UIViewController
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IosFilePreviewPresentationTest {
    @Test fun rememberedLauncherPresentsQuickLookAndCancelsOnlyItsOwnedController() = runApplicationUiTest {
        val path = NSTemporaryDirectory() + "/" + NSUUID().UUIDString + ".txt"
        val files = NSFileManager.defaultManager
        check(files.createFileAtPath(path, NSData(), null))
        val file = KmpFile(NSURL.fileURLWithPath(path))
        val results = mutableListOf<PreviewResult>()
        lateinit var launcher: FilePreviewLauncher
        lateinit var anchor: UIViewController
        var launched = false
        var preview: QLPreviewController? = null
        fun presented() = anchor.presentedViewController
            ?: requireOwnedApplicationWindow().rootViewController?.presentedViewController

        try {
            setContent {
                val controller = LocalUIViewController.current
                val current = rememberFilePreviewLauncher {
                    assertTrue(NSThread.isMainThread)
                    results += it
                }
                SideEffect {
                    launcher = current
                    anchor = controller
                }
            }
            runOnIdle {
                assertTrue(launcher.capabilities.observesDismissal)
                launcher.launch(PreviewContent(file, title = "Preview title"))
                launched = true
            }
            waitForNative {
                preview = presented() as? QLPreviewController
                preview?.viewIfLoaded?.window != null
            }
            onApplicationMain {
                val controller = assertNotNull(preview)
                val item = assertNotNull(controller.dataSource).previewController(controller, 0)
                assertEquals("Preview title", item.previewItemTitle())
                launcher.launch(file)
                assertIs<PreviewResult.Error>(results.single())
                launcher.cancel()
            }
            waitForNative { presented() == null && results.size == 2 }
            runOnIdle {
                assertEquals(PreviewResult.Cancelled, results.last())
                assertNull(assertNotNull(preview).delegate)
                assertNull(assertNotNull(preview).dataSource)
            }
        } finally {
            if (launched) {
                onApplicationMain { launcher.cancel() }
                waitForNative { presented() == null }
            }
            check(files.removeItemAtPath(path, null))
        }
    }
}
