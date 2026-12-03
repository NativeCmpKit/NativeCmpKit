@file:OptIn(io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package io.github.apdelrahman1911.nativecmpkit.share

import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import io.github.apdelrahman1911.nativecmpkit.share.platform.NativeShareBridge
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import java.io.File
import kotlin.test.*

class DesktopShareTest {
    @Test fun nativeLoaderFailureAndUnsupportedHostUseExactlyTheSameSafeFallback() = runTest {
        val file = KmpFile(File("untrusted-launcher.desktop"))
        val contents = listOf(ShareContent.Text("literal"), ShareContent.Url("custom-app-scheme:payload"),
            ShareContent.File(file, "application/octet-stream"), ShareContent.Files(listOf(file), "application/octet-stream"))
        for (allowed in listOf(false, true)) for (content in contents) {
            val copied = mutableListOf<String>()
            var nativeCalls = 0
            suspend fun resolve(support: suspend () -> Boolean): ShareOutcome = resolveDesktopShare(
                content, ShareOptions(allowClipboardFallback = allowed), support,
                { _, _ -> nativeCalls++; error("Unsupported sharing must never enter a native request") },
                { copied += it },
            )
            val unsupported = resolve { false }
            val firstCopies = copied.toList(); copied.clear()
            val failedLoad = resolve { throw UnsatisfiedLinkError("native payload unavailable") }
            assertEquals(unsupported, failedLoad)
            assertEquals(firstCopies, copied)
            if (content is ShareContent.File || content is ShareContent.Files || !allowed) {
                assertIs<ShareOutcome.Unavailable>(failedLoad)
                assertTrue(copied.isEmpty())
            } else {
                assertEquals(ShareOutcome.CopiedToClipboard, failedLoad)
                assertEquals(1, copied.size)
            }
            assertEquals(0, nativeCalls)
        }
    }

    @Test fun partiallyUnreadableFileBatchFailsBeforeAnyNativeOrClipboardOperation() = runTest {
        val directory = kotlin.io.path.createTempDirectory("nativecmpkit-share-policy").toFile()
        try {
            val readable = File(directory, "safe.txt").apply { writeText("shared bytes") }
            val absent = File(directory, "unsafe.url")
            var nativeCalls = 0
            var copies = 0
            val outcome = resolveDesktopShare(
                ShareContent.Files(listOf(KmpFile(readable), KmpFile(absent)), "application/octet-stream"),
                ShareOptions(allowClipboardFallback = true), { true },
                { _, _ -> nativeCalls++; ShareOutcome.Completed }, { copies++ },
            )
            assertEquals(ShareFailureReason.InvalidContent, assertIs<ShareOutcome.Failed>(outcome).reason)
            assertEquals(0, nativeCalls)
            assertEquals(0, copies)
            assertEquals("shared bytes", readable.readText())
            assertFalse(absent.exists())
        } finally { directory.deleteRecursively() }
    }

    @Test fun nativeDismissalAndFailureNeverTriggerAnImplicitFallback() = runTest {
        var copies = 0
        for (result in listOf(ShareOutcome.Dismissed, ShareOutcome.Busy, ShareOutcome.Completed,
            ShareOutcome.Failed(ShareFailureReason.Platform, "native failed"))) {
            var nativeCalls = 0
            assertEquals(result, resolveDesktopShare(ShareContent.Url("custom-app-scheme:payload"),
                ShareOptions(allowClipboardFallback = true), { true },
                { _, _ -> nativeCalls++; result }, { copies++ }))
            assertEquals(1, nativeCalls)
        }
        assertEquals(0, copies)
    }

    @Test fun fileFallbackNeverInvokesAClipboardOrOsOpenHandler() {
        var copies = 0
        val file = KmpFile(File("untrusted-launcher.desktop"))
        assertIs<ShareOutcome.Unavailable>(safeDesktopShareFallback(ShareContent.File(file, "application/octet-stream"), true) { copies++ })
        assertIs<ShareOutcome.Unavailable>(safeDesktopShareFallback(ShareContent.Files(listOf(file), "application/octet-stream"), true) { copies++ })
        assertEquals(0, copies)
    }

    @Test fun urlFallbackOnlyCopiesTheLiteralTextWhenAllowed() {
        val copied = mutableListOf<String>()
        val content = ShareContent.Url("custom-app-scheme:payload", "subject")
        assertIs<ShareOutcome.Unavailable>(safeDesktopShareFallback(content, false) { copied += it })
        assertTrue(copied.isEmpty())
        assertEquals(ShareOutcome.CopiedToClipboard, safeDesktopShareFallback(content, true) { copied += it })
        assertEquals(listOf(content.url), copied)
    }

    @Test fun textFallbackCopiesTheBodyWithoutSubjectMetadata() {
        val content = ShareContent.Text("original body", "subject")
        val copied = mutableListOf<String>()
        assertEquals(ShareOutcome.CopiedToClipboard, safeDesktopShareFallback(content, true, copied::add))
        assertEquals(listOf(content.text), copied)
    }

    @Test fun nativeRequestsKeepSubjectSeparateFromEveryPayload() = runTest {
        val first = File("résumé.txt").absoluteFile
        val second = File("second.bin").absoluteFile
        for (subject in listOf(null, "", "Mail subject – π")) {
            suspend fun assertRequest(
                content: ShareContent,
                text: String? = null,
                url: String? = null,
                files: List<File> = emptyList(),
            ) {
                val released = mutableListOf<Long>()
                val result = shareWithNative(content, ShareOptions(),
                    beginShareSheet = { actualText, actualUrl, paths, actualSubject, window ->
                        assertEquals(text, actualText)
                        assertEquals(url, actualUrl)
                        assertContentEquals(files.map { it.absolutePath }.toTypedArray(), paths)
                        assertEquals(subject, actualSubject)
                        assertEquals(NativeShareBridge.FOCUSED_WINDOW, window)
                        17L
                    },
                    takeShareResult = { id ->
                        assertEquals(17L, id)
                        NativeShareBridge.RESULT_SUCCESS
                    },
                    cancelShare = { released += it },
                )
                assertEquals(ShareOutcome.Completed, result)
                assertEquals(listOf(17L), released)
            }

            val text = "original body"
            val url = "https://example.invalid/path?query=%20"
            assertRequest(ShareContent.Text(text, subject), text = text)
            assertRequest(ShareContent.Url(url, subject), url = url)
            assertRequest(ShareContent.File(KmpFile(first), "text/plain", subject), files = listOf(first))
            val ordered = listOf(second, first, second)
            assertRequest(
                ShareContent.Files(ordered.map(::KmpFile), "application/octet-stream", subject), files = ordered,
            )
        }
    }

    @Test fun nativeDismissalAndServiceFailureStayTerminalWithoutClipboardFallback() = runTest {
        for ((status, expected) in listOf(
            NativeShareBridge.RESULT_DISMISSED to ShareOutcome.Dismissed,
            NativeShareBridge.RESULT_FAILED to ShareOutcome.Failed(ShareFailureReason.Platform, "Native sharing failed"),
        )) {
            val released = mutableListOf<Long>()
            val result = resolveDesktopShare(
                ShareContent.Text("original body"), ShareOptions(), isSupported = { true },
                nativeShare = { content, options ->
                    shareWithNative(content, options,
                        beginShareSheet = { _, _, _, _, _ -> 17L },
                        takeShareResult = { status },
                        cancelShare = { released += it },
                    )
                },
                copyText = { error("A native terminal outcome must not copy the body") },
            )
            assertEquals(expected, result)
            assertEquals(listOf(17L), released)
        }
    }

    @Test fun nativeBusyDoesNotPollOrCancelAnotherRequest() = runTest {
        val result = shareWithNative(ShareContent.Text("busy"), ShareOptions(),
            beginShareSheet = { _, _, _, _, _ -> NativeShareBridge.REQUEST_BUSY },
            takeShareResult = { error("Busy has no owned request to poll") },
            cancelShare = { error("Busy has no owned request to cancel") },
        )
        assertEquals(ShareOutcome.Busy, result)
    }

    @Test fun nativeTimeoutCancelsTheOwnedRequestOnce() = runTest {
        val cancelled = mutableListOf<Long>()
        val result = shareWithNative(ShareContent.Text("pending"), ShareOptions(desktopTimeoutMillis = 1_000),
            beginShareSheet = { _, _, _, _, _ -> 17L },
            takeShareResult = { NativeShareBridge.RESULT_PENDING },
            cancelShare = { cancelled += it },
        )
        assertEquals(ShareFailureReason.TimedOut, assertIs<ShareOutcome.Failed>(result).reason)
        assertEquals(1_000L, currentTime)
        assertEquals(listOf(17L), cancelled)
    }

    @Test fun coroutineCancellationCancelsTheOwnedRequestAndStopsPolling() = runTest {
        val cancelled = mutableListOf<Long>()
        var polls = 0
        val pending = async {
            shareWithNative(ShareContent.Text("pending"), ShareOptions(),
                beginShareSheet = { _, _, _, _, _ -> 17L },
                takeShareResult = { polls++; NativeShareBridge.RESULT_PENDING },
                cancelShare = { cancelled += it },
            )
        }
        runCurrent()
        assertEquals(1, polls)
        pending.cancelAndJoin()
        advanceUntilIdle()
        assertTrue(pending.isCancelled)
        assertEquals(1, polls)
        assertEquals(listOf(17L), cancelled)
    }

    @Test fun clipboardFailureIsNotSuccessfulOrRetried() {
        var calls = 0
        val result = safeDesktopShareFallback(ShareContent.Text("text"), true) { calls++; error("clipboard denied") }
        assertIs<ShareOutcome.Failed>(result)
        assertEquals(1, calls)
    }

    @Test fun launcherSnapshotsActualFileListBeforeCallerMutation() {
        val first = KmpFile(File("first.txt"))
        val second = KmpFile(File("second.txt"))
        val source = mutableListOf(first)
        var launched: ShareContent? = null
        val launcher = ShareLauncher { launched = it }
        launcher.launch(ShareContent.Files(source, "text/plain", "subject"))
        source.clear()
        source += second
        val captured = assertIs<ShareContent.Files>(launched)
        assertEquals(listOf(first), captured.files)
        assertEquals("subject", captured.subject)
        assertEquals("text/plain", captured.mimeType)
    }

    @Test fun mimeInjectionIsRejectedForActualFilePayloads() {
        val file = KmpFile(File("first.txt"))
        assertIs<ShareOutcome.Failed>(ShareContent.File(file, "text/plain\r\nInjected: true").validationFailure())
        assertIs<ShareOutcome.Failed>(ShareContent.Files(listOf(file), "\n").validationFailure())
        assertNull(ShareContent.File(file, "text/plain").validationFailure())
    }

    @Test fun throwingResultCallbackIsDeliveredOnceAndDoesNotPoisonTheGate() = runTest {
        val failures = mutableListOf<Throwable>()
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler) + CoroutineExceptionHandler { _, error -> failures += error })
        var callbacks = 0
        val expected = IllegalStateException("application result callback")
        val owner = DesktopShareOwner(scope, { ShareOptions() }, { callbacks++; throw expected }, { _, _ -> ShareOutcome.Completed })
        try {
            owner.launch(ShareContent.Text("one"))
            runCurrent()
            assertEquals(1, callbacks)
            assertEquals<List<Throwable>>(listOf(expected), failures)
            owner.launch(ShareContent.Text("two"))
            runCurrent()
            assertEquals(2, callbacks)
            assertEquals<List<Throwable>>(listOf(expected, expected), failures)
        } finally { scope.cancel() }
    }

    @Test fun cancellationCleansTheOperationWithoutLateResultDelivery() = runTest {
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        var cleaned = false
        val results = mutableListOf<ShareOutcome>()
        val owner = DesktopShareOwner(scope, { ShareOptions() }, { results += it }, { _, _ ->
            try { awaitCancellation() } finally { cleaned = true }
        })
        owner.launch(ShareContent.Text("pending"))
        runCurrent()
        scope.cancel()
        runCurrent()
        assertTrue(cleaned)
        assertTrue(results.isEmpty())
        owner.launch(ShareContent.Text("disposed"))
        runCurrent()
        assertTrue(results.isEmpty())
    }

    @Test fun busyRejectionDoesNotCancelOrCompleteTheOriginalRequest() = runTest {
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val pending = CompletableDeferred<ShareOutcome>()
        val results = mutableListOf<ShareOutcome>()
        val owner = DesktopShareOwner(scope, { ShareOptions() }, { results += it }, { _, _ -> pending.await() })
        try {
            owner.launch(ShareContent.Text("one"))
            runCurrent()
            owner.launch(ShareContent.Text("two"))
            runCurrent()
            assertEquals<List<ShareOutcome>>(listOf(ShareOutcome.Busy), results)
            pending.complete(ShareOutcome.Completed)
            runCurrent()
            assertEquals<List<ShareOutcome>>(listOf(ShareOutcome.Busy, ShareOutcome.Completed), results)
        } finally { scope.cancel() }
    }
}
