// Modified for nativeCmpkit (2026-10-24): permission safety, capability and request-lifecycle fixes.
@file:OptIn(io.github.apdelrahman1911.nativecmpkit.permissions.ExperimentalPermissionsApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions.helper

import io.github.apdelrahman1911.nativecmpkit.permissions.*

internal open class LocalNotificationPermissionHelper(
    private val remote: Boolean = false,
    private val notificationCenter: RemoteNotificationCenter = SystemRemoteNotificationCenter,
    private val register: () -> Unit = {},
    private val onMainThread: (() -> Unit) -> Unit = ::runOnPermissionMainThread,
) : PermissionSnapshotHelper, PermissionLifecycleHelper {
    private var disposed = false
    private var outcome: PermissionRequestOutcome? = null

    override fun launchPermissionRequest(onPermissionResult: (Boolean) -> Unit) {
        onMainThread launch@ {
            if (disposed) return@launch
            outcome = null
            getPermissionSnapshot { snapshot ->
                if (snapshot.status.isGranted) finish(true, onPermissionResult)
                else if (snapshot.details.requestability == PermissionRequestability.Requestable) {
                    var answered = false
                    notificationCenter.requestAuthorization { granted, failed ->
                        onMainThread complete@ {
                            if (disposed || answered) return@complete
                            answered = true
                            outcome = when {
                                failed -> PermissionRequestOutcome.Failed
                                granted -> PermissionRequestOutcome.Granted
                                else -> PermissionRequestOutcome.Denied
                            }
                            finish(granted && !failed, onPermissionResult)
                        }
                    }
                } else finish(false, onPermissionResult)
            }
        }
    }

    private fun finish(granted: Boolean, callback: (Boolean) -> Unit) {
        finishNotificationRequest(granted, remote, register) {
            if (!disposed) callback(it)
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
