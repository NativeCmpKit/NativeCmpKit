@file:OptIn(ExperimentalPermissionsApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions

import io.github.apdelrahman1911.nativecmpkit.permissions.helper.PermissionHelper
import io.github.apdelrahman1911.nativecmpkit.permissions.helper.PermissionLifecycleHelper
import io.github.apdelrahman1911.nativecmpkit.permissions.helper.PermissionDelegateRegistry
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class IOSPermissionBatchOwnerTest {
    @Test
    fun productionOwnerSerializesCameraAndMicrophoneAndPublishesOneCompleteMap() = runBlocking {
        val camera = Registered("camera")
        val microphone = Registered("microphone")
        val owner = IOSPermissionBatchOwner(listOf(camera.permission, microphone.permission), this)
        val results = mutableListOf<Map<Permission, Boolean>>()
        try {
            owner.launch { results += it }
            owner.launch { results += it }
            assertEquals(1, camera.helper.requests.size)
            assertTrue(microphone.helper.requests.isEmpty())
            camera.helper.status = PermissionStatus.Granted
            camera.helper.requests.single()(true)
            assertTrue(results.isEmpty())
            assertEquals(1, microphone.helper.requests.size)
            microphone.helper.requests.single()(false)
            assertEquals(listOf(mapOf(camera.permission to true, microphone.permission to false)), results)
            assertTrue(owner.states.first().status.isGranted)
            assertFalse(owner.states.last().status.isGranted)
        } finally {
            owner.dispose()
        }
    }

    @Test
    fun aliasDirectOverlapUsesOneHelperRequestButResolvesEachLogicalStatus() = runBlocking {
        val fine = Registered("fine", "location")
        val coarse = Registered("coarse", "location")
        val direct = mutableListOf<Boolean>()
        val owner = IOSPermissionBatchOwner(listOf(fine.permission, coarse.permission, fine.permission), this) {
            direct += it.getValue(coarse.permission)
        }
        val batches = mutableListOf<Map<Permission, Boolean>>()
        try {
            owner.states.last().launchPermissionRequest()
            owner.launch { batches += it }
            assertEquals(1, fine.helper.requests.size)
            assertTrue(coarse.helper.requests.isEmpty())
            coarse.helper.status = PermissionStatus.Granted
            fine.helper.requests.single()(true)
            assertEquals(listOf(true), direct)
            assertEquals(listOf(mapOf(fine.permission to false, coarse.permission to true)), batches)
            assertFalse(owner.states.first().status.isGranted)
            assertTrue(owner.states.last().status.isGranted)
        } finally {
            owner.dispose()
        }
    }

    @Test
    fun cycleRefusesBeforeAnyRegisteredFactoryIsInvoked() = runBlocking {
        var factories = 0
        val first = Permission("cycle-first")
        val second = Permission("cycle-second")
        PermissionDelegateRegistry.register(first, "first", setOf("second")) { factories++; ControlledHelper() }
        PermissionDelegateRegistry.register(second, "second", setOf("first")) { factories++; ControlledHelper() }
        assertFailsWith<IllegalArgumentException> { IOSPermissionBatchOwner(listOf(first, second), this) }
        assertEquals(0, factories)
    }

    @Test
    fun originalRegisterPositionalAndTrailingLambdaShapesStayUnambiguousAndUnaliased() = runBlocking {
        val first = Permission("old-positional")
        val second = Permission("old-trailing")
        val firstHelper = ControlledHelper()
        val secondHelper = ControlledHelper()
        PermissionDelegateRegistry.register(first, { firstHelper })
        PermissionDelegateRegistry.register(second) { secondHelper }
        val owner = IOSPermissionBatchOwner(listOf(first, second), this)
        try {
            owner.launch {}
            firstHelper.requests.single()(false)
            assertEquals(1, secondHelper.requests.size)
        } finally {
            owner.dispose()
        }
    }

    @Test
    fun disposalDuringAliasStatusQueryDropsLateAnswersAndRetiresEveryHelper() = runBlocking {
        val gallery = Registered("gallery", "photos")
        val image = Registered("image", "photos")
        val owner = IOSPermissionBatchOwner(listOf(gallery.permission, image.permission), this)
        val batches = mutableListOf<Map<Permission, Boolean>>()
        owner.launch { batches += it }
        gallery.helper.deferQueries = true
        gallery.helper.requests.single()(true)
        val retained = gallery.helper.queries.single()
        owner.dispose()
        retained(PermissionStatus.Granted)
        owner.launch { batches += it }
        assertTrue(batches.isEmpty())
        assertEquals(1, gallery.helper.disposals)
        assertEquals(1, image.helper.disposals)
        assertFalse(owner.states.first().status.isGranted)
    }

    @Test
    fun helperQueryExceptionReportsFailureAndDoesNotResolveItsSuccessor() = runBlocking {
        val camera = Registered("query-failure")
        val owner = IOSPermissionBatchOwner(listOf(camera.permission), this)
        val results = mutableListOf<Map<Permission, Boolean>>()
        try {
            owner.launch { results += it }
            val old = camera.helper.requests.single()
            camera.helper.queryFailure = IllegalStateException("query")
            old(true)
            assertEquals(listOf(mapOf(camera.permission to false)), results)
            assertEquals(PermissionRequestOutcome.Failed, owner.states.single().details.lastRequest)
            results.clear()
            camera.helper.queryFailure = null
            owner.launch { results += it }
            old(false)
            assertTrue(results.isEmpty())
            camera.helper.status = PermissionStatus.Granted
            camera.helper.requests.last()(true)
            assertEquals(listOf(mapOf(camera.permission to true)), results)
        } finally {
            owner.dispose()
        }
    }

    @Test
    fun everyHelperRetiresEvenWhenDisposalThrowsAndLateCallbacksAreHarmless() = runBlocking {
        val first = Registered("dispose-first")
        val second = Registered("dispose-second")
        val third = Registered("dispose-third")
        val failure = IllegalStateException("first")
        val later = IllegalArgumentException("second")
        first.helper.disposeFailure = failure
        second.helper.disposeFailure = later
        val owner = IOSPermissionBatchOwner(listOf(first.permission, second.permission, third.permission), this)
        owner.launch { error("disposed callback") }
        val retained = first.helper.requests.single()
        assertSame(failure, assertFailsWith<IllegalStateException> { owner.dispose() })
        retained(true)
        assertEquals(listOf<Throwable>(later), failure.suppressedExceptions)
        assertEquals(listOf(1, 1, 1), listOf(first, second, third).map { it.helper.disposals })
        owner.dispose()
    }

    @Test
    fun failedInitialObservationKeepsEveryAllocatedHelperOwnedUntilDisposal() = runBlocking {
        val first = Registered("construct-first")
        val second = Registered("construct-second")
        second.helper.queryFailure = IllegalStateException("initial query")
        val owner = IOSPermissionBatchOwner(listOf(first.permission, second.permission), this)
        assertEquals(PermissionRequestOutcome.Failed, owner.states.last().details.lastRequest)
        owner.dispose()
        assertEquals(1, first.helper.disposals)
        assertEquals(1, second.helper.disposals)
    }

    private class Registered(name: String, authorization: String = name) {
        val permission = Permission("batch-test-$name")
        val helper = ControlledHelper()
        init {
            PermissionDelegateRegistry.register(permission, authorization) { helper }
        }
    }

    private class ControlledHelper : PermissionHelper, PermissionLifecycleHelper {
        val requests = mutableListOf<(Boolean) -> Unit>()
        val queries = mutableListOf<(PermissionStatus) -> Unit>()
        var status: PermissionStatus = PermissionStatus.Denied(true)
        var deferQueries = false
        var queryFailure: Throwable? = null
        var disposeFailure: Throwable? = null
        var disposals = 0
        override fun launchPermissionRequest(onPermissionResult: (Boolean) -> Unit) {
            requests += onPermissionResult
        }
        override fun getPermissionStatus(onPermissionResult: (PermissionStatus) -> Unit) {
            queryFailure?.let { throw it }
            if (deferQueries) queries += onPermissionResult else onPermissionResult(status)
        }
        override fun dispose() {
            disposals++
            disposeFailure?.let { throw it }
        }
    }
}
