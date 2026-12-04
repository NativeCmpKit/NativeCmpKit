package io.github.apdelrahman1911.nativecmpkit.permissions

import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PermissionOperationOwnerTest {
    @Test
    fun sharedAuthorizationKeepsEveryOverlappingCallback() {
        val native = mutableListOf<(Boolean) -> Unit>()
        val authorization = PermissionAuthorizationOwner { native += it }
        val results = mutableListOf<String>()
        authorization.launch { results += "first:${it.getOrThrow()}" }
        authorization.launch { results += "second:${it.getOrThrow()}" }
        assertEquals(1, native.size)
        native.single()(false)
        native.single()(true)
        assertEquals(listOf("first:false", "second:false"), results)
    }

    @Test
    fun authorizationRetiresBeforeCallbackReentryAndFailure() {
        val native = mutableListOf<(Boolean) -> Unit>()
        val authorization = PermissionAuthorizationOwner { native += it }
        val results = mutableListOf<Boolean>()
        authorization.launch {
            authorization.launch { result -> results += result.getOrThrow() }
            throw IllegalStateException("application")
        }
        authorization.launch { results += it.getOrThrow() }
        assertFailsWith<IllegalStateException> { native.first()(true) }
        native.first()(false)
        assertEquals(listOf(true), results)
        native.last()(false)
        assertEquals(listOf(true, false), results)
    }

    @Test
    fun authorizationExceptionIsDeliveredToTheOriginalOwnerAndAllowsRetry() {
        val failure = IllegalStateException("native")
        var fail = true
        val authorization = PermissionAuthorizationOwner { callback ->
            if (fail) throw failure
            callback(true)
        }
        val results = mutableListOf<Result<Boolean>>()
        authorization.launch { results += it }
        assertSame(failure, results.single().exceptionOrNull())
        fail = false
        authorization.launch { results += it }
        assertTrue(results.last().getOrThrow())
    }

    @Test
    fun authorizationDisposalCancelsEveryPendingOwnerAndRejectsLateAnswers() {
        lateinit var native: (Boolean) -> Unit
        val authorization = PermissionAuthorizationOwner { native = it }
        val results = mutableListOf<Result<Boolean>>()
        repeat(2) { authorization.launch { results += it } }
        authorization.dispose()
        native(true)
        authorization.launch { results += it }
        assertEquals(3, results.size)
        assertTrue(results.all { it.exceptionOrNull() is CancellationException })
    }

    @Test
    fun requestQueryPublicationAndCallbackUseTheInjectedDispatcher() {
        val queue = DispatchQueue()
        val fixture = OwnerFixture(queue::dispatch)
        fixture.owner.launch { fixture.results += it }
        assertTrue(fixture.native.isEmpty())
        queue.next()
        fixture.native.single()(Result.success(true))
        assertTrue(fixture.queries.isEmpty())
        queue.next()
        fixture.queries.single()(Status.Allowed)
        assertTrue(fixture.published.isEmpty())
        queue.next()
        assertEquals(listOf(Status.Allowed), fixture.published)
        assertEquals(listOf(Result.success(true)), fixture.results)
    }

    @Test
    fun finalStatusIsPublishedBeforeTheApplicationCallback() {
        val fixture = OwnerFixture()
        fixture.owner.launch {
            assertEquals(Status.Denied, fixture.published.last())
            assertFalse(it.getOrThrow())
            fixture.results += it
        }
        fixture.native.single()(Result.success(true))
        fixture.queries.single()(Status.Denied)
        assertEquals(listOf(Result.success(false)), fixture.results)
    }

    @Test
    fun overlappingDirectAndBatchResolutionShareTheLogicalOperation() {
        val fixture = OwnerFixture()
        fixture.owner.launch { fixture.results += it }
        fixture.owner.resolve { fixture.results += it }
        assertEquals(1, fixture.native.size)
        fixture.native.single()(Result.success(true))
        assertEquals(1, fixture.queries.size)
        fixture.queries.single()(Status.Allowed)
        assertEquals(listOf(Result.success(true), Result.success(true)), fixture.results)
    }

    @Test
    fun directAliasAndBatchUseOneAuthorizationAndIndependentFinalPolicies() {
        val native = mutableListOf<(Boolean) -> Unit>()
        val authorization = PermissionAuthorizationOwner { native += it }
        val fine = OwnerFixture(request = authorization::launch)
        val coarse = OwnerFixture(request = authorization::launch)
        val controller = PermissionBatchController(
            PermissionBatchPlan(listOf(PermissionBatchEntry("Fine", "location"), PermissionBatchEntry("Coarse", "location"))),
            request = { _, callback -> authorization.launch(callback) },
            resolve = { permission, _, callback -> if (permission == "Fine") fine.owner.resolve(callback) else coarse.owner.resolve(callback) },
        )
        val batches = mutableListOf<Map<String, Boolean>>()
        coarse.owner.launch { coarse.results += it }
        controller.launch { batches += it }
        assertEquals(1, native.size)
        native.single()(true)
        fine.queries.single()(Status.Denied)
        assertEquals(1, coarse.queries.size)
        coarse.queries.single()(Status.Allowed)
        assertEquals(listOf(Result.success(true)), coarse.results)
        assertEquals(listOf(mapOf("Fine" to false, "Coarse" to true)), batches)
    }

    @Test
    fun oldRefreshCannotOverwriteARequestOrItsFinalStatus() {
        val fixture = OwnerFixture()
        fixture.owner.refresh()
        val old = fixture.queries.single()
        fixture.owner.launch { fixture.results += it }
        old(Status.Allowed)
        assertTrue(fixture.published.isEmpty())
        fixture.native.single()(Result.success(false))
        fixture.queries.last()(Status.Denied)
        old(Status.Allowed)
        assertEquals(listOf(Status.Denied), fixture.published)
        assertEquals(listOf(Result.success(false)), fixture.results)
    }

    @Test
    fun onlyTheLatestAsynchronousRefreshMayPublish() {
        val fixture = OwnerFixture()
        fixture.owner.refresh()
        fixture.owner.refresh()
        fixture.queries.last()(Status.Denied)
        fixture.queries.first()(Status.Allowed)
        fixture.queries.last()(Status.Allowed)
        assertEquals(listOf(Status.Denied), fixture.published)
    }

    @Test
    fun lifecycleRefreshCanSettleADeferredNativeRequestWithoutAnotherPrompt() {
        lateinit var complete: (Result<Boolean>) -> Unit
        var status = Status.Denied
        var requests = 0
        var refreshes = 0
        val results = mutableListOf<Result<Boolean>>()
        val published = mutableListOf<Status>()
        val owner = PermissionOperationOwner(
            dispatch = { it() },
            request = { requests++; complete = it },
            query = { it(status) },
            publish = { published += it },
            isGranted = { it == Status.Allowed },
            retire = {},
            refreshPendingRequest = { refreshes++; if (status == Status.Allowed) complete(Result.success(true)) },
        )
        owner.launch { results += it }
        owner.refresh() // Intermediate WhenInUse observation: no terminal native answer.
        assertTrue(results.isEmpty())
        status = Status.Allowed // Settings grants Always without a delegate event.
        owner.refresh()
        complete(Result.success(false)) // Old native event cannot overwrite the completed generation.
        assertEquals(listOf(Result.success(true)), results)
        assertEquals(listOf(Status.Allowed), published)
        assertEquals(1, requests)
        assertEquals(2, refreshes)
        owner.dispose()
        owner.refresh()
        assertEquals(2, refreshes)
    }

    @Test
    fun refreshCannotInvalidateAnOwnedPostAuthorizationQuery() {
        val fixture = OwnerFixture()
        fixture.owner.resolve { fixture.results += it }
        fixture.owner.refresh()
        assertEquals(1, fixture.queries.size)
        fixture.queries.single()(Status.Allowed)
        assertEquals(listOf(Result.success(true)), fixture.results)
    }

    @Test
    fun lateAndQueuedStatusAnswersCannotPublishAfterDisposal() {
        val queue = DispatchQueue()
        val fixture = OwnerFixture(queue::dispatch)
        fixture.owner.refresh()
        queue.next()
        fixture.owner.dispose()
        fixture.queries.single()(Status.Allowed)
        queue.next()
        queue.next()
        assertEquals(1, fixture.retirements)
        assertTrue(fixture.published.isEmpty())
    }

    @Test
    fun disposedQueuedLaunchAndResolverDoNotInvokeTheNativeHelper() {
        val queue = DispatchQueue()
        val fixture = OwnerFixture(queue::dispatch)
        fixture.owner.dispose()
        fixture.owner.launch { fixture.results += it }
        fixture.owner.resolve { fixture.results += it }
        queue.drain()
        assertTrue(fixture.native.isEmpty())
        assertTrue(fixture.queries.isEmpty())
        assertTrue(fixture.results.all { it.exceptionOrNull() is CancellationException })
        assertEquals(2, fixture.results.size)
    }

    @Test
    fun disposedPostAuthorizationOwnerRetiresTheWaitingBatch() {
        val fixture = OwnerFixture()
        val batches = mutableListOf<Map<String, Boolean>>()
        var requests = 0
        val controller = PermissionBatchController(
            PermissionBatchPlan(listOf(PermissionBatchEntry("Camera"))),
            { _, callback -> requests++; callback(Result.success(true)) },
            { _, _, callback -> fixture.owner.resolve(callback) },
        )
        controller.launch { batches += it }
        fixture.owner.dispose()
        fixture.queries.single()(Status.Allowed)
        controller.launch { batches += it }
        assertEquals(2, requests)
        assertTrue(batches.isEmpty())
        assertEquals(1, fixture.retirements)
    }

    @Test
    fun queryExceptionRetiresAllLogicalWaitersWithoutSyntheticDenial() {
        val failure = IllegalArgumentException("status")
        val fixture = OwnerFixture(queryFailure = failure)
        fixture.owner.launch { fixture.results += it }
        fixture.owner.resolve { fixture.results += it }
        fixture.native.single()(Result.success(true))
        assertEquals(2, fixture.results.size)
        assertTrue(fixture.results.all { it.exceptionOrNull() === failure })
        assertTrue(fixture.published.isEmpty())
        fixture.owner.launch { fixture.results += it }
        assertEquals(2, fixture.native.size)
    }

    @Test
    fun queryExceptionAfterAuthorizationAbortsTheRealBatchAndAllowsRetry() {
        val fixture = OwnerFixture(queryFailure = IllegalStateException("query"))
        val controller = PermissionBatchController(
            PermissionBatchPlan(listOf(PermissionBatchEntry("Camera"))),
            { _, callback -> callback(Result.success(true)) },
            { _, _, callback -> fixture.owner.resolve(callback) },
        )
        var callbacks = 0
        repeat(2) {
            assertFailsWith<IllegalStateException> { controller.launch { callbacks++ } }
        }
        assertEquals(0, callbacks)
    }

    @Test
    fun duplicateQueriesCannotPublishOrCompleteTwice() {
        val fixture = OwnerFixture()
        fixture.owner.resolve { fixture.results += it }
        val old = fixture.queries.single()
        old(Status.Allowed)
        fixture.owner.resolve { fixture.results += it }
        old(Status.Denied)
        fixture.queries.last()(Status.Denied)
        assertEquals(listOf(Status.Allowed, Status.Denied), fixture.published)
        assertEquals(listOf(Result.success(true), Result.success(false)), fixture.results)
    }

    @Test
    fun logicalCallbackFailureRetiresAllWaitersAndKeepsReentrantOwnership() {
        val fixture = OwnerFixture()
        fixture.owner.resolve {
            fixture.owner.resolve { result -> fixture.results += result }
            throw IllegalStateException("application")
        }
        fixture.owner.resolve { fixture.results += it }
        val old = fixture.queries.single()
        assertFailsWith<IllegalStateException> { old(Status.Allowed) }
        old(Status.Denied)
        assertEquals(listOf(Result.success(true)), fixture.results)
        fixture.queries.last()(Status.Denied)
        assertEquals(listOf(Result.success(true), Result.success(false)), fixture.results)
    }

    @Test
    fun callbackAndRetirementFailuresDoNotSkipOtherOwners() {
        val first = IllegalStateException("first")
        val second = IllegalArgumentException("second")
        val retired = mutableListOf<String>()
        val firstOwner = OwnerFixture(retire = { retired += "first"; throw first })
        val secondOwner = OwnerFixture(retire = { retired += "second"; throw second })
        val thirdOwner = OwnerFixture(retire = { retired += "third" })
        val failure = assertFailsWith<IllegalStateException> {
            retirePermissionOwners(listOf(firstOwner.owner, secondOwner.owner, thirdOwner.owner)) { it.dispose() }
        }
        assertSame(first, failure)
        assertEquals(listOf(second), failure.suppressedExceptions)
        assertEquals(listOf("first", "second", "third"), retired)
        firstOwner.owner.dispose()
        assertEquals(3, retired.size)
    }

    @Test
    fun callbackDisposalCancelsRatherThanPublishingSuccessToRemainingWaiters() {
        val fixture = OwnerFixture()
        fixture.owner.resolve { fixture.owner.dispose() }
        fixture.owner.resolve { fixture.results += it }
        fixture.queries.single()(Status.Allowed)
        assertEquals(1, fixture.results.size)
        assertTrue(fixture.results.single().exceptionOrNull() is CancellationException)
    }

    private enum class Status { Allowed, Denied }

    private class DispatchQueue {
        private val queued = mutableListOf<() -> Unit>()
        fun dispatch(action: () -> Unit) { queued += action }
        fun next() { queued.removeAt(0)() }
        fun drain() { while (queued.isNotEmpty()) next() }
    }

    private class OwnerFixture(
        dispatch: (() -> Unit) -> Unit = { it() },
        request: (((Result<Boolean>) -> Unit) -> Unit)? = null,
        queryFailure: Throwable? = null,
        retire: (() -> Unit)? = null,
    ) {
        val native = mutableListOf<(Result<Boolean>) -> Unit>()
        val queries = mutableListOf<(Status) -> Unit>()
        val published = mutableListOf<Status>()
        val results = mutableListOf<Result<Boolean>>()
        var retirements = 0
        val owner = PermissionOperationOwner(
            dispatch = dispatch,
            request = request ?: { native += it },
            query = { callback -> if (queryFailure != null) throw queryFailure else queries += callback },
            publish = { status: Status -> published += status },
            isGranted = { it == Status.Allowed },
            retire = { retirements++; retire?.invoke() },
        )
    }
}
