package io.github.apdelrahman1911.nativecmpkit.picker.platform

import io.github.apdelrahman1911.nativecmpkit.picker.DesktopPickerParentException
import io.github.apdelrahman1911.nativecmpkit.picker.DesktopPickerParentException.Reason
import java.awt.EventQueue
import java.awt.Window
import java.awt.event.HierarchyEvent
import java.awt.event.HierarchyListener
import java.util.WeakHashMap
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal object PickerEdt : CoroutineDispatcher() {
    override fun isDispatchNeeded(context: CoroutineContext) = !EventQueue.isDispatchThread()

    override fun dispatch(context: CoroutineContext, block: Runnable) = EventQueue.invokeLater(block)
}

internal sealed interface ParentBinding : AutoCloseable {
    data object None : ParentBinding {
        override fun close() = Unit
    }
}

/**
 * Identifies the AWT owner and the observed lifetime of its peer. This token does not
 * transfer native ownership. Backends need their own live peer acquisition.
 */
internal class PickerParentLease private constructor(
    internal val owner: Window,
    private val state: OwnerState,
    private val generation: Generation,
) : ParentBinding {
    data class Token(val logicalOwnerId: Long, val generation: Long)

    val token = Token(state.id, generation.number)

    @Volatile
    private var closed = false

    fun requireCurrent() {
        val unavailableOnEdt = EventQueue.isDispatchThread() && (!owner.isDisplayable || !owner.isShowing)
        if (!isCurrent() || unavailableOnEdt) {
            throw DesktopPickerParentException(Reason.Stale, "The file picker parent window changed during the request")
        }
    }

    fun isCurrent(): Boolean = !closed && !generation.invalidated

    override fun close() {
        checkEdt()
        if (closed) return
        closed = true
        if (--generation.leases == 0) {
            owner.removeHierarchyListener(generation.listener)
            if (state.active === generation) state.active = null
        }
    }

    private class OwnerState(val id: Long) {
        var lastGeneration = 0L
        var active: Generation? = null
    }

    private class Generation(val number: Long) {
        @Volatile
        var invalidated = false
        var leases = 0

        val listener = HierarchyListener { event ->
            val displayabilityChanged = event.changeFlags and HierarchyEvent.DISPLAYABILITY_CHANGED.toLong() != 0L
            val showingChanged = event.changeFlags and HierarchyEvent.SHOWING_CHANGED.toLong() != 0L
            if (displayabilityChanged || (showingChanged && (!EventQueue.isDispatchThread() || !event.component.isShowing))) {
                invalidated = true
            }
        }
    }

    companion object {
        // Keep only weak keys and owner-independent values once a generation has drained.
        private val owners = WeakHashMap<Window, OwnerState>()
        private var lastOwnerId = 0L

        fun acquire(owner: Window): PickerParentLease {
            checkEdt()
            fun unavailable() = DesktopPickerParentException(
                Reason.Unavailable, "The file picker parent window must be visible and displayable",
            )
            if (!owner.isDisplayable || !owner.isShowing) throw unavailable()
            val state = owners.getOrPut(owner) { OwnerState(++lastOwnerId) }
            val active = state.active
            val generation = if (active != null && !active.invalidated) {
                active
            } else {
                Generation(++state.lastGeneration).also {
                    owner.addHierarchyListener(it.listener)
                    state.active = it
                }
            }
            generation.leases++
            val lease = PickerParentLease(owner, state, generation)
            if (generation.invalidated || !owner.isDisplayable || !owner.isShowing) {
                lease.close()
                throw unavailable()
            }
            return lease
        }

        private fun checkEdt() = check(EventQueue.isDispatchThread()) {
            "File picker parent acquisition and release belong to the AWT event dispatch thread"
        }
    }
}

/** Acquire before worker admission and release even when cancellation interrupts the EDT handoff. */
internal suspend fun <T> withPickerParent(owner: Window?, use: suspend (ParentBinding) -> T): T {
    if (owner == null) return use(ParentBinding.None)
    var parent: PickerParentLease? = null
    try {
        withContext(PickerEdt) { parent = PickerParentLease.acquire(owner) }
        val lease = checkNotNull(parent)
        lease.requireCurrent()
        val result = use(lease)
        withContext(PickerEdt) { lease.requireCurrent() }
        return result
    } finally {
        withContext(NonCancellable + PickerEdt) { parent?.close() }
    }
}

/** Queried from native code immediately before presentation and while a dialog is visible. */
internal class PickerParentRequest(private val lease: PickerParentLease, private val job: Job?) {
    fun isCurrent(): Boolean = lease.isCurrent() && job?.isActive != false
}

internal class NativePickerParentStale(message: String) : RuntimeException(message)
internal class NativePickerParentUnsupported(message: String) : RuntimeException(message)

internal suspend fun <T> withNativePicker(
    binding: ParentBinding,
    create: () -> Long,
    destroy: (Long) -> Unit,
    standalone: (Long) -> T,
    parented: (Array<String>) -> T,
): T {
    val context = currentCoroutineContext()
    context.ensureActive()
    if (binding == ParentBinding.None) return withActiveDialogHandle(context, create, destroy, standalone)

    val lease = binding as PickerParentLease
    var parent = 0L
    try {
        withContext(PickerEdt) {
            lease.requireCurrent()
            parent = try {
                NativeFilePickerBridge.acquireParent(lease.owner)
            } catch (_: UnsatisfiedLinkError) {
                throw DesktopPickerParentException(Reason.Unsupported, "The loaded file picker lacks owned parent support")
            }
            check(parent != 0L) { "Native parent acquisition returned an invalid lease" }
        }
        lease.requireCurrent()
        val request = PickerParentRequest(lease, context[Job])
        val paths = withActiveDialogHandle(context, create, destroy) { handle ->
            lease.requireCurrent()
            NativeFilePickerBridge.showParentedDialog(handle, parent, request)
        }
        withContext(PickerEdt) { lease.requireCurrent() }
        return parented(paths)
    } catch (failure: NativePickerParentStale) {
        context.ensureActive()
        throw DesktopPickerParentException(Reason.Stale, failure.message.orEmpty())
    } catch (failure: NativePickerParentUnsupported) {
        throw DesktopPickerParentException(Reason.Unsupported, failure.message.orEmpty())
    } finally {
        if (parent != 0L) NativeFilePickerBridge.releaseParent(parent)
    }
}
