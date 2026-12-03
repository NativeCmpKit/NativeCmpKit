package io.github.apdelrahman1911.nativecmpkit.camerapicker

import kotlin.test.Test

class WebCameraLauncherTest {
    @Test
    fun unsupportedCapabilityMatchesPublicResultAndLegacyLaunchers() {
        assertUnsupportedCameraLaunchers("Browser camera capture is not implemented")
    }
}
