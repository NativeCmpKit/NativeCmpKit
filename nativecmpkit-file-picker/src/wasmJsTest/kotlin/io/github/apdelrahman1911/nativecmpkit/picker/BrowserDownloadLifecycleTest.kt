@file:OptIn(ExperimentalWasmJsInterop::class)

package io.github.apdelrahman1911.nativecmpkit.picker

import kotlinx.browser.document
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.test.*

/** Native browser URL/DOM checks. The tri-engine compiled probe separately verifies an OS download. */
class BrowserDownloadLifecycleTest {
    @Test fun saturationPreservesAll32UrlsAndOnlyExplicitCleanupAllowsAnotherDownload() {
        val fixture = SavePickerFixture("unsupported")
        val timers = BrowserTimeoutSpy()
        try {
            val blob = createBlob(byteArrayOf(1, 0, -1), "application/octet-stream")
            repeat(32) { triggerDownload(blob, "capacity-$it.bin") }
            assertEquals(32, fixture.downloadClicks)
            assertEquals(0, fixture.revocations, "Do not evict a URL still owned by a pending download")
            assertFailsWith<IllegalStateException> { triggerDownload(blob, "overflow.bin") }
            assertEquals(32, timers.timerCount)
            assertEquals(32, fixture.downloadClicks)
            assertEquals(0, fixture.revocations)
            assertTrue(timers.fireCallback(0))
            assertTrue(timers.fireCallback(0))
            assertEquals(1, fixture.revocations)
            triggerDownload(blob, "recovered.bin")
            assertEquals(33, fixture.downloadClicks)
            assertEquals(33, timers.timerCount)
            assertEquals(1, fixture.revocations)
            repeat(33) { assertTrue(timers.fireCallback(it)); assertTrue(timers.fireCallback(it)) }
            assertEquals(33, fixture.revocations)
            assertEquals(0, document.querySelectorAll("a[download][href^='blob:']").length)
        } finally { try { timers.close() } finally { fixture.close() } }
    }

    @Test fun nativeAnchorDispatchFailureRemovesAnchorRevokesOnceAndNeverConsumesCapacity() {
        val fixture = SavePickerFixture("click-failure")
        val timers = BrowserTimeoutSpy()
        try {
            repeat(40) {
                assertFails { triggerDownload(createBlob(byteArrayOf(1), "application/octet-stream"), "failed.bin") }
                assertEquals(it + 1, fixture.downloadClicks)
                assertEquals(it + 1, fixture.revocations)
                assertEquals(0, document.querySelectorAll("a[download][href^='blob:']").length)
            }
            repeat(40) { assertTrue(timers.fireCallback(it)); assertTrue(timers.fireCallback(it)) }
            assertEquals(40, fixture.revocations)
        } finally { try { timers.close() } finally { fixture.close() } }
    }

    @Test fun largeNativeBlobReadRetainsLengthAndDigestAfterItsUrlIsReleased() = runTest {
        withContext(Dispatchers.Default) {
            val size = 3 * 1024 * 1024 + 17
            val bytes = ByteArray(size) { ((it * 37 + 11) % 251).toByte() }
            val result = CompletableDeferred<Pair<Int, String>>()
            var release: () -> Unit = {}
            var url: String? = null
            try {
                triggerDownload(createBlob(bytes, "application/octet-stream"), "integrity.bin",
                    schedule = { release = it }, click = { url = it.href })
                // Begin a real native read before release, digest its completed bytes AFTER release.
                readAndDigestOwnedUrl(assertNotNull(url), { release() }) { length, digest ->
                    result.complete(length to digest)
                }
                val (length, digest) = withTimeout(10_000) { result.await() }
                assertEquals(size, length)
                assertEquals("cdd90a813c673876197776ccfcdebcd0eff5b3089e9102bc7c2c78372154e94f", digest)
            } finally { release() }
        }
    }
}

private fun readAndDigestOwnedUrl(url: String, release: () -> Unit, done: (Int, String) -> Unit): Unit = js(
    """{
        fetch(url).then(function(response) {
            if (!response.ok) throw new Error('Owned Blob could not be read');
            return response.arrayBuffer();
        }).then(function(buffer) {
            release();
            return crypto.subtle.digest('SHA-256', buffer).then(function(digest) {
                var hex = Array.prototype.map.call(new Uint8Array(digest), function(value) {
                    return ('0' + value.toString(16)).slice(-2);
                }).join('');
                done(buffer.byteLength, hex);
            });
        }).catch(function(error) { done(-1, String(error)); });
    }""",
)
