@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.apdelrahman1911.nativecmpkit.permissions

import androidx.compose.runtime.Composable
import platform.UIKit.UITextContentTypeOneTimeCode
import platform.UIKit.UITextField

/** Marks this text field for iOS keyboard one-time code suggestions. */
fun UITextField.enableOneTimeCodeAutofill() {
    textContentType = UITextContentTypeOneTimeCode
}

@Composable
actual fun rememberOtpRetrieverLauncher(onResult: (OtpRetrievalResult) -> Unit): OtpRetrieverLauncher =
    rememberUnsupportedOtpRetriever(
        OtpAutofill.IosKeyboardOneTimeCode,
        "iOS provides one-time code suggestions through the keyboard",
        onResult,
    )
