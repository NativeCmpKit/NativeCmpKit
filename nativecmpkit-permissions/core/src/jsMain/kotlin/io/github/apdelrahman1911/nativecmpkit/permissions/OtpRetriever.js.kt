package io.github.apdelrahman1911.nativecmpkit.permissions

internal actual fun webOtpAvailable(): Boolean = js("""
    globalThis.isSecureContext === true &&
    typeof globalThis.OTPCredential === 'function' &&
    typeof globalThis.AbortController === 'function' &&
    typeof navigator !== 'undefined' && !!navigator.credentials &&
    typeof navigator.credentials.get === 'function'
""")

internal actual fun requestWebOtp(
    timeoutMillis: Int,
    complete: (status: String, code: String, domain: String) -> Unit,
): () -> Unit = js("""
    (function() {
    var controller = new AbortController();
    var active = true;
    var finish = function(status, code, domain) {
        if (!active) return;
        active = false;
        clearTimeout(timer);
        complete(status, code, domain);
    };
    var timer = setTimeout(function() {
        controller.abort();
        finish('timeout', '', '');
    }, timeoutMillis);
    Promise.resolve().then(function() {
        if (!active) return null;
        return navigator.credentials.get({ otp: { transport: ['sms'] }, signal: controller.signal });
    }).then(
        function(credential) {
            if (credential && typeof credential.code === 'string') {
                finish('success', credential.code, location.hostname);
            } else {
                finish('cancelled', '', '');
            }
        },
        function(error) {
            var name = error && error.name;
            if (name === 'AbortError' || name === 'NotAllowedError') finish('cancelled', '', '');
            else if (name === 'SecurityError' || name === 'NotSupportedError') finish('unsupported', '', '');
            else finish('error', '', '');
        }
    );
    return function() {
        if (!active) return;
        active = false;
        clearTimeout(timer);
        controller.abort();
    };
    })()
""")
