package io.github.apdelrahman1911.nativecmpkit.permissions.helper

import io.github.apdelrahman1911.nativecmpkit.permissions.ExperimentalPermissionsApi
import io.github.apdelrahman1911.nativecmpkit.permissions.PermissionStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Controlled dispatcher tests; these do not exercise UIApplication or an APNs connection. */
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
        assertEquals(3, fixture.main.inlineExecutions)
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

        var inlineExecutions = 0
            private set

        fun dispatch(block: () -> Unit) {
            if (executing && inlineWhenExecuting) {
                inlineExecutions++
                block()
            } else pending.addLast(block)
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
