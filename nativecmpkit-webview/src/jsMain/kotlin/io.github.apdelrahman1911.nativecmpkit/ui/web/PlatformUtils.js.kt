// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
package io.github.apdelrahman1911.nativecmpkit.ui.web

import org.w3c.dom.Window
import org.w3c.dom.events.Event
import org.w3c.dom.events.EventListener

internal actual fun Window.evaluateScript(script: String): Any? =
    asDynamic().eval(script)

internal actual fun cookieHttpDate(epochMillis: Double): String = kotlin.js.Date(epochMillis).toUTCString()

internal actual fun browserEventListener(handler: (Event) -> Unit): EventListener =
    js("({ handleEvent: handler })")


internal actual fun browserDocumentNavigationUrl(): String? = js(
    """(function () {
        var performance = window.performance;
        var entry = performance && typeof performance.getEntriesByType === 'function'
            ? performance.getEntriesByType('navigation')[0] : null;
        return entry ? entry.name : null;
    })()""",
)
