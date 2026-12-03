package io.github.apdelrahman1911.nativecmpkit.permissions

import androidx.compose.runtime.Applier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class DesktopContactPickerTest {
    @Test fun launcherReportsUnsupported() {
        val recomposer = Recomposer(EmptyCoroutineContext)
        val composition = Composition(ContactTestApplier(), recomposer)
        lateinit var launcher: ContactPickerLauncher
        val results = mutableListOf<ContactPickerResult>()
        try {
            composition.setContent { launcher = rememberContactPickerLauncher { results += it } }
            assertEquals(ContactPickerCapabilities(canPickContact = false), launcher.capabilities)
            launcher.launch()
            assertIs<ContactPickerResult.Unsupported>(results.single())
        } finally {
            composition.dispose()
            recomposer.cancel()
        }
    }
}

private class ContactTestApplier : Applier<Unit> {
    override val current = Unit
    override fun down(node: Unit) = Unit
    override fun up() = Unit
    override fun insertTopDown(index: Int, instance: Unit) = Unit
    override fun insertBottomUp(index: Int, instance: Unit) = Unit
    override fun remove(index: Int, count: Int) = Unit
    override fun move(from: Int, to: Int, count: Int) = Unit
    override fun clear() = Unit
}
