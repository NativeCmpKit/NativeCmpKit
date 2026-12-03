@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions

import platform.ContactsUI.CNContactPickerDelegateProtocol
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
import kotlin.test.assertSame
import kotlin.test.assertTrue

class IosContactPickerLauncherTest {
    @Test
    fun lateUIKitCompletionDismissesTheReleasedPickerWhileTheNextRequestIsActive() = onMain {
        val fixture = Fixture()
        fixture.launcher.launch()
        val first = fixture.pickers.single()
        fixture.checks.removeFirst().invoke()
        assertIs<ContactPickerResult.Error>(fixture.results.single())
        assertNull(first.delegate)

        fixture.launcher.launch()
        val second = fixture.pickers.last()
        fixture.attach(1)
        fixture.attach(0)

        assertSame(first, fixture.dismissed.single())
        assertNull(first.delegate)
        assertEquals(1, fixture.results.size)
        fixture.launcher.launch()
        assertEquals(2, fixture.pickers.size)

        val delegate = assertIs<CNContactPickerDelegateProtocol>(second.delegate)
        delegate.contactPickerDidCancel(second)
        assertSame(second, fixture.dismissed.last())
        assertNull(second.delegate)
        assertEquals(2, fixture.results.size)
        assertSame(ContactPickerResult.Cancelled, fixture.results.last())
    }

    @Test
    fun lateUIKitCompletionAfterDisposalDismissesThePickerWithoutAResult() = onMain {
        val fixture = Fixture()
        fixture.launcher.launch()
        val picker = fixture.pickers.single()

        fixture.launcher.dispose()
        assertNull(picker.delegate)
        fixture.checks.removeFirst().invoke()
        fixture.attach(0)

        assertSame(picker, fixture.dismissed.single())
        assertNull(picker.delegate)
        assertTrue(fixture.results.isEmpty())
    }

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
        val dismissed = mutableListOf<CNContactPickerViewController>()
        val completions = mutableListOf<() -> Unit>()
        val checks = ArrayDeque<() -> Unit>()
        private val attached = mutableSetOf<CNContactPickerViewController>()
        val launcher = IosContactPickerLauncher(
            UIViewController(),
            canPresent = { true },
            present = { picker, completion ->
                pickers += picker
                completions += completion
            },
            scheduleCheck = { checks.addLast(it) },
            hasPresenter = { it in attached },
            hasWindow = { it in attached },
            dismiss = { picker, _, completion ->
                dismissed += picker
                attached -= picker
                completion?.invoke()
            },
            onResult = { results += it },
        )

        fun attach(index: Int) {
            attached += pickers[index]
            completions[index]()
        }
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
