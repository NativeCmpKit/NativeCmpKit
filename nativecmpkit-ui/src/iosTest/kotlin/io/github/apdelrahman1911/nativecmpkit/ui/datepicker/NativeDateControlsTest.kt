@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.ui.datepicker

import io.github.apdelrahman1911.nativecmpkit.ui.internal.runNativeUiTest
import platform.Foundation.*
import platform.UIKit.*
import kotlin.test.*

class NativeDateControlsTest {
    @Test fun gregorianRoundTripsAcrossExtremeOffsetsAndPreEpochDates() = runNativeUiTest {
        for (offset in listOf(-12 * 3600L, 0L, 14 * 3600L)) {
            val calendar = gregorianCalendar(NSTimeZone.timeZoneForSecondsFromGMT(offset))
            assertEquals(NSCalendarIdentifierGregorian, calendar.calendarIdentifier)
            for (day in listOf(-MILLIS_PER_DAY, FEB_29_2000, MAR_15_2026)) {
                val components = utcDayToDateComponents(day).apply { this.calendar = calendar; timeZone = calendar.timeZone }
                val date = requireNotNull(calendar.dateFromComponents(components))
                assertEquals(day, date.toUtcDayMillis(calendar))
            }
        }
    }

    @Test fun uidatePickerEmptyBoundsDisableAndRecoverWithoutOverridingExplicitDisable() = runNativeUiTest {
        val backend = UIDatePickerBackend(MAR_15_2026, UIDatePickerStyle.UIDatePickerStyleWheels, {}, { it })
        val picker = backend.view as UIDatePicker
        assertEquals(NSCalendarIdentifierGregorian, picker.calendar?.calendarIdentifier)
        backend.applyDateBounds(MAR_16_2026, MAR_15_2026)
        backend.setEnabled(true)
        assertFalse(picker.enabled)
        backend.applyDateBounds(MAR_1_2026, MAR_31_2026)
        assertTrue(picker.enabled)
        assertTrue(requireNotNull(picker.minimumDate).timeIntervalSince1970 <= requireNotNull(picker.maximumDate).timeIntervalSince1970)
        backend.setEnabled(false)
        backend.applyDateBounds(null, null)
        assertFalse(picker.enabled)
    }

    @Test fun calendarEmptyBoundsKeepASafeIntervalAndRecover() = runNativeUiTest {
        val host = CalendarViewHost()
        host.applyDateBounds(MAR_1_2026, MAR_31_2026)
        val safeInterval = host.calendarView.availableDateRange
        host.applyDateBounds(MAR_16_2026, MAR_15_2026)
        assertFalse(host.calendarView.userInteractionEnabled)
        assertEquals(safeInterval, host.calendarView.availableDateRange)
        host.applyDateBounds(MAR_1_2026, MAR_31_2026)
        assertTrue(host.calendarView.userInteractionEnabled)
    }

    @Test fun skippedApiaDayDisablesCalendarAndWheels() = runNativeUiTest {
        val zone = kotlinx.datetime.TimeZone.of("Pacific/Apia")
        val skippedDay = 1_325_203_200_000L // 2011-12-30 at midnight UTC
        val host = CalendarViewHost(zone)
        val wheels = UIDatePickerBackend(null, UIDatePickerStyle.UIDatePickerStyleWheels, {}, { it }, zone)
        val picker = wheels.view as UIDatePicker
        val previous = host.calendarView.availableDateRange
        host.applyDateBounds(skippedDay, skippedDay)
        wheels.applyDateBounds(skippedDay, skippedDay)
        assertFalse(host.calendarView.userInteractionEnabled)
        assertEquals(previous, host.calendarView.availableDateRange)
        assertFalse(picker.enabled)
        assertNull(picker.minimumDate)
        assertNull(picker.maximumDate)
        host.applyDateBounds(skippedDay, skippedDay + MILLIS_PER_DAY)
        wheels.applyDateBounds(skippedDay, skippedDay + MILLIS_PER_DAY)
        assertTrue(host.calendarView.userInteractionEnabled)
        assertTrue(picker.enabled)
    }

    @Test fun selectedAndDisplayedMonthAreIndependent() = runNativeUiTest {
        val navigatedMonths = mutableListOf<Long>()
        val backend = CalendarDatePickerBackend(MAR_15_2026, APR_1_2026, navigatedMonths::add, {}, { true })
        val calendar = backend.view as UICalendarView
        assertEquals(4L, calendar.visibleDateComponents.month)
        assertEquals(3L, (calendar.selectionBehavior as UICalendarSelectionSingleDate).selectedDate?.month)
        navigatedMonths.clear()
        backend.setSelectedDate(MAR_16_2026)
        assertEquals(4L, calendar.visibleDateComponents.month)
        assertEquals(MAR_16_2026, (calendar.selectionBehavior as UICalendarSelectionSingleDate).selectedDate?.toUtcDayMillis())
        assertTrue(navigatedMonths.isEmpty(), "Selection synchronization is not owner month navigation")
        backend.setSelectedDate(null)
        assertNull((calendar.selectionBehavior as UICalendarSelectionSingleDate).selectedDate)
        assertEquals(4L, calendar.visibleDateComponents.month)
        assertTrue(navigatedMonths.isEmpty())
    }

    @Test fun fullYearRangeHighlightsOnlyVisibleMonthsAndReevaluatesRules() = runNativeUiTest {
        var allowed = true
        val backend = CalendarRangePickerBackend(
            DateRangeSelection(utcYearStartMillis(1900), utcYearStartMillis(2100)),
            MAR_1_2026, {}, {}, { allowed },
        )
        val calendar = backend.view as UICalendarView
        val selection = calendar.selectionBehavior as UICalendarSelectionMultiDate
        assertTrue(selection.selectedDates.size in 1..93)
        allowed = false
        backend.updateSelectableDates()
        assertTrue(selection.selectedDates.isEmpty())
        allowed = true
        backend.setDisplayedMonth(APR_1_2026)
        calendar.layoutIfNeeded()
        backend.updateSelectableDates()
        assertTrue(selection.selectedDates.size in 1..93)
    }
}
