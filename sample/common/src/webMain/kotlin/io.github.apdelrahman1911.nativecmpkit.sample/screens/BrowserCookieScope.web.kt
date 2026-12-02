package io.github.apdelrahman1911.nativecmpkit.sample.screens

import io.github.apdelrahman1911.nativecmpkit.ui.web.CookieManager
import kotlinx.browser.window

internal actual fun CookieManager.browserCookieScope(): BrowserCookieScope? =
    BrowserCookieScope(window.location.href, ::removeCookiesSetByThisManager)
