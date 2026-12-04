@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.ui.fab

import androidx.compose.ui.unit.LayoutDirection
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectMake
import io.github.apdelrahman1911.nativecmpkit.ui.internal.sameNativeObject
import io.github.apdelrahman1911.nativecmpkit.ui.internal.runNativeControlApplicationTest
import platform.UIKit.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Attached UIKit controls in a genuine UIApplication, with immediate injected animations. */
class ExpandableFABManagerTest {
    @Test
    fun expandedModelReplacementKeepsNewItemsVisibleAndAccessible() = runNativeControlApplicationTest { root ->
        val fixture = Fixture(root)
        fixture.update("Menu", listOf("One", "Two"), expanded = true)
        val old = fixture.options
        fixture.update("New menu", listOf("Three", "Four", "Five"), expanded = true)
        assertEquals(3, fixture.options.size)
        fixture.options.forEach {
            assertEquals(1.0, it.alpha)
            assertEquals(1.0, it.transform.useContents { a })
            assertEquals(1.0, it.transform.useContents { d })
            assertTrue(it.accessibilityTraits and UIAccessibilityTraitButton != 0uL)
            assertTrue(it.userInteractionEnabled)
            assertTrue(it.isAccessibilityElement)
            assertFalse(it.accessibilityElementsHidden)
        }
        assertEquals(listOf("Three", "Four", "Five"), fixture.options.map { it.accessibilityLabel })
        assertTrue(fixture.main.accessibilityTraits and UIAccessibilityTraitSelected != 0uL)
        old.forEach { assertNull(it.superview) }
        fixture.close()
    }

    @Test
    fun expansionBeforeFirstModelIsAppliedToCreatedButtons() = runNativeControlApplicationTest { root ->
        val fixture = Fixture(root)
        fixture.manager.setExpanded(true)
        fixture.update("Menu", listOf("One"), expanded = true)
        assertEquals(1.0, fixture.options.single().alpha)
        assertEquals("Expanded", fixture.main.accessibilityValue)
        fixture.close()
    }

    @Test
    fun collapsedReplacementRemainsHiddenAndCannotDeliverAnOptionAction() = runNativeControlApplicationTest { root ->
        val fixture = Fixture(root)
        fixture.update("Menu", listOf("Old"), expanded = false)
        fixture.update("Menu", listOf("New", "Other"), expanded = false)
        fixture.options.forEach {
            assertEquals(0.0, it.alpha)
            assertFalse(it.userInteractionEnabled)
            assertFalse(it.isAccessibilityElement)
            assertTrue(it.accessibilityElementsHidden)
            it.sendActionsForControlEvents(UIControlEventTouchUpInside)
        }
        assertTrue(fixture.selected.isEmpty())
        assertTrue(fixture.expansionRequests.isEmpty())
        fixture.close()
    }

    @Test
    fun emptyModelsCanBeReplacedInEitherExpansionState() = runNativeControlApplicationTest { root ->
        for (expanded in listOf(false, true)) {
            val fixture = Fixture(root)
            fixture.update("Menu", listOf("One"), expanded)
            fixture.update("Empty", emptyList(), expanded)
            assertTrue(fixture.options.isEmpty())
            assertEquals("Empty", fixture.main.accessibilityLabel)
            fixture.update("Restored", listOf("New"), expanded)
            assertEquals(if (expanded) 1.0 else 0.0, fixture.options.single().alpha)
            fixture.close()
        }
    }

    @Test
    fun retiredButtonsCannotInvokeReplacementCallbacks() = runNativeControlApplicationTest { root ->
        val fixture = Fixture(root)
        fixture.update("Old", listOf("Delete"), expanded = true)
        val oldMain = fixture.main
        val oldOption = fixture.options.single()
        oldMain.sendActionsForControlEvents(UIControlEventTouchUpInside)
        assertEquals(listOf(false), fixture.expansionRequests)
        fixture.expansionRequests.clear()
        fixture.update("New", listOf("Delete", "Delete"), expanded = true)
        oldMain.sendActionsForControlEvents(UIControlEventTouchUpInside)
        oldOption.sendActionsForControlEvents(UIControlEventTouchUpInside)
        assertTrue(fixture.selected.isEmpty())
        assertTrue(fixture.expansionRequests.isEmpty())
        fixture.options[1].sendActionsForControlEvents(UIControlEventTouchUpInside)
        assertEquals(listOf(1), fixture.selected)
        assertEquals(listOf(false), fixture.expansionRequests)
        fixture.close()
    }

    @Test
    fun detachIsIdempotentAndRevokesRetainedControls() = runNativeControlApplicationTest { root ->
        val fixture = Fixture(root)
        fixture.update("Menu", listOf("One"), expanded = true)
        val controls = listOf(fixture.main) + fixture.options
        fixture.manager.detach()
        fixture.manager.detach()
        controls.forEach {
            assertNull(it.superview)
            it.sendActionsForControlEvents(UIControlEventTouchUpInside)
        }
        assertTrue(fixture.host.subviews.isEmpty())
        assertTrue(fixture.selected.isEmpty())
        assertTrue(fixture.expansionRequests.isEmpty())
    }

    @Test
    fun mainModelAndFallbackAccessibilityLabelsFollowCurrentExpansion() = runNativeControlApplicationTest { root ->
        val fixture = Fixture(root)
        fixture.update("", listOf(""), expanded = false)
        assertEquals("Expand menu", fixture.main.accessibilityLabel)
        fixture.update("", listOf(""), expanded = true)
        assertEquals("Collapse menu", fixture.main.accessibilityLabel)
        assertEquals("Expanded", fixture.main.accessibilityValue)
        assertEquals("Action 1", fixture.options.single().accessibilityLabel)
        fixture.update("Actions", listOf("Named option"), expanded = true)
        assertEquals("Actions", fixture.main.accessibilityLabel)
        assertEquals("Named option", fixture.options.single().accessibilityLabel)
        fixture.close()
    }

    @Test
    fun transparentGapsAndCollapsedSpaceDoNotHitTheNativeHost() = runNativeControlApplicationTest { root ->
        val fixture = Fixture(root)
        fixture.update("Menu", listOf("One", "Two"), expanded = true)
        val parent = UIView(frame = fixture.host.bounds).also(root::addSubview)
        val behind = UIView(frame = parent.bounds)
        parent.addSubview(behind)
        parent.addSubview(fixture.host)
        val gap = CGPointMake(25.0, 55.0)
        assertNull(fixture.host.hitTest(gap, withEvent = null))
        assertEquals(behind, parent.hitTest(gap, withEvent = null))
        val option = fixture.options.first()
        assertTrue(assertNotNull(fixture.host.hitTest(option.center, withEvent = null)).isDescendantOfView(option))
        assertEquals(fixture.main, fixture.host.hitTest(CGPointMake(25.0, 149.0), withEvent = null))
        fixture.update("Menu", listOf("One", "Two"), expanded = false)
        assertEquals(50.0, fixture.host.bounds.useContents { size.height })
        assertNull(fixture.host.hitTest(CGPointMake(25.0, 80.0), withEvent = null))
        assertEquals(fixture.main, fixture.host.hitTest(CGPointMake(25.0, 25.0), withEvent = null))
        fixture.close()
    }

    @Test
    fun actualHostBoundsDriveLayoutInBothDirections() = runNativeControlApplicationTest { root ->
        val fixture = Fixture(root)
        fixture.update("Menu", listOf("One", "Two"), expanded = true)
        for (direction in listOf(LayoutDirection.Ltr, LayoutDirection.Rtl)) {
            fixture.manager.applyLayoutDirection(direction)
            fixture.host.setFrame(CGRectMake(12.0, 18.0, 120.0, 300.0))
            fixture.host.setNeedsLayout()
            fixture.host.layoutIfNeeded()
            assertEquals(60.0, fixture.main.center.useContents { x })
            assertEquals(275.0, fixture.main.center.useContents { y })
            assertEquals(listOf(213.0, 151.0), fixture.options.map { it.center.useContents { y } })
        }
        fixture.close()
    }

    @Test
    fun overflowingOptionsScrollInsideTheHostWhileTheMainButtonStaysPinned() = runNativeControlApplicationTest { root ->
        val fixture = Fixture(root)
        val options = List(10) { "Option ${it + 1}" }
        try {
            fixture.update("Menu", options, expanded = true, maxHeight = 174.0)
            val scroll = fixture.host.subviews.filterIsInstance<UIScrollView>().single()
            assertEquals(124.0, scroll.bounds.useContents { size.height })
            assertEquals(620.0, scroll.contentSize.useContents { height })
            assertEquals(496.0, scroll.contentOffset.useContents { y })
            assertEquals(149.0, fixture.main.center.useContents { y })
            assertTrue(sameNativeObject(fixture.main, fixture.host.hitTest(CGPointMake(25.0, 149.0), withEvent = null)))

            val lastOption = fixture.options.last()
            assertNull(fixture.host.hitTest(CGPointMake(25.0, -1.0), withEvent = null))
            scroll.setContentOffset(CGPointMake(0.0, 0.0), animated = false)
            assertTrue(assertNotNull(fixture.host.hitTest(CGPointMake(25.0, 25.0), withEvent = null))
                .isDescendantOfView(lastOption))
            lastOption.sendActionsForControlEvents(UIControlEventTouchUpInside)
            assertEquals(listOf(9), fixture.selected)
            assertEquals(listOf(false), fixture.expansionRequests)

            fixture.update("Menu", options, expanded = false, maxHeight = 174.0)
            assertNull(scroll.superview)
            assertEquals(50.0, fixture.host.bounds.useContents { size.height })
            assertTrue(fixture.options.none { it.isAccessibilityElement || it.userInteractionEnabled })
        } finally {
            fixture.close()
        }
    }

    @Test
    fun delayedReleaseOfOldHostDoesNotDetachTheNewHost() = runNativeControlApplicationTest { root ->
        val fixture = Fixture(root)
        fixture.update("Old", listOf("One"), expanded = true)
        val oldHost = fixture.host
        val newHost = fixture.manager.createView().also(root::addSubview)
        fixture.manager.updateItems(UIKitExpandableFABItem("New"), listOf(UIKitExpandableFABItem("Two")), 1f)
        fixture.manager.detach(oldHost)
        val newOption = newHost.optionButtons().single()
        newOption.sendActionsForControlEvents(UIControlEventTouchUpInside)
        assertEquals(listOf(0), fixture.selected)
        assertEquals(listOf(false), fixture.expansionRequests)
        fixture.close()
    }

    @Test
    fun selectionThatDisposesItsOwnerCannotEmitASubsequentCollapseRequest() = runNativeControlApplicationTest { root ->
        val expansionRequests = mutableListOf<Boolean>()
        val selected = mutableListOf<Int>()
        lateinit var manager: ExpandableFABManager
        manager = ExpandableFABManager(
            onExpandedChange = { expansionRequests += it },
            onItemSelected = { selected += it; manager.detach() },
            useGlass = false,
            animate = { it() },
        )
        val host = manager.createView().also(root::addSubview)
        manager.updateItems(UIKitExpandableFABItem("Main"), listOf(UIKitExpandableFABItem("One")), 1f)
        manager.setExpanded(true)
        host.optionButtons().single()
            .sendActionsForControlEvents(UIControlEventTouchUpInside)
        assertEquals(listOf(0), selected)
        assertTrue(expansionRequests.isEmpty())
        manager.detach()
    }

    @Test
    fun unchangedModelPreservesControlsAcrossExpansionAndLayoutUpdates() = runNativeControlApplicationTest { root ->
        val fixture = Fixture(root)
        fixture.update("Menu", listOf("One"), expanded = true)
        val main = fixture.main
        val option = fixture.options.single()
        fixture.update("Menu", listOf("One"), expanded = false)
        fixture.update("Menu", listOf("One"), expanded = true)
        assertEquals(main, fixture.main)
        assertEquals(option, fixture.options.single())
        assertEquals(1.0, option.alpha)
        fixture.close()
    }

    private class Fixture(root: UIView) {
        val selected = mutableListOf<Int>()
        val expansionRequests = mutableListOf<Boolean>()
        val manager = ExpandableFABManager(
            onExpandedChange = { expansionRequests += it },
            onItemSelected = { selected += it },
            useGlass = false,
            animate = { it() },
        )
        val host = manager.createView().also(root::addSubview)
        val main: UIButton get() = host.subviews.filterIsInstance<UIButton>().single { it.tag == -1L }
        val options: List<UIButton> get() = host.optionButtons()

        fun update(mainTitle: String, titles: List<String>, expanded: Boolean, maxHeight: Double = Double.POSITIVE_INFINITY) {
            manager.updateItems(UIKitExpandableFABItem(mainTitle), titles.map { UIKitExpandableFABItem(it) }, 1f)
            manager.setExpanded(expanded)
            val height = minOf(maxHeight, EXPANDABLE_FAB_SIZE + if (expanded) titles.size * EXPANDABLE_FAB_ITEM_STRIDE else 0.0)
            host.setFrame(CGRectMake(0.0, 0.0, EXPANDABLE_FAB_SIZE, height))
            host.setNeedsLayout()
            host.layoutIfNeeded()
        }

        fun close() {
            manager.detach()
            host.removeFromSuperview()
        }
    }
}


private fun UIView.optionButtons(): List<UIButton> {
    val optionViews = subviews.filterIsInstance<UIScrollView>().singleOrNull()?.subviews ?: subviews
    return optionViews.filterIsInstance<UIButton>().filter { it.tag >= 0 }.sortedBy { it.tag }
}
