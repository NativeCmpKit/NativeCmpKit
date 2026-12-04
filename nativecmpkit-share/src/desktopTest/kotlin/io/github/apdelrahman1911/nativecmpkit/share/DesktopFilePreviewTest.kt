@file:OptIn(io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi::class)

package io.github.apdelrahman1911.nativecmpkit.share

import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import io.github.apdelrahman1911.nativecmpkit.share.platform.createCacheDirectoryAlias
import io.github.apdelrahman1911.nativecmpkit.share.platform.grantForeignCacheWrites
import io.github.apdelrahman1911.nativecmpkit.share.platform.privateCacheTestDirectory
import org.junit.Assume.assumeTrue
import java.awt.GraphicsEnvironment
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.READ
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
import kotlin.test.assertFailsWith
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
        assumeTrue(Files.getFileStore(directory.toPath()).supportsFileAttributeView("posix"))

        val fifo = File(directory, "pipe.txt")
        val create = ProcessBuilder("mkfifo", fifo.path).start()
        assertTrue(create.waitFor(5, TimeUnit.SECONDS))
        assertEquals(0, create.exitValue())
        // A blocking FIFO open has no writer and must never stall the test worker.
        val preview = FutureTask {
            val source = directory.toPath().toRealPath().resolve(fifo.name)
            assertFailsWith<IllegalArgumentException> {
                withPosixPreviewSource(source) { _, _ -> error("Unexpected source") }
            }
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

    @Test fun posixFallbackAcquiresRegularFileThroughProtectedAncestors() = withDirectory { directory, _ ->
        val parent = directory.toPath().toRealPath()
        assumeTrue(Files.getFileStore(parent).supportsFileAttributeView("posix"))
        val source = Files.writeString(parent.resolve("report.txt"), "fixture")
        withPosixPreviewSource(source) { channel, name ->
            assertEquals(source.fileName, name)
            assertContentEquals("fixture".encodeToByteArray(), Channels.newInputStream(channel).readAllBytes())
        }
    }

    @Test fun posixFallbackRejectsLinksAndNonDirectoriesBeforeOpening() = withDirectory { directory, _ ->
        val parent = directory.toPath().toRealPath()
        assumeTrue(Files.getFileStore(parent).supportsFileAttributeView("posix"))
        val source = Files.writeString(parent.resolve("report.txt"), "fixture")
        val sourceLink = Files.createSymbolicLink(parent.resolve("alias.txt"), source)
        val child = Files.createDirectory(parent.resolve("child"))
        val parentLink = Files.createSymbolicLink(parent.resolve("alias-dir"), child)
        for (path in listOf(sourceLink, parentLink.resolve(source.fileName))) {
            assertFailsWith<UnsupportedOperationException> {
                withPosixPreviewSource(path) { _, _ -> error("Unexpected source") }
            }
        }
        assertFailsWith<IllegalStateException> {
            withPosixPreviewSource(source.resolve("nested.txt")) { _, _ -> error("Unexpected source") }
        }
        assertFailsWith<IllegalArgumentException> {
            withPosixPreviewSource(child) { _, _ -> error("Unexpected source") }
        }
    }

    @Test fun posixFallbackRejectsForeignWritableIntermediateDirectories() = withDirectory { directory, _ ->
        val parent = directory.toPath().toRealPath()
        assumeTrue(Files.getFileStore(parent).supportsFileAttributeView("posix"))
        val shared = Files.createDirectory(parent.resolve("shared"))
        val nested = Files.createDirectory(shared.resolve("nested"))
        val source = Files.writeString(nested.resolve("report.txt"), "fixture")
        Files.setPosixFilePermissions(shared, PosixFilePermissions.fromString("rwxrwxrwx"))
        val failure = assertFailsWith<IllegalStateException> {
            withPosixPreviewSource(source) { _, _ -> error("Unexpected source") }
        }
        assertTrue(failure.message.orEmpty().contains("protected directory entries"))
    }

    @Test fun posixFallbackClosesChannelWhenSourceIdentityChangesDuringOpen() = withDirectory { directory, _ ->
        val parent = directory.toPath().toRealPath()
        assumeTrue(Files.getFileStore(parent).supportsFileAttributeView("posix"))
        val source = Files.writeString(parent.resolve("report.txt"), "fixture")
        val replacement = Files.writeString(parent.resolve("replacement.txt"), "replacement")
        lateinit var opened: FileChannel
        val failure = assertFailsWith<IOException> {
            withPosixPreviewSource(source, openSource = { path ->
                Files.move(replacement, path, REPLACE_EXISTING)
                FileChannel.open(path, READ, NOFOLLOW_LINKS).also { opened = it }
            }) { _, _ -> error("Unexpected source") }
        }
        assertEquals("The desktop preview source changed during acquisition", failure.message)
        assertFalse(opened.isOpen)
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

    @Test fun macOsAclAcceptsCleanAndDenyOnlyDirectories() {
        val path = Path.of("preview")
        val clean = "drwx------  2 owner staff 64 Dec 3 12:00 preview"
        val uuid = "ABCDEFAB-1111-2222-3333-444455556666"
        val deny = " 0: group:everyone deny delete"
        for (listing in listOf(
            clean,
            "drwx------@ 2 runner  staff  64 Dec  4 01:49 /private/var/folders/preview",
            "drwxrwxrwt  5 0  0  160 Jan 15  2025 /private/tmp",
            "${clean.replace("------ ", "------+ ")}\n$deny",
            "${clean.replace("------ ", "------@ ")}\n 0: group:everyone inherited deny delete,writeattr",
            "drwx------@ 2 _preview-runner  Preview Test Group  64 Sep 24  2025 /private/var/preview\n" +
                " 0: $uuid inherited deny delete,writeattr",
            "drwx------+	2 Preview Test User  20  64 Nov  1 08:01 /private/var/preview with spaces\n" +
                " 0: $uuid deny delete",
        )) {
            verifyMacOsPreviewDirectory(path) {
                assertEquals(path, it)
                listing
            }
        }
    }

    @Test fun macOsAclRejectsAllowEntriesAndUnverifiableListings() {
        val path = Path.of("preview")
        val header = "drwx------+  2 owner staff 64 Dec 3 12:00 preview"
        for (listing in listOf(
            "$header\n 0: user:attacker allow add_file,delete_child",
            "${header.replace('+', '@')}\n 0: user:attacker allow writeattr",
            "${header.replace('+', '@')}\n 0: ABCDEFAB-1111-2222-3333-444455556666 allow add_file",
            "${header.replace("+", "")}\n 0: user:attacker allow add_subdirectory",
            "$header\n 0: group:everyone deny delete\n 1: unrecognized ACL",
            "$header\n 0: group:everyone deny unknown_right",
            "$header\n 1: group:everyone deny delete",
            "$header\n",
            header.replaceFirst('d', '-'),
            header.replace("Dec 3 12:00", "Dec 3 unknown"),
            "drwx------ 2 owner    64 Dec 3 12:00 preview",
            "drwx------",
            "drwx------  2 owner staff",
            "",
            null,
        )) {
            assertFailsWith<IllegalStateException>(listing) { verifyMacOsPreviewDirectory(path) { listing } }
        }
    }

    @Test fun macOsAclQueryRejectsNonzeroExit() {
        assumeTrue("macOS ls integration", isMacOsPreviewHost())
        val parent = createTempDirectory("nativecmpkit-acl-")
        try {
            verifyMacOsPreviewDirectory(parent)
            assertFailsWith<IllegalStateException> { verifyMacOsPreviewDirectory(parent.resolve("absent")) }
        } finally {
            Files.delete(parent)
        }
    }

    @Test fun windowsSddlAcceptsLocalAppDataAndOwnerOnlyRoots() {
        val localData = windowsDescriptor("O:$previewUserSid" + "G:BAD:AI" +
            "(A;OICI;FA;;;SY)(A;OICI;FA;;;BA)(A;OICI;FA;;;$previewUserSid)")
        assertTrue(isProtectedWindowsPreviewSddl(localData))
        assertTrue(isProtectedWindowsPreviewSddl(localData, requireOwnerOnly = true))
        assertTrue(isProtectedWindowsPreviewSddl(windowsDescriptor("${previewDacl}(A;OICI;FA;;;$previewUserSid)"),
            requireOwnerOnly = true))
        val elevatedAdmin = windowsDescriptor("O:BAG:S-1-5-21-200-300-400-513D:PAI" +
            "(A;OICI;FA;;;SY)(A;OICI;FA;;;BA)(A;OICI;FA;;;$previewUserSid)")
        assertTrue(isProtectedWindowsPreviewSddl(elevatedAdmin, requireOwnerOnly = true))
        val elevatedWithForeignUser = windowsDescriptor("O:BAG:S-1-5-21-200-300-400-513D:PAI" +
            "(A;OICI;FA;;;BA)(A;OICI;FA;;;S-1-5-21-200-300-400-600)")
        assertFalse(isProtectedWindowsPreviewSddl(elevatedWithForeignUser, requireOwnerOnly = true))
        val localAdminAlias = WindowsPreviewDescriptor(
            sddl = "O:LAG:S-1-5-21-200-300-400-513D:AI(A;OICIID;FA;;;SY)(A;OICIID;FA;;;BA)(A;OICIID;FA;;;LA)",
            processSid = previewUserSid,
        )
        assertTrue(isProtectedWindowsPreviewSddl(localAdminAlias))
        assertTrue(isProtectedWindowsPreviewSddl(localAdminAlias, requireOwnerOnly = true))
        assertFalse(
            isProtectedWindowsPreviewSddl(
                localAdminAlias.copy(processSid = "S-1-5-21-200-300-400-1001"),
            ),
        )
    }

    @Test fun windowsSddlRejectsConditionalAndOtherUnsupportedAceTypes() {
        val baseline = "${previewDacl}(A;;FA;;;$previewUserSid)"
        assertFalse(isProtectedWindowsPreviewSddl(windowsDescriptor(
            "$baseline(XA;OICI;FA;;;WD;(Exists WIN://SYSAPPID))",
        )))
        for (type in listOf("ZA", "OA", "OD", "XD", "XU", "RA", "ZZ")) {
            // Reject unsupported ACEs even for a trusted trustee.
            assertFalse(isProtectedWindowsPreviewSddl(windowsDescriptor("$baseline($type;;FR;;;SY)")), type)
        }
    }

    @Test fun windowsSddlRejectsForeignWriteAndLimitsForeignReadToOrdinaryDirectories() {
        val baseline = "${previewDacl}(A;;FA;;;$previewUserSid)"
        for (rights in listOf(
            "FA", "GA", "GW", "SD", "WD", "WO", "CC", "DC", "WP", "SW", "FW", "KA", "GRGW",
            "0x1201bf", "0x00000002", "0x00000004", "0x00000010", "0x00000040", "0x00000100",
            "0x00010000", "0x00040000", "0x00080000", "0x10000000", "0x40000000", "0x02000000",
        )) {
            assertFalse(isProtectedWindowsPreviewSddl(windowsDescriptor("$baseline(A;;$rights;;;WD)")), rights)
        }
        for (rights in listOf("FR", "FX", "GRGXRC", "0x1200a9")) {
            val descriptor = windowsDescriptor("$baseline(A;;$rights;;;WD)")
            assertTrue(isProtectedWindowsPreviewSddl(descriptor), rights)
            assertFalse(isProtectedWindowsPreviewSddl(descriptor, requireOwnerOnly = true), rights)
        }
        val deny = windowsDescriptor("${previewDacl}(D;;GW;;;WD)(A;;FA;;;$previewUserSid)")
        assertTrue(isProtectedWindowsPreviewSddl(deny))
    }

    @Test fun windowsSddlRetainsPlainDefaultDriveRootGrantsOnlyOnTheAncestorRoot() {
        val baseline = "O:BAG:SYD:(A;OICI;FA;;;BA)(A;OICI;FA;;;SY)(A;OICI;GRGX;;;BU)(A;OICIIO;FA;;;CO)"
        val volume = windowsDescriptor("$baseline(A;CI;LC;;;BU)(A;CI;DC;;;BU)(A;;LC;;;AU)(A;OICIIO;0x1301bf;;;AU)S:AI(ML;;NW;;;HI)")
        assertTrue(isProtectedWindowsPreviewSddl(volume, protectCreation = false))
        assertFalse(isProtectedWindowsPreviewSddl(volume, protectCreation = true))
        for (ace in listOf(
            "(A;OICI;0x1301bf;;;AU)",
            "(A;;SD;;;BU)",
            "(XA;OICIIO;0x1301bf;;;AU;(Exists WIN://SYSAPPID))",
        )) {
            assertFalse(isProtectedWindowsPreviewSddl(windowsDescriptor(baseline + ace), protectCreation = false), ace)
        }
    }

    @Test fun windowsSddlRejectsMalformedDescriptorsAndFailedQueries() {
        for (sddl in listOf(
            "",
            "O:${previewUserSid}G:BA",
            "O:${previewUserSid}D:NO_ACCESS_CONTROL",
            "O:${previewUserSid}D:AINO_ACCESS_CONTROL(A;;FA;;;SY)",
            previewDacl,
            "O:D:(A;;FA;;;SY)",
            "O:WD D:(A;;FA;;;SY)",
            "O:WDG:BAD:(A;;FA;;;SY)",
            "O:S-1-5-21-200-300-400-600D:(A;;FA;;;SY)",
            "${previewDacl}(A;;FA;;;SY",
            "${previewDacl}(A;;FA;;;SY))",
            "${previewDacl}(A;;FA;;;SY)(XA;;FA;;;WD;(Exists WIN://SYSAPPID)",
            "${previewDacl}(A;;FA;;SY)",
            "${previewDacl}(A;;FA;;;SY;trailing)",
            "${previewDacl}(A;ZZ;FA;;;SY)",
            "${previewDacl}(A;;ZZ;;;SY)",
            "${previewDacl}(A;;FA;;;ZZ)",
            "${previewDacl}(A;;FA;bad-guid;;SY)",
        )) {
            assertFalse(isProtectedWindowsPreviewSddl(windowsDescriptor(sddl)), sddl)
        }
        val path = Path.of("preview")
        val good = windowsDescriptor("${previewDacl}(A;;FA;;;$previewUserSid)")
        verifyWindowsPreviewSddl(path, requireOwnerOnly = true) {
            assertEquals(path, it)
            good
        }
        for (descriptor in listOf(null, windowsDescriptor(""))) {
            assertFailsWith<IllegalStateException> { verifyWindowsPreviewSddl(path) { descriptor } }
        }
    }

    @Test fun windowsPowerShellQueriesLiteralPathAndDriveAncestors() {
        val path = Path.of("preview")
        assumeTrue("Windows PowerShell integration", isWindowsPreviewFileSystem(path))
        withDirectory { directory, _ ->
            val child = privateCacheTestDirectory("acl-[literal]'-", directory.toPath())
            verifyWindowsPreviewDirectories(child, requireProcessOwner = true)
            verifyWindowsPreviewSddl(child, requireOwnerOnly = true)
            assertFailsWith<IllegalStateException> { verifyWindowsPreviewSddl(child.resolve("absent")) }
        }
    }

    private val previewUserSid = "S-1-5-21-200-300-400-500"
    private val previewDacl = "O:${previewUserSid}G:BAD:PAI"

    private fun windowsDescriptor(sddl: String) = WindowsPreviewDescriptor(sddl, previewUserSid)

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
