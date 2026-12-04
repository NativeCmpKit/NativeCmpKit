// Test-only access to Compose's own window-disposal handle; no copied renderer or fake applier.
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package io.github.apdelrahman1911.nativecmpkit.ui.web

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ComposeViewport
import androidx.compose.ui.window.LocalComposeWindow
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import org.w3c.dom.Element
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLIFrameElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.ShadowRoot
import org.w3c.dom.events.Event
import org.w3c.dom.pointerevents.PointerEvent
import org.w3c.dom.pointerevents.PointerEventInit
import kotlin.math.roundToInt
import kotlin.math.abs
import kotlin.test.*

/** Public WebView + actual Compose canvas/HTML interop, not just direct BrowserWebViewOwner tests. */
class BrowserWebViewCompositionTest {
    @Test fun disposingThePublicViewportCallsOnceAndReleasesTheActuallyMountedIframe() = runTest {
        withContext(Dispatchers.Default) {
            val state = localContentState()
            val navigator = WebViewNavigator(this)
            var created = 0
            var disposed = 0
            val viewport = Viewport {
                WebView(state, Modifier.size(120.dp), navigator = navigator,
                    onCreated = { assertNotNull(state.iframe); created++ }, onDispose = { disposed++ })
            }
            try {
                val old = awaitMounted(state)
                assertNotNull(state.owner)
                assertEquals(1, created)
                viewport.close()
                awaitCondition { state.iframe == null && !old.isConnected }
                assertNull(state.owner)
                assertEquals(1, disposed)
                viewport.close()
                old.dispatchEvent(Event("load"))
                old.dispatchEvent(Event("error"))
                assertEquals(1, disposed)
                assertTrue(state.errorsForCurrentRequest.isEmpty())
            } finally { viewport.close() }
        }
    }

    @Test fun removingAndRemountingThePublicWebViewCreatesAFreshOwnerInTheSameViewport() = runTest {
        withContext(Dispatchers.Default) {
            val state = localContentState()
            val navigator = WebViewNavigator(this)
            var visible by mutableStateOf(true)
            var created = 0
            var disposed = 0
            val viewport = Viewport {
                if (visible) WebView(state, Modifier.size(120.dp), navigator = navigator,
                    onCreated = { created++ }, onDispose = { disposed++ })
            }
            try {
                val first = awaitMounted(state)
                val firstOwner = assertNotNull(state.owner)
                visible = false
                awaitCondition { state.iframe == null && !first.isConnected }
                assertNull(state.owner)
                assertEquals(1, disposed)
                visible = true
                val second = awaitMounted(state)
                assertNotSame(first, second)
                assertNotSame(firstOwner, state.owner)
                assertEquals(2, created)
                assertEquals(1, disposed)
                viewport.close()
                awaitCondition { state.iframe == null && !second.isConnected }
                assertEquals(2, disposed)
            } finally { viewport.close() }
        }
    }

    @Test fun queuedCapturedOldListenersCannotMutateThePublicReplacementView() = runTest {
        withContext(Dispatchers.Default) {
            val state = localContentState()
            val navigator = WebViewNavigator(this)
            var visible by mutableStateOf(true)
            var disposed = 0
            installBrowserListenerProbe()
            var viewport: Viewport? = null
            var late: Deferred<Unit>? = null
            try {
                viewport = Viewport {
                    if (visible) WebView(state, Modifier.size(120.dp), navigator = navigator, onDispose = { disposed++ })
                }
                val first = awaitMounted(state)
                assertTrue(browserListenerProbeOwns(first))
                val releaseQueuedEvents = CompletableDeferred<Unit>()
                late = async(start = CoroutineStart.UNDISPATCHED) {
                    releaseQueuedEvents.await()
                    first.dispatchEvent(Event("load"))
                    first.dispatchEvent(Event("error"))
                    // Invoke the original objects too, representing callbacks already queued
                    // before native removeEventListener, not only events dispatched afterward.
                    browserListenerProbeDeliverCaptured("load")
                    browserListenerProbeDeliverCaptured("error")
                }
                visible = false
                awaitCondition { state.iframe == null && !first.isConnected }
                assertEquals(2, browserListenerProbeCount("matchedRemovals"))
                assertEquals(1, disposed)
                visible = true
                val second = awaitMounted(state)
                assertNotSame(first, second)
                val replacementOwner = assertNotNull(state.owner)
                val errors = listOf(WebViewError(99, "replacement state"))
                state.loadingState = LoadingState.Loading(.5f)
                state.pageTitle = "replacement title"
                state.lastLoadedUrl = "https://replacement.test/"
                state.errorsForCurrentRequest = errors
                val deliveries = browserListenerProbeCount("deliveries")
                releaseQueuedEvents.complete(Unit)
                withTimeout(5_000) { checkNotNull(late).await() }
                assertEquals(deliveries + 2, browserListenerProbeCount("deliveries"), "Captured callbacks actually ran")
                assertSame(second, state.iframe)
                assertSame(replacementOwner, state.owner)
                assertEquals(LoadingState.Loading(.5f), state.loadingState)
                assertEquals("replacement title", state.pageTitle)
                assertEquals("https://replacement.test/", state.lastLoadedUrl)
                assertEquals(errors, state.errorsForCurrentRequest)
                assertEquals(1, disposed)
            } finally {
                late?.cancel()
                try { viewport?.close() } finally { restoreBrowserListenerProbe() }
            }
        }
    }

    @Test fun zoomOutTo80Percent() = verifyZoom(0.8, 288, 208)

    @Test fun zoomAt100Percent() = verifyZoom(1.0, 304, 224)

    @Test fun zoomInTo125Percent() = verifyZoom(1.25, 288, 208)

    @Test fun zoomInTo200Percent() = verifyZoom(2.0, 272, 192)

    private fun verifyZoom(zoom: Double, width: Int, height: Int) = runTest {
        withContext(Dispatchers.Default) {
            exerciseZoomMode(this, zoom, width, height, pageZoom = false)
            if (document.documentElement?.hasAttribute("data-nativecmpkit-page-zoom-driver") == true) {
                exerciseZoomMode(this, zoom, width, height, pageZoom = true)
            }
        }
    }

    private suspend fun exerciseZoomMode(
        scope: CoroutineScope,
        zoom: Double,
        width: Int,
        height: Int,
        pageZoom: Boolean,
    ) {
        val state = localContentState()
        val navigator = WebViewNavigator(scope)
        var showWebView by mutableStateOf(true)
        var clicked: String? = null
        var disposed = 0
        val viewport = Viewport {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.offset(16.dp, 24.dp).size(48.dp).clickable { clicked = "primary" })
                Box(Modifier.offset(68.dp, 76.dp).size(48.dp).clickable { clicked = "secondary" })
                if (showWebView) {
                    Box(Modifier.align(Alignment.BottomEnd).padding(end = 24.dp, bottom = 32.dp)) {
                        WebView(
                            state,
                            Modifier.size(104.dp, 72.dp),
                            navigator = navigator,
                            onDispose = { disposed++ },
                        )
                    }
                }
            }
        }
        viewport.container.style.apply {
            position = "fixed"
            left = "12px"
            top = "16px"
        }
        val initialDpr = window.devicePixelRatio
        try {
            val frame = awaitMounted(state)
            val owner = assertNotNull(state.owner)
            val editor = (document.createElement("input") as HTMLElement).apply {
                setAttribute("aria-label", "Editor")
            }
            frame.contentDocument?.body?.appendChild(editor)
            assertTrue(editor.isConnected)
            val canvas = viewport.canvas()
            val shadow = assertIs<ShadowRoot>(canvas.getRootNode())
            editor.focus()
            assertSame(frame, document.activeElement)
            suspend fun exerciseZoom(withWebView: Boolean): String? {
                val scale = if (pageZoom) 1.0 else zoom
                if (pageZoom) {
                    setBrowserPageZoom(zoom, initialDpr)
                } else {
                    viewport.container.style.setProperty("zoom", zoom.toString())
                    assertEquals(initialDpr, window.devicePixelRatio, "CSS zoom preserves browser DPR")
                }
                viewport.container.style.width = "${width}px"
                viewport.container.style.height = "${height}px"
                window.dispatchEvent(Event("resize"))
                awaitZoomLayout(canvas, frame.takeIf { withWebView }, width, height, scale)

                val bounds = canvas.getBoundingClientRect()
                if (withWebView) {
                    val frameBounds = frame.getBoundingClientRect()
                    assertClose(104 * scale, frameBounds.width, 2 * scale, "iframe width")
                    assertClose(72 * scale, frameBounds.height, 2 * scale, "iframe height")
                    assertSame(frame, state.iframe)
                    assertSame(owner, state.owner)
                    assertSame(frame, document.activeElement, "zoom and resize preserve iframe focus")
                    assertSame(editor, frame.contentDocument?.activeElement, "zoom and resize preserve input focus")
                    val hit = document.elementFromPoint(bounds.right - 76 * scale, bounds.bottom - 68 * scale)
                    assertSame(frame, hit, "iframe hit at $zoom")
                }

                canvas.focus()
                assertSame(shadow.host, document.activeElement)
                assertSame(canvas, shadowActiveElement(shadow), "Compose canvas owns focus inside the shadow root")
                clicked = null
                val pointer = clickComposeControl(canvas, shadow, scale)
                withTimeoutOrNull(500) {
                    while (clicked == null) delay(10)
                }
                val target = clicked
                if (zoom == 1.0) {
                    assertEquals("primary", target, "Compose pointer target at 100% ($pointer)")
                }
                if (withWebView) {
                    editor.focus()
                    assertSame(frame, document.activeElement)
                    assertSame(editor, frame.contentDocument?.activeElement)
                }
                val mode = if (pageZoom) "page" else "CSS"
                println("WebView $mode zoom $zoom DPR=${window.devicePixelRatio} " +
                    "canvas=${canvas.width}/${bounds.width} overlay=$withWebView target=${target ?: "none"} $pointer")
                return target
            }

            val overlayTarget = exerciseZoom(withWebView = true)
            showWebView = false
            awaitCondition { state.iframe == null && !frame.isConnected }
            assertNull(state.owner)
            assertEquals(1, disposed)
            assertEquals(overlayTarget, exerciseZoom(withWebView = false), "Compose-only pointer target")
        } finally {
            try {
                viewport.close()
            } finally {
                if (pageZoom) withContext(NonCancellable) { setBrowserPageZoom(1.0, initialDpr) }
            }
        }
    }

    private suspend fun setBrowserPageZoom(zoom: Double, initialDpr: Double) {
        assertNotNull(document.documentElement).setAttribute("data-nativecmpkit-page-zoom", zoom.toString())
        val applied = withTimeoutOrNull(750) {
            while (abs(window.devicePixelRatio - initialDpr * zoom) > 0.01) delay(10)
        }
        assertNotNull(applied, "Page zoom $zoom stayed at DPR ${window.devicePixelRatio}")
    }

    private fun clickComposeControl(canvas: HTMLCanvasElement, shadow: ShadowRoot, scale: Double): String {
        val bounds = canvas.getBoundingClientRect()
        val x = (bounds.left + 40 * scale).roundToInt()
        val y = (bounds.top + 48 * scale).roundToInt()
        assertSame(shadow.host, document.elementFromPoint(x.toDouble(), y.toDouble()))
        canvas.dispatchEvent(PointerEvent("pointermove", PointerEventInit(
            clientX = x, clientY = y, button = -1, pointerType = "mouse", pointerId = 1,
        )))
        val down = PointerEvent("pointerdown", PointerEventInit(
            clientX = x, clientY = y, buttons = 1, pointerType = "mouse", pointerId = 1,
        ))
        canvas.dispatchEvent(down)
        canvas.dispatchEvent(PointerEvent("pointerup", PointerEventInit(
            clientX = x, clientY = y, buttons = 0, pointerType = "mouse", pointerId = 1,
        )))
        return "client=$x,$y, offset=${down.offsetX},${down.offsetY}, " +
            "canvas=${canvas.width}x${canvas.height}/${bounds.width}x${bounds.height}"
    }

    private suspend fun awaitZoomLayout(
        canvas: HTMLCanvasElement,
        frame: HTMLIFrameElement?,
        width: Int,
        height: Int,
        scale: Double,
    ) {
        val tolerance = 2 * scale // Compose rounds layout and the wrapper to whole pixels.
        val aligned = withTimeoutOrNull(600) {
            while (true) {
                val bounds = canvas.getBoundingClientRect()
                val frameBounds = frame?.getBoundingClientRect()
                val canvasAligned = abs(bounds.width - width * scale) <= tolerance &&
                    abs(bounds.height - height * scale) <= tolerance
                val frameAligned = frameBounds == null ||
                    (abs(frameBounds.left - (bounds.right - 128 * scale)) <= tolerance &&
                        abs(frameBounds.top - (bounds.bottom - 104 * scale)) <= tolerance)
                if (canvasAligned && frameAligned) break
                delay(10)
            }
        }
        val bounds = canvas.getBoundingClientRect()
        val frameBounds = frame?.getBoundingClientRect()
        assertNotNull(aligned, "Expected canvas ${width * scale}x${height * scale} and aligned iframe. " +
            "Observed canvas ${bounds.width}x${bounds.height}, iframe origin ${frameBounds?.left},${frameBounds?.top}.")
    }

    private fun assertClose(expected: Double, actual: Double, tolerance: Double, description: String) {
        assertTrue(abs(expected - actual) <= tolerance, "$description expected $expected ± $tolerance, got $actual")
    }

    private fun localContentState() = WebViewState(WebContent.Data("<title>mounted</title><p>fixture</p>")).apply {
        // Test-controlled HTML only: readable DOM readiness is intentional, not a security-policy test.
        settings.browserSandboxPolicy = BrowserSandboxPolicy.Trusted
    }

    private suspend fun awaitMounted(state: WebViewState): HTMLIFrameElement {
        awaitCondition {
            val frame = state.iframe
            frame != null && frame.isConnected && frame.contentDocument?.title == "mounted" &&
                state.loadingState == LoadingState.Finished
        }
        return assertNotNull(state.iframe)
    }

    private suspend fun awaitCondition(check: () -> Boolean) = withTimeout(15_000) {
        while (!check()) delay(10)
    }

    /** Uses ComposeViewport itself. Its Unit return isn't misrepresented as a disposable handle. */
    private class Viewport(content: @Composable () -> Unit) {
        val container = (document.createElement("div") as HTMLElement).apply {
            style.width = "320px"
            style.height = "240px"
        }
        private var releaseWindow: (() -> Unit)? = null
        private var closed = false
        init {
            try {
                document.body!!.appendChild(container)
                ComposeViewport(container) {
                    val composeWindow = checkNotNull(LocalComposeWindow.current)
                    SideEffect {
                        releaseWindow = { composeWindow.dispose() }
                        // Skiko startup may finish after a failed mount timeout. Don't leak that
                        // delayed window or mount library content after this fixture was closed.
                        if (closed) window.setTimeout({ releaseOnce(); null }, 0)
                    }
                    if (!closed) content()
                }
            } catch (error: Throwable) {
                try { close() } catch (cleanup: Throwable) { if (cleanup !== error) error.addSuppressed(cleanup) }
                throw error
            }
        }
        fun canvas(): HTMLCanvasElement {
            val positioningContainer = assertIs<HTMLElement>(container.firstElementChild)
            val shadowHost = assertIs<HTMLElement>(positioningContainer.firstElementChild)
            return assertIs<HTMLCanvasElement>(shadowHost.shadowRoot?.querySelector("canvas"))
        }

        private fun releaseOnce() {
            val release = releaseWindow ?: return
            releaseWindow = null
            release()
        }
        fun close() {
            closed = true
            try { releaseOnce() } finally { container.remove() }
        }
    }
}

// The Kotlin DOM bindings do not expose ShadowRoot.activeElement.
internal expect fun shadowActiveElement(shadow: ShadowRoot): Element?
