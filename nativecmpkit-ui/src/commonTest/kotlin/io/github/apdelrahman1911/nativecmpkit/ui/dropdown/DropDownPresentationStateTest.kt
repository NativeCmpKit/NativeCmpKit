package io.github.apdelrahman1911.nativecmpkit.ui.dropdown

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Request/completion ordering only; UIKit callback delivery still needs a real application host. */
class DropDownPresentationStateTest {
    @Test
    fun openingKeepsTheOwnerRequestUntilActualDismissal() {
        val state = DropDownPresentationState()
        state.setExpanded(true)
        val presentation = assertNotNull(state.beginPresentation())
        assertTrue(state.requested)
        assertFalse(state.isPresented)
        state.didDisplay()
        assertTrue(state.isPresented)
        assertTrue(state.requested)
        assertSame(presentation, state.willEnd())
        assertTrue(state.didEnd(presentation))
        assertFalse(state.isPresented)
        assertFalse(state.requested)
    }

    @Test
    fun nativeDismissalCompletionNotifiesOnlyOnce() {
        val state = displayed()
        val ending = assertNotNull(state.willEnd())
        assertNull(state.willEnd())
        assertTrue(state.didEnd(ending))
        assertFalse(state.didEnd(ending))
    }

    @Test
    fun ownerCloseDuringOpeningDismissesWithoutAnOwnerCallback() {
        val state = DropDownPresentationState()
        state.setExpanded(true)
        val opening = assertNotNull(state.beginPresentation())
        state.setExpanded(false)
        assertTrue(state.shouldDismissNative)
        state.didDisplay()
        assertTrue(state.shouldDismissNative)
        assertSame(opening, state.willEnd())
        assertFalse(state.didEnd(opening))
        assertFalse(state.isPresented)
    }

    @Test
    fun closeAndReopenDuringAnimationPreservesTheNewRequest() {
        val state = displayed()
        state.setExpanded(false)
        val old = assertNotNull(state.willEnd())
        state.setExpanded(true)
        assertNull(state.beginPresentation())
        assertFalse(state.didEnd(old))
        assertTrue(state.requested)
        val reopened = assertNotNull(state.beginPresentation())
        assertNotSame(old, reopened)
        state.didDisplay()
        assertSame(reopened, state.willEnd())
        assertTrue(state.didEnd(reopened))
    }

    @Test
    fun replacingARequestBeforeDisplayStillClosesTheOldNativePresentation() {
        val state = DropDownPresentationState()
        state.setExpanded(true)
        val old = assertNotNull(state.beginPresentation())
        state.setExpanded(false)
        state.setExpanded(true)
        assertTrue(state.requested)
        assertTrue(state.shouldDismissNative)
        state.didDisplay()
        assertTrue(state.shouldDismissNative)
        assertSame(old, state.willEnd())
        assertFalse(state.didEnd(old))
        assertNotNull(state.beginPresentation())
    }

    @Test
    fun ownerCloseDuringOutsideDismissalSuppressesThePendingCallback() {
        val state = displayed()
        val ending = assertNotNull(state.willEnd())
        state.setExpanded(false)
        assertFalse(state.didEnd(ending))
        assertFalse(state.requested)
        assertNull(state.beginPresentation())
    }

    @Test
    fun repeatedExpandedTrueDoesNotReplaceTheSamePresentation() {
        val state = displayed()
        state.setExpanded(true)
        assertNull(state.beginPresentation())
        assertFalse(state.shouldDismissNative)
        assertTrue(state.didEnd(assertNotNull(state.willEnd())))
    }

    @Test
    fun disposalSuppressesLateCompletionAndFurtherRequests() {
        val state = displayed()
        val ending = assertNotNull(state.willEnd())
        state.dispose()
        state.setExpanded(true)
        assertFalse(state.didEnd(ending))
        assertFalse(state.requested)
        assertFalse(state.isPresented)
        assertNull(state.beginPresentation())
    }

    @Test
    fun anOldOrForeignCompletionCannotFinishANewerMenu() {
        val state = displayed()
        val old = assertNotNull(state.willEnd())
        assertTrue(state.didEnd(old))
        state.setExpanded(true)
        val current = assertNotNull(state.beginPresentation())
        state.didDisplay()
        assertFalse(state.didEnd(old))
        assertTrue(state.isPresented)
        val foreignState = displayed()
        val foreign = assertNotNull(foreignState.willEnd())
        assertFalse(state.didEnd(foreign))
        assertTrue(state.isPresented)
        assertSame(current, state.willEnd())
        assertTrue(state.didEnd(current))
    }

    @Test
    fun aClosedMenuDoesNotStartOrEndANativePresentation() {
        val state = DropDownPresentationState()
        state.setExpanded(false)
        assertNull(state.beginPresentation())
        assertNull(state.willEnd())
        assertFalse(state.shouldDismissNative)
    }

    @Test
    fun rejectedOpeningCanRetryWithoutDisplayOrEndCallbacks() {
        val state = DropDownPresentationState()
        state.setExpanded(true)
        val rejected = assertNotNull(state.beginPresentation())
        assertTrue(state.rejectOpening())
        assertTrue(state.requested)
        val retried = assertNotNull(state.beginPresentation())
        assertNotSame(rejected, retried)
        assertFalse(state.consumeAction(rejected))
        assertTrue(state.canConfigure)
    }

    @Test
    fun rejectingAnObsoleteOpeningKeepsTheNewRequest() {
        val state = DropDownPresentationState()
        state.setExpanded(true)
        val old = assertNotNull(state.beginPresentation())
        state.setExpanded(false)
        state.setExpanded(true)
        assertFalse(state.canConfigure)
        assertTrue(state.rejectOpening())
        val current = assertNotNull(state.beginPresentation())
        assertNotSame(old, current)
        assertTrue(state.canConfigure)
    }

    @Test
    fun rejectionCannotRetireADisplayedOrClosingPresentation() {
        val state = displayed()
        assertFalse(state.rejectOpening())
        assertNull(state.beginPresentation())
        val ending = assertNotNull(state.willEnd())
        assertFalse(state.rejectOpening())
        assertTrue(state.didEnd(ending))
    }

    @Test
    fun modelReplacementRetiresOldActionsAndDismissalOwnership() {
        val state = DropDownPresentationState()
        state.setExpanded(true)
        val old = assertNotNull(state.beginPresentation())
        state.didDisplay()
        state.replaceMenu()
        assertTrue(state.shouldDismissNative)
        assertFalse(state.consumeAction(old))
        assertFalse(state.didEnd(assertNotNull(state.willEnd())))
        val current = assertNotNull(state.beginPresentation())
        state.didDisplay()
        assertTrue(state.consumeAction(current))
        assertFalse(state.consumeAction(current))
        assertTrue(state.didEnd(assertNotNull(state.willEnd())))
    }

    @Test
    fun programmaticCloseRejectsItemDelivery() {
        val state = DropDownPresentationState()
        state.setExpanded(true)
        val opening = assertNotNull(state.beginPresentation())
        state.didDisplay()
        state.setExpanded(false)
        assertFalse(state.consumeAction(opening))
    }

    @Test
    fun disposalRejectsRetainedItemDelivery() {
        val state = DropDownPresentationState()
        state.setExpanded(true)
        val opening = assertNotNull(state.beginPresentation())
        state.didDisplay()
        state.dispose()
        assertFalse(state.consumeAction(opening))
    }

    @Test
    fun chosenItemIsAllowedDuringNativeClosingButOnlyOnce() {
        val state = DropDownPresentationState()
        state.setExpanded(true)
        val opening = assertNotNull(state.beginPresentation())
        state.didDisplay()
        assertNotNull(state.willEnd())
        assertTrue(state.consumeAction(opening))
        assertFalse(state.consumeAction(opening))
    }

    private fun displayed(): DropDownPresentationState = DropDownPresentationState().apply {
        setExpanded(true)
        assertNotNull(beginPresentation())
        didDisplay()
    }
}
