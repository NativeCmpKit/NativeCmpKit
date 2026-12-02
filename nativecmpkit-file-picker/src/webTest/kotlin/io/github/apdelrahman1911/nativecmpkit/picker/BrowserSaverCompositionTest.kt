// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.picker

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.*

@OptIn(ExperimentalNativeCmpKitApi::class)
class BrowserSaverCompositionTest {
    @Test fun missingPickerOrInsecureContextStartsDownloadsWithoutInventingLegacyResults() {
        for (mode in listOf("unsupported", "insecure")) {
            val fixture = SavePickerFixture(mode)
            try {
                val timers = BrowserTimeoutSpy()
                try {
                    withComposition { composition ->
                        val events = mutableListOf<FileSaverEvent>()
                        lateinit var eventLauncher: FileSaverLauncher
                        lateinit var legacyLauncher: FileSaverLauncher
                        var legacyCallbacks = 0
                        composition.setContent {
                            eventLauncher = rememberFileSaverEventLauncher(onEvent = events::add)
                            legacyLauncher = rememberFileSaverLauncher(
                                onError = { legacyCallbacks++ }, onResult = { legacyCallbacks++ },
                            )
                        }
                        assertEquals(FileSaverCapability.DownloadOnly, fileSaverCapability(), mode)
                        repeat(2) { eventLauncher.launch(byteArrayOf(1), "new", "txt") }
                        legacyLauncher.launch(byteArrayOf(2), "legacy", "txt")
                        assertEquals(List<FileSaverEvent>(2) { FileSaverEvent.DownloadStarted("new.txt") }, events)
                        assertEquals(0, legacyCallbacks)
                        assertEquals(0, fixture.dialogCalls)
                        assertEquals(3, fixture.downloadClicks)
                        assertEquals(3, timers.timerCount)
                        assertEquals(0, fixture.revocations)
                    }
                    // Unmount must not revoke a URL still available to the browser's download.
                    assertEquals(0, fixture.revocations)
                    repeat(3) { assertTrue(timers.fireCallback(it)) }
                    assertEquals(3, fixture.revocations)
                } finally { timers.close() }
            } finally { fixture.close() }
        }
    }

    @Test fun legacyResultDistinguishesSavedFileCancellationAndWriteFailure() = runTest {
        for ((mode, expected) in listOf("success" to "fixture.txt", "cancel" to "cancelled", "write-failure" to "failed")) {
            val fixture = SavePickerFixture(mode)
            try {
                withComposition { composition ->
                    val result = CompletableDeferred<String>()
                    lateinit var launcher: FileSaverLauncher
                    composition.setContent {
                        launcher = rememberFileSaverLauncher(
                            onError = { result.complete("failed") },
                            onResult = { result.complete(it?.file?.name ?: "cancelled") },
                        )
                    }
                    launcher.launch(byteArrayOf(1), "request", "txt")
                    assertEquals(expected, result.await(), mode)
                    assertEquals(1, fixture.dialogCalls)
                }
            } finally { fixture.close() }
        }
    }

    @Test fun missingActivationIsReportedWithoutAttemptingAnUnrequestedDownload() = runTest {
        val fixture = SavePickerFixture("activation-failure")
        try {
            withComposition { composition ->
                val result = CompletableDeferred<FileSaverEvent>()
                lateinit var launcher: FileSaverLauncher
                composition.setContent {
                    launcher = rememberFileSaverEventLauncher(onEvent = { result.complete(it) })
                }
                assertEquals(FileSaverCapability.SaveDestination, fileSaverCapability())
                launcher.launch(byteArrayOf(1), "blocked", "txt")
                assertContains(assertIs<FileSaverEvent.Failed>(result.await()).error.message.orEmpty(), "activation")
                assertEquals(1, fixture.dialogCalls)
                assertEquals(0, fixture.downloadClicks)
            }
        } finally { fixture.close() }
    }

    @Test fun nativeUrlAnchorAndClickFailuresReportOnceAndReleaseAnyCreatedUrl() {
        for ((mode, clicks, revocations) in listOf(
            Triple("url-failure", 0, 0), Triple("anchor-failure", 0, 1), Triple("click-failure", 1, 1),
        )) {
            val fixture = SavePickerFixture(mode)
            try {
                val timers = BrowserTimeoutSpy()
                try {
                    withComposition { composition ->
                        val events = mutableListOf<FileSaverEvent>()
                        lateinit var launcher: FileSaverLauncher
                        composition.setContent {
                            launcher = rememberFileSaverEventLauncher(onEvent = events::add)
                        }
                        repeat(2) { launcher.launch(byteArrayOf(1), "failed", "txt") }
                        assertEquals(2, events.size, mode)
                        events.forEach {
                            assertContains(assertIs<FileSaverEvent.Failed>(it).error.message.orEmpty(), "download")
                        }
                        assertEquals(2 * clicks, fixture.downloadClicks, mode)
                        assertEquals(2 * revocations, fixture.revocations, mode)
                        repeat(timers.timerCount) { timers.fireCallback(it) }
                        assertEquals(2 * revocations, fixture.revocations, mode)
                    }
                } finally { timers.close() }
            } finally { fixture.close() }
        }
    }

    private inline fun withComposition(block: (Composition) -> Unit) {
        val recomposer = Recomposer(EmptyCoroutineContext)
        val composition = Composition(NoUiApplier(), recomposer)
        try {
            block(composition)
        } finally {
            composition.dispose()
            recomposer.cancel()
        }
    }

    private class NoUiApplier : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = error("Unexpected UI node")
        override fun insertBottomUp(index: Int, instance: Unit) = error("Unexpected UI node")
        override fun remove(index: Int, count: Int) = error("Unexpected UI node")
        override fun move(from: Int, to: Int, count: Int) = error("Unexpected UI node")
        override fun onClear() = Unit
    }
}
