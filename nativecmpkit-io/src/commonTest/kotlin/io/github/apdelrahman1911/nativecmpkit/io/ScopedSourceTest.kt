package io.github.apdelrahman1911.nativecmpkit.io

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.RawSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class ScopedSourceTest {
    @Test
    fun eachStreamKeepsItsOwnAccessFromOpenThroughReadAndClosesOnce() {
        val first = Fixture()
        val second = Fixture()
        val one = first.open()
        val two = second.open()

        one.use { assertEquals(1L, it.readAtMostTo(Buffer(), 1)) }
        one.close()
        assertFailsWith<IllegalStateException> { one.readAtMostTo(Buffer(), 1) }
        assertEquals(listOf("acquire", "open", "read", "stream close", "scope close"), first.events)
        assertEquals(listOf("acquire", "open"), second.events)

        two.use { assertEquals(1L, it.readAtMostTo(Buffer(), 1)) }
        assertEquals(first.events, second.events)
    }

    @Test
    fun openFailureReleasesAccessAndPreservesCleanupFailure() {
        val fixture = Fixture()
        val failure = IOException("open failed")
        val releaseFailure = IOException("release failed")
        fixture.releaseFailure = releaseFailure
        assertSame(failure, assertFailsWith<IOException> { fixture.open(openFailure = failure) })
        assertEquals(listOf("acquire", "open", "scope close"), fixture.events)
        assertEquals(listOf(releaseFailure), failure.suppressedExceptions)
    }

    @Test
    fun streamCloseFailureReleasesAccessAndPreservesCleanupFailure() {
        val fixture = Fixture()
        val failure = IOException("close failed")
        val releaseFailure = IOException("release failed")
        fixture.releaseFailure = releaseFailure
        val source = fixture.open(closeFailure = failure)
        assertSame(failure, assertFailsWith<IOException> { source.close() })
        source.close()
        assertEquals(listOf("acquire", "open", "stream close", "scope close"), fixture.events)
        assertEquals(listOf(releaseFailure), failure.suppressedExceptions)
    }

    @Test
    fun cancellationClosesTheStreamBeforeReleasingAccess() = runTest {
        val fixture = Fixture()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            fixture.open().use { source ->
                assertEquals(1L, source.readAtMostTo(Buffer(), 1))
                awaitCancellation()
            }
        }
        assertEquals(listOf("acquire", "open", "read"), fixture.events)
        job.cancelAndJoin()
        assertEquals(listOf("acquire", "open", "read", "stream close", "scope close"), fixture.events)
    }

    private class Fixture {
        val events = mutableListOf<String>()
        var releaseFailure: IOException? = null

        fun open(openFailure: IOException? = null, closeFailure: IOException? = null): RawSource {
            events += "acquire"
            val access = AutoCloseable {
                events += "scope close"
                releaseFailure?.let { throw it }
            }
            return openScopedSource(access) {
                events += "open"
                openFailure?.let { throw it }
                object : RawSource {
                    override fun readAtMostTo(sink: Buffer, byteCount: Long): Long {
                        events += "read"
                        sink.writeByte(1)
                        return 1
                    }

                    override fun close() {
                        events += "stream close"
                        closeFailure?.let { throw it }
                    }
                }
            }
        }
    }
}
