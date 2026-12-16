package io.github.apdelrahman1911.nativecmpkit.sample.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.apdelrahman1911.nativecmpkit.sample.components.SampleScreenScaffold

private data class Limit(val title: String, val detail: String)

private val LIMITS = listOf(
    Limit(
        "Expandable FAB is internal",
        "AdaptiveExpandableFAB and UIKitExpandableFABItem are internal in this revision, so the showcase cannot present them as a public component.",
    ),
    Limit(
        "No determinate circular progress",
        "AdaptiveCircularProgressIndicator exposes only the indeterminate Material3/Cupertino spinner. A determinate value cannot be supplied through public API.",
    ),
    Limit(
        "Buttons have no size or selected state",
        "AdaptiveButton, AdaptiveIconButton and CupertinoButton expose color, shape and padding variants only. There is no S/M/L or selected API.",
    ),
    Limit(
        "iOS 26 replaces some switch and slider parameters",
        "AdaptiveSwitch ignores thumbContent and per-call colors on iOS 26. AdaptiveSlider silently drops steps on iOS 26. iOS below 26 keeps the Cupertino controls.",
    ),
    Limit(
        "Time format on iOS",
        "AdaptiveTimePickerState.is24Hour applies explicit 12-hour or 24-hour formatting on UIKit UIDatePicker via locale hour-cycle keywords while preserving the host locale's localized glyphs.",
    ),
    Limit(
        "iOS menus use UIKit",
        "AdaptiveDropDown anchors to its enclosing view on iOS. Material shape, color, elevation and border settings apply to the Material menu.",
    ),
    Limit(
        "Sheet inset and shape parameters are Material-only",
        "AdaptiveBottomSheet ignores contentWindowInsets, sheetMaxWidth, shape, scrimColor and properties on iOS.",
    ),
    Limit(
        "iPad action sheets use popovers",
        "This sample uses the default centered anchor. iOS hosts can supply a view or bar-button anchor with LocalAlertDialogIosPopoverAnchor.",
    ),
    Limit(
        "Navigation is route based",
        "AdaptiveNavHostController accepts per-entry values against the destination schema. This sample opens each component by its route name.",
    ),
    Limit(
        "Live location prerequisites",
        "Android foreground tracking needs a bound lifecycle and location permission. Tracking on iOS, desktop and web is unsupported.",
    ),
    Limit(
        "Maps, media and notification scheduling are excluded",
        "nativecmpkit-maps has only a build file. nativecmpkit-media and the nativecmpkit-notifications scheduler are not included in settings.gradle.kts. The notification permission remains supported.",
    ),
    Limit(
        "Desktop and web permission requests are stubs",
        "This sample uses system permission prompts and camera capture on Android and iOS. Desktop and web expose unsupported behavior.",
    ),
    Limit(
        "Permission demo scope",
        "The sample requests only the permissions it declares for its demonstrations. Call and SMS permissions are outside this sample.",
    ),
    Limit(
        "Web save and folder selection are limited",
        "The browser file saver reports a download request. Folder selection is unavailable in the sample browser picker.",
    ),
    Limit(
        "WebView settings differ by engine",
        "Desktop and web drop URL headers and HTML base/encoding. The sample starts with JavaScript enabled and exposes the setting for comparison.",
    ),
)

@Composable
fun LimitationsScreen(navigateBack: () -> Unit) {
    SampleScreenScaffold(
        title = "Known Limitations",
        navigateBack = navigateBack,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .testTag("limitations.list")
        ) {
            LIMITS.forEach { limit ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = limit.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = limit.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
