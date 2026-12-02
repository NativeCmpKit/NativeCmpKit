// ComposeViewport exposes its disposal handle through LocalComposeWindow.
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package io.github.apdelrahman1911.nativecmpkit.consumer

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.ComposeViewport
import androidx.compose.ui.window.LocalComposeWindow
import io.github.apdelrahman1911.nativecmpkit.ui.web.BrowserSandboxPolicy
import io.github.apdelrahman1911.nativecmpkit.ui.web.JavascriptResult
import io.github.apdelrahman1911.nativecmpkit.ui.web.LoadingState
import io.github.apdelrahman1911.nativecmpkit.ui.web.WebContent
import io.github.apdelrahman1911.nativecmpkit.ui.web.WebView
import io.github.apdelrahman1911.nativecmpkit.ui.web.WebViewState
import io.github.apdelrahman1911.nativecmpkit.ui.web.evaluateJavascriptResult
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.runTest
import org.w3c.dom.HTMLElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@OptIn(ExperimentalComposeUiApi::class)
class PublishedBrowserWebViewTest {
    @Test
    fun packagedWebViewLoadsInlineHtmlAndReleasesItsRealFrame() = runTest(timeout = 45.seconds) {
        withContext(Dispatchers.Default) { exercisePackagedWebView() }
    }

    private suspend fun exercisePackagedWebView() {
        awaitPackagedWebViewRenderer()
        val container = (document.createElement("div") as HTMLElement).apply {
            style.width = "480px"
            style.height = "320px"
        }
        val title = "NativeCmpKit browser – ڤيرا"
        val state = WebViewState(WebContent.Data("<html><head><title>$title</title></head><body>Owned fixture</body></html>"))
        assertEquals(BrowserSandboxPolicy.Isolated, state.settings.browserSandboxPolicy)
        state.settings.javaScriptEnabled = true
        var created = 0
        var disposed = 0
        val visible = mutableStateOf(true)
        var closed = false
        var releaseWindow: (() -> Unit)? = null
        fun progress() = "created=$created disposed=$disposed frameConnected=${state.iframe?.isConnected} " +
            "loading=${state.loadingState} title=${state.pageTitle} errors=${state.errorsForCurrentRequest.size}"
        var primary: Throwable? = null
        try {
            assertNotNull(document.body).appendChild(container)
            ComposeViewport(container) {
                val composeWindow = checkNotNull(LocalComposeWindow.current)
                SideEffect {
                    // Renderer startup can complete after the test has already timed out.
                    if (closed) window.setTimeout({ composeWindow.dispose(); null }, 0)
                    else releaseWindow = { composeWindow.dispose() }
                }
                if (!closed && visible.value) {
                    WebView(state, Modifier.fillMaxSize(), onCreated = { created++ }, onDispose = { disposed++ })
                }
            }
            await("isolated iframe ready", ::progress) {
                state.iframe?.isConnected == true && state.loadingState == LoadingState.Finished
            }
            state.evaluateJavascriptResult("document.title") { assertIs<JavascriptResult.Unavailable>(it) }
            state.settings.browserSandboxPolicy = BrowserSandboxPolicy.Trusted
            state.content = WebContent.Data("<html><head><title>$title</title></head><body>Trusted owned fixture</body></html>")
            await("trusted iframe document", ::progress) {
                state.loadingState == LoadingState.Finished && state.pageTitle == title && state.iframe?.contentDocument?.title == title
            }
            assertEquals(1, created)
            state.evaluateJavascriptResult("document.title") { assertEquals(JavascriptResult.Value("\"$title\""), it) }
            val frame = assertNotNull(state.iframe)
            visible.value = false
            await("real iframe disposal", ::progress) { !frame.isConnected && state.iframe == null && disposed == 1 }
        } catch (failure: Throwable) {
            primary = failure
            throw failure
        } finally {
            closed = true
            var failure = primary
            fun cleanup(action: () -> Unit) {
                try {
                    action()
                } catch (error: Throwable) {
                    val first = failure
                    if (first == null) failure = error else first.addSuppressed(error)
                }
            }
            cleanup { releaseWindow?.invoke() }
            cleanup { container.remove() }
            if (primary == null) failure?.let { throw it }
        }
    }

    private suspend fun await(label: String, progress: () -> String, condition: () -> Boolean) {
        val start = TimeSource.Monotonic.markNow()
        while (!condition()) {
            check(start.elapsedNow() < 12.seconds) {
                "Timed out waiting for $label (${progress()})".also(::println)
            }
            delay(10)
        }
    }
}

internal expect suspend fun awaitPackagedWebViewRenderer()
