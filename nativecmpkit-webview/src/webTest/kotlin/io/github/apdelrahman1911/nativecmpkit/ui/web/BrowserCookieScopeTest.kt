// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.ui.web

import kotlinx.browser.window
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.*

class BrowserCookieScopeTest {
    @Test fun currentDocumentPathDefinesVisibilityAndCleanupOnlyExpiresManagedIdentities() = runTest {
        val manager = CookieManager()
        val otherManager = CookieManager()
        val url = window.location.href
        val host = window.location.hostname
        val path = window.location.pathname
        val name = "nativecmpkit_scope_${Random.nextInt().toUInt()}"
        val otherPath = "/$name/unrelated"
        val otherUrl = window.location.origin + otherPath
        // Only the root path can match a document served at /. The unrelated
        // cookie still exercises a second path with the same name in that fixture.
        val visible = if (path == "/") listOf("host-only") else listOf("document", "host-only")
        var primary: Throwable? = null
        try {
            manager.setCookie(url, Cookie(name, "host-only", path = "/"))
            if (path != "/") manager.setCookie(url, Cookie(name, "document", domain = host, path = path))
            manager.setCookie(url, Cookie(name, "out-of-scope", path = otherPath))
            otherManager.setCookie(url, Cookie("${name}_other", "unmanaged", path = "/"))
            assertEquals(visible, manager.getCookies("?scope=relative")
                .filter { it.name == name }.map { it.value }.sorted())
            assertFailsWith<UnsupportedCookieOperationException> { manager.getCookies(otherUrl) }
            assertFailsWith<UnsupportedCookieOperationException> { manager.setCookie(otherUrl, Cookie(name, "wrong")) }
            assertFailsWith<IllegalArgumentException> {
                manager.setCookie(url, Cookie(name, "wrong", domain = "foreign.invalid"))
            }
            for (invalid in listOf(Cookie("$name;injected", "wrong"), Cookie(name, "wrong; Path=/"))) {
                assertFailsWith<IllegalArgumentException> { manager.setCookie(url, invalid) }
            }

            assertFailsWith<UnsupportedCookieOperationException> { manager.removeAllCookies() }
            assertEquals(visible.size, manager.getCookies(url).count { it.name == name })
            manager.removeCookiesSetByThisManager()
            assertTrue(manager.getCookies(url).none { it.name == name })
            assertEquals("unmanaged", manager.getCookies(url).single { it.name == "${name}_other" }.value)
        } catch (error: Throwable) {
            primary = error
            throw error
        } finally {
            runCookieWireCleanup(primary,
                { manager.removeCookiesSetByThisManager() },
                { otherManager.removeCookiesSetByThisManager() },
            )
        }
    }

    @Test fun sameDocumentPathChangesCannotReportTheOriginalDocumentsCookiesForANewRequest() = runTest {
        val manager = CookieManager()
        val originalUrl = window.location.href
        val originalState = window.history.state
        val originalPath = window.location.pathname
        val name = "nativecmpkit_history_${Random.nextInt().toUInt()}"
        val newUrl = window.location.origin + "/$name"
        var primary: Throwable? = null
        try {
            manager.setCookie(originalUrl, Cookie(name, "original-path-only", path = originalPath))
            assertEquals("original-path-only", manager.getCookies(originalUrl).single { it.name == name }.value)
            window.history.replaceState(originalState, "", newUrl)
            val error = assertFailsWith<UnsupportedCookieOperationException> { manager.getCookies(newUrl) }
            assertContains(error.message.orEmpty(), "same-document navigation")
        } catch (error: Throwable) {
            primary = error
            throw error
        } finally {
            runCookieWireCleanup(primary,
                { window.history.replaceState(originalState, "", originalUrl) },
                { manager.removeCookiesSetByThisManager() },
            )
        }
    }
}
