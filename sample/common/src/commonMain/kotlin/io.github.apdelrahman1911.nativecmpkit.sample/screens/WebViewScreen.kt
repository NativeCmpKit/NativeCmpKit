// Modified for nativeCmpkit migration (2026-10-24): sample identity only.
package io.github.apdelrahman1911.nativecmpkit.sample.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.apdelrahman1911.nativecmpkit.sample.currentPlatform
import io.github.apdelrahman1911.nativecmpkit.ui.button.AdaptiveIconButton
import io.github.apdelrahman1911.nativecmpkit.ui.toggle.AdaptiveSwitch
import io.github.apdelrahman1911.nativecmpkit.ui.ExperimentalNativeCmpKitUiApi
import io.github.apdelrahman1911.nativecmpkit.ui.navigation.UIKitUIBarButtonItem
import io.github.apdelrahman1911.nativecmpkit.ui.toolbar.AdaptiveToolbar
import io.github.apdelrahman1911.nativecmpkit.ui.uikit.UIKitImage
import io.github.apdelrahman1911.nativecmpkit.sf.symbols.SFSymbol
import io.github.apdelrahman1911.nativecmpkit.ui.web.Cookie
import io.github.apdelrahman1911.nativecmpkit.ui.web.CookieManager
import io.github.apdelrahman1911.nativecmpkit.ui.web.LoadingState
import io.github.apdelrahman1911.nativecmpkit.ui.web.WebView
import io.github.apdelrahman1911.nativecmpkit.ui.web.rememberWebViewNavigator
import io.github.apdelrahman1911.nativecmpkit.ui.web.rememberWebViewStateWithHTMLData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val DEMO_COOKIE = "nativecmpkit"
private const val NATIVE_COOKIE_URL = "https://example.test/"

internal class BrowserCookieScope(val url: String, val clear: suspend () -> Unit)

internal expect fun CookieManager.browserCookieScope(): BrowserCookieScope?

private val INITIAL_URL =
    if (currentPlatform.isWeb)
        "https://en.wikipedia.org/wiki/Main_Page/"
    else
        "https://github.com/NativeCmpKit/NativeCmpKit"

private val SECOND_HTML = """
    <!DOCTYPE html>
    <html>
    <head>
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <title>NativeCmpKit Second Page</title>
    </head>
    <body><h1 id="second">Second deterministic page</h1></body>
    </html>
""".trimIndent()

private val DUMMY_HTML = """
    <!DOCTYPE html>
    <html>
    <head>
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <title>NativeCmpKit WebView Demo</title>
        <style>
            body {
                font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;
                margin: 0;
                padding: 24px;
                background: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
                color: #fff;
                min-height: 100vh;
            }
            h1 { margin-top: 0; }
            .card {
                background: rgba(255,255,255,0.15);
                border-radius: 12px;
                padding: 16px;
                margin: 12px 0;
                backdrop-filter: blur(10px);
            }
            a { color: #ffd700; }
            ul { padding-left: 20px; }
            li { margin: 6px 0; }
        </style>
    </head>
    <body>
        <h1>NativeCmpKit WebView</h1>
        <div class="card">
            <h2>Hello from loadHtml!</h2>
            <p>This page was loaded using <strong>navigator.loadHtml()</strong> with inline HTML content.</p>
        </div>
        <div class="card">
            <h3>Navigation Test</h3>
            <p>Try using the navigation buttons below:</p>
            <ul>
                <li><strong>Back / Forward</strong> – navigate through history</li>
                <li><strong>Reload</strong> – reload this page</li>
                <li><strong>Stop</strong> – stop loading</li>
                <li><strong>Load URL</strong> – load a remote URL</li>
                <li><strong>Load second HTML page</strong> – load a different local page</li>
            </ul>
        </div>
        <div class="card">
            <p>Visit <a href="https://github.com/nickel-lang/nickel">a link</a> to test in-page navigation.</p>
        </div>
    </body>
    </html>
""".trimIndent()

@OptIn(ExperimentalMaterial3Api::class, ExperimentalNativeCmpKitUiApi::class)
@Composable
fun WebViewScreen(
    navigateBack: () -> Unit
) {
    val state = rememberWebViewStateWithHTMLData(data = DUMMY_HTML)
    val navigator = rememberWebViewNavigator()
    val scope = rememberCoroutineScope()
    var cookieStatus by remember { mutableStateOf("No cookie operation") }
    var javaScriptEnabled by remember { mutableStateOf(true) }

    fun runCookieOperation(operation: suspend CookieManager.() -> String) {
        scope.launch {
            cookieStatus = try {
                state.cookieManager.operation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                "Cookie operation failed: ${error.message ?: "Unknown error"}"
            }
        }
    }

    val iosItems by remember(navigator.canGoBack, navigator.canGoForward) {
        mutableStateOf(
            listOf(
                UIKitUIBarButtonItem(
                    image = UIKitImage.SystemName(SFSymbol.chevronLeft),
                    enabled = navigator.canGoBack,
                    accessibilityLabel = "Navigate Back",
                    onClick = { navigator.navigateBack() },
                ),
                UIKitUIBarButtonItem(
                    image = UIKitImage.SystemName(SFSymbol.chevronRight),
                    enabled = navigator.canGoForward,
                    accessibilityLabel = "Navigate Forward",
                    onClick = { navigator.navigateForward() },
                ),
                UIKitUIBarButtonItem.flexibleSpace(),
                UIKitUIBarButtonItem(
                    image = UIKitImage.SystemName(SFSymbol.arrowClockwise),
                    accessibilityLabel = "Reload",
                    onClick = { navigator.reload() },
                ),
                UIKitUIBarButtonItem.flexibleSpace(),
                UIKitUIBarButtonItem(
                    image = UIKitImage.SystemName(SFSymbol.xmark),
                    accessibilityLabel = "Stop Loading",
                    onClick = { navigator.stopLoading() },
                ),
                UIKitUIBarButtonItem.flexibleSpace(),
                UIKitUIBarButtonItem(
                    image = UIKitImage.SystemName(SFSymbol.globe),
                    accessibilityLabel = "Load URL",
                    onClick = { navigator.loadUrl(INITIAL_URL) },
                ),
            )
        )
    }

    LaunchedEffect(Unit) {
        state.settings.javaScriptEnabled = true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    AdaptiveIconButton(onClick = { navigateBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    AdaptiveIconButton(
                        onClick = {
                            runCookieOperation {
                                val url = browserCookieScope()?.url ?: NATIVE_COOKIE_URL
                                setCookie(url, Cookie(name = DEMO_COOKIE, value = "1"))
                                val cookie = getCookies(url).firstOrNull { it.name == DEMO_COOKIE }
                                cookie?.let { "${it.name}=${it.value}" } ?: "Demo cookie is unavailable"
                            }
                        },
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = "Set and read cookie")
                    }
                    AdaptiveIconButton(
                        onClick = { navigator.loadUrl("https://nonexistent.invalid/") },
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = "Load invalid URL")
                    }
                    AdaptiveIconButton(
                        onClick = {
                            state.evaluateJavascript(
                                """
                                (() => {
                                    const heading = document.getElementById("second");
                                    const rect = heading && heading.getBoundingClientRect();
                                    if (rect && rect.width > 0 && rect.height > 0 &&
                                        rect.bottom > 0 && rect.top < window.innerHeight &&
                                        rect.right > 0 && rect.left < window.innerWidth) {
                                        return document.title + " · " + heading.innerText;
                                    }
                                    return document.title;
                                })()
                                """.trimIndent()
                            ) { result ->
                                cookieStatus = "JS: ${result ?: "null"}"
                            }
                        },
                    ) {
                        Icon(Icons.Filled.Build, contentDescription = "Evaluate JavaScript title")
                    }
                    AdaptiveIconButton(
                        onClick = {
                            runCookieOperation {
                                val browser = browserCookieScope()
                                if (browser == null) {
                                    removeAllCookies()
                                    "Cookies cleared"
                                } else {
                                    browser.clear()
                                    "Cleared cookies set by this demo"
                                }
                            }
                        },
                    ) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = if (currentPlatform.isWeb) "Clear demo cookies" else "Clear cookies",
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = state.pageTitle ?: "Web View",
                            color = MaterialTheme.colorScheme.onBackground,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val loading = when (state.loadingState) {
                            is LoadingState.Initializing -> "Initializing"
                            is LoadingState.Loading -> "Loading"
                            is LoadingState.Finished -> "Finished"
                        }
                        Text(
                            text = "$loading · errors ${state.errorsForCurrentRequest.size} · back ${navigator.canGoBack} · $cookieStatus",
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.systemBars)
            .windowInsetsPadding(WindowInsets.ime)
            .testTag("screen.web-view")
    ) { paddingValues ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(MaterialTheme.colorScheme.background)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable {
                        javaScriptEnabled = !javaScriptEnabled
                        state.settings.javaScriptEnabled = javaScriptEnabled
                    },
                ) {
                    Text(
                        text = "JavaScript: ${if (javaScriptEnabled) "on" else "off"}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    AdaptiveSwitch(
                        checked = javaScriptEnabled,
                        onCheckedChange = {
                            javaScriptEnabled = it
                            state.settings.javaScriptEnabled = it
                        },
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = { navigator.loadHtml(SECOND_HTML) }) {
                    Text("Load second HTML page")
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                WebView(
                    state = state,
                    navigator = navigator,
                    modifier = Modifier.fillMaxSize(),
                )

                val loadingState = state.loadingState
                if (loadingState is LoadingState.Loading) {
                    val progress = loadingState.progress
                    if (progress in 0.0f..1.0f) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                        )
                    }
                }

                AdaptiveToolbar(
                    expanded = true,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 16.dp),
                    content = {
                        AdaptiveIconButton(
                            onClick = { navigator.navigateBack() },
                            enabled = navigator.canGoBack,
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Navigate Back")
                        }
                        AdaptiveIconButton(
                            onClick = { navigator.navigateForward() },
                            enabled = navigator.canGoForward,
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Navigate Forward")
                        }
                        AdaptiveIconButton(onClick = { navigator.reload() }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Reload")
                        }
                        AdaptiveIconButton(onClick = { navigator.stopLoading() }) {
                            Icon(Icons.Filled.Close, contentDescription = "Stop Loading")
                        }
                        AdaptiveIconButton(onClick = { navigator.loadUrl(INITIAL_URL) }) {
                            Icon(Icons.Filled.Language, contentDescription = "Load URL")
                        }
                    },
                    iosItems = iosItems,
                )
            }
        }
    }
}