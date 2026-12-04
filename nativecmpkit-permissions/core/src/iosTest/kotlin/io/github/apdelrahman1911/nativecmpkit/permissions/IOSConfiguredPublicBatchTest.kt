@file:OptIn(ExperimentalPermissionsApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.apdelrahman1911.nativecmpkit.permissions.helper.PermissionDelegateRegistry
import io.github.apdelrahman1911.nativecmpkit.permissions.helper.PermissionHelper
import io.github.apdelrahman1911.nativecmpkit.permissions.helper.PermissionLifecycleHelper
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSThread
import kotlin.test.*

/** Real public identities, production alias/dependency registration, and controlled native results.
 * This verifies public Compose batching, not presentation of OS privacy dialogs.
 */
class IOSConfiguredPublicBatchTest {
    @Test fun cameraAndRecordAudioRunSequentiallyWithDeniedMicrophone() = verify(
        listOf(Permission.Camera, Permission.RecordAudio),
        listOf(Permission.Camera, Permission.RecordAudio), setOf(Permission.RecordAudio),
    )

    @Test fun fineAndCoarseShareOnePromptAndResolveApproximateOnlyAccess() = verify(
        listOf(Permission.FineLocation, Permission.CoarseLocation),
        listOf(Permission.FineLocation), setOf(Permission.FineLocation),
    )

    @Test fun locationAndBackgroundLocationRunForegroundFirstWithDeniedUpgrade() = verify(
        // There is no generic Location constant; CoarseLocation is the public foreground capability.
        listOf(Permission.BackgroundLocation, Permission.CoarseLocation),
        listOf(Permission.CoarseLocation, Permission.BackgroundLocation), setOf(Permission.BackgroundLocation),
    )

    @Test fun galleryAndReadImageShareOneDeniedPhotoPrompt() = verify(
        listOf(Permission.Gallery, Permission.ReadImage), listOf(Permission.Gallery),
        setOf(Permission.Gallery, Permission.ReadImage),
    )

    @Test fun notificationAndRemoteNotificationUseTheRemoteRepresentativeAndOneDeniedPrompt() = verify(
        listOf(Permission.Notification, Permission.RemoteNotification), listOf(Permission.RemoteNotification),
        setOf(Permission.Notification, Permission.RemoteNotification),
    )

    private fun verify(permissions: List<Permission>, requestOrder: List<Permission>, denied: Set<Permission>) = runBlocking {
        assertTrue(NSThread.isMainThread)
        val events = mutableListOf<String>()
        val helpers = permissions.associateWith { ControlledHelper(it, events) }
        val restore = helpers.map { (permission, helper) -> PermissionDelegateRegistry.replaceFactory(permission) { helper } }
        val job = SupervisorJob()
        val recomposer = Recomposer(coroutineContext + job)
        val composition = Composition(NoNodes(), recomposer)
        val lifecycleOwner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this).apply { currentState = Lifecycle.State.CREATED }
        }
        val results = mutableListOf<Map<Permission, Boolean>>()
        lateinit var state: MultiplePermissionsState
        try {
            composition.setContent {
                CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                    state = rememberMultiplePermissionsState(permissions) { results += it; events += "result" }
                }
            }
            events.clear()
            state.launchMultiplePermissionRequest()
            val expected = mutableListOf("request:${requestOrder.first().name}")
            assertEquals(expected, events)
            requestOrder.forEachIndexed { index, representative ->
                assertTrue(results.isEmpty())
                assertEquals(1, helpers.getValue(representative).requests.size)
                helpers.forEach { (permission, helper) -> helper.status = if (permission in denied) PermissionStatus.Denied(false) else PermissionStatus.Granted }
                val step = permissions.filter { PermissionDelegateRegistry.batchEntry(it).authorization ==
                    PermissionDelegateRegistry.batchEntry(representative).authorization }
                expected += "complete:${representative.name}"
                // Resolution follows the requested logical order even when the representative differs.
                step.forEach { expected += "status:${it.name}" }
                if (index < requestOrder.lastIndex) expected += "request:${requestOrder[index + 1].name}"
                else expected += "result"
                helpers.getValue(representative).complete(representative !in denied)
                assertEquals(expected, events)
            }
            val expectedResult = permissions.associateWith { it !in denied }
            assertEquals(listOf(expectedResult), results)
            assertEquals(permissions, results.single().keys.toList())
            assertEquals(requestOrder, events.filter { it.startsWith("request:") }.map { event -> permissions.single { "request:${it.name}" == event } })
            composition.dispose()
            helpers.values.forEach { helper ->
                helper.requests.forEach { it(true) } // Retained callbacks from retired owners must stay silent.
                assertEquals(1, helper.disposals)
            }
            state.launchMultiplePermissionRequest()
            assertEquals(listOf(expectedResult), results)
        } finally {
            composition.dispose()
            recomposer.cancel()
            job.cancelAndJoin()
            restore.reversed().forEach { it() }
        }
    }

    private class ControlledHelper(val permission: Permission, val events: MutableList<String>) : PermissionHelper, PermissionLifecycleHelper {
        var status: PermissionStatus = PermissionStatus.Denied(false)
        val requests = mutableListOf<(Boolean) -> Unit>()
        var disposals = 0
        override fun launchPermissionRequest(onPermissionResult: (Boolean) -> Unit) {
            events += "request:${permission.name}"
            requests += onPermissionResult
        }
        override fun getPermissionStatus(onPermissionResult: (PermissionStatus) -> Unit) {
            events += "status:${permission.name}"
            onPermissionResult(status)
        }
        fun complete(granted: Boolean) {
            events += "complete:${permission.name}"
            requests.single()(granted)
        }
        override fun dispose() { disposals++ }
    }
    private class NoNodes : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = error("Unexpected UI node")
        override fun insertBottomUp(index: Int, instance: Unit) = error("Unexpected UI node")
        override fun move(from: Int, to: Int, count: Int) = error("Unexpected UI node")
        override fun remove(index: Int, count: Int) = error("Unexpected UI node")
        override fun onClear() = Unit
    }
}
