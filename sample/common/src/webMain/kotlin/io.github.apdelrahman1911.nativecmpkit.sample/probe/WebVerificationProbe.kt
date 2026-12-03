package io.github.apdelrahman1911.nativecmpkit.sample.probe

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi
import io.github.apdelrahman1911.nativecmpkit.io.getMimeType
import io.github.apdelrahman1911.nativecmpkit.io.getName
import io.github.apdelrahman1911.nativecmpkit.io.getSize
import io.github.apdelrahman1911.nativecmpkit.picker.FileSaverCapability
import io.github.apdelrahman1911.nativecmpkit.picker.FileSaverEvent
import io.github.apdelrahman1911.nativecmpkit.picker.fileSaverCapability
import io.github.apdelrahman1911.nativecmpkit.picker.rememberFileSaverEventLauncher
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLElement
import kotlin.coroutines.EmptyCoroutineContext

/** Returns true when the sample should skip its regular ComposeViewport startup. */
fun startWebVerificationProbe(): Boolean {
    if ("nativecmpkit_probe=1" !in window.location.search.removePrefix("?").split('&')) return false

    val body = document.body
    if (body == null) {
        document.addEventListener("DOMContentLoaded", { mountProbe(checkNotNull(document.body)) })
    } else {
        mountProbe(body)
    }
    return true
}

private fun mountProbe(body: HTMLElement) {
    document.getElementById("composeApp")?.setAttribute("hidden", "")
    body.style.setProperty("overflow", "auto")
    val root = document.createElement("main") as HTMLElement
    root.id = "nativecmpkit-probe"
    body.appendChild(root)
    mountSaverProbe(root)
    mountCookieProbe(root)
}

@OptIn(ExperimentalNativeCmpKitApi::class)
private fun mountSaverProbe(root: HTMLElement) {
    val result = root.probeResult("probe-saver-result")
    val recomposer = Recomposer(EmptyCoroutineContext)
    val composition = Composition(ProbeApplier(), recomposer)
    val buttons = mutableListOf<HTMLButtonElement>()
    var scenario: String? = null
    var capability = fileSaverCapability()
    val events = mutableListOf<Map<String, Any?>>()

    fun publish(status: String, failure: Throwable? = null) {
        result.publish(
            "status" to status,
            "scenario" to scenario,
            "capability" to capability.name,
            "events" to events,
            "callbackCount" to events.size,
            "errorMessage" to failure?.message,
        )
    }

    // The launcher needs a composition for remember and disposal, but emits no UI nodes.
    // No snapshot state changes here require a frame clock or a recomposition loop.
    composition.setContent {
        val launcher = rememberFileSaverEventLauncher { event ->
            events += event.metadata()
            val failure = (event as? FileSaverEvent.Failed)?.error
            publish(if (failure == null) "done" else "error", failure)
            buttons.forEach { it.disabled = false }
        }
        SideEffect {
            fun saverButton(action: String, label: String, requiredCapability: FileSaverCapability? = null) {
                buttons += root.probeButton("probe-saver-$action", label) {
                    scenario = action
                    capability = fileSaverCapability()
                    events.clear()
                    if (requiredCapability != null && capability != requiredCapability) {
                        publish("error", IllegalStateException("Scenario requires ${requiredCapability.name}"))
                    } else {
                        buttons.forEach { it.disabled = true }
                        publish("running")
                        try {
                            // Keep launch on the trusted click stack for the browser's native chooser.
                            launcher.launch(
                                bytes = "NativeCmpKit-CrossBrowser-Verify-Payload".encodeToByteArray(),
                                baseName = "nativecmpkit-probe",
                                extension = "txt",
                            )
                        } catch (failure: Throwable) {
                            publish("error", failure)
                            buttons.forEach { it.disabled = false }
                        }
                    }
                }
            }

            saverButton("download", "Save probe file")
            saverButton("insecure-fallback", "Save using download fallback", FileSaverCapability.DownloadOnly)
            saverButton("chooser-cancel", "Test chooser cancellation", FileSaverCapability.SaveDestination)
            saverButton("chooser-error", "Test chooser write failure", FileSaverCapability.SaveDestination)
            saverButton("chooser-success", "Test chooser success", FileSaverCapability.SaveDestination)
            publish("ready")
        }
    }
}

private fun FileSaverEvent.metadata(): Map<String, Any?> = when (this) {
    is FileSaverEvent.Saved -> mapOf(
        "type" to "Saved",
        "fileName" to file.getName(),
        "size" to file.getSize(),
        "mimeType" to file.getMimeType(),
    )
    FileSaverEvent.Cancelled -> mapOf("type" to "Cancelled")
    is FileSaverEvent.DownloadStarted -> mapOf("type" to "DownloadStarted", "fileName" to fileName)
    is FileSaverEvent.Failed -> mapOf(
        "type" to "Failed",
        "errorType" to error::class.simpleName,
        "errorMessage" to error.message,
    )
}

private class ProbeApplier : AbstractApplier<Unit>(Unit) {
    override fun insertTopDown(index: Int, instance: Unit): Unit = error("Unexpected probe UI node")
    override fun insertBottomUp(index: Int, instance: Unit): Unit = error("Unexpected probe UI node")
    override fun remove(index: Int, count: Int): Unit = error("Unexpected probe UI node")
    override fun move(from: Int, to: Int, count: Int): Unit = error("Unexpected probe UI node")
    override fun onClear() = Unit
}

internal fun HTMLElement.probeButton(id: String, label: String, action: () -> Unit): HTMLButtonElement {
    val button = document.createElement("button") as HTMLButtonElement
    button.id = id
    button.type = "button"
    button.textContent = label
    button.addEventListener("click", { action() })
    appendChild(button)
    return button
}

internal fun HTMLElement.probeResult(id: String): HTMLElement {
    val result = document.createElement("pre") as HTMLElement
    result.id = id
    result.style.setProperty("white-space", "pre-wrap")
    appendChild(result)
    return result
}

internal fun HTMLElement.publish(vararg fields: Pair<String, Any?>) {
    textContent = fields.toMap().toProbeJson()
}

private fun Any?.toProbeJson(): String = when (this) {
    null -> "null"
    is String -> buildString {
        append('"')
        for (character in this@toProbeJson) {
            when {
                character == '"' || character == '\\' -> append('\\').append(character)
                character < ' ' -> append("\\u").append(character.code.toString(16).padStart(4, '0'))
                else -> append(character)
            }
        }
        append('"')
    }
    is Boolean, is Int, is Long -> toString()
    is Iterable<*> -> joinToString(prefix = "[", postfix = "]") { it.toProbeJson() }
    is Map<*, *> -> entries.joinToString(prefix = "{", postfix = "}") {
        "${(it.key as String).toProbeJson()}:${it.value.toProbeJson()}"
    }
    else -> error("Unexpected probe JSON value")
}
