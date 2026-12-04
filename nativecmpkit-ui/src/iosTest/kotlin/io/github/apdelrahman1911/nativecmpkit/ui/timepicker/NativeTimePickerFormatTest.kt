@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.ui.timepicker

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import platform.Foundation.NSCalendarUnitHour
import platform.Foundation.NSCalendarUnitMinute
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.localeIdentifier
import io.github.apdelrahman1911.nativecmpkit.ui.internal.runNativeControlApplicationTest
import platform.UIKit.UIControlEventValueChanged
import platform.UIKit.UIDatePicker
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Real Foundation/UIKit controls in the owned application; no wheel/VoiceOver speech claims. */
class NativeTimePickerFormatTest {
    @Test
    fun explicitHourCyclePreservesOtherLocaleKeywords() = runNativeControlApplicationTest { root ->
        val base = "th_TH@calendar=buddhist;numbers=thai;hours=h11"
        for (use24 in listOf(false, true)) {
            val identifier = timePickerLocaleIdentifier(base, use24)
            val keywords = identifier.substringAfter('@').split(';')
            assertTrue("calendar=buddhist" in keywords)
            assertTrue("numbers=thai" in keywords)
            assertEquals(1, keywords.count { it.startsWith("hours=") })
            assertTrue("hours=${if (use24) "h23" else "h12"}" in keywords)
        }
    }

    @Test
    fun foundationPreferredTimePatternUsesTheRequestedCycleAcrossLocales() = runNativeControlApplicationTest { root ->
        for (base in LOCALES) {
            for (preferredCycle in listOf("h12", "h23")) {
                for (use24 in listOf(false, true)) {
                    val baseIdentifier = "$base@hours=$preferredCycle"
                    val locale = NSLocale(timePickerLocaleIdentifier(baseIdentifier, use24))
                    val pattern = assertNotNull(NSDateFormatter.dateFormatFromTemplate("jmm", 0uL, locale))
                    // Ignore quoted literals; only the actual hour field proves a cycle.
                    val fields = unquotedHourFields(pattern)
                    assertEquals(setOf(if (use24) 'H' else 'h'), fields, "$baseIdentifier/$use24: $pattern")
                }
            }
        }
    }

    @Test
    fun nativeValueChangedKeepsWallClockTimeAndDisposalDetachesTarget() = runNativeControlApplicationTest { root ->
        for (base in LOCALES) {
            for (use24 in listOf(false, true)) {
                for ((hour, minute) in listOf(0 to 5, 13 to 47, 23 to 59)) {
                    val picker = UIDatePicker().also(root::addSubview)
                    var hours = emptyList<Int>()
                    var minutes = emptyList<Int>()
                    val manager = TimePickerManager(
                        datePicker = picker,
                        initialMinute = minute,
                        initialHour = hour,
                        is24Hour = use24,
                        onHourChanged = { hours = hours + it },
                        onMinuteChanged = { minutes = minutes + it },
                        baseLocale = NSLocale(base),
                    )
                    try {
                        assertEquals(timePickerLocaleIdentifier(base, use24), picker.locale?.localeIdentifier)
                        picker.sendActionsForControlEvents(UIControlEventValueChanged)
                        assertEquals(listOf(hour), hours, "$base/$use24")
                        assertEquals(listOf(minute), minutes, "$base/$use24")
                        manager.dispose()
                        picker.sendActionsForControlEvents(UIControlEventValueChanged)
                        assertEquals(listOf(hour), hours)
                        assertEquals(listOf(minute), minutes)
                    } finally {
                        picker.removeFromSuperview()
                        manager.dispose()
                    }
                }
            }
        }
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun actualSaverRoundTripReappliesTheRequestedNativeFormat() = runNativeControlApplicationTest { root ->
        val saver = AdaptiveTimePickerState.Saver() as Saver<AdaptiveTimePickerState, Any>
        val scope = object : SaverScope {
            override fun canBeSaved(value: Any): Boolean = true
        }
        for (use24 in listOf(false, true)) {
            val original = AdaptiveTimePickerState(23, 59, use24)
            val saved = assertNotNull(with(saver) { with(scope) { save(original) } })
            val restored = assertNotNull(saver.restore(saved))
            assertEquals(23, restored.hour)
            assertEquals(59, restored.minute)
            assertEquals(use24, restored.is24hour)
            val picker = UIDatePicker().also(root::addSubview)
            val manager = TimePickerManager(
                datePicker = picker,
                initialMinute = restored.minute,
                initialHour = restored.hour,
                is24Hour = restored.is24hour,
                onHourChanged = {},
                onMinuteChanged = {},
                baseLocale = NSLocale("fr_FR"),
            )
            try {
                assertEquals(timePickerLocaleIdentifier("fr_FR", use24), picker.locale?.localeIdentifier)
                val fields = assertNotNull(picker.calendar).components(
                    NSCalendarUnitHour or NSCalendarUnitMinute, picker.date,
                )
                assertEquals(23L, fields.hour)
                assertEquals(59L, fields.minute)
            } finally {
                picker.removeFromSuperview()
                manager.dispose()
            }
        }
    }

    @Test
    fun restoredStateRejectsInvalidHourAndMinuteRanges() {
        for (hour in listOf(-1, 24)) {
            assertFailsWith<IllegalArgumentException> { AdaptiveTimePickerState(hour, 30, false) }
        }
        for (minute in listOf(-1, 60)) {
            assertFailsWith<IllegalArgumentException> { AdaptiveTimePickerState(12, minute, true) }
        }
    }
}

private fun unquotedHourFields(pattern: String): Set<Char> {
    var quoted = false
    val fields = mutableSetOf<Char>()
    var index = 0
    while (index < pattern.length) {
        val char = pattern[index]
        if (char == '\'') {
            if (index + 1 < pattern.length && pattern[index + 1] == '\'') index++
            else quoted = !quoted
        } else if (!quoted && char in "hHKk") {
            fields += char
        }
        index++
    }
    return fields
}

private val LOCALES = listOf("en_US", "en_GB", "fr_FR", "ar_EG", "th_TH", "ja_JP")
