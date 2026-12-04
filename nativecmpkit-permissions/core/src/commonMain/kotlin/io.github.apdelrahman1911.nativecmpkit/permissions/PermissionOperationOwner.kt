package io.github.apdelrahman1911.nativecmpkit.permissions

import kotlin.coroutines.cancellation.CancellationException

internal class PermissionAuthorizationOwner(
    private val request: ((Boolean) -> Unit) -> Unit,
) {
    private class Request(val callbacks: MutableList<(Result<Boolean>) -> Unit>)
    private var active: Request? = null
    private var disposed = false

    fun launch(callback: (Result<Boolean>) -> Unit) {
        if (disposed) {
            callback(Result.failure(CancellationException("Permission authorization owner disposed")))
            return
        }
        active?.let {
            it.callbacks += callback
            return
        }
        val operation = Request(mutableListOf(callback))
        active = operation
        try {
            request { granted ->
                if (disposed || active !== operation) return@request
                finish(operation, Result.success(granted))
            }
        } catch (failure: Throwable) {
            if (active === operation) {
                finish(operation, Result.failure(failure))
            } else throw failure
        }
    }

    fun dispose() {
        disposed = true
        active?.let { finish(it, Result.failure(CancellationException("Permission authorization owner disposed"))) }
    }

    private fun finish(operation: Request, outcome: Result<Boolean>) {
        if (active !== operation) return
        active = null
        val callbacks = operation.callbacks.toList()
        operation.callbacks.clear()
        retirePermissionOwners(callbacks) { pending ->
            pending(if (disposed && outcome.isSuccess) Result.failure(CancellationException("Permission authorization owner disposed")) else outcome)
        }
    }
}

internal class PermissionOperationOwner<Status>(
    private val dispatch: (() -> Unit) -> Unit,
    private val request: ((Result<Boolean>) -> Unit) -> Unit,
    private val query: ((Status) -> Unit) -> Unit,
    private val publish: (Status) -> Unit,
    private val isGranted: (Status) -> Boolean,
    private val retire: () -> Unit,
    private val refreshQuery: ((Status) -> Unit) -> Unit = query,
    private val publishRequest: (Boolean, Status) -> Boolean = { _, status ->
        publish(status)
        isGranted(status)
    },
    private val onRefreshFailure: (Throwable) -> Unit = { throw it },
    private val onOperationFailure: (Throwable) -> Unit = {},
    private val refreshPendingRequest: () -> Unit = {},
) {
    private class Operation(val callbacks: MutableList<(Result<Boolean>) -> Unit>)
    private var active: Operation? = null
    private var observation = 0L
    private var disposed = false

    fun launch(callback: (Result<Boolean>) -> Unit) = dispatch {
        if (disposed) {
            callback(Result.failure(CancellationException("Permission owner disposed")))
            return@dispatch
        }
        active?.let {
            it.callbacks += callback
            return@dispatch
        }
        val operation = Operation(mutableListOf(callback))
        active = operation
        ++observation
        try {
            var answered = false
            request { outcome ->
                dispatch {
                    if (!answered && !disposed && active === operation) {
                        answered = true
                        val failure = outcome.exceptionOrNull()
                        if (failure == null) resolve(operation, outcome.getOrThrow())
                        else finish(operation, Result.failure(failure))
                    }
                }
            }
        } catch (failure: Throwable) {
            if (active === operation) finish(operation, Result.failure(failure))
            else throw failure
        }
    }

    fun resolve(callback: (Result<Boolean>) -> Unit) = resolve(true, callback)

    fun resolve(granted: Boolean, callback: (Result<Boolean>) -> Unit) = dispatch {
        if (disposed) {
            callback(Result.failure(CancellationException("Permission owner disposed")))
            return@dispatch
        }
        active?.let {
            it.callbacks += callback
            return@dispatch
        }
        val operation = Operation(mutableListOf(callback))
        active = operation
        ++observation
        resolve(operation, granted)
    }

    fun refresh() = dispatch {
        if (disposed) return@dispatch
        if (active != null) {
            // Lifecycle observation may settle a deferred native request. It must
            // not invalidate the generation or its owned post-authorization query.
            refreshPendingRequest()
            return@dispatch
        }
        val version = ++observation
        var answered = false
        try {
            refreshQuery { status ->
                dispatch {
                    if (!answered && !disposed && active == null && observation == version) {
                        answered = true
                        publish(status)
                    }
                }
            }
        } catch (failure: Throwable) {
            if (!answered && !disposed && active == null && observation == version) {
                onRefreshFailure(failure)
            } else {
                throw failure
            }
        }
    }

    fun invalidateObservation() {
        if (active == null) ++observation
    }

    fun dispose() = dispatch(::disposeNow)

    fun disposeNow() {
        if (disposed) return
        disposed = true
        ++observation
        retirePermissionOwners(listOf<() -> Unit>(
            { active?.let { finish(it, Result.failure(CancellationException("Permission owner disposed"))) } },
            retire,
        )) { it() }
    }

    private fun resolve(operation: Operation, granted: Boolean) {
        val version = ++observation
        var answered = false
        try {
            query { status ->
                dispatch {
                    if (!answered && !disposed && active === operation && observation == version) {
                        answered = true
                        ++observation
                        try {
                            val result = publishRequest(granted, status)
                            finish(operation, Result.success(result))
                        } catch (failure: Throwable) {
                            if (active === operation) finish(operation, Result.failure(failure))
                            else throw failure
                        }
                    }
                }
            }
        } catch (failure: Throwable) {
            if (active === operation) finish(operation, Result.failure(failure))
            else throw failure
        }
    }

    private fun finish(operation: Operation, outcome: Result<Boolean>) {
        if (active === operation) {
            active = null
            val callbacks = operation.callbacks.toList()
            operation.callbacks.clear()
            ++observation
            if (!disposed) outcome.exceptionOrNull()?.let(onOperationFailure)
            retirePermissionOwners(callbacks) { callback ->
                callback(if (disposed && outcome.isSuccess) Result.failure(CancellationException("Permission owner disposed")) else outcome)
            }
        }
    }
}
