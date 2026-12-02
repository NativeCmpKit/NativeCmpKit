//! Real AppKit owners and production registry/dispatch/cleanup. Terminal service inputs are
//! deliberately controlled Objective-C messages, NOT user delivery or an external recipient.
use super::*;
use crate::{begin_share, cancel_share};
use block2::RcBlock;
use objc2::rc::Weak;
use objc2::MainThreadOnly;
use objc2_app_kit::{
    NSApplicationActivationPolicy, NSBackingStoreType, NSEventMask, NSRunningApplication,
    NSWindowStyleMask, NSWorkspace, NSWorkspaceOpenConfiguration,
};
use objc2_foundation::{NSBundle, NSDate, NSDefaultRunLoopMode, NSError, NSRunLoop, NSTimer};
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::ptr::NonNull;
use std::sync::atomic::{AtomicBool, AtomicU8, Ordering as AtomicOrdering};
use std::time::{Duration, Instant};

const SUBJECT: &str = "NativeCmpKit controlled AppKit lifecycle subject; no recipient is opened";
static CONTROL_FAILED: AtomicBool = AtomicBool::new(false);
const FINITE: &[(&str, fn())] = &[
    ("cancel_before_dispatch", cancel_before_dispatch),
    ("no_key_window", no_key_window),
    ("missing_content_view", missing_content_view),
    ("real_picker_cancel", real_picker_cancel),
    ("controlled_picker_dismissal", controlled_picker_dismissal),
    (
        "controlled_success_duplicate_late",
        controlled_success_duplicate_late,
    ),
    ("controlled_service_failure", controlled_service_failure),
    ("bounded_concurrent_requests", bounded_concurrent_requests),
];

struct Witness {
    delegate: Weak<AnyObject>,
    completion: std::sync::Weak<Completion>,
}
thread_local! {
    static OWNED_IDS: RefCell<Vec<i64>> = const { RefCell::new(Vec::new()) };
    static WITNESSES: RefCell<Vec<Witness>> = const { RefCell::new(Vec::new()) };
    // Only the controlled late-message case adds this intentional extra reference.
    static LATE_DELEGATE: RefCell<Option<Retained<AnyObject>>> = const { RefCell::new(None) };
    static HELD_SERVICE: RefCell<Option<Retained<NSSharingService>>> = const { RefCell::new(None) };
    static TEST_WINDOW: RefCell<Option<Retained<NSWindow>>> = const { RefCell::new(None) };
}

fn data() -> ShareData {
    ShareData {
        text: Some("NativeCmpKit lifecycle verification; disposable process only".into()),
        url: None,
        paths: Vec::new(),
        subject: Some(SUBJECT.into()),
    }
}

fn begin() -> i64 {
    let id = begin_share(data(), 0);
    assert!(id > 0, "The actual native operation must be admitted");
    OWNED_IDS.with(|ids| ids.borrow_mut().push(id));
    id
}

fn pump_until(reason: &str, mut condition: impl FnMut() -> bool) {
    let app = NSApplication::sharedApplication(MainThreadMarker::new().unwrap());
    let deadline = Instant::now() + Duration::from_secs(10);
    while !condition() {
        assert!(Instant::now() < deadline, "{reason}");
        autoreleasepool(|_| {
            let next = app.nextEventMatchingMask_untilDate_inMode_dequeue(
                NSEventMask::Any,
                Some(&NSDate::dateWithTimeIntervalSinceNow(0.005)),
                unsafe { NSDefaultRunLoopMode },
                true,
            );
            if let Some(event) = next {
                app.sendEvent(&event);
            }
        });
    }
}

fn drain_main() {
    let reached = Arc::new(AtomicBool::new(false));
    let marker = reached.clone();
    dispatch_main(0, move || marker.store(true, AtomicOrdering::Release));
    pump_until("Queued Main cleanup did not complete", || {
        reached.load(AtomicOrdering::Acquire)
    });
}

fn dispatch_control(id: i64, action: impl FnOnce() + Send + 'static) {
    dispatch_main(id, move || {
        if let Err(error) = catch_unwind(AssertUnwindSafe(action)) {
            // Production catches dispatched Rust panics. Keep an independent failed-control
            // witness so cleanup/result consumption cannot turn a native assertion into green.
            CONTROL_FAILED.store(true, AtomicOrdering::Release);
            std::panic::resume_unwind(error);
        }
    });
}

fn assert_released() {
    drain_main();
    pump_until(
        "An actual Objective-C delegate or Rust completion still has a strong owner",
        || {
            WITNESSES.with(|witnesses| {
                witnesses
                    .borrow()
                    .iter()
                    .all(|w| w.delegate.load().is_none() && w.completion.upgrade().is_none())
            })
        },
    );
    assert_eq!(0, live_count(), "Main-owned picker table is not empty");
    assert_eq!(0, registry().len(), "Native registry references remain");
}

fn capture_witness(id: i64) {
    assert!(MainThreadMarker::new().is_some());
    UI_OPERATIONS.with(|operations| {
        let operations = operations.borrow();
        let operation = operations.get(&id).expect("The real picker must exist");
        assert!(
            operation.picker.delegate().is_some(),
            "Production delegate was not installed"
        );
        WITNESSES.with(|witnesses| {
            witnesses.borrow_mut().push(Witness {
                delegate: Weak::from_retained(&operation.delegate),
                completion: Arc::downgrade(&operation._completion),
            })
        });
    });
}

/// Observe only the atomic live count off Main. The returned task dereferences AppKit owners
/// on Main exclusively. An outer process timeout remains required if a native call stalls.
fn when_live(id: i64, action: fn(i64)) -> std::thread::JoinHandle<()> {
    std::thread::spawn(move || {
        let deadline = Instant::now() + Duration::from_secs(10);
        while live_count() != 1 {
            assert!(
                Instant::now() < deadline,
                "Actual native picker never became live"
            );
            std::thread::sleep(Duration::from_millis(2));
        }
        dispatch_control(id, move || {
            capture_witness(id);
            action(id);
        });
    })
}

fn wait_result(id: i64, expected: i32) {
    let mut actual = super::super::operation::PENDING;
    pump_until("Native operation never became terminal", || {
        actual = registry().take(id);
        actual != super::super::operation::PENDING
    });
    assert_eq!(expected, actual);
    assert_eq!(
        UNAVAILABLE,
        registry().take(id),
        "A consumed result cannot be delivered twice"
    );
}

fn with_window(body: impl FnOnce(&NSWindow)) {
    let main = MainThreadMarker::new().expect("Actual process Main is required");
    let app = NSApplication::sharedApplication(main);
    let window = unsafe {
        NSWindow::initWithContentRect_styleMask_backing_defer(
            NSWindow::alloc(main),
            NSRect::new(NSPoint::new(120.0, 120.0), NSSize::new(360.0, 160.0)),
            NSWindowStyleMask::Titled | NSWindowStyleMask::Closable,
            NSBackingStoreType::Buffered,
            false,
        )
    };
    unsafe { window.setReleasedWhenClosed(false) };
    window.setTitle(&NSString::from_str(
        "NativeCmpKit disposable share lifecycle test",
    ));
    window.makeKeyAndOrderFront(None);
    TEST_WINDOW.with(|owned| *owned.borrow_mut() = Some(window.clone()));
    // AppKit may defer key status until activation of the process with its window present.
    app.activate();
    let mut requested_key = false;
    pump_until("Owned AppKit window did not become key", || {
        if app.isActive() && !requested_key && !window.isKeyWindow() {
            requested_key = true;
            window.makeKeyWindow();
        }
        window.isKeyWindow()
    });
    body(&window);
    window.orderOut(None);
    window.close();
    TEST_WINDOW.with(|owned| owned.borrow_mut().take());
    drain_main();
}

fn parent_attachment_and_visibility() {
    with_window(|window| {
        let main = MainThreadMarker::new().unwrap();
        let parent = ParentWindowLease::acquire(main, 0).expect("Visible window must be retained");
        assert!(parent.is_valid());
        window.orderOut(None);
        assert!(!parent.is_valid());
        window.makeKeyAndOrderFront(None);
        window.setContentView(None);
        assert!(!parent.is_valid());
        assert!(parent.view.window().is_none());
    });
}

fn parent_close_racing_cancellation() {
    for cancel in [false, true] {
        with_window(|_| {
            fn close_parent() {
                let window = TEST_WINDOW.with(|window| window.borrow().as_ref().unwrap().clone());
                window.close();
            }
            let id = begin();
            let control = if cancel {
                when_live(id, |id| {
                    close_parent();
                    cancel_share(id);
                })
            } else {
                when_live(id, |_| close_parent())
            };
            if cancel {
                // Wait for actual cleanup. A removed registry entry alone is insufficient.
                pump_until("Parent close failed to release the AppKit anchor", || {
                    live_count() == 0
                        && registry().len() == 0
                        && WITNESSES.with(|witnesses| !witnesses.borrow().is_empty())
                });
            } else {
                wait_result(id, DISMISSED);
            }
            control.join().unwrap();
            assert_released();
        });
    }
}

fn cancel_before_dispatch() {
    let id = begin();
    assert_eq!(1, registry().len());
    assert_eq!(0, live_count()); // No Main run-loop service occurred between begin/cancel.
    cancel_share(id);
    assert_eq!(0, registry().len());
    assert_eq!(
        -1,
        begin_share(data(), 0),
        "Cancellation must retain admission until Main acknowledges cleanup"
    );
    drain_main();
    assert_released();
}

fn no_key_window() {
    let main = MainThreadMarker::new().unwrap();
    assert!(NSApplication::sharedApplication(main).keyWindow().is_none());
    let id = begin();
    wait_result(id, UNAVAILABLE);
    assert_released();
}

fn missing_content_view() {
    with_window(|window| {
        let original = window
            .contentView()
            .expect("Owned window needs its original content view");
        window.setContentView(None);
        assert!(
            window.contentView().is_none(),
            "The real nil-content-view precondition did not hold"
        );
        let id = begin();
        wait_result(id, UNAVAILABLE);
        window.setContentView(Some(&original));
        assert_released();
    });
}

fn real_picker_cancel() {
    with_window(|_| {
        for _ in 0..4 {
            let id = begin();
            let observer = when_live(id, |id| {
                assert_eq!(
                    -1,
                    begin_share(data(), 0),
                    "Live native UI must remain single-flight"
                );
                cancel_share(id);
            });
            pump_until(
                "Actual picker cancellation did not release Main ownership",
                || live_count() == 0 && registry().len() == 0,
            );
            observer.join().expect("Native observer failed");
            assert_released();
            cancel_share(id); // Duplicate cleanup schedules no second owner release.
            drain_main();
            assert_released();
        }
    });
}

fn controlled_success_duplicate_late() {
    with_window(|_| {
        let old = begin();
        let observer = when_live(old, |id| {
            let delegate =
                UI_OPERATIONS.with(|operations| operations.borrow()[&id].delegate.clone());
            LATE_DELEGATE.with(|held| *held.borrow_mut() = Some(delegate.clone()));
            let _: () = unsafe {
                msg_send![&*delegate, sharingService: std::ptr::null::<AnyObject>(), didShareItems: std::ptr::null::<AnyObject>()]
            };
            let _: () = unsafe {
                msg_send![&*delegate, sharingService: std::ptr::null::<AnyObject>(), didFailToShareItems: std::ptr::null::<AnyObject>(), error: std::ptr::null::<AnyObject>()]
            };
        });
        wait_result(old, SUCCESS);
        observer.join().expect("Native observer failed");
        drain_main();
        assert_eq!(0, live_count());

        let new = begin();
        let observer = when_live(new, |id| {
            LATE_DELEGATE.with(|held| {
                let held = held.borrow();
                let delegate = held.as_ref().expect("Controlled late receiver must be safely retained");
                let _: () = unsafe { msg_send![&**delegate, sharingServicePicker: std::ptr::null::<AnyObject>(), didChooseSharingService: std::ptr::null::<AnyObject>()] };
                let _: () = unsafe { msg_send![&**delegate, sharingService: std::ptr::null::<AnyObject>(), didShareItems: std::ptr::null::<AnyObject>()] };
            });
            // FIFO: verify old cleanup tasks have run before cancelling the new operation.
            dispatch_control(id, move || {
                assert_eq!(
                    1,
                    live_count(),
                    "Late old callback removed the new actual picker"
                );
                assert_eq!(
                    -1,
                    begin_share(data(), 0),
                    "Late old callback reopened native admission"
                );
                LATE_DELEGATE.with(|held| held.borrow_mut().take());
                cancel_share(id);
            });
        });
        pump_until("Late-callback case did not clean its replacement", || {
            live_count() == 0 && registry().len() == 0
        });
        observer.join().expect("Native observer failed");
        assert_released();
    });
}

fn controlled_picker_dismissal() {
    with_window(|_| {
        let id = begin();
        let observer = when_live(id, |id| {
            let delegate =
                UI_OPERATIONS.with(|operations| operations.borrow()[&id].delegate.clone());
            let _: () = unsafe {
                msg_send![&*delegate, sharingServicePicker: std::ptr::null::<AnyObject>(), didChooseSharingService: std::ptr::null::<AnyObject>()]
            };
        });
        wait_result(id, DISMISSED);
        observer.join().expect("Native observer failed");
        assert_released();
    });
}

fn controlled_service_failure() {
    with_window(|_| {
        let id = begin();
        let observer = when_live(id, |id| {
            // A real OS service object is retained, but never performWithItems/opened. This
            // verifies the real delegate/subject contract, not Mail installation or delivery.
            let service = unsafe {
                NSSharingService::sharingServiceNamed(
                    objc2_app_kit::NSSharingServiceNameComposeEmail,
                )
            }
            .expect("The real native Mail service object is unavailable");
            let (delegate, picker) = UI_OPERATIONS.with(|operations| {
                let operations = operations.borrow();
                (
                    operations[&id].delegate.clone(),
                    operations[&id].picker.clone(),
                )
            });
            let returned: *const AnyObject = unsafe {
                msg_send![&*delegate, sharingServicePicker: &*picker, delegateForSharingService: &*service]
            };
            assert_eq!(Retained::as_ptr(&delegate), returned);
            assert_eq!(
                SUBJECT,
                service
                    .subject()
                    .expect("Subject was discarded")
                    .to_string()
            );
            let _: () = unsafe { msg_send![&*service, setDelegate: &*delegate] };
            HELD_SERVICE.with(|held| *held.borrow_mut() = Some(service.clone()));
            let _: () = unsafe {
                msg_send![&*delegate, sharingService: &*service, didFailToShareItems: std::ptr::null::<AnyObject>(), error: std::ptr::null::<AnyObject>()]
            };
            // Deliberate controlled native receiver kept alive for post-cleanup weak-property
            // readback, not an assertion that the service itself is globally deallocated.
            dispatch_control(id, move || {
                HELD_SERVICE.with(|held| {
                    let service = held
                        .borrow_mut()
                        .take()
                        .expect("Controlled service readback owner is missing");
                    assert!(
                        service
                            .delegate(
                                MainThreadMarker::new()
                                    .expect("Native service readback needs Main")
                            )
                            .is_none(),
                        "Selected service still holds its native delegate"
                    );
                });
            });
        });
        wait_result(id, FAILED);
        observer.join().expect("Native observer failed");
        assert_released();
    });
}

fn bounded_concurrent_requests() {
    with_window(|_| {
        let workers: Vec<_> = (0..8)
            .map(|_| std::thread::spawn(|| begin_share(data(), 0)))
            .collect();
        let outcomes: Vec<_> = workers
            .into_iter()
            .map(|worker| worker.join().unwrap())
            .collect();
        assert_eq!(1, outcomes.iter().filter(|id| **id > 0).count());
        assert_eq!(7, outcomes.iter().filter(|id| **id == -1).count());
        let id = *outcomes.iter().find(|id| **id > 0).unwrap();
        OWNED_IDS.with(|ids| ids.borrow_mut().push(id));
        let observer = when_live(id, cancel_share);
        pump_until("Concurrent native owner did not clean up", || {
            live_count() == 0 && registry().len() == 0
        });
        observer.join().expect("Native observer failed");
        assert_released();
    });
}

fn stress_2048() {
    with_window(|_| {
        for _ in 0..2048 {
            let id = begin();
            let observer = when_live(id, cancel_share);
            pump_until("Real stress cancellation did not finish", || {
                live_count() == 0 && registry().len() == 0
            });
            observer.join().expect("Native observer failed");
            assert_released();
            // Already checked weak witnesses are not accumulated as test-owned allocation growth.
            WITNESSES.with(|witnesses| witnesses.borrow_mut().clear());
            OWNED_IDS.with(|ids| ids.borrow_mut().clear());
        }
    });
}

fn cleanup_owned() {
    LATE_DELEGATE.with(|held| held.borrow_mut().take());
    OWNED_IDS.with(|ids| {
        for id in ids.borrow().iter() {
            cancel_share(*id);
        }
    });
    drain_main();
    HELD_SERVICE.with(|held| held.borrow_mut().take());
    TEST_WINDOW.with(|owned| {
        if let Some(window) = owned.borrow_mut().take() {
            window.orderOut(None);
            window.close();
        }
    });
    assert_released();
    OWNED_IDS.with(|ids| ids.borrow_mut().clear());
    WITNESSES.with(|witnesses| witnesses.borrow_mut().clear());
}

fn bundle_startup_step(identifier: Option<&str>, step: &str) {
    if identifier.is_some() {
        println!("NATIVECMPKIT_APPKIT_STARTUP {step}");
    }
}

fn activate_owned_bundle(identifier: &str) {
    let pid = std::process::id() as i32;
    let bundle = NSBundle::mainBundle();
    let running = NSRunningApplication::currentApplication();
    let expected_identifier = NSString::from_str(identifier);
    assert_eq!(
        bundle.bundleIdentifier().as_deref(),
        Some(&*expected_identifier)
    );
    assert_eq!(
        running.bundleIdentifier().as_deref(),
        Some(&*expected_identifier)
    );
    assert_eq!(running.processIdentifier(), pid);
    bundle_startup_step(Some(identifier), "workspace-registration");

    // Ask the workspace to foreground the already registered, supervised process.
    // Any unexpected new instance receives only a selector that the harness refuses.
    let configuration = NSWorkspaceOpenConfiguration::new();
    configuration.setCreatesNewApplicationInstance(false);
    configuration.setAllowsRunningApplicationSubstitution(false);
    configuration.setPromptsUserIfNeeded(false);
    configuration.setAddsToRecentItems(false);
    configuration.setActivates(true);
    configuration.setArguments(&NSArray::from_retained_slice(&[NSString::from_str(
        "--refuse-unowned-relaunch",
    )]));
    let state = Arc::new(AtomicU8::new(0));
    let acknowledged = state.clone();
    let completed = RcBlock::new(
        move |opened: *mut NSRunningApplication, error: *mut NSError| {
            let same_process = error.is_null()
                && unsafe { opened.as_ref() }.is_some_and(|app| app.processIdentifier() == pid);
            acknowledged.store(if same_process { 1 } else { 2 }, AtomicOrdering::Release);
        },
    );
    NSWorkspace::sharedWorkspace().openApplicationAtURL_configuration_completionHandler(
        &bundle.bundleURL(),
        &configuration,
        Some(&completed),
    );
    pump_until(
        "AppKit workspace did not acknowledge owned bundle activation",
        || state.load(AtomicOrdering::Acquire) != 0,
    );
    assert_eq!(
        state.load(AtomicOrdering::Acquire),
        1,
        "AppKit workspace did not return the same owned process"
    );
    println!("NATIVECMPKIT_APPKIT_BUNDLE pid={pid}");
}

pub(crate) fn run() {
    let args: Vec<_> = std::env::args().skip(1).collect();
    let bundle_identifier = std::env::var("NATIVECMPKIT_APPKIT_OWNED_BUNDLE").ok();
    let identifier = bundle_identifier.as_deref();
    bundle_startup_step(identifier, "entry");
    assert!(
        !args
            .iter()
            .any(|argument| argument == "--refuse-unowned-relaunch"),
        "AppKit bundle opened without the test controller"
    );
    assert_eq!(
        Ok("true".into()),
        std::env::var("NATIVECMPKIT_NATIVE_UI_TESTS"),
        "Native GUI opt-in is required; no skip/pass fallback"
    );
    bundle_startup_step(identifier, "launch-inputs");
    let main =
        MainThreadMarker::new().expect("This native harness must run on actual process Main");
    assert!(
        is_supported(),
        "This AppKit does not expose cancellable native sharing"
    );
    bundle_startup_step(identifier, "appkit-supported");
    let app = NSApplication::sharedApplication(main);
    assert!(
        app.windows().is_empty(),
        "The disposable harness must not own an existing application window"
    );
    bundle_startup_step(identifier, "empty-app-owner");
    let regular = NSApplicationActivationPolicy::Regular;
    if app.activationPolicy() != regular {
        assert!(app.setActivationPolicy(regular));
    }
    assert_eq!(app.activationPolicy(), regular);
    bundle_startup_step(identifier, "regular-policy");
    let selected = match args.as_slice() {
        [] => FINITE.to_vec(),
        [selector] if selector == "--case=stress_2048" => {
            vec![("stress_2048", stress_2048 as fn())]
        }
        [selector] if selector == "--case=parent_attachment_and_visibility" => {
            vec![(
                "parent_attachment_and_visibility",
                parent_attachment_and_visibility as fn(),
            )]
        }
        [selector] if selector == "--case=parent_close_racing_cancellation" => {
            vec![(
                "parent_close_racing_cancellation",
                parent_close_racing_cancellation as fn(),
            )]
        }
        [selector] => FINITE
            .iter()
            .copied()
            .filter(|(name, _)| selector == &format!("--case={name}"))
            .collect(),
        _ => panic!("Select zero or one exact --case=NAME; no unrelated test replay"),
    };
    assert!(!selected.is_empty(), "Unknown native case selection");
    bundle_startup_step(identifier, "selection");
    let staged_bundle = NSBundle::mainBundle()
        .bundleIdentifier()
        .is_some_and(|identifier| {
            identifier
                .to_string()
                .starts_with("io.github.apdelrahman1911.nativecmpkit.appkit.verification.")
        });
    if staged_bundle {
        assert!(
            bundle_identifier.is_some(),
            "The AppKit bundle requires its owning controller"
        );
        assert_eq!(args.len(), 1, "The AppKit bundle requires one owned case");
    } else {
        assert!(
            bundle_identifier.is_none(),
            "The AppKit bundle must match the staged application"
        );
    }
    bundle_startup_step(identifier, "bundle-identity");

    // Enter the WindowServer event loop before running the fixture. Scheduling
    // on the run loop leaves the Main dispatch queue available to share callbacks.
    let start = RcBlock::new(move |_: NonNull<NSTimer>| {
        let result = catch_unwind(AssertUnwindSafe(|| {
            let app = NSApplication::sharedApplication(MainThreadMarker::new().unwrap());
            assert!(
                app.isRunning(),
                "The AppKit application event loop must be running"
            );
            if let Some(identifier) = bundle_identifier.as_deref() {
                bundle_startup_step(Some(identifier), "event-loop");
                activate_owned_bundle(identifier);
            } else {
                app.activate();
            }
            run_selected(&selected)
        }));
        std::process::exit(i32::from(!matches!(result, Ok(true))));
    });
    // The timer is scheduled on actual Main and holds the owned callback.
    let _start =
        unsafe { NSTimer::scheduledTimerWithTimeInterval_repeats_block(0.001, false, &start) };
    app.run();
    panic!("The AppKit event loop exited before the owned test finished");
}

fn run_selected(selected: &[(&str, fn())]) -> bool {
    // Fresh per-process reports are assertions from THIS real native executable. They do not
    // restore Cargo/JVM XML, convert compiler success to tests or report unreached methods.
    let output = std::path::Path::new(env!("CARGO_MANIFEST_DIR"))
        .join("../../build/ci-verification/share-appkit-native")
        .join(format!("process-{}", std::process::id()));
    std::fs::create_dir_all(output.parent().unwrap()).expect("Cannot create native report parent");
    std::fs::create_dir(&output)
        .expect("Native report output exists or cannot be exclusively created");
    let mut failed = false;
    for &(name, case) in selected {
        let started = Instant::now();
        let result = catch_unwind(AssertUnwindSafe(|| autoreleasepool(|_| case())));
        if failed_owned_key_wait(name, &result) {
            // A late read-only sample cannot replace this panic or prevent independent cleanup.
            let _ = catch_unwind(AssertUnwindSafe(observe_owned_key_wait_post_failure));
        }
        let cleanup = catch_unwind(AssertUnwindSafe(cleanup_owned));
        let passed =
            result.is_ok() && cleanup.is_ok() && !CONTROL_FAILED.load(AtomicOrdering::Acquire);
        println!("NATIVECMPKIT_APPKIT_CASE name={name} passed={passed} seconds={:.6} live={} registry={} cleanup={}",
            started.elapsed().as_secs_f64(), live_count(), registry().len(), cleanup.is_ok());
        let failure = if passed {
            ""
        } else {
            "<failure message=\"Native assertion, control or owned cleanup failed; see original process log\"/>"
        };
        let xml = format!(
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?><testsuite name=\"NativeCmpKitAppKitLifecycle\" tests=\"1\" failures=\"{}\" errors=\"0\" skipped=\"0\"><testcase classname=\"io.github.apdelrahman1911.nativecmpkit.share.native.AppKitLifecycle\" name=\"{name}\" time=\"{:.6}\">{failure}<system-out>actual-native=true live={} registry={} cleanup={} controlled-callbacks-not-recipient=true</system-out></testcase></testsuite>\n",
            usize::from(!passed), started.elapsed().as_secs_f64(), live_count(), registry().len(), cleanup.is_ok());
        std::fs::write(output.join(format!("TEST-{name}.xml")), xml)
            .expect("Cannot preserve the actual native result");
        failed |= !passed;
        // Never execute other cases against a failed/unknown native owner population.
        if failed {
            break;
        }
    }
    !failed
}

fn failed_owned_key_wait(
    name: &str,
    result: &Result<(), Box<dyn std::any::Any + Send>>,
) -> bool {
    if name != "missing_content_view" {
        return false;
    }
    let Some(error) = result.as_ref().err() else {
        return false;
    };
    error
        .downcast_ref::<String>()
        .map(String::as_str)
        .or_else(|| error.downcast_ref::<&str>().copied())
        == Some("Owned AppKit window did not become key")
}

fn observed_bool(value: bool) -> &'static str {
    if value { "true" } else { "false" }
}

// Exactly one sequential late sample after the original key-wait panic and before cleanup.
// It is not the failed predicate's value, an atomic snapshot, activation proof or native cause.
fn observe_owned_key_wait_post_failure() {
    let Some(main) = MainThreadMarker::new() else {
        eprintln!(concat!(
            "NATIVECMPKIT_APPKIT_KEY_WAIT_POST_FAILURE version=1 main=unavailable owned=unavailable ",
            "app_active=unavailable app_running=unavailable policy=unavailable visible=unavailable ",
            "key=unavailable can_key=unavailable miniaturized=unavailable app_key=unavailable ",
            "loop_main=unavailable mode=unavailable"
        ));
        return;
    };
    // Release the RefCell borrow before any Objective-C getter can synchronously call back.
    let owned = TEST_WINDOW.with(|owned| {
        owned
            .try_borrow()
            .map(|held| held.as_ref().cloned())
            .map_err(|_| ())
    });
    let (owned_state, window) = match owned {
        Ok(Some(window)) => ("available", Some(window)),
        Ok(None) => ("absent", None),
        Err(()) => ("unavailable", None),
    };
    let app = NSApplication::sharedApplication(main);
    let active = observed_bool(app.isActive());
    let running = observed_bool(app.isRunning());
    let policy = match app.activationPolicy() {
        NSApplicationActivationPolicy::Regular => "regular",
        NSApplicationActivationPolicy::Accessory => "accessory",
        NSApplicationActivationPolicy::Prohibited => "prohibited",
        _ => "other",
    };
    let (visible, key, can_key, miniaturized) = if let Some(window) = window.as_deref() {
        (
            observed_bool(window.isVisible()),
            observed_bool(window.isKeyWindow()),
            observed_bool(window.canBecomeKeyWindow()),
            observed_bool(window.isMiniaturized()),
        )
    } else {
        ("unavailable", "unavailable", "unavailable", "unavailable")
    };
    let key_relation = match app.keyWindow() {
        None => "absent",
        Some(key) => match window.as_deref() {
            Some(window) if std::ptr::eq(&*key, window) => "this-owned",
            Some(_) => "other",
            None => "present-unclassified",
        },
    };
    let current = NSRunLoop::currentRunLoop();
    let main_loop = NSRunLoop::mainRunLoop();
    let loop_main = observed_bool(std::ptr::eq(&*current, &*main_loop));
    let mode = match current.currentMode().as_deref() {
        None => "absent",
        Some(mode) if mode.isEqualToString(unsafe { NSDefaultRunLoopMode }) => "default",
        Some(_) => "other",
    };
    eprintln!(concat!(
        "NATIVECMPKIT_APPKIT_KEY_WAIT_POST_FAILURE version=1 main=available owned={} ",
        "app_active={} app_running={} policy={} visible={} key={} can_key={} miniaturized={} ",
        "app_key={} loop_main={} mode={}"
    ), owned_state, active, running, policy, visible, key, can_key, miniaturized,
        key_relation, loop_main, mode);
}
