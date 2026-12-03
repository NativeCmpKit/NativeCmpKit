@file:OptIn(io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi::class)

package io.github.apdelrahman1911.nativecmpkit.share

import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import io.github.apdelrahman1911.nativecmpkit.share.platform.createCacheDirectoryAlias
import io.github.apdelrahman1911.nativecmpkit.share.platform.grantForeignCacheWrites
import io.github.apdelrahman1911.nativecmpkit.share.platform.privateCacheTestDirectory
import java.awt.GraphicsEnvironment
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.attribute.AclEntry
import java.nio.file.attribute.AclEntryFlag.INHERIT_ONLY
import java.nio.file.attribute.AclEntryPermission
import java.nio.file.attribute.AclEntryType
import java.nio.file.attribute.AclFileAttributeView
import java.nio.file.attribute.PosixFilePermissions
import java.nio.file.attribute.UserPrincipal
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DesktopFilePreviewTest {
    @Test fun dispatchesPrivateStagedCopyToConfiguredOpenerExactlyOnce() = withDirectory { directory, staging ->
        val bytes = ByteArray(140_000) { it.toByte() }
        val file = File(directory, "report.TxT").apply { writeBytes(bytes) }
        val opened = mutableListOf<File>()
        val result = launchDesktopPreview(PreviewContent(KmpFile(file)), { true }, { staging }) { opened += it }

        assertEquals(PreviewResult.Opened, result)
        val staged = opened.single()
        assertNotEquals(file.canonicalFile, staged)
        assertEquals(directory.canonicalFile, staged.parentFile.parentFile)
        assertTrue(staged.parentFile.name.startsWith("nativecmpkit-preview-"))
        assertEquals("TxT", staged.extension)
        assertContentEquals(bytes, staged.readBytes())

        val path = staged.toPath()
        if (Files.getFileStore(path).supportsFileAttributeView("posix")) {
            assertEquals(PosixFilePermissions.fromString("rwx------"), Files.getPosixFilePermissions(path.parent))
            assertEquals(PosixFilePermissions.fromString("rw-------"), Files.getPosixFilePermissions(path))
        } else {
            for (privatePath in listOf(path.parent, path)) {
                val owner = Files.getOwner(privatePath)
                val acl = Files.getFileAttributeView(privatePath, AclFileAttributeView::class.java).acl
                assertEquals(setOf(owner), acl.filter { it.type() == AclEntryType.ALLOW }.map { it.principal() }.toSet())
            }
        }
    }

    @Test fun replacingOriginalBeforeViewerReadsKeepsStagedBytes() = withDirectory { directory, staging ->
        val file = File(directory, "report.txt").apply { writeText("fixture") }
        val replacement = File(directory, "replacement.txt").apply { writeText("replacement") }
        val opened = mutableListOf<File>()

        val result = launchDesktopPreview(PreviewContent(KmpFile(file)), { true }, { staging }) { staged ->
            // Windows can restrict replacement of an open file even when the viewer receives a separate copy.
            if (Files.getFileStore(file.toPath()).supportsFileAttributeView("posix")) {
                Files.move(replacement.toPath(), file.toPath(), REPLACE_EXISTING)
            } else {
                file.writeText(replacement.readText())
            }
            opened += staged
            assertEquals("fixture", staged.readText())
        }

        assertEquals(PreviewResult.Opened, result)
        assertEquals("fixture", opened.single().readText())
        assertEquals("replacement", file.readText())
    }

    @Test fun replacingSourceParentAfterAcquisitionKeepsOpenedSource() = withDirectory { directory, staging ->
        if (!Files.getFileStore(directory.toPath()).supportsFileAttributeView("posix")) return@withDirectory

        val sourceDirectory = File(directory, "source").apply { mkdir() }
        val file = File(sourceDirectory, "report.txt").apply { writeText("fixture") }
        val replacement = File(directory, "replacement").apply { mkdir() }
        File(replacement, file.name).writeText("replacement")
        val opened = mutableListOf<File>()

        val result = launchDesktopPreview(
            PreviewContent(KmpFile(file)),
            isAvailable = {
                Files.move(sourceDirectory.toPath(), directory.toPath().resolve("old-source"))
                Files.createSymbolicLink(sourceDirectory.toPath(), replacement.toPath())
                true
            },
            staging = { staging },
        ) { opened += it }

        assertEquals(PreviewResult.Opened, result)
        assertEquals("fixture", opened.single().readText())
        assertEquals("replacement", file.readText())
    }

    @Test fun onlyAllowsDocumentAndMediaExtensions() = withDirectory { directory, staging ->
        for (name in listOf(
            "program.exe", "run.bat", "run.sh", "page.html", "image.svg", "README", "report.xyz",
            "payload.exe.txt", "dropper.bat.pdf", "script.sh.txt", "page.html.txt", "script.py.txt",
        )) {
            val file = File(directory, name).apply { writeText("fixture") }
            assertIs<PreviewResult.Unsupported>(
                launchWithoutStaging(PreviewContent(KmpFile(file), mimeType = "text/plain")),
                name,
            )
        }
        assertNoStagedDirectory(directory)

        val opened = mutableListOf<File>()
        val allowed = listOf("report.PDF", "notes.txt", "photo.png", "report.2026.v1.pdf").map {
            File(directory, it).apply { writeText(it) }
        }
        for (file in allowed) {
            assertEquals(
                PreviewResult.Opened,
                launchDesktopPreview(PreviewContent(KmpFile(file)), { true }, { staging }) { opened += it },
            )
        }
        assertEquals(allowed.map { it.extension }, opened.map { it.extension })
        assertEquals(allowed.map { it.readText() }, opened.map { it.readText() })
    }

    @Test fun rejectsSymlinksAndParentTraversalPaths() = withDirectory { directory, _ ->
        val realFile = File(directory, "report.txt").apply { writeText("fixture") }
        val subdir = File(directory, "sub").apply { mkdirs() }
        val traversal = File(subdir, "../report.txt")
        assertIs<PreviewResult.Unsupported>(launchWithoutStaging(PreviewContent(KmpFile(traversal))))

        val linkPath = directory.toPath().resolve("alias.txt")
        Files.createSymbolicLink(linkPath, realFile.toPath())
        assertIs<PreviewResult.Unsupported>(launchWithoutStaging(PreviewContent(KmpFile(linkPath.toFile()))))

        val realDir = File(directory, "real").apply { mkdirs() }
        File(realDir, "nested.txt").writeText("fixture")
        val linkedDir = directory.toPath().resolve("aliasDir")
        createCacheDirectoryAlias(linkedDir, realDir.toPath())
        assertIs<PreviewResult.Unsupported>(
            launchWithoutStaging(PreviewContent(KmpFile(linkedDir.resolve("nested.txt").toFile()))),
        )
        assertNoStagedDirectory(directory)
    }

    @Test fun missingFilesDirectoriesAndInvalidMimeNeverReachOpener() = withDirectory { directory, _ ->
        val file = File(directory, "report.txt").apply { writeText("fixture") }
        val targetDirectory = File(directory, "directory.txt").apply { mkdir() }
        val invalid = listOf(
            PreviewContent(KmpFile(File(directory, "missing.txt"))),
            PreviewContent(KmpFile(targetDirectory)),
            PreviewContent(KmpFile(file), mimeType = "text/plain; charset=utf-8"),
        )
        invalid.forEach { content ->
            assertIs<PreviewResult.Error>(launchWithoutStaging(content))
        }
        assertNoStagedDirectory(directory)
    }

    @Test fun namedPipeIsRejectedBeforeOpening() = withDirectory { directory, _ ->
        if (!System.getProperty("os.name").startsWith("Linux")) return@withDirectory

        val fifo = File(directory, "pipe.txt")
        val create = ProcessBuilder("mkfifo", fifo.path).start()
        assertTrue(create.waitFor(5, TimeUnit.SECONDS))
        assertEquals(0, create.exitValue())
        // A blocking FIFO open has no writer and must never stall the test worker.
        val preview = FutureTask {
            listOf(fifo, File(fifo, "nested.txt")).map {
                launchWithoutStaging(PreviewContent(KmpFile(it)))
            }
        }
        val worker = Thread(preview, "preview-fifo-test").apply { isDaemon = true }
        worker.start()
        try {
            preview.get(5, TimeUnit.SECONDS).forEach { assertIs<PreviewResult.Error>(it) }
        } finally {
            preview.cancel(true)
        }
        assertNoStagedDirectory(directory)
    }

    @Test fun replaceableSourceParentIsRejectedBeforeAcquisition() = withDirectory { directory, _ ->
        if (!Files.getFileStore(directory.toPath()).supportsFileAttributeView("posix")) return@withDirectory

        val shared = Files.createDirectory(directory.toPath().resolve("shared-source"))
        Files.setPosixFilePermissions(shared, PosixFilePermissions.fromString("rwxrwxrwx"))
        val file = shared.resolve("report.txt").toFile().apply { writeText("fixture") }
        assertIs<PreviewResult.Error>(launchWithoutStaging(PreviewContent(KmpFile(file))))
    }

    @Test fun unavailableOpenerReturnsUnsupported() = withDirectory { directory, _ ->
        val file = File(directory, "report.txt").apply { writeText("fixture") }
        assertIs<PreviewResult.Unsupported>(launchWithoutStaging(PreviewContent(KmpFile(file)), { false }))
        assertNoStagedDirectory(directory)
    }

    @Test fun actualHeadlessEnvironmentDoesNotOpenViewer() = withDirectory { directory, staging ->
        val file = File(directory, "report.txt").apply { writeText("fixture") }
        if (GraphicsEnvironment.isHeadless()) {
            assertIs<PreviewResult.Unsupported>(
                launchDesktopPreview(
                    PreviewContent(KmpFile(file)),
                    staging = { throw AssertionError("Unexpected staging") },
                    open = { throw AssertionError("Unexpected viewer") },
                ),
            )
        } else {
            // A GUI test runner can still exercise the opener's runtime unsupported path.
            assertIs<PreviewResult.Unsupported>(
                launchDesktopPreview(PreviewContent(KmpFile(file)), { true }, { staging }) {
                    throw UnsupportedOperationException()
                },
            )
        }
    }

    @Test fun openerFailureRetainsCauseAndDeletesStagedCopy() = withDirectory { directory, staging ->
        val file = File(directory, "report.txt").apply { writeText("fixture") }
        val failure = IOException("no file association")
        val opened = mutableListOf<File>()
        val result = launchDesktopPreview(PreviewContent(KmpFile(file)), { true }, { staging }) {
            opened += it
            assertTrue(it.isFile)
            throw failure
        }
        assertSame(failure, assertIs<PreviewResult.Error>(result).cause)
        assertFalse(opened.single().exists())
        assertEquals("fixture", file.readText())
    }

    @Test fun retentionPrunesOldestCopies() = withDirectory { directory, staging ->
        val file = File(directory, "report.txt").apply { writeText("fixture") }
        val opened = mutableListOf<File>()
        repeat(RETAINED_DESKTOP_PREVIEWS + 2) { index ->
            file.writeText("fixture $index")
            assertEquals(
                PreviewResult.Opened,
                launchDesktopPreview(PreviewContent(KmpFile(file)), { true }, { staging }) { opened += it },
            )
        }

        assertTrue(opened.take(2).none { it.exists() })
        assertEquals(opened.drop(2).toSet(), opened.last().parentFile.listFiles()?.toSet())
        assertEquals("fixture ${opened.lastIndex}", opened.last().readText())
        staging.close()
        assertFalse(opened.last().parentFile.exists())
    }

    @Test fun oversizedSourceFailsBeforeCreatingPreviewDirectory() = withDirectory { directory, staging ->
        val file = File(directory, "oversized.txt")
        RandomAccessFile(file, "rw").use { it.setLength(MAX_DESKTOP_PREVIEW_BYTES + 1) }
        assertIs<PreviewResult.Error>(
            launchDesktopPreview(PreviewContent(KmpFile(file)), { true }, { staging }) {
                throw AssertionError("Unexpected viewer")
            },
        )
        assertNoStagedDirectory(directory)
    }

    @Test fun parentWithForeignWritePermissionsCannotHostStagedPreview() = withDirectory { directory, _ ->
        val tempParent = privateCacheTestDirectory("shared-temp-", directory.toPath())
        grantForeignCacheWrites(tempParent)
        val file = File(directory, "report.txt").apply { writeText("fixture") }
        DesktopPreviewStaging(tempParent).use { staging ->
            val failure = assertIs<PreviewResult.Error>(
                launchDesktopPreview(PreviewContent(KmpFile(file)), { true }, { staging }) {
                    throw AssertionError("Unexpected viewer")
                },
            )
            val expected = if (Files.getFileStore(tempParent).supportsFileAttributeView("posix")) {
                "protected directory entries"
            } else {
                "ACL grants mutation"
            }
            assertTrue(failure.cause?.message.orEmpty().contains(expected), failure.toString())
        }
        assertNoStagedDirectory(tempParent.toFile())
    }

    @Test fun windowsAclPolicyRejectsForeignCreationAndReplacementGrants() {
        val owner = UserPrincipal { "owner" }
        val system = UserPrincipal { "system" }
        val other = UserPrincipal { "other" }
        val trusted = setOf(owner, system)
        fun allow(principal: UserPrincipal, vararg permissions: AclEntryPermission): AclEntry =
            AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(principal)
                .setPermissions(*permissions).build()

        val baseline = listOf(
            allow(owner, AclEntryPermission.DELETE_CHILD),
            allow(system, AclEntryPermission.WRITE_ACL),
            allow(other, AclEntryPermission.READ_DATA),
        )
        assertTrue(isProtectedWindowsPreviewAcl(baseline, trusted, protectCreation = true))
        assertFalse(isProtectedWindowsPreviewAcl(emptyList(), trusted, protectCreation = true))
        for (permission in listOf(
            AclEntryPermission.WRITE_DATA,
            AclEntryPermission.APPEND_DATA,
            AclEntryPermission.DELETE_CHILD,
            AclEntryPermission.DELETE,
            AclEntryPermission.WRITE_ACL,
            AclEntryPermission.WRITE_OWNER,
        )) {
            assertFalse(
                isProtectedWindowsPreviewAcl(baseline + allow(other, permission), trusted, protectCreation = true),
                permission.name,
            )
        }
        val inheritedOnly = AclEntry.newBuilder(allow(other, AclEntryPermission.DELETE_CHILD))
            .setFlags(INHERIT_ONLY).build()
        assertFalse(isProtectedWindowsPreviewAcl(baseline + inheritedOnly, trusted, protectCreation = true))
        assertTrue(isProtectedWindowsPreviewAcl(baseline + inheritedOnly, trusted, protectCreation = false))
    }

    private fun launchWithoutStaging(content: PreviewContent, isAvailable: () -> Boolean = { true }): PreviewResult =
        launchDesktopPreview(
            content,
            isAvailable,
            staging = { throw AssertionError("Unexpected staging") },
            open = { throw AssertionError("Unexpected viewer") },
        )

    private fun assertNoStagedDirectory(directory: File) {
        assertTrue(directory.listFiles().orEmpty().none { it.name.startsWith("nativecmpkit-preview-") })
    }

    private fun withDirectory(action: (File, DesktopPreviewStaging) -> Unit) {
        val directory = if (System.getProperty("os.name").startsWith("Windows")) {
            val localData = Path.of(System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"))
            privateCacheTestDirectory("nativecmpkit-preview-test-", localData)
        } else {
            createTempDirectory("nativecmpkit-preview-test-")
        }
        try {
            DesktopPreviewStaging(directory).use { action(directory.toFile(), it) }
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}
