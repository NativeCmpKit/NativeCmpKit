package io.github.apdelrahman1911.nativecmpkit.sample.screens.physical

import androidx.compose.runtime.Composable

internal actual fun physicalEnvironment() = PhysicalEnvironment(
    "Desktop ${System.getProperty("os.name")} ${System.getProperty("os.version")} ${System.getProperty("os.arch")}; not mobile hardware", false,
)
@Composable internal actual fun ObservePhysicalLifecycle(onEvent: (String) -> Unit) = Unit
