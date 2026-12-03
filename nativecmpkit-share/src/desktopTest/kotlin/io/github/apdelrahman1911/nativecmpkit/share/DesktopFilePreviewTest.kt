@file:OptIn(io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi::class)

package io.github.apdelrahman1911.nativecmpkit.share

import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import java.awt.GraphicsEnvironment
import java.io.File
import java.io.IOException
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
        assertEquals(listOf(file), opened)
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
