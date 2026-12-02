# iOS permission batches (#20 / PERM-008)

An iOS batch reports one complete map in first-seen logical permission order.
Duplicate permissions collapse by identity, an empty batch emits an empty map,
and taps during an active batch share a single completion. Launching an
individual child still emits a single-entry map through the latest callback.

| Logical permissions | Authorization order |
| --- | --- |
| Camera and Microphone | Separate prompts in first-seen order |
| FineLocation and CoarseLocation | Shared When In Use authorization |
| BackgroundLocation | Always authorization after any requested When In Use group |
| Gallery, ReadImage and ReadVideo | Shared photo library read/write authorization |
| Notification and RemoteNotification | Shared authorization, with the remote helper performing APNs registration if requested |

The registry overload accepts an authorization key, dependencies on other
requested keys, and representative priority. Missing keys add no prompts.
Cycles fail before any helper is constructed. Custom helpers registered with
the original overload keep separate authorization. Each state resolves its
own snapshot, so a precise-location denial can coexist with an approximate
grant. An explicit local notification request uses the local helper even when
the batch also includes RemoteNotification.

On the owning queue, disposal invalidates outstanding answers and retires all
helpers, including when a disposer throws. Observation and native request errors
retain the existing `Failed` outcome. Application callback errors surface after
the operation releases ownership.

The common suites test planning, ordered dispatch, stale answers, reentry,
callback failure and disposal. Use the core, location and notifications
`iosSimulatorArm64Test` tasks on a Mac for the controlled native-adapter and
Compose cases, with the repository's authorized verification workflow. Use a
fresh iOS installation to verify real camera and microphone prompts, a
foreground/background location batch, and both notification input orders.
Compare native prompt order with callback map order and record each member's
status and the number of callbacks.
