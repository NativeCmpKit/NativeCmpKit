package io.github.apdelrahman1911.nativecmpkit.permissions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ContactPickerPresentationControllerTest {
    @Test
    fun lateCompletionDismissesOnlyThePickerReleasedByTheWatchdog() {
        val fixture = Fixture()
        val first = fixture.launch()

        fixture.checks.removeFirst().invoke()
        assertIs<ContactPickerResult.Error>(fixture.results.single())
        assertFalse(first.hasDelegates)

        val second = fixture.launch()
        second.attach()
        first.attach()

        assertSame(first, fixture.dismissed.single())
        assertFalse(first.hasDelegates)
        assertTrue(second.hasDelegates)
        assertTrue(fixture.controller.canFinish(second))
        assertEquals(1, fixture.results.size)

        fixture.controller.finish(second, ContactPickerResult.Cancelled)
        assertEquals(listOf(first, second), fixture.dismissed)
        assertEquals(2, fixture.results.size)
        assertSame(ContactPickerResult.Cancelled, fixture.results.last())
    }

    @Test
    fun lateCompletionAfterDisposalDismissesWithoutReportingAResult() {
        val fixture = Fixture()
        val presentation = fixture.launch()

        fixture.controller.dispose()
        assertFalse(presentation.hasDelegates)
        fixture.checks.removeFirst().invoke()
        presentation.attach()

        assertSame(presentation, fixture.dismissed.single())
        assertFalse(presentation.hasDelegates)
        assertTrue(fixture.results.isEmpty())
    }

    private class Fixture {
        val checks = ArrayDeque<() -> Unit>()
        val results = mutableListOf<ContactPickerResult>()
        val dismissed = mutableListOf<FakePresentation>()
        val controller = ContactPickerPresentationController(
            canPresent = { true },
            scheduleCheck = { checks.addLast(it) },
            onResult = { results += it },
        )

        fun launch(): FakePresentation {
            val presentation = FakePresentation(dismissed)
            controller.launch { presentation }
            return presentation
        }
    }

    private class FakePresentation(
        private val dismissed: MutableList<FakePresentation>,
    ) : ContactPickerPresentationController.Presentation {
        override var hasPresenter = false
        override val hasWindow: Boolean get() = hasPresenter
        override val isBeingDismissed = false
        var hasDelegates = false
            private set
        private lateinit var completion: () -> Unit

        override fun present(completion: () -> Unit) {
            hasDelegates = true
            this.completion = completion
        }

        fun attach() {
            hasPresenter = true
            completion()
        }

        override fun observeDismissal() = Unit

        override fun clearDelegates() {
            hasDelegates = false
        }

        override fun dismiss(animated: Boolean, completion: (() -> Unit)?) {
            dismissed += this
            hasPresenter = false
            completion?.invoke()
        }
    }
}
