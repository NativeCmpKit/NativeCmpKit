// SPDX-License-Identifier: Apache-2.0
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.ui.web

import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.objcPtr
import platform.UIKit.UIDevice
import platform.WebKit.WKFrameInfo
import platform.WebKit.WKMediaCaptureType
import platform.WebKit.WKPermissionDecision
import platform.WebKit.WKSecurityOrigin
import platform.WebKit.WKUIDelegateProtocol
import platform.WebKit.WKWebView
import platform.darwin.NSObject
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.WeakReference

internal fun supportsIosMediaCapturePermissions(): Boolean =
    (UIDevice.currentDevice.systemVersion.substringBefore('.').toIntOrNull() ?: 0) >= 15

@OptIn(ExperimentalNativeApi::class)
internal class IosMediaCaptureUiDelegate(
    state: WebViewState,
    private val fallbackDelegate: WKUIDelegateProtocol? = null,
) : NSObject(), WKUIDelegateProtocol {
    private val owner = WeakReference(state)

    // WebKit checks optional selectors before dispatch. Objective-C forwards only
    // selectors this wrapper does not implement, so media capture stays here.
    override fun respondsToSelector(aSelector: COpaquePointer?): Boolean =
        super.respondsToSelector(aSelector) || fallbackDelegate?.respondsToSelector(aSelector) == true

    override fun forwardingTargetForSelector(aSelector: COpaquePointer?): Any? =
        fallbackDelegate?.takeIf { it.respondsToSelector(aSelector) }
            ?: super.forwardingTargetForSelector(aSelector)

    override fun webView(
        webView: WKWebView,
        requestMediaCapturePermissionForOrigin: WKSecurityOrigin,
        initiatedByFrame: WKFrameInfo,
        type: WKMediaCaptureType,
        decisionHandler: (WKPermissionDecision) -> Unit,
    ) {
        decisionHandler(decisionFor(webView))
    }

    internal fun decisionFor(webView: WKWebView): WKPermissionDecision {
        val state = owner.get() ?: return WKPermissionDecision.WKPermissionDecisionDeny
        if (!hasSameNativeWebView(state.webView, webView) || webView.UIDelegate?.objcPtr() != objcPtr()) {
            return WKPermissionDecision.WKPermissionDecisionDeny
        }
        return when (state.settings.iosSettings.mediaCapturePermissionPolicy) {
            IosMediaCapturePermissionPolicy.Prompt -> WKPermissionDecision.WKPermissionDecisionPrompt
            IosMediaCapturePermissionPolicy.Grant -> WKPermissionDecision.WKPermissionDecisionGrant
            IosMediaCapturePermissionPolicy.Deny -> WKPermissionDecision.WKPermissionDecisionDeny
        }
    }
}
