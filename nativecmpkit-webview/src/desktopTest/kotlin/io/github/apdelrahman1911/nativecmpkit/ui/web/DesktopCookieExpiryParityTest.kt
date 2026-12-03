// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.ui.web

import java.net.CookiePolicy
import java.net.URI
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopCookieExpiryParityTest {
    @Test fun expiringASecureNestedOccurrencePreservesTheOtherCookiesWithTheSameName() = runBlocking {
        val native = java.net.CookieManager(null, CookiePolicy.ACCEPT_ALL)
        val manager = CookieManager(native)
        val nested = "https://owner.example.test/account/page"
        val secure = Cookie("session", "private", path = "/account", isSecure = true)
        val root = "session" to "public"
        val both = listOf("session" to "private", root)

        try {
            manager.setCookie(nested, Cookie("session", "public", path = "/"))
            manager.setCookie(nested, secure.copy(expiresDate = 4_102_444_800_000L))
            assertEquals(both, requestPairs(native, URI(nested)))
            assertEquals(both, pairs(manager.getCookies(nested)))

            val http = "http://owner.example.test/account/page"
            assertEquals(listOf(root), requestPairs(native, URI(http)))
            assertEquals(listOf(root), pairs(manager.getCookies(http)))
            assertEquals(listOf(root), pairs(manager.getCookies("https://owner.example.test/accounts")))

            manager.setCookie(nested, secure.copy(expiresDate = 0))
            assertEquals(listOf(root), requestPairs(native, URI(nested)))
            assertEquals(listOf(root), pairs(manager.getCookies(nested)))
        } finally {
            manager.removeAllCookies()
        }
    }

    private fun requestPairs(native: java.net.CookieManager, url: URI): List<Pair<String, String>> =
        pairs(native.get(url, emptyMap()).filterKeys { it.equals("Cookie", true) || it.equals("Cookie2", true) }
            .values.flatten().flatMap(::parseCookieHeader))
    private fun pairs(cookies: List<Cookie>) = cookies.map { it.name to it.value }
        .sortedWith(compareBy<Pair<String, String>> { it.first }.thenBy { it.second })
}
