// Test-only NativeCmpKit Share application host (2026-11-01).
// Derived from the picker/UI host tests; these new owning-host declarations are unexecuted.
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.native.concurrent.ObsoleteWorkersApi::class,
    kotlin.experimental.ExperimentalNativeApi::class)

package io.github.apdelrahman1911.nativecmpkit.share.internal

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.uikit.LocalUIViewController
import kotlin.native.concurrent.Worker
import kotlin.native.internal.test.GeneratedSuites
import platform.Foundation.NSThread
import platform.Foundation.NSMutableData
import platform.Foundation.dataWithLength
import platform.Foundation.isEqualToData
import platform.UIKit.UIAlertAction
import platform.UIKit.UIAlertActionStyleDefault
import platform.UIKit.UIAlertController
import platform.UIKit.UIAlertControllerStyleAlert
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationState.UIApplicationStateActive
import platform.UIKit.UIViewController
import kotlin.test.*

/** Genuine application/Worker/window/composition leases, not a Skiko host claim. */
class NativeShareApplicationHostTest {
    @Test fun generatedBodyRunsOnOwnedWorkerWithActiveAttachedApplication() {
        assertFalse(NSThread.isMainThread)
        val worker = Worker.current.id
        assertTrue(GeneratedSuites.suites.isNotEmpty())
        onApplicationMain {
            assertTrue(NSThread.isMainThread)
            assertNotEquals(worker, Worker.current.id)
            assertEquals(UIApplicationStateActive, UIApplication.sharedApplication.applicationState)
            assertIs<NativeShareApplicationDelegate>(UIApplication.sharedApplication.delegate,
                "UIApplicationMain must construct and initialize the exported Objective-C delegate")
            val window = requireOwnedApplicationWindow()
            assertTrue(window.isKeyWindow())
            assertFalse(window.hidden)
            assertTrue(sameNativeObject(window, window.rootViewController?.view?.window))
        }
    }

    @Test fun nativeObjectIdentityRejectsNullAndEqualButDistinctObjects() {
        onApplicationMain {
            // Mutable native data owns two distinct allocations. NSString is
            // not exposed as NSMutableString in this toolchain's platform KLIB;
            // an unavailable import cannot supply a native identity fixture.
            val first = assertNotNull(NSMutableData.dataWithLength(3u))
            val second = assertNotNull(NSMutableData.dataWithLength(3u))
            assertTrue(first.isEqualToData(second), "The adversarial objects must really have equal native values")
            assertTrue(sameNativeObject(first, first))
            assertFalse(sameNativeObject(first, second))
            assertFalse(sameNativeObject(null, first))
            assertFalse(sameNativeObject(first, null))
            assertFalse(sameNativeObject(null, null))
            val window = requireOwnedApplicationWindow()
            assertTrue(sameNativeObject(window, window.rootViewController?.view?.window))
        }
    }

    @Test fun repeatedRealComposeRootsRecomposeDisposeAndRestoreTheirOwner() {
        val prior = onApplicationMain { requireNotNull(requireOwnedApplicationWindow().rootViewController) }
        repeat(2) {
            val text = mutableStateOf("before")
            var committed = ""
            var disposals = 0
            lateinit var parent: UIViewController
            runApplicationUiTest {
                setContent {
                    parent = LocalUIViewController.current
                    DisposableEffect(Unit) { onDispose { assertTrue(NSThread.isMainThread); disposals++ } }
                    BasicText(text.value)
                    SideEffect { committed = text.value }
                }
                runOnIdle {
                    assertTrue(NSThread.isMainThread)
                    assertTrue(sameNativeObject(parent, requireOwnedApplicationWindow().rootViewController))
                    assertTrue(sameNativeObject(requireOwnedApplicationWindow(), parent.view.window))
                    assertEquals("before", committed)
                    text.value = "after"
                }
                waitForIdle()
                runOnIdle {
                    assertEquals("after", committed)
                    assertEquals(0, disposals)
                }
            }
            onApplicationMain {
                assertEquals(1, disposals)
                assertTrue(sameNativeObject(prior, requireOwnedApplicationWindow().rootViewController))
                assertNull(parent.view.window)
                assertNull(prior.presentedViewController)
            }
        }
    }

    @Test fun failedAssertionPreservesCauseAndReleasesRealCompositionAndPresenter() {
        println("NATIVECMPKIT_SHARE_HOST_FAILURE_PROBE phase=begin")
        val prior = onApplicationMain { requireNotNull(requireOwnedApplicationWindow().rootViewController) }
        var disposals = 0
        lateinit var parent: UIViewController
        val expected = OwnedHostProbeFailure()
        lateinit var native: OwnedNativePresentation
        val failure = assertFailsWith<OwnedHostProbeFailure> {
            runApplicationUiTest {
                setContent {
                    parent = LocalUIViewController.current
                    DisposableEffect(Unit) { onDispose { assertTrue(NSThread.isMainThread); disposals++ } }
                }
                runOnIdle {
                    val alert = UIAlertController.alertControllerWithTitle("Owned library fixture", null, UIAlertControllerStyleAlert)
                    alert.addAction(UIAlertAction.actionWithTitle("Close", UIAlertActionStyleDefault) {})
                    assertTrue(NSThread.isMainThread)
                    native = retainOwnedNativePresentation(alert)
                    parent.presentViewController(alert, animated = false, completion = {
                        assertTrue(NSThread.isMainThread)
                        native.presentationCompleted()
                        println("NATIVECMPKIT_SHARE_HOST_FAILURE_PROBE phase=actual-presentation-completion")
                    })
                }
                // UIKit sets presentedViewController before its completion callback. An
                // attachment-only predicate can throw during the real transition, then
                // obscure the probe with a teardown refusal. Wait on the exact lease.
                waitForNative {
                    assertTrue(NSThread.isMainThread)
                    native.presentationAcknowledged && !native.controller.isBeingPresented() &&
                        sameNativeObject(parent.presentedViewController, native.controller) &&
                        sameNativeObject(native.controller.view.window, requireOwnedApplicationWindow())
                }
                println("NATIVECMPKIT_SHARE_HOST_FAILURE_PROBE phase=throw-original")
                throw expected
            }
        }
        println("NATIVECMPKIT_SHARE_HOST_FAILURE_PROBE phase=caught-after-host-close")
        assertSame(expected, failure, "The owning Worker must receive the original failure")
        assertTrue(failure.suppressedExceptions.isEmpty(),
            "Cleanup must not be silently hidden behind the primary assertion: ${failure.suppressedExceptions}")
        onApplicationMain {
            assertTrue(NSThread.isMainThread)
            assertTrue(native.presentationAcknowledged)
            assertTrue(native.dismissalAcknowledged, "Actual UIKit dismissal callback must precede release")
            assertNull(native.controller.view.window)
            assertEquals(1, disposals)
            assertNull(parent.presentedViewController)
            assertNull(parent.view.window)
            assertTrue(sameNativeObject(prior, requireOwnedApplicationWindow().rootViewController))
        }
        // A failed fixture cannot poison the next native presentation lease.
        runApplicationUiTest { setContent { }; runOnIdle { requireOwnedApplicationWindow() } }
        println("NATIVECMPKIT_SHARE_HOST_FAILURE_PROBE phase=fresh-host-verified")
    }

    private class OwnedHostProbeFailure : IllegalStateException("Intentional caught host-cleanup fixture")

}
