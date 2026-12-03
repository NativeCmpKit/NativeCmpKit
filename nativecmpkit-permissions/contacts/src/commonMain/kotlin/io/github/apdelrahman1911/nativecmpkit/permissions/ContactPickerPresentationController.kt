package io.github.apdelrahman1911.nativecmpkit.permissions

/** Owns picker requests on the platform UI thread. */
internal class ContactPickerPresentationController(
    private val canPresent: () -> Boolean,
    private val scheduleCheck: (() -> Unit) -> Unit,
    private val onResult: (ContactPickerResult) -> Unit,
) {
    interface Presentation {
        val hasPresenter: Boolean
        val hasWindow: Boolean
        val isBeingDismissed: Boolean

        fun present(completion: () -> Unit)
        fun observeDismissal()
        fun clearDelegates()
        fun dismiss(animated: Boolean, completion: (() -> Unit)?)
    }

    private class Request(val presentation: Presentation) {
        var presented = false
        var dismissing = false
        var result: ContactPickerResult? = null
    }

    private var active: Request? = null
    private var disposed = false

    fun launch(createPresentation: () -> Presentation) {
        if (disposed || active != null) return
        if (!canPresent()) {
            onResult(ContactPickerResult.Error("No available view controller for contact selection"))
            return
        }

        val presentation = createPresentation()
        val request = Request(presentation)
        active = request
        presentation.present {
            if (active !== request) {
                // UIKit can finish attaching this picker after the watchdog released its request.
                presentation.clearDelegates()
                dismissOrphan(presentation)
            } else if (!request.presented) {
                completeAdmission(request, presentationCompleted = true)
            }
        }
        if (active === request) {
            presentation.observeDismissal()
            scheduleCheck { checkPresentation(request) }
        }
    }

    fun canFinish(presentation: Presentation): Boolean =
        active?.let { it.presentation === presentation && it.result == null } == true

    fun finish(presentation: Presentation, result: ContactPickerResult) {
        val request = active ?: return
        if (request.presentation !== presentation || request.result != null) return
        request.result = result
        dismissIfReady(request)
    }

    fun didDismiss(presentation: Presentation) {
        val request = active ?: return
        if (request.presentation === presentation) release(request, ContactPickerResult.Cancelled)
    }

    fun dispose() {
        disposed = true
        val request = active ?: return
        if (request.presented) {
            finish(request.presentation, ContactPickerResult.Cancelled)
        } else {
            release(request, ContactPickerResult.Cancelled, dismissOrphan = true)
        }
    }

    private fun completeAdmission(request: Request, presentationCompleted: Boolean = false) {
        val presentation = request.presentation
        if (!presentation.hasPresenter || !presentation.hasWindow) {
            release(
                request,
                ContactPickerResult.Error("UIKit did not present the contact picker"),
                dismissOrphan = presentationCompleted,
            )
            return
        }
        request.presented = true
        presentation.observeDismissal()
        dismissIfReady(request)
    }

    private fun checkPresentation(request: Request) {
        if (active !== request) return
        val presentation = request.presentation
        when {
            // UIKit may refuse presentation without calling its completion.
            !request.presented -> completeAdmission(request)
            // Programmatic dismissal need not notify the adaptive delegate.
            !presentation.hasPresenter && !presentation.isBeingDismissed ->
                release(request, ContactPickerResult.Cancelled)
        }
        if (active === request) scheduleCheck { checkPresentation(request) }
    }

    private fun release(request: Request, fallback: ContactPickerResult, dismissOrphan: Boolean = false) {
        if (active !== request) return
        request.presentation.clearDelegates()
        active = null
        if (dismissOrphan) dismissOrphan(request.presentation)
        if (!disposed) onResult(request.result ?: fallback)
    }

    private fun dismissOrphan(presentation: Presentation) {
        if (presentation.hasPresenter && !presentation.isBeingDismissed) {
            presentation.dismiss(animated = false, completion = null)
        }
    }

    private fun dismissIfReady(request: Request) {
        if (!request.presented || request.dismissing || request.result == null) return
        request.dismissing = true
        val complete = { release(request, ContactPickerResult.Cancelled) }
        if (!request.presentation.hasPresenter) complete()
        else request.presentation.dismiss(animated = !disposed, completion = complete)
    }
}
