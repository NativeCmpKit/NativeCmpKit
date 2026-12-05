// SPDX-License-Identifier: Apache-2.0
// Controlled real Objective-C delegate inputs. NEVER perform a sharing service or open a recipient.
#import <AppKit/AppKit.h>
#import <objc/runtime.h>
#import <jni.h>
#include <stdatomic.h>
#define JNI_NAME(name) Java_io_github_apdelrahman1911_nativecmpkit_share_AppKitShareWitness_##name
static NSString *ownedTitle;
static IMP originalShow;
static NSSharingServicePicker *picker;
static id<NSSharingServicePickerDelegate> pickerDelegate;
static NSSharingService *service;
static id<NSSharingServiceDelegate> serviceDelegate;
static atomic_int threadViolations;
static NSString *string(JNIEnv *env, jstring value) {
    if (!value) return nil;
    const jchar *chars = (*env)->GetStringChars(env, value, NULL);
    if (!chars) return nil;
    NSString *result = [[NSString alloc] initWithCharacters:chars length:(NSUInteger)(*env)->GetStringLength(env, value)];
    (*env)->ReleaseStringChars(env, value, chars);
    return result;
}
static void show(id receiver, SEL selector, NSRect rect, NSView *view, NSRectEdge edge) {
    if (!NSThread.isMainThread) atomic_fetch_add(&threadViolations, 1);
    if ([view.window.title isEqualToString:ownedTitle]) {
        NSCAssert(picker == nil, @"The witness cannot replace an outstanding owned picker");
        picker = receiver;
        pickerDelegate = picker.delegate;
    }
    ((void (*)(id, SEL, NSRect, NSView *, NSRectEdge))originalShow)(receiver, selector, rect, view, edge);
}
JNIEXPORT void JNICALL JNI_NAME(install)(JNIEnv *env, jclass cls, jstring title) {
    NSString *value = string(env, title);
    dispatch_sync(dispatch_get_main_queue(), ^{
        NSCAssert(originalShow == NULL, @"Only one share witness may be installed");
        ownedTitle = value;
        atomic_store(&threadViolations, 0);
        originalShow = method_setImplementation(class_getInstanceMethod(NSSharingServicePicker.class,
            @selector(showRelativeToRect:ofView:preferredEdge:)), (IMP)show);
    });
}
JNIEXPORT jboolean JNICALL JNI_NAME(captured)(JNIEnv *env, jclass cls) {
    __block BOOL ready = NO;
    dispatch_sync(dispatch_get_main_queue(), ^{ ready = picker != nil && pickerDelegate != nil && atomic_load(&threadViolations) == 0; });
    return ready;
}
JNIEXPORT jboolean JNICALL JNI_NAME(select)(JNIEnv *env, jclass cls, jstring subject) {
    NSString *expected = string(env, subject);
    __block BOOL valid = NO;
    dispatch_sync(dispatch_get_main_queue(), ^{
        NSCAssert(NSThread.isMainThread, @"Selected-service callback must be on main");
        if (!picker || !pickerDelegate) return;
        service = [NSSharingService sharingServiceNamed:NSSharingServiceNameComposeEmail];
        if (!service) return;
        serviceDelegate = [pickerDelegate sharingServicePicker:picker delegateForSharingService:service];
        service.delegate = serviceDelegate;
        [pickerDelegate sharingServicePicker:picker didChooseSharingService:service];
        valid = serviceDelegate != nil && (expected ? [service.subject isEqualToString:expected] : service.subject == nil);
        // Selection is a controlled callback on a real service object, not user selection or delivery.
    });
    return valid;
}
JNIEXPORT void JNICALL JNI_NAME(terminal)(JNIEnv *env, jclass cls, jint mode) {
    dispatch_sync(dispatch_get_main_queue(), ^{
        NSCAssert(NSThread.isMainThread, @"Terminal callback must be on main");
        if (mode == 0) [pickerDelegate sharingServicePicker:picker didChooseSharingService:nil];
        else {
            NSCAssert(service != nil && serviceDelegate != nil, @"Select the owned native service first");
            NSError *error = [NSError errorWithDomain:NSCocoaErrorDomain code:(mode == 1 ? NSUserCancelledError : NSFileReadUnknownError) userInfo:nil];
            [serviceDelegate sharingService:service didFailToShareItems:@[] error:error];
        }
    });
}
JNIEXPORT jboolean JNICALL JNI_NAME(detached)(JNIEnv *env, jclass cls) {
    __block BOOL released = NO;
    dispatch_sync(dispatch_get_main_queue(), ^{
        released = picker != nil && picker.delegate == nil && (!service || service.delegate == nil) && atomic_load(&threadViolations) == 0;
    });
    return released;
}
JNIEXPORT void JNICALL JNI_NAME(reset)(JNIEnv *env, jclass cls) {
    dispatch_sync(dispatch_get_main_queue(), ^{
        if (originalShow) method_setImplementation(class_getInstanceMethod(NSSharingServicePicker.class,
            @selector(showRelativeToRect:ofView:preferredEdge:)), originalShow);
        originalShow = NULL;
        serviceDelegate = nil; pickerDelegate = nil; service = nil; picker = nil; ownedTitle = nil;
    });
}
