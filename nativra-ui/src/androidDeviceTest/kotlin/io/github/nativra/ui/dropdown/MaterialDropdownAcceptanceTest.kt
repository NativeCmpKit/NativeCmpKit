// SPDX-License-Identifier: Apache-2.0
package io.github.nativra.ui.dropdown

import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.test.TestResult
import org.junit.Test
import org.junit.runner.RunWith

/** Real instrumented library popup windows; no sample or Robolectric. */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalTestApi::class)
class MaterialDropdownAcceptanceTest {
    @Test fun offsetAndRtlMutationsMoveTheActualPopup(): TestResult = runComposeUiTest {
        dropdownOffsetTracksLiveLtrAndRtlInputs()
    }
    @Test fun callerScrollStateReachesBothEndsOfTheActualLongMenu(): TestResult = runComposeUiTest {
        dropdownCallerScrollControlsActualLongContents()
    }
    @Test fun shapeColorBothElevationsAndBorderMatchActualMaterialPixels(): TestResult = runComposeUiTest {
        dropdownStylePixelsMatchTheIndependentMaterialCall()
    }
    @Test fun focusAndDismissalPropertiesControlActualBackAndPointerEvents(): TestResult =
        runAndroidComposeUiTest<ComponentActivity> {
            // When focusable=false, KEYCODE_BACK intentionally bypasses the popup.
            // Absorb it on the test host activity so Android does not finish the
            // activity mid-test before the remaining assertions run.
            val host = checkNotNull(activity)
            val callback = object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {}
            }
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                host.onBackPressedDispatcher.addCallback(host, callback)
            }
            try {
                dropdownFocusBackAndOutsidePoliciesControlRealEvents()
            } finally {
                InstrumentationRegistry.getInstrumentation().runOnMainSync {
                    callback.remove()
                }
            }
        }
}
