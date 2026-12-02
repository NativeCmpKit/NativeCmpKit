package io.github.apdelrahman1911.nativecmpkit.permissions

import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PermissionBatchControllerTest {
    @Test
    fun cameraAndMicrophoneWaitForEachFinalStatusAndReturnOneCompleteMap() {
        val fixture = BatchFixture(entries("Camera", "Microphone"))
        fixture.launch()
        assertEquals(listOf("Camera"), fixture.requests.map { it.permission })
        fixture.authorize()
        assertTrue(fixture.results.isEmpty())
        assertEquals(listOf("Camera"), fixture.queries.map { it.permission })
        fixture.answer(true)
        assertEquals(listOf("Camera", "Microphone"), fixture.requests.map { it.permission })
        fixture.authorize()
        fixture.answer(false)
        assertEquals(listOf(mapOf("Camera" to true, "Microphone" to false)), fixture.results)
    }

    @Test
    fun fineAndCoarseShareAuthorizationButKeepDifferentLogicalPolicies() {
        val fixture = BatchFixture(listOf(entry("FineLocation", "location"), entry("CoarseLocation", "location")))
        fixture.launch()
        fixture.authorize(granted = true)
        fixture.answer(false)
        fixture.answer(true)
        assertEquals(1, fixture.requests.size)
        assertEquals(listOf(mapOf("FineLocation" to false, "CoarseLocation" to true)), fixture.results)
    }

    @Test
    fun galleryAndReadImageKeepEveryLogicalKeyAndDeduplicateRepeatedKeys() {
        val fixture = BatchFixture(listOf(entry("Gallery", "photos"), entry("ReadImage", "photos"), entry("Gallery", "photos")))
        fixture.launch()
        fixture.authorize()
        fixture.answer(true)
        fixture.answer(false)
        assertEquals(1, fixture.requests.size)
        assertEquals(listOf("Gallery", "ReadImage"), fixture.queries.map { it.permission })
        assertEquals(listOf(mapOf("Gallery" to true, "ReadImage" to false)), fixture.results)
    }

    @Test
    fun remoteNotificationIsTheRepresentativeRegardlessOfLogicalInputOrder() {
        for (permissions in listOf(listOf("Notification", "RemoteNotification"), listOf("RemoteNotification", "Notification"))) {
            val fixture = BatchFixture(permissions.map { entry(it, "notifications", priority = if (it == "RemoteNotification") 1 else 0) })
            fixture.launch()
            assertEquals("RemoteNotification", fixture.requests.single().permission)
            fixture.authorize()
            fixture.answer(false)
            fixture.answer(true)
            assertEquals(permissions, fixture.results.single().keys.toList())
        }
    }

    @Test
    fun foregroundPrecedesBackgroundWithoutReorderingTheLogicalMap() {
        val fixture = BatchFixture(listOf(entry("BackgroundLocation", "always", setOf("whenInUse")), entry("FineLocation", "whenInUse")))
        fixture.launch()
        assertEquals("FineLocation", fixture.requests.single().permission)
        fixture.authorize()
        fixture.answer(true)
        assertEquals("BackgroundLocation", fixture.requests.last().permission)
        fixture.authorize()
        fixture.answer(false)
        assertEquals(listOf("BackgroundLocation", "FineLocation"), fixture.results.single().keys.toList())
    }

    @Test
    fun missingPrerequisiteDoesNotIntroduceAnImplicitAuthorization() {
        val fixture = BatchFixture(listOf(entry("BackgroundLocation", "always", setOf("whenInUse"))))
        fixture.launch()
        fixture.authorize()
        fixture.answer(false)
        assertEquals(listOf("BackgroundLocation"), fixture.requests.map { it.permission })
    }

    @Test
    fun cyclesAndSelfDependenciesRefuseBeforeAnyHelperInvocation() {
        var invocations = 0
        for (cyclic in listOf(
            listOf(entry("First", "first", setOf("second")), entry("Second", "second", setOf("first"))),
            listOf(entry("Self", "self", setOf("self"))),
        )) {
            assertFailsWith<IllegalArgumentException> {
                PermissionBatchController(PermissionBatchPlan(cyclic), { _, _ -> invocations++ }, { _, _, _ -> invocations++ })
            }
        }
        assertEquals(0, invocations)
    }

    @Test
    fun stableDependencyOrderDoesNotSortUnrelatedAuthorizationsByName() {
        val plan = PermissionBatchPlan(listOf(entry("Background", "always", setOf("foreground")), entry("Camera", "camera"), entry("Foreground", "foreground"), entry("Audio", "audio")))
        assertEquals(listOf("Camera", "Foreground", "Background", "Audio"), plan.steps.map { it.representative })
    }

    @Test
    fun firstSeenLogicalOrderSurvivesNonadjacentAliasGroups() {
        val fixture = BatchFixture(listOf(entry("Gallery", "photos"), entry("Camera", "camera"), entry("ReadImage", "photos")))
        fixture.launch()
        fixture.authorize()
        fixture.answer(true)
        fixture.answer(false)
        fixture.authorize()
        fixture.answer(true)
        assertEquals(listOf("Gallery", "Camera", "ReadImage"), fixture.results.single().keys.toList())
    }

    @Test
    fun repeatedTapsCoalesceWhileTheCompletionUsesTheLatestCallback() {
        val fixture = BatchFixture(entries("Camera"))
        val delivered = mutableListOf<String>()
        var callback: (Map<String, Boolean>) -> Unit = { delivered += "old" }
        fixture.controller.launch { callback(it) }
        fixture.controller.launch { delivered += "extra" }
        callback = { delivered += "latest" }
        fixture.authorize()
        fixture.answer(true)
        assertEquals(listOf("latest"), delivered)
        assertEquals(1, fixture.requests.size)
        fixture.launch()
        assertEquals(2, fixture.requests.size)
    }

    @Test
    fun emptyBatchCompletesSynchronouslyOncePerCompletedLaunch() {
        val fixture = BatchFixture(emptyList())
        fixture.launch()
        fixture.launch()
        assertEquals(listOf(emptyMap(), emptyMap()), fixture.results)
        assertTrue(fixture.requests.isEmpty())
        assertTrue(fixture.queries.isEmpty())
    }

    @Test
    fun denialStillResolvesEveryLogicalPermissionAndContinuesTheBatch() {
        val fixture = BatchFixture(entries("Camera", "Microphone"))
        fixture.launch()
        fixture.authorize(granted = false)
        fixture.answer(false)
        fixture.authorize(granted = true)
        fixture.answer(true)
        assertEquals(mapOf("Camera" to false, "Microphone" to true), fixture.results.single())
    }

    @Test
    fun finalLogicalPolicyIsNotTheRawNativeAuthorizationBoolean() {
        val fixture = BatchFixture(entries("ExistingAuthorization"))
        fixture.launch()
        fixture.authorize(granted = false)
        fixture.answer(true)
        assertEquals(mapOf("ExistingAuthorization" to true), fixture.results.single())
    }

    @Test
    fun disposalDuringAuthorizationDropsLateCallbacksAndFutureLaunches() {
        val fixture = BatchFixture(entries("Camera", "Microphone"))
        fixture.launch()
        fixture.controller.dispose()
        fixture.authorize()
        fixture.launch()
        assertEquals(1, fixture.requests.size)
        assertTrue(fixture.queries.isEmpty())
        assertTrue(fixture.results.isEmpty())
    }

    @Test
    fun disposalDuringStatusResolutionDoesNotPublishAPartialMap() {
        val fixture = BatchFixture(entries("Camera", "Microphone"))
        fixture.launch()
        fixture.authorize()
        fixture.controller.dispose()
        fixture.answer(true)
        assertEquals(1, fixture.requests.size)
        assertTrue(fixture.results.isEmpty())
    }

    @Test
    fun nativeExceptionRetiresTheBatchAndAllowsAFreshLaunch() {
        val failure = IllegalStateException("native request")
        var fail = true
        var results = 0
        val controller = PermissionBatchController(PermissionBatchPlan(entries("Camera")), { _, callback ->
            if (fail) throw failure
            callback(Result.success(true))
        }, { _, _, callback -> callback(Result.success(true)) })
        assertSame(failure, assertFailsWith<IllegalStateException> { controller.launch { results++ } })
        fail = false
        controller.launch { results++ }
        assertEquals(1, results)
    }

    @Test
    fun postAuthorizationStatusExceptionRetiresWithoutInventingDenial() {
        var fail = true
        var results = 0
        val controller = PermissionBatchController(PermissionBatchPlan(entries("Camera")), { _, callback -> callback(Result.success(true)) }, { _, _, callback ->
            if (fail) throw IllegalArgumentException("status query")
            callback(Result.success(false))
        })
        assertFailsWith<IllegalArgumentException> { controller.launch { results++ } }
        assertEquals(0, results)
        fail = false
        controller.launch { results++ }
        assertEquals(1, results)
    }

    @Test
    fun asynchronousStatusFailureCannotLeaveTheBatchWaiting() {
        val fixture = BatchFixture(entries("Camera"))
        fixture.launch()
        fixture.authorize()
        assertFailsWith<IllegalStateException> { fixture.queries.single().callback(Result.failure(IllegalStateException("query"))) }
        fixture.launch()
        assertEquals(2, fixture.requests.size)
        assertTrue(fixture.results.isEmpty())
    }

    @Test
    fun asynchronousAuthorizationFailureCannotLeaveTheBatchWaiting() {
        val fixture = BatchFixture(entries("Camera"))
        fixture.launch()
        assertFailsWith<IllegalStateException> { fixture.requests.single().callback(Result.failure(IllegalStateException("request"))) }
        fixture.launch()
        assertEquals(2, fixture.requests.size)
    }

    @Test
    fun disposedLogicalOwnerCancelsTheBatchWithoutASyntheticMap() {
        val fixture = BatchFixture(entries("Camera"))
        fixture.launch()
        fixture.authorize()
        fixture.queries.single().callback(Result.failure(CancellationException("logical owner disposed")))
        assertTrue(fixture.results.isEmpty())
        fixture.launch()
        assertEquals(2, fixture.requests.size)
    }

    @Test
    fun duplicateNativeAndStatusCallbacksCannotAdvanceAnotherStep() {
        val fixture = BatchFixture(entries("Camera", "Microphone"))
        fixture.launch()
        val native = fixture.requests.single().callback
        native(Result.success(true))
        native(Result.success(false))
        val status = fixture.queries.single().callback
        status(Result.success(true))
        native(Result.success(true))
        status(Result.success(false))
        assertEquals(2, fixture.requests.size)
        fixture.authorize()
        fixture.answer(false)
        assertEquals(mapOf("Camera" to true, "Microphone" to false), fixture.results.single())
    }

    @Test
    fun staleCompletionCannotResolveASuccessorBatch() {
        val fixture = BatchFixture(entries("Camera"))
        fixture.launch()
        fixture.authorize()
        val oldStatus = fixture.queries.single().callback
        fixture.answer(true)
        fixture.launch()
        oldStatus(Result.success(false))
        fixture.requests.first().callback(Result.success(false))
        assertEquals(1, fixture.results.size)
        fixture.authorize()
        fixture.answer(false)
        assertEquals(listOf(mapOf("Camera" to true), mapOf("Camera" to false)), fixture.results)
    }

    @Test
    fun synchronousCompletionUsesABoundedStack() {
        val permissions = (0 until 4096).map { "Permission-$it" }
        var result: Map<String, Boolean>? = null
        PermissionBatchController(PermissionBatchPlan(entries(*permissions.toTypedArray())), { _, callback -> callback(Result.success(true)) }, { _, _, callback -> callback(Result.success(true)) })
            .launch { result = it }
        assertEquals(permissions, result?.keys?.toList())
    }

    @Test
    fun callbackFailureAfterReentryDoesNotRetireTheSuccessor() {
        val fixture = BatchFixture(entries("Camera"))
        val failure = IllegalStateException("application")
        fixture.controller.launch {
            fixture.launch()
            throw failure
        }
        fixture.authorize()
        assertSame(failure, assertFailsWith<IllegalStateException> { fixture.answer(true) })
        assertEquals(2, fixture.requests.size)
        fixture.authorize()
        fixture.answer(false)
        assertEquals(listOf(mapOf("Camera" to false)), fixture.results)
    }

    @Test
    fun anEmptyCallbackMayReenterAndThrowAfterTheNewBatchCompletes() {
        val fixture = BatchFixture(emptyList())
        assertFailsWith<IllegalStateException> {
            fixture.controller.launch {
                fixture.launch()
                throw IllegalStateException("application")
            }
        }
        assertEquals(listOf(emptyMap()), fixture.results)
        fixture.launch()
        assertEquals(2, fixture.results.size)
    }

    @Test
    fun allOwnersRetireBeforeTheFirstErrorIsRethrown() {
        val first = IllegalStateException("first")
        val second = IllegalArgumentException("second")
        val retired = mutableListOf<Int>()
        val failure = assertFailsWith<IllegalStateException> {
            retirePermissionOwners(listOf(1, 2, 3, 4)) { owner ->
                retired += owner
                when (owner) {
                    1, 3 -> throw first
                    2 -> throw second
                }
            }
        }
        assertSame(first, failure)
        assertEquals(listOf(second), failure.suppressedExceptions)
        assertEquals(listOf(1, 2, 3, 4), retired)
    }

    @Test
    fun independentBatchesDoNotShareOwnershipOrMutableResultMaps() {
        val first = BatchFixture(entries("Camera"))
        val second = BatchFixture(entries("Camera"))
        first.launch()
        second.launch()
        first.authorize()
        first.answer(true)
        assertTrue(second.results.isEmpty())
        second.authorize()
        second.answer(false)
        assertEquals(mapOf("Camera" to true), first.results.single())
        assertEquals(mapOf("Camera" to false), second.results.single())
    }

    private fun entry(permission: String, authorization: String = permission, after: Set<Any> = emptySet(), priority: Int = 0) =
        PermissionBatchEntry(permission, authorization, after, priority)

    private fun entries(vararg permissions: String) = permissions.map { entry(it) }

    private class Pending(val permission: String, val callback: (Result<Boolean>) -> Unit)

    private class BatchFixture(entries: List<PermissionBatchEntry<String>>) {
        val requests = mutableListOf<Pending>()
        val queries = mutableListOf<Pending>()
        val results = mutableListOf<Map<String, Boolean>>()
        val controller = PermissionBatchController(PermissionBatchPlan(entries), { permission, callback -> requests += Pending(permission, callback) }, { permission, _, callback -> queries += Pending(permission, callback) })
        fun launch() = controller.launch { results += it }
        fun authorize(granted: Boolean = true) = requests.last().callback(Result.success(granted))
        fun answer(granted: Boolean) = queries.last().callback(Result.success(granted))
    }
}
