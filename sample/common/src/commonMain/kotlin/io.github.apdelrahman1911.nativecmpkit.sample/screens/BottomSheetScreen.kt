package io.github.apdelrahman1911.nativecmpkit.sample.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import io.github.apdelrahman1911.nativecmpkit.ui.button.AdaptiveButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.apdelrahman1911.nativecmpkit.sample.components.SampleScreenScaffold
import io.github.apdelrahman1911.nativecmpkit.ui.dialog.AdaptiveAlertDialog
import io.github.apdelrahman1911.nativecmpkit.ui.sheet.AdaptiveBottomSheet
import io.github.apdelrahman1911.nativecmpkit.ui.sheet.rememberAdaptiveSheetState
import io.github.apdelrahman1911.nativecmpkit.ui.toggle.AdaptiveSwitch
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomSheetScreen(
    navigateBack: () -> Unit
) {
    var allowHide by remember { mutableStateOf(true) }
    var largeOnly by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val sheetState = rememberAdaptiveSheetState(
        skipPartiallyExpanded = largeOnly,
        confirmValueChange = {
            it != SheetValue.Hidden || allowHide
        }
    )
    var openBottomSheet by rememberSaveable { mutableStateOf(false) }
    var dismissals by rememberSaveable { mutableIntStateOf(0) }

    fun recordDismissal() {
        if (openBottomSheet) {
            openBottomSheet = false
            dismissals++
        }
    }

    SampleScreenScaffold(
        title = "Adaptive Bottom Sheet",
        navigateBack = navigateBack,
    ) { padding ->
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            Text(
                text = "Modal bottom sheets with native iOS presentation style.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(24.dp))

            AdaptiveButton(
                onClick = { openBottomSheet = true },
            ) {
                Text("Show Bottom Sheet")
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                AdaptiveSwitch(
                    checked = largeOnly,
                    onCheckedChange = {
                        largeOnly = it
                        openBottomSheet = false
                    }
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text("Large detent only")
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text("Sheet dismissals: $dismissals")
        }

        if (openBottomSheet) {
            AdaptiveBottomSheet(
                onDismissRequest = ::recordDismissal,
                adaptiveSheetState = sheetState,
            ) {
                var showDialog by remember { mutableStateOf(false) }

                LazyColumn(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 16.dp),
                ) {
                    item {
                        Text(
                            text = "Bottom Sheet",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        AdaptiveButton(
                            onClick = { allowHide = !allowHide },
                        ) {
                            Text("Allow swipe to hide: ${if (allowHide) "on" else "off"}")
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        AdaptiveButton(
                            onClick = {
                                scope.launch {
                                    sheetState.hide()
                                    if (!sheetState.isVisible) recordDismissal()
                                }
                            }
                        ) {
                            Text("Close")
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    item {
                        AdaptiveButton(
                            onClick = {
                                showDialog = true
                            },
                        ) {
                            Text("Show Alert Dialog")
                        }

                        if (showDialog) {
                            AdaptiveAlertDialog(
                                onConfirm = {
                                    showDialog = false
                                },
                                onDismiss = {
                                    showDialog = false
                                },
                                confirmText = "Ok",
                                dismissText = "Cancel",
                                title = "Alert Dialog",
                                text = "This is a native alert dialog from NativeCmpKit",
                            )
                        }
                    }

                    items(100) {
                        Text(
                            text = "Item $it",
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        )
                        HorizontalDivider(
                            modifier = Modifier
                                .fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}