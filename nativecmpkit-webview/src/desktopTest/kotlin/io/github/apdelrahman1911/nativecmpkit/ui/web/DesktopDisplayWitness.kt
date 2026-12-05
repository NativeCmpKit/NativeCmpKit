// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.ui.web

import java.awt.GraphicsEnvironment
import java.awt.Toolkit
import java.awt.Window
import javax.swing.SwingUtilities
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.*

/** Observe initialized runtime objects. Properties alone are requests, not renderer proof. */
internal object DesktopDisplayWitness {
    fun awt(window: Window, phase: String) {
        assertTrue(SwingUtilities.isEventDispatchThread())
        assertFalse(GraphicsEnvironment.isHeadless())
        assertTrue(window.isShowing)
        val environment = GraphicsEnvironment.getLocalGraphicsEnvironment()
        assertTrue(environment.screenDevices.isNotEmpty())
        val toolkit = Toolkit.getDefaultToolkit().javaClass.name
        val configuration = assertNotNull(window.graphicsConfiguration).javaClass.name
        val session = System.getenv("XDG_SESSION_TYPE")
        val wayland = System.getenv("WAYLAND_DISPLAY")
        val display = System.getenv("DISPLAY")
        val backend = when (toolkit) {
            "sun.awt.X11.XToolkit" -> {
                assertFalse(display.isNullOrBlank(), "XToolkit needs an X display even in a Wayland session")
                if (session == "wayland") "x11-in-wayland-session" else "x11"
            }
            "sun.awt.wl.WLToolkit" -> {
                assertFalse(wayland.isNullOrBlank(), "Native Wayland must identify its compositor socket")
                "native-wayland"
            }
            "sun.lwawt.macosx.LWCToolkit" -> "appkit"
            "sun.awt.windows.WToolkit" -> "win32"
            else -> error("Unclassified active AWT toolkit: $toolkit")
        }
        System.getProperty("nativecmpkit.test.expectedDisplayBackend")?.let { assertEquals(it, backend) }
        if (backend == "appkit") {
            when (System.getProperty("sun.java2d.metal")) {
                "true" -> assertContains(configuration, "MTLGraphicsConfig", message = "Metal flag must select a real Metal configuration")
                "false" -> if (System.getProperty("sun.java2d.opengl") == "true") {
                    assertContains(configuration, "CGLGraphicsConfig", message = "OpenGL flag must select a real CGL configuration")
                }
            }
        }
        println("NATIVECMPKIT_WEBVIEW_DISPLAY phase=$phase toolkit=$toolkit backend=$backend " +
            "environment=${environment.javaClass.name} configuration=$configuration " +
            "XDG_SESSION_TYPE=$session WAYLAND_DISPLAY=$wayland DISPLAY=$display " +
            "metal=${System.getProperty("sun.java2d.metal")} opengl=${System.getProperty("sun.java2d.opengl")}")
    }

    fun mounted(window: Window, phase: String): String {
        SwingUtilities.invokeAndWait { awt(window, phase) }
        return runBlocking {
            withTimeout(5_000) {
                onFxThread {
                    // The tests run on the classpath. Reflect only to avoid compile-time
                    // dependencies on non-exported JavaFX implementation packages.
                    val pipeline = assertNotNull(Class.forName("com.sun.prism.GraphicsPipeline")
                        .getMethod("getPipeline").invoke(null), "Initialized JFXPanel must have a graphics pipeline")
                    val actual = pipeline.javaClass.name
                    val order = Class.forName("com.sun.prism.impl.PrismSettings").getField("tryOrder").get(null)
                    assertNotNull(order)
                    val known = mapOf("sw" to "com.sun.prism.sw.SWPipeline", "es2" to "com.sun.prism.es2.ES2Pipeline",
                        "d3d" to "com.sun.prism.d3d.D3DPipeline", "mtl" to "com.sun.prism.mtl.MTLPipeline")
                    assertTrue(actual in known.values, "Unclassified actual JavaFX pipeline: $actual")
                    System.getProperty("prism.order")?.split(',')?.map(String::trim)?.let { requested ->
                        assertTrue(requested.any { known[it] == actual }, "Actual pipeline $actual did not match requested $requested")
                    }
                    println("NATIVECMPKIT_WEBVIEW_PRISM phase=$phase actual=$actual " +
                        "prism.order=${System.getProperty("prism.order")} PrismSettings.tryOrder=$order")
                    actual
                }
            }
        }
    }
}
