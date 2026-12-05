import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.FileCollection
import groovy.json.JsonOutput
import java.security.MessageDigest

// Native-only opt-in for exact public adaptive methods and attached pre26 native owners.
// This is distinct from adaptive_controls_compile.init.gradle.kts; that script
// remains compile-only for iOS. Original application/Worker/XML/custody/cleanup
// transport admits only the matching reviewed focus specification.
gradle.projectsEvaluated {
    val project = rootProject.findProject(":nativecmpkit-ui") ?: return@projectsEvaluated
    val focus = rootProject.providers.gradleProperty("nativecmpkitAdaptiveControlsFocus").orNull
    val prefix = "io.github.apdelrahman1911.nativecmpkit.ui."
    val pre26 = listOf(
        prefix + "slider.AdaptiveSliderNativeMatrixTest.pre26PublicStepsTapDragAndAccessibilityMatrix",
        prefix + "slider.AdaptiveSliderNativeMatrixTest.pre26PublicNegativeStepsAreRejected",
        prefix + "controls.AdaptiveControlCustomizationMatrixTest.pre26CustomColorsContentAndInteractionsSurviveDarkAndLargeText",
        prefix + "toolbar.AdaptiveToolbarFallbackNativeTest.pre26EmptyAndPopulatedItemsRenderMaterialSlotsAndCallerPlacement",
    )
    val pre26Owners = listOf(
        "io.github.apdelrahman1911.nativecmpkit.ui.fab.ExpandableFABManagerTest.expandedModelReplacementKeepsNewItemsVisibleAndAccessible",
        "io.github.apdelrahman1911.nativecmpkit.ui.fab.ExpandableFABManagerTest.expansionBeforeFirstModelIsAppliedToCreatedButtons",
        "io.github.apdelrahman1911.nativecmpkit.ui.fab.ExpandableFABManagerTest.collapsedReplacementRemainsHiddenAndCannotDeliverAnOptionAction",
        "io.github.apdelrahman1911.nativecmpkit.ui.fab.ExpandableFABManagerTest.emptyModelsCanBeReplacedInEitherExpansionState",
        "io.github.apdelrahman1911.nativecmpkit.ui.fab.ExpandableFABManagerTest.retiredButtonsCannotInvokeReplacementCallbacks",
        "io.github.apdelrahman1911.nativecmpkit.ui.fab.ExpandableFABManagerTest.detachIsIdempotentAndRevokesRetainedControls",
        "io.github.apdelrahman1911.nativecmpkit.ui.fab.ExpandableFABManagerTest.mainModelAndFallbackAccessibilityLabelsFollowCurrentExpansion",
        "io.github.apdelrahman1911.nativecmpkit.ui.fab.ExpandableFABManagerTest.transparentGapsAndCollapsedSpaceDoNotHitTheNativeHost",
        "io.github.apdelrahman1911.nativecmpkit.ui.fab.ExpandableFABManagerTest.actualHostBoundsDriveLayoutInBothDirections",
        "io.github.apdelrahman1911.nativecmpkit.ui.fab.ExpandableFABManagerTest.overflowingOptionsScrollInsideTheHostWhileTheMainButtonStaysPinned",
        "io.github.apdelrahman1911.nativecmpkit.ui.fab.ExpandableFABManagerTest.delayedReleaseOfOldHostDoesNotDetachTheNewHost",
        "io.github.apdelrahman1911.nativecmpkit.ui.fab.ExpandableFABManagerTest.selectionThatDisposesItsOwnerCannotEmitASubsequentCollapseRequest",
        "io.github.apdelrahman1911.nativecmpkit.ui.fab.ExpandableFABManagerTest.unchangedModelPreservesControlsAcrossExpansionAndLayoutUpdates",
        "io.github.apdelrahman1911.nativecmpkit.ui.fab.ExpandableFABViewportTest.longNativeMenuFitsBetweenSafeAreaAndTheAttachedTabBar",
        "io.github.apdelrahman1911.nativecmpkit.ui.timepicker.NativeTimePickerFormatTest.explicitHourCyclePreservesOtherLocaleKeywords",
        "io.github.apdelrahman1911.nativecmpkit.ui.timepicker.NativeTimePickerFormatTest.foundationPreferredTimePatternUsesTheRequestedCycleAcrossLocales",
        "io.github.apdelrahman1911.nativecmpkit.ui.timepicker.NativeTimePickerFormatTest.nativeValueChangedKeepsWallClockTimeAndDisposalDetachesTarget",
        "io.github.apdelrahman1911.nativecmpkit.ui.timepicker.NativeTimePickerFormatTest.actualSaverRoundTripReappliesTheRequestedNativeFormat",
        "io.github.apdelrahman1911.nativecmpkit.ui.timepicker.NativeTimePickerFormatTest.restoredStateRejectsInvalidHourAndMinuteRanges",
        "io.github.apdelrahman1911.nativecmpkit.ui.timepicker.NativeTimePickerTest.nativeValueChangedTargetRetainsHourAndMinuteCallbacks",
        "io.github.apdelrahman1911.nativecmpkit.ui.timepicker.NativeTimePickerTest.replacingStateReplacesTheNativeOwnerAndNeverWritesToOldState",
    )
    val branches = mapOf(
        "ui-native-adaptive-pre26" to pre26 + pre26Owners,
        "ui-native-adaptive-customization-pre26" to pre26.filter { it.startsWith(prefix + "controls.") },
        "ui-native-adaptive-remaining-pre26" to pre26.filterNot { it.startsWith(prefix + "controls.") },
        "ui-native-adaptive-negative-steps-pre26" to pre26.filter { it.endsWith(".pre26PublicNegativeStepsAreRejected") },
        "ui-native-adaptive-toolbar-pre26" to pre26.filter { it.startsWith(prefix + "toolbar.") },
        "ui-native-adaptive-ios26plus" to listOf(
            prefix + "slider.AdaptiveSliderNativeMatrixTest.ios26PublicStepsTapDragAndAccessibilityMatrix",
            prefix + "slider.AdaptiveSliderNativeMatrixTest.ios26PublicNegativeStepsAreRejected",
            prefix + "controls.AdaptiveControlCustomizationMatrixTest.ios26CustomColorsContentAndInteractionsSurviveDarkAndLargeText",
            prefix + "toolbar.AdaptiveToolbarFallbackNativeTest.ios26EmptyItemsRenderMaterialSlotsAndCallerPlacement",
        ),
    )
    check(focus in branches) { "Explicit adaptive OS-branch focus required; no default host or broad test selection" }
    val selectors = branches.getValue(focus!!)
    val applicationRequest = listOf(":nativecmpkit-ui:iosSimulatorArm64ApplicationTest") +
        selectors.flatMap { listOf("--tests", it) }
    check(gradle.startParameter.taskNames == applicationRequest) {
        "Adaptive native init accepts only its exact application methods; no standalone compiler/full/publish task"
    }
    check(System.getProperty("os.name") == "Mac OS X" && System.getProperty("os.arch") in setOf("aarch64", "arm64")) {
        "Adaptive native execution requires the actual Arm64 Apple host, never a skipped Linux compile substitute"
    }
    val simulator = rootProject.providers.gradleProperty("nativecmpkitSimulatorDevice").orNull
    check(simulator != null && Regex("[0-9A-Fa-f]{8}(-[0-9A-Fa-f]{4}){3}-[0-9A-Fa-f]{12}").matches(simulator)) {
        "Adaptive native execution requires the same explicit recorded simulator UDID as the original transport"
    }
    val paths = listOf(
        "nativecmpkit-ui/src/iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/controls/AdaptiveControlNativeHost.kt",
        "nativecmpkit-ui/src/iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/slider/AdaptiveSliderNativeMatrixTest.kt",
        "nativecmpkit-ui/src/iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/controls/AdaptiveControlCustomizationMatrixTest.kt",
        "nativecmpkit-ui/src/iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/toolbar/AdaptiveToolbarFallbackNativeTest.kt",
        "nativecmpkit-ui/src/iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/internal/NativeUiApplicationHost.kt",
        "nativecmpkit-ui/src/iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/internal/NativeObjectIdentity.kt",
        "nativecmpkit-ui/src/iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/internal/NativeUiTestSelection.kt",
    ) + if (focus == "ui-native-adaptive-pre26") listOf(
        "nativecmpkit-ui/src/iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/fab/ExpandableFABManagerTest.kt",
        "nativecmpkit-ui/src/iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/fab/ExpandableFABViewportTest.kt",
        "nativecmpkit-ui/src/iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/timepicker/NativeTimePickerFormatTest.kt",
        "nativecmpkit-ui/src/iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/timepicker/NativeTimePickerTest.kt",
        "nativecmpkit-ui/src/iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/internal/NativeControlApplicationTest.kt",
        "nativecmpkit-ui/src/iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/internal/NativeUiTest.kt",
    ) else emptyList()
    val files = paths.map { relative ->
        val file = rootProject.file(relative)
        check(file.isFile && file.absoluteFile == file.canonicalFile &&
            file.toPath().startsWith(rootProject.projectDir.canonicalFile.toPath())) {
            "Only the exact ordinary authored focus inputs may be compiled"
        }
        file.canonicalFile
    }
    val compilation = project.tasks.getByName("compileTestKotlinIosSimulatorArm64")
    // Public KGP source APIs already qualified by the separate compiler-only run.
    // Each focus supplies its exact authored sources, including selection helpers
    // and the window-attached FAB/time-picker cases for expanded pre26 acceptance.
    compilation.javaClass.getMethod("setSource", Array<Any>::class.java).invoke(compilation, files.toTypedArray() as Any)
    val common = compilation.javaClass.getMethod("getCommonSources").invoke(compilation) as ConfigurableFileCollection
    common.setFrom(emptyList<Any>())
    val actual = compilation.javaClass.getMethod("getSources").invoke(compilation) as FileCollection
    fun verifySources() {
        check(actual.files.map { it.canonicalFile }.toSet() == files.toSet() && common.files.isEmpty()) {
            "Effective adaptive native sources differ from the exact focus source admission"
        }
    }
    verifySources()
    compilation.doFirst { verifySources() }
    // Fresh source admission is recorded before the owning native task, even if
    // its unchanged compiler/link prerequisites are legitimately UP-TO-DATE.
    // This receipt makes NO claim that a compiler, link or native test executed.
    project.tasks.getByName("iosSimulatorArm64ApplicationTest").doFirst {
        verifySources()
        check(gradle.startParameter.taskNames == applicationRequest &&
            rootProject.providers.gradleProperty("nativecmpkitSimulatorDevice").orNull == simulator)
        val hashes = paths.zip(files).associate { (relative, file) ->
            relative to MessageDigest.getInstance("SHA-256").digest(file.readBytes())
                .joinToString("") { "%02x".format(it.toInt() and 255) }
        }
        val receipt = rootProject.file("build/ci-verification/adaptive-controls-native-source-admission.json")
        receipt.parentFile.mkdirs()
        receipt.writeText(JsonOutput.prettyPrint(JsonOutput.toJson(mapOf(
            "task" to path, "focus" to focus, "selected_methods" to selectors,
            "effective_sources" to paths, "source_sha256" to hashes,
            "excluded_unrelated_test_sources" to true, "production_source_sets_changed" to false,
            "compiler_executions_attested" to 0, "apple_links_attested" to 0, "native_tests_executed" to 0,
            "scope" to "Source/selection admission only; original fresh native XML/runtime/cleanup decide results",
        ))) + "\n")
        logger.lifecycle("NATIVECMPKIT_ADAPTIVE_NATIVE_ADMISSION methods=${selectors.size} sources=${paths.size} nativeTestsExecuted=0")
    }
}
