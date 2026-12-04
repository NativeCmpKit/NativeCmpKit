package io.github.apdelrahman1911.nativecmpkit.sample.screens.physical

import androidx.compose.runtime.*
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.events.Event

internal actual fun physicalEnvironment() = PhysicalEnvironment("Browser ${window.navigator.userAgent}; not native iOS/Android host", false)
@Composable
internal actual fun ObservePhysicalLifecycle(onEvent: (String) -> Unit) {
    val callback by rememberUpdatedState(onEvent)
    DisposableEffect(Unit) {
        val listener: (Event) -> Unit = { callback("Browser visibility changed (not native lifecycle evidence)") }
        document.addEventListener("visibilitychange", listener)
        onDispose { document.removeEventListener("visibilitychange", listener) }
    }
}
