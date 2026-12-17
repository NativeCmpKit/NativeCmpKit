package io.github.nativra.sample.desktop

// Modified for nativra migration (2026-10-24): sample identity only.
import androidx.compose.runtime.Composable
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import io.github.nativra.sample.App


fun main() {
    System.setProperty("compose.interop.blending", "true")

    application {
        Window(
            title = "Nativra",
            onCloseRequest = ::exitApplication
        ) {
            DesktopShowcaseContent { App() }
        }
    }
}

@Composable
internal fun FrameWindowScope.DesktopShowcaseContent(content: @Composable () -> Unit) {
    // IO-023: Use the unparented path for the Showcase picker and saver.
    content()
}
