@file:OptIn(io.github.apdelrahman1911.nativecmpkit.permissions.ExperimentalPermissionsApi::class, kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions.helper

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.apdelrahman1911.nativecmpkit.permissions.MultiplePermissionsState
import io.github.apdelrahman1911.nativecmpkit.permissions.Notification
import io.github.apdelrahman1911.nativecmpkit.permissions.Permission
import io.github.apdelrahman1911.nativecmpkit.permissions.PermissionRequestOutcome
import io.github.apdelrahman1911.nativecmpkit.permissions.RemoteNotification
import io.github.apdelrahman1911.nativecmpkit.permissions.registerNotificationPermission
import io.github.apdelrahman1911.nativecmpkit.permissions.registerRemoteNotificationPermission
import io.github.apdelrahman1911.nativecmpkit.permissions.rememberMultiplePermissionsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import platform.Foundation.NSDate
import platform.Foundation.NSRunLoop
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.runUntilDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class NotificationPermissionBatchTest {
    @Test
    fun alreadyAuthorizedAliasesStillRegisterBeforeOneCompleteCallbackInEitherOrder() = runBlocking {
        for (permissions in listOf(listOf(Permission.Notification, Permission.RemoteNotification), listOf(Permission.RemoteNotification, Permission.Notification))) {
            val fixture = NotificationFixture(NotificationAuthorization.Authorized)
            val composition = BatchComposition(this)
            val results = mutableListOf<Map<Permission, Boolean>>()
            lateinit var state: MultiplePermissionsState
            try {
                fixture.install()
                composition.setContent {
                    state = rememberMultiplePermissionsState(permissions) {
                        fixture.events += "result"
                        results += it
                    }
                }
                state.launchMultiplePermissionRequest()
                assertEquals(listOf("register", "result"), fixture.events)
                assertEquals(0, fixture.center.prompts)
                assertEquals(listOf(permissions.associateWith { true }), results)
                assertEquals(permissions, results.single().keys.toList())
                state.launchMultiplePermissionRequest()
                assertEquals(listOf("register", "result", "register", "result"), fixture.events)
                assertEquals(2, results.size)
            } finally {
                try { composition.close() } finally { fixture.restore() }
            }
        }
    }

    @Test
    fun repeatedTapsUseOnePromptAndTheLatestRememberedCompleteCallback() = runBlocking {
        val fixture = NotificationFixture(NotificationAuthorization.NotDetermined)
        val composition = BatchComposition(this)
        val results = mutableListOf<String>()
        val callback = mutableStateOf<(Map<Permission, Boolean>) -> Unit>({ results += "old" })
        lateinit var state: MultiplePermissionsState
        try {
            fixture.install()
            composition.setContent {
                state = rememberMultiplePermissionsState(listOf(Permission.Notification, Permission.RemoteNotification), callback.value)
            }
            val original = state
            state.launchMultiplePermissionRequest()
            state.launchMultiplePermissionRequest()
            callback.value = { result ->
                assertEquals(mapOf(Permission.Notification to true, Permission.RemoteNotification to true), result)
                results += "latest"
            }
            composition.recompose()
            assertSame(original, state)
            fixture.center.status = NotificationAuthorization.Authorized
            fixture.center.pending.single()(true, false)
            assertEquals(1, fixture.center.prompts)
            assertEquals(listOf("latest"), results)
            assertEquals(listOf("register"), fixture.events)
        } finally {
            try { composition.close() } finally { fixture.restore() }
        }
    }

    @Test
    fun directLocalRequestAndBatchShareOneNativeAuthorizationInEitherOrder() = runBlocking {
        for (localFirst in listOf(true, false)) {
            val fixture = NotificationFixture(NotificationAuthorization.NotDetermined)
            val composition = BatchComposition(this)
            val results = mutableListOf<Map<Permission, Boolean>>()
            lateinit var state: MultiplePermissionsState
            try {
                fixture.install()
                composition.setContent {
                    state = rememberMultiplePermissionsState(listOf(Permission.Notification, Permission.RemoteNotification)) {
                        results += it
                    }
                }
                val local = state.permissions.first()
                if (localFirst) {
                    local.launchPermissionRequest()
                    state.launchMultiplePermissionRequest()
                } else {
                    state.launchMultiplePermissionRequest()
                    local.launchPermissionRequest()
                }
                assertEquals(1, fixture.center.prompts)
                assertTrue(fixture.events.isEmpty())
                assertTrue(results.isEmpty())

                fixture.center.status = NotificationAuthorization.Authorized
                fixture.center.pending.single()(true, false)

                assertEquals(1, fixture.center.prompts)
                assertEquals(listOf("register"), fixture.events)
                assertEquals(2, results.size)
                assertEquals(
                    setOf(mapOf(Permission.Notification to true),
                        mapOf(Permission.Notification to true, Permission.RemoteNotification to true)),
                    results.toSet(),
                )
            } finally {
                try { composition.close() } finally { fixture.restore() }
            }
        }
    }

    @Test
    fun directLocalRequestAloneDoesNotRegisterForRemoteNotifications() = runBlocking {
        val fixture = NotificationFixture(NotificationAuthorization.NotDetermined)
        val composition = BatchComposition(this)
        val results = mutableListOf<Map<Permission, Boolean>>()
        lateinit var state: MultiplePermissionsState
        try {
            fixture.install()
            composition.setContent {
                state = rememberMultiplePermissionsState(listOf(Permission.Notification, Permission.RemoteNotification)) {
                    results += it
                }
            }
            state.permissions.first().launchPermissionRequest()
            fixture.center.status = NotificationAuthorization.Authorized
            fixture.center.pending.single()(true, false)
            assertEquals(1, fixture.center.prompts)
            assertTrue(fixture.events.isEmpty())
            assertEquals(listOf(mapOf(Permission.Notification to true)), results)
        } finally {
            try { composition.close() } finally { fixture.restore() }
        }
    }

    @Test
    fun disposingTheCompositionSuppressesLateRegistrationAndBatchResults() = runBlocking {
        val fixture = NotificationFixture(NotificationAuthorization.NotDetermined)
        val composition = BatchComposition(this)
        val results = mutableListOf<Map<Permission, Boolean>>()
        lateinit var state: MultiplePermissionsState
        try {
            fixture.install()
            composition.setContent {
                state = rememberMultiplePermissionsState(listOf(Permission.Notification, Permission.RemoteNotification)) { results += it }
            }
            state.launchMultiplePermissionRequest()
            composition.disposeContent()
            fixture.center.status = NotificationAuthorization.Authorized
            fixture.center.pending.single()(true, false)
            state.launchMultiplePermissionRequest()
            assertTrue(results.isEmpty())
            assertTrue(fixture.events.isEmpty())
            assertEquals(1, fixture.center.prompts)
        } finally {
            try { composition.close() } finally { fixture.restore() }
        }
    }

    @Test
    fun callbackFailuresPreserveDeliveryAndAllowFreshRequests() {
        val center = ControlledNotificationCenter(NotificationAuthorization.NotDetermined)
        val owner = NotificationAuthorizationOwner(center) { it() }
        val first = IllegalStateException("first")
        val second = IllegalArgumentException("second")
        val results = mutableListOf<Boolean>()
        owner.launch({ true }) { _, _ -> throw first }
        owner.launch({ true }) { granted, _ -> results += granted }
        owner.launch({ true }) { _, _ -> throw second }
        assertSame(first, kotlin.test.assertFails { center.pending.single()(true, false) })
        assertEquals(listOf(second), first.suppressedExceptions)
        center.status = NotificationAuthorization.Authorized
        owner.launch({ true }) { granted, _ -> results += granted }
        assertEquals(listOf(true, true), results)
    }

    @Test
    fun settingsAndPromptStartupFailuresAllowRetry() {
        val center = ControlledNotificationCenter(NotificationAuthorization.NotDetermined)
        val owner = NotificationAuthorizationOwner(center) { it() }
        center.failAt = "settings"
        kotlin.test.assertFailsWith<IllegalStateException> { owner.launch({ true }) { _, _ -> error("unexpected delivery") } }
        center.failAt = "prompt"
        val promptFailures = mutableListOf<Pair<Boolean, PermissionRequestOutcome?>>()
        owner.launch({ true }) { granted, outcome -> promptFailures += granted to outcome }
        val expectedFailure = listOf<Pair<Boolean, PermissionRequestOutcome?>>(false to PermissionRequestOutcome.Failed)
        assertEquals(expectedFailure, promptFailures)
        center.failAt = null
        center.status = NotificationAuthorization.Authorized
        val results = mutableListOf<Boolean>()
        owner.launch({ true }) { granted, _ -> results += granted }
        assertEquals(listOf(true), results)
    }

    @Test
    fun deferredSettingsPromptStartupFailureCompletesAllWaitersAndAllowsRetry() {
        val center = ControlledNotificationCenter(NotificationAuthorization.NotDetermined, deferSettings = true)
        val owner = NotificationAuthorizationOwner(center) { it() }
        val first = mutableListOf<Pair<Boolean, PermissionRequestOutcome?>>()
        val second = mutableListOf<Pair<Boolean, PermissionRequestOutcome?>>()
        owner.launch({ true }) { granted, outcome -> first += granted to outcome }
        owner.launch({ true }) { granted, outcome -> second += granted to outcome }
        center.failAt = "prompt"
        center.pendingSettings.single()(NotificationAuthorization.NotDetermined)
        val expectedFailure = listOf<Pair<Boolean, PermissionRequestOutcome?>>(false to PermissionRequestOutcome.Failed)
        assertEquals(expectedFailure, first)
        assertEquals(expectedFailure, second)
        center.failAt = null
        center.status = NotificationAuthorization.Authorized
        val retry = mutableListOf<Boolean>()
        owner.launch({ true }) { granted, _ -> retry += granted }
        center.pendingSettings.last()(NotificationAuthorization.Authorized)
        assertEquals(listOf(true), retry)
    }

    private class NotificationFixture(status: NotificationAuthorization) {
        val center = ControlledNotificationCenter(status)
        val events = mutableListOf<String>()
        private val onMainThread: (() -> Unit) -> Unit = { it() }
        private val authorization = NotificationAuthorizationOwner(center, onMainThread)

        fun install() {
            PermissionDelegateRegistry.register(Permission.Notification, "nativecmpkit.notifications.authorization") {
                LocalNotificationPermissionHelper(
                    notificationCenter = center, onMainThread = onMainThread, authorization = authorization,
                )
            }
            PermissionDelegateRegistry.register(Permission.RemoteNotification, "nativecmpkit.notifications.authorization", priority = 1) {
                RemoteNotificationPermissionHelper(
                    center, register = { events += "register" }, onMainThread = onMainThread, authorization = authorization,
                )
            }
        }
        fun restore() {
            registerNotificationPermission(Permission.Notification)
            registerRemoteNotificationPermission(Permission.RemoteNotification)
        }
    }

    private class ControlledNotificationCenter(
        var status: NotificationAuthorization,
        private val deferSettings: Boolean = false,
    ) : RemoteNotificationCenter {
        var failAt: String? = null
        var prompts = 0
        val pendingSettings = mutableListOf<(NotificationAuthorization) -> Unit>()
        val pending = mutableListOf<(Boolean, Boolean) -> Unit>()
        override fun authorizationStatus(onResult: (NotificationAuthorization) -> Unit) {
            check(failAt != "settings")
            if (deferSettings) pendingSettings += onResult else onResult(status)
        }
        override fun requestAuthorization(onResult: (Boolean, Boolean) -> Unit) {
            check(failAt != "prompt")
            prompts++
            pending += onResult
        }
    }
}

private class BatchComposition(scope: CoroutineScope) {
    private val frameClock = BroadcastFrameClock()
    private var frameTime = 0L
    private val generation = mutableStateOf(0)
    private var committed = -1
    private val compositionJob = SupervisorJob()
    private val compositionScope = CoroutineScope(scope.coroutineContext + compositionJob + frameClock)
    private val recomposer = Recomposer(compositionScope.coroutineContext)
    private val composition = Composition(BatchApplier(), recomposer)
    private val runner = compositionScope.launch(start = CoroutineStart.UNDISPATCHED) {
        recomposer.runRecomposeAndApplyChanges()
    }
    private val lifecycleOwner = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this).apply { currentState = Lifecycle.State.CREATED }
    }
    fun setContent(content: @Composable () -> Unit) {
        composition.setContent {
            val current = generation.value
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) { content() }
            SideEffect { committed = current }
        }
    }
    suspend fun recompose() {
        withTimeout(5_000) {
            generation.value++
            do {
                Snapshot.sendApplyNotifications()
                yield()
                if (frameClock.hasAwaiters) frameClock.sendFrame(++frameTime)
                yield()
                NSRunLoop.mainRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.001))
            } while (committed != generation.value || recomposer.hasPendingWork)
        }
    }
    fun disposeContent() = composition.dispose()
    suspend fun close() {
        try { composition.dispose() } finally {
            recomposer.cancel()
            runner.cancelAndJoin()
            compositionJob.cancelAndJoin()
        }
    }
}

private class BatchApplier : AbstractApplier<Unit>(Unit) {
    override fun insertTopDown(index: Int, instance: Unit) = error("unexpected UI node")
    override fun insertBottomUp(index: Int, instance: Unit) = error("unexpected UI node")
    override fun move(from: Int, to: Int, count: Int) = error("unexpected UI node")
    override fun remove(index: Int, count: Int) = error("unexpected UI node")
    override fun onClear() = Unit
}
