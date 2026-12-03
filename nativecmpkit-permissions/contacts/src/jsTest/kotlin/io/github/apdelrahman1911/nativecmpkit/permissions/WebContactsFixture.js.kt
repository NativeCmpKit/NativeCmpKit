package io.github.apdelrahman1911.nativecmpkit.permissions

internal actual fun installWebContactsFixture(mode: Boolean): () -> Unit = js("""
    (function() {
    var contacts = Object.getOwnPropertyDescriptor(navigator, 'contacts');
    Object.defineProperty(navigator, 'contacts', {
        configurable: true,
        value: mode ? { select: function() { throw new Error('Picker must not run'); } } : undefined
    });
    return function() {
        if (contacts) Object.defineProperty(navigator, 'contacts', contacts);
        else delete navigator.contacts;
    };
    })()
""")
