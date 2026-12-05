@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.ui.datepicker

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toNSTimeZone
import platform.Foundation.NSCalendarIdentifierGregorian
import platform.Foundation.NSDateComponentUndefined
import platform.Foundation.NSLocale
import platform.Foundation.NSDateComponents
import platform.Foundation.NSThread
import platform.Foundation.secondsFromGMT
import platform.UIKit.UICalendarSelectionMultiDate
import platform.UIKit.UICalendarView
import platform.UIKit.UICalendarSelectionSingleDate
import platform.UIKit.UIDatePicker
import platform.UIKit.UIDatePickerStyle
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_sync
import kotlin.time.TimeSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Controlled UIKit inputs and a queued dispatcher; no presentation or scrolling acceptance. */
class NativeRangeHighlightTest {
    @Test
    fun endpointAndRuleMutationTimeAndAllocationWorkStayBoundedAcrossRangeLengths() = onMain {
        val day = utcDay(20526) // 2026-03-14, inside the controlled 89-day visible window.
        val cases = listOf(
            "one-day" to DateRangeSelection(day, day),
            "one-year" to DateRangeSelection(utcDay(20454), utcDay(20818)),
            "1900-2100" to DateRangeSelection(utcYearStartMillis(1900), utcYearStartMillis(2101) - 86_400_000L),
        )
        val measurements = mutableMapOf<String, Triple<Long, Int, Int>>()
        for ((label, selection) in cases) {
            val trace = RangeHighlightWorkTrace()
            Fixture(DateRangeSelection(null, null), TimeZone.UTC, workTrace = trace).use { fixture ->
                fixture.showMarch()
                // Warm native layout before measuring endpoint/rule mutations. The work budget
                // is deterministic; the generous elapsed bound detects stalls, not frame rate.
                val started = TimeSource.Monotonic.markNow()
                val visitsBefore = trace.dayVisits
                val allocationsBefore = trace.dateComponentAllocations
                repeat(12) { iteration ->
                    val beforeVisits = trace.dayVisits
                    val beforeAllocations = trace.dateComponentAllocations
                    fixture.backend.setSelectedRange(DateRangeSelection(null, null))
                    fixture.backend.setSelectedRange(selection)
                    fixture.rejectedDay = day.takeIf { iteration % 2 == 0 }
                    fixture.backend.updateSelectableDates()
                    fixture.drain()
                    val selected = fixture.selectedDays()
                    assertEquals(if (label == "one-day") {
                        if (iteration % 2 == 0) emptyList() else listOf(day)
                    } else {
                        (20485L..20573L).map(::utcDay).filter { it != fixture.rejectedDay }
                    }, selected, "$label/$iteration")
                    // Two endpoint renders, a rule render and a decoration refresh; allow
                    // one coalesced UIKit month callback, never thousands of selected days.
                    assertTrue(trace.dayVisits - beforeVisits in 1..(5 * 89), "$label/$iteration visits")
                    assertTrue(trace.dateComponentAllocations - beforeAllocations in 1..(8 * 89),
                        "$label/$iteration NSDateComponents allocations")
                }
                val elapsedNs = started.elapsedNow().inWholeNanoseconds
                assertTrue(elapsedNs in 1 until 5_000_000_000L, "$label elapsedNs=$elapsedNs")
                measurements[label] = Triple(elapsedNs, trace.dayVisits - visitsBefore,
                    trace.dateComponentAllocations - allocationsBefore)
                assertEquals(0, fixture.ownerCalls)
                println("NATIVECMPKIT_RANGE_WORK range=$label mutations=12 elapsedNs=$elapsedNs " +
                    "dayVisits=${trace.dayVisits - visitsBefore} " +
                    "dateComponentAllocations=${trace.dateComponentAllocations - allocationsBefore} " +
                    "maxVisitsPerMutation=445 maxComponentsPerMutation=712 scope=library-highlight-and-decoration")
            }
        }
        // A year and two centuries both cover the entire visible window. Their
        // work/allocations must match, rather than merely fit a large global cap.
        val year = measurements.getValue("one-year")
        val centuries = measurements.getValue("1900-2100")
        assertEquals(year.second, centuries.second, "Visits scaled with the selected span")
        assertEquals(year.third, centuries.third, "Component allocations scaled with the selected span")
        val oneDay = measurements.getValue("one-day")
        for ((label, result) in measurements) {
            assertTrue(result.second <= 12 * 5 * 89, "$label total day visits")
            assertTrue(result.third <= 12 * 8 * 89, "$label total component allocations")
            // Native scheduling/GC noise gets a fixed 250ms allowance; multiplying
            // the range by ~200 may not multiply elapsed work by that factor.
            assertTrue(result.first <= maxOf(oneDay.first, year.first) * 4 + 250_000_000L,
                "$label elapsed work scaled with range length: $result")
        }
    }

    @Test
    fun fullRangeUsesOnlyTheCurrentMonthAndItsNeighbours() = onMain {
        Fixture().use { fixture ->
            fixture.showMarch()
            val days = fixture.selectedDays()
            // February, March and April 2026: 28 + 31 + 30 days.
            assertEquals(89, days.size)
            assertEquals(utcDay(20485), days.first()) // 2026-02-01
            assertEquals(utcDay(20573), days.last()) // 2026-04-30
            assertEquals(0, fixture.ownerCalls)
        }
    }

    @Test
    fun changingEndpointsKeepsRuleWorkBoundedByTheVisibleWindow() = onMain {
        val visibleStart = utcDay(20485) // 2026-02-01
        val visibleEnd = utcDay(20573) // 2026-04-30
        val march14 = utcDay(20526)
        Fixture(selection = DateRangeSelection(null, null), timeZone = TimeZone.UTC).use { fixture ->
            fixture.showMarch()
            val cases = listOf(
                DateRangeSelection(march14, march14) to listOf(march14),
                DateRangeSelection(utcDay(20454), utcDay(20818)) to (20485L..20573L).map(::utcDay),
                DateRangeSelection(utcDay(-25567), utcDay(47846)) to (20485L..20573L).map(::utcDay),
            )
            for ((selection, expected) in cases) {
                val callsBefore = fixture.totalRuleCalls
                fixture.backend.setSelectedRange(selection)
                assertEquals(expected, fixture.selectedDays())
                // UIKit can query the delegate too. Allow repeat evaluations of the 89
                // visible-window dates while rejecting work proportional to the selected span.
                assertTrue(fixture.totalRuleCalls - callsBefore in 1..(3 * 89), "selection=$selection")
            }
            assertEquals(visibleStart, fixture.selectedDays().first())
            assertEquals(visibleEnd, fixture.selectedDays().last())
            assertEquals(0, fixture.ownerCalls)
        }
    }

    @Test
    fun replacingRulesAndBoundsRebuildsHighlightsWithUnchangedEndpoints() = onMain {
        Fixture().use { fixture ->
            fixture.showMarch()
            val disabled = utcDay(20526) // 2026-03-14
            fixture.rejectedDay = disabled
            fixture.backend.updateSelectableDates()
            fixture.drain()
            assertTrue(disabled !in fixture.selectedDays())
            fixture.rejectedDay = null
            fixture.backend.updateSelectableDates()
            fixture.drain()
            assertTrue(disabled in fixture.selectedDays())
            fixture.backend.applyDateBounds(utcDay(20525), utcDay(20528))
            fixture.drain()
            assertEquals((20525L..20528L).map(::utcDay), fixture.selectedDays())
            assertEquals(0, fixture.ownerCalls)
        }
    }

    @Test
    fun nativeDeselectionRestoresTheOnlyDayAndNotifiesTheOwnerOnce() = onMain {
        val day = utcDay(20526)
        Fixture(DateRangeSelection(day, day)).use { fixture ->
            fixture.showMarch()
            fixture.multiSelection.setSelectedDates(emptyList<NSDateComponents>(), animated = false)
            fixture.multiSelection.delegate!!.multiDateSelection(
                fixture.multiSelection,
                didDeselectDate = utcDayToDateComponents(day),
            )
            assertTrue(fixture.selectedDays().isEmpty())
            assertEquals(1, fixture.queued.size)
            fixture.drain()
            assertEquals(listOf(day), fixture.selectedDays())
            // A tap on a completed range starts a new range, even when UIKit reports deselection.
            assertEquals(listOf(DateRangeSelection(day, null)), fixture.ownerSelections)
        }
    }

    @Test
    fun disposalInvalidatesAQueuedRefreshAndClearsTheNativeDelegates() = onMain {
        Fixture().use { fixture ->
            fixture.showMarch()
            fixture.reportApril()
            fixture.reportMarch()
            fixture.backend.updateSelectableDates()
            assertEquals(1, fixture.queued.size)
            val before = fixture.totalRuleCalls
            fixture.backend.dispose()
            fixture.drain()
            assertEquals(before, fixture.totalRuleCalls)
            assertEquals(null, fixture.calendar.delegate)
            assertEquals(null, fixture.calendar.selectionBehavior)
            fixture.backend.dispose() // Compose and UIKitView may both release the owner.
            assertEquals(0, fixture.ownerCalls)
        }
    }

    @Test
    fun queuedRefreshUsesTheLatestEndpointsRulesAndBounds() = onMain {
        Fixture().use { fixture ->
            fixture.showMarch()
            fixture.reportApril()
            fixture.reportMarch()
            fixture.backend.updateSelectableDates()
            fixture.backend.setSelectedRange(DateRangeSelection(utcDay(20523), utcDay(20532)))
            fixture.rejectedDay = utcDay(20526)
            fixture.backend.updateSelectableDates()
            fixture.backend.applyDateBounds(utcDay(20525), utcDay(20528))
            assertEquals(1, fixture.queued.size)
            fixture.drain()
            assertEquals(listOf(20525L, 20527L, 20528L).map(::utcDay), fixture.selectedDays())
            assertTrue(fixture.ownerSelections.isEmpty())
        }
    }

    @Test
    fun nativeSelectionDeliversTheCompleteEndpointsToTheOwner() = onMain {
        val start = utcDay(20526)
        val end = utcDay(20529)
        Fixture(DateRangeSelection(start, null)).use { fixture ->
            fixture.showMarch()
            fixture.multiSelection.delegate!!.multiDateSelection(
                fixture.multiSelection,
                didSelectDate = utcDayToDateComponents(end),
            )
            fixture.drain()
            assertEquals(listOf(DateRangeSelection(start, end)), fixture.ownerSelections)
            assertEquals((20526L..20529L).map(::utcDay), fixture.selectedDays())
        }
    }

    @Test
    fun malformedNativeCallbacksDoNotChangeTheRange() = onMain {
        val day = utcDay(20526)
        Fixture(DateRangeSelection(day, null)).use { fixture ->
            fixture.showMarch()
            val selected = fixture.selectedDays()
            val ruleCalls = fixture.totalRuleCalls
            val delegate = assertNotNull(fixture.multiSelection.delegate)
            for (mutate in listOf<NSDateComponents.() -> Unit>(
                { year = NSDateComponentUndefined },
                { era = 2 },
                { month = 2; this.day = 30 },
                { hour = 24 },
                { leapMonth = true },
            )) {
                val components = utcDayToDateComponents(day, assertNotNull(fixture.calendar.timeZone))
                components.mutate()
                assertFalse(delegate.multiDateSelection(fixture.multiSelection, canSelectDate = components))
                assertFalse(delegate.multiDateSelection(fixture.multiSelection, canDeselectDate = components))
                delegate.multiDateSelection(fixture.multiSelection, didSelectDate = components)
                delegate.multiDateSelection(fixture.multiSelection, didDeselectDate = components)
            }
            assertTrue(fixture.queued.isEmpty())
            assertTrue(fixture.ownerSelections.isEmpty())
            assertEquals(ruleCalls, fixture.totalRuleCalls)
            assertEquals(selected, fixture.selectedDays())
        }
    }

    @Test
    fun injectedLocalesAndZonesKeepGregorianBoundedRangeIdentity() = onMain {
        for (localeIdentifier in listOf("en_US_POSIX", "th_TH", "ja_JP", "he_IL")) {
            for (zone in listOf(TimeZone.of("Etc/GMT+12"), TimeZone.UTC, TimeZone.of("Etc/GMT-14"))) {
                Fixture(timeZone = zone, pickerLocale = NSLocale(localeIdentifier)).use { fixture ->
                    assertEquals(NSCalendarIdentifierGregorian, fixture.calendar.calendar.calendarIdentifier)
                    assertEquals(zone.toNSTimeZone().secondsFromGMT, assertNotNull(fixture.calendar.timeZone).secondsFromGMT)
                    assertEquals(assertNotNull(fixture.calendar.timeZone).secondsFromGMT, fixture.calendar.calendar.timeZone.secondsFromGMT)
                    fixture.showMarch()
                    assertEquals(89, fixture.selectedDays().size)
                    assertEquals(utcDay(20485), fixture.selectedDays().first())
                    assertEquals(utcDay(20573), fixture.selectedDays().last())
                    assertEquals(0, fixture.ownerCalls)
                }
            }
        }
    }

    @Test
    fun singleAndWheelsUseCapturedGregorianSelectionAndBounds() = onMain {
        val day = utcDay(20526)
        val min = utcDay(20525)
        val max = utcDay(20528)
        for (localeIdentifier in listOf("en_US_POSIX", "th_TH", "ja_JP", "he_IL")) {
            for (zone in listOf(TimeZone.of("Etc/GMT+12"), TimeZone.UTC, TimeZone.of("Etc/GMT-14"))) {
                val locale = NSLocale(localeIdentifier)
                val ownerSelections = mutableListOf<Long?>()
                val single = CalendarDatePickerBackend(
                    initialSelectedDateMillis = day,
                    initialDisplayedMonthMillis = utcMonthStartMillis(day),
                    onDisplayedMonthChanged = {},
                    onSelectionChanged = { ownerSelections.add(it) },
                    isDaySelectable = { true },
                    timeZone = zone,
                    pickerLocale = locale,
                )
                val calendar = single.view as UICalendarView
                try {
                    assertEquals(NSCalendarIdentifierGregorian, calendar.calendar.calendarIdentifier)
                    assertEquals(zone.toNSTimeZone().secondsFromGMT, assertNotNull(calendar.timeZone).secondsFromGMT)
                    val selection = calendar.selectionBehavior as UICalendarSelectionSingleDate
                    assertEquals(day, assertNotNull(selection.selectedDate).toUtcDayMillis(calendar.calendar))
                    single.applyDateBounds(min, max)
                    assertEquals(min, calendar.availableDateRange.startDate.toUtcDayMillis(calendar.calendar))
                    assertEquals(max, calendar.availableDateRange.endDate.toUtcDayMillis(calendar.calendar))
                    val wheels = UIDatePickerBackend(
                        initialSelectedDateMillis = day,
                        style = UIDatePickerStyle.UIDatePickerStyleWheels,
                        onSelectionChanged = { ownerSelections.add(it) },
                        resolveSelection = { it },
                        timeZone = zone,
                        pickerLocale = locale,
                    )
                    val picker = wheels.view as UIDatePicker
                    val pickerCalendar = assertNotNull(picker.calendar)
                    assertEquals(NSCalendarIdentifierGregorian, pickerCalendar.calendarIdentifier)
                    assertEquals(zone.toNSTimeZone().secondsFromGMT, assertNotNull(picker.timeZone).secondsFromGMT)
                    assertEquals(day, picker.date.toUtcDayMillis(pickerCalendar))
                    wheels.applyDateBounds(min, max)
                    assertEquals(min, assertNotNull(picker.minimumDate).toUtcDayMillis(pickerCalendar))
                    assertEquals(max, assertNotNull(picker.maximumDate).toUtcDayMillis(pickerCalendar))
                    assertTrue(ownerSelections.isEmpty())
                } finally {
                    calendar.selectionBehavior = null
                    calendar.delegate = null
                }
            }
        }
    }

    private class Fixture(
        selection: DateRangeSelection = DateRangeSelection(utcDay(0), utcDay(84005)),
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        pickerLocale: NSLocale = getCalendarLocalDefault(),
        workTrace: RangeHighlightWorkTrace? = null,
    ) : AutoCloseable {
        val queued = mutableListOf<() -> Unit>()
        var rejectedDay: Long? = null
        var totalRuleCalls = 0
        val ownerSelections = mutableListOf<DateRangeSelection>()
        val ownerCalls: Int get() = ownerSelections.size
        val backend = CalendarRangePickerBackend(
            initialSelection = selection,
            initialDisplayedMonthMillis = utcDay(20513),
            onDisplayedMonthChanged = {},
            onSelectionChanged = { ownerSelections.add(it) },
            isDaySelectable = {
                totalRuleCalls++
                it != rejectedDay
            },
            enqueueRefresh = { queued.add(it) },
            timeZone = timeZone,
            pickerLocale = pickerLocale,
            workTrace = workTrace,
        )
        val calendar = backend.view as UICalendarView
        val multiSelection = calendar.selectionBehavior as UICalendarSelectionMultiDate

        fun showMarch() {
            reportMarch()
            drain()
        }

        fun reportMarch() = reportMonth(utcDay(20513))

        fun reportApril() = reportMonth(utcDay(20544))

        private fun reportMonth(month: Long) {
            val previous = calendar.visibleDateComponents
            calendar.setVisibleDateComponents(utcDayToDateComponents(month, assertNotNull(calendar.timeZone)), animated = false)
            // Deliver the public callback explicitly to exercise the queued delegate path.
            calendar.delegate!!.calendarView(calendar, didChangeVisibleDateComponentsFrom = previous)
        }

        fun selectedDays(): List<Long> = multiSelection.selectedDates
            .map { (it as NSDateComponents).toUtcDayMillis() }
            .sorted()

        fun drain() {
            var iterations = 0
            while (queued.isNotEmpty()) {
                check(++iterations <= 10) { "Native refresh did not settle" }
                queued.removeAt(0).invoke()
            }
        }

        override fun close() {
            backend.dispose()
            drain()
        }
    }

    private fun onMain(block: () -> Unit) {
        if (NSThread.isMainThread) {
            block()
        } else {
            var result: Result<Unit>? = null
            dispatch_sync(dispatch_get_main_queue()) { result = runCatching(block) }
            checkNotNull(result).getOrThrow()
        }
    }
}
