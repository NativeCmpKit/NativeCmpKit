@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.ui.datepicker

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.uikit.LocalUIViewController
import io.github.apdelrahman1911.nativecmpkit.core.InternalNativeCmpKitApi
import io.github.apdelrahman1911.nativecmpkit.ui.internal.datePickers
import io.github.apdelrahman1911.nativecmpkit.ui.internal.runApplicationUiTest
import io.github.apdelrahman1911.nativecmpkit.ui.internal.runNativeControlApplicationTest
import io.github.apdelrahman1911.nativecmpkit.ui.internal.runNativeUiTest
import io.github.apdelrahman1911.nativecmpkit.ui.internal.sameNativeObject
import io.github.apdelrahman1911.nativecmpkit.ui.internal.waitForNative
import platform.UIKit.UICalendarSelectionSingleDate
import platform.UIKit.UICalendarView
import platform.UIKit.UIControlEventValueChanged
import platform.UIKit.UIDatePicker
import platform.UIKit.UIDatePickerStyle
import platform.UIKit.UIView
import platform.UIKit.UIViewController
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

    @Test fun uiDatePickerBackendDisposeRemovesTargetAndSuppressesValueChanged() = runNativeControlApplicationTest { root ->
        for (style in listOf(UIDatePickerStyle.UIDatePickerStyleWheels, UIDatePickerStyle.UIDatePickerStyleCompact)) {
            val selected = mutableListOf<Long?>()
            val backend = UIDatePickerBackend(
                initialSelectedDateMillis = MAR_15_2026,
                style = style,
                onSelectionChanged = selected::add,
                resolveSelection = { it },
            )
            root.addSubview(backend.view)
            try {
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
            } finally {
                backend.dispose()
                backend.view.removeFromSuperview()
            }
        }
    }

    @Test fun datePickerManagerDisposeIsIdempotentAndSilencesCallbacks() = runNativeControlApplicationTest { root ->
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
        root.addSubview(manager.view)
        try {
            val picker = manager.view as UIDatePicker
            manager.dispose()
            manager.dispose()
            picker.sendActionsForControlEvents(UIControlEventValueChanged)
            assertTrue(selected.isEmpty())
        } finally {
            manager.dispose()
            manager.view.removeFromSuperview()
        }
    }

    @Test fun adaptiveDatePickerAndCompactDatePickerDisposeWhenLeavingComposition() = runApplicationUiTest {
        var showInline by mutableStateOf(true)
        var showCompact by mutableStateOf(true)
        lateinit var state: AdaptiveDatePickerState
        lateinit var parent: UIViewController
        setContent {
            parent = LocalUIViewController.current
            state = rememberAdaptiveDatePickerState(initialSelectedDateMillis = MAR_15_2026)
            if (showInline) {
                AdaptiveDatePicker(state = state)
            }
            if (showCompact) {
                AdaptiveCompactDatePicker(state = state)
            }
        }
        waitForIdle()
        waitForNative {
            val calendars = parent.view.allCalendars()
            val pickers = parent.view.datePickers()
            calendars.isNotEmpty() && pickers.isNotEmpty() &&
                calendars.all { sameNativeObject(it.window, parent.view.window) } &&
                pickers.all { sameNativeObject(it.window, parent.view.window) }
        }
        var capturedCalendar: UICalendarView? = null
        var capturedPicker: UIDatePicker? = null
        runOnIdle {
            capturedCalendar = parent.view.allCalendars().first()
            capturedPicker = parent.view.datePickers().first()
            assertNotNull(capturedCalendar?.delegate)
            assertNotNull(capturedCalendar?.selectionBehavior)
            showInline = false
            showCompact = false
        }
        waitForIdle()
        waitForNative {
            capturedCalendar?.window == null && capturedPicker?.window == null
        }
        runOnIdle {
            val calendar = requireNotNull(capturedCalendar)
            val picker = requireNotNull(capturedPicker)
            assertNull(calendar.delegate, "Inline UICalendarView delegate must be cleared when leaving composition")
            assertNull(calendar.selectionBehavior, "Inline UICalendarView selectionBehavior must be cleared when leaving composition")
            state.selectedDateMillis = MAR_16_2026
            picker.sendActionsForControlEvents(UIControlEventValueChanged)
            assertEquals(MAR_16_2026, state.selectedDateMillis)
        }
    }
}

private fun UIView.allCalendars(): List<UICalendarView> =
    (if (this is UICalendarView) listOf(this) else emptyList()) +
        subviews.filterIsInstance<UIView>().flatMap { it.allCalendars() }
