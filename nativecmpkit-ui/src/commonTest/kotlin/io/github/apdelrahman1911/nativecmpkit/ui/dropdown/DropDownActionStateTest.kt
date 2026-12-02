package io.github.apdelrahman1911.nativecmpkit.ui.dropdown

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DropDownActionStateTest {
    @Test
    fun unchangedDescriptorInstancesKeepTheirCallbackOwnership() {
        val state = DropDownActionState()
        var calls = 0
        val item = AdaptiveDropDownItem("Open", onClick = { calls++ })
        assertTrue(state.updateModel(listOf(item), emptyList()))
        val retained = state.callback(0, canInvoke = { true })
        assertFalse(state.updateModel(listOf(item), emptyList()))
        retained()
        assertEquals(1, calls)
    }

    @Test
    fun reorderingDuplicateTitlesCannotRedirectARetainedAction() {
        val state = DropDownActionState()
        var firstCalls = 0
        var secondCalls = 0
        val first = AdaptiveDropDownItem("Delete", onClick = { firstCalls++ })
        val second = AdaptiveDropDownItem("Delete", onClick = { secondCalls++ })
        state.updateModel(listOf(first, second), emptyList())
        val retained = state.callback(0, canInvoke = { true })
        state.updateModel(listOf(second, first), emptyList())
        retained()
        assertEquals(0, firstCalls)
        assertEquals(0, secondCalls)
        state.callback(0, canInvoke = { true })()
        assertEquals(1, secondCalls)
    }

    @Test
    fun reorderingDuplicateSectionTitlesRetiresTheOriginalMenu() {
        val state = DropDownActionState()
        var firstCalls = 0
        var secondCalls = 0
        val first = AdaptiveDropDownSection("", listOf(
            AdaptiveDropDownItem("Delete", onClick = { firstCalls++ }),
        ))
        val second = AdaptiveDropDownSection("", listOf(
            AdaptiveDropDownItem("Delete", onClick = { secondCalls++ }),
        ))
        state.updateModel(emptyList(), listOf(first, second))
        val retained = state.callback(0, 0, canInvoke = { true })
        state.updateModel(emptyList(), listOf(second, first))
        retained()
        assertEquals(0, firstCalls)
        assertEquals(0, secondCalls)
        state.callback(0, 0, canInvoke = { true })()
        assertEquals(1, secondCalls)
    }

    @Test
    fun callbackOnlyReplacementRetiresTheOldActionAndBuildsTheNewCallback() {
        val state = DropDownActionState()
        var oldCalls = 0
        var newCalls = 0
        val old = AdaptiveDropDownItem("Open", onClick = { oldCalls++ })
        state.updateModel(listOf(old), emptyList())
        val retained = state.callback(0, canInvoke = { true })
        state.updateModel(listOf(old.copy(onClick = { newCalls++ })), emptyList())
        retained()
        state.callback(0, canInvoke = { true })()
        assertEquals(0, oldCalls)
        assertEquals(1, newCalls)
    }

    @Test
    fun snapshotsDetectInPlaceMutationOfNestedItemLists() {
        val state = DropDownActionState()
        var calls = 0
        val item = AdaptiveDropDownItem("Open", onClick = { calls++ })
        val mutableItems = mutableListOf(item)
        val section = AdaptiveDropDownSection(items = mutableItems)
        state.updateModel(emptyList(), listOf(section))
        val retained = state.callback(0, 0, canInvoke = { true })
        mutableItems.clear()
        assertTrue(state.updateModel(emptyList(), listOf(section)))
        retained()
        assertEquals(0, calls)
        assertEquals(emptyList(), state.sections.single().items)
    }

    @Test
    fun disposalRetiresActionsBeforeFurtherModelUpdates() {
        val state = DropDownActionState()
        var calls = 0
        val item = AdaptiveDropDownItem("Open", onClick = { calls++ })
        state.updateModel(listOf(item), emptyList())
        val retained = state.callback(0, canInvoke = { true })
        state.dispose()
        retained()
        assertFalse(state.updateModel(listOf(item), emptyList()))
        state.callback(0, canInvoke = { true })()
        assertEquals(0, calls)
    }

    @Test
    fun nativeRequestGuardRejectsOldActionsAfterCloseAndReopen() {
        val state = DropDownActionState()
        val presentation = DropDownPresentationState()
        var calls = 0
        state.updateModel(listOf(AdaptiveDropDownItem("Open", onClick = { calls++ })), emptyList())
        presentation.setExpanded(true)
        val old = assertNotNull(presentation.beginPresentation())
        presentation.didDisplay()
        val retained = state.callback(0, canInvoke = { presentation.consumeAction(old) })
        presentation.setExpanded(false)
        retained()
        presentation.setExpanded(true)
        val ending = assertNotNull(presentation.willEnd())
        assertFalse(presentation.didEnd(ending))
        val current = assertNotNull(presentation.beginPresentation())
        presentation.didDisplay()
        retained()
        val currentAction = state.callback(0, canInvoke = { presentation.consumeAction(current) })
        currentAction()
        currentAction()
        assertEquals(1, calls)
        presentation.dispose()
        currentAction()
        assertEquals(1, calls)
    }
}
