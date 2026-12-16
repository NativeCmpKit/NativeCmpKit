// Modified for nativeCmpkit (2026-10-24): correctness, lifecycle, testing and build hardening.
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.ui.dropdown

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import androidx.compose.ui.window.PopupProperties
import io.github.apdelrahman1911.nativecmpkit.ui.ExperimentalNativeCmpKitUiApi
import io.github.apdelrahman1911.nativecmpkit.ui.utils.applyLayoutDirection
import io.github.apdelrahman1911.nativecmpkit.ui.utils.toUIImage
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.objcPtr
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGPoint
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSUUID
import platform.UIKit.*
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

@OptIn(ExperimentalComposeUiApi::class)
@ExperimentalNativeCmpKitUiApi
@Composable
actual fun BoxScope.AdaptiveDropDown(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    iosItems: List<AdaptiveDropDownItem>,
    modifier: Modifier,
    offset: DpOffset,
    scrollState: ScrollState,
    properties: PopupProperties,
    shape: Shape,
    containerColor: Color,
    tonalElevation: Dp,
    shadowElevation: Dp,
    border: BorderStroke?,
    iosSections: List<AdaptiveDropDownSection>,
    materialContent: @Composable ColumnScope.() -> Unit,
) {
    if (!supportsProgrammaticNativeMenu(UIDevice.currentDevice.systemVersion)) {
        DropdownMenu(expanded = expanded, onDismissRequest = onDismissRequest, modifier = modifier,
            offset = offset, scrollState = scrollState, properties = properties, shape = shape,
            containerColor = containerColor, tonalElevation = tonalElevation,
            shadowElevation = shadowElevation, border = border, content = materialContent)
        return
    }
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val button = remember { DropDownMenuButton() }
    val delegate = remember(button) { DropDownMenuDelegate() }
    var menuActive by remember(button) { mutableStateOf(false) }
    SideEffect {
        button.menuDelegate = delegate
        val modelChanged = delegate.updateModel(iosItems, iosSections)
        val presentationStyleChanged = delegate.density != density.density || delegate.layoutDirection != direction
        delegate.density = density.density
        delegate.layoutDirection = direction
        button.onDismissRequest = onDismissRequest
        button.onPresentationActiveChanged = { menuActive = it }
        button.applyLayoutDirection(direction)
        if (modelChanged || presentationStyleChanged) button.menuModelChanged()
        button.setExpanded(expanded)
    }
    DisposableEffect(button) { onDispose { button.dispose() } }
    // Keep the native anchor attached at 0.dp while collapsed so Compose does not punch an
    // opaque interop hole over sibling anchor controls; expand to matchParentSize() on open.
    val anchorModifier = if (expanded || menuActive) {
        modifier.matchParentSize().offset(offset.x, offset.y)
    } else {
        modifier.size(0.dp).offset(offset.x, offset.y)
    }
    UIKitView(factory = { button }, modifier = anchorModifier,
        properties = UIKitInteropProperties(interactionMode = null, isNativeAccessibilityEnabled = false),
        onRelease = { it.dispose() })
}

/** Public UIKit lifecycle callbacks, rather than fabricated private gesture recognizers. */
internal class DropDownMenuButton : UIButton(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)),
    UIContextMenuInteractionDelegateProtocol {
    var onDismissRequest: () -> Unit = {}
    var onPresentationActiveChanged: (Boolean) -> Unit = {}
    private val presentation = DropDownPresentationState()
    private var activeIdentifier: NSUUID? = null
    var menuDelegate: DropDownMenuDelegate? = null
    internal val isMenuPresented: Boolean get() = presentation.isPresented

    init {
        backgroundColor = UIColor.clearColor
        showsMenuAsPrimaryAction = true
        isAccessibilityElement = false
    }

    fun setExpanded(expanded: Boolean) {
        presentation.setExpanded(expanded)
        updatePresentation()
    }

    fun menuModelChanged() {
        presentation.replaceMenu()
    }

    fun updatePresentation() {
        if (presentation.disposed) return
        if (presentation.shouldDismissNative) {
            contextMenuInteraction?.dismissMenu()
            return
        }
        val delegate = menuDelegate ?: return
        if (window == null || !delegate.hasItems) return
        if (!bounds.useContents { size.width > 0 && size.height > 0 }) return
        val opening = presentation.beginPresentation() ?: return
        onPresentationActiveChanged(true)
        // Every opening gets new actions bound to this exact native request.
        menu = delegate.buildMenu { presentation.consumeAction(opening) }
        performPrimaryAction()
    }

    override fun didMoveToWindow() {
        super.didMoveToWindow()
        if (window != null) {
            dispatch_async(dispatch_get_main_queue()) { updatePresentation() }
        }
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        // Never invoke UIButton.performPrimaryAction() synchronously inside UIKit's layout
        // pass; defer to the next main-queue turn once the non-zero frame is committed.
        if (window != null && bounds.useContents { size.width > 0 && size.height > 0 }) {
            dispatch_async(dispatch_get_main_queue()) { updatePresentation() }
        }
    }

    // UIControl's category methods are final extensions in Kotlin/Native, not
    // overridable class members. Adopt the public delegate protocol explicitly
    // and supply our menu configuration instead of inventing a category super call.
    @ObjCSignatureOverride
    override fun contextMenuInteraction(
        interaction: UIContextMenuInteraction,
        configurationForMenuAtLocation: CValue<CGPoint>,
    ): UIContextMenuConfiguration? {
        if (!sameInteraction(interaction)) return null
        if (!presentation.canConfigure) {
            retryRejectedOpening()
            return null
        }
        val requestedMenu = menu ?: run {
            retryRejectedOpening()
            return null
        }
        val identifier = activeIdentifier ?: NSUUID().also { activeIdentifier = it }
        return UIContextMenuConfiguration.configurationWithIdentifier(
            identifier = identifier, previewProvider = null, actionProvider = { requestedMenu },
        )
    }

    private fun retryRejectedOpening() {
        if (presentation.rejectOpening()) {
            activeIdentifier = null
            onPresentationActiveChanged(false)
            // A nil configuration has no display/end callback. Retry a newer request only
            // after leaving the delegate stack; disposal is checked by updatePresentation.
            dispatch_async(dispatch_get_main_queue()) { updatePresentation() }
        }
    }

    @ObjCSignatureOverride
    override fun contextMenuInteraction(
        interaction: UIContextMenuInteraction,
        willDisplayMenuForConfiguration: UIContextMenuConfiguration,
        animator: UIContextMenuInteractionAnimatingProtocol?,
    ) {
        if (!sameInteraction(interaction) || !ownsConfiguration(willDisplayMenuForConfiguration)) return
        presentation.didDisplay()
        if (presentation.shouldDismissNative || presentation.disposed) interaction.dismissMenu()
    }

    @ObjCSignatureOverride
    override fun contextMenuInteraction(
        interaction: UIContextMenuInteraction,
        willEndForConfiguration: UIContextMenuConfiguration,
        animator: UIContextMenuInteractionAnimatingProtocol?,
    ) {
        if (!sameInteraction(interaction) || !ownsConfiguration(willEndForConfiguration)) return
        val ending = presentation.willEnd() ?: return
        val finished = finish@{
            if (!ownsConfiguration(willEndForConfiguration)) return@finish
            activeIdentifier = null
            onPresentationActiveChanged(false)
            if (presentation.didEnd(ending)) onDismissRequest()
            updatePresentation()
        }
        if (animator != null) animator.addCompletion(finished) else finished()
    }

    private fun ownsConfiguration(configuration: UIContextMenuConfiguration): Boolean =
        activeIdentifier?.let { it == configuration.identifier } == true

    private fun sameInteraction(interaction: UIContextMenuInteraction): Boolean =
        interaction.objcPtr() == contextMenuInteraction?.objcPtr()

    fun dispose() {
        if (presentation.disposed) return
        menuDelegate?.dispose()
        menuDelegate = null
        presentation.dispose()
        activeIdentifier = null
        onPresentationActiveChanged(false)
        onPresentationActiveChanged = {}
        onDismissRequest = {}
        contextMenuInteraction?.dismissMenu()
        menu = null
    }
}

internal class DropDownMenuDelegate {
    private val actions = DropDownActionState()
    var density = 1f
    var layoutDirection = LayoutDirection.Ltr
    val hasItems: Boolean
        get() = actions.items.isNotEmpty() || actions.sections.any { it.items.isNotEmpty() }

    fun updateModel(items: List<AdaptiveDropDownItem>, sections: List<AdaptiveDropDownSection>): Boolean =
        actions.updateModel(items, sections)

    fun dispose() = actions.dispose()

    fun buildMenu(canInvoke: () -> Boolean): UIMenu = UIMenu.menuWithTitle("", children =
        actions.items.mapIndexed { index, item ->
            action(item, actions.callback(index, canInvoke = canInvoke))
        } + actions.sections.mapIndexed { sectionIndex, section ->
            UIMenu.menuWithTitle(section.title, image = null, identifier = null,
                options = UIMenuOptionsDisplayInline,
                children = section.items.mapIndexed { index, item ->
                    action(item, actions.callback(index, sectionIndex, canInvoke))
                })
        })

    private fun action(item: AdaptiveDropDownItem, onClick: () -> Unit): UIAction =
        UIAction.actionWithTitle(item.title, image = item.iosIcon?.toUIImage(density, layoutDirection), identifier = null) {
            onClick()
        }.apply {
            var flags = 0uL
            if (item.isDestructive) flags = flags or UIMenuElementAttributesDestructive
            if (item.isDisabled) flags = flags or UIMenuElementAttributesDisabled
            attributes = flags
        }
}
