package io.github.apdelrahman1911.nativecmpkit.sample.screens.physical

import io.github.apdelrahman1911.nativecmpkit.sample.navigation.Screen
import io.github.apdelrahman1911.nativecmpkit.sample.navigation.ScreenCategory
import kotlin.test.*

class VerificationSessionTest {
    private val scenarios = listOf(
        VerificationScenario("passive", "Passive status", "Read without request", "No OS call"),
        VerificationScenario("request", "Explicit request", "Tap request", "Callback after consent"),
    )
    private fun session(eligible: Boolean = true) = VerificationSession(23, "Physical test", scenarios, "iOS test fixture", eligible) { "2026-12-04T12:00:00Z" }

    @Test fun newSessionIsAnUnexecutedTemplate() {
        val s = session()
        assertFalse(s.verifiedOnPhysicalDevice)
        assertFalse(s.hardwareConfirmed)
        assertEquals("unexecuted-template", s.evidenceLevel)
        assertTrue(s.records.values.all { it.verdict == Verdict.Untested && it.attempts == 0 })
        assertContains(s.json(), "\"verifiedOnPhysicalDevice\": false")
        assertContains(s.markdown(), "evidenceLevel: unexecuted-template")
    }
    @Test fun callbacksAndHardwareCheckboxDoNotAutomaticallyVerifyAnything() {
        val s = session()
        s.confirmHardware(true)
        s.begin("request")
        s.event("permission-callback", "granted=true")
        assertFalse(s.verifiedOnPhysicalDevice)
        assertEquals(Verdict.Untested, s.records.getValue("request").verdict)
    }
    @Test fun verdictRequiresBothHardwareConfirmationAndAnAttempt() {
        val s = session()
        assertFailsWith<IllegalArgumentException> { s.record("request", Verdict.Pass) }
        s.begin("request")
        assertFailsWith<IllegalArgumentException> { s.record("request", Verdict.Fail) }
        s.confirmHardware(true)
        assertFailsWith<IllegalArgumentException> { s.record("passive", Verdict.Pass) }
        s.record("request", Verdict.Pass)
        assertTrue(s.verifiedOnPhysicalDevice)
        assertEquals("tester-recorded-physical-device", s.evidenceLevel)
    }
    @Test fun aFailIsExecutedEvidenceNotASuccessClaim() {
        val s = session()
        s.confirmHardware(true)
        s.begin("request")
        s.record("request", Verdict.Fail)
        assertTrue(s.verifiedOnPhysicalDevice)
        assertContains(s.json(), "\"verdict\":\"Fail\"")
        assertContains(s.markdown(), "Explicit request: Fail")
    }
    @Test fun simulatorOrDesktopCannotAssertHardware() {
        val s = session(false)
        s.begin("request")
        assertFailsWith<IllegalArgumentException> { s.confirmHardware(true) }
        assertFailsWith<IllegalArgumentException> { s.record("request", Verdict.Pass) }
        assertFalse(s.verifiedOnPhysicalDevice)
    }
    @Test fun retryInvalidatesOnlyTheRetriedVerdictAndPreservesNotes() {
        val s = session()
        s.confirmHardware(true)
        scenarios.forEach { s.begin(it.id); s.record(it.id, Verdict.Pass) }
        s.note("request", "repeat with delayed consent")
        s.begin("request")
        assertEquals(2, s.records.getValue("request").attempts)
        assertEquals(Verdict.Untested, s.records.getValue("request").verdict)
        assertEquals(null, s.records.getValue("request").recordedAt)
        assertEquals("repeat with delayed consent", s.records.getValue("request").notes)
        assertEquals(Verdict.Pass, s.records.getValue("passive").verdict)
    }
    @Test fun revertingToUntestedRevokesEvidence() {
        val s = session()
        s.confirmHardware(true); s.begin("request"); s.record("request", Verdict.Fail)
        s.record("request", Verdict.Untested)
        assertFalse(s.verifiedOnPhysicalDevice)
        assertNull(s.records.getValue("request").recordedAt)
    }
    @Test fun revokingAndRestoringHardwareConfirmationCannotRestoreOldVerdicts() {
        val s = session()
        s.confirmHardware(true); s.begin("request"); s.record("request", Verdict.Pass)
        s.confirmHardware(false); s.confirmHardware(true)
        assertFalse(s.verifiedOnPhysicalDevice)
        assertEquals(Verdict.Untested, s.records.getValue("request").verdict)
    }
    @Test fun resetInvalidatesGenerationAndAllEvidenceButNotOsSettings() {
        val s = session()
        s.selectVariant("Entitled Build")
        s.confirmHardware(true); s.begin("request"); s.record("request", Verdict.Pass)
        val generation = s.generation
        s.reset()
        assertEquals(generation + 1, s.generation)
        assertNull(s.activeScenario)
        assertFalse(s.hardwareConfirmed)
        assertEquals("Entitled Build", s.variant)
        assertEquals(1, s.events.size)
        assertContains(s.events.single().message, "OS permission choices and APNs registration are not reset")
        assertTrue(s.records.values.all { it.attempts == 0 && it.verdict == Verdict.Untested })
    }
    @Test fun buildVariantChangeCannotCarryForwardEntitledResultsToControl() {
        val s = session()
        s.selectVariant("Entitled Build")
        s.confirmHardware(true); s.begin("request"); s.record("request", Verdict.Pass)
        s.selectVariant("Unentitled Control Build")
        assertFalse(s.verifiedOnPhysicalDevice)
        assertEquals(0, s.records.getValue("request").attempts)
        assertContains(s.json(), "Unentitled Control Build")
        assertContains(s.events.last().message, "does not change signed entitlements")
    }
    @Test fun eventsRetainChronologicalSequenceAndExposeDroppedCount() {
        val s = session()
        repeat(503) { s.event("observed-status", "event $it") }
        assertEquals(500, s.events.size)
        assertEquals(3, s.droppedEvents)
        assertEquals(4, s.events.first().sequence)
        assertEquals(503, s.events.last().sequence)
        assertContains(s.json(), "\"droppedEventCount\": 3")
    }
    @Test fun invalidScenarioAndDuplicateIdsAreRejected() {
        val s = session()
        assertFailsWith<NoSuchElementException> { s.begin("missing") }
        assertFailsWith<NoSuchElementException> { s.note("missing", "note") }
        assertFailsWith<IllegalArgumentException> { VerificationSession(1, "x", listOf(scenarios.first(), scenarios.first()), "test", false) }
        assertFailsWith<IllegalArgumentException> { VerificationSession(1, "x", emptyList(), "test", false) }
    }
    @Test fun tokenFormatterAcceptsOnlyAShortDigestAndLength() {
        assertEquals("tokenByteLength=32 sha256Prefix=012345abcdef", sanitizedApnsToken(32, "012345ABCDEF"))
        assertFailsWith<IllegalArgumentException> { sanitizedApnsToken(-1, "012345abcdef") }
        assertFailsWith<IllegalArgumentException> { sanitizedApnsToken(32, "ab".repeat(32)) }
        assertFailsWith<IllegalArgumentException> { sanitizedApnsToken(32, "not-a-digest") }
        assertFailsWith<IllegalArgumentException> { sanitizedApnsToken(32, "") }
    }
    @Test fun nativeErrorsAndPastedNotesRedactContiguousAndSpacedTokens() {
        val raw = "a1".repeat(32)
        val spaced = List(32) { "b2" }.joinToString(" ")
        val s = session()
        s.event("apns-failed", "NSError token=<$spaced> raw=$raw")
        s.note("request", raw)
        s.updateDeviceNotes(spaced)
        listOf(s.json(), s.markdown()).forEach { report ->
            assertFalse(report.contains(raw))
            assertFalse(report.contains(spaced))
            assertContains(report, "redacted-token-like-data")
        }
    }
    @Test fun jsonEscapesEveryControlCharacterQuotesAndBackslashes() {
        assertEquals("\"\\\"\\\\\\n\\r\\t\\u0000\\u0008\\u001f\"", jsonString("\"\\\n\r\t\u0000\u0008\u001f"))
        assertEquals("\"日本語 📷\"", jsonString("日本語 📷"))
        for (code in 0..31) assertFalse(jsonString(code.toChar().toString()).contains(code.toChar()))
    }
    @Test fun reportIncludesInstructionsExpectedResultsNotesVariantsAndTimestamps() {
        val s = session()
        s.selectVariant("Unentitled Control Build")
        s.confirmHardware(true); s.begin("request"); s.note("request", "domain=NSCocoaErrorDomain code=3000")
        s.record("request", Verdict.Fail)
        s.event("apns-failed", "callbackWasMainThread=true")
        listOf(s.json(), s.markdown()).forEach { text ->
            listOf("Callback after consent", "Tap request", "NSCocoaErrorDomain", "Unentitled Control Build", "2026-12-04T12:00:00Z", "callbackWasMainThread=true").forEach { assertContains(text, it) }
        }
    }
    @Test fun markdownEscapesHtmlAndInjectedLinks() {
        val s = session()
        s.note("request", "<script>alert(1)</script> [link](bad) *claim*\nnext")
        val md = s.markdown()
        assertFalse(md.contains("<script>"))
        assertContains(md, "&lt;script&gt;")
        assertContains(md, "\\[link\\]")
        assertContains(md, "\\*claim\\*")
    }
    @Test fun allFourScreensHaveDistinctRoutesInTheProminentCategory() {
        val screens = Screen.entries.filter { it.category == ScreenCategory.PhysicalDeviceVerification }
        assertEquals(setOf("PhysicalWifiVerification", "PhysicalBluetoothVerification", "PhysicalApnsVerification", "PhysicalWebViewCameraVerification"), screens.map { it.name }.toSet())
        assertEquals("Physical Device Verification", ScreenCategory.PhysicalDeviceVerification.title)
        assertEquals(ScreenCategory.PhysicalDeviceVerification, ScreenCategory.entries.first())
        assertEquals(4, screens.size)
    }
    @Test fun allScenarioCataloguesHaveUniqueIdsAndActionableExpectations() {
        listOf(wifiScenarios, bluetoothScenarios, apnsScenarios, webCameraScenarios).forEach { catalog ->
            assertEquals(catalog.size, catalog.map { it.id }.distinct().size)
            assertTrue(catalog.all { it.instructions.isNotBlank() && it.expected.isNotBlank() })
        }
        assertTrue(wifiScenarios.any { it.id == "overlap" } && wifiScenarios.any { it.id == "sequential" })
        assertTrue(apnsScenarios.any { it.id == "local" } && apnsScenarios.any { it.id == "upgrade" })
    }
    @Test fun trustedOriginValidationRejectsInsecureBlankAndCredentialUrls() {
        listOf("", "https://", "http://owned.example", "file:///a", "javascript:alert(1)", "https://user:secret@host", "https://bad host").forEach { assertFalse(isTrustedHttpsUrl(it), it) }
        assertTrue(isTrustedHttpsUrl("https://owned.example/camera.html"))
        assertTrue(isTrustedHttpsUrl(" https://owned.example:8443/camera.html "))
    }
    @Test fun cameraDiagnosticPageHasSeparateFileAndVideoFlowsWithoutPhotoExport() {
        assertContains(cameraDiagnosticHtml, "capture=\"environment\"")
        assertContains(cameraDiagnosticHtml, "capture=\"user\"")
        assertContains(cameraDiagnosticHtml, "navigator.mediaDevices.getUserMedia({ video: { facingMode: facing }, audio: false })")
        assertContains(cameraDiagnosticHtml, "window.isSecureContext")
        assertContains(cameraDiagnosticHtml, "track.stop()")
        assertFalse(cameraDiagnosticHtml.contains("readAsDataURL"))
        assertFalse(cameraDiagnosticHtml.contains("file.name"))
    }
}
