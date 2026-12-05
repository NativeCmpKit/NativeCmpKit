// SPDX-License-Identifier: Apache-2.0
// Test-only AppKit observation of the real production panel and its completion callback.
#import <AppKit/AppKit.h>
#import <objc/runtime.h>
#import <jni.h>
#include <stdatomic.h>
#define JNI_NAME(name) Java_io_github_apdelrahman1911_nativecmpkit_picker_platform_PickerWindowWitness_##name
static NSString *ownedTitle;
static IMP originalBegin;
static atomic_int observed;
static NSString *string(JNIEnv *env, jstring value) {
    if (!value) return nil;
    const jchar *chars = (*env)->GetStringChars(env, value, NULL);
    if (!chars) return nil;
    NSString *result = [[NSString alloc] initWithCharacters:chars length:(NSUInteger)(*env)->GetStringLength(env, value)];
    (*env)->ReleaseStringChars(env, value, chars);
    return result;
}
static void begin(id panel, SEL selector, NSWindow *owner, void (^completion)(NSModalResponse)) {
    BOOL matches = [owner.title isEqualToString:ownedTitle];
    if (matches) atomic_fetch_or(&observed, NSThread.isMainThread ? 8 : 64);
    void (^wrapped)(NSModalResponse) = ^(NSModalResponse response) {
        if (matches) atomic_fetch_or(&observed, NSThread.isMainThread ? 16 : 64);
        completion(response);
    };
    ((void (*)(id, SEL, NSWindow *, void (^)(NSModalResponse)))originalBegin)(panel, selector, owner, wrapped);
}
JNIEXPORT void JNICALL JNI_NAME(install)(JNIEnv *env, jclass cls, jstring title) {
    NSString *value = string(env, title);
    dispatch_sync(dispatch_get_main_queue(), ^{
        NSCAssert(originalBegin == NULL, @"Only one owned picker witness may be installed");
        ownedTitle = value;
        atomic_store(&observed, 0);
        Method method = class_getInstanceMethod(NSSavePanel.class, @selector(beginSheetModalForWindow:completionHandler:));
        originalBegin = method_setImplementation(method, (IMP)begin);
    });
}
JNIEXPORT void JNICALL JNI_NAME(reset)(JNIEnv *env, jclass cls) {
    dispatch_sync(dispatch_get_main_queue(), ^{
        if (originalBegin) method_setImplementation(class_getInstanceMethod(NSSavePanel.class,
            @selector(beginSheetModalForWindow:completionHandler:)), originalBegin);
        originalBegin = NULL;
        ownedTitle = nil;
    });
}
JNIEXPORT jint JNICALL JNI_NAME(snapshot)(JNIEnv *env, jclass cls, jstring title, jstring filters, jboolean cancel) {
    NSString *name = string(env, title);
    NSString *expected = string(env, filters);
    __block int flags = 0;
    dispatch_sync(dispatch_get_main_queue(), ^{
        NSCAssert(NSThread.isMainThread, @"AppKit witness must run on main");
        for (NSWindow *window in NSApp.windows) {
            if (![window.title isEqualToString:name]) continue;
            if (window.visible) flags |= 1;
            if (window.keyWindow) flags |= 4;
            NSWindow *sheet = window.attachedSheet;
            if ([sheet isKindOfClass:NSOpenPanel.class] && sheet.visible) {
                flags |= 2;
                NSOpenPanel *panel = (NSOpenPanel *)sheet;
#pragma clang diagnostic push
#pragma clang diagnostic ignored "-Wdeprecated-declarations"
                NSSet *actual = [NSSet setWithArray:panel.allowedFileTypes ?: @[]];
#pragma clang diagnostic pop
                if ([actual isEqualToSet:[NSSet setWithArray:[expected componentsSeparatedByString:@","]]] && !panel.allowsOtherFileTypes) flags |= 32;
                if (cancel) [panel cancel:nil];
            }
        }
        flags |= atomic_load(&observed);
    });
    return flags;
}
