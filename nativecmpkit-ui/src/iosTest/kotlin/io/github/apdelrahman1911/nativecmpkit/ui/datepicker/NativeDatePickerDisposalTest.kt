@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.ui.datepicker

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.apdelrahman1911.nativecmpkit.core.InternalNativeCmpKitApi
import io.github.apdelrahman1911.nativecmpkit.ui.internal.runNativeUiTest
import platform.UIKit.UICalendarSelectionSingleDate
import platform.UIKit.UICalendarView
import platform.UIKit.UIControlEventValueChanged
import platform.UIKit.UIDatePicker
import platform.UIKit.UIDatePickerStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalMaterial3Api::class, InternalNativeCmpKitApi::class, ExperimentalTestApi::class)
class NativeDatePickerDisposalTest {
    @Test fun calendarDatePickerBackendDisposeDetachesDelegatesAndSuppressesCallbacks() = runNativeUiTest {
        val selected = mutableListOf<Long?>()
        val months = mutableListOf<Long>()
        val backend = CalendarDatePickerBackend(
            initialSelectedDateMillis = MAR_15_2026,
            initialDisplayedMonthMillis = APR_1_2026,
            onDisplayedMonthChanged = months::add,
            onSelectionChanged = selected::add,
            isDaySelectable = { true },
        )
        val calendar = backend.view as UICalendarView
        val selection = calendar.selectionBehavior as UICalendarSelectionSingleDate
        val selectionDelegate = requireNotNull(selection.delegate)
        assertNotNull(calendar.delegate)
        assertNotNull(calendar.selectionBehavior)

        backend.dispose()
        backend.dispose() // idempotent

        assertNull(calendar.delegate)
        assertNull(calendar.selectionBehavior)
        selectionDelegate.dateSelection(selection, didSelectDate = selection.selectedDate)
        assertFalse(selectionDelegate.dateSelection(selection, canSelectDate = selection.selectedDate))
        backend.setSelectedDate(MAR_16_2026)
        backend.setDisplayedMonth(MAR_1_2026)
        backend.applyDateBounds(MAR_1_2026, MAR_31_2026)
        backend.updateSelectableDates()
        assertTrue(selected.isEmpty())
        assertTrue(months.isEmpty())
    }

    @Test fun uiDatePickerBackendDisposeRemovesTargetAndSuppressesValueChanged() = runNativeUiTest {
        for (style in listOf(UIDatePickerStyle.UIDatePickerStyleWheels, UIDatePickerStyle.UIDatePickerStyleCompact)) {
            val selected = mutableListOf<Long?>()
            val backend = UIDatePickerBackend(
                initialSelectedDateMillis = MAR_15_2026,
                style = style,
                onSelectionChanged = selected::add,
                resolveSelection = { it },
            )
            val picker = if (backend.view is UIDatePicker) {
                backend.view as UIDatePicker
            } else {
                backend.view.subviews.filterIsInstance<UIDatePicker>().single()
            }
            assertTrue(picker.allTargets.isNotEmpty())
            picker.sendActionsForControlEvents(UIControlEventValueChanged)
            assertEquals(1, selected.size)

            backend.dispose()
            backend.dispose() // idempotent

            picker.sendActionsForControlEvents(UIControlEventValueChanged)
            assertEquals(1, selected.size, "Disposed UIDatePickerBackend must not deliver valueChanged events")
        }
    }

    @Test fun datePickerManagerDisposeIsIdempotentAndSilencesCallbacks() = runNativeUiTest {
        val selected = mutableListOf<Long?>()
        val manager = DatePickerManager(
            initialSelectedDateMillis = MAR_15_2026,
            initialDisplayedMonthMillis = MAR_1_2026,
            onDisplayedMonthChanged = {},
            presentation = IosDatePickerPresentation.Wheels,
            onSelectionChanged = selected::add,
            isDaySelectable = { true },
            resolveSelection = { it },
        )
        val picker = manager.view as UIDatePicker
        manager.dispose()
        manager.dispose()
        picker.sendActionsForControlEvents(UIControlEventValueChanged)
        assertTrue(selected.isEmpty())
    }

    @Test fun adaptiveDatePickerAndCompactDatePickerDisposeWhenLeavingComposition() = runComposeUiTest {
        var showInline by mutableStateOf(true)
        var showCompact by mutableStateOf(true)
        setContent {
            val state = rememberAdaptiveDatePickerState(initialSelectedDateMillis = MAR_15_2026)
            if (showInline) {
                AdaptiveDatePicker(state = state)
            }
            if (showCompact) {
                AdaptiveCompactDatePicker(state = state)
            }
        }
        waitForIdle()
        showInline = false
        showCompact = false
        waitForIdle()
    }
}
