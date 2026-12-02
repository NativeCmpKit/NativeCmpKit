@file:OptIn(ExperimentalWasmJsInterop::class)

package io.github.apdelrahman1911.nativecmpkit.picker

internal actual class SavePickerFixture actual constructor(mode: String) {
    private val token = createFixture(mode)
    actual val aborts: Int get() = fixtureAborts(token)
    actual val dialogCalls: Int get() = fixtureCount(token, "dialogCalls")
    actual val downloadClicks: Int get() = fixtureCount(token, "downloadClicks")
    actual val revocations: Int get() = fixtureCount(token, "revocations")
    actual fun completeWrite() { finishFixtureWrite(token) }
    actual fun close() { closeFixture(token) }
}

private fun fixtureCount(token: JsAny, property: String): Int = js("token[property]()")
private fun fixtureAborts(token: JsAny): Int = js("token.aborts()")
private fun finishFixtureWrite(token: JsAny): Unit = js("{ token.completeWrite(); }")
private fun closeFixture(token: JsAny): Unit = js("{ token.close(); }")
private fun createFixture(mode: String): JsAny = js(
    """{
var previous = Object.getOwnPropertyDescriptor(window, 'showSaveFilePicker');
var previousSecure = Object.getOwnPropertyDescriptor(window, 'isSecureContext');
var previousClick = HTMLAnchorElement.prototype.click;
var previousAnchorCreate = document.createElement;
var previousAnchorCreateDescriptor = Object.getOwnPropertyDescriptor(document, 'createElement');
var previousUrlCreate = URL.createObjectURL;
var previousRevoke = URL.revokeObjectURL;
var aborts = 0, dialogCalls = 0, downloadClicks = 0, revocations = 0;
var completeWrite = null;
var fallback = ['unsupported', 'insecure', 'anchor-failure', 'url-failure', 'click-failure'].includes(mode);
Object.defineProperty(window, 'isSecureContext', { configurable: true, value: mode !== 'insecure' });
var observeDownload = fallback || mode === 'activation-failure';
if (observeDownload) {
    HTMLAnchorElement.prototype.click = function () {
        downloadClicks++;
        if (mode === 'click-failure') throw new DOMException('Download click failed', 'InvalidStateError');
    };
}
if (fallback) {
    document.createElement = function (name) {
        if (mode === 'anchor-failure' && name === 'a') throw new DOMException('Anchor unavailable', 'InvalidStateError');
        return previousAnchorCreate.apply(this, arguments);
    };
    URL.createObjectURL = function (blob) {
        if (mode === 'url-failure') throw new DOMException('URL unavailable', 'InvalidStateError');
        return previousUrlCreate.call(this, blob);
    };
    URL.revokeObjectURL = function (url) { revocations++; return previousRevoke.call(this, url); };
}
window.showSaveFilePicker = mode === 'insecure' || !fallback ? function () {
    dialogCalls++;
    if (mode === 'activation-failure') throw new DOMException('No transient activation', 'SecurityError');
    if (mode === 'cancel') return Promise.reject(new DOMException('Cancelled', 'AbortError'));
    if (mode === 'picker-failure') return Promise.reject(new DOMException('Permission refused', 'SecurityError'));
    return Promise.resolve({
        createWritable: function () {
            if (mode === 'sync-create-failure') throw new Error('Synchronous createWritable failure');
            return Promise.resolve({
                write: function () {
                    if (mode === 'write-failure') return Promise.reject(new Error('Write failure'));
                    if (mode === 'pending-write') return new Promise(function (resolve) { completeWrite = resolve; });
                    return Promise.resolve();
                },
                close: function () { return Promise.resolve(); },
                abort: function () { aborts++; return Promise.resolve(); }
            });
        },
        getFile: function () { return Promise.resolve(new File(['written'], 'fixture.txt')); }
    });
} : undefined;
return {
    dialogCalls: function () { return dialogCalls; },
    downloadClicks: function () { return downloadClicks; },
    revocations: function () { return revocations; },
    aborts: function () { return aborts; },
    completeWrite: function () { if (completeWrite) completeWrite(); },
    close: function () {
        if (previous) Object.defineProperty(window, 'showSaveFilePicker', previous);
        else delete window.showSaveFilePicker;
        if (previousSecure) Object.defineProperty(window, 'isSecureContext', previousSecure);
        else delete window.isSecureContext;
        if (observeDownload) HTMLAnchorElement.prototype.click = previousClick;
        if (fallback) {
            if (previousAnchorCreateDescriptor) Object.defineProperty(document, 'createElement', previousAnchorCreateDescriptor);
            else delete document.createElement;
            URL.createObjectURL = previousUrlCreate;
            URL.revokeObjectURL = previousRevoke;
        }
    }
};
}""",
)
