@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package io.github.nativra.sample.screens

import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.nativra.sample.App
import kotlin.test.Test

class ShowcaseDesktopTest {
    @Test
    fun homeSearchOpensKnownLimitations() = runComposeUiTest {
        setContent { App() }

        onNodeWithTag("home.search").performTextInput("Known Limitations")
        onNodeWithTag("home.entry.Limitations").performClick()
        onNodeWithTag("limitations.list").assertIsDisplayed()
        onNodeWithText("Buttons have no size or selected state").assertIsDisplayed()
    }

    @Test
    fun progressDialogExposesIndeterminateProgressAndDismissal() = runComposeUiTest {
        setContent { AlertDialogScreen(navigateBack = {}) }

        onNodeWithText("Show Progress Dialog").performClick()
        onNode(SemanticsMatcher.expectValue(
            SemanticsProperties.ProgressBarRangeInfo,
            ProgressBarRangeInfo.Indeterminate,
        )).assertIsDisplayed()
        onNodeWithText("Close").performClick()
        onNodeWithText("Progress dialog dismissed").assertIsDisplayed()
    }
}
