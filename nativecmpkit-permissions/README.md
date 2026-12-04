# Permission observations

`PermissionState.status` and Boolean request results describe authorization for the
whole named permission. Use `PermissionState.details` to inspect partial scope and
prerequisites. Observations and lifecycle refreshes never launch another permission
prompt or generate another explicit request callback.

## Android media

On API 33 and later, `Gallery` requests both image and video authorization;
`ReadImage` and `ReadVideo` request their respective scope. On API 34 and later,
every visual-media request also includes `READ_MEDIA_VISUAL_USER_SELECTED`. This
opts into Android's partial-media contract instead of the compatibility behavior
that can temporarily report broad grants for a selection during a foreground
session. Declare the applicable media permissions in the app manifest.

Selected-only access reports `Limited` and a false full-scope Boolean. A Gallery
request with images granted but videos denied also reports `Limited`. A full grant
may include the selected-media permission too; the image/video grants determine
full access. Resuming the owner refreshes all of these observations.

## Android location and request history

`details.missingManifestPermissions` lists the required location declarations
absent from the installed package. An empty list means the declarations were
observed and present; null means they were not observed or are not applicable.
Missing declarations report `ConfigurationError` requestability and request outcome,
and the affected native request is not launched. Fine location requests on API 31+
include both coarse and fine permissions.

`details.locationServicesEnabled` observes the independent system Location switch.
Turning Location off does not revoke runtime authorization: a granted state can
therefore have `locationServicesEnabled == false`. The app can direct users to
system Location settings separately from app permission settings.

Android background authorization follows both OS and target SDK. Before API 29 it
is not a separate permission. On API 29+ a target below 29 inherits background scope
from foreground authorization. Target 29 uses a separate background request after
foreground succeeds. API 30+ with target 30+ reports `SettingsOnly` after foreground
authorization, leaving the educational/settings flow to the app.

`details.requestHistory` records native results observed by this library, persisted
per Android permission. Cancellation, a passive observation and a skipped request
do not create denial history. A positive rationale flag remains requestable. After
an observed denial, a false rationale flag reports `SettingsOnly`; partial-media
reselection and approximate-to-precise upgrades remain requestable. With no observed
history, false rationale remains `Unknown`: Android cannot distinguish a genuinely
never-asked permission from a permanent denial requested elsewhere. A later grant
in Settings changes current access without rewriting the historical request result.

## iOS background location

An active Always request stays pending through `NotDetermined` and `WhenInUse`.
The latter can represent a staged upgrade or Allow Once; Core Location does not
identify which at that point. `Always`, `Denied`, and `Restricted` resolve the
request. An unresolved upgrade is bounded by a 60-second timer and reports
`TimedOut`, not a definitive denial. The Boolean remains false unless Always is
authorized. Settings refresh and the timeout both recheck authorization, and stale
delegate/timer callbacks cannot emit a second result. A later Settings grant after
timeout updates the observed status without replaying the expired request.
