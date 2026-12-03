// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
package io.github.apdelrahman1911.nativecmpkit.io

import io.github.apdelrahman1911.nativecmpkit.core.InternalNativeCmpKitApi
import io.github.apdelrahman1911.nativecmpkit.core.PlatformContext
import kotlinx.io.RawSource
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/** The returned stream owns its security-scope lease until close, including failure/cancellation cleanup. */
@OptIn(InternalNativeCmpKitApi::class)
actual suspend fun KmpFile.source(context: PlatformContext): RawSource {
    val path = requireFilePath(context)
    return openIosFileSource(path, url.acquireSecurityScopedAccess())
}

internal fun openIosFileSource(path: String, access: AutoCloseable): RawSource =
    openScopedSource(access) { SystemFileSystem.source(Path(path)) }
