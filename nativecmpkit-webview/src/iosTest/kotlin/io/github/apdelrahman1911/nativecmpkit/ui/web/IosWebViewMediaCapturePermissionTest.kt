// SPDX-License-Identifier: Apache-2.0
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.ui.web

import androidx.compose.runtime.mutableStateOf
import io.github.apdelrahman1911.nativecmpkit.ui.web.internal.requireOwnedApplicationWindow
import io.github.apdelrahman1911.nativecmpkit.ui.web.internal.runApplicationUiTest
import io.github.apdelrahman1911.nativecmpkit.ui.web.internal.sameNativeObject
import io.github.apdelrahman1911.nativecmpkit.ui.web.internal.waitForNative
import kotlinx.cinterop.objcPtr
import platform.CoreGraphics.CGRectMake
import platform.WebKit.WKFrameInfo
import platform.WebKit.WKMediaCaptureType
import platform.WebKit.WKPermissionDecision
import platform.WebKit.WKSecurityOrigin
import platform.WebKit.WKUIDelegateProtocol
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.WebKit.WKWebsiteDataStore
import platform.darwin.NSObject
import platform.objc.sel_registerName
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IosWebViewMediaCapturePermissionTest {
    @Test
    fun factoryInstallsDelegateBeforeOnCreatedAndReleaseClearsIt() = runApplicationUiTest {
        val state = WebViewState(WebContent.NavigatorOnly)
        val mounted = mutableStateOf(true)
        state.settings.iosSettings.allowsInlineMediaPlayback = false
        var createdView: WKWebView? = null

        setContent {
            if (mounted.value) {
                WebView(state, onCreated = {
                    val view = assertNotNull(state.webView)
                    createdView = view
                    assertEquals(state.objcPtr(), view.navigationDelegate?.objcPtr())
                    if (supportsIosMediaCapturePermissions()) {
                        assertEquals(assertNotNull(state.nativeUiDelegate).objcPtr(), view.UIDelegate?.objcPtr())
                    } else {
                        assertNull(view.UIDelegate)
                    }
                    assertFalse(view.configuration.allowsInlineMediaPlayback)
                    assertTrue(sameNativeObject(WKWebsiteDataStore.defaultDataStore(), view.configuration.websiteDataStore))
                })
            }
        }
        waitForIdle()
        waitForNative { sameNativeObject(state.webView?.window, requireOwnedApplicationWindow()) }

        val (view, delegate) = runOnIdle {
            val view = assertNotNull(createdView)
            val delegate = state.nativeUiDelegate
            if (supportsIosMediaCapturePermissions()) {
                assertNotNull(delegate)
                val selector = sel_registerName("webView:requestMediaCapturePermissionForOrigin:initiatedByFrame:type:decisionHandler:")
                assertTrue(delegate.respondsToSelector(selector))
                assertEquals(WKPermissionDecision.WKPermissionDecisionPrompt, delegate.decisionFor(view))
                state.settings.iosSettings.mediaCapturePermissionPolicy = IosMediaCapturePermissionPolicy.Deny
                assertEquals(WKPermissionDecision.WKPermissionDecisionDeny, delegate.decisionFor(view))
                state.settings.iosSettings.mediaCapturePermissionPolicy = IosMediaCapturePermissionPolicy.Grant
                assertEquals(WKPermissionDecision.WKPermissionDecisionGrant, delegate.decisionFor(view))

                val foreign = WKWebView(CGRectMake(0.0, 0.0, 0.0, 0.0), WKWebViewConfiguration())
                foreign.UIDelegate = delegate
                assertEquals(WKPermissionDecision.WKPermissionDecisionDeny, delegate.decisionFor(foreign))
                foreign.UIDelegate = null
            }
            mounted.value = false
            view to delegate
        }
        waitForIdle()
        waitForNative { state.webView == null }
        runOnIdle {
            assertNull(view.UIDelegate)
            assertNull(view.navigationDelegate)
            assertNull(state.nativeUiDelegate)
            if (delegate != null) {
                assertEquals(WKPermissionDecision.WKPermissionDecisionDeny, delegate.decisionFor(view))
            }
        }
    }

    @Test
    fun callerDelegateReceivesDialogsWhileWrapperEnforcesMediaPolicy() = runApplicationUiTest {
        val state = WebViewState(WebContent.NavigatorOnly)
        state.settings.javaScriptEnabled = true
        state.settings.iosSettings.mediaCapturePermissionPolicy = IosMediaCapturePermissionPolicy.Deny
        val mounted = mutableStateOf(true)
        val callerDelegate = CallerUiDelegate()
        var createdView: WKWebView? = null

        setContent {
            if (mounted.value) {
                WebView(state, onCreated = {
                    val view = assertNotNull(state.webView)
                    createdView = view
                    if (supportsIosMediaCapturePermissions()) {
                        val installed = assertNotNull(state.nativeUiDelegate)
                        assertEquals(installed.objcPtr(), view.UIDelegate?.objcPtr())
                        assertFalse(sameNativeObject(installed, callerDelegate))
                    }
                    view.UIDelegate = callerDelegate
                })
            }
        }
        waitForIdle()
        waitForNative { sameNativeObject(state.webView?.window, requireOwnedApplicationWindow()) }
        val view = runOnIdle {
            val view = assertNotNull(createdView)
            if (supportsIosMediaCapturePermissions()) {
                val wrapper = assertNotNull(state.nativeUiDelegate)
                assertEquals(wrapper.objcPtr(), view.UIDelegate?.objcPtr())
                assertFalse(sameNativeObject(wrapper, callerDelegate))
                assertFalse(wrapper.respondsToSelector(sel_registerName("webViewDidClose:")))
            } else {
                assertTrue(sameNativeObject(callerDelegate, view.UIDelegate as? NSObject))
            }
            state.content = WebContent.Data("<script>alert('forwarded dialog')</script>")
            view
        }
        waitForNative { callerDelegate.alertFrame != null }
        runOnIdle {
            assertEquals("forwarded dialog", callerDelegate.alertMessage)
            if (supportsIosMediaCapturePermissions()) {
                val frame = assertNotNull(callerDelegate.alertFrame)
                val installed = assertNotNull(view.UIDelegate)
                var decision: WKPermissionDecision? = null
                installed.webView(
                    view, frame.securityOrigin, frame, WKMediaCaptureType.WKMediaCaptureTypeCamera,
                ) { decision = it }
                assertEquals(WKPermissionDecision.WKPermissionDecisionDeny, decision)
                assertFalse(callerDelegate.mediaPermissionRequested)
            }
            mounted.value = false
        }
        waitForIdle()
        waitForNative { state.webView == null }
        runOnIdle {
            if (supportsIosMediaCapturePermissions()) {
                assertNull(view.UIDelegate)
            } else {
                assertTrue(sameNativeObject(callerDelegate, view.UIDelegate as? NSObject))
            }
            assertNull(state.nativeUiDelegate)
        }
    }

    private class CallerUiDelegate : NSObject(), WKUIDelegateProtocol {
        var alertMessage: String? = null
        var alertFrame: WKFrameInfo? = null
        var mediaPermissionRequested = false

        override fun webView(
            webView: WKWebView,
            runJavaScriptAlertPanelWithMessage: String,
            initiatedByFrame: WKFrameInfo,
            completionHandler: () -> Unit,
        ) {
            alertMessage = runJavaScriptAlertPanelWithMessage
            alertFrame = initiatedByFrame
            completionHandler()
        }

        override fun webView(
            webView: WKWebView,
            requestMediaCapturePermissionForOrigin: WKSecurityOrigin,
            initiatedByFrame: WKFrameInfo,
            type: WKMediaCaptureType,
            decisionHandler: (WKPermissionDecision) -> Unit,
        ) {
            mediaPermissionRequested = true
            decisionHandler(WKPermissionDecision.WKPermissionDecisionGrant)
        }
    }
}
