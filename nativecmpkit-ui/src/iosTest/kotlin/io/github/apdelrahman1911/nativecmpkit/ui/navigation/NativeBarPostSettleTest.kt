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
