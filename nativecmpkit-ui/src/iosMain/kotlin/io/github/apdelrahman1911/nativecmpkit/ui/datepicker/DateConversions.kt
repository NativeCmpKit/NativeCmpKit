// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
@file:OptIn(ExperimentalTime::class, ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.ui.datepicker

import io.github.apdelrahman1911.nativecmpkit.ui.utils.datetime.KotlinxDatetimeCalendarModel
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.number
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarIdentifierGregorian
import platform.Foundation.NSDate
import platform.Foundation.NSDateComponents
import platform.Foundation.NSDateComponentUndefined
import platform.Foundation.NSDayCalendarUnit
import platform.Foundation.NSEraCalendarUnit
import platform.Foundation.NSMonthCalendarUnit
import platform.Foundation.NSYearCalendarUnit
import platform.Foundation.NSTimeZone
import platform.Foundation.localTimeZone
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeIntervalSince1970
import kotlin.time.ExperimentalTime

private val calendarModel = KotlinxDatetimeCalendarModel()

private const val MILLIS_PER_SECOND = 1000.0

private val utcDayComponentUnits =
    NSEraCalendarUnit or NSYearCalendarUnit or NSMonthCalendarUnit or NSDayCalendarUnit

/**
 * The Gregorian calendar that owns every public date timestamp.
 *
 * The picker APIs store UTC start-of-day values of Gregorian dates. UIKit still uses the device
 * locale for its text and the supplied time zone for the local day, but its calendar identity
 * is pinned to Gregorian so a Buddhist, Japanese, Hebrew or other preferred user calendar can
 * never change the number held by the picker state.
 */
internal fun gregorianCalendar(timeZone: NSTimeZone = NSTimeZone.localTimeZone): NSCalendar =
    NSCalendar(calendarIdentifier = NSCalendarIdentifierGregorian).apply { this.timeZone = timeZone }

/** The UTC start of the Gregorian month that contains [utcTimeMillis]. */
internal fun utcMonthStartMillis(utcTimeMillis: Long): Long {
    val date = utcDayToLocalDate(utcTimeMillis)
    return LocalDate(date.year, date.month, 1).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
}

/** The calendar day of a UTC day timestamp, as a plain date. */
internal fun utcDayToLocalDate(utcTimeMillis: Long): LocalDate {
    val canonicalDate = calendarModel.getCanonicalDate(utcTimeMillis)
    return LocalDate(
        year = canonicalDate.year,
        month = canonicalDate.month,
        day = canonicalDate.dayOfMonth,
    )
}

/** Start of the same calendar day in [timeZone], defaulting to the device time zone. */
internal fun localStartOfDay(
    utcTimeMillis: Long,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): NSDate {
    val startMillis = utcDayToLocalDate(utcTimeMillis).atStartOfDayIn(timeZone).toEpochMilliseconds()
    return NSDate.dateWithTimeIntervalSince1970(startMillis / MILLIS_PER_SECOND)
}

internal class LocalDateBounds(val start: NSDate?, val end: NSDate?)

internal fun DateBounds.localBounds(timeZone: TimeZone): LocalDateBounds? {
    if (isEmpty) return null
    val start = minDateMillis?.let { localStartOfDay(it, timeZone) }
    val end = maxDateMillis?.let { localEndOfDay(it, timeZone) }
    // A dateline change can skip every instant in an otherwise nonempty Gregorian range.
    if (start != null && end != null && end.timeIntervalSince1970 < start.timeIntervalSince1970) return null
    return LocalDateBounds(start, end)
}

/** Last millisecond of the same calendar day in [timeZone], defaulting to the device time zone. */
internal fun localEndOfDay(
    utcTimeMillis: Long,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): NSDate {
    val nextDayStartMillis = utcDayToLocalDate(utcTimeMillis)
        .plus(1, DateTimeUnit.DAY)
        .atStartOfDayIn(timeZone)
        .toEpochMilliseconds()
    return NSDate.dateWithTimeIntervalSince1970((nextDayStartMillis - 1) / MILLIS_PER_SECOND)
}

/**
 * The UTC start of the Gregorian day this date falls on in [calendar]'s time zone.
 *
 * Only the calendar's time zone is used: the Gregorian date of the instant is derived even when
 * the caller passes the user's preferred (Buddhist, Japanese, Hebrew, ...) calendar, so those
 * calendar numbers are never interpreted as Gregorian ones.
 */
internal fun NSDate.toUtcDayMillis(calendar: NSCalendar = gregorianCalendar()): Long =
    requireNotNull(toUtcDayMillisOrNull(calendar)) { "Date is outside the Gregorian day contract" }

internal fun NSDate.toUtcDayMillisOrNull(calendar: NSCalendar = gregorianCalendar()): Long? {
    if (!timeIntervalSince1970.isFinite()) return null
    if (timeIntervalSince1970 !in Long.MIN_VALUE / MILLIS_PER_SECOND..Long.MAX_VALUE / MILLIS_PER_SECOND) return null
    val gregorian = gregorianCalendar(calendar.timeZone)
    return gregorian.components(utcDayComponentUnits, this).toUtcDayMillisOrNull(gregorian)
}

/**
 * The UTC start of the Gregorian day described by these components and their declared calendar.
 */
internal fun NSDateComponents.toUtcDayMillis(): Long = toUtcDayMillis(calendar)

/**
 * The UTC start of the Gregorian day described by these components.
 *
 * A declared non-Gregorian calendar is honored: the components are resolved to an absolute date
 * through that calendar (including its era), then read back as a Gregorian day. Otherwise
 * [calendar] (or the Gregorian boundary enforced on `UICalendarView`/`UIDatePicker`) is used;
 * tagged non-Gregorian numbers are never treated as Gregorian. Untagged components use
 * the Gregorian boundary by contract.
 */
internal fun NSDateComponents.toUtcDayMillis(calendar: NSCalendar?): Long =
    requireNotNull(toUtcDayMillisOrNull(calendar)) { "Invalid or incomplete calendar day components" }

/**
 * Refuses incomplete or inconsistent native dates without throwing through a UIKit delegate.
 * Untagged/Gregorian components with an omitted era use AD. A non-Gregorian calendar requires
 * an explicit era, and Foundation validates its leap-month/era identity before resolution.
 * Time fields affect non-Gregorian resolution; the result is still its local Gregorian day.
 */
internal fun NSDateComponents.toUtcDayMillisOrNull(calendar: NSCalendar? = this.calendar): Long? {
    val sourceCalendar = this.calendar ?: calendar
    val gregorian = sourceCalendar == null || sourceCalendar.calendarIdentifier == NSCalendarIdentifierGregorian
    if (year == NSDateComponentUndefined || month == NSDateComponentUndefined || day == NSDateComponentUndefined) return null
    if (year !in 1L..Int.MAX_VALUE.toLong() || month !in 1L..13L || day !in 1L..31L) return null
    if (hour != NSDateComponentUndefined && hour !in 0L..23L) return null
    if (minute != NSDateComponentUndefined && minute !in 0L..59L) return null
    if (second != NSDateComponentUndefined && second !in 0L..59L) return null
    if (nanosecond != NSDateComponentUndefined && nanosecond !in 0L..999_999_999L) return null
    val dateEra = if (era == NSDateComponentUndefined && gregorian) 1L else era
    if (dateEra == NSDateComponentUndefined || dateEra < 0L) return null
    if (!gregorian) {
        val declared = checkNotNull(sourceCalendar)
        if (!isValidDateInCalendar(declared)) return null
        val resolved = declared.dateFromComponents(this) ?: return null
        return resolved.toUtcDayMillisOrNull(gregorianCalendar(timeZone ?: declared.timeZone))
    }
    if (leapMonth || dateEra !in 0L..1L || month > 12L) return null
    return try {
        LocalDate(
            year = if (dateEra == 0L) 1 - year.toInt() else year.toInt(),
            month = month.toInt(),
            day = day.toInt(),
        ).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds().takeIf { it % MILLIS_PER_DAY == 0L }
    } catch (_: IllegalArgumentException) {
        null
    }
}

/** UICalendarView decorations support AD years 1..9999; neighboring days are clamped too. */
internal fun gregorianDecorationDays(visible: NSDateComponents, timeZone: NSTimeZone): List<NSDateComponents> {
    if (visible.calendar?.calendarIdentifier?.let { it != NSCalendarIdentifierGregorian } == true) return emptyList()
    if (visible.era != NSDateComponentUndefined && visible.era != 1L) return emptyList()
    if (visible.year !in 1L..9999L || visible.month !in 1L..12L) return emptyList()
    val first = LocalDate(visible.year.toInt(), visible.month.toInt(), 1)
    val start = maxOf(first.minus(1, DateTimeUnit.MONTH), LocalDate(1, 1, 1))
    val end = minOf(first.plus(2, DateTimeUnit.MONTH), LocalDate(10000, 1, 1))
    return generateSequence(start) { it.plus(1, DateTimeUnit.DAY) }
        .takeWhile { it < end }
        .map { utcDayToDateComponents(it.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds(), timeZone) }
        .toList()
}

/** Year, month, day and era components for a UTC day timestamp, in the Gregorian calendar. */
internal fun utcDayToDateComponents(
    utcTimeMillis: Long,
    timeZone: NSTimeZone = NSTimeZone.localTimeZone,
): NSDateComponents {
    val date = utcDayToLocalDate(utcTimeMillis)
    return NSDateComponents().apply {
        calendar = gregorianCalendar(timeZone)
        this.timeZone = timeZone
        era = if (date.year <= 0) 0 else 1
        year = if (date.year <= 0) 1L - date.year else date.year.toLong()
        month = date.month.number.toLong()
        day = date.day.toLong()
    }
}
