package io.github.nativra.sample.screens

import io.github.nativra.ui.web.CookieManager
import kotlinx.browser.window

internal actual fun CookieManager.browserCookieScope(): BrowserCookieScope? =
    BrowserCookieScope(window.location.href, ::removeCookiesSetByThisManager)
