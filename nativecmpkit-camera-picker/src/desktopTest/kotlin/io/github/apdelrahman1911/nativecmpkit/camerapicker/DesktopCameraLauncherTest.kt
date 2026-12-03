package io.github.apdelrahman1911.nativecmpkit.camerapicker

import kotlin.test.Test

class DesktopCameraLauncherTest {
    @Test
    fun unsupportedCapabilityMatchesPublicResultAndLegacyLaunchers() {
        assertUnsupportedCameraLaunchers("Desktop camera capture is not implemented")
    }
}
