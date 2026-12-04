@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package io.github.apdelrahman1911.nativecmpkit.sample.screens

import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import io.github.apdelrahman1911.nativecmpkit.io.source
import io.github.apdelrahman1911.nativecmpkit.picker.FileSaverEvent
import io.github.apdelrahman1911.nativecmpkit.sample.ui.theme.NativeCmpKitTheme
import io.github.apdelrahman1911.nativecmpkit.sample.utils.MAX_SAMPLE_IMAGE_BYTES
import io.github.apdelrahman1911.nativecmpkit.sample.utils.SampleImageWorkQueue
import io.github.apdelrahman1911.nativecmpkit.sample.utils.prepareSampleImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.io.Buffer
import kotlinx.io.RawSource
import java.awt.image.BufferedImage
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SampleFileSaverExportTest {
    @Test
    fun invalidSelectionsShowErrorsAndReleaseTheirInputs() = runComposeUiTest {
        val directory = createTempDirectory("sample-export-").toFile()
        try {
            val unreadable = "The image could not be read. Check file access and the 8 MiB limit."
            val cases = listOf(
                File(directory, "empty.png").apply { writeBytes(byteArrayOf()) } to "The selected image is empty.",
                File(directory, "corrupt.png").apply { writeBytes(byteArrayOf(1, 2, 3)) } to
                    "The image is corrupt or unsupported.",
                File(directory, "oversized.png").apply {
                    RandomAccessFile(this, "rw").use { it.setLength(MAX_SAMPLE_IMAGE_BYTES + 1L) }
                } to unreadable,
                File(directory, "wide.png").apply {
                    assertTrue(ImageIO.write(BufferedImage(4097, 1, BufferedImage.TYPE_INT_RGB), "png", this))
                } to "Choose an image with at most 4 million pixels and 4096 pixels per side.",
                File(directory, "revoked.png") to unreadable,
            )
            var selected = KmpFile(cases.first().first)
            val released = mutableListOf<KmpFile>()
            var saves = 0
            setContent {
                FileSaverScreen(
                    navigateBack = {},
                    rememberPick = { result -> { result(listOf(selected)) } },
                    rememberSave = { { _, _ -> saves++ } },
                    releaseInput = { released += it },
                )
            }

            for ((file, message) in cases) {
                runOnIdle { selected = KmpFile(file) }
                onNodeWithText("Choose Photo").performClick()
                waitUntilAtLeastOneExists(hasText(message), timeoutMillis = 5_000)
                onNodeWithText(message).assertIsDisplayed()
                onNodeWithText("Export Photo").assertIsNotEnabled()
                runOnIdle {
                    assertEquals(selected, released.last())
                    assertEquals(0, saves)
                    assertNoOpenFile(file)
                }
            }
            runOnIdle { assertEquals(cases.map { it.first }, released.map { it.file }) }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun rapidExportClicksLaunchOnceUntilTerminalFeedbackAndReusePreparedPng() = runComposeUiTest {
        val file = Files.createTempFile("sample-export-", ".png").toFile()
        try {
            assertTrue(ImageIO.write(BufferedImage(12, 8, BufferedImage.TYPE_INT_RGB), "png", file))
            val inputs = mutableListOf<ByteArray>()
            lateinit var terminal: (FileSaverEvent) -> Unit
            setContent {
                NativeCmpKitTheme {
                    FileSaverScreen(
                        navigateBack = {},
                        rememberPick = { result -> { result(listOf(KmpFile(file))) } },
                        rememberSave = { event ->
                            SideEffect { terminal = event }
                            val save: (ByteArray, String) -> Unit = { bytes, _ -> inputs += bytes }
                            save
                        },
                    )
                }
            }

            onNodeWithText("Choose Photo").performClick()
            waitUntilAtLeastOneExists(hasText("Ready to export"), timeoutMillis = 5_000)
            val button = onNodeWithText("Export Photo").assertIsEnabled()
            val click = button.fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
            runOnIdle {
                assertNoOpenFile(file)
                assertTrue(file.delete())
                repeat(10) { click() }
                assertEquals(1, inputs.size)
            }
            onNodeWithText("Export in progress…").assertIsNotEnabled()

            runOnIdle { terminal(FileSaverEvent.Cancelled) }
            onNodeWithText("Save cancelled").assertIsDisplayed()
            onNodeWithText("Export Photo").assertIsEnabled().performClick()
            runOnIdle {
                assertEquals(2, inputs.size)
                assertTrue(inputs[0] === inputs[1])
                val png = inputs.first().inputStream().use { ImageIO.read(it) }
                assertEquals(8, png.width)
                assertEquals(8, png.height)
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun leavingCompositionCancelsPreparationAndClosesItsStreamBeforeReleasingInput() = runComposeUiTest {
        val file = Files.createTempFile("sample-export-", ".png").toFile()
        try {
            file.writeBytes(byteArrayOf(1))
            val input = KmpFile(file)
            val visible = mutableStateOf(true)
            val released = mutableListOf<KmpFile>()
            lateinit var source: RawSource
            var opened = false
            var completed = false
            setContent {
                if (visible.value) {
                    FileSaverScreen(
                        navigateBack = { visible.value = false },
                        rememberPick = { result -> { result(listOf(input)) } },
                        rememberSave = { { _, _ -> error("The image is still preparing") } },
                        imageWork = SampleImageWorkQueue(Dispatchers.Unconfined),
                        prepareImage = { selected ->
                            selected.source().use {
                                source = it
                                assertEquals(1L, it.readAtMostTo(Buffer(), 1))
                                opened = true
                                awaitCancellation()
                            }
                        },
                        releaseInput = {
                            assertFails { source.readAtMostTo(Buffer(), 1) }
                            assertNoOpenFile(it.file)
                            released += it
                            completed = true
                        },
                    )
                }
            }

            onNodeWithText("Choose Photo").performClick()
            waitUntil(timeoutMillis = 5_000) { opened }
            runOnIdle {
                assertFalse(completed)
                assertTrue(released.isEmpty())
            }
            onNodeWithContentDescription("Back").performClick()
            waitUntil(timeoutMillis = 5_000) { completed }
            runOnIdle { assertEquals(listOf(input), released) }
            onNodeWithText("Ready to export").assertDoesNotExist()
        } finally {
            file.delete()
        }
    }

    @Test
    fun replacingAnInFlightExportCancelsItBeforePreparingTheNextAndRecoversFromAnError() = runComposeUiTest {
        val directory = createTempDirectory("sample-replace-export-").toFile()
        val slow = KmpFile(File(directory, "old.png"))
        val corrupt = KmpFile(File(directory, "corrupt.png").apply { writeBytes(byteArrayOf(1)) })
        val valid = KmpFile(File(directory, "valid.png").apply {
            assertTrue(ImageIO.write(BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "png", this))
        })
        val finishCancellation = CompletableDeferred<Unit>()
        try {
            val released = mutableListOf<KmpFile>()
            var selected = slow
            var entered = false
            var cancelling = false
            var saves = 0
            val prepared = mutableListOf<KmpFile>()
            setContent {
                NativeCmpKitTheme {
                    FileSaverScreen(
                        navigateBack = {},
                        rememberPick = { result -> { result(listOf(selected)) } },
                        rememberSave = { { _, _ -> saves++ } },
                        imageWork = SampleImageWorkQueue(Dispatchers.Unconfined),
                        prepareImage = { file ->
                            prepared += file
                            if (file == slow) {
                                entered = true
                                try {
                                    awaitCancellation()
                                } finally {
                                    cancelling = true
                                    withContext(NonCancellable) { finishCancellation.await() }
                                }
                            }
                            prepareSampleImage(file, circleCrop = true)
                        },
                        releaseInput = { released += it },
                    )
                }
            }

            onNodeWithText("Choose Photo").performClick()
            waitUntil(timeoutMillis = 5_000) { entered }
            runOnIdle { selected = corrupt }
            onNodeWithText("Change Photo").performClick()
            waitUntil(timeoutMillis = 5_000) { cancelling }
            onNodeWithText("Export in progress…").assertIsNotEnabled()
            runOnIdle {
                assertEquals(listOf(slow), prepared)
                assertTrue(released.isEmpty())
                finishCancellation.complete(Unit)
            }
            val error = "The image is corrupt or unsupported."
            waitUntilAtLeastOneExists(hasText(error), timeoutMillis = 5_000)
            onNodeWithText(error).assertIsDisplayed()
            runOnIdle {
                assertEquals(listOf(slow, corrupt), released)
                selected = valid
            }
            onNodeWithText("Choose Photo").performClick()
            waitUntilAtLeastOneExists(hasText("Ready to export"), timeoutMillis = 5_000)
            onNodeWithText("Export Photo").assertIsEnabled().performClick()
            runOnIdle {
                assertEquals(listOf(slow, corrupt, valid), released)
                assertEquals(1, saves)
            }
        } finally {
            finishCancellation.complete(Unit)
            directory.deleteRecursively()
        }
    }

    private fun assertNoOpenFile(file: File) {
        // Linux allows unlinking open files, so deletion alone cannot verify stream closure.
        val descriptorDirectory = File("/proc/self/fd")
        if (!descriptorDirectory.isDirectory) return
        val path = file.canonicalPath
        val open = descriptorDirectory.listFiles().orEmpty().mapNotNull {
            runCatching { Files.readSymbolicLink(it.toPath()).toString() }.getOrNull()
        }
        assertFalse(open.any { it == path || it == "$path (deleted)" }, "$path still has an open descriptor")
    }
}
