@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package io.github.apdelrahman1911.nativecmpkit.permissions

internal actual fun installWebContactsFixture(mode: Boolean): () -> Unit {
    val restore = installFixture(mode)
    return { restoreFixture(restore) }
}

@JsFun("""function(mode) {
    var contacts = Object.getOwnPropertyDescriptor(navigator, 'contacts');
    Object.defineProperty(navigator, 'contacts', {
        configurable: true,
        value: mode ? { select: function() { throw new Error('Picker must not run'); } } : undefined
    });
    return function() {
        if (contacts) Object.defineProperty(navigator, 'contacts', contacts);
        else delete navigator.contacts;
    };
}""")
private external fun installFixture(mode: Boolean): JsAny

@JsFun("function(restore) { restore(); }")
private external fun restoreFixture(restore: JsAny)
