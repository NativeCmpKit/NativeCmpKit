@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.camerapicker

import androidx.compose.runtime.SideEffect
import androidx.compose.ui.uikit.LocalUIViewController
import io.github.apdelrahman1911.nativecmpkit.camerapicker.internal.onCameraApplicationMain
import io.github.apdelrahman1911.nativecmpkit.camerapicker.internal.runCameraApplicationUiTest
import io.github.apdelrahman1911.nativecmpkit.camerapicker.internal.sameNativeObject
import io.github.apdelrahman1911.nativecmpkit.camerapicker.internal.waitForCameraNative
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import platform.Foundation.NSThread
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UIViewController
import platform.darwin.NSObject
import kotlin.test.*

class IosCameraThreadingTest {
    @Test fun publicOffMainLaunchAndControlledCancellationDeliverOnMain() = runCameraApplicationUiTest {
        lateinit var parent: UIViewController
        lateinit var launcher: CameraPickerLauncher
        val results = mutableListOf<CameraPickerResult>()
        val busyException = IllegalStateException("application callback failed")
        setContent {
            parent = LocalUIViewController.current
            val current = rememberCameraPickerResultLauncher {
                assertTrue(NSThread.isMainThread)
                if (it == CameraPickerResult.Busy) throw busyException
                results += it
            }
            SideEffect { launcher = current }
        }
        runOnIdle {
            assertFalse(UIImagePickerController.isSourceTypeAvailable(
                UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera,
            ))
            assertTrue(UIImagePickerController.isSourceTypeAvailable(
                UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypePhotoLibrary,
            ))
            assertTrue(isCameraPickerSupported)
        }
        runBlocking {
            withContext(Dispatchers.Default) {
                assertFalse(NSThread.isMainThread)
                launcher.launch()
            }
        }
        waitForCameraNative {
            val picker = parent.presentedViewController as? UIImagePickerController
            picker != null && !picker.isBeingPresented() && sameNativeObject(picker.presentingViewController, parent)
        }
        // The presenting Compose root can stop driving frames while the picker is visible.
        val (picker, delegate) = onCameraApplicationMain {
            val picker = assertIs<UIImagePickerController>(parent.presentedViewController)
            val delegate = assertIs<UIImagePickerControllerDelegateProtocol>(picker.delegate)
            assertSame(busyException, assertFailsWith<IllegalStateException> { launcher.launch() })
            assertTrue(sameNativeObject(parent.presentedViewController, picker))
            assertTrue(sameNativeObject(assertIs<NSObject>(delegate), assertIs<NSObject>(picker.delegate)))
            assertTrue(results.isEmpty())
            picker to delegate
        }
        runBlocking {
            withContext(Dispatchers.IO) {
                assertFalse(NSThread.isMainThread)
                delegate.imagePickerControllerDidCancel(picker)
            }
        }
        waitForCameraNative {
            results.size == 1 && parent.presentedViewController == null && picker.presentingViewController == null &&
                !picker.isBeingDismissed() && rootIsReappeared()
        }
        var optionsReads = 0
        runOnIdle {
            assertEquals(CameraPickerResult.Cancelled, results.single())
            val disposedBeforeDispatch = CameraPickerLauncherIosImpl(parent, {
                optionsReads++
                CameraPickerOptions()
            }) { results += it }
            // Keep Main in this turn while Default queues launch, then dispose before it can run.
            runBlocking { withContext(Dispatchers.Default) { disposedBeforeDispatch.launch() } }
            disposedBeforeDispatch.dispose()
        }
        runOnIdle {
            assertEquals(0, optionsReads, "A disposed queued launch must never read launch options")
            assertNull(parent.presentedViewController)
            assertEquals(1, results.size)
        }
    }
}
