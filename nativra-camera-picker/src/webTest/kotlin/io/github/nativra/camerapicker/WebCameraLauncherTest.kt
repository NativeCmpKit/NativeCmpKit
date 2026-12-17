package io.github.nativra.camerapicker

import kotlin.test.Test

class WebCameraLauncherTest {
    @Test
    fun unsupportedCapabilityMatchesPublicResultAndLegacyLaunchers() {
        assertUnsupportedCameraLaunchers("Browser camera capture is not implemented")
    }
}
