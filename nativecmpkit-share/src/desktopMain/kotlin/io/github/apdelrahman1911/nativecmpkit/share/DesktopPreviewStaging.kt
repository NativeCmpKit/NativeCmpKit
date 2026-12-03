package io.github.apdelrahman1911.nativecmpkit.share

import io.github.apdelrahman1911.nativecmpkit.share.platform.privateShareAcl
import io.github.apdelrahman1911.nativecmpkit.share.platform.privateShareCreationAttribute
import io.github.apdelrahman1911.nativecmpkit.share.platform.shareProcessFileOwner
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.AclEntryType
import java.nio.file.attribute.AclFileAttributeView
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.PosixFilePermissions
import java.util.UUID

internal const val RETAINED_DESKTOP_PREVIEWS = 8
internal const val MAX_DESKTOP_PREVIEW_BYTES = 64L * 1024 * 1024

internal class DesktopPreviewStaging(
    private val tempParent: Path = Path.of(System.getProperty("java.io.tmpdir")),
) : AutoCloseable {
    private var directory: Path? = null
    private val retained = ArrayDeque<Path>()

    @Synchronized
    fun open(source: SeekableByteChannel, extension: String, open: (File) -> Unit) {
        require(source.size() <= MAX_DESKTOP_PREVIEW_BYTES) { "The desktop preview exceeds the 64 MiB copy limit" }

        val parent = directory ?: createDirectory().also { directory = it }
        val staged = parent.resolve("preview-${UUID.randomUUID()}.$extension")
        if (retained.size == RETAINED_DESKTOP_PREVIEWS) {
            Files.deleteIfExists(retained.first())
            retained.removeFirst()
        }

        val mode = "rw-------"
        val output = Files.newByteChannel(
            staged,
            setOf(CREATE_NEW, WRITE, NOFOLLOW_LINKS),
            privateShareCreationAttribute(parent, mode, directory = false),
        )
        try {
            output.use {
                secureFreshPath(staged, mode, directory = false)
                copyPreview(source, it)
            }
            open(staged.toFile())
            retained.addLast(staged)
        } catch (failure: Throwable) {
            deleteAfterFailure(staged, failure)
            throw failure
        }
    }

    @Synchronized
    override fun close() {
        // Some Windows viewers may still hold a file open during JVM shutdown.
        retained.removeAll { runCatching { Files.deleteIfExists(it) }.isSuccess }
        if (retained.isEmpty()) {
            directory?.let { Files.deleteIfExists(it) }
            directory = null
        }
    }

    private fun createDirectory(): Path {
        val parent = tempParent.toRealPath()
        verifyTempDirectory(parent)
        val mode = "rwx------"
        val path = Files.createTempDirectory(parent, "nativecmpkit-preview-", privateShareCreationAttribute(parent, mode))
        try {
            secureFreshPath(path, mode, directory = true)
            return path
        } catch (failure: Throwable) {
            deleteAfterFailure(path, failure)
            throw failure
        }
    }
}

private fun copyPreview(source: SeekableByteChannel, output: SeekableByteChannel) {
    val buffer = ByteBuffer.allocate(64 * 1024)
    var total = 0L
    while (true) {
        val count = source.read(buffer)
        if (count < 0) return
        total += count
        if (total > MAX_DESKTOP_PREVIEW_BYTES) throw IOException("The desktop preview exceeds the 64 MiB copy limit")
        buffer.flip()
        while (buffer.hasRemaining()) output.write(buffer)
        buffer.clear()
    }
}

private fun verifyTempDirectory(parent: Path) {
    if (!Files.getFileStore(parent).supportsFileAttributeView("posix")) return

    // An owner-only child can still be renamed in a writable, non-sticky parent.
    // Allow the usual system-owned sticky temp directory and verify its ancestry.
    val systemOwner = Files.getOwner(parent.root, NOFOLLOW_LINKS)
    var current = parent.root
    for (component in parent) {
        current = current.resolve(component)
        val attributes = Files.readAttributes(current, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
        val owner = Files.getOwner(current, NOFOLLOW_LINKS)
        val mode = Files.getAttribute(current, "unix:mode", NOFOLLOW_LINKS) as Int
        val writableByOthers = mode and 0b000_010_010 != 0
        val sticky = mode and 0b001_000_000_000 != 0
        check(attributes.isDirectory && (owner == systemOwner || owner == shareProcessFileOwner) &&
            (!writableByOthers || sticky)) {
            "The desktop preview staging directory requires protected temp directory ancestry"
        }
    }
}

private fun secureFreshPath(path: Path, mode: String, directory: Boolean) {
    check(Files.getOwner(path, NOFOLLOW_LINKS) == shareProcessFileOwner) {
        "The desktop preview staging path belongs to another filesystem owner"
    }
    if (Files.getFileStore(path).supportsFileAttributeView("posix")) {
        check(Files.getPosixFilePermissions(path, NOFOLLOW_LINKS) == PosixFilePermissions.fromString(mode)) {
            "The desktop preview staging path must have owner-only permissions"
        }
    } else {
        val view = Files.getFileAttributeView(path, AclFileAttributeView::class.java, NOFOLLOW_LINKS)
            ?: throw UnsupportedOperationException("The desktop preview staging filesystem has no verifiable ACL")
        // Windows creation attributes may inherit ACEs. Harden the fresh entry before writing any data.
        view.acl = privateShareAcl(directory)
        check(view.acl.none { it.type() == AclEntryType.ALLOW && it.principal() != shareProcessFileOwner }) {
            "The desktop preview staging ACL must grant access only to the owner"
        }
    }
}

private fun deleteAfterFailure(path: Path, failure: Throwable) {
    try {
        Files.deleteIfExists(path)
    } catch (cleanup: Exception) {
        failure.addSuppressed(cleanup)
    }
}
