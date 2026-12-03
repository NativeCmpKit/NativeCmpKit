// SPDX-License-Identifier: Apache-2.0
package io.github.apdelrahman1911.nativecmpkit.ui.dropdown

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.dp
import io.github.apdelrahman1911.nativecmpkit.ui.ExperimentalNativeCmpKitUiApi
import kotlin.test.assertEquals
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlinx.coroutines.test.TestResult
import kotlin.test.Test

/** Real Material scene raster/input APIs, not an OS accessibility or native window certificate. */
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
    @OptIn(ExperimentalNativeCmpKitUiApi::class)
    @Test fun outsideAndSelectionCallbacksStayOrderedAcrossReopen(): TestResult = runComposeUiTest {
        var expanded by mutableStateOf(true)
        var generation by mutableStateOf(1)
        val events = mutableListOf<String>()
        setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize().testTag("dropdown-underlay")) {
                    Box(Modifier.size(160.dp, 64.dp)) {
                        val current = generation
                        key(current) {
                            AdaptiveDropDown(expanded = expanded, iosItems = emptyList(),
                                onDismissRequest = {
                                    events += "outside:$current"
                                    // Reopen immediately with the next menu model.
                                    generation++
                                }) {
                                DropdownMenuItem(
                                    text = { Text("Action $current") },
                                    onClick = {
                                        events += "selected:$current"
                                        expanded = false
                                    },
                                    modifier = Modifier.testTag("action-$current"),
                                )
                            }
                        }
                    }
                }
            }
        }

        onNodeWithTag("action-1").assertIsDisplayed()
        dropdownOutside()
        onNodeWithTag("action-2").assertIsDisplayed().performTouchInput { click() }
        onNodeWithTag("action-2").assertDoesNotExist()
        runOnIdle {
            assertEquals(listOf("outside:1", "selected:2"), events)
            generation++
            expanded = true
        }
        onNodeWithTag("action-3").assertIsDisplayed()
        assertEquals(listOf("outside:1", "selected:2"), runOnIdle { events.toList() })
    }

    @Test fun focusAndDismissalPropertiesControlActualBackAndPointerEvents(): TestResult = runComposeUiTest {
        dropdownFocusBackAndOutsidePoliciesControlRealEvents()
    }
}
