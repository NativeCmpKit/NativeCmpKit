package io.github.apdelrahman1911.nativecmpkit.picker.coil

import coil3.key.Keyer
import coil3.request.Options
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import io.github.apdelrahman1911.nativecmpkit.io.getPath
import okio.FileSystem
import okio.Path.Companion.toPath

internal expect val localFileSystem: FileSystem?

/**
 * Opt-in Coil memory-cache keyer for regular files with known size and modification time.
 * Register with `components { add(KmpFileKeyer()) }` alongside [KmpFileFetcher.Factory].
 *
 * A size or timestamp change yields a new key. For writes that preserve both, provider-backed
 * content, or application-owned revisions, supply an explicit memory cache key or disable memory
 * caching. A missing/inaccessible path or unavailable metadata produces no key. A key neither
 * grants access nor evicts older keys. Coordinate file updates with requests, and run Coil's
 * request pipeline off the main thread as checking local file metadata can block.
 */
class KmpFileKeyer : Keyer<KmpFile> {
    override fun key(data: KmpFile, options: Options): String? {
        val fileSystem = localFileSystem ?: return null
        val path = data.getPath(options.context.toNativeCmpKitPlatformContext())?.toPath() ?: return null
        if (!path.isAbsolute) return null
        val metadata = try {
            fileSystem.metadataOrNull(path)
        } catch (_: Exception) {
            return null
        }
        if (metadata?.isRegularFile != true) return null
        val size = metadata.size ?: return null
        val modified = metadata.lastModifiedAtMillis ?: return null
        return "nativecmpkit:file:v1:${path.toString().length}:$path:$size:$modified"
    }
}
