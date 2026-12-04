package io.github.apdelrahman1911.nativecmpkit.sample.screens.physical

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.time.Clock

internal enum class Verdict { Untested, Pass, Fail }
internal data class VerificationScenario(val id: String, val title: String, val instructions: String, val expected: String)
internal data class ScenarioRecord(
    val attempts: Int = 0,
    val verdict: Verdict = Verdict.Untested,
    val notes: String = "",
    val recordedAt: String? = null,
    val variant: String = "Not applicable",
)
internal data class DiagnosticEvent(val sequence: Int, val timestamp: String, val kind: String, val message: String)

/** Tester attestation, never automatic acceptance evidence. Permission callbacks never mark a pass. */
internal class VerificationSession(
    val issue: Int,
    val title: String,
    val scenarios: List<VerificationScenario>,
    val platform: String,
    val hardwareEligible: Boolean,
    private val now: () -> String = { Clock.System.now().toString() },
) {
    init { require(scenarios.isNotEmpty() && scenarios.map { it.id }.distinct().size == scenarios.size) }
    var records by mutableStateOf(scenarios.associate { it.id to ScenarioRecord() })
        private set
    var events by mutableStateOf(emptyList<DiagnosticEvent>())
        private set
    var hardwareConfirmed by mutableStateOf(false)
        private set
    var deviceNotes by mutableStateOf("")
        private set
    var variant by mutableStateOf("Not applicable")
        private set
    var activeScenario by mutableStateOf<String?>(null)
        private set
    var generation by mutableStateOf(0)
        private set
    var droppedEvents by mutableStateOf(0)
        private set
    private var sequence = 0

    val verifiedOnPhysicalDevice: Boolean
        get() = hardwareConfirmed && hardwareEligible && records.values.any { it.verdict != Verdict.Untested }
    val evidenceLevel: String
        get() = if (verifiedOnPhysicalDevice) "tester-recorded-physical-device" else "unexecuted-template"

    fun event(kind: String, message: String) {
        val next = DiagnosticEvent(++sequence, now(), kind, sanitizeDiagnostic(message).take(4000))
        if (events.size == 500) droppedEvents++
        events = (events + next).takeLast(500)
    }

    fun confirmHardware(confirmed: Boolean) {
        require(!confirmed || hardwareEligible) { "Physical iOS/Android hardware is required" }
        hardwareConfirmed = confirmed
        // Revoking attestation must revoke evidence, even when subsequently re-enabled.
        if (!confirmed) records = records.mapValues { (_, r) -> r.copy(verdict = Verdict.Untested, recordedAt = null) }
        event("hardware", "Tester confirms physical device: $confirmed")
    }

    fun updateDeviceNotes(notes: String) { deviceNotes = sanitizeDiagnostic(notes).take(2000) }
    fun selectVariant(value: String) {
        if (variant == value) return
        variant = value
        generation++
        activeScenario = null
        records = scenarios.associate { it.id to ScenarioRecord(variant = value) }
        event("variant", "$value selected; results reset. Selection does not change signed entitlements.")
    }

    fun begin(id: String) {
        val record = records.getValue(id)
        activeScenario = id
        records = records + (id to record.copy(attempts = record.attempts + 1, verdict = Verdict.Untested, recordedAt = null, variant = variant))
        event("scenario", "$id attempt ${record.attempts + 1}: ${scenarios.first { it.id == id }.expected}")
    }
    fun note(id: String, value: String) { records = records + (id to records.getValue(id).copy(notes = sanitizeDiagnostic(value).take(2000))) }
    fun record(id: String, verdict: Verdict) {
        val record = records.getValue(id)
        require(verdict == Verdict.Untested || (hardwareConfirmed && hardwareEligible && record.attempts > 0))
        records = records + (id to record.copy(verdict = verdict, recordedAt = if (verdict == Verdict.Untested) null else now()))
        event("verdict", "$id: $verdict (tester observation, not automatic acceptance)")
    }
    fun reset() {
        generation++
        records = scenarios.associate { it.id to ScenarioRecord(variant = variant) }
        events = emptyList()
        sequence = 0
        droppedEvents = 0
        hardwareConfirmed = false
        activeScenario = null
        event("reset", "Session reset. OS permission choices and APNs registration are not reset; reinstall/reset privacy settings when needed.")
    }

    fun json(): String = """{
  "schemaVersion": 1,
  "issue": $issue,
  "title": ${jsonString(title)},
  "exportedAt": ${jsonString(now())},
  "platform": ${jsonString(platform)},
  "deviceNotes": ${jsonString(deviceNotes)},
  "buildVariantSelectedByTester": ${jsonString(variant)},
  "hardwareConfirmedByTester": $hardwareConfirmed,
  "verifiedOnPhysicalDevice": $verifiedOnPhysicalDevice,
  "evidenceLevel": ${jsonString(evidenceLevel)},
  "acceptanceDisclaimer": "Tester observations only; not independent issue acceptance. Callbacks are not OS API invocation counts.",
  "droppedEventCount": $droppedEvents,
  "scenarios": [${scenarios.joinToString(",") { s ->
        val r = records.getValue(s.id)
        """{"id":${jsonString(s.id)},"title":${jsonString(s.title)},"instructions":${jsonString(s.instructions)},"expected":${jsonString(s.expected)},"attempts":${r.attempts},"verdict":${jsonString(r.verdict.name)},"notes":${jsonString(r.notes)},"recordedAt":${r.recordedAt?.let(::jsonString) ?: "null"},"variant":${jsonString(r.variant)}}"""
    }}],
  "events": [${events.joinToString(",") { e -> """{"sequence":${e.sequence},"timestamp":${jsonString(e.timestamp)},"kind":${jsonString(e.kind)},"message":${jsonString(e.message)}}""" }}]
}"""

    fun markdown(): String = buildString {
        appendLine("# ${markdownText(title)} — Issue #$issue")
        appendLine("\n- Platform: ${markdownText(platform)}")
        appendLine("- Device/tester notes: ${markdownText(deviceNotes)}")
        appendLine("- Selected build: ${markdownText(variant)}")
        appendLine("- verifiedOnPhysicalDevice: $verifiedOnPhysicalDevice")
        appendLine("- evidenceLevel: $evidenceLevel")
        appendLine("\nTester observations only; not independent acceptance. Callbacks are not OS API invocation counts.")
        scenarios.forEach { s ->
            val r = records.getValue(s.id)
            appendLine("\n## ${markdownText(s.title)}: ${r.verdict}")
            appendLine("Setup/action: ${markdownText(s.instructions)}")
            appendLine("\nExpected: ${markdownText(s.expected)}")
            appendLine("\nAttempts: ${r.attempts}; recorded: ${r.recordedAt ?: "never"}; variant: ${markdownText(r.variant)}")
            appendLine("\nNotes: ${markdownText(r.notes)}")
        }
        appendLine("\n## Chronological log ($droppedEvents older entries dropped)")
        events.forEach { appendLine("- ${it.sequence} ${it.timestamp} [${markdownText(it.kind)}] ${markdownText(it.message)}") }
    }
}

/** No raw token argument exists: Swift computes SHA-256 before crossing the bridge. */
internal fun sanitizedApnsToken(byteLength: Int, sha256Prefix: String): String {
    require(byteLength >= 0)
    require(sha256Prefix.length == 12 && sha256Prefix.all { it in "0123456789abcdefABCDEF" })
    return "tokenByteLength=$byteLength sha256Prefix=${sha256Prefix.lowercase()}"
}

// Defense in depth for native error descriptions and tester-pasted diagnostics.
internal fun sanitizeDiagnostic(text: String): String = text.replace(
    Regex("(?i)(?<![a-z0-9])(?:[0-9a-f]{2}[ :\\-]?){16,}(?![a-z0-9])"), "[redacted-token-like-data]",
)
internal fun jsonString(value: String): String = buildString {
    append('"')
    sanitizeDiagnostic(value).forEach { c ->
        when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (c.code < 32) append("\\u" + c.code.toString(16).padStart(4, '0')) else append(c)
        }
    }
    append('"')
}
private fun markdownText(value: String): String = sanitizeDiagnostic(value)
    .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    .replace("\\", "\\\\").replace("`", "\\`").replace("*", "\\*").replace("_", "\\_")
    .replace("[", "\\[").replace("]", "\\]").replace("\n", " / ").replace("\r", "")
