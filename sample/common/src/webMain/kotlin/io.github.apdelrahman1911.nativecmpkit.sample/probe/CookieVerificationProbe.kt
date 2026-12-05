@file:OptIn(kotlin.time.ExperimentalTime::class)

package io.github.apdelrahman1911.nativecmpkit.sample.probe

import io.github.apdelrahman1911.nativecmpkit.ui.web.Cookie
import io.github.apdelrahman1911.nativecmpkit.ui.web.CookieManager
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLElement
import kotlin.time.Clock

private const val CLIENT_COOKIE = "nc_session"
private const val EXPIRY_COOKIE = "nc_future"
private const val FOREIGN_COOKIE = "nc_foreign"
private const val DOMAIN_COOKIE = "nc_domain"
private const val SCOPED_COOKIE = "nativecmpkit_probe_scoped"
private const val PATH_A = "/scoped/path-a/"
private const val PATH_B = "/scoped/path-b/"

internal fun mountCookieProbe(root: HTMLElement) {
    val manager = CookieManager()
    val foreignManager = CookieManager()
    val domainManager = CookieManager()
    val scope = MainScope()
    val result = root.probeResult("probe-cookies-result")
    val buttons = mutableListOf<HTMLButtonElement>()

    fun cookieButton(
        action: String,
        label: String,
        run: suspend (CookieProbeRun) -> Unit,
    ) {
        buttons += root.probeButton("probe-cookies-$action", label) {
            val probe = CookieProbeRun(window.location.href)
            buttons.forEach { it.disabled = true }
            probe.publish(result, action, "running")
            scope.launch {
                try {
                    run(probe)
                    probe.publish(result, action, "done")
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    probe.publish(result, action, "error", failure)
                } finally {
                    buttons.forEach { it.disabled = false }
                }
            }
        }
    }

    cookieButton("run", "Run cookie checks") { probe ->
        val expiresDate = Clock.System.now().toEpochMilliseconds() + 300_000L
        val client = Cookie(CLIENT_COOKIE, "nativecmpkit_round_trip", path = "/", expiresDate = null)
        val expiring = Cookie(EXPIRY_COOKIE, "nativecmpkit_round_trip", path = "/", expiresDate = expiresDate)
        probe.step("beforeSet") { manager.snapshot(probe.url) }
        probe.step("setValid") { manager.setAndDescribe(probe.url, client) }
        probe.step("setFutureExpiry") { manager.setAndDescribe(probe.url, expiring) }
        probe.step("afterSet") { manager.snapshot(probe.url) }
        probe.step("setPastExpiry") { manager.setAndDescribe(probe.url, expiring.copy(expiresDate = 0)) }
        probe.step("afterPastExpiry") { manager.snapshot(probe.url) }
        probe.step("setMalformed") {
            manager.setAndDescribe(probe.url, client.copy(name = "nativecmpkit_probe_invalid;name"))
        }
        probe.step("setMalformedValue") {
            manager.setAndDescribe(probe.url, Cookie("nc_bad_val", "value; Secure", path = "/"))
        }
        probe.step("afterMalformedValue") { manager.snapshot(probe.url) }
        probe.step("setHttpOnly") {
            manager.setAndDescribe(probe.url, client.copy(name = "nativecmpkit_probe_http_only", isHttpOnly = true))
        }
        probe.step("removeAllCookies") {
            manager.removeAllCookies()
            null
        }
        probe.step("afterRemoveAll") { manager.snapshot(probe.url) }
        probe.step("foreignSeed") {
            foreignManager.setAndDescribe(probe.url, Cookie(FOREIGN_COOKIE, "keep_me", path = "/", expiresDate = expiresDate))
        }
        probe.step("restoreFutureExpiry") { manager.setAndDescribe(probe.url, expiring) }
        probe.step("beforeRemoveOwned") { manager.snapshot(probe.url) }
        probe.step("removeCookiesSetByThisManager") {
            manager.removeCookiesSetByThisManager()
            null
        }
        probe.step("afterRemoveOwned") { manager.snapshot(probe.url) }
    }

    cookieButton("clean-foreign", "Clean up the unrelated cookie") { probe ->
        probe.step("cleanForeign") {
            foreignManager.removeCookiesSetByThisManager()
            null
        }
    }

    cookieButton("read-path", "Read cookies at this path") { probe ->
        val otherPath = if (window.location.pathname == PATH_A) PATH_B else PATH_A
        probe.step("currentPath") { manager.snapshot(probe.url) }
        probe.step("otherPath") { manager.snapshot(window.location.origin + otherPath) }
        probe.step("otherOrigin") { manager.snapshot("https://nativecmpkit-probe.invalid" + window.location.pathname) }
    }

    cookieButton("seed-paths", "Seed path cookies") { probe ->
        // Retain short-lived host-only fixtures across real navigations to the two paths.
        val expiresDate = Clock.System.now().toEpochMilliseconds() + 300_000L
        val fixtureManager = CookieManager()
        probe.step("setPathA") {
            fixtureManager.setAndDescribe(probe.url, Cookie(SCOPED_COOKIE, "path-a", path = PATH_A, expiresDate = expiresDate))
        }
        probe.step("setPathB") {
            fixtureManager.setAndDescribe(probe.url, Cookie(SCOPED_COOKIE, "path-b", path = PATH_B, expiresDate = expiresDate))
        }
    }

    cookieButton("domain-seed", "Seed explicit domain cookie") { probe ->
        val host = window.location.hostname
        val domainCookie = Cookie(DOMAIN_COOKIE, "domain_shared", domain = host, path = "/", expiresDate = null)
        probe.step("setExplicitDomain") { domainManager.setAndDescribe(probe.url, domainCookie) }
        probe.step("setForeignDomain") {
            domainManager.setAndDescribe(
                probe.url,
                Cookie("nc_wrong_domain", "rejected", domain = "unrelated.nativecmpkit.test", path = "/"),
            )
        }
        probe.step("afterDomainSet") { domainManager.snapshot(probe.url) }
    }

    cookieButton("domain-read", "Read explicit domain cookie") { probe ->
        probe.step("subdomainSnapshot") { domainManager.snapshot(probe.url) }
    }

    cookieButton("domain-remove", "Remove explicit domain cookie") { probe ->
        val host = window.location.hostname
        val domainCookie = Cookie(DOMAIN_COOKIE, "domain_shared", domain = host, path = "/", expiresDate = null)
        probe.step("retrackDomain") { domainManager.setAndDescribe(probe.url, domainCookie) }
        probe.step("removeDomainOwned") {
            domainManager.removeCookiesSetByThisManager()
            null
        }
        probe.step("afterDomainRemove") { domainManager.snapshot(probe.url) }
    }

    result.publish(
        "status" to "ready",
        "scenario" to null,
        "url" to window.location.href,
        "steps" to emptyMap<String, Any?>(),
        "errorMessage" to null,
    )
}

private class CookieProbeRun(val url: String) {
    private val steps = linkedMapOf<String, Map<String, Any?>>()

    suspend fun step(name: String, operation: suspend () -> Any?) {
        steps[name] = try {
            mapOf("status" to "ok", "value" to operation())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            mapOf("status" to "error", "errorType" to failure::class.simpleName, "errorMessage" to failure.message)
        }
    }

    fun publish(result: HTMLElement, scenario: String, status: String, failure: Throwable? = null) {
        result.publish(
            "status" to status,
            "scenario" to scenario,
            "url" to url,
            "steps" to steps,
            "errorMessage" to failure?.message,
        )
    }
}

private suspend fun CookieManager.setAndDescribe(url: String, cookie: Cookie): Map<String, Any?> {
    setCookie(url, cookie)
    return cookie.metadata()
}

private suspend fun CookieManager.snapshot(url: String): Map<String, Any?> = mapOf(
    "url" to url,
    "cookies" to getCookies(url).map { it.metadata() },
    "documentCookie" to document.cookie,
)

private fun Cookie.metadata(): Map<String, Any?> = mapOf(
    "name" to name,
    "value" to value,
    "domain" to domain,
    "path" to path,
    "expiresDate" to expiresDate,
    "isSecure" to isSecure,
    "isHttpOnly" to isHttpOnly,
)
