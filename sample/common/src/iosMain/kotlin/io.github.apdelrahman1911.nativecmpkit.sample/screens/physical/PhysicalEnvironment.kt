package io.github.apdelrahman1911.nativecmpkit.sample.screens.physical

import androidx.compose.runtime.*
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSProcessInfo
import platform.UIKit.*

internal actual fun physicalEnvironment(): PhysicalEnvironment {
    val device = UIDevice.currentDevice
    val simulator = NSProcessInfo.processInfo.environment["SIMULATOR_MODEL_IDENTIFIER"] != null
    return PhysicalEnvironment("iOS ${device.systemVersion}; ${device.model}; simulator=$simulator", !simulator)
}

@Composable
internal actual fun ObservePhysicalLifecycle(onEvent: (String) -> Unit) {
    val callback by rememberUpdatedState(onEvent)
    DisposableEffect(Unit) {
        val center = NSNotificationCenter.defaultCenter
        val observers = listOfNotNull(UIApplicationDidBecomeActiveNotification, UIApplicationWillResignActiveNotification,
            UIApplicationDidEnterBackgroundNotification, UIApplicationWillEnterForegroundNotification).map { name ->
            center.addObserverForName(name, null, NSOperationQueue.mainQueue) { callback(name) }
        }
        onDispose { observers.forEach { center.removeObserver(it) } }
    }
}
