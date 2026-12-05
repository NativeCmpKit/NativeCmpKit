# Native parent and filter fixtures

These tests require the real host JNI library. A skipped host case supplies zero native executions.
`NativeParentWindowBoundaryTest` additionally requires `NATIVECMPKIT_NATIVE_UI_TESTS=true`
(or `-Dnativecmpkit.test.nativeUi=true`), a foreground desktop, MSVC on Windows or Xcode on macOS.
It compiles a small test-only observer from `resources/` outside the repository; it never replaces
the chooser. The macOS observer records `NSThread.isMainThread` inside the actual sheet
presentation and completion calls. Run the JVM with Xcode's `libMainThreadChecker.dylib`
in `DYLD_INSERT_LIBRARIES` for independent Main Thread Checker coverage; the test reports
whether that injection was configured, without claiming that configuration is checker evidence.

## Linux lifetime boundary

OpenJDK 17's `sun.awt.X11.XToolkit` is an X11 client, including in a Wayland desktop session
through XWayland. It supplies an `x11:` portal parent, not a `wayland:` export. The adapter:

1. Acquires the top-level XID on the EDT while JAWT has the surface locked.
2. Retains the Java owner and the **exact peer generation**, not the native X11 window.
3. Checks the request and peer immediately before sending the portal call, every 100 ms
   while waiting, and before delivering a result. Retirement requests portal `Close`.
4. Does not prevent native destruction between a lifetime check and portal processing.
   A Close request is asynchronous; it is not an assertion of immediate compositor teardown.

`LinuxPickerBackendWitnessTest` requires an actual Wayland-session socket and records the
actual toolkit. `NativeLinuxPortalFunctionalityTest` exercises the parented adapter using
`OwnedPickerPortal`'s private D-Bus, real GTK backend, owned display and backend PID.
The existing Compose lifetime fixture exercises retirement while the actual portal is visible.
Xvfb execution is X11 evidence only, even when a test name mentions Wayland.

Native `sun.awt.wl.WLToolkit` remains explicitly unsupported. The examined
[JetBrains WLToolkit snapshot](https://android.googlesource.com/platform/external/jetbrains/JetBrainsRuntime/+/e2a6f370a4f2a78b7adf413f64ed0107de8ba8de/src/java.desktop/unix/classes/sun/awt/wl/WLToolkit.java)
uses its own display/event queues. A raw surface or display address, a second libwayland
connection, or a syntactically valid `wayland:` string does not establish an owned
`xdg_exported_v2` handle. Implementing that path requires a versioned toolkit contract
for surface lifetime, export callback dispatch, cancellation and export destruction.
No reflected pointer is accepted as such an export. See also the
[OpenJDK Wakefield description of XWayland compatibility](https://cr.openjdk.org/~prr/javaone/2022/wakefield/wakefield_bof.pdf).

## Filter boundary

The JVM MIME resolver must resolve every requested MIME entry or throw; registered custom
MIMEs and literal extensions remain supported. Native config admission rejects null entries,
glob syntax and filter separators so the same extension cannot mean different filters on
portal, COM and AppKit. Explicitly absent filters remain unfiltered.

`filters.rs` has standalone unit tests. Platform Rust tests inspect the exact portal variant,
UTF-16 COM spec, and Foundation array used by their production builders. The real AppKit
sheet fixture reads `allowedFileTypes` back. The real portal fixture selects **all visible rows**
from a directory with modern image/custom extensions and a rejected text file; passing an
explicit path into the location box would not prove listing exclusion. These are extension
filters, not content/MIME sniffing or an authorization boundary.

The Windows fixture observes a PID-owned native `#32770` dialog attached to its exact titled
JFrame before disposal or cancellation. It separately verifies pre-show staleness,
show-time destruction, and foreground restoration to the surviving parent after cancellation.
Destroying a parent cannot restore focus to that destroyed HWND.
