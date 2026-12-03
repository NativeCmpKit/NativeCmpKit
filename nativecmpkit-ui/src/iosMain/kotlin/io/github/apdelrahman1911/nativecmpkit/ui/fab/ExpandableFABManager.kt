// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
@file:OptIn(BetaInteropApi::class)

package io.github.apdelrahman1911.nativecmpkit.ui.fab

import androidx.compose.ui.unit.LayoutDirection
import io.github.apdelrahman1911.nativecmpkit.ui.utils.applyLayoutDirection
import io.github.apdelrahman1911.nativecmpkit.ui.utils.isIOS26OrAbove
import io.github.apdelrahman1911.nativecmpkit.ui.utils.toUIImage
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.objcPtr
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGAffineTransformMakeRotation
import platform.CoreGraphics.CGAffineTransformMakeScale
import platform.CoreGraphics.CGPoint
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.UIKit.*
import platform.darwin.NSObject
import platform.darwin.sel_registerName
import kotlin.math.PI

internal const val EXPANDABLE_FAB_SIZE = 50.0
internal const val EXPANDABLE_FAB_ITEM_STRIDE = 62.0

/** Owns buttons inside the Compose-sized interop host; this experiment remains internal. */
@OptIn(ExperimentalForeignApi::class)
internal class ExpandableFABManager(
    private val onExpandedChange: (Boolean) -> Unit,
    private val onItemSelected: (Int) -> Unit,
    private val useGlass: Boolean = isIOS26OrAbove(),
    private val animate: (() -> Unit) -> Unit = { animations ->
        UIView.animateWithDuration(
            duration = 0.35,
            delay = 0.0,
            usingSpringWithDamping = 0.8,
            initialSpringVelocity = 0.5,
            options = 0uL,
            animations = animations,
            completion = null,
        )
    },
) {
    private var containerView: ExpandableFABHostView? = null
    private var mainButton: UIButton? = null
    private var scrollingOptions: UIScrollView? = null
    private var itemButtons: List<UIButton> = emptyList()
    private var isExpanded = false
    private var layoutDirection = LayoutDirection.Ltr
    private var generation = Any()
    private var mainItem: UIKitExpandableFABItem? = null
    private var items: List<UIKitExpandableFABItem> = emptyList()
    private var imageDensity: Float? = null
    private var imageDirection: LayoutDirection? = null

    // UIKit targets are weak, so keep each target until its matching button is retired.
    private var mainActionHandler: MainFABActionHandler? = null
    private var itemActionHandlers: List<ItemFABActionHandler> = emptyList()

    fun createView(): UIView {
        detach()
        return ExpandableFABHostView().also {
            containerView = it
            it.onLayout = ::layoutButtons
            it.applyLayoutDirection(layoutDirection)
        }
    }

    fun detach(view: UIView? = null) {
        if (view != null && containerView?.objcPtr() != view.objcPtr()) return
        containerView?.onLayout = null
        retireButtons()
        containerView = null
    }

    fun updateItems(mainImage: UIKitExpandableFABItem, items: List<UIKitExpandableFABItem>, density: Float) {
        val container = containerView ?: return
        if (mainItem == mainImage && this.items == items && imageDensity == density && imageDirection == layoutDirection) return
        retireButtons()
        mainItem = mainImage
        this.items = items.toList()
        imageDensity = density
        imageDirection = layoutDirection
        mainActionHandler = MainFABActionHandler(this, generation)
        itemActionHandlers = items.indices.map { ItemFABActionHandler(this, generation, it) }
        itemButtons = items.mapIndexed { index, item ->
            createButton(item, density, main = false).apply {
                tag = index.toLong()
                addTarget(itemActionHandlers[index], sel_registerName("itemButtonTapped"), UIControlEventTouchUpInside)
                container.addSubview(this)
            }
        }
        mainButton = createButton(mainImage, density, main = true).apply {
            tag = -1L
            addTarget(mainActionHandler, sel_registerName("mainButtonTapped"), UIControlEventTouchUpInside)
            container.addSubview(this)
        }
        // A rebuilt model must receive the current appearance even when expanded did not change.
        layoutButtons()
        applyExpansionAppearance()
    }

    fun applyLayoutDirection(layoutDirection: LayoutDirection) {
        this.layoutDirection = layoutDirection
        containerView?.applyLayoutDirection(layoutDirection)
    }

    fun setExpanded(expanded: Boolean) {
        if (isExpanded == expanded) return
        isExpanded = expanded
        layoutButtons()
        updateInteractionAndAccessibility()
        animate(::applyExpansionAppearance)
    }

    internal fun handleMainButtonTap(actionGeneration: Any) {
        if (actionGeneration !== generation || mainButton == null || containerView == null) return
        onExpandedChange(!isExpanded)
    }

    internal fun handleItemButtonTap(actionGeneration: Any, index: Int) {
        if (actionGeneration !== generation || containerView == null || !isExpanded || index !in itemButtons.indices) return
        onItemSelected(index)
        // The selection callback may synchronously replace the model or dispose this owner.
        if (actionGeneration === generation && containerView != null) onExpandedChange(false)
    }

    private fun createButton(item: UIKitExpandableFABItem, density: Float, main: Boolean): UIButton {
        val config = when {
            !useGlass -> UIButtonConfiguration.filledButtonConfiguration()
            main -> UIButtonConfiguration.prominentGlassButtonConfiguration()
            else -> UIButtonConfiguration.glassButtonConfiguration()
        }.apply {
            setPreferredSymbolConfigurationForImage(
                UIImageSymbolConfiguration.configurationWithPointSize(if (main) 20.0 else 18.0),
            )
            item.image?.toUIImage(density, layoutDirection)?.let { setImage(it) }
        }
        return UIButton.buttonWithConfiguration(config, primaryAction = null).apply {
            accessibilityLabel = item.title.takeIf { it.isNotBlank() }
        }
    }

    private fun layoutButtons() {
        val container = containerView ?: return
        val width = container.bounds.useContents { size.width }
        val height = container.bounds.useContents { size.height }
        val mainY = (height - EXPANDABLE_FAB_SIZE / 2).coerceAtLeast(EXPANDABLE_FAB_SIZE / 2)
        // Bounds + center remain well-defined while a button is scaled or rotated.
        fun place(button: UIButton, centerY: Double) {
            button.setBounds(CGRectMake(0.0, 0.0, EXPANDABLE_FAB_SIZE, EXPANDABLE_FAB_SIZE))
            button.setCenter(CGPointMake(width / 2, centerY))
        }
        mainButton?.let { place(it, mainY) }
        val naturalHeight = itemButtons.size * EXPANDABLE_FAB_ITEM_STRIDE
        val availableHeight = (height - EXPANDABLE_FAB_SIZE).coerceAtLeast(0.0)
        if (isExpanded && naturalHeight > availableHeight) {
            val scroll = scrollingOptions ?: UIScrollView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)).also {
                it.contentInsetAdjustmentBehavior = UIScrollViewContentInsetAdjustmentBehavior.UIScrollViewContentInsetAdjustmentNever
                it.showsVerticalScrollIndicator = false
                container.insertSubview(it, belowSubview = checkNotNull(mainButton))
                scrollingOptions = it
                itemButtons.forEach(it::addSubview)
            }
            val oldMaximum = scroll.contentSize.useContents { this.height } -
                scroll.bounds.useContents { size.height }
            val atBottom = scroll.contentOffset.useContents { y } >= oldMaximum - 1.0
            val maxOffset = naturalHeight - availableHeight
            val oldOffset = scroll.contentOffset.useContents { y }
            if (scroll.bounds.useContents { size.width != width || size.height != availableHeight } ||
                scroll.contentSize.useContents { this.width != width || this.height != naturalHeight }) {
                scroll.setFrame(CGRectMake(0.0, 0.0, width, availableHeight))
                scroll.setContentSize(CGSizeMake(width, naturalHeight))
                scroll.setContentOffset(
                    CGPointMake(0.0, if (atBottom) maxOffset else oldOffset.coerceIn(0.0, maxOffset)),
                    animated = false,
                )
            }
            itemButtons.forEachIndexed { index, button ->
                place(button, naturalHeight - (index + 1) * EXPANDABLE_FAB_ITEM_STRIDE + EXPANDABLE_FAB_SIZE / 2)
            }
        } else {
            scrollingOptions?.let { scroll ->
                itemButtons.forEach { container.insertSubview(it, belowSubview = checkNotNull(mainButton)) }
                scroll.removeFromSuperview()
                scrollingOptions = null
            }
            itemButtons.forEachIndexed { index, button ->
                place(button, mainY - (index + 1) * EXPANDABLE_FAB_ITEM_STRIDE)
            }
        }
    }

    private fun updateInteractionAndAccessibility() {
        mainButton?.apply {
            accessibilityLabel = mainItem?.title?.takeIf { it.isNotBlank() }
                ?: if (isExpanded) "Collapse menu" else "Expand menu"
            accessibilityValue = if (isExpanded) "Expanded" else "Collapsed"
            isAccessibilityElement = true
            accessibilityTraits = UIAccessibilityTraitButton or if (isExpanded) UIAccessibilityTraitSelected else 0uL
        }
        itemButtons.forEachIndexed { index, button ->
            button.userInteractionEnabled = isExpanded
            button.isAccessibilityElement = isExpanded
            button.accessibilityTraits = UIAccessibilityTraitButton
            button.accessibilityElementsHidden = !isExpanded
            button.accessibilityLabel = items[index].title.takeIf { it.isNotBlank() } ?: "Action ${index + 1}"
        }
    }

    private fun applyExpansionAppearance() {
        updateInteractionAndAccessibility()
        itemButtons.forEach {
            it.alpha = if (isExpanded) 1.0 else 0.0
            it.setTransform(CGAffineTransformMakeScale(if (isExpanded) 1.0 else 0.3, if (isExpanded) 1.0 else 0.3))
        }
        mainButton?.setTransform(
            if (isExpanded) CGAffineTransformMakeRotation(PI / 4.0)
            else CGAffineTransformMakeScale(1.0, 1.0),
        )
    }

    private fun retireButtons() {
        generation = Any()
        mainButton?.apply {
            layer.removeAllAnimations()
            userInteractionEnabled = false
            isAccessibilityElement = false
            accessibilityElementsHidden = true
            removeTarget(mainActionHandler, sel_registerName("mainButtonTapped"), UIControlEventTouchUpInside)
            removeFromSuperview()
        }
        itemButtons.forEachIndexed { index, button ->
            button.layer.removeAllAnimations()
            button.userInteractionEnabled = false
            button.isAccessibilityElement = false
            button.accessibilityElementsHidden = true
            button.removeTarget(itemActionHandlers[index], sel_registerName("itemButtonTapped"), UIControlEventTouchUpInside)
            button.removeFromSuperview()
        }
        scrollingOptions?.removeFromSuperview()
        scrollingOptions = null
        mainButton = null
        itemButtons = emptyList()
        mainActionHandler = null
        itemActionHandlers = emptyList()
        mainItem = null
        items = emptyList()
        imageDensity = null
        imageDirection = null
    }
}

/** Transparent spacing belongs to the surrounding layout, rather than to an invisible native hit target. */
@OptIn(ExperimentalForeignApi::class)
private class ExpandableFABHostView : UIView(
    frame = CGRectMake(0.0, 0.0, EXPANDABLE_FAB_SIZE, EXPANDABLE_FAB_SIZE),
) {
    var onLayout: (() -> Unit)? = null

    override fun layoutSubviews() {
        super.layoutSubviews()
        onLayout?.invoke()
    }

    override fun hitTest(point: CValue<CGPoint>, withEvent: UIEvent?): UIView? =
        super.hitTest(point, withEvent).takeUnless { it?.objcPtr() == objcPtr() }
}

@OptIn(ExperimentalForeignApi::class)
internal class MainFABActionHandler(
    private val manager: ExpandableFABManager,
    private val generation: Any,
) : NSObject() {
    @Suppress("unused")
    @ObjCAction
    fun mainButtonTapped() = manager.handleMainButtonTap(generation)
}

@OptIn(ExperimentalForeignApi::class)
internal class ItemFABActionHandler(
    private val manager: ExpandableFABManager,
    private val generation: Any,
    private val index: Int,
) : NSObject() {
    @Suppress("unused")
    @ObjCAction
    fun itemButtonTapped() = manager.handleItemButtonTap(generation, index)
}
