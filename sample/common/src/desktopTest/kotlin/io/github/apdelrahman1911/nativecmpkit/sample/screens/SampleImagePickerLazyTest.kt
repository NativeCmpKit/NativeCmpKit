@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package io.github.apdelrahman1911.nativecmpkit.sample.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import kotlinx.coroutines.awaitCancellation
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SampleImagePickerLazyTest {
    @Test
    fun onlyComposedRowsStartWorkAndScrollingCancelsTheFirstPreview() = runComposeUiTest {
        val picked = List(205) { KmpFile(File("sample-image-$it.png")) }
        val started = mutableSetOf<KmpFile>()
        val cancelled = mutableSetOf<KmpFile>()
        val released = mutableListOf<KmpFile>()
        val isOpen = mutableStateOf(true)
        setContent {
            if (isOpen.value) {
                ImagePickerScreen(
                    navigateBack = { isOpen.value = false },
                    rememberPick = { multiple, onResult -> { onResult(if (multiple) picked else picked.take(1)) } },
                    preparePreview = { file ->
                        started += file
                        try {
                            awaitCancellation()
                        } finally {
                            cancelled += file
                        }
                    },
                    releaseInput = { file ->
                        assertTrue(file !in started || file in cancelled)
                        released += file
                    },
                )
            }
        }

        onNode(isToggleable()).performClick()
        onNodeWithText("Pick Image").performClick()
        onNodeWithText("200 images picked:").assertExists()
        waitUntil(timeoutMillis = 5_000) { picked.first() in started }
        runOnIdle {
            // Allow Compose's nearby-item prefetch.
            assertTrue(started.size in 1..10, "Started ${started.size} previews at the top")
            assertTrue(started.all { it in picked.take(10) })
            assertEquals(picked.drop(200).toSet(), released.toSet())
        }

        // Lazy index 0 is the controls, so 190 jumps to image 189.
        onNodeWithTag("picked-images").performScrollToIndex(190)
        waitUntil(timeoutMillis = 5_000) { picked[189] in started && picked.first() in cancelled }
        runOnIdle { assertTrue(picked[100] !in started) }

        onNodeWithContentDescription("Back").performClick()
        waitUntil(timeoutMillis = 5_000) { released.size == picked.size }
        runOnIdle {
            assertEquals(started, cancelled)
            assertEquals(picked.toSet(), released.toSet())
        }
    }
}
