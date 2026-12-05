// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.picker.platform

import kotlin.test.Test
import kotlin.test.assertFailsWith

/** Actual JNI config admission; no chooser opens and malformed filters cannot be stored. */
class NativeMimeFilterBoundaryTest {
    @Test fun rawJniRejectsFilterSeparatorsInsteadOfBroadeningTheNativeChooser() {
        for (extension in listOf("", "png;*", "[ab]", "*.png", "image/png", "x\u0000y")) {
            assertFailsWith<IllegalArgumentException>(extension) {
                val handle = NativeFilePickerBridge.createFileDialog(null, null, arrayOf(extension), false, 0)
                // If the contract regresses, do not leak the wrongly admitted config.
                NativeFilePickerBridge.destroyDialog(handle)
            }
        }
    }

    @Test fun nullRawJniFilterEntryCannotSilentlyBecomeAnUnfilteredDialog() {
        @Suppress("UNCHECKED_CAST")
        val malformed = arrayOf<String?>(null) as Array<String>
        assertFailsWith<IllegalArgumentException> {
            val handle = NativeFilePickerBridge.createFileDialog(null, null, malformed, false, 0)
            NativeFilePickerBridge.destroyDialog(handle)
        }
    }

}
