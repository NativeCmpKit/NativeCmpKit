@file:OptIn(io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi::class)

package io.github.apdelrahman1911.nativecmpkit.share

import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import java.awt.GraphicsEnvironment
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

class DesktopFilePreviewTest {
    @Test fun dispatchesReadableFileToConfiguredOpenerExactlyOnce() = withDirectory { directory ->
        val file = File(directory, "report.txt").apply { writeText("fixture") }
        val opened = mutableListOf<File>()
        val result = launchDesktopPreview(PreviewContent(KmpFile(file)), { true }) { opened += it }
        assertEquals(PreviewResult.Opened, result)
        assertEquals(listOf(file.canonicalFile), opened)
    }

    @Test fun onlyAllowsDocumentAndMediaExtensions() = withDirectory { directory ->
        val opened = mutableListOf<File>()
        for (name in listOf(
            "program.exe", "run.bat", "run.sh", "page.html", "image.svg", "README",
            "payload.exe.txt", "dropper.bat.pdf", "script.sh.txt", "page.html.txt", "script.py.txt",
        )) {
            val file = File(directory, name).apply { writeText("fixture") }
            assertIs<PreviewResult.Unsupported>(
                launchDesktopPreview(PreviewContent(KmpFile(file), mimeType = "text/plain"), { true }) { opened += it },
                name,
            )
        }
        assertEquals(emptyList(), opened)

        val allowed = listOf("report.PDF", "notes.txt", "photo.png", "report.2026.v1.pdf").map {
            File(directory, it).apply { writeText("fixture") }.canonicalFile
        }
        for (file in allowed) {
            assertEquals(PreviewResult.Opened, launchDesktopPreview(PreviewContent(KmpFile(file)), { true }) { opened += it })
        }
        assertEquals(allowed, opened)
    }

    @Test fun rejectsSymlinksAndParentTraversalPaths() = withDirectory { directory ->
        val realFile = File(directory, "report.txt").apply { writeText("fixture") }
        val subdir = File(directory, "sub").apply { mkdirs() }
        val traversal = File(subdir, "../report.txt")
        assertIs<PreviewResult.Unsupported>(
            launchDesktopPreview(PreviewContent(KmpFile(traversal)), { true }) { error("Traversal must not open") },
        )
        val linkPath = directory.toPath().resolve("alias.txt")
        Files.createSymbolicLink(linkPath, realFile.toPath())
        assertIs<PreviewResult.Unsupported>(
            launchDesktopPreview(PreviewContent(KmpFile(linkPath.toFile())), { true }) { error("Symlink must not open") },
        )
        val realDir = File(directory, "real").apply { mkdirs() }
        File(realDir, "nested.txt").writeText("fixture")
        val linkedDir = directory.toPath().resolve("aliasDir")
        Files.createSymbolicLink(linkedDir, realDir.toPath())
        assertIs<PreviewResult.Unsupported>(
            launchDesktopPreview(PreviewContent(KmpFile(linkedDir.resolve("nested.txt").toFile())), { true }) {
                error("Symlinked parent directory must not open")
            },
        )
    }

    @Test fun missingFilesDirectoriesAndInvalidMimeNeverReachOpener() = withDirectory { directory ->
        val file = File(directory, "report.txt").apply { writeText("fixture") }
        val invalid = listOf(
            PreviewContent(KmpFile(File(directory, "missing.txt"))),
            PreviewContent(KmpFile(directory)),
            PreviewContent(KmpFile(file), mimeType = "text/plain; charset=utf-8"),
        )
        invalid.forEach { content ->
            assertIs<PreviewResult.Error>(launchDesktopPreview(content, { true }) { error("Unexpected viewer") })
        }
    }

    @Test fun unavailableOpenerReturnsUnsupported() = withDirectory { directory ->
        val file = File(directory, "report.txt").apply { writeText("fixture") }
        assertIs<PreviewResult.Unsupported>(
            launchDesktopPreview(PreviewContent(KmpFile(file)), { false }) { error("Unexpected viewer") },
        )
    }

    @Test fun actualHeadlessEnvironmentDoesNotOpenViewer() = withDirectory { directory ->
        val file = File(directory, "report.txt").apply { writeText("fixture") }
        if (GraphicsEnvironment.isHeadless()) {
            assertIs<PreviewResult.Unsupported>(
                launchDesktopPreview(PreviewContent(KmpFile(file)), open = { error("Unexpected viewer") }),
            )
        } else {
            // A GUI test runner can still exercise the opener's runtime unsupported path.
            assertIs<PreviewResult.Unsupported>(
                launchDesktopPreview(PreviewContent(KmpFile(file)), { true }) { throw UnsupportedOperationException() },
            )
        }
    }

    @Test fun openerFailureRetainsCause() = withDirectory { directory ->
        val file = File(directory, "report.txt").apply { writeText("fixture") }
        val failure = IOException("no file association")
        val result = launchDesktopPreview(PreviewContent(KmpFile(file)), { true }) { throw failure }
        assertSame(failure, assertIs<PreviewResult.Error>(result).cause)
    }

    private fun withDirectory(action: (File) -> Unit) {
        val directory = createTempDirectory("nativecmpkit-preview-").toFile()
        try {
            action(directory)
        } finally {
            directory.deleteRecursively()
        }
    }
}
