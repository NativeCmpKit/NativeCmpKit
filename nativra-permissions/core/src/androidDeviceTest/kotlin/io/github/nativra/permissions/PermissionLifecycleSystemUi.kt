// SPDX-License-Identifier: Apache-2.0
package io.github.nativra.permissions

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.pm.ApplicationInfo
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import java.util.Locale
import kotlin.test.*

/** Exact, fresh native API35/en controls; unknown/foreign/stale/ambiguous is not success. */
internal class PermissionLifecycleSystemUi : AutoCloseable {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val automation = instrumentation.uiAutomation
    private val originalFlags = automation.serviceInfo.flags
    private val permissionPackages = setOf("com.android.permissioncontroller", "com.google.android.permissioncontroller")
    private val settingsPackages = permissionPackages + "com.android.settings"
    init {
        assertEquals("en", Locale.getDefault().language, "This finite Settings selector has only an English native contract")
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        }
    }

    fun locationGrant(precise: Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 30000
        if (precise) {
            // Fresh location dialogs expose the fine/coarse radio toggle; Android 15
            // approximate->precise upgrade dialogs omit the radio and show
            // permission_location_accuracy_fine_only directly above the confirm button.
            awaitRoot(permissionPackages, deadline) { root, packageName ->
                val namespaces = linkedSetOf(packageName)
                if (packageName in permissionPackages) namespaces += "com.android.permissioncontroller"
                val radios = namespaces.flatMap { root.findAccessibilityNodeInfosByViewId("$it:id/permission_location_accuracy_radio_fine") }
                val fineOnly = namespaces.flatMap { root.findAccessibilityNodeInfosByViewId("$it:id/permission_location_accuracy_fine_only") }
                try {
                    val visibleRadio = radios.filter { it.refresh() && it.isVisibleToUser }
                    if (visibleRadio.size == 1) {
                        var node = visibleRadio.single()
                        val ancestors = mutableListOf<AccessibilityNodeInfo>()
                        try {
                            while (!node.isClickable && ancestors.size < 6) {
                                node = assertNotNull(node.parent).also { ancestors += it }
                            }
                            assertTrue(node.refresh() && node.isVisibleToUser && node.isEnabled && node.isClickable)
                            assertTrue(node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                            true
                        } finally { ancestors.forEach { it.recycle() } }
                    } else {
                        fineOnly.any { it.refresh() && it.isVisibleToUser }
                    }
                } finally {
                    radios.forEach { it.recycle() }
                    fineOnly.forEach { it.recycle() }
                }
            }
        } else {
            clickIds(permissionPackages, deadline, "permission_location_accuracy_radio_coarse")
        }
        clickIds(permissionPackages, deadline, "permission_allow_foreground_only_button")
    }

    fun notificationGrant() = clickIds(permissionPackages, SystemClock.elapsedRealtime() + 30000, "permission_allow_button")

    fun cameraGrant() {
        val deadline = SystemClock.elapsedRealtime() + 30000
        clickText(setOf("com.android.settings"), deadline, "Permissions", allowScroll = true)
        val camera = instrumentation.targetContext.packageManager
            .getPermissionGroupInfo("android.permission-group.CAMERA", 0)
            .loadLabel(instrumentation.targetContext.packageManager).toString()
        clickText(settingsPackages, deadline, camera, allowScroll = true)
        clickIds(permissionPackages, deadline, "allow_foreground_only_radio_button", "foreground_only_radio_button")
    }

    fun notificationToggle(enabled: Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 30000
        click(setOf("com.android.settings"), deadline, { root, _ ->
            root.findAccessibilityNodeInfosByViewId("com.android.settings:id/switch_widget") +
                root.findAccessibilityNodeInfosByViewId("android:id/switch_widget")
        }, { node -> node.isCheckable && node.isChecked != enabled }, requireChecked = !enabled)
        // Reacquire/read the actual OS switch after the click; the library/native permission
        // and same-process observations are separate mandatory assertions in the test.
        awaitRoot(setOf("com.android.settings"), deadline) { root, _ ->
            val acquired = root.findAccessibilityNodeInfosByViewId("com.android.settings:id/switch_widget") +
                root.findAccessibilityNodeInfosByViewId("android:id/switch_widget")
            try {
                val matches = acquired.filter { node -> node.refresh() && node.isVisibleToUser && node.isEnabled && node.isCheckable }
                assertTrue(matches.size <= 1, "An ambiguous native notification switch is unverified")
                matches.size == 1 && matches.single().isChecked == enabled
            } finally { acquired.forEach { it.recycle() } }
        }
    }

    fun assertSettingsVisible() {
        awaitRoot(settingsPackages, SystemClock.elapsedRealtime() + 30000) { _, _ -> true }
    }

    fun assertOwnedHost() {
        awaitRoot(setOf(OwnedPermissionLifecycle.PACKAGE), SystemClock.elapsedRealtime() + 15000) { _, _ -> true }
    }

    fun backToOwned() {
        val deadline = SystemClock.elapsedRealtime() + 25000
        var backs = 0
        while (SystemClock.elapsedRealtime() < deadline) {
            val root = automation.rootInActiveWindow
            try {
                if (root != null && root.refresh() && root.isVisibleToUser) {
                    val packageName = assertNotNull(root.packageName).toString()
                    if (packageName == OwnedPermissionLifecycle.PACKAGE) return
                    assertTrue(packageName in settingsPackages, "A foreign window cannot be navigated as the owned Settings round trip")
                    assertSystem(packageName)
                    check(backs++ < 5) { "The original Activity did not return after the bounded native Back sequence" }
                    check(SystemClock.elapsedRealtime() < deadline)
                    assertTrue(automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
                    val remaining = deadline - SystemClock.elapsedRealtime()
                    check(remaining > 0) { "Native Back exceeded its original deadline" }
                    // Observe actual OS idleness before another fresh root/Back. Never spam
                    // Back against a stale in-flight Settings transition and close the host.
                    automation.waitForIdle(250, minOf(4000L, remaining))
                    // Allow Android 15 window transition animation to complete before issuing another Back
                    // so a second Back never lands on the newly-resumed owned Activity and finishes it.
                    val settleUntil = minOf(deadline, SystemClock.elapsedRealtime() + 1200L)
                    while (SystemClock.elapsedRealtime() < settleUntil) {
                        val after = automation.rootInActiveWindow
                        val arrived = try {
                            after != null && after.refresh() && after.isVisibleToUser &&
                                after.packageName?.toString() == OwnedPermissionLifecycle.PACKAGE
                        } finally { after?.recycle() }
                        if (arrived) return
                        sleepBefore(deadline, 60)
                    }
                }
            } finally { root?.recycle() }
            sleepBefore(deadline, 40)
        }
        fail("The original owned Activity was not observed after native Settings Back")
    }

    private fun clickIds(packages: Set<String>, deadline: Long, vararg ids: String) =
        click(packages, deadline, { root, packageName ->
            // Google-repackaged PermissionController (com.google.android.permissioncontroller)
            // retains the AOSP com.android.permissioncontroller R namespace for view IDs.
            val namespaces = linkedSetOf(packageName)
            if (packageName in permissionPackages) namespaces += "com.android.permissioncontroller"
            val found = mutableListOf<AccessibilityNodeInfo>()
            for (namespace in namespaces) {
                for (id in ids) {
                    found += root.findAccessibilityNodeInfosByViewId("$namespace:id/$id")
                }
                if (found.isNotEmpty()) break
            }
            found
        }, { node -> ids.any { node.viewIdResourceName?.endsWith(":id/$it") == true } })

    private fun clickText(packages: Set<String>, deadline: Long, label: String, allowScroll: Boolean = false) =
        click(packages, deadline, { root, _ ->
            val direct = root.findAccessibilityNodeInfosByText(label)
            if (direct.any { it.text?.toString() == label }) {
                direct
            } else {
                direct.forEach { it.recycle() }
                // Android 15 Jetpack Compose Settings (SPA) nodes are not always indexed by
                // findAccessibilityNodeInfosByText; bounded tree traversal finds the exact node.
                collectExactTextNodes(root, label)
            }
        }, { node -> node.text?.toString() == label }, allowScroll = allowScroll)

    private fun collectExactTextNodes(root: AccessibilityNodeInfo, label: String): List<AccessibilityNodeInfo> {
        val matches = mutableListOf<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        for (i in 0 until root.childCount) root.getChild(i)?.let(queue::addLast)
        var visited = 0
        while (queue.isNotEmpty() && visited++ < 256) {
            val node = queue.removeFirst()
            var kept = false
            try {
                if (node.text?.toString() == label) {
                    matches += node
                    kept = true
                }
                for (i in 0 until node.childCount) node.getChild(i)?.let(queue::addLast)
            } finally {
                if (!kept) node.recycle()
            }
        }
        queue.forEach { it.recycle() }
        return matches
    }

    private fun click(
        packages: Set<String>, deadline: Long,
        query: (AccessibilityNodeInfo, String) -> List<AccessibilityNodeInfo>,
        selected: (AccessibilityNodeInfo) -> Boolean, requireChecked: Boolean? = null,
        allowScroll: Boolean = false,
    ) {
        var nextScrollAt = SystemClock.elapsedRealtime() + 2000
        var scrolls = 0
        awaitRoot(packages, deadline) { root, packageName ->
            val acquired = query(root, packageName)
            try {
                check(acquired.size <= 256) { "Unbounded native OS control query" }
                val matches = acquired.filter { node -> node.refresh() && node.isVisibleToUser && selected(node) }
                assertTrue(matches.size <= 1, "An ambiguous native control must not be clicked")
                if (matches.isEmpty()) {
                    if (allowScroll && scrolls < 6 && SystemClock.elapsedRealtime() >= nextScrollAt) {
                        scrollFirstScrollable(root)
                        scrolls++
                        nextScrollAt = SystemClock.elapsedRealtime() + 1500
                    }
                    return@awaitRoot false
                }
                assertEquals(1, matches.size)
                var node = matches.single()
                assertEquals(packageName, node.packageName?.toString())
                assertTrue(node.refresh() && node.isVisibleToUser && selected(node))
                if (requireChecked != null) assertEquals(requireChecked, node.isChecked)
                val ancestors = mutableListOf<AccessibilityNodeInfo>()
                try {
                    while (!node.isClickable && ancestors.size < 6) {
                        node = assertNotNull(node.parent).also { ancestors += it }
                        assertEquals(packageName, node.packageName?.toString())
                    }
                    assertTrue(node.refresh() && node.isVisibleToUser && node.isEnabled && node.isClickable)
                    check(SystemClock.elapsedRealtime() < deadline) { "Late native control cannot meet its original deadline" }
                    assertTrue(node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                    true
                } finally { ancestors.forEach { it.recycle() } }
            } finally { acquired.forEach { it.recycle() } }
        }
    }

    private fun scrollFirstScrollable(root: AccessibilityNodeInfo): Boolean {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        for (i in 0 until root.childCount) root.getChild(i)?.let(queue::addLast)
        var visited = 0
        while (queue.isNotEmpty() && visited++ < 128) {
            val current = queue.removeFirst()
            try {
                if (current.refresh() && current.isVisibleToUser && current.isScrollable) {
                    return current.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                }
                for (i in 0 until current.childCount) current.getChild(i)?.let(queue::addLast)
            } finally { current.recycle() }
        }
        queue.forEach { it.recycle() }
        return false
    }

    private fun describeActiveRoot(root: AccessibilityNodeInfo?): String {
        if (root == null) return "root=null"
        val items = mutableListOf<String>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        for (i in 0 until root.childCount) root.getChild(i)?.let(queue::addLast)
        var visited = 0
        while (queue.isNotEmpty() && visited++ < 96 && items.size < 20) {
            val node = queue.removeFirst()
            try {
                if (node.isVisibleToUser) {
                    val label = node.text?.toString()?.take(40)
                    val id = node.viewIdResourceName?.substringAfterLast('/')
                    if (!label.isNullOrBlank() || !id.isNullOrBlank()) {
                        items += "${id ?: "-"}:${label ?: ""}"
                    }
                }
                for (i in 0 until node.childCount) node.getChild(i)?.let(queue::addLast)
            } finally { node.recycle() }
        }
        queue.forEach { it.recycle() }
        return "pkg=${root.packageName} visible=${root.isVisibleToUser} nodes=${items.joinToString(",")}"
    }

    private fun awaitRoot(packages: Set<String>, deadline: Long, action: (AccessibilityNodeInfo, String) -> Boolean) {
        var lastObserved = "none"
        while (SystemClock.elapsedRealtime() < deadline) {
            val root = automation.rootInActiveWindow
            try {
                if (root != null && root.refresh() && root.isVisibleToUser) {
                    val packageName = root.packageName?.toString()
                    lastObserved = "pkg=$packageName"
                    if (packageName in packages) {
                        if (packageName != OwnedPermissionLifecycle.PACKAGE) assertSystem(assertNotNull(packageName))
                        check(SystemClock.elapsedRealtime() < deadline)
                        if (action(root, assertNotNull(packageName))) {
                            check(SystemClock.elapsedRealtime() < deadline) { "Late native window/action is unverified" }
                            return
                        }
                    }
                }
            } finally { root?.recycle() }
            sleepBefore(deadline, 40)
        }
        val finalRoot = automation.rootInActiveWindow
        val snapshot = try { describeActiveRoot(finalRoot) } finally { finalRoot?.recycle() }
        fail("The exact fresh required OS control was not observed before the absolute deadline (expected=$packages last=$lastObserved final=$snapshot)")
    }

    private fun assertSystem(packageName: String) {
        val app = instrumentation.targetContext.packageManager.getApplicationInfo(packageName, 0)
        assertTrue(app.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0)
    }

    private fun sleepBefore(deadline: Long, millis: Long) {
        val remaining = deadline - SystemClock.elapsedRealtime()
        check(remaining > 0) { "Original native UI deadline expired" }
        Thread.sleep(minOf(millis, remaining))
    }

    override fun close() { automation.serviceInfo = automation.serviceInfo.apply { flags = originalFlags } }
}
