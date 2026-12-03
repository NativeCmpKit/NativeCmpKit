@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.time.ExperimentalTime::class)

package io.github.apdelrahman1911.nativecmpkit.ui.datepicker

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toNSTimeZone
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarIdentifierBuddhist
import platform.Foundation.NSCalendarIdentifierGregorian
import platform.Foundation.NSCalendarIdentifierHebrew
import platform.Foundation.NSCalendarIdentifierJapanese
import platform.Foundation.NSDate
import platform.Foundation.NSDateComponents
import platform.Foundation.NSDateComponentUndefined
import platform.Foundation.NSDayCalendarUnit
import platform.Foundation.NSEraCalendarUnit
import platform.Foundation.NSMonthCalendarUnit
import platform.Foundation.NSYearCalendarUnit
import platform.Foundation.NSTimeZone
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.timeZoneForSecondsFromGMT
import platform.Foundation.secondsFromGMT
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Native Foundation checks for the UI-002 calendar contract.
 *
 * These are pure Foundation tests: no `UIApplication`, window, Compose host or global user
 * calendar/time-zone preference is mutated. Every calendar and zone is injected explicitly, so
 * the suite is independent of the simulator's current language, region and time zone.
 *
 * Public picker timestamps are UTC starts of Gregorian days. The production `UICalendarView` and
 * `UIDatePicker` are pinned to the Gregorian calendar, while a caller that hands in
 * calendar-tagged components is normalized through that declared calendar instead of having its
 * era/year/month/day numbers read as Gregorian.
 */
class DateCalendarIdentityTest {

    @Test
    fun gregorianCalendarPinsIdentifierAndTimeZone() {
        val zone = NSTimeZone.timeZoneForSecondsFromGMT(-12L * 3_600L)
        val calendar = gregorianCalendar(zone)
        assertEquals(NSCalendarIdentifierGregorian, calendar.calendarIdentifier)
        assertEquals(zone.secondsFromGMT, calendar.timeZone.secondsFromGMT)
    }

    @Test
    fun utcDayComponentsRoundTripAtUtcMinus12UtcAndUtcPlus14() {
        val days = listOf(
            utcDay(1969, 12, 31),
            utcDay(2000, 2, 29),
            utcDay(2026, 3, 15),
            utcDay(0, 1, 1),
            utcDay(-1, 12, 31),
        )
        for (offsetHours in listOf(-12L, 0L, 14L)) {
            val calendar = utcCalendar(offsetHours * 3_600L)
            for (day in days) {
                val components = utcDayToDateComponents(day, utcCalendar().timeZone).apply {
                    this.calendar = calendar
                    timeZone = calendar.timeZone
                }
                assertEquals(
                    NSCalendarIdentifierGregorian,
                    components.calendar?.calendarIdentifier,
                    "offset=$offsetHours day=$day",
                )
                val date = requireNotNull(calendar.dateFromComponents(components)) {
                    "offset=$offsetHours day=$day"
                }
                assertEquals(day, date.toUtcDayMillis(calendar), "offset=$offsetHours day=$day")
            }
        }
    }

    @Test
    fun dateComponentsUseTheExplicitCalendarZoneForSelectionAndBounds() {
        val day = utcDay(2026, 3, 15)
        for (offsetHours in listOf(-12L, 0L, 14L)) {
            val zone = NSTimeZone.timeZoneForSecondsFromGMT(offsetHours * 3_600L)
            val components = utcDayToDateComponents(day, zone)
            val calendar = requireNotNull(components.calendar)
            assertEquals(zone.secondsFromGMT, calendar.timeZone.secondsFromGMT)
            assertEquals(zone.secondsFromGMT, requireNotNull(components.timeZone).secondsFromGMT)
            val nativeDate = requireNotNull(calendar.dateFromComponents(components))
            assertEquals(day, nativeDate.toUtcDayMillis(calendar))
        }
    }

    @Test
    fun utcDayComponentsDeclareGregorianCalendarEraAndTimeZone() {
        val day = utcDay(2026, 3, 15)
        val components = utcDayToDateComponents(day, utcCalendar().timeZone)
        assertEquals(NSCalendarIdentifierGregorian, requireNotNull(components.calendar).calendarIdentifier)
        assertNotNull(components.timeZone)
        assertEquals(1L, components.era)
        assertEquals(2026L, components.year)
        assertEquals(3L, components.month)
        assertEquals(15L, components.day)
        assertEquals(day, components.toUtcDayMillis())
    }

    @Test
    fun eraBoundaryComponentsRoundTripWithoutLeakingProlepticYears() {
        val cases = listOf(
            Triple(utcDay(1, 1, 1), 1L, 1L),
            Triple(utcDay(0, 1, 1), 0L, 1L),
            Triple(utcDay(-1, 12, 31), 0L, 2L),
        )
        for ((day, expectedEra, expectedYear) in cases) {
            val components = utcDayToDateComponents(day, utcCalendar().timeZone)
            assertEquals(expectedEra, components.era, "day=$day")
            assertEquals(expectedYear, components.year, "day=$day")
            assertEquals(day, components.toUtcDayMillis(), "day=$day")

            val calendar = utcCalendar()
            val nativeComponents = utcDayToDateComponents(day, utcCalendar().timeZone).apply {
                this.calendar = calendar
                timeZone = calendar.timeZone
            }
            val date = requireNotNull(calendar.dateFromComponents(nativeComponents)) { "day=$day" }
            assertEquals(day, date.toUtcDayMillis(calendar), "day=$day")
        }
    }

    @Test
    fun preferredUserCalendarsDoNotShiftTheGregorianDay() {
        val identifiers = listOf(
            NSCalendarIdentifierGregorian,
            NSCalendarIdentifierBuddhist,
            NSCalendarIdentifierJapanese,
            NSCalendarIdentifierHebrew,
        )
        val days = listOf(
            utcDay(2024, 3, 25), // Hebrew leap year (Adar II), Buddhist year 2567
            utcDay(2019, 5, 1), // Japanese Reiwa era boundary
            utcDay(2026, 3, 15),
        )
        val zone = NSTimeZone.timeZoneForSecondsFromGMT(0)
        for (identifier in identifiers) {
            val calendar = NSCalendar(identifier).apply { timeZone = zone }
            for (day in days) {
                val instant = NSDate.dateWithTimeIntervalSince1970((day + 12L * 3_600_000L) / 1_000.0)
                assertEquals(day, instant.toUtcDayMillis(calendar), "calendar=$identifier day=$day")
            }
        }
    }

    @Test
    fun calendarTaggedComponentsNormalizeThroughTheirDeclaredCalendar() {
        val zone = NSTimeZone.timeZoneForSecondsFromGMT(0)
        val cases = listOf(
            NSCalendarIdentifierBuddhist to utcDay(2024, 3, 25),
            NSCalendarIdentifierJapanese to utcDay(2019, 4, 30), // Heisei 31
            NSCalendarIdentifierJapanese to utcDay(2019, 5, 1), // Reiwa 1
            NSCalendarIdentifierHebrew to utcDay(2024, 3, 25), // leap-year Adar II
            NSCalendarIdentifierHebrew to utcDay(2024, 9, 15), // 13th Hebrew month (Elul 5784)
        )
        for ((identifier, day) in cases) {
            val calendar = NSCalendar(identifier).apply { timeZone = zone }
            val instant = NSDate.dateWithTimeIntervalSince1970((day + 12L * 3_600_000L) / 1_000.0)
            val components = calendar.components(
                NSEraCalendarUnit or NSYearCalendarUnit or NSMonthCalendarUnit or NSDayCalendarUnit,
                instant,
            )
            assertEquals(day, components.toUtcDayMillis(calendar), "calendar=$identifier day=$day")

            val declared = calendar.components(
                NSEraCalendarUnit or NSYearCalendarUnit or NSMonthCalendarUnit or NSDayCalendarUnit,
                instant,
            ).apply {
                this.calendar = calendar
                timeZone = calendar.timeZone
            }
            assertEquals(day, declared.toUtcDayMillis(), "declared calendar=$identifier day=$day")
        }
    }

    @Test
    fun bareComponentsUseTheDocumentedGregorianBoundary() {
        val day = utcDay(2026, 3, 15)
        val components = utcDayToDateComponents(day, utcCalendar().timeZone)
        components.calendar = null
        assertEquals(day, components.toUtcDayMillis())
    }

    @Test
    fun offsetExtremesSelectTheCorrectGregorianDay() {
        val instant = NSDate.dateWithTimeIntervalSince1970(
            (utcDay(2026, 3, 15) + 30L * 60_000L) / 1_000.0,
        )
        val expectations = listOf(
            -12L * 3_600L to utcDay(2026, 3, 14),
            0L to utcDay(2026, 3, 15),
            14L * 3_600L to utcDay(2026, 3, 15),
        )
        for ((offsetSeconds, expected) in expectations) {
            val calendar = gregorianCalendar(NSTimeZone.timeZoneForSecondsFromGMT(offsetSeconds))
            assertEquals(expected, instant.toUtcDayMillis(calendar), "offset=$offsetSeconds")
        }
    }

    @Test
    fun localDayBoundsFollowDstTransitions() {
        val losAngeles = TimeZone.of("America/Los_Angeles")
        assertDayBounds(losAngeles, utcDay(2026, 3, 8), 23L * 3_600_000L - 1)
        assertDayBounds(losAngeles, utcDay(2026, 11, 1), 25L * 3_600_000L - 1)
        assertDayBounds(TimeZone.UTC, utcDay(2026, 3, 15), 24L * 3_600_000L - 1)
    }

    @Test
    fun nativeComponentsRoundTripAcrossBothDstChanges() {
        val calendar = gregorianCalendar(TimeZone.of("America/Los_Angeles").toNSTimeZone())
        for ((month, transitionDay) in listOf(3 to 8, 11 to 1)) {
            val day = utcDay(2026, month, transitionDay)
            val utcDays = listOf(day - MILLIS_PER_DAY, day, day + MILLIS_PER_DAY)
            for (utcDay in utcDays) {
                val components = utcDayToDateComponents(utcDay, calendar.timeZone)
                val nativeDate = assertNotNull(calendar.dateFromComponents(components))
                assertEquals(utcDay, nativeDate.toUtcDayMillis(calendar))
                assertEquals(utcDay, components.toUtcDayMillis(calendar))
            }
        }
    }

    @Test
    fun boundsStayInclusiveOnTheirGregorianDays() {
        val min = utcDay(2024, 2, 28)
        val max = utcDay(2024, 3, 1)
        val calendar = gregorianCalendar(TimeZone.UTC.toNSTimeZone())
        assertEquals(min, localStartOfDay(min, TimeZone.UTC).toUtcDayMillis(calendar))
        assertEquals(max, localEndOfDay(max, TimeZone.UTC).toUtcDayMillis(calendar))
    }

    @Test
    fun displayedMonthIsTheFirstGregorianDayOfTheMonth() {
        assertEquals(utcDay(2024, 2, 1), utcMonthStartMillis(utcDay(2024, 2, 15)))
        assertEquals(utcDay(2024, 1, 1), utcMonthStartMillis(utcDay(2024, 1, 31)))
        assertEquals(utcDay(2023, 12, 1), utcMonthStartMillis(utcDay(2023, 12, 31)))

        val components = utcDayToDateComponents(utcMonthStartMillis(utcDay(2024, 2, 15)), utcCalendar().timeZone)
        assertEquals(2024L, components.year)
        assertEquals(2L, components.month)
        assertEquals(1L, components.day)
        assertEquals(1L, components.era)
    }

    @Test
    fun rangeDaysUseGregorianLeapYearAndMonthBoundaries() {
        val days = DateRangeSelection(utcDay(2024, 2, 28), utcDay(2024, 3, 1)).days()
        assertEquals(
            listOf(utcDay(2024, 2, 28), utcDay(2024, 2, 29), utcDay(2024, 3, 1)),
            days,
        )
        val components = days.map { utcDayToDateComponents(it, utcCalendar().timeZone) }
        assertEquals(listOf(28L, 29L, 1L), components.map { it.day })
        assertEquals(listOf(2L, 2L, 3L), components.map { it.month })
        assertTrue(
            components.all {
                it.era == 1L && it.calendar?.calendarIdentifier == NSCalendarIdentifierGregorian
            },
        )
        assertEquals(days, components.map { it.toUtcDayMillis() })
    }

    @Test
    fun malformedGregorianComponentsAreRefusedWithoutThrowing() {
        assertNull(NSDateComponents().toUtcDayMillisOrNull())
        for (mutate in listOf<NSDateComponents.() -> Unit>(
            { year = NSDateComponentUndefined },
            { year = Long.MAX_VALUE - 1 },
            { year = 300_000_000 },
            { era = 0; year = 300_000_001 },
            { month = NSDateComponentUndefined },
            { day = NSDateComponentUndefined },
            { era = 2 },
            { month = 13 },
            { month = 2; day = 30 },
        )) {
            val components = utcDayToDateComponents(utcDay(2024, 1, 1), utcCalendar().timeZone)
            components.mutate()
            assertNull(components.toUtcDayMillisOrNull())
        }
    }

    @Test
    fun malformedTimeAndGregorianLeapMonthComponentsAreRefused() {
        val day = utcDay(2024, 2, 29)
        val valid = utcDayToDateComponents(day, utcCalendar().timeZone).apply {
            hour = 23
            minute = 59
            second = 59
            nanosecond = 999_999_999
        }
        assertEquals(day, valid.toUtcDayMillisOrNull())
        for (mutate in listOf<NSDateComponents.() -> Unit>(
            { hour = -1 },
            { hour = 24 },
            { minute = -1 },
            { minute = 60 },
            { second = -1 },
            { second = 60 },
            { nanosecond = -1 },
            { nanosecond = 1_000_000_000 },
            { leapMonth = true },
        )) {
            val components = utcDayToDateComponents(day, utcCalendar().timeZone)
            components.mutate()
            assertNull(components.toUtcDayMillisOrNull())
        }
    }

    @Test
    fun nonFiniteNativeDatesAreRefusedBeforeComponentExtraction() {
        for (seconds in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.MAX_VALUE, -Double.MAX_VALUE)) {
            val date = NSDate.dateWithTimeIntervalSince1970(seconds)
            assertNull(date.toUtcDayMillisOrNull(utcCalendar()))
        }
    }

    @Test
    fun omittedEraDefaultsToAdOnlyAtTheGregorianBoundary() {
        val components = utcDayToDateComponents(utcDay(2024, 1, 1), utcCalendar().timeZone)
        components.era = NSDateComponentUndefined
        assertEquals(utcDay(2024, 1, 1), components.toUtcDayMillisOrNull())
        components.calendar = NSCalendar(NSCalendarIdentifierJapanese).apply { timeZone = utcCalendar().timeZone }
        assertNull(components.toUtcDayMillisOrNull(), "An era-relative calendar needs an explicit era")
    }

    @Test
    fun malformedNonGregorianComponentsAreRefusedWithoutThrowing() {
        val calendar = NSCalendar(NSCalendarIdentifierHebrew).apply { timeZone = utcCalendar().timeZone }
        val components = calendar.components(
            NSEraCalendarUnit or NSYearCalendarUnit or NSMonthCalendarUnit or NSDayCalendarUnit,
            NSDate.dateWithTimeIntervalSince1970(utcDay(2024, 3, 25) / 1_000.0),
        ).apply { this.calendar = calendar; timeZone = calendar.timeZone }
        components.month = 99
        assertNull(components.toUtcDayMillisOrNull())
        components.month = 1
        components.day = 0
        assertNull(components.toUtcDayMillisOrNull())
    }

    @Test
    fun buddhistInRangeInvalidDayReachesFoundationValidation() {
        val calendar = NSCalendar(NSCalendarIdentifierBuddhist).apply { timeZone = utcCalendar().timeZone }
        val leapDay = utcDay(2024, 2, 29)
        val components = calendar.components(
            NSEraCalendarUnit or NSYearCalendarUnit or NSMonthCalendarUnit or NSDayCalendarUnit,
            NSDate.dateWithTimeIntervalSince1970(leapDay / 1_000.0),
        ).apply { this.calendar = calendar; timeZone = calendar.timeZone }
        assertEquals(2567L, components.year)
        assertTrue(components.isValidDateInCalendar(calendar))
        assertEquals(leapDay, components.toUtcDayMillisOrNull())
        components.day = 30 // Inside generic 1..31, but invalid in February.
        assertFalse(components.isValidDateInCalendar(calendar))
        assertNull(components.toUtcDayMillisOrNull())
    }

    @Test
    fun hebrewInRangeInvalidDayReachesFoundationValidation() {
        val calendar = NSCalendar(NSCalendarIdentifierHebrew).apply { timeZone = utcCalendar().timeZone }
        val validDay = utcDay(2024, 3, 25)
        val components = calendar.components(
            NSEraCalendarUnit or NSYearCalendarUnit or NSMonthCalendarUnit or NSDayCalendarUnit,
            NSDate.dateWithTimeIntervalSince1970(validDay / 1_000.0),
        ).apply { this.calendar = calendar; timeZone = calendar.timeZone }
        assertTrue(components.isValidDateInCalendar(calendar))
        assertEquals(validDay, components.toUtcDayMillisOrNull())
        components.day = 31 // Inside generic bounds, outside every Hebrew month.
        assertFalse(components.isValidDateInCalendar(calendar))
        assertNull(components.toUtcDayMillisOrNull())
    }

    @Test
    fun decorationWindowClampsBothAdYearBoundariesAndRefusesBcVisibleMonths() {
        val zone = utcCalendar().timeZone
        val january = gregorianDecorationDays(utcDayToDateComponents(utcDay(1, 1, 1), zone), zone)
        assertEquals(59, january.size)
        assertEquals(utcDay(1, 1, 1), january.first().toUtcDayMillis())
        assertEquals(utcDay(1, 2, 28), january.last().toUtcDayMillis())
        val december = gregorianDecorationDays(utcDayToDateComponents(utcDay(9999, 12, 1), zone), zone)
        assertEquals(61, december.size)
        assertEquals(utcDay(9999, 11, 1), december.first().toUtcDayMillis())
        assertEquals(utcDay(9999, 12, 31), december.last().toUtcDayMillis())
        assertTrue((january + december).all { it.era == 1L && it.year in 1L..9999L })
        assertTrue(gregorianDecorationDays(utcDayToDateComponents(utcDay(0, 1, 1), zone), zone).isEmpty())
    }

}

private fun utcDay(year: Int, month: Int, day: Int): Long =
    LocalDate(year, month, day).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()

private fun utcCalendar(offsetSeconds: Long = 0L): NSCalendar =
    gregorianCalendar(NSTimeZone.timeZoneForSecondsFromGMT(offsetSeconds))

private fun assertDayBounds(timeZone: TimeZone, day: Long, expectedDurationMillis: Long) {
    val date = utcDayToLocalDate(day)
    val expectedStart = date.atStartOfDayIn(timeZone).toEpochMilliseconds()
    val expectedEnd = date
        .plus(1, DateTimeUnit.DAY)
        .atStartOfDayIn(timeZone)
        .toEpochMilliseconds() - 1

    val start = localStartOfDay(day, timeZone)
    val end = localEndOfDay(day, timeZone)
    val startMillis = (start.timeIntervalSince1970 * 1_000.0).roundToLong()
    val endMillis = (end.timeIntervalSince1970 * 1_000.0).roundToLong()

    assertEquals(expectedStart, startMillis, "start of $date in $timeZone")
    assertEquals(expectedEnd, endMillis, "end of $date in $timeZone")
    assertEquals(expectedDurationMillis, endMillis - startMillis, "day length of $date in $timeZone")

    val calendar = gregorianCalendar(timeZone.toNSTimeZone())
    assertEquals(day, start.toUtcDayMillis(calendar), "start day of $date in $timeZone")
    assertEquals(day, end.toUtcDayMillis(calendar), "end day of $date in $timeZone")
}
