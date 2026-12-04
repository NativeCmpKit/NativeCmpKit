package io.github.apdelrahman1911.nativecmpkit.ui.web

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import platform.Foundation.NSDate
import platform.Foundation.NSHTTPCookie
import platform.Foundation.NSHTTPCookieDomain
import platform.Foundation.NSHTTPCookieExpires
import platform.Foundation.NSHTTPCookieName
import platform.Foundation.NSHTTPCookiePath
import platform.Foundation.NSHTTPCookieSecure
import platform.Foundation.NSHTTPCookieValue
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSRunLoop
import platform.Foundation.NSThread
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.runUntilDate
import platform.Foundation.timeIntervalSince1970
import kotlin.math.abs
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Calls from Dispatchers.Default while the native test thread pumps the main run loop. */
class CookieManagerMainThreadTest {

    @BeforeTest
    fun requireMainTestThread() {
        check(NSThread.isMainThread) { "Cookie boundary tests require a main-thread native test runner" }
    }

    @Test
    fun storeBoundaryOracleAcceptsMainAndRejectsABackgroundCaller() {
        assertTrue(NSThread.isMainThread, "Kotlin/Native tests must start on the main thread")
        assertCookieStoreMainThread()

        val failure = runBackgroundPumping {
            assertFalse(NSThread.isMainThread, "Dispatchers.Default must run off the main thread")
            runCatching { assertCookieStoreMainThread() }.exceptionOrNull()
        }

        assertIs<IllegalStateException>(failure)
    }

    @Test
    fun defaultStoreBoundaryFailsBeforeResolvingWebKitOffMain() {
        val failure = runBackgroundPumping {
            assertFalse(NSThread.isMainThread, "The production boundary must be called off the main thread")
            runCatching {
                DefaultCookieStore().getAllCookies { _ -> /* must never be reached off main */ }
            }.exceptionOrNull()
        }

        assertIs<IllegalStateException>(failure)
    }

    @Test
    fun backgroundCallIsConfinedToMainAndRestoresTheCaller() {
        val store = FakeCookieStore()
        val manager = CookieManager(store)
        val url = "https://$COOKIE_DOMAIN/"

        val cookies = runBackgroundPumping {
            assertFalse(NSThread.isMainThread, "The caller must begin off the main thread")

            val result = manager.getCookies(url)
            assertFalse(NSThread.isMainThread, "A public call must resume on the caller dispatcher")
            result
        }

        assertTrue(cookies.isEmpty())
        assertEquals(1, store.getAllCalls, "The store read must run exactly once on the main boundary")
    }

    @Test
    fun requestScopeRetainsDuplicateNamesAndExcludesNonmatchingNativeCookies() {
        val hostOnly = nativeCookie("scope", "root", "/")
        val domain = nativeCookie("scope", "domain", "/foo", domain = ".$COOKIE_DOMAIN")
        val secure = nativeCookie("scope", "secure", "/foo/child", secure = true)
        val privatePath = nativeCookie("scope", "private", "/private")
        assertEquals(COOKIE_DOMAIN, hostOnly.domain)
        assertEquals(".$COOKIE_DOMAIN", domain.domain)
        assertTrue(secure.isSecure())
        val store = FakeCookieStore().apply { cookies += listOf(hostOnly, domain, secure, privatePath) }
        val manager = CookieManager(store)

        runBackgroundPumping {
            suspend fun values(url: String) = manager.getCookies(url).map { it.value }.sorted()
            val host = "https://$COOKIE_DOMAIN"
            assertEquals(listOf("domain", "root"), values("$host/foo"))
            assertEquals(listOf("domain", "root", "secure"), values("$host/foo/child/page"))
            assertEquals(listOf("root"), values("$host/foobar"))
            assertEquals(listOf("root"), values("$host/foo%2Fchild/page"))
            assertEquals(listOf("private", "root"), values("$host/private"))
            assertEquals(listOf("root"), values("$host/public"))
            assertEquals(listOf("domain", "root"), values("http://$COOKIE_DOMAIN/foo/child"))
            assertEquals(listOf("domain"), values("https://sub.$COOKIE_DOMAIN/foo/child"))
            assertEquals(emptyList(), values("https://other-$COOKIE_DOMAIN/foo/child"))
        }
    }

    @Test
    fun expiryIsExclusiveAtTheTimeTheStoreReadCompletes() {
        val expiry = kotlin.math.floor(NSDate().timeIntervalSince1970) + 86_400.0
        val native = nativeCookie("expiry", "value", "/", expiry = expiry)
        assertEquals(expiry, native.expiresDate?.timeIntervalSince1970)
        val store = FakeCookieStore().apply { add(native) }
        var readTime = expiry - 1.0
        val manager = CookieManager(store) { readTime }
        val url = "https://$COOKIE_DOMAIN/"
        assertEquals("expiry", runBackgroundPumping { manager.getCookies(url) }.single().name)

        store.holdGetCompletion = true
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val pending = scope.async { manager.getCookies(url) }
            pumpMainRunLoop(2.0) { store.getAllCalls == 2 }
            assertEquals(2, store.getAllCalls)
            readTime = expiry
            store.completePendingGet()
            assertTrue(awaitPumping(pending, 2.0).isEmpty())
        } finally {
            scope.cancel()
        }

        store.holdGetCompletion = false
        readTime = expiry + 1.0
        assertTrue(runBackgroundPumping { manager.getCookies(url) }.isEmpty())
    }

    @Test
    fun earlyCancellationBeforeMainRunLoopPumpingNeverRegistersFakeStoreWork() {
        val store = FakeCookieStore()
        val manager = CookieManager(store)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val call = scope.async {
                manager.setCookie(
                    url = "https://$COOKIE_DOMAIN/",
                    cookie = Cookie(
                        name = "nativecmpkit_pending_${uniqueToken()}",
                        value = "value",
                        domain = COOKIE_DOMAIN,
                        path = "/pending",
                    ),
                )
            }
            call.cancel()

            pumpMainRunLoop(2.0) { call.isCompleted }
            assertTrue(call.isCompleted, "A cancelled pre-dispatch call must complete")
            assertTrue(call.isCancelled)
            assertEquals(0, store.setCalls, "Cancellation before main runs must not reach the store")
            assertTrue(store.cookies.isEmpty())
        } finally {
            scope.cancel()
            pumpMainRunLoop(0.1) { false }
        }
    }

    @Test
    fun cancellationBeforeTheCallStartsNeverRegistersStoreWork() {
        val store = FakeCookieStore()
        val manager = CookieManager(store)

        runBackgroundPumping {
            assertFalse(NSThread.isMainThread, "The caller must begin off the main thread")
            val call = launch(start = CoroutineStart.LAZY) {
                manager.setCookie(
                    url = "https://$COOKIE_DOMAIN/",
                    cookie = Cookie(
                        name = "nativecmpkit_lazy_${uniqueToken()}",
                        value = "value",
                        domain = COOKIE_DOMAIN,
                        path = "/lazy",
                    ),
                )
            }
            call.cancel()
            call.join()

            assertTrue(call.isCancelled)
        }

        assertEquals(0, store.setCalls, "A never-started call must not reach the store")
        assertTrue(store.cookies.isEmpty())
    }

    @Test
    fun foundationCookieFieldsRoundTripThroughFakeBoundaryWithoutChangingOtherFakeEntries() {
        val store = FakeCookieStore()
        val foreign = nativeCookie(
            name = "foreign_${uniqueToken()}",
            value = "foreign",
            path = "/foreign",
        )
        store.add(foreign)

        val token = uniqueToken()
        val name = "nativecmpkit_$token"
        val value = "value_$token"
        val path = "/nativecmpkit/$token"
        val url = "https://$COOKIE_DOMAIN$path"
        val expiresAt = ((NSDate().timeIntervalSince1970 + 3600.0) * 1000.0).toLong()

        val cookies = runBackgroundPumping {
            val manager = CookieManager(store)
            assertFalse(NSThread.isMainThread, "The caller must begin off the main thread")

            manager.setCookie(
                url = url,
                cookie = Cookie(
                    name = name,
                    value = value,
                    domain = COOKIE_DOMAIN,
                    path = path,
                    expiresDate = expiresAt,
                    isSecure = true,
                ),
            )
            val result = manager.getCookies(url)
            assertFalse(NSThread.isMainThread, "A public call must resume on the caller dispatcher")
            result
        }

        val owned = cookies.filter { it.name == name }
        assertEquals(1, owned.size, "Exactly one owned cookie must round-trip")
        val cookie = owned.single()
        assertEquals(name, cookie.name)
        assertEquals(value, cookie.value)
        assertTrue(
            cookie.domain == COOKIE_DOMAIN || cookie.domain == ".$COOKIE_DOMAIN",
            "The domain must round-trip for the owned host",
        )
        assertEquals(path, cookie.path)
        val actualExpiry = assertNotNull(cookie.expiresDate, "The expiry must round-trip")
        assertTrue(
            abs(actualExpiry - expiresAt) <= 1_000,
            "The expiry must stay within one second of the requested time",
        )
        assertTrue(cookie.isSecure, "The secure attribute must round-trip")
        // HttpOnly is intentionally outside this fake-boundary oracle: Foundation's raw
        // property acceptance and actual WebKit persistence require native verification.

        assertEquals(1, store.setCalls)
        assertTrue(store.cookies.any { it.sameIdentity(foreign) }, "The isolated foreign entry must remain")
        assertEquals(2, store.cookies.size, "The round-trip must not create or remove extra entries")
    }

    @Test
    fun removeAllCookiesDeletesEveryIsolatedFakeEntryExactlyOnce() {
        // The fake is isolated: the shared default WK store is never opened and no
        // foreign cookie is removed. Real-store removal stays a hosted-only criterion.
        val store = FakeCookieStore()
        store.add(nativeCookie(name = "first_${uniqueToken()}", value = "one", path = "/one"))
        store.add(nativeCookie(name = "second_${uniqueToken()}", value = "two", path = "/two"))
        val manager = CookieManager(store)

        runBackgroundPumping {
            assertFalse(NSThread.isMainThread, "The caller must begin off the main thread")
            manager.removeAllCookies()
            assertFalse(NSThread.isMainThread, "A public call must resume on the caller dispatcher")
        }

        assertEquals(2, store.deleteCalls, "Each isolated fake entry must be deleted exactly once")
        assertTrue(store.cookies.isEmpty())
    }

    @Test
    fun lateFakeSetCallbacksAfterCancellationDoNotRestartStoreWork() {
        val store = FakeCookieStore().apply { holdSetCompletion = true }
        val manager = CookieManager(store)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val call = scope.async {
                manager.setCookie(
                    url = "https://$COOKIE_DOMAIN/",
                    cookie = Cookie(
                        name = "nativecmpkit_late_${uniqueToken()}",
                        value = "value",
                        domain = COOKIE_DOMAIN,
                        path = "/late",
                    ),
                )
            }

            pumpMainRunLoop(2.0) { store.setCalls == 1 }
            assertEquals(1, store.setCalls, "The set must register before cancellation")

            call.cancel()
            pumpMainRunLoop(2.0) { call.isCompleted }
            assertTrue(call.isCompleted, "Cancellation must complete the caller")
            assertTrue(call.isCancelled)

            // The native operation cannot be cancelled; deliver its completion after
            // cancellation and require the guard to ignore the inactive continuation.
            store.completePendingSet(times = 2)
            pumpMainRunLoop(0.1) { false }
            assertEquals(1, store.setCalls, "A late callback must not register another operation")
        } finally {
            scope.cancel()
            pumpMainRunLoop(0.1) { false }
        }
    }

    @Test
    fun duplicateFakeSetCompletionsResumeTheCallerOnlyOnce() {
        val store = FakeCookieStore().apply { holdSetCompletion = true }
        val manager = CookieManager(store)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val call = scope.async {
                manager.setCookie(
                    "https://$COOKIE_DOMAIN/",
                    Cookie(name = "duplicate_${uniqueToken()}", value = "one", domain = COOKIE_DOMAIN),
                )
            }
            pumpMainRunLoop(2.0) { store.setCalls == 1 }
            assertEquals(1, store.setCalls)
            // The first completion resumes an active continuation. Repeating it would throw
            // an already-resumed error without the continuation guard in the production seam.
            store.completePendingSet(times = 2)
            assertEquals(Unit, awaitPumping(call, 2.0))
            assertFalse(call.isCancelled)
            assertEquals(1, store.setCalls)
        } finally {
            scope.cancel()
            pumpMainRunLoop(0.1) { false }
        }
    }

    @Test
    fun cancelledFakeReadIgnoresLateDuplicateCompletions() {
        val store = FakeCookieStore().apply { holdGetCompletion = true }
        store.add(nativeCookie("read_${uniqueToken()}", "one", "/"))
        val manager = CookieManager(store)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val call = scope.async { manager.getCookies("https://$COOKIE_DOMAIN/") }
            pumpMainRunLoop(2.0) { store.getAllCalls == 1 }
            assertEquals(1, store.getAllCalls)
            call.cancel()
            pumpMainRunLoop(2.0) { call.isCompleted }
            assertTrue(call.isCompleted)
            assertTrue(call.isCancelled)
            store.completePendingGet(times = 2)
            pumpMainRunLoop(0.1) { false }
            assertEquals(1, store.getAllCalls)
            assertEquals(0, store.deleteCalls)
            assertEquals(1, store.cookies.size)
        } finally {
            scope.cancel()
            pumpMainRunLoop(0.1) { false }
        }
    }

    @Test
    fun cancelledFakeRemovalStopsBeforeTheNextDeleteRegistration() {
        val store = FakeCookieStore().apply { holdDeleteCompletion = true }
        store.add(nativeCookie("first_${uniqueToken()}", "one", "/one"))
        store.add(nativeCookie("second_${uniqueToken()}", "two", "/two"))
        val manager = CookieManager(store)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val call = scope.async { manager.removeAllCookies() }
            pumpMainRunLoop(2.0) { store.deleteCalls == 1 }
            assertEquals(1, store.getAllCalls)
            assertEquals(1, store.deleteCalls)
            // Registration already mutated the fake store. Cancellation must not claim
            // rollback; it stops the loop before registering the second delete.
            assertEquals(1, store.cookies.size)
            call.cancel()
            pumpMainRunLoop(2.0) { call.isCompleted }
            assertTrue(call.isCompleted)
            assertTrue(call.isCancelled)
            store.completePendingDelete(times = 2)
            pumpMainRunLoop(0.1) { false }
            assertEquals(1, store.deleteCalls)
            assertEquals(1, store.cookies.size)
        } finally {
            scope.cancel()
            pumpMainRunLoop(0.1) { false }
        }
    }

}

private const val COOKIE_DOMAIN = "nativecmpkit-cookie.test"

private fun nativeCookie(
    name: String,
    value: String,
    path: String,
    domain: String = COOKIE_DOMAIN,
    secure: Boolean = false,
    expiry: Double? = null,
): NSHTTPCookie = checkNotNull(
    NSHTTPCookie.cookieWithProperties(
        mutableMapOf<Any?, Any?>(
            NSHTTPCookieName to name,
            NSHTTPCookieValue to value,
            NSHTTPCookieDomain to domain,
            NSHTTPCookiePath to path,
        ).apply {
            if (secure) put(NSHTTPCookieSecure, "TRUE")
            expiry?.let { put(NSHTTPCookieExpires, NSDate.dateWithTimeIntervalSince1970(it)) }
        },
    ),
) { "The test could not construct the native cookie it owns" }

private fun NSHTTPCookie.sameIdentity(other: NSHTTPCookie): Boolean =
    name == other.name && domain == other.domain && path == other.path

/**
 * Isolated in-memory boundary. Every method asserts the main dispatcher, so removing
 * `withContext(Dispatchers.Main)` from [CookieManager] fails these tests immediately.
 */
private class FakeCookieStore : CookieStore {
    val cookies = mutableListOf<NSHTTPCookie>()
    var setCalls = 0
    var getAllCalls = 0
    var deleteCalls = 0
    var holdSetCompletion = false
    var holdGetCompletion = false
    var holdDeleteCompletion = false

    private var pendingSetCompletion: (() -> Unit)? = null
    private var pendingGetCompletion: (() -> Unit)? = null
    private var pendingDeleteCompletion: (() -> Unit)? = null

    override fun setCookie(cookie: NSHTTPCookie, completion: () -> Unit) {
        check(NSThread.isMainThread) { "setCookie must run on the main boundary" }
        setCalls++
        cookies += cookie
        if (holdSetCompletion) {
            pendingSetCompletion = completion
        } else {
            completion()
        }
    }

    override fun getAllCookies(completion: (List<NSHTTPCookie>) -> Unit) {
        check(NSThread.isMainThread) { "getAllCookies must run on the main boundary" }
        getAllCalls++
        val snapshot = cookies.toList()
        if (holdGetCompletion) {
            pendingGetCompletion = { completion(snapshot) }
        } else {
            completion(snapshot)
        }
    }

    override fun deleteCookie(cookie: NSHTTPCookie, completion: () -> Unit) {
        check(NSThread.isMainThread) { "deleteCookie must run on the main boundary" }
        deleteCalls++
        val index = cookies.indexOfFirst { candidate -> candidate.sameIdentity(cookie) }
        check(index >= 0) { "Refuse deleting a cookie this fake store does not own" }
        cookies.removeAt(index)
        if (holdDeleteCompletion) {
            pendingDeleteCompletion = completion
        } else {
            completion()
        }
    }

    fun add(cookie: NSHTTPCookie) {
        check(NSThread.isMainThread) { "Fake setup must run on the main thread" }
        cookies += cookie
    }

    fun completePendingSet(times: Int = 1) {
        check(NSThread.isMainThread) { "The late completion must be delivered on the main thread" }
        val completion = checkNotNull(pendingSetCompletion) { "No set completion is pending" }
        pendingSetCompletion = null
        repeat(times) { completion() }
    }

    fun completePendingGet(times: Int = 1) {
        check(NSThread.isMainThread)
        val completion = checkNotNull(pendingGetCompletion)
        pendingGetCompletion = null
        repeat(times) { completion() }
    }

    fun completePendingDelete(times: Int = 1) {
        check(NSThread.isMainThread)
        val completion = checkNotNull(pendingDeleteCompletion)
        pendingDeleteCompletion = null
        repeat(times) { completion() }
    }
}

private fun uniqueToken(): String {
    val token = NSProcessInfo.processInfo.globallyUniqueString
        .lowercase()
        .filter { it.isLetterOrDigit() }
        .take(24)
    check(token.length >= 8) { "NSProcessInfo did not provide a unique cookie token" }
    return token
}

private fun <T> runBackgroundPumping(
    timeoutSeconds: Double = 20.0,
    block: suspend CoroutineScope.() -> T,
): T {
    check(NSThread.isMainThread) { "The bounded main run-loop pump requires the main thread" }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    return try {
        awaitPumping(scope.async(block = block), timeoutSeconds)
    } finally {
        scope.cancel()
        pumpMainRunLoop(0.1) { false }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun <T> awaitPumping(deferred: Deferred<T>, timeoutSeconds: Double): T {
    check(NSThread.isMainThread) { "The bounded main run-loop pump requires the main thread" }
    val deadline = NSProcessInfo.processInfo.systemUptime + timeoutSeconds
    while (!deferred.isCompleted && NSProcessInfo.processInfo.systemUptime < deadline) {
        NSRunLoop.currentRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.005))
    }
    if (!deferred.isCompleted) {
        deferred.cancel()
        pumpMainRunLoop(0.25) { deferred.isCompleted }
        error("Timed out after ${timeoutSeconds}s awaiting owned background cookie work")
    }
    // Completion is established above, so reading the result never blocks the main thread.
    return deferred.getCompleted()
}

private fun pumpMainRunLoop(seconds: Double, until: () -> Boolean = { false }) {
    check(NSThread.isMainThread) { "The bounded main run-loop pump requires the main thread" }
    val deadline = NSProcessInfo.processInfo.systemUptime + seconds
    while (!until() && NSProcessInfo.processInfo.systemUptime < deadline) {
        NSRunLoop.currentRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.005))
    }
}
