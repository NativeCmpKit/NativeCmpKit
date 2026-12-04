package io.github.apdelrahman1911.nativecmpkit.picker.platform

import io.github.apdelrahman1911.nativecmpkit.picker.DesktopPickerParentException
import io.github.apdelrahman1911.nativecmpkit.picker.DesktopPickerParentException.Reason
import java.awt.EventQueue
import java.awt.Frame
import java.util.concurrent.FutureTask
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PickerParentLeaseTest {
    @Test
    fun admissionAndIdempotentReleaseAreEdtConfined() = withFrame { owner ->
        assertFailsWith<IllegalStateException> { PickerParentLease.acquire(owner) }
        val listeners = edt { owner.hierarchyListeners.toList() }
        val lease = edt { PickerParentLease.acquire(owner) }
        assertFailsWith<IllegalStateException> { lease.close() }
        edt {
            lease.close()
            lease.close()
        }
        assertEquals(listeners, edt { owner.hierarchyListeners.toList() })
        assertEquals(Reason.Stale, assertFailsWith<DesktopPickerParentException> { lease.requireCurrent() }.reason)
    }

    @Test
    fun onlyExplicitAbsenceUsesTheStandaloneChooser(): Unit = runBlocking {
        val owner = frame()
        var created = 0
        var destroyed = 0
        var standalone = 0
        suspend fun request(parent: Frame?) = withPickerParent(parent) { binding ->
            if (parent == null) assertSame(ParentBinding.None, binding)
            withNativePicker(
                binding,
                create = { ++created; 42L },
                destroy = { ++destroyed },
                standalone = { ++standalone; it },
                parented = { error("An unavailable parent reached the chooser") },
            )
        }

        try {
            assertEquals(42L, request(null))
            edt { owner.isVisible = false }
            assertEquals(Reason.Unavailable, assertFailsWith<DesktopPickerParentException> { request(owner) }.reason)
            edt { owner.dispose() }
            assertEquals(Reason.Unavailable, assertFailsWith<DesktopPickerParentException> { request(owner) }.reason)
            assertEquals(1, created)
            assertEquals(1, destroyed)
            assertEquals(1, standalone)
        } finally {
            edt { owner.dispose() }
        }
    }

    @Test
    fun nativeAdmissionRejectsWrongThreadAndNonDisplayableWindow() = withFrame { owner ->
        assertFailsWith<NativePickerParentUnsupported> { NativeFilePickerBridge.acquireParent(owner) }
        val neverDisplayed = edt { Frame() }
        edt {
            assertFailsWith<NativePickerParentStale> { NativeFilePickerBridge.acquireParent(neverDisplayed) }
            owner.dispose()
            assertFailsWith<NativePickerParentStale> { NativeFilePickerBridge.acquireParent(owner) }
        }
    }

    @Test
    fun releasingANativeLeaseRetiresItsIdAndARecreatedPeerGetsAFreshId() = withFrame { owner ->
        val (lease, id) = edt { PickerParentLease.acquire(owner) to NativeFilePickerBridge.acquireParent(owner) }
        val config = NativeFilePickerBridge.createFileDialog(null, null, null, false, 0)
        try {
            assertTrue(id > 0)
            NativeFilePickerBridge.releaseParent(id)
            NativeFilePickerBridge.releaseParent(id)
            assertFailsWith<NativePickerParentStale> {
                NativeFilePickerBridge.showParentedDialog(config, id, PickerParentRequest(lease, null))
            }
            val replacement = edt {
                owner.dispose()
                owner.isVisible = true
                NativeFilePickerBridge.acquireParent(owner)
            }
            try {
                assertNotEquals(id, replacement)
            } finally {
                NativeFilePickerBridge.releaseParent(replacement)
            }
        } finally {
            NativeFilePickerBridge.releaseParent(id)
            NativeFilePickerBridge.destroyDialog(config)
            edt { lease.close() }
        }
    }

    @Test
    fun disposingAfterNativeAcquisitionRetiresRequestAndClosesItsConfig(): Unit = runBlocking {
        val owner = frame()
        val listeners = edt { owner.hierarchyListeners.toList() }
        var configsClosed = 0
        try {
            val error = assertFailsWith<DesktopPickerParentException> {
                withPickerParent(owner) { lease ->
                    withNativePicker(
                        lease,
                        create = { edt { owner.dispose() }; 123L },
                        destroy = { assertEquals(123L, it); configsClosed++ },
                        standalone = { error("Stale parent reached standalone show") },
                        parented = { error("Stale parent reached selection delivery") },
                    )
                }
            }
            assertEquals(Reason.Stale, error.reason)
            assertEquals(1, configsClosed)
            assertEquals(listeners, edt { owner.hierarchyListeners.toList() })
        } finally {
            edt { owner.dispose() }
        }
    }

    @Test
    fun recreatedPeerInvalidatesAllOldLeasesBeforeNewGenerationIsAdmitted() = withFrame { owner ->
        val first = edt { PickerParentLease.acquire(owner) }
        val sameGeneration = edt { PickerParentLease.acquire(owner) }
        try {
            assertEquals(first.token, sameGeneration.token)
            val replacement = edt {
                owner.dispose()
                owner.isVisible = true
                PickerParentLease.acquire(owner)
            }
            try {
                assertEquals(first.token.logicalOwnerId, replacement.token.logicalOwnerId)
                assertNotEquals(first.token.generation, replacement.token.generation)
                for (lease in listOf(first, sameGeneration)) {
                    assertEquals(Reason.Stale, assertFailsWith<DesktopPickerParentException> { lease.requireCurrent() }.reason)
                    edt { lease.close() }
                }
                replacement.requireCurrent()
            } finally {
                edt { replacement.close() }
            }
        } finally {
            edt {
                first.close()
                sameGeneration.close()
            }
        }
    }

    @Test
    fun lateResultFromRetiredGenerationIsRejected(): Unit = runBlocking {
        val owner = frame()
        val entered = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        try {
            val listeners = edt { owner.hierarchyListeners.toList() }
            val operation = async {
                runCatching {
                    withPickerParent(owner) {
                        entered.complete(Unit)
                        finish.await()
                        "late result"
                    }
                }
            }
            entered.await()
            try {
                edt { owner.dispose(); owner.isVisible = true }
            } finally {
                finish.complete(Unit)
            }
            assertEquals(Reason.Stale, (operation.await().exceptionOrNull() as DesktopPickerParentException).reason)
            assertEquals(listeners, edt { owner.hierarchyListeners.toList() })
        } finally {
            edt { owner.dispose() }
        }
    }

    @Test
    fun cancellationReleasesTheListenerAndRetiresTheLease(): Unit = runBlocking {
        val owner = frame()
        val entered = CompletableDeferred<PickerParentLease>()
        try {
            val listeners = edt { owner.hierarchyListeners.toList() }
            val operation = async<Unit> {
                withPickerParent(owner) { binding ->
                    entered.complete(binding as PickerParentLease)
                    awaitCancellation()
                }
            }
            val lease = entered.await()
            assertEquals(listeners.size + 1, edt { owner.hierarchyListeners.size })
            operation.cancelAndJoin()
            assertEquals(listeners, edt { owner.hierarchyListeners.toList() })
            assertEquals(Reason.Stale, assertFailsWith<DesktopPickerParentException> { lease.requireCurrent() }.reason)
        } finally {
            edt { owner.dispose() }
        }
    }

    private fun withFrame(work: (Frame) -> Unit) {
        val owner = frame()
        try {
            work(owner)
        } finally {
            edt { owner.dispose() }
        }
    }

    private fun frame() = edt { Frame().apply { setSize(160, 100); isVisible = true } }

    private fun <T> edt(work: () -> T): T {
        val task = FutureTask(work)
        EventQueue.invokeAndWait(task)
        return task.get()
    }
}
