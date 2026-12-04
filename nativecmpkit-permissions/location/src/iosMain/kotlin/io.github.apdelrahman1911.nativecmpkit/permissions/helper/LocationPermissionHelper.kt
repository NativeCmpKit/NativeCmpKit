// Modified for nativeCmpkit (2026-10-24): permission safety, capability and request-lifecycle fixes.
@file:OptIn(io.github.apdelrahman1911.nativecmpkit.permissions.ExperimentalPermissionsApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions.helper

import io.github.apdelrahman1911.nativecmpkit.permissions.*

import platform.CoreLocation.*
import platform.Foundation.NSTimer
import platform.UIKit.UIDevice
import platform.darwin.NSObject

internal class LocationPermissionHelper(
    private val createManager: () -> LocationPermissionManager = { NativeLocationPermissionManager() },
    private val dispatch: (() -> Unit) -> Unit = ::runOnPermissionMainThread,
    private val requirePrecise: Boolean = false,
    private val scheduleTimeout: (() -> Unit) -> (() -> Unit) = { action ->
        val timer = NSTimer.scheduledTimerWithTimeInterval(60.0, repeats = false) { action() }
        val cancel: () -> Unit = { timer.invalidate() }
        cancel
    },
) : PermissionSnapshotHelper, PermissionLifecycleHelper {
    private var manager: LocationPermissionManager? = null
    private var pendingRequest: LocationPermissionRequest? = null
    private var disposed = false
    private var outcome: PermissionRequestOutcome? = null
    private val managerDelegate = LocationManagerDelegate(
        currentAuthorizationStatus = {
            if (pendingRequest == null) null else manager?.authorizationStatus()
        },
        onAuthorizationChanged = ::authorizationChanged,
    )

    override fun launchPermissionRequest(onPermissionResult: (Boolean) -> Unit) {
        dispatch {
            if (disposed) return@dispatch
            pendingRequest?.let {
                it.callbacks.add(onPermissionResult)
                return@dispatch
            }
            outcome = null
            val request = LocationPermissionRequest(mutableListOf(onPermissionResult))
            pendingRequest = request
            try {
                val currentManager = getManager()
                if (disposed || pendingRequest !== request) return@dispatch
                val status = currentManager.authorizationStatus()
                request.initial = foregroundLocationAuthorization(status)
                val snapshot = snapshot(currentManager, status)
                if (!snapshot.status.isGranted && snapshot.details.requestability in setOf(
                        PermissionRequestability.Requestable, PermissionRequestability.Unknown,
                    )
                ) {
                    val cancelTimeout = scheduleTimeout {
                        complete(request, false, PermissionRequestOutcome.TimedOut)
                    }
                    if (pendingRequest === request) {
                        request.cancelTimeout = cancelTimeout
                        currentManager.requestAuthorization()
                    } else {
                        cancelTimeout()
                    }
                } else {
                    complete(request, snapshot.status.isGranted, null)
                }
            } catch (failure: Throwable) {
                if (pendingRequest === request) {
                    pendingRequest = null
                    request.cancelTimeout?.invoke()
                    request.callbacks.clear()
                }
                throw failure
            }
        }
    }

    override fun getPermissionSnapshot(onResult: (PermissionSnapshot) -> Unit) {
        dispatch {
            if (disposed) return@dispatch
            val current = getManager()
            val snapshot = snapshot(current, current.authorizationStatus())
            onResult(snapshot.copy(details = snapshot.details.copy(lastRequest = outcome)))
        }
    }

    private fun snapshot(manager: LocationPermissionManager, status: CLAuthorizationStatus) =
        foregroundLocationSnapshot(foregroundLocationAuthorization(status), manager.hasPreciseAccuracy(), requirePrecise)

    override fun dispose() {
        dispatch {
            if (disposed) return@dispatch
            disposed = true
            val request = pendingRequest
            pendingRequest = null
            request?.cancelTimeout?.invoke()
            request?.callbacks?.clear()
            val currentManager = manager
            manager = null
            currentManager?.delegate = null
        }
    }

    private fun getManager(): LocationPermissionManager {
        manager?.let { return it }
        val currentManager = createManager()
        manager = currentManager
        try {
            currentManager.delegate = managerDelegate
        } catch (failure: Throwable) {
            manager = null
            throw failure
        }
        return currentManager
    }

    private fun authorizationChanged(status: CLAuthorizationStatus) {
        val request = pendingRequest ?: return
        dispatch {
            if (disposed || pendingRequest !== request || request.initial == null) return@dispatch
            // A delayed delegate event can arrive after another request has started.
            // Confirm its payload still describes the manager before consuming this request.
            val currentManager = checkNotNull(manager)
            if (status != currentManager.authorizationStatus()) return@dispatch
            if (!foregroundLocationIsTerminal(foregroundLocationAuthorization(status))) return@dispatch
            val granted = snapshot(currentManager, status).status.isGranted
            complete(request, granted, if (granted) PermissionRequestOutcome.Granted else PermissionRequestOutcome.Denied)
        }
    }

    private fun complete(
        request: LocationPermissionRequest,
        granted: Boolean,
        result: PermissionRequestOutcome?,
    ) {
        if (disposed || pendingRequest !== request) return
        pendingRequest = null
        request.cancelTimeout?.invoke()
        outcome = result
        val callbacks = request.callbacks.toList()
        request.callbacks.clear()
        var firstFailure: Throwable? = null
        for (callback in callbacks) {
            if (disposed) break
            try {
                callback(granted)
            } catch (failure: Throwable) {
                val previousFailure = firstFailure
                if (previousFailure == null) firstFailure = failure
                else if (previousFailure !== failure) previousFailure.addSuppressed(failure)
            }
        }
        firstFailure?.let { throw it }
    }
}

internal fun foregroundLocationAuthorization(status: CLAuthorizationStatus) = when (status) {
    kCLAuthorizationStatusAuthorizedAlways -> ForegroundLocationAuthorization.Always
    kCLAuthorizationStatusAuthorizedWhenInUse -> ForegroundLocationAuthorization.WhenInUse
    kCLAuthorizationStatusNotDetermined -> ForegroundLocationAuthorization.NotDetermined
    kCLAuthorizationStatusDenied -> ForegroundLocationAuthorization.Denied
    kCLAuthorizationStatusRestricted -> ForegroundLocationAuthorization.Restricted
    else -> ForegroundLocationAuthorization.Unknown
}

internal fun supportsTemporaryLocationAccuracy(): Boolean =
    (UIDevice.currentDevice.systemVersion.substringBefore('.').toIntOrNull() ?: 0) >= 14

internal fun CLLocationManager.hasFullLocationAccuracy(): Boolean =
    accuracyAuthorization == CLAccuracyAuthorization.CLAccuracyAuthorizationFullAccuracy

internal interface LocationPermissionManager {
    var delegate: LocationManagerDelegate?
    fun authorizationStatus(): CLAuthorizationStatus
    fun requestAuthorization()
    fun hasPreciseAccuracy(): Boolean = true
}

private class NativeLocationPermissionManager : LocationPermissionManager {
    private val manager = CLLocationManager()

    override var delegate: LocationManagerDelegate?
        get() = manager.delegate as? LocationManagerDelegate
        set(value) { manager.delegate = value }

    override fun authorizationStatus(): CLAuthorizationStatus = CLLocationManager.authorizationStatus()

    override fun requestAuthorization() = manager.requestWhenInUseAuthorization()

    override fun hasPreciseAccuracy(): Boolean =
        !supportsTemporaryLocationAccuracy() || manager.hasFullLocationAccuracy()
}

private class LocationPermissionRequest(val callbacks: MutableList<(Boolean) -> Unit>) {
    var initial: ForegroundLocationAuthorization? = null
    var cancelTimeout: (() -> Unit)? = null
}

internal class LocationManagerDelegate(
    private val currentAuthorizationStatus: () -> CLAuthorizationStatus?,
    private val onAuthorizationChanged: (CLAuthorizationStatus) -> Unit,
) : NSObject(), CLLocationManagerDelegateProtocol {
    override fun locationManager(
        manager: CLLocationManager,
        didChangeAuthorizationStatus: CLAuthorizationStatus,
    ) = authorizationChanged(didChangeAuthorizationStatus)

    override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) =
        authorizationChanged()

    // Keep both authorization paths callable without a native manager in the test process.
    fun authorizationChanged(status: CLAuthorizationStatus) = onAuthorizationChanged(status)

    fun authorizationChanged() {
        currentAuthorizationStatus()?.let(onAuthorizationChanged)
    }
}
