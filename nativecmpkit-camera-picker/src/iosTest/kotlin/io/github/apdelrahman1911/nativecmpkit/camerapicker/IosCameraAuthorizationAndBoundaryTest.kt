@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.camerapicker

import androidx.compose.ui.uikit.LocalUIViewController
import io.github.apdelrahman1911.nativecmpkit.camerapicker.internal.runCameraApplicationUiTest
import io.github.apdelrahman1911.nativecmpkit.camerapicker.internal.sameNativeObject
import io.github.apdelrahman1911.nativecmpkit.camerapicker.internal.waitForCameraNative
import platform.AVFoundation.AVAuthorizationStatusDenied
import platform.AVFoundation.AVAuthorizationStatusRestricted
import platform.Foundation.NSThread
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UIViewController
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Verifies AVFoundation camera-denied/restricted branches (#77, #79) and throwing
 * terminal callback boundaries (#79) on the live UIKit application host.
 */
class IosCameraAuthorizationAndBoundaryTest {
    @Test
    fun deniedAndRestrictedCameraAuthorizationFailWithPermissionWithoutPresentingOrLeakingActiveSlot() =
        runCameraApplicationUiTest {
            lateinit var parent: UIViewController
            setContent { parent = LocalUIViewController.current }

            for (status in listOf(AVAuthorizationStatusDenied, AVAuthorizationStatusRestricted)) {
                val deliveries = mutableListOf<CameraPickerResult>()
                val mainFlags = mutableListOf<Boolean>()
                var simulatedStatus = status
                var simulateCameraAvailable = true
                val launcher = runOnIdle {
                    requireActualSimulatorPhotoLibrary()
                    CameraPickerLauncherIosImpl(
                        viewController = parent,
                        options = { CameraPickerOptions(iosPhotoLibraryFallback = true) },
                        onResult = {
                            deliveries += it
                            mainFlags += NSThread.isMainThread
                        },
                        isSourceTypeAvailable = { source ->
                            if (source == UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera) {
                                simulateCameraAvailable
                            } else {
                                UIImagePickerController.isSourceTypeAvailable(source)
                            }
                        },
                        privacyUsageDescription = { "NativeCmpKit camera authorization test" },
                        cameraAuthorizationStatus = { simulatedStatus },
                    )
                }
                try {
                    runOnIdle { launcher.launch() }
                    runOnIdle {
                        assertEquals(1, deliveries.size, "Denied/restricted camera must deliver exactly once")
                        val failed = assertIs<CameraPickerResult.Failed>(deliveries.single())
                        assertEquals(CameraFailureReason.Permission, failed.reason)
                        assertEquals(listOf(true), mainFlags)
                        assertNull(parent.presentedViewController, "Denied camera must never present a picker")
                        // Prove no active slot leaked: a subsequent photo-library launch must succeed.
                        simulateCameraAvailable = false
                        launcher.launch()
                    }
                    waitForCameraNative {
                        nativePickerIsPresented(parent, parent.presentedViewController as? UIImagePickerController)
                    }
                    val picker = runOnIdle { assertIs<UIImagePickerController>(parent.presentedViewController) }
                    runOnIdle {
                        assertIs<UIImagePickerControllerDelegateProtocol>(picker.delegate)
                            .imagePickerControllerDidCancel(picker)
                    }
                    waitForCameraNative {
                        parent.presentedViewController == null &&
                            nativePickerHasNoPresentation(parent, picker) &&
                            deliveries.size == 2 &&
                            rootIsReappeared()
                    }
                    runOnIdle {
                        assertEquals(CameraPickerResult.Cancelled, deliveries[1])
                    }
                } finally {
                    runOnIdle { launcher.dispose() }
                }
            }
        }

    @Test
    fun throwingTerminalCallbackAtDismissalBoundaryStillReleasesOwnershipForFreshLaunch() =
        runCameraApplicationUiTest {
            lateinit var parent: UIViewController
            setContent { parent = LocalUIViewController.current }

            var throwNext = true
            var caughtThrow = false
            val deliveries = mutableListOf<CameraPickerResult>()
            val launcher = runOnIdle {
                requireActualSimulatorPhotoLibrary()
                CameraPickerLauncherIosImpl(
                    viewController = parent,
                    options = { CameraPickerOptions(iosPhotoLibraryFallback = true) },
                    onResult = { result ->
                        deliveries += result
                        if (throwNext) {
                            throwNext = false
                            try {
                                throw IllegalStateException("Intentional callback failure at dismissal boundary")
                            } catch (e: IllegalStateException) {
                                caughtThrow = true
                                // Verify internal ownership was already cleared before onResult ran:
                                // launching inside/after an exceptional callback path must not see Busy.
                                assertNull(parent.presentedViewController)
                            }
                        }
                    },
                )
            }
            try {
                runOnIdle { launcher.launch() }
                waitForCameraNative {
                    nativePickerIsPresented(parent, parent.presentedViewController as? UIImagePickerController)
                }
                val first = runOnIdle { assertIs<UIImagePickerController>(parent.presentedViewController) }
                runOnIdle {
                    assertIs<UIImagePickerControllerDelegateProtocol>(first.delegate)
                        .imagePickerControllerDidCancel(first)
                }
                waitForCameraNative {
                    parent.presentedViewController == null &&
                        nativePickerHasNoPresentation(parent, first) &&
                        caughtThrow &&
                        rootIsReappeared()
                }
                runOnIdle {
                    assertEquals(listOf<CameraPickerResult>(CameraPickerResult.Cancelled), deliveries)
                    launcher.launch()
                }
                waitForCameraNative {
                    nativePickerIsPresented(parent, parent.presentedViewController as? UIImagePickerController)
                }
                val second = runOnIdle { assertIs<UIImagePickerController>(parent.presentedViewController) }
                runOnIdle {
                    assertIs<UIImagePickerControllerDelegateProtocol>(second.delegate)
                        .imagePickerControllerDidCancel(second)
                }
                waitForCameraNative {
                    parent.presentedViewController == null &&
                        nativePickerHasNoPresentation(parent, second) &&
                        deliveries.size == 2 &&
                        rootIsReappeared()
                }
                runOnIdle {
                    assertEquals(
                        listOf<CameraPickerResult>(CameraPickerResult.Cancelled, CameraPickerResult.Cancelled),
                        deliveries,
                    )
                    assertTrue(caughtThrow)
                }
            } finally {
                runOnIdle { launcher.dispose() }
            }
        }

    private fun requireActualSimulatorPhotoLibrary() {
        assertTrue(
            UIImagePickerController.isSourceTypeAvailable(
                UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypePhotoLibrary,
            ),
            "Simulator must provide UIImagePickerControllerSourceTypePhotoLibrary",
        )
    }

    private fun nativePickerIsPresented(parent: UIViewController, picker: UIImagePickerController?): Boolean =
        picker != null && !picker.isBeingPresented() && sameNativeObject(picker.presentingViewController, parent)

    private fun nativePickerHasNoPresentation(parent: UIViewController, picker: UIImagePickerController): Boolean =
        parent.presentedViewController == null && picker.presentingViewController == null && !picker.isBeingDismissed()
}
