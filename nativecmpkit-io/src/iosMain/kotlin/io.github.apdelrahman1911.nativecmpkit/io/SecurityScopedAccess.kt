package io.github.apdelrahman1911.nativecmpkit.io

import io.github.apdelrahman1911.nativecmpkit.core.InternalNativeCmpKitApi
import platform.Foundation.NSURL
import kotlin.concurrent.AtomicInt

/** Owns only this call's successful start; closing never stops another owner's scope. */
@InternalNativeCmpKitApi
class SecurityScopedAccess internal constructor(
    start: () -> Boolean,
    private val stop: () -> Unit,
) : AutoCloseable {
    internal constructor(url: NSURL) : this(
        url::startAccessingSecurityScopedResource,
        url::stopAccessingSecurityScopedResource,
    )

    private val held = AtomicInt(if (start()) 1 else 0)

    override fun close() {
        if (held.compareAndSet(1, 0)) stop()
    }
}

/**
 * Starts a balanced scope. Local sandbox URLs may legitimately return false from Apple's
 * start call; opening/reading is still responsible for reporting inaccessible locations.
 * Close the lease after the last stream/native consumer, including cancellation paths.
 */
@InternalNativeCmpKitApi
fun NSURL.acquireSecurityScopedAccess(): SecurityScopedAccess = SecurityScopedAccess(this)
