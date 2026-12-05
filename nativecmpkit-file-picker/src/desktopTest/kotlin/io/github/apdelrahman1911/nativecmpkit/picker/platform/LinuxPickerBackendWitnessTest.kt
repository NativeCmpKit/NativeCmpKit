// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.picker.platform

import java.awt.GraphicsEnvironment
import java.awt.Toolkit
import java.nio.file.Path
import java.nio.file.Files
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.channels.SocketChannel
import java.util.concurrent.FutureTask
import javax.swing.JFrame
import javax.swing.SwingUtilities
import org.junit.Assume.assumeTrue
import kotlin.test.*

/** A real Wayland session is required; changing XDG_SESSION_TYPE alone is not a test setup. */
class LinuxPickerBackendWitnessTest {
    @Test fun waylandSessionRecordsXwaylandLeaseOrExplicitUnsupportedNativeToolkit() {
        assumeTrue("Wayland-session host only; Xvfb is zero Wayland executions",
            System.getProperty("os.name") == "Linux" && System.getenv("XDG_SESSION_TYPE") == "wayland")
        assertFalse(GraphicsEnvironment.isHeadless())
        val socketName = assertNotNull(System.getenv("WAYLAND_DISPLAY"))
        val socket = Path.of(socketName).let { if (it.isAbsolute) it else Path.of(assertNotNull(System.getenv("XDG_RUNTIME_DIR"))).resolve(it) }
        assertTrue(Files.exists(socket), "The declared Wayland compositor socket must exist")
        SocketChannel.open(StandardProtocolFamily.UNIX).use { connection ->
            assertTrue(connection.connect(UnixDomainSocketAddress.of(socket)), "The declared compositor socket must accept a real connection")
        }
        val toolkit = Toolkit.getDefaultToolkit().javaClass.name
        val frame = edt { JFrame("NativeCmpKit Wayland parent witness").apply { setSize(200, 120); isVisible = true } }
        try {
            when (toolkit) {
                "sun.awt.X11.XToolkit" -> {
                    assertFalse(System.getenv("DISPLAY").isNullOrBlank())
                    val id = edt { NativeFilePickerBridge.acquireParent(frame) }
                    try { assertTrue(id > 0) } finally { NativeFilePickerBridge.releaseParent(id) }
                    println("NATIVECMPKIT_PICKER_WAYLAND toolkit=$toolkit parent=x11 session=wayland nativeWaylandExport=false")
                }
                "sun.awt.wl.WLToolkit" -> edt {
                    val error = assertFailsWith<NativePickerParentUnsupported> { NativeFilePickerBridge.acquireParent(frame) }
                    assertContains(error.message.orEmpty(), "owned xdg-foreign export")
                    println("NATIVECMPKIT_PICKER_WAYLAND toolkit=$toolkit parent=unsupported nativeWaylandExport=false")
                }
                else -> error("Unclassified Wayland-session AWT toolkit: $toolkit")
            }
        } finally { edt { frame.dispose() } }
    }

    private fun <T> edt(action: () -> T): T {
        val task = FutureTask(action)
        SwingUtilities.invokeAndWait(task)
        return task.get()
    }
}
