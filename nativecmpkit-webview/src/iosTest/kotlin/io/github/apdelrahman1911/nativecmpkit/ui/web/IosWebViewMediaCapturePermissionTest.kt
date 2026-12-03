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
import platform.WebKit.WKPermissionDecision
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
    fun releasePreservesCallerInstalledDelegate() = runApplicationUiTest {
        val state = WebViewState(WebContent.NavigatorOnly)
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
            assertTrue(sameNativeObject(callerDelegate, view.UIDelegate))
            mounted.value = false
            view
        }
        waitForIdle()
        waitForNative { state.webView == null }
        runOnIdle {
            assertTrue(sameNativeObject(callerDelegate, view.UIDelegate))
            assertNull(state.nativeUiDelegate)
        }
    }

    private class CallerUiDelegate : NSObject(), WKUIDelegateProtocol
}
