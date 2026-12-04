// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.ui.web

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.*

/** Separate from the hash-pinned historical policy matrix. Requires a real Android WebView. */
@RunWith(AndroidJUnit4::class)
class AndroidCrossOriginAuthorizationTest {
    @Test fun crossOriginRedirectNeverReceivesAuthorizationFromEitherPublicEntryPoint() {
        OwnedWebViewContentPolicyHttpFixture.create("headers").use { server ->
            val state = WebViewState(WebContent.NavigatorOnly).apply { settings.javaScriptEnabled = true }
            val fixture = AndroidLifetimeFixture(state)
            var host: ActivityLease? = null
            var primary: Throwable? = null
            try {
                val own = ActivityLease(fixture).also { host = it }
                own.awaitCreated()
                for (entry in listOf("state", "navigator")) {
                    val initial = "$entry-cross"
                    val terminal = "$initial-final"
                    assertNotEquals(java.net.URI(server.url(initial)).port, java.net.URI(server.url(terminal, 1)).port)
                    onMain {
                        if (entry == "state") state.content = WebContent.Url(server.url(initial), server.initialHeaders)
                        else fixture.navigator.loadUrl(server.url(initial), server.initialHeaders)
                    }
                    await("Cross-origin document and all resources reached the second listener") {
                        val observed = server.stats(terminal)
                        listOf("page", "script", "style", "image").all { observed.getValue(it) == 1 } &&
                            observed.getValue("pending") == 0 && onMain {
                                state.webView?.isAttachedToWindow == true &&
                                    state.webView?.url == server.url(terminal, 1) &&
                                    state.pageTitle == server.title(terminal, observed) &&
                                    state.loadingState == LoadingState.Finished
                            }
                    }
                    val sent = server.stats(initial)
                    assertEquals(1, sent.getValue("redirect"))
                    assertEquals(1, sent.getValue("main_authorization"), "Positive control: initial request carried dummy auth")
                    val received = server.stats(terminal)
                    for (key in listOf("main_authorization", "script_authorization", "style_authorization", "image_authorization", "unexpected_authorization")) {
                        assertEquals(0, received.getValue(key), "Cross-origin $entry leaked Authorization: $key")
                    }
                    onMain { assertTrue(state.errorsForCurrentRequest.isEmpty()) }
                }
                own.unmount()
                own.assertResumed()
                server.report()
            } catch (error: Throwable) { primary = error; throw error }
            finally { runWebViewCleanup(primary, { host?.close() }, { onMain { assertNull(state.webView) } }) }
        }
    }
}
