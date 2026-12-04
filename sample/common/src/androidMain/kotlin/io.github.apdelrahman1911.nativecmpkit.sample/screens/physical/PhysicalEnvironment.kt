package io.github.apdelrahman1911.nativecmpkit.sample.screens.physical

import android.app.Activity
import android.app.Application
import android.content.ContextWrapper
import android.os.Build
import android.os.Bundle
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

internal actual fun physicalEnvironment(): PhysicalEnvironment {
    val emulator = Build.FINGERPRINT.startsWith("generic") || Build.FINGERPRINT.contains("emulator") ||
        Build.MODEL.contains("sdk", ignoreCase = true) || Build.HARDWARE in listOf("goldfish", "ranchu")
    return PhysicalEnvironment("Android ${Build.VERSION.RELEASE} API ${Build.VERSION.SDK_INT}; ${Build.MANUFACTURER} ${Build.MODEL}; emulatorDetected=$emulator", !emulator)
}

@Composable
internal actual fun ObservePhysicalLifecycle(onEvent: (String) -> Unit) {
    val callback by rememberUpdatedState(onEvent)
    val context = LocalContext.current
    DisposableEffect(context) {
        val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()
        val application = context.applicationContext as Application
        val observer = object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(a: Activity) { if (a === activity) callback("Activity resumed; observe permission refresh") }
            override fun onActivityPaused(a: Activity) { if (a === activity) callback("Activity paused") }
            override fun onActivityStopped(a: Activity) { if (a === activity) callback("Activity stopped/background") }
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityStarted(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        }
        application.registerActivityLifecycleCallbacks(observer)
        onDispose { application.unregisterActivityLifecycleCallbacks(observer) }
    }
}
