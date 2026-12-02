package io.github.apdelrahman1911.nativecmpkit.picker.platform

import java.awt.EventQueue
import java.awt.Frame
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PickerParentLeaseTest {
    @Test
    fun admissionAndReleaseAreEdtConfined() = runBlocking {
        val owner = frame()
        try {
            assertFailsWith<IllegalStateException> { PickerParentLease(owner) { error("Unexpected cancellation") } }
            val listeners = edt { owner.hierarchyListeners.toList() }
            val lease = edt { PickerParentLease(owner) { error("Unexpected cancellation") } }
            assertFailsWith<IllegalStateException> { lease.close() }
            edt { lease.close() }
            assertEquals(listeners, edt { owner.hierarchyListeners.toList() })
        } finally {
            edt { owner.dispose() }
        }
    }

    @Test
    fun hiddenAndDisposedOwnersNeverEnterNativeShow() = runBlocking {
        val owner = frame()
        val closes = AtomicInteger()
        try {
            edt { owner.isVisible = false }
            assertTrue(edt { owner.isDisplayable })
            val handle = AtomicLong()
            suspend fun request() = withPickerDialog(
                owner, Unit, { createDirectory().also(handle::set) },
                { NativeFilePickerBridge.destroyDialog(it); closes.incrementAndGet() },
            ) { error("Native show was reached") }
            assertFailsWith<IllegalStateException> { request() }
            assertFailsWith<IllegalStateException> { NativeFilePickerBridge.showFileDialog(handle.get()) }
            edt { owner.dispose() }
            assertFalse(edt { owner.isDisplayable })
            assertFailsWith<IllegalStateException> { request() }
            assertFailsWith<IllegalStateException> { NativeFilePickerBridge.showFileDialog(handle.get()) }
            assertEquals(2, closes.get())
        } finally {
            edt { owner.dispose() }
        }
    }

    @Test
    fun disposingAndRecreatingParentRetiresNativeIdAndDiscardsSelection() = runBlocking {
        val owner = frame()
        val closes = AtomicInteger()
        try {
            val listeners = edt { owner.hierarchyListeners.toList() }
            val result = withPickerDialog(
                owner, emptyList(), ::createDirectory,
                {
                    assertTrue(EventQueue.isDispatchThread())
                    NativeFilePickerBridge.destroyDialog(it)
                    closes.incrementAndGet()
                },
            ) { id ->
                assertFalse(EventQueue.isDispatchThread())
                assertEquals(0, NativeFilePickerBridge.showFileDialog(id).size) // Directory kind does not open a file dialog.
                edt {
                    owner.dispose()
                    owner.isVisible = true
                }
                assertFailsWith<IllegalStateException> { NativeFilePickerBridge.showFileDialog(id) }
                listOf("late result from the native chooser")
            }
            assertEquals(emptyList(), result)
            assertEquals(1, closes.get())
            assertTrue(edt { owner.isShowing })
            assertEquals(listeners, edt { owner.hierarchyListeners.toList() })
        } finally {
            edt { owner.dispose() }
        }
    }

    @Test
    fun disposalRacingNativeLeaseAcquisitionReturnsCancellation() = runBlocking {
        val owner = frame()
        try {
            val result = withPickerDialog(owner, emptyList(), ::createDirectory, NativeFilePickerBridge::destroyDialog) { id ->
                edt { owner.dispose() }
                NativeFilePickerBridge.showFileDialog(id).toList()
            }
            assertEquals(emptyList(), result)
        } finally {
            edt { owner.dispose() }
        }
    }

    @Test
    fun workerCancellationReleasesTheListenerAndNativeIdWhenShowReturns(): Unit = runBlocking {
        val owner = frame()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val opened = AtomicLong()
        val closes = AtomicInteger()
        try {
            val listeners = edt { owner.hierarchyListeners.toList() }
            val operation = async(Dispatchers.IO) {
                withPickerDialog(owner, emptyList(), ::createDirectory, {
                    NativeFilePickerBridge.destroyDialog(it)
                    closes.incrementAndGet()
                }) { id ->
                    opened.set(id)
                    entered.countDown()
                    check(release.await(10, TimeUnit.SECONDS))
                    NativeFilePickerBridge.showFileDialog(id).toList()
                }
            }
            try {
                assertTrue(entered.await(10, TimeUnit.SECONDS))
                operation.cancel()
                assertEquals(0, closes.get())
                assertEquals(listeners.size + 1, edt { owner.hierarchyListeners.size })
            } finally {
                release.countDown()
                operation.join()
            }
            assertTrue(operation.isCancelled)
            assertEquals(1, closes.get())
            assertEquals(listeners, edt { owner.hierarchyListeners.toList() })
            assertFailsWith<IllegalStateException> { NativeFilePickerBridge.showFileDialog(opened.get()) }
        } finally {
            edt { owner.dispose() }
        }
    }

    private fun createDirectory() = NativeFilePickerBridge.createDirectoryDialog(null, null, 0L)

    private fun frame() = edt { Frame().apply { setSize(160, 100); isVisible = true } }

    private fun <T> edt(work: () -> T): T {
        val task = FutureTask(work)
        EventQueue.invokeAndWait(task)
        return task.get()
    }
}
