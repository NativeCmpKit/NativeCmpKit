// SPDX-License-Identifier: Apache-2.0
// Original Calf authors (MohamedRejeb/Calf); preserved LICENSE/NOTICE govern this extraction.
// Source extracted from the attributed Nativra sample; descriptor/callback bytes preserved.
// Modified for Nativra (2026-11-01): isolated test-only source seam; no sample app substitute.
package io.github.nativra.sample.alertinput

import io.github.nativra.ui.dialog.uikit.AlertDialogIosTextField
import io.github.nativra.ui.uikit.IosKeyboardType

/** The unchanged two native alert input descriptors used by the real sample screen. */
internal fun sampleAlertDialogInputFields(): List<AlertDialogIosTextField> = listOf(
                AlertDialogIosTextField(
                    placeholder = "Enter your name",
                    initialValue = "John Doe",
                    keyboardType = IosKeyboardType.EmailAddress,
                    isSecure = false,
                    onValueChange = {
                        // Demonstration only: do not log or persist personal input.
                    }
                ),
                AlertDialogIosTextField(
                    placeholder = "Enter your password",
                    keyboardType = IosKeyboardType.NumberPad,
                    initialValue = "",
                    isSecure = true,
                    onValueChange = {
                        // Secure input must never be written to logs or retained by this demo.
                    }
                ),
            )
