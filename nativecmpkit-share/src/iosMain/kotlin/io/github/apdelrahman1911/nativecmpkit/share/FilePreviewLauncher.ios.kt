@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi::class,
    io.github.apdelrahman1911.nativecmpkit.core.InternalNativeCmpKitApi::class,
)

package io.github.apdelrahman1911.nativecmpkit.share

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.uikit.LocalUIViewController
import io.github.apdelrahman1911.nativecmpkit.core.ExperimentalNativeCmpKitApi
import io.github.apdelrahman1911.nativecmpkit.io.acquireSecurityScopedAccess
import kotlinx.cinterop.objcPtr
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileType
import platform.Foundation.NSFileTypeDirectory
import platform.Foundation.NSThread
import platform.Foundation.NSURL
import platform.QuickLook.QLPreviewController
import platform.QuickLook.QLPreviewControllerDataSourceProtocol
import platform.QuickLook.QLPreviewControllerDelegateProtocol
import platform.QuickLook.QLPreviewItemProtocol
import platform.UIKit.UISceneActivationStateForegroundActive
import platform.UIKit.UIViewController
import platform.UIKit.transitionCoordinator
import platform.darwin.NSObject
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.dispatch_after
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_time
import kotlin.native.ref.WeakReference

@ExperimentalNativeCmpKitApi
@Composable
actual fun rememberFilePreviewLauncher(onResult: (PreviewResult) -> Unit): FilePreviewLauncher {
    val presenter = LocalUIViewController.current
    val currentResult by rememberUpdatedState(onResult)
    val owner = remember(presenter) { IosPreviewOwner(presenter) { currentResult(it) } }
    DisposableEffect(owner) { onDispose { owner.dispose() } }
    return remember(owner) {
        FilePreviewLauncher(
            { PreviewCapabilities(isAvailable = true, observesDismissal = true) },
            onCancel = owner::cancel,
            onLaunch = owner::launch,
        )
    }
}

internal class IosPreviewItem(private val url: NSURL, private val title: String?) :
    NSObject(), QLPreviewItemProtocol {
    override fun previewItemURL(): NSURL = url
    override fun previewItemTitle(): String? = title
}

internal class IosPreviewDataSource(private val item: IosPreviewItem) :
    NSObject(), QLPreviewControllerDataSourceProtocol {
    override fun numberOfPreviewItemsInPreviewController(controller: QLPreviewController): Long = 1
    override fun previewController(controller: QLPreviewController, previewItemAtIndex: Long): QLPreviewItemProtocol = item
}

private class IosPreviewDelegate(var didDismiss: (() -> Unit)?) :
    NSObject(), QLPreviewControllerDelegateProtocol {
    override fun previewControllerDidDismiss(controller: QLPreviewController) {
        didDismiss?.invoke()
    }
}

internal class OwnedQuickLookController : QLPreviewController(nibName = null, bundle = null) {
    var didShow: (() -> Unit)? = null
    var didDetach: (() -> Unit)? = null
    var abandoned = false
    private var dismissing = false

    override fun viewWillDisappear(animated: Boolean) {
        super.viewWillDisappear(animated)
        var ancestor: UIViewController? = this
        while (ancestor != null) {
            if (ancestor.isBeingDismissed()) {
                dismissing = true
                break
            }
            ancestor = ancestor.presentingViewController
        }
    }

    override fun viewDidAppear(animated: Boolean) {
        super.viewDidAppear(animated)
        dismissing = false
        if (abandoned) {
            dispatch_async(dispatch_get_main_queue()) { dismissOwnedPreview(this) {} }
        } else {
            didShow?.invoke()
        }
    }

    override fun viewDidDisappear(animated: Boolean) {
        super.viewDidDisappear(animated)
        // Handles dismissal initiated by the owning UIKit hierarchy as well as by Quick Look.
        // A temporary cover by another controller leaves this presentation alive.
        if (dismissing || presentingViewController == null) didDetach?.invoke()
    }
}

/** Owns the weak Quick Look associations and the file lease until a native dismissal barrier. */
internal class IosPreviewRequest(
    val controller: OwnedQuickLookController,
    item: IosPreviewItem,
    private val closeFile: () -> Unit,
    private var onFinish: ((PreviewResult) -> Unit)?,
    private val dismiss: (OwnedQuickLookController, () -> Unit) -> Unit = ::dismissOwnedPreview,
) {
    private val source = IosPreviewDataSource(item)
    private val delegate = IosPreviewDelegate(::dismissed)
    private var presented = false
    private var cancellationRequested = false
    private var dismissalRequested = false

    init {
        controller.dataSource = source
        controller.delegate = delegate
        controller.didShow = {
            dispatch_async(dispatch_get_main_queue()) { presentationCompleted() }
        }
        controller.didDetach = { if (!dismissalRequested) dismissed() }
    }

    fun presentationCompleted() {
        if (onFinish == null || presented) return
        presented = true
        dismissIfRequested()
    }

    fun cancel() {
        cancellationRequested = true
        dismissIfRequested()
    }

    fun fail(result: PreviewResult.Error) {
        if (onFinish == null) return
        controller.abandoned = true
        finish(result)
    }

    fun checkPresentationDeadline(presenter: UIViewController?) {
        if (onFinish != null && !presented && !quickLookIsAttached(presenter, controller)) {
            fail(PreviewResult.Error("UIKit did not present the Quick Look controller"))
        }
    }

    private fun dismissIfRequested() {
        if (onFinish == null || !presented || !cancellationRequested || dismissalRequested) return
        dismissalRequested = true
        dismiss(controller, ::dismissed)
    }

    private fun dismissed() = finish(if (cancellationRequested) PreviewResult.Cancelled else PreviewResult.Dismissed)

    private fun finish(result: PreviewResult) {
        val notify = onFinish ?: return
        onFinish = null
        controller.didShow = null
        controller.didDetach = null
        controller.delegate = null
        controller.dataSource = null
        delegate.didDismiss = null
        closeFile()
        notify(result)
    }
}

private class IosPreviewOwner(
    private var presenter: UIViewController?,
    private var onResult: ((PreviewResult) -> Unit)?,
) {
    private var active: IosPreviewRequest? = null

    fun launch(content: PreviewContent) = onPreviewMain {
        val anchor = presenter ?: return@onPreviewMain
        if (active != null) {
            onResult?.invoke(PreviewResult.Error("A Quick Look preview is already open"))
            return@onPreviewMain
        }
        if (!canPresentPreview(anchor)) {
            onResult?.invoke(PreviewResult.Error("The Quick Look presenter is detached, busy or inactive"))
            return@onPreviewMain
        }

        val url = content.file.url
        val lease = try {
            content.validateMimeType()
            require(url.isFileURL()) { "Quick Look requires a local file URL" }
            url.acquireSecurityScopedAccess()
        } catch (error: Exception) {
            onResult?.invoke(PreviewResult.Error("Could not access the Quick Look file", error))
            return@onPreviewMain
        }
        val item = IosPreviewItem(url, content.title)
        val request = try {
            val path = requireNotNull(url.path) { "The Quick Look file URL needs a path" }
            val files = NSFileManager.defaultManager
            val attributes = files.attributesOfItemAtPath(path, null)
            require(attributes != null && attributes[NSFileType] != NSFileTypeDirectory && files.isReadableFileAtPath(path)) {
                "The Quick Look file is missing, unreadable or a directory"
            }
            if (QLPreviewController.canPreviewItem(item)) {
                IosPreviewRequest(OwnedQuickLookController(), item, lease::close, onFinish = { result ->
                    active = null
                    onResult?.invoke(result)
                })
            } else {
                null
            }
        } catch (error: Exception) {
            lease.close()
            onResult?.invoke(PreviewResult.Error("Could not prepare the Quick Look item", error))
            return@onPreviewMain
        }

        if (request == null) {
            lease.close()
            onResult?.invoke(PreviewResult.Unsupported("Quick Look cannot preview this file type"))
            return@onPreviewMain
        }

        active = request
        val controller = request.controller
        try {
            anchor.presentViewController(controller, animated = false) {
                dispatch_async(dispatch_get_main_queue()) { request.presentationCompleted() }
            }
        } catch (error: Exception) {
            request.fail(PreviewResult.Error("Could not present the Quick Look controller", error))
            return@onPreviewMain
        }
        // A rejected UIKit presentation can omit its completion. Allow delayed attachment;
        // if it misses the deadline, clear its data source before releasing the file scope.
        // The controller dismisses itself without a file if UIKit attaches it after rejection.
        val requestRef = WeakReference(request)
        val anchorRef = WeakReference(anchor)
        dispatch_after(dispatch_time(DISPATCH_TIME_NOW, 5_000_000_000), dispatch_get_main_queue()) {
            requestRef.get()?.checkPresentationDeadline(anchorRef.get())
        }
    }

    fun cancel() = onPreviewMain { active?.cancel() }

    fun dispose() = onPreviewMain {
        presenter = null
        onResult = null
        active?.cancel()
    }
}

private fun canPresentPreview(presenter: UIViewController): Boolean {
    val window = presenter.viewIfLoaded?.window ?: return false
    if (window.hidden) return false
    window.windowScene?.let { if (it.activationState != UISceneActivationStateForegroundActive) return false }
    var ancestor: UIViewController? = presenter
    while (ancestor != null) {
        if (ancestor.presentedViewController != null || ancestor.transitionCoordinator != null ||
            ancestor.isBeingDismissed() || ancestor.isBeingPresented()
        ) return false
        ancestor = ancestor.parentViewController
    }
    return true
}

private fun quickLookIsAttached(presenter: UIViewController?, controller: OwnedQuickLookController): Boolean {
    if (controller.presentingViewController != null || controller.isBeingPresented() ||
        controller.viewIfLoaded?.window != null
    ) return true
    var ancestor: UIViewController? = presenter
    while (ancestor != null) {
        if (ancestor.presentedViewController?.objcPtr() == controller.objcPtr()) return true
        ancestor = ancestor.parentViewController
    }
    return false
}

private fun dismissOwnedPreview(controller: OwnedQuickLookController, completed: () -> Unit) {
    if (controller.isBeingDismissed()) {
        val registered = controller.transitionCoordinator?.animateAlongsideTransition(null) { context ->
            if (context != null && !context.isCancelled()) completed()
            else dispatch_async(dispatch_get_main_queue()) { dismissOwnedPreview(controller, completed) }
        } == true
        if (registered) return
    }
    val presenter = controller.presentingViewController
    when {
        presenter != null && presenter.presentedViewController?.objcPtr() == controller.objcPtr() ->
            presenter.dismissViewControllerAnimated(false, completed)
        presenter == null && controller.viewIfLoaded?.window == null -> completed()
        else -> controller.dismissViewControllerAnimated(false, completed)
    }
}

private fun onPreviewMain(action: () -> Unit) {
    if (NSThread.isMainThread) action() else dispatch_async(dispatch_get_main_queue()) { action() }
}
