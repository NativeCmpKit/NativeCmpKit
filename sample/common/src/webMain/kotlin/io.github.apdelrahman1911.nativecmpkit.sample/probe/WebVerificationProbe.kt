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
    val buttons = mutableListOf<HTMLButtonElement>()
    val launches = mutableListOf<SaverProbeLaunch>()

    fun publish() {
        val active = launches.lastOrNull()?.receipt()
            ?: mapOf("status" to "ready", "scenario" to null, "launchId" to null)
        val snapshot = active + ("launches" to launches.map { it.receipt() })
        result.publish(*snapshot.toList().toTypedArray())
    }

    fun saverButton(action: String, label: String, requiredCapability: FileSaverCapability? = null) {
        buttons += root.probeButton("probe-saver-$action", label) {
            val expectedCallbacks = if (action == "capacity-fill") 33 else 1
            val launch = SaverProbeLaunch(launches.size + 1, action, fileSaverCapability())
            launches += launch
            if (requiredCapability != null && launch.capability != requiredCapability) {
                launch.finish(IllegalStateException("Scenario requires ${requiredCapability.name}"))
                publish()
            } else {
                buttons.forEach { it.disabled = true }
                publish()

                // Give each launch its own remembered callback. Retain the composition so a
                // late callback still updates this receipt after another launch has started.
                val composition = Composition(ProbeApplier(), recomposer)
                launch.composition = composition
                fun finish(failure: Throwable?) {
                    launch.finish(failure)
                    publish()
                    if (launches.last() === launch) buttons.forEach { it.disabled = false }
                }
                try {
                    composition.setContent {
                        val launcher = rememberFileSaverEventLauncher { event ->
                            launch.events += event.metadata()
                            if (launch.events.size >= expectedCallbacks) finish((event as? FileSaverEvent.Failed)?.error)
                            else publish()
                        }
                        SideEffect {
                            // Keep launch on the trusted click stack for the browser chooser.
                            val large = action == "large-download"
                            val bytes = if (large) ByteArray(3 * 1024 * 1024 + 17) { ((it * 37 + 11) % 251).toByte() }
                                else "NativeCmpKit-CrossBrowser-Verify-Payload".encodeToByteArray()
                            val baseName = if (large) root.getAttribute("data-download-name") ?: "nativecmpkit-large"
                                else "nativecmpkit-probe"
                            repeat(expectedCallbacks) {
                                launcher.launch(bytes = bytes, baseName = baseName, extension = if (large) "bin" else "txt")
                            }
                        }
                    }
                } catch (failure: Throwable) {
                    finish(failure)
                }
            }
        }
    }

    saverButton("large-download", "Save 3 MiB integrity file", FileSaverCapability.DownloadOnly)
    saverButton("capacity-fill", "Saturate the 32 URL budget", FileSaverCapability.DownloadOnly)
    saverButton("capacity-recovery", "Save after releasing one URL", FileSaverCapability.DownloadOnly)
    saverButton("anchor-failure", "Test failed anchor dispatch", FileSaverCapability.DownloadOnly)
    saverButton("download", "Save probe file")
    saverButton("missing-picker-fallback", "Save without the picker API", FileSaverCapability.DownloadOnly)
    saverButton("insecure-context-fallback", "Save in an insecure context", FileSaverCapability.DownloadOnly)
    saverButton("chooser-cancel", "Test chooser cancellation", FileSaverCapability.SaveDestination)
    saverButton("chooser-error", "Test chooser write failure", FileSaverCapability.SaveDestination)
    saverButton("chooser-success", "Test chooser success", FileSaverCapability.SaveDestination)
    publish()
}

private class SaverProbeLaunch(val id: Int, val scenario: String, val capability: FileSaverCapability) {
    var composition: Composition? = null
    val events = mutableListOf<Map<String, Any?>>()
    var status = "running"
        private set
    private var errorMessage: String? = null

    fun finish(failure: Throwable?) {
        status = if (failure == null) "done" else "error"
        errorMessage = failure?.message
    }

    fun receipt(): Map<String, Any?> = mapOf(
        "launchId" to id,
        "scenario" to scenario,
        "status" to status,
        "capability" to capability.name,
        "events" to events,
        "callbackCount" to events.size,
        "errorMessage" to errorMessage,
    )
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
