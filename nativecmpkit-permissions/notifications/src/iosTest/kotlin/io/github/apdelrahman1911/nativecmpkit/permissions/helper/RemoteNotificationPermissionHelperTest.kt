package io.github.apdelrahman1911.nativecmpkit.permissions.helper

import io.github.apdelrahman1911.nativecmpkit.permissions.ExperimentalPermissionsApi
import io.github.apdelrahman1911.nativecmpkit.permissions.PermissionStatus
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDate
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSRunLoop
import platform.Foundation.NSThread
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.runUntilDate
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Fake notification center and registration hook with controlled and Darwin dispatchers. */
@OptIn(ExperimentalPermissionsApi::class)
class RemoteNotificationPermissionHelperTest {
    @Test
    fun alreadyAuthorizedRegistersBeforeReportingSuccess() {
        val fixture = Fixture()
        fixture.request()
        fixture.deliverStatus(NotificationAuthorization.Authorized)
        assertEquals(listOf("settings", "register", "result:true"), fixture.events)
        assertEquals(0, fixture.center.authorizationRequests)
    }

    @Test
    fun provisionalAuthorizationRegistersWithoutAnotherPrompt() {
        val fixture = Fixture()
        fixture.request()
        fixture.deliverStatus(NotificationAuthorization.Provisional)
        assertEquals(listOf("settings", "register", "result:true"), fixture.events)
        assertEquals(0, fixture.center.authorizationRequests)
    }

    @Test
    fun ephemeralAuthorizationRegistersWithoutAnotherPrompt() {
        val fixture = Fixture()
        fixture.request()
        fixture.deliverStatus(NotificationAuthorization.Ephemeral)
        assertEquals(listOf("settings", "register", "result:true"), fixture.events)
        assertEquals(0, fixture.center.authorizationRequests)
    }

    @Test
    fun freshAuthorizationRegistersOnlyAfterGrantOnTheDispatcher() {
        val fixture = Fixture()
        fixture.request()
        fixture.deliverStatus(NotificationAuthorization.NotDetermined)
        assertEquals(listOf("settings", "authorize"), fixture.events)
        fixture.center.completeAuthorization(true)
        assertEquals(listOf("settings", "authorize"), fixture.events)
        fixture.main.drain()
        assertEquals(listOf("settings", "authorize", "register", "result:true"), fixture.events)
        assertEquals(1, fixture.center.authorizationRequests)
    }

    @Test
    fun duplicateNativeGrantRegistersOnceAndLateGrantAfterDisposalDoesNotRegister() {
        for (dispose in listOf(false, true)) {
            val fixture = Fixture()
            fixture.request()
            fixture.deliverStatus(NotificationAuthorization.NotDetermined)
            if (dispose) {
                fixture.helper.dispose()
                fixture.main.drain()
            }
            fixture.center.completeAuthorization(true, deliveries = 2)
            fixture.main.drain()
            val expected = listOf("settings", "authorize") +
                if (dispose) emptyList() else listOf("register", "result:true")
            assertEquals(expected, fixture.events)
        }
    }

    @Test
    fun refusedFreshAuthorizationDoesNotRegister() {
        val fixture = Fixture()
        fixture.request()
        fixture.deliverStatus(NotificationAuthorization.NotDetermined)
        fixture.center.completeAuthorization(false)
        fixture.main.drain()
        assertEquals(listOf("settings", "authorize", "result:false"), fixture.events)
    }

    @Test
    fun deniedAndUnknownStatusDoNotPromptOrRegister() {
        for (status in listOf(NotificationAuthorization.Denied, NotificationAuthorization.Unknown)) {
            val fixture = Fixture()
            fixture.request()
            fixture.deliverStatus(status)
            assertEquals(listOf("settings", "result:false"), fixture.events)
            assertEquals(0, fixture.center.authorizationRequests)
        }
    }

    @Test
    fun eachRemoteRequestWithExistingAuthorizationRegistersOnce() {
        val fixture = Fixture()
        fixture.request()
        fixture.deliverStatus(NotificationAuthorization.Authorized)
        fixture.request()
        fixture.deliverStatus(NotificationAuthorization.Authorized)
        assertEquals(2, fixture.events.count { it == "register" })
        assertEquals(2, fixture.events.count { it == "result:true" })
        assertEquals(0, fixture.center.authorizationRequests)
    }

    @Test
    fun settingsCompletionCannotRegisterOutsideTheDispatcher() {
        val fixture = Fixture()
        fixture.request()
        assertTrue(fixture.events.isEmpty())
        fixture.main.drain()
        assertEquals(listOf("settings"), fixture.events)
        fixture.center.completeStatus(NotificationAuthorization.Authorized)
        assertEquals(listOf("settings"), fixture.events)
        fixture.main.drain()
        assertEquals(listOf("settings", "register", "result:true"), fixture.events)
    }

    @Test
    @OptIn(ExperimentalForeignApi::class)
    fun backgroundAuthorizationCompletionRegistersAndReportsOnDarwinMainThread() {
        assertTrue(NSThread.isMainThread)
        val events = mutableListOf<String>()
        val center = object : RemoteNotificationCenter {
            override fun authorizationStatus(onResult: (NotificationAuthorization) -> Unit) {
                assertTrue(NSThread.isMainThread)
                onResult(NotificationAuthorization.NotDetermined)
            }

            override fun requestAuthorization(onResult: (Boolean, Boolean) -> Unit) {
                assertTrue(NSThread.isMainThread)
                events += "authorize"
                dispatch_async(dispatch_get_global_queue(0, 0u)) {
                    onResult(!NSThread.isMainThread, false)
                }
            }
        }
        val helper = RemoteNotificationPermissionHelper(
            notificationCenter = center,
            register = {
                assertTrue(NSThread.isMainThread)
                events += "register"
            },
            authorization = NotificationAuthorizationOwner(center, ::runOnPermissionMainThread),
        )

        try {
            helper.launchPermissionRequest { granted ->
                assertTrue(NSThread.isMainThread)
                events += "result:$granted"
            }
            assertEquals(listOf("authorize"), events)
            val deadline = NSProcessInfo.processInfo.systemUptime + 5.0
            while (events.size < 3 && NSProcessInfo.processInfo.systemUptime < deadline) {
                NSRunLoop.mainRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.002))
            }
            assertEquals(listOf("authorize", "register", "result:true"), events)
        } finally {
            helper.dispose()
        }
    }

    @Test
    fun statusQueryPreservesAuthorizationMappingWithoutRegistering() {
        for (authorization in NotificationAuthorization.entries) {
            val fixture = Fixture()
            val results = mutableListOf<PermissionStatus>()
            fixture.helper.getPermissionStatus {
                assertTrue(fixture.main.executing)
                results += it
            }
            fixture.main.drain()
            fixture.deliverStatus(authorization)
            val expected = when (authorization) {
                NotificationAuthorization.Authorized,
                NotificationAuthorization.Provisional,
                NotificationAuthorization.Ephemeral,
                -> PermissionStatus.Granted
                NotificationAuthorization.NotDetermined, NotificationAuthorization.Unknown -> PermissionStatus.Denied(false)
                NotificationAuthorization.Denied,
                -> PermissionStatus.Denied(true)
            }
            assertEquals(listOf(expected), results)
            assertEquals(listOf("settings"), fixture.events)
        }
    }

    @Test
    fun overlappingRequestsShareSettingsAndPromptButEachReceivesItsResult() {
        val fixture = Fixture()
        val results = mutableListOf<String>()
        fixture.helper.launchPermissionRequest {
            assertTrue(fixture.main.executing)
            results += "first:$it"
        }
        fixture.helper.launchPermissionRequest {
            assertTrue(fixture.main.executing)
            results += "second:$it"
        }
        fixture.deliverStatus(NotificationAuthorization.NotDetermined)
        assertEquals(1, fixture.center.authorizationRequests)
        assertTrue(results.isEmpty())

        fixture.center.completeAuthorization(true)
        assertTrue(results.isEmpty())
        fixture.main.drain()
        assertEquals(listOf("first:true", "second:true"), results)
        assertEquals(listOf("settings", "authorize", "register", "register"), fixture.events)
    }

    @Test
    fun synchronousGrantCanCompleteReentrantlyOnTheInjectedDispatcher() {
        val fixture = Fixture(
            inlineWhenExecuting = true,
            synchronousStatus = NotificationAuthorization.NotDetermined,
            synchronousGrant = true,
        )
        fixture.request()
        assertTrue(fixture.events.isEmpty())
        fixture.main.drain()
        assertEquals(listOf("settings", "authorize", "register", "result:true"), fixture.events)
        // The shared authorization owner dispatches entry once, then the settings
        // and authorization callbacks inline. Registration and application delivery
        // already run inside that second callback; there is no third dispatch boundary.
        assertEquals(1, fixture.main.queuedExecutions)
        assertEquals(2, fixture.main.inlineExecutions)
        assertEquals(1, fixture.center.authorizationRequests)
    }

    @Test
    fun synchronousCompletionFailureSurfacesAndAllowsTheReentrantRequest() {
        val fixture = Fixture(
            inlineWhenExecuting = true,
            synchronousStatus = NotificationAuthorization.NotDetermined,
            synchronousGrant = true,
        )
        val failure = IllegalStateException("application callback failure")
        fixture.helper.launchPermissionRequest { granted ->
            assertTrue(granted)
            fixture.request()
            throw failure
        }

        assertSame(failure, assertFailsWith<IllegalStateException> { fixture.main.drain() })
        assertEquals(
            listOf("settings", "authorize", "register", "settings", "authorize", "register", "result:true"),
            fixture.events,
        )
    }

    private class Fixture(
        inlineWhenExecuting: Boolean = false,
        synchronousStatus: NotificationAuthorization? = null,
        synchronousGrant: Boolean? = null,
    ) {
        val events = mutableListOf<String>()
        val main = ControlledMainDispatcher(inlineWhenExecuting)
        val center = FakeNotificationCenter(main, events, synchronousStatus, synchronousGrant)
        val helper = RemoteNotificationPermissionHelper(
            notificationCenter = center,
            register = {
                assertTrue(main.executing)
                events += "register"
            },
            onMainThread = main::dispatch,
            authorization = NotificationAuthorizationOwner(center, main::dispatch),
        )

        fun request() {
            helper.launchPermissionRequest {
                assertTrue(main.executing)
                events += "result:$it"
            }
        }

        fun deliverStatus(status: NotificationAuthorization) {
            main.drain()
            center.completeStatus(status)
            main.drain()
        }
    }

    private class FakeNotificationCenter(
        private val main: ControlledMainDispatcher,
        private val events: MutableList<String>,
        private val synchronousStatus: NotificationAuthorization? = null,
        private val synchronousGrant: Boolean? = null,
    ) : RemoteNotificationCenter {
        private val statusCompletions = mutableListOf<(NotificationAuthorization) -> Unit>()
        private val authorizationCompletions = mutableListOf<(Boolean, Boolean) -> Unit>()
        var authorizationRequests = 0
            private set

        override fun authorizationStatus(onResult: (NotificationAuthorization) -> Unit) {
            assertTrue(main.executing)
            events += "settings"
            if (synchronousStatus != null) onResult(synchronousStatus)
            else statusCompletions += onResult
        }

        override fun requestAuthorization(onResult: (Boolean, Boolean) -> Unit) {
            assertTrue(main.executing)
            events += "authorize"
            authorizationRequests++
            if (synchronousGrant != null) onResult(synchronousGrant, false)
            else authorizationCompletions += onResult
        }

        fun completeStatus(status: NotificationAuthorization) {
            statusCompletions.removeAt(0)(status)
        }

        fun completeAuthorization(granted: Boolean, deliveries: Int = 1) {
            val callback = authorizationCompletions.removeAt(0)
            repeat(deliveries) { callback(granted, false) }
        }
    }

    private class ControlledMainDispatcher(private val inlineWhenExecuting: Boolean = false) {
        private val pending = ArrayDeque<() -> Unit>()
        var executing = false
            private set

        var queuedExecutions = 0
            private set

        var inlineExecutions = 0
            private set

        fun dispatch(block: () -> Unit) {
            if (executing && inlineWhenExecuting) {
                inlineExecutions++
                block()
            } else {
                queuedExecutions++
                pending.addLast(block)
            }
        }

        fun drain() {
            assertFalse(executing)
            var steps = 0
            while (pending.isNotEmpty()) {
                check(++steps <= 20) { "Unexpected dispatcher loop" }
                executing = true
                try { pending.removeFirst()() } finally { executing = false }
            }
        }
    }
}
