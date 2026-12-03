# IO-023: parent-window ownership design and verification boundary

**Disposition: partial. Desktop parent requests fail closed.** The picker still
needs an owned native adapter and physical-desktop verification before
[IO-023](https://github.com/NativeCmpKit/NativeCmpKit/issues/58) can close.

## Desktop admission and leases

- A null effective parent becomes `ParentBinding.None` and uses the standalone
  JNI chooser. Both pick and save resolve a requested owner before dispatching
  work to the native chooser thread. A requested window never enters JNI with
  `parentWindow=0`.
- `FilePickerException.cause` exposes `DesktopPickerParentException`.
  `Unavailable` means the owner was hidden or disposed at admission. `Stale`
  means its observed AWT generation was retired. `Unsupported` means the
  current backend cannot acquire a strict, owned native binding. The legacy
  response-only launchers retain their mapping of failures to an empty result.
- Acquiring on the AWT event dispatch thread assigns a logical owner ID and
  generation. Overlapping requests for the same live peer share the generation.
  Displayability changes invalidate all leases immediately, and the next peer
  receives a fresh generation even if its OS window number is reused. Hiding
  the owner also invalidates pending leases. The last close removes the
  generation's listener on the EDT, including on cancellation. A later
  acquisition may advance the generation even when the peer has survived.
- The JVM checks the lease before entering the operation and on the EDT before
  accepting a completed result. The implementation uses the AWT object and its
  lifetime events. No OS handle crosses this boundary. The JVM generation is
  an admission and delivery token. An ownership transfer would still require a
  live native peer borrow and a native show-time validation.
- ABI 1 retains all nine JNI exports and all Java descriptors. Each creation
  export accepts explicit absence and rejects any nonzero parent argument before
  config registration. Show leases retain their configuration through result
  conversion while close retires the ID. This path owns no AppKit, HWND, X11, or
  Wayland object and performs no parent-thread dispatch.

| Platform | Strict parent behavior and remaining runtime work |
|---|---|
| macOS | The existing unsafe raw pointer storage was removed at the preceding checkpoint. Strict ownership still needs a live peer acquisition, a main-thread-bound retained window and attached view through panel show, and tested shutdown/release. AppKit focus, dismissal, and Main Thread Checker evidence remain open. |
| Windows | The request fails before converting any value to an HWND. An owned adapter still needs supported peer-lifetime and owner-thread coordination, COM show/focus and destruction tests, and separate HRESULT handling for cancellation and native failure. |
| Linux | An active AWT XToolkit indicates an X11-protocol peer, including XWayland. The existing portal-to-zenity fallback cannot guarantee parenting, so strict admission fails. A native Wayland AWT toolkit needs real surface/display acquisition. Unrecognized toolkits also fail. No display or surface pointer is fabricated. A strict portal adapter and actual parent identifiers/modality tests remain open. |
| Standalone dialogs | Explicit unparented pick and save continue through the existing `rfd` backend. The backend can finish a modal after coroutine cancellation and can collapse backend failure to the same result as cancellation. |

## Local verification on 2026-12-03

Linux x64, JDK 17 and Rust 1.98.0 at
`b8a6e49cad34f3c2e7379c35a6b0d138e65d138e` plus this patch. The Linux x64
release build exported all nine expected JNI symbols. The build verified and
staged the local JNI payload with SHA-256
`5ddc4cea96c2fa0b11617533ff09f53673cbdd9fdd0b7b36f4aeabc5beda3724`.

The Rust suite exited 0 with 14 passes, 0 failures and 0 ignored tests. It
covered config-ID replacement, a close racing a show lease, double close,
ABI parent-word rejection and stale JNI show rejection. The JNI tests ran
against an embedded JDK 17 JVM.

```sh
cd nativecmpkit-file-picker/native
vps-build run --profile light --memory-gib 1.5 --label task45-picker-rust \
  --max-wait 240 -- cargo test --locked --offline --jobs 1
```

The first focused desktop invocation exited 1 with 13 passes and one failure
out of 14 tests. Its public launcher test started during window creation and
observed `Unavailable`. The corrected test launches after the real Compose
window is showing and asserts `Unsupported`.

```sh
vps-build run --profile normal --label task45-picker --max-wait 180 -- \
  ./gradlew :nativecmpkit-file-picker:desktopTest \
  --tests '*PickerParentLeaseTest' \
  --tests '*NativePickerComposeLifetimeTest.publicLauncherReportsTypedFailureForAnUnsupportedParent' \
  --tests '*DialogHandleOwnerTest' --tests '*DialogHandleCancellationTest' \
  --max-workers=2 --no-configuration-cache --console=plain --offline
```

The initial full run exited 1 after executing 86 tests, with 81 passes, 5
failures and 0 skips. All five JVM parent lease tests and the corrected
public launcher test passed. The five failures were in the standalone
portal UI tests, involving a chooser title timeout and X11 window searches
that exited 1, including a `BadWindow` during cleanup. The private GTK
FileChooser v3 service was ready and all three portal processes shut down
cleanly in that run.

```sh
vps-build run --profile normal --label task45-picker --max-wait 240 -- \
  ./gradlew :nativecmpkit-file-picker:desktopTest --max-workers=2 \
  --no-configuration-cache --console=plain --offline
```

The full run used an owned Xvfb display, a private D-Bus with the real GTK
portal, Openbox, and `SKIKO_RENDER_API=SOFTWARE_FAST`. The lease tests use real
AWT displayability events and controlled operation boundaries. The JNI tests
exercise opaque configuration ownership. Owned native dialog focus, platform
handle reuse, disposal while a strict dialog is visible, and native error
classification still require the platform work below.

The first full rerun without Openbox exited 1 with 85 passes, one failure,
and no skips. Four X11 failures did not recur. The public chooser test still
timed out waiting for its first dialog. A diagnostic run exited 1 with 86 passes
out of 87 and surfaced the actual failure. The test's implicit `FrameWindowScope`
called the overload that automatically requests a parent. `javap` confirmed
that overload in the compiled host. The final fixture calls the public
top-level overload explicitly and keeps the original immediate launch for the
standalone chooser. The registered native method names and the real-chooser
host-disposal test remain covered. A separate test asserts the requested-parent
error.

```sh
vps-build run --profile normal --memory-gib 2.5 --label task45-picker --max-wait 300 -- \
  ./gradlew :nativecmpkit-file-picker:desktopTest \
  '-Dorg.gradle.jvmargs=-Xmx1024m -XX:MaxMetaspaceSize=512m' \
  --max-workers=2 --no-configuration-cache --console=plain --offline
```

After selecting the standalone overload, the full suite reached 84 passes
out of 87 with three X11 window-search failures. JUnit captured `BadWindow`
from `X_QueryTree` while enumerating the owned display. The focused run
completed all 20 Compose and JVM lease tests with exit 0 and no skips. It
used the preceding command with these additional Gradle arguments.

```sh
--tests '*NativePickerComposeLifetimeTest' --tests '*PickerParentLeaseTest' \
--tests '*DialogHandleOwnerTest' --tests '*DialogHandleCancellationTest'
```

The two GUI test classes now share a bounded retry for that exact transient
search error. It rechecks the title and portal PID with a fresh search.
Other command failures still fail their tests. The final full rerun exited
**0** with **87 passed, 0 failed and 0 skipped** under the exact full-suite
command above. The private portal reported FileChooser v3 ready and a clean
shutdown. This run includes real unparented GTK dialog selection and
cancellation.

The following source review describes the earlier raw-handle implementation
and preserves the rationale for the remaining native work.

## Direct answer: can the current dependencies support a safe repair?

A **synchronous AppKit ownership repair is feasible in principle** around the
current `rfd` API, provided a genuinely live native parent is acquired first and
its retained window/view are confined to the native main thread. Merely retaining
a pointer *after* dispatching does not satisfy that prerequisite. The current
`ComposeWindow.windowHandle: Long` bridge does not expose a transferable lease.

`raw-window-handle` and `rfd::set_parent` **do not by themselves provide** parent
ownership, generation validation, destruction coordination, cancel-on-parent-
close, or strict failure-if-parenting-is-unavailable. There is no single safe
`Arc`/thread/flag adjustment that establishes all of those guarantees on all
desktop platforms. A complete repair needs an explicit platform acquisition
boundary and, for strict native cancellation/error/backend policy, an adapter or
targeted dependency change plus native tests. Keep IO-023 open until those are
implemented and exercised.

## Historical source review

[Source-review receipt](evidence/io/parent-window-review.json) records current
project hashes, crate archive checksums matching `Cargo.lock`, and hashes/line
ranges of the exact unpacked files compared with those archives. Versions:
**rfd 0.17.2, raw-window-handle 0.6.2, dispatch2 0.3.1**. No crate cache was edited.
[Selected JVM bytecode](evidence/io/parent-window-jvm-bytecode.txt) records
inspection of Compose UI 1.12.0 and Skiko 0.150.1. It is not a native test or a
complete consumer-resolution receipt.

| Location at this checkpoint | Source-confirmed property |
|---|---|
| `PlatformFilePicker.kt:16–44,58–109` | Current production `pick/save` enters `Dispatchers.IO`, reads `ComposeWindow.windowHandle` and creates/shows the config there. The Kotlin worker owns the **config**, not the native parent. |
| `native/src/lib.rs:122–175` | `ParentWindow` stores raw window/display values and uses unsafe `Send/Sync`. macOS calls `NSWindow.contentView` during creation, then drops the local retained window and view before returning. No native parent ownership is stored. |
| `native/src/lib.rs:178–203` | Windows wraps the number as `HWND`; Linux always wraps it as an Xlib XID with no display pointer. The Linux GTK comment is not the configured backend. |
| `native/src/lib.rs:233–263,403–470` | `DialogConfig::build` passes that raw parent to `set_parent`; the leased config survives the blocking show. This repairs configuration use-after-free, not the lifetime of its pointed-to objects. |
| `rfd/src/file_dialog.rs:20–33,91–102` | `FileDialog` copies raw handles; no lifetime parameter or owner is retained. `set_parent` converts handle errors to `None` with `.ok()`. A fallible adapter must validate **before** calling it or errors silently become no parent. |
| `rfd/src/backend/macos/file_dialog.rs:19–45` and `utils.rs:20–44` | The synchronous picker dispatches panel construction/show to the native main thread. The raw `NSView` is retained and its `window()` resolved **there**, later than our current acquisition. The async API has a different acquisition order and must not be assumed equivalent. |
| `rfd/src/backend/macos/file_dialog/panel_ffi.rs:23–28,52–77` | A panel retains its resolved `NSWindow` and starts a sheet/modal session. This later retention cannot repair an already invalid/detached `NSView` supplied by the caller. |
| `raw-window-handle/src/appkit.rs:47–50` and `borrowed.rs:202–247` | AppKit view access is main-thread-only; its handle is `!Send/!Sync`. Borrowed handles require valid pointers. XIDs explicitly do **not** carry the same lifetime guarantee and can be destroyed/reused externally. |
| `raw-window-handle/src/windows.rs:59–65` | The Win32 constructor documents the current/owning-thread assumption. Copying its number to an arbitrary coroutine worker does not establish it. |
| `rfd/src/backend/win_cid/file_dialog.rs:35–57`, `dialog_ffi.rs:115–117,148–172`, `utils.rs:15–34` | `rfd` initializes STA COM on the current caller thread, stores only the HWND, and passes it to `IModalWindow::Show`. It collapses all returned errors to `None`; the public result does not distinguish native failure from user cancel. |
| `rfd/Cargo.toml:39–58`, `xdg_desktop_portal/window_identifier/mod.rs:24–42` | Defaults enable portal + Wayland, not GTK. The Xlib portal path uses the XID without the display pointer; the Wayland path requires **both** live `wl_surface` and `wl_display` pointers. A bare Long cannot encode the backend/ownership contract. |
| `rfd/src/backend/xdg_desktop_portal.rs:82–113`, `linux/zenity.rs:80–108,142–154` | Failed/unavailable portal operation can invoke zenity. These zenity file/save commands do not forward the parent. Current public `rfd` has no strict-parent/no-unparented-fallback control. |
| `dispatch2/src/main_thread_bound.rs:8–97,145–173` | `MainThreadBound<T>` enforces marker-gated access and main-thread drop; `run_on_main` uses synchronous dispatch. Its documented caveats include missing runloop and lock/shutdown deadlock. It is a useful building block, not a lifetime acquisition proof. |

The JVM disassembly confirms this chain:

```text
ComposeWindow.getWindowHandle
  -> ComposeWindowPanel -> ComposeContainer -> rendering mediator/layer
  -> Skiko HardwareLayer.getWindowHandle
  -> useDrawingSurfacePlatformInfo / useDrawingSurfaceInfo
       lock drawing surface
       obtain native number inside callback
       close surface info, unlock, close surface
       return number
```

`ComposeWindow.dispose()` calls `JFrame.dispose()` and disposes its Compose panel.
Keeping the Java object alive therefore does not prevent explicit destruction of
its native peer. The drawing-surface borrow is already over when the getter
returns. JVM bytecode does **not** prove the native C/C++ pointer type, native
thread dispatch, or AWT-peer lifetime rules; those remain prerequisites for the
acquisition bridge.

## Native ownership contract

1. Distinguish an **explicitly absent parent** from an unavailable/stale/unsupported
   requested parent. The latter is a typed failure, not silently parent 0 or the
   currently focused unrelated window.
2. Bind each accepted launch to a logical parent identity and a native **generation**.
   Replacing/recreating the window invalidates its old binding. It must not cause
   an old launch to attach to another window that reuses the native number.
3. Acquire native ownership while the windowing system still guarantees the
   source borrow. An EDT snapshot/`isDisplayable` check, Java strong reference,
   mutex around the Long, or `dispatch_sync { retain(oldPointer) }` alone is not
   that guarantee.
4. Hold a valid binding through native show and result conversion. Release once,
   on the required native thread, after the final in-flight user of that binding.
5. Define parent-close behavior: reject a not-yet-shown launch; invalidate delivery
   and safely finish/cancel an already-visible sheet/dialog. If prompt native
   dismissal cannot be implemented using the chosen backend, state that limitation
   explicitly; coroutine cancellation is not native dialog dismissal.
6. Never synchronously wait for native-main work while holding a registry/AWT
   lock that the main thread needs. Never block the event thread through a wait
   that itself requires that event loop to complete. Shutdown/drain is part of
   ownership, not an untested destructor detail.

## Proposed bounded implementation sequence

### 1. Introduce an internal platform binding, keeping public facades

Use a conceptual `ParentBinding.None` or an owned `(platform, token, generation)`
binding, obtained from the actual `ComposeWindow`/peer on its supported acquisition
thread. A token is not a reinterpretation of the old raw Long. Keep public
packages, facade signatures, JNI names and legacy descriptors; any additive JNI
entry points/ABI version requirement need the build/consumer owner's review.

First verify the Skiko/AWT native peer API for an acquisition that extends the
borrow through ownership transfer. Possible approaches require review:

- A small JAWT/platform bridge that acquires/retains within the existing live
  drawing-surface/peer boundary, respecting its thread/lock restrictions.
- A registered native parent owner established while the window is known live,
  with a generation linked to the logical Java window and close/recreate events.

Enumerating live `NSApplication.windows` on main and matching a numeric pointer
before dereferencing can avoid blindly messaging an invalid address, but **does
not independently solve numeric reuse or prove it is the original logical parent**.
Do not present that shortcut as a complete acquisition/generation protocol.

### 2. AppKit: keep owners and borrowed use on native main

Once acquired safely, retain both `NSWindow` and its `NSView` in a marker-checked
main-thread owner, potentially `MainThreadBound`, rather than our unconditional
raw `Send/Sync` wrapper. Store only the owned binding/token in cross-thread config
state. At show time, on native main, validate generation, close state, and that the
retained view is still attached to the expected window **before** exposing a
temporary borrowed handle. Build and invoke the **synchronous** `rfd` path within
that same main-thread ownership scope; don't return a raw handle for later use.

The existing synchronous `rfd` path can retain the window when building the panel,
but it does not expose the actual panel or a cancellation handle. Guaranteed
close-driven sheet cancellation/result classification may need a narrow native
panel adapter or a separately attributed `rfd` enhancement, not a generic
`AsyncFileDialog` substitution. A change must preserve focus/modality and handle
native main-loop reentrancy.

Retain/release notifications and the last config lease must not hold registry
locks during native-main dispatch. `MainThreadBound::drop` dispatches synchronously:
either arrange explicit main-thread disposal while the app loop is alive or
design a tested release/drain protocol. Moving a deadlock into `Drop` is not a fix.

### 3. Windows: prove the actual HWND owner thread and destruction contract

Do not assume AWT EDT equals the native HWND-owning toolkit thread. Measure the
actual owner, dispatch there through a supported peer/native mechanism, and keep
COM apartment requirements explicit. `IsWindow` is only a point-in-time query;
it neither retains an HWND nor prevents handle reuse. Holding a Java reference or
starting another STA worker is also not parent lifetime ownership.

Define and test how close/dispose/recreate is coordinated with modal use. If
cross-thread HWND use is intentionally supported by an adapter, its proof must
come from the relevant native contract and runtime tests rather than suppressing
`raw-window-handle`'s owning-thread premise. `rfd` currently discards HRESULT error
details, so strict failure-versus-cancel handling also needs an adapter/dependency
change. Windows is not certified by Linux Rust compilation.

### 4. Linux: identify backend; don't manufacture Wayland pointers

For an established X11/XWayland AWT backend, use the actual XID in the portal
identifier and exercise real compositor/portal parenting. XID destruction/reuse
is a protocol/runtime concern, not automatically a dangling-memory proof. Native
Wayland needs a supported source of both surface/display and an exported parent
handle lifetime; the current Long-only wrapper cannot provide that.

The existing zenity fallback does not preserve parenting. A strict parent promise
therefore requires a supported backend selection/error policy, parent-aware
fallback where supported, or a typed unsupported/unavailable result. Do not merely
set all Linux parents to 0 or advertise Wayland parenting because the Cargo
`wayland` feature compiles. Backend changes are separate from the config registry
and require focused review rather than a silent switch to GTK.

## Verification plan and acceptance evidence

| Layer | Required checks; none are claimed by this plan |
|---|---|
| Pure owner protocol | Deterministically stop before acquisition, after acquisition/before native show, during show and before final release. Race cancellation, double close, disposal and generation replacement. Assert exact acquisition/release counts, no stale token reuse, no delivery after disposal, and typed failure for requested-but-unavailable parent. These tests alone do not prove native ownership. |
| JVM/peer acquisition | Actual visible `ComposeWindow`, immediate launch, two parents, parent swap and dispose/recreate. Record EDT/native owner thread and native identity/generation without guessing. Verify the live borrow spans ownership transfer. Test direct `dispose()`, not only a cooperative close callback. |
| macOS native | Real NSWindow/NSView and visible pick/folder/save panels. Main Thread Checker plus supported sanitizer/lifetime instrumentation; close/recreate in every acquisition/show gap; detach/change content view; repeated modal cycles; nested callbacks; focus restoration; shutdown while work is pending. Track retained-owner release on native main after the last show lease. |
| Windows native | Real AWT parent HWND, recorded owner thread/COM apartment, visible owned dialogs, close/recreate and focus/stacking, forced native dialog failure distinct from cancel, repeat launches after cancellation and app shutdown. Include supported Windows architectures in packaged JNI consumers. |
| Linux native | X11 and XWayland with a real portal/compositor; native Wayland only if a valid surface/display acquisition is implemented. Inspect actual portal parent identifier and modality. Exercise portal unavailable, zenity fallback, parent destruction/reuse and no-parent launch; assert no silent unparented fallback under a strict-parent request. |
| Packaging/compatibility | Immutable source SHA, host-specific native payload hashes, new/retained JNI symbols, mismatched payload rejection, JVM facade/API dump and packaged consumer. Log exact backend/toolchain/test counts rather than using `NO-SOURCE` or compilation as runtime evidence. |

The historical Linux evidence comprised five Rust registry/path tests and two
**parent-0, non-GUI** JNI smoke tests described in [IO.md](IO.md). They must remain
green, but they do not execute this plan's native-parent acceptance criteria.

**Implementation boundary still outstanding:** a supported, generation-safe
native-parent acquisition from the window peer, native close/dispose coordination,
strict backend/error behavior where promised, and actual platform runtime tests.
Do not close IO-023 or satisfy the preview gate with this document alone.
