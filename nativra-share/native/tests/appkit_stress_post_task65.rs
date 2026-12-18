// SPDX-License-Identifier: Apache-2.0
// AppKit requires the process main thread. Cargo's standard harness runs tests on
// worker threads, even with --test-threads=1.
#![cfg_attr(target_os = "macos", no_main)]

#[cfg(not(target_os = "macos"))]
#[path = "../src/operation.rs"]
mod operation;

#[cfg(target_os = "macos")]
include!("../src/lib.rs");

mod portable {
    use super::operation::{Registry, DISMISSED, FAILED, PENDING, SUCCESS, UNAVAILABLE};
    use std::sync::{mpsc, Arc, Condvar, Mutex};
    use std::time::{Duration, Instant};

    pub(super) const WORKERS: usize = 4;
    pub(super) const CYCLES: usize = 1024;

    #[derive(Clone, Copy)]
    enum Command {
        Observe(i64),
        Cancel(i64),
        WaitForTimeout(i64),
    }

    struct Shared {
        registry: Mutex<Registry>,
        wake: Condvar,
    }

    #[cfg_attr(not(target_os = "macos"), test)]
    pub(super) fn operation_stress() {
        let shared = Shared {
            registry: Mutex::new(Registry::default()),
            wake: Condvar::new(),
        };
        std::thread::scope(|scope| {
            let (reply, replies) = mpsc::channel();
            let (waiting, wait_started) = mpsc::sync_channel(1);
            let workers: Vec<_> = (0..WORKERS)
                .map(|_| {
                    let (send, receive) = mpsc::sync_channel(1);
                    let reply = reply.clone();
                    let waiting = waiting.clone();
                    let shared = &shared;
                    scope.spawn(move || {
                        while let Ok(command) = receive.recv() {
                            let mut registry = shared.registry.lock().unwrap();
                            let scheduled = match command {
                                Command::Observe(id) => registry.observe(id, SUCCESS),
                                Command::Cancel(id) => registry.cancel(id),
                                Command::WaitForTimeout(id) => {
                                    // Announce the first pending observation while holding the registry
                                    // lock, so the driver can acquire it and wake an actual waiter.
                                    assert_eq!(registry.take(id), PENDING);
                                    waiting.send(()).unwrap();
                                    let (after_wake, wake_status) = shared
                                        .wake
                                        .wait_timeout(registry, Duration::from_secs(10))
                                        .unwrap();
                                    assert!(
                                        !wake_status.timed_out(),
                                        "driver never woke the waiter"
                                    );
                                    registry = after_wake;
                                    assert_eq!(
                                        registry.take(id),
                                        PENDING,
                                        "wake changed the result"
                                    );
                                    let deadline = Instant::now() + Duration::from_millis(3);
                                    while registry.take(id) == PENDING && Instant::now() < deadline
                                    {
                                        let remaining =
                                            deadline.saturating_duration_since(Instant::now());
                                        (registry, _) =
                                            shared.wake.wait_timeout(registry, remaining).unwrap();
                                    }
                                    assert_eq!(registry.take(id), PENDING);
                                    registry.cancel(id)
                                }
                            };
                            reply.send(scheduled).unwrap();
                        }
                    });
                    send
                })
                .collect();
            drop(reply);
            drop(waiting);

            let mut previous = 0;
            let limit = Duration::from_secs(10);
            for cycle in 0..CYCLES {
                let (id, completion) = shared.registry.lock().unwrap().begin().unwrap();
                let weak = Arc::downgrade(&completion);
                {
                    let mut registry = shared.registry.lock().unwrap();
                    assert!(id > previous);
                    assert!(!registry.observe(previous, DISMISSED));
                    registry.finish(previous, DISMISSED);
                    assert!(
                        registry.begin().is_none(),
                        "stale completion freed the active slot"
                    );
                    assert_eq!(registry.take(id), PENDING);
                }

                let commands = match cycle % 3 {
                    0 => [Command::Observe(id); WORKERS],
                    1 => [Command::Cancel(id); WORKERS],
                    _ => {
                        workers[0].send(Command::WaitForTimeout(id)).unwrap();
                        wait_started.recv_timeout(limit).unwrap();
                        {
                            let _registry = shared.registry.lock().unwrap();
                            shared.wake.notify_all(); // No change to the completion predicate.
                        }
                        assert!(replies.recv_timeout(limit).unwrap());
                        [Command::Cancel(id); WORKERS]
                    }
                };
                for (worker, command) in workers.iter().zip(commands) {
                    worker.send(command).unwrap();
                }
                let scheduled = (0..WORKERS)
                    .filter(|_| replies.recv_timeout(limit).unwrap())
                    .count();
                assert_eq!(scheduled, usize::from(cycle % 3 != 2));

                let cancelled = cycle % 3 != 0;
                let mut registry = shared.registry.lock().unwrap();
                assert_eq!(completion.cancelled(), cancelled);
                assert!(registry.begin().is_none(), "admission preceded cleanup");
                assert_eq!(
                    registry.take(id),
                    if cancelled { UNAVAILABLE } else { PENDING }
                );
                registry.finish(id, DISMISSED);
                registry.finish(id, DISMISSED);
                assert_eq!(
                    registry.take(id),
                    if cancelled { UNAVAILABLE } else { SUCCESS }
                );
                assert_eq!(registry.take(id), UNAVAILABLE);
                assert_eq!(registry.len(), 0);
                assert_eq!(Arc::strong_count(&completion), 1);
                drop(completion);
                assert!(weak.upgrade().is_none());
                previous = id;
            }

            let mut registry = shared.registry.lock().unwrap();
            let (id, _) = registry
                .begin()
                .expect("last cleanup must release admission");
            registry.finish(id, DISMISSED);
            assert_eq!(registry.take(id), DISMISSED);
            assert_eq!(registry.len(), 0);
        });
    }

    #[cfg_attr(not(target_os = "macos"), test)]
    pub(super) fn concurrent_outcome_stress() {
        let shared = Shared {
            registry: Mutex::new(Registry::default()),
            wake: Condvar::new(),
        };
        let outcomes = [SUCCESS, DISMISSED, UNAVAILABLE, FAILED];
        std::thread::scope(|scope| {
            for cycle in 0..CYCLES {
                let (id, completion) = shared.registry.lock().unwrap().begin().unwrap();
                let weak = Arc::downgrade(&completion);
                let mode = cycle % 5;
                let primary = outcomes[cycle % outcomes.len()];
                let late = outcomes[(cycle + 1) % outcomes.len()];
                let barrier = std::sync::Barrier::new(WORKERS);
                let mut handles = Vec::with_capacity(WORKERS);
                for worker_idx in 0..WORKERS {
                    let shared = &shared;
                    let barrier = &barrier;
                    handles.push(scope.spawn(move || {
                        barrier.wait();
                        let mut registry = shared.registry.lock().unwrap();
                        match (mode, worker_idx) {
                            (0, 0) => {
                                let _ = registry.observe(id, SUCCESS);
                            }
                            (0, 1) => {
                                let _ = registry.observe(id, DISMISSED);
                            }
                            (0, 2) => {
                                let _ = registry.observe(id, FAILED);
                            }
                            (1, 0) => {
                                let _ = registry.observe(id, DISMISSED);
                            }
                            (1, 1) => {
                                let _ = registry.cancel(id);
                            }
                            (2, 0) => {
                                let _ = registry.observe(id, UNAVAILABLE);
                            }
                            (2, _) => {
                                let _ = registry.observe(id, late);
                            }
                            (3, 0) => {
                                let _ = registry.observe(id, FAILED);
                            }
                            (3, 1) => {
                                let _ = registry.observe(id, SUCCESS);
                            }
                            (4, 0) => {
                                let _ = registry.cancel(id);
                            }
                            (4, 1) => {
                                let _ = registry.observe(id, primary);
                            }
                            _ => {
                                let _ = registry.observe(id.saturating_sub(1), late);
                            }
                        }
                    }));
                }
                for handle in handles {
                    handle.join().unwrap();
                }
                let mut registry = shared.registry.lock().unwrap();
                registry.finish(id, primary);
                // Late duplicate finish and observe calls must be no-ops.
                registry.finish(id, late);
                assert!(!registry.observe(id, late));
                let terminal = registry.take(id);
                assert!(
                    matches!(terminal, SUCCESS | DISMISSED | UNAVAILABLE | FAILED),
                    "Unexpected terminal result {terminal}"
                );
                assert_eq!(registry.take(id), UNAVAILABLE);
                assert_eq!(registry.len(), 0);
                assert_eq!(registry.active_count(), 0);
                assert_eq!(Arc::strong_count(&completion), 1);
                drop(completion);
                assert!(weak.upgrade().is_none());
            }
        });
    }

    #[cfg(target_os = "linux")]
    fn current_rss_bytes() -> u64 {
        let statm = std::fs::read_to_string("/proc/self/statm").expect("read /proc/self/statm");
        let resident_pages: u64 = statm
            .split_whitespace()
            .nth(1)
            .expect("resident pages field")
            .parse()
            .expect("parse resident pages");
        resident_pages.saturating_mul(4096)
    }

    #[cfg(target_os = "linux")]
    #[test]
    pub(super) fn linux_sustained_registry_memory_and_leak_telemetry() {
        const SUSTAINED_CYCLES: usize = 4096;
        const WARMUP_CYCLES: usize = 256;
        let shared = Shared {
            registry: Mutex::new(Registry::default()),
            wake: Condvar::new(),
        };
        let outcomes = [SUCCESS, DISMISSED, UNAVAILABLE, FAILED];
        let mut rss_after_warmup = 0u64;
        let mut peak_rss = 0u64;

        std::thread::scope(|scope| {
            for cycle in 0..(WARMUP_CYCLES + SUSTAINED_CYCLES) {
                let (id, completion) = shared.registry.lock().unwrap().begin().unwrap();
                let weak = Arc::downgrade(&completion);
                let primary = outcomes[cycle % outcomes.len()];
                let late = outcomes[(cycle + 1) % outcomes.len()];
                let barrier = std::sync::Barrier::new(WORKERS);
                let mut handles = Vec::with_capacity(WORKERS);
                for worker_idx in 0..WORKERS {
                    let shared = &shared;
                    let barrier = &barrier;
                    handles.push(scope.spawn(move || {
                        barrier.wait();
                        let mut registry = shared.registry.lock().unwrap();
                        match (cycle % 4, worker_idx) {
                            (0, 0) => {
                                let _ = registry.observe(id, SUCCESS);
                            }
                            (1, 0) => {
                                let _ = registry.cancel(id);
                            }
                            (2, 0) => {
                                let _ = registry.observe(id, FAILED);
                            }
                            (_, 1) => {
                                let _ = registry.observe(id, late);
                            }
                            _ => {
                                let _ = registry.observe(id.saturating_sub(1), DISMISSED);
                            }
                        }
                    }));
                }
                for handle in handles {
                    handle.join().unwrap();
                }
                let mut registry = shared.registry.lock().unwrap();
                registry.finish(id, primary);
                registry.finish(id, late);
                assert!(!registry.observe(id, late));
                let terminal = registry.take(id);
                assert!(matches!(terminal, SUCCESS | DISMISSED | UNAVAILABLE | FAILED));
                assert_eq!(registry.take(id), UNAVAILABLE);
                assert_eq!(registry.len(), 0);
                assert_eq!(registry.active_count(), 0);
                assert_eq!(Arc::strong_count(&completion), 1);
                drop(completion);
                assert!(weak.upgrade().is_none());

                if cycle == WARMUP_CYCLES {
                    rss_after_warmup = current_rss_bytes();
                    peak_rss = rss_after_warmup;
                } else if cycle > WARMUP_CYCLES && cycle % 256 == 0 {
                    peak_rss = peak_rss.max(current_rss_bytes());
                }
            }
        });

        let rss_final = current_rss_bytes();
        peak_rss = peak_rss.max(rss_final);
        let rss_delta_bytes = peak_rss.saturating_sub(rss_after_warmup);
        println!(
            "NATIVRA_SHARE_TELEMETRY cycles={} rss_warmup_bytes={} rss_peak_bytes={} rss_final_bytes={} rss_delta_bytes={}",
            SUSTAINED_CYCLES, rss_after_warmup, peak_rss, rss_final, rss_delta_bytes
        );
        assert!(
            rss_delta_bytes <= 8 * 1024 * 1024,
            "Sustained share registry RSS grew by {} bytes (> 8 MiB) across {} cycles",
            rss_delta_bytes,
            SUSTAINED_CYCLES
        );
    }
}

#[cfg(target_os = "macos")]
mod appkit {
    use super::{cancel_share, macos, operation, portable, registry, ShareData};
    use operation::UNAVAILABLE;

    use objc2::rc::{autoreleasepool, Weak};
    use objc2::{MainThreadMarker, MainThreadOnly};
    use objc2_app_kit::{
        NSApplication, NSApplicationActivationPolicy, NSBackingStoreType, NSEventMask, NSWindow,
        NSWindowStyleMask,
    };
    use objc2_foundation::{NSDate, NSDefaultRunLoopMode, NSPoint, NSRect, NSRunLoop, NSSize};
    use std::sync::Arc;
    use std::time::{Duration, Instant};

    fn pump_until(app: Option<&NSApplication>, reason: &str, mut ready: impl FnMut() -> bool) {
        let run_loop = NSRunLoop::mainRunLoop();
        let deadline = Instant::now() + Duration::from_secs(10);
        while !ready() {
            assert!(Instant::now() < deadline, "{reason}");
            autoreleasepool(|_| {
                let mode = unsafe { NSDefaultRunLoopMode };
                let expiration = NSDate::dateWithTimeIntervalSinceNow(0.005);
                if let Some(app) = app {
                    if let Some(event) = app.nextEventMatchingMask_untilDate_inMode_dequeue(
                        NSEventMask::Any,
                        Some(&expiration),
                        mode,
                        true,
                    ) {
                        app.sendEvent(&event);
                    }
                } else {
                    run_loop.runMode_beforeDate(mode, &expiration);
                }
            });
        }
    }

    pub(crate) fn stress_main_queue() {
        MainThreadMarker::new().expect("AppKit stress requires process main");
        // Production presentation sees cancellation before it looks for a key
        // window. Exercise this path without depending on window activation.
        for _ in 0..portable::CYCLES {
            cycle(None);
        }
    }

    fn ensure_regular_app(app: &NSApplication) {
        let regular = NSApplicationActivationPolicy::Regular;
        if app.activationPolicy() != regular {
            assert!(app.setActivationPolicy(regular));
        }
        assert_eq!(app.activationPolicy(), regular);
        static LAUNCHED: std::sync::Once = std::sync::Once::new();
        LAUNCHED.call_once(|| app.finishLaunching());
    }

    // These failure paths must run without cancellation masking the missing parent.
    // Keep the historical lifecycle harness byte-for-byte; this is the current stress runner.
    pub(crate) fn no_key_window() {
        let main = MainThreadMarker::new().expect("AppKit failure stress requires process main");
        let app = NSApplication::sharedApplication(main);
        ensure_regular_app(&app);
        assert!(macos::is_supported(), "Unsupported AppKit cannot prove parent failures");
        assert!(app.keyWindow().is_none(), "Expected a process with no key window");
        for _ in 0..32 {
            autoreleasepool(|_| unavailable_cycle(&app));
        }
        assert_eq!(macos::live_count(), 0, "Failure cycles leaked a live UI owner");
        assert_eq!(registry().len(), 0, "Failure cycles leaked registry owners");
    }

    pub(crate) fn missing_content_view() {
        let main = MainThreadMarker::new().expect("AppKit failure stress requires process main");
        let app = NSApplication::sharedApplication(main);
        assert!(macos::is_supported());
        let witness = autoreleasepool(|_| {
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
            let witness = Weak::from_retained(&window);
            ensure_regular_app(&app);
            window.makeKeyAndOrderFront(None);
            #[allow(deprecated)]
            app.activateIgnoringOtherApps(true);
            app.activate();
            pump_until(Some(&app), "nil-content test window did not become key", || {
                if !app.isActive() {
                    #[allow(deprecated)]
                    app.activateIgnoringOtherApps(true);
                }
                if !window.isKeyWindow() {
                    window.makeKeyAndOrderFront(None);
                    window.makeKeyWindow();
                }
                window.isKeyWindow()
            });
            let original = window.contentView().expect("Owned window initially has a view");
            for _ in 0..32 {
                autoreleasepool(|_| {
                    window.setContentView(None);
                    assert!(window.isKeyWindow(), "Missing content must be the only failed precondition");
                    assert!(window.contentView().is_none());
                    unavailable_cycle(&app);
                    window.setContentView(Some(&original));
                });
            }
            window.orderOut(None);
            window.close();
            witness
        });
        pump_until(Some(&app), "Failure path retained the owned NSWindow", || witness.load().is_none());
        assert_eq!(macos::live_count(), 0, "Repeated nil-content cycles leaked UI owners");
        assert_eq!(registry().len(), 0, "Repeated nil-content cycles leaked registry owners");
    }

    fn unavailable_cycle(app: &NSApplication) {
        assert_eq!(macos::live_count(), 0);
        assert_eq!(registry().len(), 0);
        let (id, completion) = registry().begin().expect("Failure cleanup must release admission");
        let witness = Arc::downgrade(&completion);
        macos::present(id, completion, ShareData {
            text: Some("Nativra unavailable-parent stress".into()),
            url: None, paths: Vec::new(), subject: None,
        });
        let mut result = operation::PENDING;
        pump_until(Some(app), "Parent failure never completed", || {
            result = registry().take(id);
            result != operation::PENDING
        });
        assert_eq!(result, UNAVAILABLE);
        let (probe, receiver) = std::sync::mpsc::sync_channel(1);
        enqueue_main_fence(probe);
        pump_until(Some(app), "Failure cleanup queue fence did not run", || receiver.try_recv().is_ok());
        assert!(witness.upgrade().is_none(), "Failure leaked a strong Completion owner");
        assert_eq!(macos::live_count(), 0, "Failure allocated an unreleased AppKit operation");
        assert_eq!(registry().len(), 0, "Failure left a registry result or owner");
    }

    #[repr(C)]
    #[derive(Default, Clone, Copy)]
    struct MallocStatistics {
        blocks_in_use: u32,
        size_in_use: usize,
        max_size_in_use: usize,
        size_allocated: usize,
    }

    fn malloc_stats() -> MallocStatistics {
        extern "C" {
            fn malloc_zone_statistics(zone: *mut std::ffi::c_void, stats: *mut MallocStatistics);
        }
        let mut stats = MallocStatistics::default();
        unsafe { malloc_zone_statistics(std::ptr::null_mut(), &mut stats) };
        stats
    }

    pub(crate) fn stress_live_picker() {
        let main = MainThreadMarker::new().expect("AppKit stress requires process main");
        let app = NSApplication::sharedApplication(main);
        ensure_regular_app(&app);
        // This additional case needs an interactive desktop that grants an
        // owned key window. It opens no user-selected service or recipient.
        assert!(
            macos::is_supported(),
            "picker close is unavailable on this AppKit runtime"
        );
        let total_cycles: usize = std::env::var("NATIVRA_STRESS_LIVE_PICKER_CYCLES")
            .ok()
            .and_then(|value| value.parse::<usize>().ok())
            .filter(|&value| value >= 32)
            .unwrap_or(32);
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
        window.makeKeyAndOrderFront(None);
        #[allow(deprecated)]
        app.activateIgnoringOtherApps(true);
        app.activate();
        pump_until(Some(&app), "stress window did not become key", || {
            if !app.isActive() {
                #[allow(deprecated)]
                app.activateIgnoringOtherApps(true);
            }
            if !window.isKeyWindow() {
                window.makeKeyAndOrderFront(None);
                window.makeKeyWindow();
            }
            window.isKeyWindow()
        });
        let warmup = 32usize.min(total_cycles);
        let sample_every = if total_cycles >= 250 { 250 } else { warmup };
        let mut steady_baseline: Option<MallocStatistics> = None;
        let initial = malloc_stats();
        println!(
            "NATIVRA_APPKIT_LIVE_PICKER_TREND cycle=0 total={} blocks_in_use={} size_in_use={} max_size_in_use={} live_count={} registry_len={}",
            total_cycles, initial.blocks_in_use, initial.size_in_use, initial.max_size_in_use, macos::live_count(), registry().len()
        );
        for index in 1..=total_cycles {
            autoreleasepool(|_| cycle(Some(&app)));
            if index == warmup || index % sample_every == 0 || index == total_cycles {
                let stats = malloc_stats();
                if index == warmup {
                    steady_baseline = Some(stats);
                }
                println!(
                    "NATIVRA_APPKIT_LIVE_PICKER_TREND cycle={} total={} blocks_in_use={} size_in_use={} max_size_in_use={} live_count={} registry_len={}",
                    index, total_cycles, stats.blocks_in_use, stats.size_in_use, stats.max_size_in_use, macos::live_count(), registry().len()
                );
            }
        }
        let final_stats = malloc_stats();
        if let Some(baseline) = steady_baseline {
            let growth = final_stats.size_in_use.saturating_sub(baseline.size_in_use);
            assert!(
                growth < 32 * 1024 * 1024,
                "Unexpected heap growth across {total_cycles} live AppKit share cycles: growth={growth} bytes (baseline={}, final={})",
                baseline.size_in_use,
                final_stats.size_in_use
            );
        }
        window.orderOut(None);
        window.close();
    }

    fn enqueue_main_fence(signal: std::sync::mpsc::SyncSender<()>) {
        use std::ffi::c_void;
        extern "C" {
            static _dispatch_main_q: c_void;
            fn dispatch_async_f(
                queue: *const c_void,
                context: *mut c_void,
                work: extern "C" fn(*mut c_void),
            );
        }
        extern "C" fn mark(context: *mut c_void) {
            // This is the sole owner of the allocation passed to dispatch_async_f.
            let signal =
                unsafe { Box::from_raw(context.cast::<std::sync::mpsc::SyncSender<()>>()) };
            let _ = signal.try_send(());
        }
        let context = Box::into_raw(Box::new(signal)).cast();
        unsafe { dispatch_async_f(&_dispatch_main_q, context, mark) };
    }

    fn cycle(app: Option<&NSApplication>) {
        let (id, completion) = registry().begin().expect("dangling active operation");
        let witness = Arc::downgrade(&completion);
        macos::present(
            id,
            completion,
            ShareData {
                text: Some("Nativra AppKit stress test".into()),
                url: None,
                paths: Vec::new(),
                subject: None,
            },
        );
        if app.is_some() {
            pump_until(app, "real picker never became live", || {
                macos::live_count() == 1
            });
        }
        cancel_share(id);
        for _ in 0..portable::WORKERS {
            cancel_share(id);
        }
        pump_until(app, "AppKit retained a cancelled operation", || {
            macos::live_count() == 0 && witness.upgrade().is_none()
        });
        // A queue fence after cancelling bounds the outstanding cleanup work per
        // cycle and observes admission only after all queued cleanup has run.
        let (probe, receiver) = std::sync::mpsc::sync_channel(1);
        enqueue_main_fence(probe);
        pump_until(app, "Main queue fence did not run", || {
            receiver.try_recv().is_ok()
        });
        let mut state = registry();
        assert_eq!(state.take(id), UNAVAILABLE);
        assert_eq!(state.len(), 0);
        let (next, _) = state.begin().expect("AppKit cleanup left an active slot");
        state.finish(next, operation::DISMISSED);
        assert_eq!(state.take(next), operation::DISMISSED);
    }
}

#[cfg(target_os = "macos")]
#[no_mangle]
extern "C" fn main() -> std::ffi::c_int {
    let mut cases: Vec<(&str, fn())> = vec![
        ("operation_stress", portable::operation_stress),
        ("concurrent_outcome_stress", portable::concurrent_outcome_stress),
        ("appkit_main_queue_stress", appkit::stress_main_queue),
        ("no_key_window", appkit::no_key_window),
        ("missing_content_view", appkit::missing_content_view),
    ];
    if std::env::var_os("NATIVRA_STRESS_LIVE_PICKER").as_deref()
        == Some(std::ffi::OsStr::new("1"))
    {
        cases.push(("appkit_live_picker_stress", appkit::stress_live_picker));
    }
    let mut failures = 0;
    for (name, case) in cases {
        let passed = std::panic::catch_unwind(|| objc2::rc::autoreleasepool(|_| case())).is_ok();
        failures += i32::from(!passed);
        println!("{name}: {}", if passed { "passed" } else { "failed" });
    }
    i32::from(failures != 0)
}
