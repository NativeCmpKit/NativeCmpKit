package io.github.apdelrahman1911.nativecmpkit.permissions

import kotlin.coroutines.cancellation.CancellationException

internal data class PermissionBatchEntry<Permission : Any>(
    val permission: Permission,
    val authorization: Any = permission,
    val after: Set<Any> = emptySet(),
    val priority: Int = 0,
)

internal class PermissionBatchPlan<Permission : Any>(entries: List<PermissionBatchEntry<Permission>>) {
    val permissions = entries.map { it.permission }.distinct()
    val steps: List<Step<Permission>>

    init {
        val grouped = entries.distinctBy { it.permission }.groupBy { it.authorization }
        val groupedSteps = grouped.map { (authorization, members) ->
            Step(
                authorization = authorization,
                permissions = members.map { it.permission },
                representative = members.maxBy { it.priority }.permission,
                after = members.flatMap { it.after }.toSet(),
            )
        }
        steps = orderSteps(groupedSteps)
    }

    private fun orderSteps(groupedSteps: List<Step<Permission>>): List<Step<Permission>> {
        val pending = groupedSteps.map { it.authorization }.toMutableSet()
        if (groupedSteps.none { step -> step.after.any { it in pending } }) return groupedSteps

        val remaining = groupedSteps.toMutableList()
        val ordered = mutableListOf<Step<Permission>>()
        while (remaining.isNotEmpty()) {
            val next = remaining.firstOrNull { candidate ->
                candidate.after.none { it in pending }
            } ?: throw IllegalArgumentException("Cyclic permission authorization order")
            ordered += next
            remaining.remove(next)
            pending.remove(next.authorization)
        }
        return ordered
    }

    data class Step<Permission>(
        val authorization: Any,
        val permissions: List<Permission>,
        val representative: Permission,
        val after: Set<Any>,
    )
}

internal class PermissionBatchController<Permission : Any>(
    private val plan: PermissionBatchPlan<Permission>,
    private val request: (Permission, (Result<Boolean>) -> Unit) -> Unit,
    private val resolve: (Permission, Result<Boolean>, (Result<Boolean>) -> Unit) -> Unit,
    private val continueOnRequestFailure: (Throwable) -> Boolean = { false },
) {
    private class Batch<Permission>(var callback: ((Map<Permission, Boolean>) -> Unit)?) {
        var step = 0
        var member = 0
        var authorization: Result<Boolean>? = null
        var waiting = false
        var pumping = false
        val results = mutableMapOf<Permission, Boolean>()
    }

    private var active: Batch<Permission>? = null
    private var disposed = false

    fun launch(callback: (Map<Permission, Boolean>) -> Unit) {
        if (disposed || active != null) return
        val batch = Batch(callback)
        active = batch
        advance(batch)
    }

    fun dispose() {
        disposed = true
        active?.let(::retire)
    }

    private fun advance(batch: Batch<Permission>) {
        if (active !== batch || batch.pumping) return
        batch.pumping = true
        try {
            while (active === batch && !batch.waiting) {
                if (batch.step == plan.steps.size) {
                    val complete = plan.permissions.associateWith { batch.results.getValue(it) }
                    val callback = batch.callback
                    retire(batch)
                    callback?.invoke(complete)
                    break
                }
                val step = plan.steps[batch.step]
                batch.waiting = true
                var answered = false
                val authorization = batch.authorization
                if (authorization == null) {
                    request(step.representative) { outcome ->
                        if (!answered && active === batch) {
                            answered = true
                            val failure = outcome.exceptionOrNull()
                            if (failure != null && !continueOnRequestFailure(failure)) {
                                accept(batch, outcome)
                                return@request
                            }
                            batch.authorization = outcome
                            batch.waiting = false
                            advance(batch)
                        }
                    }
                } else {
                    val permission = step.permissions[batch.member]
                    resolve(permission, authorization) { outcome ->
                        if (!answered && active === batch) {
                            answered = true
                            if (!accept(batch, outcome)) return@resolve
                            batch.results[permission] = outcome.getOrThrow()
                            batch.member++
                            if (batch.member == step.permissions.size) {
                                batch.member = 0
                                batch.step++
                                batch.authorization = null
                            }
                            batch.waiting = false
                            advance(batch)
                        }
                    }
                }
            }
        } catch (failure: Throwable) {
            if (active === batch) retire(batch)
            throw failure
        } finally {
            batch.pumping = false
        }
    }

    private fun accept(batch: Batch<Permission>, outcome: Result<Boolean>): Boolean {
        val failure = outcome.exceptionOrNull() ?: return true
        if (active === batch) retire(batch)
        if (failure !is CancellationException) throw failure
        return false
    }

    private fun retire(batch: Batch<Permission>) {
        if (active === batch) active = null
        batch.callback = null
        batch.results.clear()
    }
}

internal fun <Owner> retirePermissionOwners(owners: Iterable<Owner>, retire: (Owner) -> Unit) {
    var firstFailure: Throwable? = null
    for (owner in owners) {
        try {
            retire(owner)
        } catch (failure: Throwable) {
            val previous = firstFailure
            if (previous == null) firstFailure = failure
            else if (previous !== failure) previous.addSuppressed(failure)
        }
    }
    firstFailure?.let { throw it }
}
