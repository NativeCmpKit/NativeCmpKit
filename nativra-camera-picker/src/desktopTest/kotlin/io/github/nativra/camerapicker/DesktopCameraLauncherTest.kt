package io.github.nativra.camerapicker

import kotlin.test.Test

class DesktopCameraLauncherTest {
    @Test
    fun unsupportedCapabilityMatchesPublicResultAndLegacyLaunchers() {
        assertUnsupportedCameraLaunchers("Desktop camera capture is not implemented")
    }
}
