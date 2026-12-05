// SPDX-License-Identifier: Apache-2.0
// Test-only observer. Never shipped in the picker library; all windows are PID/title scoped.
#include <jni.h>
#include <windows.h>
#include <wchar.h>
#include <stdlib.h>
#include <string.h>
#define JNI_NAME(name) Java_io_github_apdelrahman1911_nativecmpkit_picker_platform_PickerWindowWitness_##name
struct Search { const wchar_t *title; HWND owner; HWND dialog; };
static BOOL CALLBACK find_owner(HWND window, LPARAM context) {
    struct Search *s = (struct Search *)context;
    DWORD pid = 0; GetWindowThreadProcessId(window, &pid);
    wchar_t title[512]; GetWindowTextW(window, title, 512);
    if (pid == GetCurrentProcessId() && wcscmp(title, s->title) == 0) s->owner = window;
    return TRUE;
}
static BOOL CALLBACK find_dialog(HWND window, LPARAM context) {
    struct Search *s = (struct Search *)context;
    DWORD pid = 0; GetWindowThreadProcessId(window, &pid);
    wchar_t cls[64]; GetClassNameW(window, cls, 64);
    if (pid == GetCurrentProcessId() && IsWindowVisible(window) &&
        GetWindow(window, GW_OWNER) == s->owner && wcscmp(cls, L"#32770") == 0) s->dialog = window;
    return TRUE;
}
JNIEXPORT void JNICALL JNI_NAME(install)(JNIEnv *env, jclass cls, jstring title) { }
JNIEXPORT void JNICALL JNI_NAME(reset)(JNIEnv *env, jclass cls) { }
JNIEXPORT jint JNICALL JNI_NAME(snapshot)(JNIEnv *env, jclass cls, jstring title, jstring filters, jboolean cancel) {
    jsize length = (*env)->GetStringLength(env, title);
    const jchar *chars = (*env)->GetStringChars(env, title, NULL);
    if (!chars) return 0;
    wchar_t *copy = calloc((size_t)length + 1, sizeof(wchar_t));
    if (!copy) { (*env)->ReleaseStringChars(env, title, chars); return 0; }
    memcpy(copy, chars, (size_t)length * sizeof(jchar));
    (*env)->ReleaseStringChars(env, title, chars);
    struct Search search = {copy, NULL, NULL};
    EnumWindows(find_owner, (LPARAM)&search);
    if (search.owner) EnumWindows(find_dialog, (LPARAM)&search);
    int flags = 0;
    if (search.owner && IsWindowVisible(search.owner)) flags |= 1;
    if (search.dialog) flags |= 2;
    if (search.owner && GetForegroundWindow() == search.owner) flags |= 4;
    if (cancel && search.dialog) PostMessageW(search.dialog, WM_COMMAND, IDCANCEL, 0);
    free(copy);
    return flags;
}
