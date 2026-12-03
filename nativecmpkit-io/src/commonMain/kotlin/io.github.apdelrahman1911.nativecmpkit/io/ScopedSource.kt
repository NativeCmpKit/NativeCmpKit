package io.github.apdelrahman1911.nativecmpkit.io

import kotlinx.io.Buffer
import kotlinx.io.RawSource

/** Keeps an acquired scope owned by the stream, including when opening or closing fails. */
internal fun openScopedSource(access: AutoCloseable, open: () -> RawSource): RawSource {
    val source = try {
        open()
    } catch (failure: Throwable) {
        closeAccess(access, failure)
        throw failure
    }
    return object : RawSource {
        private var closed = false

        override fun readAtMostTo(sink: Buffer, byteCount: Long): Long {
            check(!closed) { "closed" }
            return source.readAtMostTo(sink, byteCount)
        }

        override fun close() {
            if (closed) return
            closed = true
            access.use { source.close() }
        }
    }
}

private fun closeAccess(access: AutoCloseable, failure: Throwable) {
    try {
        access.close()
    } catch (cleanup: Throwable) {
        if (cleanup !== failure) failure.addSuppressed(cleanup)
    }
}
