package io.github.apdelrahman1911.nativecmpkit.share

import io.github.apdelrahman1911.nativecmpkit.share.platform.shareProcessFileOwner
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.SeekableByteChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.OpenOption
import java.nio.file.Path
import java.nio.file.SecureDirectoryStream
import java.nio.file.StandardOpenOption.READ
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFileAttributes
import java.nio.file.attribute.PosixFilePermission.GROUP_WRITE
import java.nio.file.attribute.PosixFilePermission.OTHERS_WRITE
import java.nio.file.attribute.UserPrincipal

private val macOsRootSymlinks = setOf("var", "tmp", "etc")
private val noFollowRead: Set<OpenOption> = setOf(READ, NOFOLLOW_LINKS)

internal fun <T> withDesktopPreviewSource(path: Path, action: (SeekableByteChannel, Path) -> T): T {
    val absolute = resolvePreviewMacOsRootLink(path.toAbsolutePath().normalize())
    require(absolute.nameCount > 0) { "The preview source must be a file" }

    if (isWindowsPreviewFileSystem(absolute)) {
        verifyWindowsPreviewDirectories(absolute.parent)
        val attributes = Files.readAttributes(absolute, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
        requirePreviewFile(attributes)
        verifyWindowsPreviewAcl(absolute, protectCreation = true)
        // Do not resolve an unchecked DOS short name before inspecting the path.
        val sourceName = absolute.toRealPath(NOFOLLOW_LINKS).fileName
        return FileChannel.open(absolute, noFollowRead).use { action(checkedPreviewChannel(it), sourceName) }
    }

    return Files.newDirectoryStream(absolute.root).use { root ->
        when {
            root is SecureDirectoryStream<Path> -> {
                val trustedOwners = setOf(root.previewAttributes().owner(), shareProcessFileOwner)
                withSecurePreviewSource(root, absolute, trustedOwners, action)
            }
            isMacOsPreviewHost() -> withPosixPreviewSource(absolute, action = action)
            else -> throw UnsupportedOperationException("The desktop preview requires secure directory traversal")
        }
    }
}

// macOS providers can lack SecureDirectoryStream. Protect the entire pathname
// against replacement by other principals before opening it by name.
internal fun <T> withPosixPreviewSource(
    absolute: Path,
    openSource: (Path) -> FileChannel = { FileChannel.open(it, noFollowRead) },
    action: (SeekableByteChannel, Path) -> T,
): T {
    val parent = absolute.parent
    val trustedOwners = trustedPosixPreviewOwners(parent)
    val parentAttributes = readProtectedPosixPreviewDirectory(parent, trustedOwners)
    val before = Files.readAttributes(absolute, PosixFileAttributes::class.java, NOFOLLOW_LINKS)
    requirePreviewFile(before)
    verifyPosixPreviewEntry(parent, parentAttributes, before.owner(), trustedOwners)
    val fileKey = before.fileKey() ?: throw IOException("The desktop preview requires verifiable file identity")

    return openSource(absolute).use { source ->
        val after = Files.readAttributes(absolute, PosixFileAttributes::class.java, NOFOLLOW_LINKS)
        requirePreviewFile(after)
        if (after.fileKey() != fileKey || absolute.toRealPath() != absolute) {
            throw IOException("The desktop preview source changed during acquisition")
        }
        action(checkedPreviewChannel(source), absolute.fileName)
    }
}

internal fun trustedPosixPreviewOwners(path: Path): Set<UserPrincipal> =
    setOf(Files.getOwner(path.root, NOFOLLOW_LINKS), shareProcessFileOwner)

internal fun readProtectedPosixPreviewDirectory(
    directory: Path,
    trustedOwners: Set<UserPrincipal>,
): PosixFileAttributes {
    var current = directory.root
    var attributes = Files.readAttributes(current, PosixFileAttributes::class.java, NOFOLLOW_LINKS)
    for (component in directory) {
        val child = current.resolve(component)
        val childAttributes = Files.readAttributes(child, PosixFileAttributes::class.java, NOFOLLOW_LINKS)
        rejectPreviewLink(childAttributes.isSymbolicLink)
        check(childAttributes.isDirectory) { "A desktop preview ancestor must be a directory" }
        verifyPosixPreviewEntry(current, attributes, childAttributes.owner(), trustedOwners)
        current = child
        attributes = childAttributes
    }
    return attributes
}

internal fun resolvePreviewMacOsRootLink(path: Path): Path {
    if (!isMacOsPreviewHost() || path.nameCount == 0 || path.getName(0).toString() !in macOsRootSymlinks) return path

    val prefix = path.root.resolve(path.getName(0))
    if (!Files.isSymbolicLink(prefix)) return path

    val expected = path.root.resolve("private").resolve(path.getName(0))
    val destination = prefix.parent.resolve(Files.readSymbolicLink(prefix)).normalize()
    rejectPreviewLink(destination != expected)
    return if (path.nameCount == 1) destination else destination.resolve(path.subpath(1, path.nameCount))
}

private fun <T> withSecurePreviewSource(
    root: SecureDirectoryStream<Path>,
    path: Path,
    trustedOwners: Set<UserPrincipal>,
    action: (SeekableByteChannel, Path) -> T,
): T {
    var directory = root
    var current = path.root
    try {
        for (name in path.parent) {
            val attributes = directory.previewAttributes(name)
            rejectPreviewLink(attributes.isSymbolicLink)
            require(attributes.isDirectory) { "A preview source ancestor must be a directory" }
            verifyPosixPreviewEntry(current, directory.previewAttributes(), attributes.owner(), trustedOwners)
            val previous = directory
            directory = directory.newDirectoryStream(name, NOFOLLOW_LINKS)
            current = current.resolve(name)
            if (previous !== root) previous.close()
        }

        val name = path.fileName
        val attributes = directory.previewAttributes(name)
        // Prevent a blocking open on an existing FIFO. The protected parent
        // prevents another principal from substituting a FIFO after this check.
        requirePreviewFile(attributes)
        verifyPosixPreviewEntry(current, directory.previewAttributes(), attributes.owner(), trustedOwners)
        return directory.newByteChannel(name, noFollowRead).use { action(checkedPreviewChannel(it), name) }
    } finally {
        if (directory !== root) directory.close()
    }
}

private fun SecureDirectoryStream<Path>.previewAttributes(name: Path? = null): PosixFileAttributes {
    val view = if (name == null) getFileAttributeView(PosixFileAttributeView::class.java)
    else getFileAttributeView(name, PosixFileAttributeView::class.java, NOFOLLOW_LINKS)
    return view?.readAttributes()
        ?: throw UnsupportedOperationException("The desktop preview requires verifiable POSIX ownership")
}

internal fun verifyPosixPreviewEntry(
    parent: Path,
    attributes: PosixFileAttributes,
    childOwner: UserPrincipal,
    trustedOwners: Set<UserPrincipal>,
) {
    check(attributes.isDirectory && attributes.owner() in trustedOwners) {
        "The desktop preview requires trusted directory owners"
    }
    if (isMacOsPreviewHost()) verifyMacOsPreviewDirectory(parent)
    if (GROUP_WRITE in attributes.permissions() || OTHERS_WRITE in attributes.permissions()) {
        // Public POSIX attributes omit the sticky bit. The parent pathname has
        // already been protected by the preceding iteration of the walk.
        val mode = Files.getAttribute(parent, "unix:mode", NOFOLLOW_LINKS) as Int
        val sticky = mode and 0b001_000_000_000 != 0
        check(sticky && childOwner in trustedOwners) {
            "The desktop preview requires protected directory entries"
        }
    }
}

private fun checkedPreviewChannel(source: SeekableByteChannel): FileChannel {
    // FileChannel has no fstat or file-key API in JDK 17. Regular-file type is
    // established in the protected namespace. Check readability and seeking on
    // the actual opened handle without treating either operation as a type test.
    if (source !is FileChannel) throw IOException("The desktop preview requires a file channel")
    source.read(ByteBuffer.allocate(1), 0)
    source.position(0)
    return source
}

private fun requirePreviewFile(attributes: BasicFileAttributes) {
    rejectPreviewLink(attributes.isSymbolicLink)
    require(attributes.isRegularFile) { "The preview source must be a regular file" }
}

private fun rejectPreviewLink(isLink: Boolean) {
    if (isLink) throw UnsupportedOperationException("The desktop file preview does not follow symbolic links")
}
