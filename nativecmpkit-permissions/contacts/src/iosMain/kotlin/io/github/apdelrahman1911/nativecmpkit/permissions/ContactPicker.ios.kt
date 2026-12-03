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
import platform.UIKit.UIViewController
import platform.UIKit.modalInPresentation
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

@Composable
actual fun rememberContactPickerLauncher(onResult: (ContactPickerResult) -> Unit): ContactPickerLauncher {
    val presenter = LocalUIViewController.current
    val callback by rememberUpdatedState(onResult)
    val launcher = remember(presenter) { IosContactPickerLauncher(presenter) { callback(it) } }
    DisposableEffect(launcher) { onDispose { launcher.dispose() } }
    return launcher
}

internal class IosContactPickerLauncher(
    private val presenter: UIViewController,
    private val onResult: (ContactPickerResult) -> Unit,
) : ContactPickerLauncher {
    private class Request(val picker: CNContactPickerViewController) {
        var delegate: CNContactPickerDelegateProtocol? = null
        var presented = false
        var dismissing = false
        var result: ContactPickerResult? = null
    }

    override val capabilities = ContactPickerCapabilities(canPickContact = true)
    private var active: Request? = null
    private var disposed = false

    override fun launch() = onContactPickerMain {
        if (disposed || active != null) return@onContactPickerMain
        if (presenter.viewIfLoaded?.window == null || presenter.presentedViewController != null ||
            presenter.isBeingDismissed() || presenter.isBeingPresented()
        ) {
            onResult(ContactPickerResult.Error("No available view controller for contact selection"))
            return@onContactPickerMain
        }

        val picker = CNContactPickerViewController()
        val request = Request(picker)
        request.delegate = object : NSObject(), CNContactPickerDelegateProtocol {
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
        presenter.presentViewController(picker, animated = true) {
            request.presented = true
            dismissIfReady(request)
        }
    }

    private fun finish(request: Request, result: ContactPickerResult) {
        if (active !== request || request.result != null) return
        request.result = result
        dismissIfReady(request)
    }

    private fun dismissIfReady(request: Request) {
        if (!request.presented || request.dismissing || request.result == null) return
        request.dismissing = true
        request.picker.delegate = null
        request.delegate = null
        val release: () -> Unit = {
            if (active === request) {
                active = null
                if (!disposed) request.result?.let(onResult)
            }
        }
        if (request.picker.presentingViewController == null) release()
        else request.picker.dismissViewControllerAnimated(!disposed, release)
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

private fun onContactPickerMain(action: () -> Unit) {
    if (NSThread.isMainThread) action() else dispatch_async(dispatch_get_main_queue()) { action() }
}
