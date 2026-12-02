// Modified for nativeCmpkit (2026-10-24): permission safety, capability and request-lifecycle fixes.
@file:OptIn(io.github.apdelrahman1911.nativecmpkit.permissions.ExperimentalPermissionsApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions.helper

import io.github.apdelrahman1911.nativecmpkit.permissions.*

internal open class LocalNotificationPermissionHelper(
    private val remote: Boolean = false,
    private val notificationCenter: RemoteNotificationCenter = SystemRemoteNotificationCenter,
    private val register: () -> Unit = {},
    private val onMainThread: (() -> Unit) -> Unit = ::runOnPermissionMainThread,
    private val authorization: NotificationAuthorizationOwner = SystemNotificationAuthorizationOwner,
) : PermissionSnapshotHelper, PermissionLifecycleHelper {
    private var disposed = false
    private var outcome: PermissionRequestOutcome? = null

    override fun launchPermissionRequest(onPermissionResult: (Boolean) -> Unit) {
        authorization.launch(isActive = { !disposed }) { granted, requestOutcome ->
            if (!disposed) {
                outcome = requestOutcome
                finishNotificationRequest(granted, remote, register) {
                    if (!disposed) onPermissionResult(it)
                }
            }
        }
    }

    override fun getPermissionSnapshot(onResult: (PermissionSnapshot) -> Unit) {
        onMainThread query@ {
            if (disposed) return@query
            var answered = false
            notificationCenter.authorizationStatus { authorization ->
                onMainThread reply@ {
                    if (disposed || answered) return@reply
                    answered = true
                    val snapshot = notificationSnapshot(authorization)
                    onResult(snapshot.copy(details = snapshot.details.copy(lastRequest = outcome)))
                }
            }
        }
    }

    override fun dispose() = onMainThread { disposed = true }
}
