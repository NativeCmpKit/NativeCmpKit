@file:OptIn(io.github.apdelrahman1911.nativecmpkit.permissions.ExperimentalPermissionsApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions.helper

import io.github.apdelrahman1911.nativecmpkit.permissions.PermissionStatus
import platform.Foundation.NSThread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Injected EventKit boundary only: never requests system access or reads real calendar data. */
class CalendarPermissionDispatchTest {
    @Test
    fun legacyReadAndWriteDispatchOnlyLegacyApi() {
        for (mode in CalendarAccessMode.entries) {
            val store = FakeStore()
            assertTrue(request(mode, 16, store))
            assertEquals(listOf(CalendarRequestKind.Legacy), store.requests)
        }
    }

    @Test
    fun modernReadAndWriteDispatchDistinctApis() {
        for ((mode, kind) in listOf(CalendarAccessMode.Read to CalendarRequestKind.FullAccess,
                CalendarAccessMode.Write to CalendarRequestKind.WriteOnly)) {
            val store = FakeStore()
            assertTrue(request(mode, 17, store))
            assertEquals(listOf(kind), store.requests)
        }
    }

    @Test
    fun missingMatchingPurposeStringPreventsNativeRequest() {
        val store = FakeStore()
        assertFalse(request(CalendarAccessMode.Read, 17, store, configured = { it == CalendarRequestKind.Legacy }))
        assertTrue(store.requests.isEmpty())
    }

    @Test
    fun unknownVersionPreventsNativeRequest() {
        val store = FakeStore()
        assertFalse(request(CalendarAccessMode.Read, null, store))
        assertTrue(store.requests.isEmpty())
    }

    @Test
    fun grantedStatusDoesNotPromptOrRequireAKey() {
        val store = FakeStore(status = CalendarAuthorization.Full)
        assertTrue(request(CalendarAccessMode.Read, 17, store, configured = { error("Already granted") }))
        assertTrue(store.requests.isEmpty())
    }

    @Test
    fun writeOnlyReadUpgradeUsesFullAccessButWriteDoesNotPrompt() {
        val readStore = FakeStore(status = CalendarAuthorization.WriteOnly)
        assertTrue(request(CalendarAccessMode.Read, 17, readStore))
        assertEquals(listOf(CalendarRequestKind.FullAccess), readStore.requests)
        val writeStore = FakeStore(status = CalendarAuthorization.WriteOnly)
        assertTrue(request(CalendarAccessMode.Write, 17, writeStore))
        assertTrue(writeStore.requests.isEmpty())
    }

    @Test
    fun nativeErrorAndDenialAreFalse() {
        assertFalse(request(CalendarAccessMode.Read, 17, FakeStore(failed = true)))
        assertFalse(request(CalendarAccessMode.Read, 17, FakeStore(granted = false)))
        val denied = FakeStore(status = CalendarAuthorization.Denied)
        assertFalse(request(CalendarAccessMode.Read, 17, denied))
        assertTrue(denied.requests.isEmpty())
    }

    @Test
    fun statusReflectsWriteOnlyAndRefreshesAfterSettingsChange() {
        assertTrue(NSThread.isMainThread, "Native test runner must drive the main thread")
        val store = FakeStore(status = CalendarAuthorization.WriteOnly)
        val helper = CalendarPermissionHelper(CalendarAccessMode.Read, store, { 17 }, { true })
        var status: PermissionStatus? = null
        helper.getPermissionStatus { status = it }
        assertFalse(assertIs<PermissionStatus.Denied>(status).shouldShowRationale)
        store.status = CalendarAuthorization.Full
        helper.getPermissionStatus { status = it }
        assertIs<PermissionStatus.Granted>(status)
    }
}

private fun request(
    mode: CalendarAccessMode,
    version: Int?,
    store: FakeStore,
    configured: (CalendarRequestKind) -> Boolean = { true },
): Boolean {
    assertTrue(NSThread.isMainThread, "Native test runner must drive the main thread")
    val results = mutableListOf<Boolean>()
    CalendarPermissionHelper(mode, store, { version }, configured).launchPermissionRequest { results += it }
    assertEquals(1, results.size)
    return results.single()
}

private class FakeStore(
    var status: CalendarAuthorization = CalendarAuthorization.NotDetermined,
    private val granted: Boolean = true,
    private val failed: Boolean = false,
) : CalendarEventStore {
    val requests = mutableListOf<CalendarRequestKind>()
    override fun authorization(): CalendarAuthorization {
        assertTrue(NSThread.isMainThread)
        return status
    }
    override fun request(kind: CalendarRequestKind, completion: (Boolean, Boolean) -> Unit) {
        assertTrue(NSThread.isMainThread)
        requests += kind
        completion(granted, failed)
    }
}
