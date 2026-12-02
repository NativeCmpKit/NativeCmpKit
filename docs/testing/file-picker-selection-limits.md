# File picker selection limits

`FilePickerSelectionMode.Multiple(maxItems)` accepts a positive count or
`null` for unlimited. Zero and negative counts throw
`IllegalArgumentException` at construction. The companion form
`FilePickerSelectionMode.Multiple` is the default unlimited mode.

Android caps Photo Picker requests at the platform maximum where applicable and
routes a limit of one through a single-result contract. The launcher uses the
limit captured at launch to truncate results in selection order before creating
`KmpFile` wrappers. This also applies when AndroidX produces an
`ACTION_OPEN_DOCUMENT` fallback intent.

The shared regression tests exercise the validation and truncation helpers. The
Android host tests call the public Compose launcher, inspect the AndroidX intents,
and dispatch an oversized result through the AndroidX parser. On Robolectric
API 35 they exercise the Photo Picker intent, and on API 28 they exercise the
document fallback. The tests cover `null`, `-1`, `0`, `1`, `2` and
`Int.MAX_VALUE`, including a cap change while a result is pending.

Device selection UI and the Desktop, iOS, JS and WasmJS platform-specific
selection paths require their own runtime evidence. See
[the TASK-11 verification record](../development/android-io-nav-geo-icons-verification-20261202.md)
for executed test counts.
