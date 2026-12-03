@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions

import platform.ContactsUI.CNContactPickerViewController
import platform.Foundation.NSThread
import platform.UIKit.UIAdaptivePresentationControllerDelegateProtocol
import platform.UIKit.UIPresentationController
import platform.UIKit.UIViewController
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_sync
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class IosContactPickerLauncherTest {
    @Test
    fun silentPresentationRefusalTimesOutAndReleasesTheLease() = onMain {
        val fixture = Fixture()
        fixture.launcher.launch()
        fixture.launcher.launch()
        assertEquals(1, fixture.pickers.size)

        fixture.checks.removeFirst().invoke()
        assertIs<ContactPickerResult.Error>(fixture.results.single())
        assertNull(fixture.pickers.single().delegate)

        fixture.launcher.launch()
        fixture.completions.first().invoke()
        assertEquals(2, fixture.pickers.size)
        assertEquals(1, fixture.results.size)
        fixture.launcher.dispose()
        fixture.checks.removeFirst().invoke()
        assertNull(fixture.pickers.last().delegate)
        assertEquals(1, fixture.results.size)
    }

    @Test
    fun unattachedPresentationCompletionReportsAnErrorAndAllowsRelaunch() = onMain {
        val fixture = Fixture()
        fixture.launcher.launch()
        fixture.completions.single().invoke()
        assertIs<ContactPickerResult.Error>(fixture.results.single())
        assertNull(fixture.pickers.single().delegate)
        fixture.launcher.launch()
        assertEquals(2, fixture.pickers.size)
        fixture.launcher.dispose()
        fixture.checks.forEach { it() }
    }

    @Test
    fun adaptiveDismissalCancelsOnceAndAllowsRelaunch() = onMain {
        val fixture = Fixture()
        fixture.launcher.launch()
        val picker = fixture.pickers.single()
        val delegate = assertIs<UIAdaptivePresentationControllerDelegateProtocol>(picker.delegate)
        val controller = UIPresentationController(presentedViewController = picker, presentingViewController = null)
        delegate.presentationControllerDidDismiss(controller)
        assertEquals(listOf<ContactPickerResult>(ContactPickerResult.Cancelled), fixture.results)
        assertNull(picker.delegate)

        fixture.launcher.launch()
        delegate.presentationControllerDidDismiss(controller)
        fixture.checks.removeFirst().invoke()
        assertEquals(2, fixture.pickers.size)
        assertEquals(1, fixture.results.size)
        fixture.launcher.dispose()
        fixture.checks.removeFirst().invoke()
    }

    private class Fixture {
        val results = mutableListOf<ContactPickerResult>()
        val pickers = mutableListOf<CNContactPickerViewController>()
        val completions = mutableListOf<() -> Unit>()
        val checks = ArrayDeque<() -> Unit>()
        val launcher = IosContactPickerLauncher(
            UIViewController(),
            canPresent = { true },
            present = { picker, completion ->
                pickers += picker
                completions += completion
            },
            scheduleCheck = { checks.addLast(it) },
            onResult = { results += it },
        )
    }

    private fun onMain(action: () -> Unit) {
        if (NSThread.isMainThread) {
            action()
        } else {
            var outcome: Result<Unit>? = null
            dispatch_sync(dispatch_get_main_queue()) { outcome = runCatching(action) }
            checkNotNull(outcome).getOrThrow()
        }
    }
}
