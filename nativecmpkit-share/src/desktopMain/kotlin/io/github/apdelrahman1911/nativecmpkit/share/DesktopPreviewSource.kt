package io.github.apdelrahman1911.nativecmpkit.share

import java.io.IOException
import java.nio.channels.SeekableByteChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.OpenOption
import java.nio.file.Path
import java.nio.file.SecureDirectoryStream
import java.nio.file.StandardOpenOption.READ
import java.nio.file.attribute.BasicFileAttributeView
import java.nio.file.attribute.BasicFileAttributes

private val macOsRootSymlinks = setOf("var", "tmp", "etc")
private val noFollowRead: Set<OpenOption> = setOf(READ, NOFOLLOW_LINKS)

internal fun <T> withDesktopPreviewSource(path: Path, action: (SeekableByteChannel, Path) -> T): T {
    val absolute = resolveMacOsRootLink(path.toAbsolutePath().normalize())
    require(absolute.nameCount > 0) { "The preview source must be a file" }

    Files.newDirectoryStream(absolute.root).use { root ->
        if (root is SecureDirectoryStream<Path>) {
            return withSecurePreviewSource(root, absolute, action)
        }
    }

    // The Windows provider supports a no-follow final open but has no handle-relative
    // directory traversal. Check the ancestors on both sides of acquisition.
    val before = readPreviewPathAttributes(absolute)
    val sourceName = absolute.toRealPath(NOFOLLOW_LINKS).fileName
    return Files.newByteChannel(absolute, noFollowRead).use { source ->
        checkPreviewIdentity(before, readPreviewPathAttributes(absolute))
        action(source, sourceName)
    }
}

private fun resolveMacOsRootLink(path: Path): Path {
    val isMacOs = System.getProperty("os.name").orEmpty().contains("mac", ignoreCase = true)
    if (!isMacOs || path.nameCount <= 1 || path.getName(0).toString() !in macOsRootSymlinks) return path

    val prefix = path.root.resolve(path.getName(0))
    if (!Files.isSymbolicLink(prefix)) return path

    val expected = path.root.resolve("private").resolve(path.getName(0))
    val destination = prefix.parent.resolve(Files.readSymbolicLink(prefix)).normalize()
    rejectPreviewLink(destination != expected)
    return destination.resolve(path.subpath(1, path.nameCount))
}

private fun <T> withSecurePreviewSource(
    root: SecureDirectoryStream<Path>,
    path: Path,
    action: (SeekableByteChannel, Path) -> T,
): T {
    var directory = root
    try {
        for (name in path.parent) {
            val previous = directory
            val attributes = directory.getFileAttributeView(name, BasicFileAttributeView::class.java, NOFOLLOW_LINKS)
            rejectPreviewLink(attributes.readAttributes().isSymbolicLink)
            directory = directory.newDirectoryStream(name, NOFOLLOW_LINKS)
            if (previous !== root) previous.close()
        }

        val name = path.fileName
        val view = directory.getFileAttributeView(name, BasicFileAttributeView::class.java, NOFOLLOW_LINKS)
        val before = view.readAttributes()
        requirePreviewFile(before)
        return directory.newByteChannel(name, noFollowRead).use { source ->
            checkPreviewIdentity(before, view.readAttributes())
            action(source, name)
        }
    } finally {
        if (directory !== root) directory.close()
    }
}

private fun readPreviewPathAttributes(path: Path): BasicFileAttributes {
    var current = path.root
    for (component in path.parent) {
        current = current.resolve(component)
        val attributes = Files.readAttributes(current, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
        rejectPreviewLink(attributes.isSymbolicLink || attributes.isOther)
        require(attributes.isDirectory) { "A preview source ancestor must be a directory" }
    }
    return Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS).also(::requirePreviewFile)
}

private fun requirePreviewFile(attributes: BasicFileAttributes) {
    rejectPreviewLink(attributes.isSymbolicLink)
    require(attributes.isRegularFile) { "The preview source must be a regular file" }
}

private fun checkPreviewIdentity(before: BasicFileAttributes, after: BasicFileAttributes) {
    requirePreviewFile(after)
    val originalKey = before.fileKey()
    // Windows does not expose a file key through BasicFileAttributes.
    val metadataChanged = originalKey == null && (
        before.creationTime() != after.creationTime() ||
            before.lastModifiedTime() != after.lastModifiedTime() ||
            before.size() != after.size()
        )
    if (originalKey != after.fileKey() || metadataChanged) {
        throw IOException("The preview source changed during acquisition")
    }
}

private fun rejectPreviewLink(isLink: Boolean) {
    if (isLink) throw UnsupportedOperationException("The desktop file preview does not follow symbolic links")
}
