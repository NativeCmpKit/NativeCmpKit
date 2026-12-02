// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.ui.web

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.awt.ComposeWindow
import javafx.application.Platform
import org.junit.Assume.assumeFalse
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.withTimeout
import java.awt.GraphicsEnvironment
import java.io.File
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.system.exitProcess
import kotlin.test.*

class DesktopWebViewStartupTest {
    @Test fun headlessHostReportsUnavailableBeforeMounting() = runFreshJvm("headless", headless = true)

    @Test fun missingJavaFxReportsTheRequiredRuntimeBeforeMounting() =
        runFreshJvm("missing-runtime", headless = false, includeJavaFx = false)

    @Test fun deferredStartupFailurePreservesTheCauseAndReportsAnActionableError() =
        runFreshJvm("startup-failure", headless = true)

    @Test fun leavingCompositionBeforeTheQueuedStartupKeepsJavaFxCold() {
        assumeFalse("Run with a graphical session or Xvfb", GraphicsEnvironment.isHeadless())
        runFreshJvm("rapid-unmount", headless = false)
    }

    @Test fun coldComposeMountCreatesAViewAndCanRemoveAndRecreateIt() {
        assumeFalse("Run with a graphical session or Xvfb", GraphicsEnvironment.isHeadless())
        runFreshJvm("cold-remount", headless = false)
    }

    private fun runFreshJvm(scenario: String, headless: Boolean, includeJavaFx: Boolean = true) {
        val classpath = (
            System.getProperty("java.class.path").split(File.pathSeparator) +
                generateSequence(javaClass.classLoader) { it.parent }.filterIsInstance<URLClassLoader>()
                    .flatMap { it.urLs.asSequence() }.filter { it.protocol == "file" }
                    .map { Path.of(it.toURI()).toString() }.toList()
            ).distinct().filter { includeJavaFx || !File(it).name.startsWith("javafx-") }
        val java = Path.of(System.getProperty("java.home"), "bin", if (File.separatorChar == '\\') "java.exe" else "java")
        val directory = Files.createTempDirectory("desktop-webview-startup-")
        val output = directory.resolve("child.log")
        val argFile = directory.resolve("java.args")
        try {
            val arguments = listOf("-Xmx256m", "-Djava.awt.headless=$headless", "-cp",
                classpath.joinToString(File.pathSeparator), DesktopWebViewStartupProbe::class.java.name, scenario)
            Files.writeString(argFile, arguments.joinToString("\n") {
                "\"" + it.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
            } + "\n")
            val process = ProcessBuilder(java.toString(), "@$argFile")
                .redirectErrorStream(true).redirectOutput(output.toFile()).start()
            try {
                assertTrue(process.waitFor(60, TimeUnit.SECONDS), "$scenario timed out")
                val log = Files.readString(output)
                assertEquals(0, process.exitValue(), log)
                assertTrue(log.lineSequence().any { it == "Desktop WebView startup verified: $scenario" }, log)
            } finally {
                if (process.isAlive) {
                    process.destroyForcibly()
                    assertTrue(process.waitFor(10, TimeUnit.SECONDS), "$scenario JVM did not terminate")
                }
            }
        } finally {
            Files.deleteIfExists(output)
            Files.deleteIfExists(argFile)
            Files.deleteIfExists(directory)
        }
    }
}

/** Child JVM so any JavaFX initialization and headless state are independent of the Gradle worker. */
internal object DesktopWebViewStartupProbe {
    @JvmStatic
    fun main(args: Array<String>) {
        try {
            when (val scenario = args.single()) {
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
                "rapid-unmount" -> verifyRapidUnmount()
                "cold-remount" -> verifyColdRemount()
                else -> error("Unknown startup scenario")
            }
            println("Desktop WebView startup verified: ${args.single()}")
            exitProcess(0)
        } catch (error: Throwable) {
            error.printStackTrace()
            exitProcess(1)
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
        val mounted = mutableStateOf(true)
        val state = WebViewState(WebContent.NavigatorOnly)
        val firstCreated = CountDownLatch(1)
        val firstDisposed = CountDownLatch(1)
        val secondCreated = CountDownLatch(1)
        val secondDisposed = CountDownLatch(1)
        lateinit var window: ComposeWindow
        var firstView: Any? = null
        SwingUtilities.invokeAndWait {
            window = ComposeWindow()
            window.setSize(240, 180)
            window.setContent {
                if (mounted.value) WebView(state, onCreated = {
                    val attached = assertNotNull(state.webView)
                    if (firstView == null) {
                        firstView = attached
                        firstCreated.countDown()
                    } else {
                        assertNotSame(firstView, attached)
                        secondCreated.countDown()
                    }
                }, onDispose = {
                    if (firstDisposed.count > 0) firstDisposed.countDown() else secondDisposed.countDown()
                })
            }
            window.isVisible = true
        }
        try {
            assertTrue(firstCreated.await(15, TimeUnit.SECONDS), "Cold Compose mount did not create a JavaFX view")
            SwingUtilities.invokeAndWait { mounted.value = false }
            assertTrue(firstDisposed.await(10, TimeUnit.SECONDS), "First mount was not disposed")
            assertDetached(state)
            SwingUtilities.invokeAndWait { mounted.value = true }
            assertTrue(secondCreated.await(10, TimeUnit.SECONDS), "Remount did not create a JavaFX view")
        } finally {
            SwingUtilities.invokeAndWait { window.dispose() }
        }
        assertTrue(secondDisposed.await(10, TimeUnit.SECONDS), "Remount was not disposed")
        assertDetached(state)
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
