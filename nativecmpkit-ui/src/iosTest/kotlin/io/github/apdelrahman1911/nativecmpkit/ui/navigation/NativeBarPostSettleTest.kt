// SPDX-License-Identifier: Apache-2.0
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.ui.navigation

import io.github.apdelrahman1911.nativecmpkit.ui.internal.requireOwnedApplicationWindow
import io.github.apdelrahman1911.nativecmpkit.ui.internal.runApplicationUiTest
import io.github.apdelrahman1911.nativecmpkit.ui.internal.sameNativeObject
import io.github.apdelrahman1911.nativecmpkit.ui.internal.waitForNative
import kotlinx.cinterop.CValue
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSize
import platform.CoreGraphics.CGSizeMake
import platform.UIKit.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NativeBarPostSettleTest {
    @Test
    fun productionBarsMeasureColdHeightAndSurvivePostSettleResizeSafeAreaAndReinsertion() = runApplicationUiTest {
        for (navigation in listOf(true, false)) {
            lateinit var owner: UIViewController
            lateinit var child: UIViewController
            lateinit var bar: UIView
            lateinit var host: NativeBarHost
            val heights = mutableListOf<Double>()
            runOnIdle {
                owner = checkNotNull(requireOwnedApplicationWindow().rootViewController)
                child = UIViewController()
                owner.addChildViewController(child)
                child.view.setFrame(owner.view.bounds)
                owner.view.addSubview(child.view)
                child.didMoveToParentViewController(owner)
                // These are the actual UIKit classes; no sizeThatFits override supplies the answer.
                bar = if (navigation) UINavigationBar().also {
                    TopBarManager(it).update("Cold native title", emptyList(), emptyList(),
                        UIKitNavigationBarConfiguration(), false, 1f)
                } else UITabBar().also {
                    TabBarManager(it) {}.setItems(listOf(UIKitUITabBarItem("Home")), 0, 1f)
                }
                host = NativeBarHost(bar)
                host.setFrame(CGRectMake(0.0, 0.0, 280.0, 1.0))
                host.onMeasuredHeight = { measured ->
                    heights += measured
                    val width = host.bounds.useContents { size.width }
                    host.setFrame(CGRectMake(0.0, 0.0, width, measured))
                }
                child.view.addSubview(host)
            }
            try {
                waitForNative { host.layoutIfNeeded(); heights.isNotEmpty() }
                fun assertFitted(width: Double) {
                    assertTrue(sameNativeObject(bar.window, requireOwnedApplicationWindow()))
                    assertTrue(sameNativeObject(bar.superview, host))
                    assertEquals(width, bar.bounds.useContents { size.width }, 0.5)
                    val fitted = bar.sizeThatFits(CGSizeMake(width, host.bounds.useContents { size.height }))
                        .useContents { height }
                    assertTrue(fitted.isFinite() && fitted > 1.0, "Cold placeholder height must be replaced")
                    assertEquals(fitted, heights.last(), 0.5)
                    assertEquals(fitted, bar.bounds.useContents { size.height }, 0.5)
                }
                runOnIdle {
                    host.layoutIfNeeded()
                    assertFitted(280.0)
                    val settled = heights.size
                    repeat(64) { host.layoutIfNeeded() }
                    assertEquals(settled, heights.size, "Settled native bar must not spin")
                }
                for (width in listOf(200.0, 300.0, 240.0)) {
                    runOnIdle {
                        host.setFrame(CGRectMake(0.0, 0.0, width, host.bounds.useContents { size.height }))
                    }
                    waitForNative { host.layoutIfNeeded(); bar.bounds.useContents { size.width } == width }
                    runOnIdle { assertFitted(width) }
                }
                val priorTopInset = runOnIdle { child.view.safeAreaInsets.useContents { top } }
                runOnIdle { child.additionalSafeAreaInsets = UIEdgeInsetsMake(17.0, 9.0, 13.0, 7.0) }
                waitForNative {
                    child.view.layoutIfNeeded()
                    host.layoutIfNeeded()
                    child.view.safeAreaInsets.useContents { top } >= priorTopInset + 16.0
                }
                runOnIdle {
                    assertFitted(240.0)
                    val beforeDetach = heights.size
                    host.removeFromSuperview()
                    assertTrue(host.window == null && bar.window == null)
                    host.setFrame(CGRectMake(0.0, 0.0, 260.0, 1.0))
                    host.invalidateMeasurement()
                    host.layoutIfNeeded()
                    assertEquals(beforeDetach, heights.size, "Detached bar emitted a stale measurement")
                    child.view.addSubview(host)
                }
                waitForNative {
                    host.layoutIfNeeded()
                    sameNativeObject(host.window, requireOwnedApplicationWindow()) &&
                        host.bounds.useContents { size.height } > 1.0
                }
                runOnIdle { assertFitted(260.0) }
                println("NATIVECMPKIT_BAR_POST_SETTLE kind=${if (navigation) "navigation" else "tab"} " +
                    "coldHeight=${heights.first()} widths=4 safeAreaChanged=true reinserted=true measurements=${heights.size}")
            } finally {
                runOnIdle {
                    host.onMeasuredHeight = null
                    host.removeFromSuperview()
                    child.willMoveToParentViewController(null)
                    child.view.removeFromSuperview()
                    child.removeFromParentViewController()
                }
            }
        }
    }

    @Test
    fun attachedHostMeasuresAgainAfterTraitLargeTitleAndWindowChanges() = runApplicationUiTest {
        lateinit var owner: UIViewController
        lateinit var child: UIViewController
        lateinit var host: NativeBarHost
        lateinit var bar: MeasuringNavigationBar
        lateinit var manager: TopBarManager
        var destination: UIWindow? = null
        val heights = mutableListOf<Double>()
        val normalCategory = UIContentSizeCategoryLarge
        val accessibilityCategory = UIContentSizeCategoryAccessibilityExtraExtraExtraLarge

        runOnIdle {
            owner = checkNotNull(requireOwnedApplicationWindow().rootViewController)
            child = UIViewController()
            owner.addChildViewController(child)
            owner.setOverrideTraitCollection(
                UITraitCollection.traitCollectionWithPreferredContentSizeCategory(normalCategory),
                forChildViewController = child,
            )
            child.view.setFrame(CGRectMake(0.0, 0.0, 320.0, 140.0))
            owner.view.addSubview(child.view)
            child.didMoveToParentViewController(owner)
            bar = MeasuringNavigationBar()
            manager = TopBarManager(bar)
            manager.update("Title", emptyList(), emptyList(), UIKitNavigationBarConfiguration(), false, 1f)
            host = NativeBarHost(bar).apply {
                setFrame(CGRectMake(0.0, 0.0, 320.0, 140.0))
                onMeasuredHeight = { heights += it }
            }
            child.view.addSubview(host)
        }
        try {
            waitForNative {
                host.layoutIfNeeded()
                heights.lastOrNull() == 44.0
            }
            runOnIdle {
                repeat(64) { host.layoutIfNeeded() }
                assertEquals(listOf(44.0), heights)
                owner.setOverrideTraitCollection(
                    UITraitCollection.traitCollectionWithPreferredContentSizeCategory(accessibilityCategory),
                    forChildViewController = child,
                )
            }
            waitForNative {
                host.layoutIfNeeded()
                bar.traitCollection.preferredContentSizeCategory == accessibilityCategory &&
                    heights.lastOrNull() == 56.0
            }
            runOnIdle {
                manager.update("Title", emptyList(), emptyList(),
                    UIKitNavigationBarConfiguration(prefersLargeTitles = true), false, 1f)
                host.invalidateMeasurement()
            }
            waitForNative {
                host.layoutIfNeeded()
                heights.lastOrNull() == 108.0
            }
            runOnIdle {
                val firstWindow = requireOwnedApplicationWindow()
                val otherWindow = firstWindow.windowScene?.let { UIWindow(windowScene = it) }
                    ?: UIWindow(frame = firstWindow.frame)
                destination = otherWindow
                // A secondary verification window stays hidden and never becomes key.
                otherWindow.addSubview(host)
                assertFalse(otherWindow.isKeyWindow())
                assertTrue(sameNativeObject(host.window, otherWindow))
            }
            waitForNative {
                host.layoutIfNeeded()
                // The second window stops inheriting the child's accessibility trait override.
                sameNativeObject(host.window, destination) &&
                    bar.traitCollection.preferredContentSizeCategory != accessibilityCategory &&
                    heights.lastOrNull() == 96.0
            }
        } finally {
            runOnIdle {
                host.onMeasuredHeight = null
                host.removeFromSuperview()
                destination = null
                child.willMoveToParentViewController(null)
                child.view.removeFromSuperview()
                child.removeFromParentViewController()
            }
        }
    }

    /** Deterministic fitting response paired with genuine UIKit trait and window propagation. */
    private class MeasuringNavigationBar : UINavigationBar(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {
        override fun sizeThatFits(size: CValue<CGSize>): CValue<CGSize> = size.useContents {
            val titleHeight = if (prefersLargeTitles) 96.0 else 44.0
            val traitHeight = if (traitCollection.preferredContentSizeCategory ==
                UIContentSizeCategoryAccessibilityExtraExtraExtraLarge) 12.0 else 0.0
            CGSizeMake(width, titleHeight + traitHeight)
        }
    }
}
