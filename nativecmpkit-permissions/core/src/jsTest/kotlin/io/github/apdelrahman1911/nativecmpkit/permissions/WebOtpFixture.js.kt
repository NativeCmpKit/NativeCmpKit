package io.github.apdelrahman1911.nativecmpkit.permissions

internal actual fun installWebOtpFixture(mode: String): () -> Unit = js("""
    (function() {
    var secure = Object.getOwnPropertyDescriptor(globalThis, 'isSecureContext');
    var credential = Object.getOwnPropertyDescriptor(globalThis, 'OTPCredential');
    var get = Object.getOwnPropertyDescriptor(navigator.credentials, 'get');
    Object.defineProperty(globalThis, 'isSecureContext', { configurable: true, value: true });
    Object.defineProperty(globalThis, 'OTPCredential', {
        configurable: true, value: mode === 'missing' ? undefined : function() {}
    });
    Object.defineProperty(navigator.credentials, 'get', {
        configurable: true,
        value: function(options) {
            if (options.otp.transport.join() !== 'sms' || !options.signal) {
                return Promise.reject(new Error('Incorrect WebOTP options'));
            }
            if (mode === 'success') return Promise.resolve({ code: '004321' });
            if (mode === 'denied') return Promise.reject(new DOMException('Fixture', 'NotAllowedError'));
            return new Promise(function(resolve, reject) {
                options.signal.addEventListener('abort', function() {
                    reject(new DOMException('Fixture', 'AbortError'));
                });
            });
        }
    });
    return function() {
        if (secure) Object.defineProperty(globalThis, 'isSecureContext', secure);
        else delete globalThis.isSecureContext;
        if (credential) Object.defineProperty(globalThis, 'OTPCredential', credential);
        else delete globalThis.OTPCredential;
        if (get) Object.defineProperty(navigator.credentials, 'get', get);
        else delete navigator.credentials.get;
    };
    })()
""")
