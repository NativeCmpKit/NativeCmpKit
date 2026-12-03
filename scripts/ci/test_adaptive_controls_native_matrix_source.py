"""NEW lexical ownership/matrix controls only; not library, iOS or native executions."""
import hashlib
from pathlib import Path
import re
import unittest


ROOT = Path(__file__).resolve().parents[2]
BASE = ROOT / "nativecmpkit-ui/src"


def source(relative):
    return (BASE / relative).read_text()


def methods(text):
    return re.findall(r"@Test\s+fun\s+(\w+)\s*\(", text)


def customization_screenshot_scope(text, name):
    marker = "    private fun ComposeUiTest." + name + "("
    if text.count(marker) != 1:
        raise AssertionError("Exactly one named customization screenshot helper is required: " + name)
    return text.split(marker, 1)[1].split("\n    private fun ", 1)[0]


def assert_owned_customization_screenshots(case, text):
    """Passive source ownership only; never a bitmap or UIKit execution."""
    case.assertEqual(3, text.count(".captureToImage()"))
    case.assertEqual(3, text.count("screenshot.asSkiaBitmap().close()"))
    obligations = {
        "assertOpaqueSurface": ("val actual = if (corner)", "assertColor(expected, actual,"),
        "assertSliderTracks": ("assertColor(active, pixels[", "assertColor(inactive, pixels["),
        "assertThumbGlyph": ("val actual = pixels[x, y]", "abs(actual.red - expected.red)", "actual.alpha > .9f"),
    }
    for name, pixel_assertions in obligations.items():
        body = customization_screenshot_scope(text, name)
        case.assertEqual(1, body.count(".captureToImage()"), name)
        case.assertEqual(1, body.count("val pixels = screenshot.toPixelMap()"), name)
        case.assertEqual(1, body.count("screenshot.asSkiaBitmap().close()"), name)
        capture = r"val screenshot = onNodeWithTag\([^\n]+\)\.captureToImage\(\)\n        try \{\n"
        described = {"assertOpaqueSurface": "button", "assertThumbGlyph": "thumb"}.get(name)
        if described is not None:
            capture += r'            trace\("enabled-' + described + r'-snapshot-returned"\)' + "\n"
        case.assertRegex(body, capture + r"            val pixels = screenshot\.toPixelMap\(\)")
        terminal = "} finally {\n            screenshot.asSkiaBitmap().close()\n        }"
        case.assertEqual(1, body.count(terminal), name)
        case.assertLess(body.index("val pixels = screenshot.toPixelMap()"), body.index(terminal), name)
        for assertion in pixel_assertions:
            case.assertEqual(1, body.count(assertion), name + ": " + assertion)
            case.assertLess(body.index(assertion), body.index(terminal), name)


class AdaptiveControlsNativeMatrixSourceTests(unittest.TestCase):
    def test_common_thumb_uses_all_four_current_caller_colors_without_new_public_api(self):
        text = source("commonMain/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/toggle/CupertinoSwitch.kt")
        self.assertIn("CompositionLocalProvider(LocalContentColor provides iconColor)", text)
        for field in ("checkedIconColor", "uncheckedIconColor", "disabledCheckedIconColor", "disabledUncheckedIconColor"):
            self.assertIn("colors." + field, text)
        self.assertIn("if (thumbContent != null)", text)
        self.assertIn("fun CupertinoSwitch(", text)
        self.assertNotIn("remember { iconColor", text)

    def test_real_os_host_requires_main_owned_application_and_fails_wrong_branch(self):
        text = source("iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/controls/AdaptiveControlNativeHost.kt")
        self.assertIn("val version = onApplicationMain", text)
        self.assertIn("requireOwnedApplicationWindow()", text)
        self.assertIn("UIDevice.currentDevice.systemVersion", text)
        self.assertIn("assertNotNull(version.split('.').firstOrNull()?.toIntOrNull()", text)
        self.assertIn("assertTrue(major > 0", text)
        self.assertIn("major < 26 else major >= 26", text)
        self.assertNotIn("?: 0", text)
        self.assertNotIn("@Test", text)

    def test_slider_selects_only_public_real_inputs_for_all_twelve_rows_and_negative_contract(self):
        text = source("iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/slider/AdaptiveSliderNativeMatrixTest.kt")
        self.assertEqual([
            "pre26PublicStepsTapDragAndAccessibilityMatrix", "ios26PublicStepsTapDragAndAccessibilityMatrix",
            "pre26PublicNegativeStepsAreRejected", "ios26PublicNegativeStepsAreRejected",
        ], methods(text))
        for fragment in ("listOf(0, 1, 3)", "listOf(-2f..2f, 4f..12f)",
                         "listOf(LayoutDirection.Ltr, LayoutDirection.Rtl)", "AdaptiveSlider(value.value",
                         "valueRange = range, steps = steps", "interactionSource = source",
                         "performTouchInput", "swipe(", "SemanticsActions.SetProgress",
                         "ProgressBarRangeInfo", "requested.all { it in allowed }",
                         "assertEquals(\"steps should be >= 0\", failure.message"):
            self.assertIn(fragment, text)
        self.assertNotIn("CupertinoSlider(", text)
        self.assertNotIn("LiquidGlassSliderImpl(", text)
        self.assertNotIn("SliderValueDomain(", text)
        negative = text.split("private fun rejectsNegativeSteps", 1)[1]
        self.assertLess(negative.index("requireAdaptiveControlHost(branch)"), negative.index("assertFailsWith<IllegalArgumentException>"))

    def test_slider_requires_positive_paired_drag_and_finite_bounded_callbacks(self):
        text = source("iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/slider/AdaptiveSliderNativeMatrixTest.kt")
        for fragment in ("events.filterIsInstance<DragInteraction.Start>().size == 1",
                         "events.filterIsInstance<DragInteraction.Stop>().size == 1",
                         "requested.size > beforeDrag", "it.start === drag",
                         "requested.all { it.isFinite() && it in range }",
                         "assertFalse(it(target)", "assertFalse(it(Float.NaN)"):
            self.assertIn(fragment, text)
        self.assertNotIn("down(", text)  # Complete swipe, no held-pointer assertion teardown.

    def test_customization_uses_both_real_branches_and_actual_pixels_text_and_supplied_sources(self):
        text = source("iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/controls/AdaptiveControlCustomizationMatrixTest.kt")
        self.assertEqual([
            "pre26CustomColorsContentAndInteractionsSurviveDarkAndLargeText",
            "ios26CustomColorsContentAndInteractionsSurviveDarkAndLargeText",
        ], methods(text))
        for fragment in ("requireAdaptiveControlHost(branch)", "listOf(false, true)", "row(branch, dark, 1f)",
                         "row(branch, dark, 2f)", "Density(originalDensity, fontScale)", "label.height",
                         "AdaptiveButton(", "AdaptiveIconButton(", "AdaptiveSlider(", "AdaptiveSwitch(",
                         "shape = RectangleShape", "contentPadding = PaddingValues", "thumbContent =",
                         "val pixels = screenshot.toPixelMap()", "PressInteraction.Release", "DragInteraction.Stop",
                         "assertThumbGlyph(Color.Blue", "Disabled custom controls cannot emit"):
            self.assertIn(fragment, text)
        assert_owned_customization_screenshots(self, text)

    def test_toolbar_proves_only_its_authored_material_rows_and_owning_desktop_regression_is_new(self):
        toolbar = source("iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/toolbar/AdaptiveToolbarFallbackNativeTest.kt")
        self.assertEqual([
            "pre26EmptyAndPopulatedItemsRenderMaterialSlotsAndCallerPlacement",
            "ios26EmptyItemsRenderMaterialSlotsAndCallerPlacement",
            "ios26PopulatedItemsReplaceFallbackAndRemovingItemsRestoresIt",
        ], methods(toolbar))
        for fragment in ("includePopulatedItems = true", "includePopulatedItems = false", "AdaptiveToolbar(expanded.value",
                         "UIKitUIBarButtonItem.title", "expanded.value = false", "mainCompositions > beforeCollapsed",
                         "toolbarBounds.bottom <= bottomBounds.top", "assertWidthIsEqualTo(268.dp)"):
            self.assertIn(fragment, toolbar)
        desktop = source("desktopTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/toggle/CupertinoSwitchThumbContentColorTest.kt")
        self.assertEqual(2, len(methods(desktop)))
        for fragment in ("CupertinoSwitch(checked.value", "listOf(false, true)", "assertEquals(inherited, siblingColor",
                         "fontScale = 2f", "captureToImage().toPixelMap()"):
            self.assertIn(fragment, desktop)

    def test_accepted_first_eight_liquid_bodies_match_the_namespace_migration_and_compile_is_opt_in(self):
        text = source("iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/controls/LiquidGlassControlTest.kt")
        prefix = text.split("    @Test fun cancellationAcceptanceSecondPointerHandoffCommitsOnlyAtTheFinalUp()", 1)[0]
        self.assertEqual("fd08bb087ab9ac78d8b6022c4d8c5148d02c2bd09fec5ada659130ebf2200749",
                         hashlib.sha256(prefix.encode()).hexdigest())
        self.assertEqual(8, len(methods(prefix)))
        init = (ROOT / "scripts/ci/adaptive_controls_compile.init.gradle.kts").read_text()
        self.assertIn("getCommandLineIncludePatterns", init)
        self.assertIn("gradle.startParameter.taskNames == desktopRequest", init)
        self.assertIn("listOf(\":nativecmpkit-ui:compileTestKotlinIosSimulatorArm64\")", init)
        self.assertIn("actual.files.map { it.canonicalFile }.toSet() == files.toSet()", init)
        self.assertNotIn("binaries.test", init)
        self.assertNotIn("dependsOn(", init)

    def test_owned_customization_screenshot_controls_refuse_missing_pixels_finally_close_and_foreign_owners(self):
        text = source("iosTest/kotlin/io/github/apdelrahman1911/nativecmpkit/ui/controls/AdaptiveControlCustomizationMatrixTest.kt")
        for name in ("assertOpaqueSurface", "assertSliderTracks", "assertThumbGlyph"):
            body = customization_screenshot_scope(text, name)
            for before, after in (
                (".captureToImage()", ".foreignImage()"),
                ("val pixels = screenshot.toPixelMap()", "val pixels = foreignScreenshot.toPixelMap()"),
                ("} finally {", "} run {"),
                ("screenshot.asSkiaBitmap().close()", "foreignScreenshot.asSkiaBitmap().close()"),
                ("screenshot.asSkiaBitmap().close()", "// missing owned close"),
            ):
                with self.subTest(owner=name, boundary=before, mutation=after):
                    self.assertEqual(1, body.count(before))
                    self.assertEqual(1, text.count(body))
                    mutated = text.replace(body, body.replace(before, after, 1), 1)
                    with self.assertRaises(AssertionError):
                        assert_owned_customization_screenshots(self, mutated)


if __name__ == "__main__":
    unittest.main()
