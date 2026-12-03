// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.ui.web

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WebViewMediaCaptureSettingsTest {
    @Test
    fun promptIsTheDefaultAndEachWebViewOwnsItsPolicy() {
        val first = WebSettings {}.iosSettings
        val second = WebSettings {}.iosSettings

        assertEquals(IosMediaCapturePermissionPolicy.Prompt, first.mediaCapturePermissionPolicy)
        first.allowsInlineMediaPlayback = false
        first.mediaCapturePermissionPolicy = IosMediaCapturePermissionPolicy.Grant
        assertEquals(IosMediaCapturePermissionPolicy.Grant, first.mediaCapturePermissionPolicy)
        first.mediaCapturePermissionPolicy = IosMediaCapturePermissionPolicy.Deny
        assertEquals(IosMediaCapturePermissionPolicy.Deny, first.mediaCapturePermissionPolicy)
        assertFalse(first.allowsInlineMediaPlayback)
        assertEquals(IosMediaCapturePermissionPolicy.Prompt, second.mediaCapturePermissionPolicy)
        assertTrue(second.allowsInlineMediaPlayback)
    }
}
