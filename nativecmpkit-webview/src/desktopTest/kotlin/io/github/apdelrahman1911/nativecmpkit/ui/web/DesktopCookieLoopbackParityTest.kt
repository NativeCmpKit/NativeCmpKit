// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.ui.web

import com.sun.net.httpserver.HttpServer
import java.awt.GraphicsEnvironment
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeFalse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame

private const val ownerHost = "owner.nativecmpkit.test"
private const val childHost = "sub.owner.nativecmpkit.test"

class DesktopCookieLoopbackParityTest {
    @Test fun realJavaFxHttpRequestsAgreeWithLibraryCookieReads() {
        assumeFalse("JavaFX cookie wire parity requires a graphical session or Xvfb", GraphicsEnvironment.isHeadless())
        runDesktopWebViewTestJvm(
            DesktopCookieLoopbackProbe::class.java,
            "cookie-loopback",
            headless = false,
            loopbackHosts = listOf(ownerHost, childHost),
        )
    }
}

internal object DesktopCookieLoopbackProbe {
    @JvmStatic
    fun main(args: Array<String>) {
        completeDesktopWebViewTestProbe(args.single()) { runBlocking { verifyWireParity() } }
    }

    private suspend fun verifyWireParity() {
        for (host in listOf(ownerHost, childHost)) {
            assertEquals(listOf("127.0.0.1"), InetAddress.getAllByName(host).map { it.hostAddress })
        }
        JavaFxWebViewTest.Fixture().use { view ->
            val handler = assertNotNull(java.net.CookieHandler.getDefault())
            assertEquals("com.sun.webkit.network.CookieManager", handler.javaClass.name)
            val manager = CookieManager()
            val requests = ConcurrentLinkedQueue<Request>()
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            try {
                server.createContext("/") { exchange ->
                    try {
                        val stage = exchange.requestURI.rawQuery
                        if (stage == null) {
                            exchange.sendResponseHeaders(404, -1)
                        } else {
                            requests.add(Request(
                                exchange.requestHeaders.getFirst("Host"),
                                exchange.requestURI.rawPath,
                                exchange.requestHeaders["Cookie"].orEmpty().flatMap(::parseCookieHeader).counts(),
                            ))
                            when (stage) {
                                "seed" -> listOf(
                                    "host=only; Path=/",
                                    "domain=shared; Domain=$ownerHost; Path=/",
                                    "scope=same; Path=/",
                                    "scope=same; Path=/foo",
                                    "scope=child; Path=/foo/child",
                                    "expiry=live; Path=/",
                                ).forEach { exchange.responseHeaders.add("Set-Cookie", it) }
                                "expire" -> exchange.responseHeaders.add("Set-Cookie", "expiry=; Path=/; Max-Age=0")
                            }
                            val bytes = "<!doctype html><title>$stage</title>".encodeToByteArray()
                            exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
                            exchange.responseHeaders.add("Cache-Control", "no-store")
                            exchange.sendResponseHeaders(200, bytes.size.toLong())
                            exchange.responseBody.use { it.write(bytes) }
                        }
                    } finally {
                        exchange.close()
                    }
                }
                server.start()
                val port = server.address.port
                suspend fun load(host: String, path: String, stage: String): Request {
                    val url = "http://$host:$port$path?$stage"
                    view.owner.load(WebContent.Url(url))
                    withTimeout(10_000) {
                        while (!onFxThread {
                            view.state.loadingState == LoadingState.Finished &&
                                view.state.lastLoadedUrl == url && view.state.pageTitle == stage
                        }) delay(10)
                    }
                    return assertNotNull(requests.poll(), "No HTTP request for $url").also {
                        assertEquals("$host:$port", it.authority)
                        assertEquals(path, it.rawPath)
                        assertEquals(0, requests.size, "Unexpected duplicate request for $url")
                    }
                }

                suspend fun compare(host: String, path: String, stage: String, expected: Map<Pair<String, String>, Int>) {
                    val url = "http://$host:$port$path?$stage"
                    val wire = load(host, path, stage).cookies
                    assertEquals(expected, wire, "JavaFX Cookie headers received for $url")
                    assertEquals(wire, manager.getCookies(url).counts(), "Library cookie reads for $url")
                }

                assertEquals(emptyMap(), load(ownerHost, "/", "seed").cookies)
                val secureUrl = "https://$ownerHost:$port/"
                manager.setCookie(secureUrl, Cookie("secure", "yes", path = "/", isSecure = true))
                assertEquals("yes", manager.getCookies(secureUrl).single { it.name == "secure" }.value)

                val shared = mapOf(("domain" to "shared") to 1)
                val root = shared + mapOf(("host" to "only") to 1, ("scope" to "same") to 1, ("expiry" to "live") to 1)
                val nested = root + mapOf(("scope" to "same") to 2, ("scope" to "child") to 1)
                compare(ownerHost, "/", "root", root)
                compare(childHost, "/foo/child", "subdomain", shared)
                compare(ownerHost, "/foobar", "boundary", root)
                compare(ownerHost, "/foo/child", "nested", nested)
                // JavaFX selects cookies against URI.path. The server still receives the encoded path.
                compare(ownerHost, "/foo%2Fchild", "encoded", nested)
                assertEquals(root, load(ownerHost, "/", "expire").cookies)
                compare(ownerHost, "/", "expired", root - ("expiry" to "live"))
                assertSame(handler, java.net.CookieHandler.getDefault())
            } finally {
                server.stop(0)
            }
        }
    }

    private data class Request(
        val authority: String?,
        val rawPath: String,
        val cookies: Map<Pair<String, String>, Int>,
    )

    private fun List<Cookie>.counts() = groupingBy { it.name to it.value }.eachCount()
}
