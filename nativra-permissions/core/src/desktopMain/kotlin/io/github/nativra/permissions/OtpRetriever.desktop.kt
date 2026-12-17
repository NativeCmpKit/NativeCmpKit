package io.github.nativra.permissions

import androidx.compose.runtime.Composable

@Composable
actual fun rememberOtpRetrieverLauncher(onResult: (OtpRetrievalResult) -> Unit): OtpRetrieverLauncher =
    rememberUnsupportedOtpRetriever(OtpAutofill.None, "SMS retrieval is unavailable on desktop", onResult)
