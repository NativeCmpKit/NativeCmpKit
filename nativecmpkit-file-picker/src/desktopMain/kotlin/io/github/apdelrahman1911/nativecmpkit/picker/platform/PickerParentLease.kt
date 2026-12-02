package io.github.apdelrahman1911.nativecmpkit.picker.platform

import java.awt.EventQueue
import java.awt.Window
import java.awt.event.HierarchyEvent
import java.awt.event.HierarchyListener
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

private object PickerEdt : CoroutineDispatcher() {
    override fun dispatch(context: CoroutineContext, block: Runnable) = EventQueue.invokeLater(block)
}

/** Observes one visible, displayable generation of the AWT window. */
internal class PickerParentLease(
    private val owner: Window,
    private val cancelHandle: () -> Unit,
) : AutoCloseable {
    @Volatile
    var invalidated = false
        private set

    private var closed = false
    private val hierarchyListener = HierarchyListener { event ->
        val lifetimeFlags = (HierarchyEvent.DISPLAYABILITY_CHANGED or HierarchyEvent.SHOWING_CHANGED).toLong()
        if ((event.changeFlags and lifetimeFlags) != 0L) {
            if (!EventQueue.isDispatchThread()) {
                // The peer might have been replaced by the time the EDT can inspect it.
                EventQueue.invokeLater(::invalidate)
            } else if (!isOwnerLive()) {
                invalidate()
            }
        }
    }

    init {
        checkEdt()
        check(isOwnerLive()) { "The file picker parent must be visible and displayable" }
        owner.addHierarchyListener(hierarchyListener)
    }

    override fun close() {
        checkEdt()
        if (!isOwnerLive()) invalidate()
        owner.removeHierarchyListener(hierarchyListener)
        closed = true
    }

    private fun invalidate() {
        if (closed || invalidated) return
        invalidated = true
        cancelHandle()
    }

    private fun isOwnerLive() = owner.isDisplayable && owner.isShowing

    private fun checkEdt() = check(EventQueue.isDispatchThread()) {
        "A file picker parent lease belongs to the AWT event dispatch thread"
    }
}

/** Runs on the dialog worker. The native show retains any config it has already leased. */
internal suspend fun <T> withPickerDialog(
    owner: Window?,
    cancelled: T,
    create: () -> Long,
    destroy: (Long) -> Unit,
    show: (Long) -> T,
): T {
    var parent: PickerParentLease? = null
    return withActiveDialogHandle(
        context = currentCoroutineContext(),
        create = create,
        destroy = { if (parent?.invalidated != true) destroy(it) },
    ) { handle ->
        if (owner == null) return@withActiveDialogHandle show(handle)
        val result = try {
            withContext(PickerEdt) { parent = PickerParentLease(owner) { destroy(handle) } }
            if (parent?.invalidated == true) cancelled else show(handle)
        } catch (failure: IllegalStateException) {
            // Disposal can retire the ID just before JNI tries to lease it.
            if (parent?.invalidated != true) throw failure
            cancelled
        } finally {
            withContext(NonCancellable + PickerEdt) { parent?.close() }
        }
        if (parent?.invalidated == true) cancelled else result
    }
}
