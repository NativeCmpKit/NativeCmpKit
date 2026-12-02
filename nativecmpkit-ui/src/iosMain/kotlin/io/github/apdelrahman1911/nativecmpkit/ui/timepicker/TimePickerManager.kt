// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
package io.github.apdelrahman1911.nativecmpkit.ui.timepicker

import androidx.compose.runtime.mutableStateOf
import io.github.apdelrahman1911.nativecmpkit.core.InternalNativeCmpKitApi
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.useContents
import platform.Foundation.*
import platform.UIKit.*
import platform.darwin.NSObject
import platform.objc.sel_registerName

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class TimePickerManager internal constructor(
    private val datePicker: UIDatePicker,
    initialMinute: Int,
    initialHour: Int,
    is24Hour: Boolean,
    private val onHourChanged: (hour: Int) -> Unit,
    private val onMinuteChanged: (minute: Int) -> Unit,
    baseLocale: NSLocale = NSLocale.currentLocale,
) {
    // A time-only value uses a fixed UTC date so DST and calendar-era changes
    // cannot change the selected wall-clock hour or minute.
    private val timeZone = NSTimeZone.timeZoneForSecondsFromGMT(0)
    private val calendar = NSCalendar(NSCalendarIdentifierGregorian).apply {
        timeZone = this@TimePickerManager.timeZone
    }
    private var disposed = false
    private val changeSelector = sel_registerName("onTimeChanged:")
    private val datePickerDelegate = object : NSObject() {
        @ObjCAction
        fun onTimeChanged(sender: UIDatePicker) {
            requireMain()
            if (disposed) return
            val components = calendar.components(
                NSCalendarUnitHour or NSCalendarUnitMinute,
                sender.date
            )

            onHourChanged(components.hour.toInt())
            onMinuteChanged(components.minute.toInt())
        }
    }

    val datePickerWidth = mutableStateOf(0f)
    val datePickerHeight = mutableStateOf(0f)

    init {
        requireMain()
        require(initialHour in 0..23) { "initialHour should be in [0..23] range" }
        require(initialMinute in 0..59) { "initialMinute should be in [0..59] range" }

        datePicker.apply {
            this.locale = NSLocale(
                localeIdentifier = timePickerLocaleIdentifier(baseLocale.localeIdentifier, is24Hour)
            )
            datePickerMode = UIDatePickerMode.UIDatePickerModeTime
            preferredDatePickerStyle = UIDatePickerStyle.UIDatePickerStyleWheels
            this.calendar = this@TimePickerManager.calendar
            this.timeZone = this@TimePickerManager.timeZone
            setDate(dateAt(initialHour, initialMinute), animated = false)

            // Add target using NSObject delegate
            addTarget(
                target = datePickerDelegate,
                action = changeSelector,
                forControlEvents = UIControlEventValueChanged
            )
        }

        datePicker.sizeToFit()
        datePicker.frame.useContents {
            datePickerWidth.value = this.size.width.toFloat()
            datePickerHeight.value = this.size.height.toFloat()
        }
    }

    internal fun setTime(hour: Int, minute: Int) {
        requireMain()
        if (disposed) return
        val components = calendar.components(NSCalendarUnitHour or NSCalendarUnitMinute, datePicker.date)
        if (components.hour == hour.toLong() && components.minute == minute.toLong()) return
        datePicker.setDate(dateAt(hour, minute), animated = false)
    }

    private fun dateAt(hour: Int, minute: Int): NSDate =
        checkNotNull(calendar.dateFromComponents(NSDateComponents().apply {
            era = 1
            year = 2001
            month = 1
            day = 1
            this.hour = hour.toLong()
            this.minute = minute.toLong()
        }))

    internal fun dispose() {
        requireMain()
        if (disposed) return
        disposed = true
        datePicker.removeTarget(datePickerDelegate, changeSelector, UIControlEventValueChanged)
    }

    private fun requireMain() = check(NSThread.isMainThread) { "UIKit time picker operations must run on Main" }
}

/** Preserve language/region and other locale keywords while selecting h12 or h23. */
@OptIn(ExperimentalForeignApi::class)
internal fun timePickerLocaleIdentifier(baseIdentifier: String, is24Hour: Boolean): String {
    val canonical = NSLocale.canonicalLocaleIdentifierFromString(baseIdentifier)
    val parts = canonical.split('@', limit = 2)
    val keywords = parts.getOrNull(1).orEmpty().split(';').filter { keyword ->
        keyword.isNotEmpty() && keyword.substringBefore('=').lowercase() !in setOf("hours", "hc")
    }
    val cycle = if (is24Hour) "h23" else "h12"
    return parts[0] + "@" + (keywords + "hours=$cycle").joinToString(";")
}
