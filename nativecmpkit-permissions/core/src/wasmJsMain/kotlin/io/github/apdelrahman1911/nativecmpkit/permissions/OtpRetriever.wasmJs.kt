@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package io.github.apdelrahman1911.nativecmpkit.permissions

@JsFun("""() => globalThis.isSecureContext === true &&
    typeof globalThis.OTPCredential === 'function' &&
    typeof globalThis.AbortController === 'function' &&
    typeof navigator !== 'undefined' && !!navigator.credentials &&
    typeof navigator.credentials.get === 'function'""")
internal actual external fun webOtpAvailable(): Boolean

internal actual fun requestWebOtp(
    timeoutMillis: Int,
    complete: (status: String, code: String, domain: String) -> Unit,
): () -> Unit {
    val abort = startWebOtp(timeoutMillis, complete)
    return { abortWebOtp(abort) }
}

@JsFun("function(abort) { abort(); }")
private external fun abortWebOtp(abort: JsAny)

@JsFun("""(timeoutMillis, complete) => {
    const controller = new AbortController();
    let active = true;
    const finish = (status, code, domain) => {
        if (!active) return;
        active = false;
        clearTimeout(timer);
        complete(status, code, domain);
    };
    const timer = setTimeout(() => {
        controller.abort();
        finish('timeout', '', '');
    }, timeoutMillis);
    const getCredential = () => navigator.credentials.get({
        otp: { transport: ['sms'] },
        signal: controller.signal
    });
    Promise.resolve().then(() => active ? getCredential() : null).then(
        (credential) => {
            if (credential && typeof credential.code === 'string') {
                finish('success', credential.code, location.hostname);
            } else {
                finish('cancelled', '', '');
            }
        },
        (error) => {
            const name = error && error.name;
            if (name === 'AbortError' || name === 'NotAllowedError') finish('cancelled', '', '');
            else if (name === 'SecurityError' || name === 'NotSupportedError') finish('unsupported', '', '');
            else finish('error', '', '');
        }
    );
    return () => {
        if (!active) return;
        active = false;
        clearTimeout(timer);
        controller.abort();
    };
}""")
private external fun startWebOtp(
    timeoutMillis: Int,
    complete: (status: String, code: String, domain: String) -> Unit,
): JsAny
