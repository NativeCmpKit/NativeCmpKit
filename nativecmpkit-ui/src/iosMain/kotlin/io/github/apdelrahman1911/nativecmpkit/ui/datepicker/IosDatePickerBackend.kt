// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
package io.github.apdelrahman1911.nativecmpkit.ui.datepicker

import androidx.compose.ui.unit.LayoutDirection
import io.github.apdelrahman1911.nativecmpkit.ui.utils.applyLayoutDirection
import io.github.apdelrahman1911.nativecmpkit.ui.utils.applyTheme
import platform.UIKit.UIColor
import platform.UIKit.UIView

/**
 * A native view that lets the user pick a day, driven by [DatePickerManager].
 */
internal interface IosDatePickerBackend {
    /** The view to embed in the Compose hierarchy. */
    val view: UIView

    /** Shows [utcTimeMillis] as the selection without notifying the selection callback. */
    fun setSelectedDate(utcTimeMillis: Long?)

    /** Changes the visible month without changing the selected day, when UIKit supports it. */
    fun setDisplayedMonth(utcTimeMillis: Long) {}

    /** Restricts the pickable range; a null bound is open on that side. */
    fun applyDateBounds(minDateMillis: Long?, maxDateMillis: Long?)

    /** Re-evaluates which days can be picked after the rule or the bounds changed. */
    fun updateSelectableDates()

    fun setEnabled(enabled: Boolean)

    fun applyColors(containerColor: UIColor, selectedDayContainerColor: UIColor)

    /** Apply traits to the input owner as well as any embedding container. */
    fun applyLayoutDirection(direction: LayoutDirection) {
        view.applyLayoutDirection(direction)
    }

    fun applyTheme(isDark: Boolean) {
        view.applyTheme(isDark)
    }

    /** Detaches native UIKit delegates and target-actions idempotently. */
    fun dispose()
}
