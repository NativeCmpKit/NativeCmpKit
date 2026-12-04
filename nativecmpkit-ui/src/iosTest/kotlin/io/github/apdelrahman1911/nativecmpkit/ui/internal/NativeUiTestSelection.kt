// SPDX-License-Identifier: Apache-2.0
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.experimental.ExperimentalNativeApi::class)

package io.github.apdelrahman1911.nativecmpkit.ui.internal

import io.github.apdelrahman1911.nativecmpkit.ui.dropdown.supportsProgrammaticNativeMenu
import kotlinx.cinterop.useContents
import kotlin.native.internal.test.testLauncherEntryPoint
import kotlin.system.exitProcess
import platform.Foundation.NSProcessInfo
import platform.UIKit.UIDevice
import platform.UIKit.UIUserInterfaceIdiomPhone

internal fun runtimeIosMajorVersion(): Long =
    NSProcessInfo.processInfo.operatingSystemVersion.useContents { majorVersion }

private const val actionSheet = "NativeAlertLifecycleTest.defaultActionSheetKeepsIPhoneCancelAndAnchorsIPad"
private const val toolbarGeometry = "AdaptiveToolbarFallbackNativeTest.nativeToolbarAndTabBarFollowKeyboardAndWindowGeometry"
private const val imageProfile = "UIImageMemoryDiagnosticsTest.actualLibraryConversionsRemainBoundedDuringOwnedAllocationProfile"

// These suites/cases require a genuine, foreground UIApplication. Keep local
// UIKit-object and Skiko tests in the regular simctl-spawn test executable.
private val ownedApplicationCases = listOf(
    "AdaptiveControlCustomizationMatrixTest",
    "AdaptiveSliderNativeMatrixTest",
    "AdaptiveToolbarFallbackNativeTest",
    "DampedDragLifecycleRegressionTest",
    // UIControl target/action dispatch on iOS 18 goes through UIApplication.
    // A simctl-spawn process has no application, even with valid retained targets.
    "ExpandableFABManagerTest",
    "ExpandableFABViewportTest",
    "InteractiveHighlightResourceLifecycleTest",
    "LiquidButtonConstructionTraceTest",
    "LiquidGlassControlTest.nativeAccessibilityActionsAndTargetsAtAccessibilityTextSize",
    // These policy cases (including light/dark and changing backdrop) run on BOTH
    // pre-26 and 26+; they exercise the library controls, not only the OS glass branch.
    "LiquidGlassAccessibilityPolicyTest.scrollingBackdropCannotChangeReducedTransparencySurfaces",
    "LiquidGlassAccessibilityPolicyTest.hundredNormalButtonsKeepOptionalShaderAllocationAtZero",
    "LiquidGlassAccessibilityPolicyTest.realHighlightUsesShaderOnlyInNormalModeAndSnapsWithoutMotion",
    "LiquidGlassAccessibilityPolicyTest.reducedMotionButtonKeepsGeometryStillAndRespondsToPress",
    "LiquidGlassAccessibilityPolicyTest.reducedTransparencyUsesOpaqueThemedSurfacesAndNeverSamplesTheBackdrop",
    "NativeAlertImportantRegressionTest",
    "NativeAlertLifecycleTest",
    "NativeBarOwnershipTest.nestedScaffoldSwitchesBetweenDifferentBarsAndNoBars",
    "NativeBarOwnershipTest.interactiveTransitionsCancelAndCompleteWithoutLeavingAccessibleBars",
    "NativeBarPostSettleTest",
    "NativeBarScrollAndKeyboardTest",
    "NativeDateBoundsAcceptanceTest",
    "NativeDateStateReplacementAcceptanceTest",
    "NativeDateYearPolicyImportantTest",
    "NativeDropDownLifecycleTest",
    "NativeDropDownOutsideInputTest",
    "NativeModalLifecycleReplacementTest",
    "NativeModalOwnershipBatchTest",
    "NativeModalXcuiBatchTest",
    "NativePopoverAnchorTest",
    "NativeSecureAlertInputTest",
    "NativeSheetCancellationRepeatTest",
    "NativeSheetLifecycleTest.cancellingAShowWaiterDoesNotReuseItsCompletionForHide",
    "NativeSheetLifecycleTest.disposalDuringShowDetachesOwnerWithoutUserDismissal",
    "NativeSheetStateAcceptanceTest",
    "NativeTimePickerFormatTest",
    "NativeTimePickerTest",
    "NativeTimeStateLifecycleAcceptanceTest",
    "NativeUiApplicationHostTest",
    "NativeVectorThemeAcceptanceTest",
    "NativeWorkerBridgeOwnershipTest",
    "RememberNativeAlertPropertiesTest",
    "TabBarAppearanceTest",
    imageProfile,
)

internal fun selectOwnedApplicationTests(args: Array<String>): Array<String> {
    val major = runtimeIosMajorVersion()
    check(major > 0) { "An actual positive iOS major version is required" }
    val device = UIDevice.currentDevice
    val environment = NSProcessInfo.processInfo.environment
    val hasNativeInput = environment["NATIVECMPKIT_NATIVE_INPUT_TOKEN"] != null
    val hasScene = requireOwnedApplicationWindow().windowScene != null
    val excluded = buildList {
        val inactiveBranch = if (major >= 26) "pre26" else "ios26"
        add("AdaptiveControlCustomizationMatrixTest.${inactiveBranch}*")
        add("AdaptiveSliderNativeMatrixTest.${inactiveBranch}*")
        add("AdaptiveToolbarFallbackNativeTest.${inactiveBranch}*")
        if (major < 26) add("ExpandableFABViewportTest")
        if (major < 26 || !hasScene) add(toolbarGeometry)
        val supportsNativeMenu = supportsProgrammaticNativeMenu(device.systemVersion)
        if (!supportsNativeMenu) add("NativeDropDownLifecycleTest")
        if (!supportsNativeMenu || !hasNativeInput) {
            add("NativeDropDownOutsideInputTest")
        } else if (!hasScene) {
            add("NativeDropDownOutsideInputTest.selectingAfterOutsideDismissalAndRapidReopenDeliversCallbacksInOrder")
        }
        if (!hasNativeInput) {
            add("NativeAlertImportantRegressionTest")
            add("NativeModalXcuiBatchTest")
            if (device.userInterfaceIdiom == UIUserInterfaceIdiomPhone) add(actionSheet)
        }
        if (major < 26 && device.userInterfaceIdiom == UIUserInterfaceIdiomPhone) {
            add("NativeAlertLifecycleTest.actionSheetHasAPresentingViewPopoverAnchor")
            add("NativePopoverAnchorTest")
        }
        if (environment["NATIVECMPKIT_IMAGE_PROFILE_ACK"] == null) add(imageProfile)
    }
    println("NATIVECMPKIT_UI_TEST_SELECTION host=application iosMajor=$major nativeInput=$hasNativeInput " +
        "scene=$hasScene excluded=${excluded.joinToString(",")}")
    return withExcludedCases(args, excluded)
}

fun nativeSimulatorMain(args: Array<String>) {
    println("NATIVECMPKIT_UI_TEST_SELECTION host=simctl-spawn ownedApplicationCasesExcluded=true")
    exitProcess(testLauncherEntryPoint(withExcludedCases(args, ownedApplicationCases)))
}

private fun withExcludedCases(args: Array<String>, cases: List<String>): Array<String> {
    val selection = cases.joinToString(",") { "*.$it" }
    // The native runner intersects this filter with the caller's --tests
    // filters, so an inapplicable case never enters the runner as a pass.
    return arrayOf("--ktest_negative_gradle_filter=$selection", *args)
}
