# iOS location request ownership (#21 and #109)

The location helpers retain their Core Location manager, delegate, and pending
callbacks. `NotDetermined` and unknown authorization updates leave the request
pending. Overlapping requests on the same helper share the prompt. Disposal
detaches the delegate, cancels the timer and invalidates old callbacks. A native
launch failure retires its pending request so a later launch can retry.

A background request that starts at When In Use calls
`requestAlwaysAuthorization()`. Repeated When In Use updates keep that explicit
upgrade pending. A transition to Always grants background access. A request that
starts at Not Determined can finish with When In Use and no background grant.
Unresolved requests time out after 60 seconds and report `TimedOut`; subsequent
status reads still reflect the operating system's authorization. FineLocation
continues to require precise authorization, and CoarseLocation accepts
approximate service.

Run the controlled foreground/background helper and Compose ownership tests
in the location and background-location `iosSimulatorArm64Test` tasks. For
operating-system evidence use a fresh installation, valid host usage
descriptions and an owned iOS host. Record a foreground grant, an explicit
Always upgrade, denial and unchanged When In Use, and disposal before a
terminal delegate update. Verify callback counts and a settings refresh
independently from the authorization dialog.
