@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.uikit.LocalUIViewController
import kotlinx.cinterop.ObjCSignatureOverride
import platform.Contacts.CNContact
import platform.Contacts.CNContactEmailAddressesKey
import platform.Contacts.CNContactFormatter
import platform.Contacts.CNContactFormatterStyle.CNContactFormatterStyleFullName
import platform.Contacts.CNContactPhoneNumbersKey
import platform.Contacts.CNLabeledValue
import platform.Contacts.CNPhoneNumber
import platform.ContactsUI.CNContactPickerDelegateProtocol
import platform.ContactsUI.CNContactPickerViewController
import platform.Foundation.NSString
import platform.Foundation.NSThread
import platform.UIKit.UIAdaptivePresentationControllerDelegateProtocol
import platform.UIKit.UIPresentationController
import platform.UIKit.UIViewController
import platform.UIKit.modalInPresentation
import platform.UIKit.presentationController
import platform.darwin.NSObject
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.dispatch_after
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_time

@Composable
actual fun rememberContactPickerLauncher(onResult: (ContactPickerResult) -> Unit): ContactPickerLauncher {
    val presenter = LocalUIViewController.current
    val callback by rememberUpdatedState(onResult)
    val launcher = remember(presenter) { IosContactPickerLauncher(presenter) { callback(it) } }
    DisposableEffect(launcher) { onDispose { launcher.dispose() } }
    return launcher
}

internal class IosContactPickerLauncher(
    presenter: UIViewController,
    private val canPresent: () -> Boolean = {
        presenter.viewIfLoaded?.window != null && presenter.presentedViewController == null &&
            !presenter.isBeingDismissed() && !presenter.isBeingPresented()
    },
    private val present: (CNContactPickerViewController, () -> Unit) -> Unit = { picker, completion ->
        presenter.presentViewController(picker, animated = true, completion = completion)
    },
    private val scheduleCheck: (() -> Unit) -> Unit = ::scheduleContactPickerCheck,
    private val onResult: (ContactPickerResult) -> Unit,
) : ContactPickerLauncher {
    private class Request(val picker: CNContactPickerViewController) {
        var delegate: CNContactPickerDelegateProtocol? = null
        var observedController: UIPresentationController? = null
        var presented = false
        var dismissing = false
        var result: ContactPickerResult? = null
    }

    override val capabilities = ContactPickerCapabilities(canPickContact = true)
    private var active: Request? = null
    private var disposed = false

    override fun launch() = onContactPickerMain {
        if (disposed || active != null) return@onContactPickerMain
        if (!canPresent()) {
            onResult(ContactPickerResult.Error("No available view controller for contact selection"))
            return@onContactPickerMain
        }

        val picker = CNContactPickerViewController()
        val request = Request(picker)
        request.delegate = object : NSObject(), CNContactPickerDelegateProtocol, UIAdaptivePresentationControllerDelegateProtocol {
            override fun presentationControllerDidDismiss(presentationController: UIPresentationController) {
                release(request, ContactPickerResult.Cancelled)
            }

            override fun contactPickerDidCancel(picker: CNContactPickerViewController) {
                finish(request, ContactPickerResult.Cancelled)
            }

            @ObjCSignatureOverride
            override fun contactPicker(picker: CNContactPickerViewController, didSelectContact: CNContact) {
                if (active !== request || request.result != null) return
                val result = try {
                    ContactPickerResult.Success(didSelectContact.toPickedContact())
                } catch (failure: Exception) {
                    ContactPickerResult.Error("Could not read the selected contact", failure)
                }
                finish(request, result)
            }
        }
        picker.delegate = request.delegate
        picker.modalInPresentation = true
        active = request
        present(picker) {
            if (active === request && !request.presented) completeAdmission(request)
        }
        if (active === request) {
            observeDismissal(request)
            scheduleCheck { checkPresentation(request) }
        }
    }

    private fun observeDismissal(request: Request) {
        val controller = request.picker.presentationController ?: return
        if (request.observedController === controller) return
        request.observedController?.delegate = null
        controller.delegate = request.delegate as UIAdaptivePresentationControllerDelegateProtocol
        request.observedController = controller
    }

    private fun completeAdmission(request: Request) {
        if (request.picker.presentingViewController == null || request.picker.viewIfLoaded?.window == null) {
            release(request, ContactPickerResult.Error("UIKit did not present the contact picker"))
            return
        }
        request.presented = true
        observeDismissal(request)
        dismissIfReady(request)
    }

    private fun checkPresentation(request: Request) {
        if (active !== request) return
        val picker = request.picker
        when {
            // UIKit may refuse presentation without calling its completion.
            !request.presented -> completeAdmission(request)
            // Programmatic dismissal need not notify the adaptive delegate.
            picker.presentingViewController == null && !picker.isBeingDismissed() ->
                release(request, ContactPickerResult.Cancelled)
        }
        if (active === request) scheduleCheck { checkPresentation(request) }
    }

    private fun release(request: Request, fallback: ContactPickerResult) {
        if (active !== request) return
        request.picker.delegate = null
        request.observedController?.delegate = null
        request.observedController = null
        request.delegate = null
        active = null
        if (!disposed) onResult(request.result ?: fallback)
    }

    private fun finish(request: Request, result: ContactPickerResult) {
        if (active !== request || request.result != null) return
        request.result = result
        dismissIfReady(request)
    }

    private fun dismissIfReady(request: Request) {
        if (!request.presented || request.dismissing || request.result == null) return
        request.dismissing = true
        val complete = { release(request, ContactPickerResult.Cancelled) }
        if (request.picker.presentingViewController == null) complete()
        else request.picker.dismissViewControllerAnimated(!disposed, complete)
    }

    fun dispose() = onContactPickerMain {
        disposed = true
        active?.let { finish(it, ContactPickerResult.Cancelled) }
    }
}

internal fun CNContact.toPickedContact(): PickedContact {
    val nameKeys = CNContactFormatter.descriptorForRequiredKeysForStyle(CNContactFormatterStyleFullName)
    return PickedContact(
        id = identifier,
        displayName = if (areKeysAvailable(listOf(nameKeys))) {
            CNContactFormatter.stringFromContact(this, CNContactFormatterStyleFullName)
        } else null,
        phoneNumbers = if (isKeyAvailable(CNContactPhoneNumbersKey)) {
            phoneNumbers.mapNotNull { ((it as? CNLabeledValue)?.value as? CNPhoneNumber)?.stringValue }.distinct()
        } else emptyList(),
        emails = if (isKeyAvailable(CNContactEmailAddressesKey)) {
            emailAddresses.mapNotNull {
                when (val value: Any? = (it as? CNLabeledValue)?.value) {
                    is String -> value
                    is NSString -> value.toString()
                    else -> null
                }
            }.distinct()
        } else emptyList(),
    )
}

private fun scheduleContactPickerCheck(action: () -> Unit) {
    dispatch_after(dispatch_time(DISPATCH_TIME_NOW, 2_000_000_000), dispatch_get_main_queue()) { action() }
}

private fun onContactPickerMain(action: () -> Unit) {
    if (NSThread.isMainThread) action() else dispatch_async(dispatch_get_main_queue()) { action() }
}
