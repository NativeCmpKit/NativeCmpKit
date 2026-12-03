package io.github.apdelrahman1911.nativecmpkit.permissions

import kotlin.test.Test
import kotlin.test.assertEquals

internal expect fun installWebContactsFixture(mode: Boolean): () -> Unit

class WebContactCapabilityTest {
    @Test fun detectsBothPresenceAndAbsenceWithoutOpeningThePicker() {
        for (available in listOf(false, true)) {
            val restore = installWebContactsFixture(available)
            try {
                assertEquals(available, browserContactPickerAvailable())
            } finally {
                restore()
            }
        }
    }
}
