package io.github.apdelrahman1911.nativecmpkit.sample.desktop

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.window.FrameWindowScope
import io.github.apdelrahman1911.nativecmpkit.picker.LocalFilePickerParentWindow
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopShowcaseContentTest {
    @Test
    fun showcasePickerAndSaverInheritNoNativeParent() {
        val frame = object : FrameWindowScope {
            override val window: ComposeWindow
                get() = error("The Showcase must not bind its AWT window to the native picker")
        }
        val recomposer = Recomposer(EmptyCoroutineContext)
        val composition = Composition(NodeFreeApplier(), recomposer)
        try {
            var contentComposed = false
            composition.setContent {
                frame.DesktopShowcaseContent {
                    val parent = LocalFilePickerParentWindow.current
                    SideEffect {
                        assertNull(parent)
                        contentComposed = true
                    }
                }
            }
            assertTrue(contentComposed)
        } finally {
            composition.dispose()
            recomposer.cancel()
        }
    }

    private class NodeFreeApplier : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }
}
