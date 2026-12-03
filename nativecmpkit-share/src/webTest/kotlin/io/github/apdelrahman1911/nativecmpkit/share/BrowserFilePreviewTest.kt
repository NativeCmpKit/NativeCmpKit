@file:OptIn(io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi::class)

package io.github.apdelrahman1911.nativecmpkit.share

import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import org.w3c.dom.url.URL
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class BrowserFilePreviewTest {
    @Test fun chromiumProvidesRequiredPreviewApis() {
        assertTrue(hasBrowserPreviewApis())
    }

    @Test fun navigationUsesRealObjectUrlAndDefersExactlyOneRevocation() {
        val content = PreviewContent(KmpFile(browserFile("plain.txt", "fixture", "")), mimeType = "text/plain")
        val events = mutableListOf<String>()
        var later: (() -> Unit)? = null
        var openedUrl: String? = null
        try {
            val result = launchBrowserPreview(
                content,
                openTab = { BrowserPreviewTab({ url -> openedUrl = url; events += "navigate" }, { events += "close" }) },
                scheduleRevoke = { later = it; events += "schedule" },
                createUrl = { blob -> assertEquals("text/plain", blob.type); URL.createObjectURL(blob) },
                revokeUrl = { url -> assertEquals(openedUrl, url); events += "revoke"; URL.revokeObjectURL(url) },
            )
            assertEquals(PreviewResult.Opened, result)
            assertTrue(assertNotNull(openedUrl).startsWith("blob:"))
            assertEquals(listOf("navigate", "schedule"), events)
            val revoke = assertNotNull(later)
            revoke()
            revoke()
            assertEquals(listOf("navigate", "schedule", "revoke"), events)
        } finally {
            later?.invoke()
        }
    }

    @Test fun blockedPopupAllocatesNoObjectUrl() {
        var created = false
        val result = launchBrowserPreview(
            plainText(),
            openTab = { null },
            createUrl = { created = true; error("Unexpected URL creation") },
        )
        assertIs<PreviewResult.Error>(result)
        assertFalse(created)
    }

    @Test fun infersPassiveMimeWhenBrowserFileHasNoType() {
        val untyped = PreviewContent(KmpFile(browserFile("notes.TXT", "fixture", "")))
        var later: (() -> Unit)? = null
        try {
            val result = launchBrowserPreview(
                untyped,
                openTab = { BrowserPreviewTab({}, {}) },
                scheduleRevoke = { later = it },
                createUrl = { blob -> assertEquals("text/plain", blob.type); URL.createObjectURL(blob) },
            )
            assertEquals(PreviewResult.Opened, result)
            assertNotNull(later)
        } finally {
            later?.invoke()
        }
    }

    @Test fun unavailableBrowserAndActiveMimeNeverOpenTab() {
        val unsupported = launchBrowserPreview(plainText(), isAvailable = { false }, openTab = { error("Unexpected tab") })
        val html = PreviewContent(KmpFile(browserFile("active.html", "<p>fixture", "text/html")))
        val active = launchBrowserPreview(html, openTab = { error("Unexpected tab") })
        val invalid = launchBrowserPreview(html.copy(mimeType = "*/*"), openTab = { error("Unexpected tab") })
        assertIs<PreviewResult.Unsupported>(unsupported)
        assertIs<PreviewResult.Unsupported>(active)
        assertIs<PreviewResult.Error>(invalid)
    }

    @Test fun failedNavigationClosesTabAndRevokesObjectUrlImmediately() {
        val failure = IllegalStateException("Navigation rejected")
        val events = mutableListOf<String>()
        val result = launchBrowserPreview(
            plainText(),
            openTab = { BrowserPreviewTab({ throw failure }, { events += "close" }) },
            scheduleRevoke = { error("Unexpected cleanup timer") },
            revokeUrl = { URL.revokeObjectURL(it); events += "revoke" },
        )
        assertSame(failure, assertIs<PreviewResult.Error>(result).cause)
        assertEquals(listOf("revoke", "close"), events)
    }

    private fun plainText() = PreviewContent(KmpFile(browserFile("plain.txt", "fixture", "text/plain")))
}
