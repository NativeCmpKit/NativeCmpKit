package io.github.apdelrahman1911.nativecmpkit.sample.screens

import io.github.apdelrahman1911.nativecmpkit.io.KmpFile
import io.github.apdelrahman1911.nativecmpkit.sample.utils.MAX_PICKED_IMAGES
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class PickedImageSelectionTest {
    @Test
    fun replacementAndDisposalReleaseEachFileAfterItsLastReader() = runBlocking {
        val released = mutableListOf<KmpFile>()
        val selection = PickedImageSelection { released += it }
        val picked = List(MAX_PICKED_IMAGES + 1) { KmpFile(File("picked-$it")) }
        val old = picked.first()
        val final = KmpFile(File("final"))
        val finish = CompletableDeferred<Unit>()
        selection.replace(picked)
        assertEquals(listOf(picked.last()), released)

        val firstReader = launch(start = CoroutineStart.UNDISPATCHED) { selection.read(old) { finish.await() } }
        val secondReader = launch(start = CoroutineStart.UNDISPATCHED) { selection.read(old) { finish.await() } }
        selection.replace(listOf(final))
        assertEquals(picked.drop(1).toSet(), released.toSet())

        firstReader.cancelAndJoin()
        assertEquals(picked.drop(1).toSet(), released.toSet())

        val finalReader = launch(start = CoroutineStart.UNDISPATCHED) { selection.read(final) { finish.await() } }
        selection.dispose()
        assertEquals(picked.drop(1).toSet(), released.toSet())
        finish.complete(Unit)
        secondReader.join()
        finalReader.join()
        assertEquals((picked + final).toSet(), released.toSet())
        assertEquals(picked.size + 1, released.size)
    }
}
