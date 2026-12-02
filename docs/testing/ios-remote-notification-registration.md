# iOS remote notification registration

`RemoteNotificationPermissionHelper` starts APNs registration for authorized,
provisional and ephemeral authorization, including authorization acquired before
this helper was created or through the local-notification permission. Undetermined
authorization still requests alert, badge and sound access first. Denied, unknown
and unsuccessful authorization do not register.

The remote helper starts notification-center work, registration and result callbacks
on the main queue. A successful Boolean callback means notification authorization
succeeded and registration was requested before the callback. It does not mean APNs
returned a token. Applications still own `didRegisterForRemoteNotificationsWithDeviceToken`
and `didFailToRegisterForRemoteNotificationsWithError`, their entitlement setup and
server token handling. Each successful explicit remote permission request invokes
registration once; there is no process-global cache suppressing later requests.
Status queries do not register. Local-notification behavior and public signatures
are unchanged.

## Verification

The notification helper tests use a controlled dispatcher, fake notification
center and registration spy. They cover existing authorization levels, fresh
grants and refusals, out-of-order overlapping requests, passive queries and
inline completion. The Compose batch tests cover both alias orders, callback
replacement and disposal before the native result.

Run the notifications `iosSimulatorArm64Test` task through the repository
verification workflow. On a device, verify fresh grant and refusal, local
authorization followed by remote registration, and APNs delegate delivery
with the host's signing entitlements. Record registration attempts separately
from token delivery.
