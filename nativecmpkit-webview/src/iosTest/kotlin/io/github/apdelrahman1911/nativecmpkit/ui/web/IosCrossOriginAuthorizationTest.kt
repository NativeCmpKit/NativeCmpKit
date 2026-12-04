// SPDX-License-Identifier: Apache-2.0
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package io.github.apdelrahman1911.nativecmpkit.ui.web

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import io.github.apdelrahman1911.nativecmpkit.ui.web.internal.*
import kotlinx.coroutines.*
import platform.Foundation.NSURL
import kotlin.test.*

/** Run in a fresh owned UIKit process with an owned `headers` HTTP fixture. */
class IosCrossOriginAuthorizationTest {
    @Test fun crossOriginRedirectNeverReceivesAuthorizationFromEitherPublicEntryPoint() {
        val fixture = IosContentPolicyFixture("headers")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val state = WebViewState(WebContent.NavigatorOnly).apply { settings.javaScriptEnabled = true }
        val navigator = WebViewNavigator(scope)
        var primary: Throwable? = null
        try {
            runApplicationUiTest {
                setContent { WebView(state, Modifier.fillMaxSize(), navigator = navigator) }
                waitForIdle()
                for (entry in listOf("state", "navigator")) {
                    val initial = "$entry-cross"
                    val terminal = "$initial-final"
                    assertNotEquals(NSURL.URLWithString(fixture.url(initial))?.port,
                        NSURL.URLWithString(fixture.url(terminal, 1))?.port)
                    runOnIdle {
                        if (entry == "state") state.content = WebContent.Url(fixture.url(initial), fixture.initialHeaders)
                        else navigator.loadUrl(fixture.url(initial), fixture.initialHeaders)
                    }
                    val observed = fixture.awaitStage(terminal) { counts ->
                        listOf("page", "script", "style", "image").all { counts.getValue(it) == 1 } && counts.getValue("pending") == 0
                    }
                    waitForNative {
                        val native = state.webView
                        native != null && !native.loading && native.URL?.absoluteString == fixture.url(terminal, 1) &&
                            native.title == fixture.title(terminal, observed) && state.loadingState == LoadingState.Finished &&
                            sameNativeObject(native.window, requireOwnedApplicationWindow())
                    }
                    val sent = fixture.stats(initial)
                    assertEquals(1, sent.getValue("redirect"))
                    assertEquals(1, sent.getValue("main_authorization"), "Positive control: initial request carried dummy auth")
                    for (key in listOf("main_authorization", "script_authorization", "style_authorization", "image_authorization", "unexpected_authorization")) {
                        assertEquals(0, fixture.stats(terminal).getValue(key), "Cross-origin $entry leaked Authorization: $key")
                    }
                    runOnIdle { assertTrue(state.errorsForCurrentRequest.isEmpty()) }
                }
            }
            fixture.complete()
        } catch (error: Throwable) { primary = error; throw error }
        finally { runWebViewCleanup(primary, { scope.cancel() }, { onApplicationMain { assertNull(state.webView) } }) }
    }
}
