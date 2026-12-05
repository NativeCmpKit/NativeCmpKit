// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.ui.web

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.awt.ComposeWindow
import javafx.application.Platform
import javafx.scene.web.WebView as FxWebView
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.withTimeout
import java.awt.GraphicsEnvironment
import java.awt.SecondaryLoop
import java.awt.Toolkit
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.*

class DesktopWebViewStartupTest {
    @Test fun headlessHostReportsUnavailableBeforeMounting() = runFreshJvm("headless", headless = true)

    @Test fun missingJavaFxReportsTheRequiredRuntimeBeforeMounting() =
        runFreshJvm("missing-runtime", headless = false, includeJavaFx = false)

    @Test fun deferredStartupFailurePreservesTheCauseAndReportsAnActionableError() =
        runFreshJvm("startup-failure", headless = true)

    @Test fun cancelledInitializerKeepsLaterMountsOutOfTheNestedAwtLoop() =
        runFreshJvm("nested-cancellation", headless = true)

    @Test fun leavingCompositionBeforeTheQueuedStartupKeepsJavaFxCold() {
        assumeFalse("Run with a graphical session or Xvfb", GraphicsEnvironment.isHeadless())
        runFreshJvm("rapid-unmount", headless = false)
    }

    @Test fun coldComposeMountCreatesAViewAndCanRemoveAndRecreateIt() {
        assumeFalse("Run with a graphical session or Xvfb", GraphicsEnvironment.isHeadless())
        runFreshJvm("cold-remount", headless = false)
    }

    @Test fun macOsMetalAwtPipelineSurvivesColdMountAndRemount() = verifyMacPipeline(metal = true)

    @Test fun macOsOpenGlAwtPipelineSurvivesColdMountAndRemount() = verifyMacPipeline(metal = false)

    private fun verifyMacPipeline(metal: Boolean) {
        assumeTrue("macOS renderer witness requires AppKit", System.getProperty("os.name") == "Mac OS X")
        assumeFalse("A graphical session is required", GraphicsEnvironment.isHeadless())
        runDesktopWebViewTestJvm(DesktopWebViewStartupProbe::class.java, "cold-remount", false,
            forwardOutput = true, systemProperties = mapOf("sun.java2d.metal" to metal.toString(),
                "sun.java2d.opengl" to (!metal).toString(), "prism.verbose" to "true"))
    }

    private fun runFreshJvm(scenario: String, headless: Boolean, includeJavaFx: Boolean = true) =
        runDesktopWebViewTestJvm(
            DesktopWebViewStartupProbe::class.java,
            scenario,
            headless,
            includeJavaFx,
            forwardOutput = true,
        )
}

/** Child JVM so any JavaFX initialization and headless state are independent of the Gradle worker. */
internal object DesktopWebViewStartupProbe {
    @JvmStatic
    fun main(args: Array<String>) {
        val scenario = args.single()
        completeDesktopWebViewTestProbe(scenario) {
            when (scenario) {
                "headless" -> {
                    assertTrue(GraphicsEnvironment.isHeadless())
                    assertToolkitCold()
                    assertMountUnavailable()
                    assertToolkitCold()
                }
                "missing-runtime" -> {
                    assertFalse(GraphicsEnvironment.isHeadless())
                    for (name in listOf("javafx.scene.web.WebView", "javafx.embed.swing.JFXPanel")) {
                        assertFailsWith<ClassNotFoundException> { Class.forName(name, false, javaClass.classLoader) }
                    }
                    assertMountUnavailable()
                }
                "startup-failure" -> verifyStartupFailure()
                "nested-cancellation" -> verifyNestedCancellation()
                "rapid-unmount" -> verifyRapidUnmount()
                "cold-remount" -> verifyColdRemount()
                else -> error("Unknown startup scenario")
            }
        }
    }

    private fun assertMountUnavailable() {
        assertFalse(isDesktopWebViewAvailable())
        val recomposer = Recomposer(EmptyCoroutineContext)
        val composition = Composition(NoUiApplier(), recomposer)
        try {
            val error = assertFailsWith<IllegalStateException> {
                composition.setContent { WebView(WebViewState(WebContent.NavigatorOnly)) }
            }
            assertContains(error.message.orEmpty(), "graphical session")
            assertContains(error.message.orEmpty(), "JavaFX 21")
            assertContains(error.message.orEmpty(), "web/swing")
        } finally {
            composition.dispose()
            recomposer.cancel()
        }
    }

    private fun verifyStartupFailure() = runBlocking {
        assertToolkitCold()
        val startupFailure = UnsatisfiedLinkError("controlled JavaFX native startup failure")
        val error = assertFailsWith<IllegalStateException> {
            withTimeout(5_000) {
                createPanelOutsideComposition {
                    assertTrue(SwingUtilities.isEventDispatchThread())
                    throw startupFailure
                }
            }
        }
        assertSame(startupFailure, error.cause)
        assertContains(error.message.orEmpty(), "graphical session")
        assertContains(error.message.orEmpty(), "JavaFX 21")
        assertToolkitCold()
    }

    private fun verifyNestedCancellation() = runBlocking {
        withTimeout(5_000) {
            val entered = CompletableDeferred<SecondaryLoop>()
            var firstReturned = false // EDT-confined
            val first = launch {
                createPanelOutsideComposition {
                    val loop = Toolkit.getDefaultToolkit().systemEventQueue.createSecondaryLoop()
                    entered.complete(loop)
                    check(loop.enter())
                    firstReturned = true
                    error("Cancelled initializer")
                }
            }
            val loop = entered.await()
            // Post the exit after the second request has either queued an EDT
            // initializer or suspended waiting for the first one to return.
            val expected = IllegalStateException("Controlled second startup failure")
            val second = try {
                first.cancelAndJoin()
                async(start = CoroutineStart.UNDISPATCHED) {
                    assertFailsWith<IllegalStateException> {
                        createPanelOutsideComposition {
                            assertTrue(firstReturned, "Second initialization reentered the first")
                            throw expected
                        }
                    }
                }
            } finally {
                SwingUtilities.invokeLater { loop.exit() }
            }
            assertSame(expected, second.await().cause)
            assertToolkitCold()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun verifyRapidUnmount() {
        assertTrue(isDesktopWebViewAvailable())
        assertToolkitCold()
        val scheduler = TestCoroutineScheduler()
        val recomposer = Recomposer(StandardTestDispatcher(scheduler))
        val state = WebViewState(WebContent.NavigatorOnly)
        // Start the effect on this EDT turn and leave composition before invokeLater can run.
        SwingUtilities.invokeAndWait {
            val composition = Composition(NoUiApplier(), recomposer)
            try {
                composition.setContent {
                    WebView(state, onCreated = { error("A cancelled mount created a WebView") },
                        onDispose = { error("A cancelled mount acquired a WebView owner") })
                }
                scheduler.runCurrent()
                assertToolkitCold()
            } finally {
                composition.dispose()
                recomposer.cancel()
                scheduler.runCurrent()
            }
        }
        SwingUtilities.invokeAndWait {} // Drain the queued initializer before checking the toolkit again.
        assertToolkitCold()
        assertNull(state.webView)
    }

    private fun verifyColdRemount() {
        assertTrue(isDesktopWebViewAvailable())
        assertToolkitCold()
        val mounted = mutableStateOf(false)
        val initialComposition = CountDownLatch(1)
        val state = WebViewState(WebContent.NavigatorOnly)
        val created = LinkedBlockingQueue<FxWebView>()
        val disposed = LinkedBlockingQueue<FxWebView>()
        lateinit var host: ComposeWindow
        val window = BoundedDesktopAwtWindow(
            schedule = { SwingUtilities.invokeLater(it) },
            create = { ComposeWindow().also { host = it } },
            configure = {
                it.setSize(240, 180)
                it.setContent {
                    SideEffect { initialComposition.countDown() }
                    if (mounted.value) WebView(
                        state,
                        onCreated = { created.add(assertNotNull(state.webView)) },
                        onDispose = { disposed.add(assertNotNull(state.webView)) },
                    )
                }
                it.isVisible = true
            },
            dispose = { it.dispose() },
        )
        val second = try {
            window.awaitCreated(15_000)
            assertTrue(initialComposition.await(10, TimeUnit.SECONDS), "Initial Compose content did not run")
            SwingUtilities.invokeAndWait {
                assertToolkitCold()
                DesktopDisplayWitness.awt(host, "before-cold-mount")
                mounted.value = true
            }
            val first = assertNotNull(created.poll(15, TimeUnit.SECONDS), "Cold mount did not create a JavaFX view")
            val coldPipeline = DesktopDisplayWitness.mounted(host, "cold-mount")
            SwingUtilities.invokeAndWait { mounted.value = false }
            assertSame(first, disposed.poll(10, TimeUnit.SECONDS), "First mount was not disposed")
            assertDetached(state)
            SwingUtilities.invokeAndWait { mounted.value = true }
            assertNotNull(created.poll(10, TimeUnit.SECONDS), "Remount did not create a JavaFX view").also {
                assertNotSame(first, it)
                assertEquals(coldPipeline, DesktopDisplayWitness.mounted(host, "remount"),
                    "Remount must retain the same initialized JavaFX graphics pipeline")
            }
        } finally {
            window.close(10_000)
        }
        assertSame(second, disposed.poll(10, TimeUnit.SECONDS), "Remount was not disposed")
        assertDetached(state)
        assertTrue(created.isEmpty(), "Unexpected extra creation callback")
        assertTrue(disposed.isEmpty(), "Unexpected extra disposal callback")
    }

    private fun assertDetached(state: WebViewState) = runBlocking {
        withTimeout(5_000) { onFxThread { assertNull(state.webView) } }
    }

    private fun assertToolkitCold() {
        assertFailsWith<IllegalStateException> { Platform.runLater {} }
    }

    private class NoUiApplier : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = error("Unexpected native view")
        override fun insertBottomUp(index: Int, instance: Unit) = error("Unexpected native view")
        override fun remove(index: Int, count: Int) = error("Unexpected native view")
        override fun move(from: Int, to: Int, count: Int) = error("Unexpected native view")
        override fun onClear() = Unit
    }
}
