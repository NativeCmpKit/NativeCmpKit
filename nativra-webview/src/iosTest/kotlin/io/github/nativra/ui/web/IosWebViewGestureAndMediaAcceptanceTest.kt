// SPDX-License-Identifier: Apache-2.0
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package io.github.nativra.ui.web

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.nativra.ui.web.internal.*
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.useContents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSThread
import platform.UIKit.*
import platform.WebKit.WKWebView
import platform.darwin.NSObject
import platform.darwin.sel_registerName
import platform.posix.usleep
import kotlin.test.*

/** Run the library application binary with NATIVRA_WEBVIEW_XCUI=1 and the
 * external XCTest driver emitted by ios_privacy_simctl_fixture.webview_xcui_source.
 * UIKit has no public in-process touch injection API. These tests NEVER replace a
 * swipe with goBack/goForward, a recognizer action, or JavaScript history traversal.
 * An unconfigured native run executes zero gesture/playback acceptance assertions.
 */
class IosWebViewGestureAndMediaAcceptanceTest {
    @Test fun edgeSwipesNavigateRealHistoryOnlyWhileCaptureAndSettingAreEnabled() {
        if (!externalDriverEnabled()) return
        withScope { scope ->
            val state = WebViewState(WebContent.Url(page("page1")))
            val navigator = WebViewNavigator(scope)
            var capture by mutableStateOf(true)
            runApplicationUiTest {
                setContent { WebView(state, Modifier.fillMaxSize(), captureBackPresses = capture, navigator = navigator) }
                document(state, "page1")
                val view = runOnIdle { assertNotNull(state.webView) }
                runOnIdle { state.content = WebContent.Url(page("page2")) }
                document(state, "page2")
                waitForNative { view.canGoBack }
                runOnIdle {
                    assertEquals(1, view.backForwardList.backList.size)
                    assertTrue(view.allowsBackForwardNavigationGestures)
                    assertFalse(view.canGoForward)
                }
                action("back-1") { acknowledged ->
                    awaitDriver("real back edge drag") { acknowledged() }
                    document(state, "page1")
                    runOnIdle {
                        assertFalse(view.canGoBack)
                        assertTrue(view.canGoForward)
                        assertEquals(page("page1"), view.URL?.absoluteString)
                    }
                }
                action("forward-2") { acknowledged ->
                    awaitDriver("real forward edge drag") { acknowledged() }
                    document(state, "page2")
                    runOnIdle {
                        assertTrue(view.canGoBack)
                        assertFalse(view.canGoForward)
                        assertEquals(page("page2"), view.URL?.absoluteString)
                    }
                }
                runOnIdle { capture = false }
                waitForIdle()
                disabledSwipe(state, view, "page2", "back-3")
                runOnIdle { state.settings.iosSettings.allowsBackForwardNavigationGestures = false }
                disabledSwipe(state, view, "page2", "back-4")
                runOnIdle { state.settings.iosSettings.allowsBackForwardNavigationGestures = true }
                disabledSwipe(state, view, "page2", "back-5")
                runOnIdle { state.content = WebContent.Url(page("page3")) }
                document(state, "page3")
                disabledSwipe(state, view, "page3", "back-6")
                runOnIdle { capture = true; state.settings.iosSettings.allowsBackForwardNavigationGestures = false }
                waitForIdle()
                disabledSwipe(state, view, "page3", "back-7")
                runOnIdle { state.settings.iosSettings.allowsBackForwardNavigationGestures = true }
                action("back-8") { acknowledged ->
                    awaitDriver("re-enabled real back drag") { acknowledged() }
                    document(state, "page2")
                    runOnIdle { assertTrue(view.canGoForward); assertTrue(sameNativeObject(view, state.webView)) }
                }
            }
        }
    }

    @Test fun playsinlineVideoPlaysInlineOrFullscreenAndFreshOwnerAppliesChangedConfiguration() {
        if (!externalDriverEnabled()) return
        withScope { scope ->
            var playback = 0
            for (initial in listOf(true, false)) {
                var owner by mutableStateOf(mediaState(initial))
                val navigator = WebViewNavigator(scope)
                runApplicationUiTest {
                    setContent { WebView(owner, Modifier.fillMaxSize(), navigator = navigator) }
                    document(owner, "media")
                    val original = runOnIdle { assertNotNull(owner.webView) }
                    play(owner, initial, ++playback)
                    runOnIdle { owner.settings.iosSettings.allowsInlineMediaPlayback = !initial }
                    waitForNative { owner.errorsForCurrentRequest.any { it.code == -2 && it.description.contains("creation-only") } }
                    runOnIdle {
                        assertTrue(sameNativeObject(original, owner.webView))
                        assertEquals(initial, original.configuration.allowsInlineMediaPlayback)
                    }
                    // This option is documented as creation-only. Replace the owner in the
                    // same live composition; mutation alone must never silently remount it.
                    val previous = owner
                    runOnIdle { owner = mediaState(!initial) }
                    document(owner, "media")
                    waitForNative { previous.webView == null && original.window == null && original.superview == null }
                    runOnIdle {
                        assertFalse(sameNativeObject(original, owner.webView))
                        assertNull(original.navigationDelegate)
                    }
                    play(owner, !initial, ++playback)
                }
            }
        }
    }

    private fun NativeApplicationUiTest.disabledSwipe(state: WebViewState, view: WKWebView, title: String, id: String) {
        runOnIdle {
            assertTrue(sameNativeObject(view, state.webView))
            assertFalse(view.allowsBackForwardNavigationGestures)
            assertTrue(view.canGoBack, "A disabled gesture must be tested with actual history")
        }
        val historySize = onApplicationMain { view.backForwardList.backList.size }
        action(id) { acknowledged ->
            // Monitor for a transient navigation as well as checking the final title.
            awaitDriver("disabled real edge drag") {
                assertEquals(title, view.title)
                assertEquals(page(title), view.URL?.absoluteString)
                assertEquals(historySize, view.backForwardList.backList.size)
                assertTrue(view.canGoBack)
                assertFalse(view.canGoForward)
                acknowledged()
            }
        }
        document(state, title)
    }

    private fun NativeApplicationUiTest.play(state: WebViewState, inline: Boolean, step: Int) {
        val window = runOnIdle {
            requireOwnedApplicationWindow()
        }
        runOnIdle {
            assertEquals(inline, assertNotNull(state.webView).configuration.allowsInlineMediaPlayback)
            assertEquals(UIUserInterfaceIdiomPhone, UIDevice.currentDevice.userInterfaceIdiom,
                "Fullscreen-vs-inline acceptance uses an iPhone simulator")
        }
        assertEquals(JavascriptResult.Value("true"), evaluate(state, "document.querySelector('video').hasAttribute('playsinline')"))
        action("play-${if (inline) "inline" else "fullscreen"}-$step") { _ ->
            // The XCTest driver taps the HTML button, which calls video.play() with
            // genuine user activation. Promise resolution alone is insufficient.
            val deadline = NSProcessInfo.processInfo.systemUptime + 30.0
            while (evaluate(state, "window.playResult === 'playing' && !v.paused && v.readyState >= 2 && v.currentTime > 0.1") != JavascriptResult.Value("true")) {
                assertEquals(JavascriptResult.Value("false"), evaluate(state, "window.playResult === 'rejected' || v.error !== null"))
                if (NSProcessInfo.processInfo.systemUptime >= deadline) {
                    val diag = evaluate(
                        state,
                        "JSON.stringify({clicks: window.clicks || 0, playResult: window.playResult, playErr: window.playErr || null, paused: v.paused, readyState: v.readyState, networkState: v.networkState, currentTime: v.currentTime, duration: v.duration, fullscreen: Boolean(v.webkitDisplayingFullscreen), err: v.error ? v.error.code : null, btn: (() => { const r = document.querySelector('button').getBoundingClientRect(); return [Math.round(r.x), Math.round(r.y), Math.round(r.width), Math.round(r.height)]; })()})",
                    )
                    error("Real embedded MP4 did not advance (inline=$inline, step=$step, diag=$diag)")
                }
                usleep(10000u)
            }
            assertEquals(JavascriptResult.Value((!inline).toString()), evaluate(state, "Boolean(v.webkitDisplayingFullscreen)"))
            onApplicationMain {
                // On iOS 18, WKWebView fullscreen presents a modal view controller on rootViewController;
                // on iOS 26/27, AVKit presents fullscreen video in a separate key UIWindow above the app window.
                val hasNativeFullscreenHost = window.rootViewController?.presentedViewController != null ||
                    !window.isKeyWindow()
                assertEquals(!inline, hasNativeFullscreenHost)
            }
            assertIs<JavascriptResult.Value>(evaluate(state, "v.pause(); if(v.webkitDisplayingFullscreen) v.webkitExitFullscreen(); true"))
            val exitDeadline = NSProcessInfo.processInfo.systemUptime + 15.0
            while (evaluate(state, "Boolean(v.webkitDisplayingFullscreen)") != JavascriptResult.Value("false")) {
                check(NSProcessInfo.processInfo.systemUptime < exitDeadline) { "Native fullscreen player did not exit" }
                // Retry exit once AVKit's fullscreen presentation animation finishes.
                evaluate(state, "v.pause(); if(v.webkitDisplayingFullscreen) v.webkitExitFullscreen(); true")
                usleep(250000u)
            }
            val restoreDeadline = NSProcessInfo.processInfo.systemUptime + 15.0
            while (!onApplicationMain { window.rootViewController?.presentedViewController == null && window.isKeyWindow() }) {
                check(NSProcessInfo.processInfo.systemUptime < restoreDeadline) {
                    "Owned application window did not become key after fullscreen exit"
                }
                onApplicationMain {
                    if (window.rootViewController?.presentedViewController == null && !window.isKeyWindow()) {
                        window.makeKeyAndVisible()
                    }
                }
                usleep(50000u)
            }
        }
    }

    private fun NativeApplicationUiTest.action(id: String, block: (acknowledged: () -> Boolean) -> Unit) {
        val target = GestureMediaAcknowledgement()
        val button = onApplicationMain {
            val window = requireOwnedApplicationWindow()
            UIButton(frame = window.bounds.useContents { CGRectMake(16.0, size.height - 80.0, 280.0, 44.0) }).apply {
                accessibilityLabel = "nativra-driver-$id"
                setTitle("XCTest acknowledgement: $id", UIControlStateNormal)
                backgroundColor = UIColor.grayColor
                addTarget(target, sel_registerName("acknowledge"), UIControlEventTouchUpInside)
                window.addSubview(this)
            }
        }
        try { block { target.acknowledged } }
        finally { onApplicationMain { button.removeFromSuperview() } }
    }

    private fun NativeApplicationUiTest.document(state: WebViewState, title: String) {
        waitForIdle()
        waitForNative { state.webView?.let {
            it.title == title && !it.loading && sameNativeObject(it.window, requireOwnedApplicationWindow())
        } == true }
    }
    private fun NativeApplicationUiTest.evaluate(state: WebViewState, script: String): JavascriptResult {
        var result: JavascriptResult? = null
        state.evaluateJavascriptResult(script) { assertTrue(NSThread.isMainThread); assertNull(result); result = it }
        // Poll onApplicationMain directly rather than waitForNative/waitForIdle so JS evaluation
        // still succeeds while AVKit's fullscreen UIWindow temporarily holds key-window focus.
        val deadline = NSProcessInfo.processInfo.systemUptime + 15.0
        while (onApplicationMain { result == null }) {
            check(NSProcessInfo.processInfo.systemUptime < deadline) { "Timed out waiting for WebView JS evaluation" }
            usleep(10000u)
        }
        return onApplicationMain { assertNotNull(result) }
    }
    private fun awaitDriver(phase: String, predicate: () -> Boolean) {
        val deadline = NSProcessInfo.processInfo.systemUptime + 45.0
        while (!onApplicationMain(predicate)) {
            check(NSProcessInfo.processInfo.systemUptime < deadline) { "Missing external XCTest driver: $phase" }
            usleep(10000u)
        }
    }
    private fun externalDriverEnabled(): Boolean =
        (NSProcessInfo.processInfo.environment["NATIVRA_WEBVIEW_XCUI"] as? String)?.let {
            check(it == "1") { "Unknown WebView driver mode" }; true
        } ?: false
    private fun page(title: String) = "data:text/html,%3Ctitle%3E$title%3C%2Ftitle%3E%3Cbody%3E$title%3C%2Fbody%3E"
    private fun mediaState(inline: Boolean) = WebViewState(WebContent.Data("""
        <!doctype html><title>media</title><meta name="viewport" content="width=device-width,initial-scale=1">
        <body style="margin:0;padding:120px 24px 24px 24px;">
        <button aria-label="Play fixture video" style="display:block;width:240px;height:64px;font-size:20px;" onclick="window.clicks=(window.clicks||0)+1;v.play().then(()=>window.playResult='playing',e=>{window.playResult='rejected';window.playErr=String(e);})">Play fixture video</button>
        <video id="video" playsinline muted loop preload="auto" width="160" height="160" src="data:video/mp4;base64,$MP4"></video>
        <script>window.v=document.getElementById('video');v.muted=true;window.playResult='idle';</script>
        </body>
    """.trimIndent())).apply { settings.javaScriptEnabled = true; settings.iosSettings.allowsInlineMediaPlayback = inline }
    private fun withScope(block: (CoroutineScope) -> Unit) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        try { block(scope) } finally { scope.cancel() }
    }

    companion object {
        // Original synthetic 16x16 blue H.264 baseline/yuv420p clip, two seconds,
        // generated with ffmpeg's color source; no network, audio, or third-party media.
        private const val MP4 = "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"
    }
}

private class GestureMediaAcknowledgement : NSObject() {
    var acknowledged = false
        private set
    @ObjCAction fun acknowledge() { check(NSThread.isMainThread); acknowledged = true }
}
