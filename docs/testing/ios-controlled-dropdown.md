# Controlled iOS dropdown (#131 / UI-025)

`AdaptiveDropDown` anchors the native UIButton menu to the Compose layout on
iOS 17.4 and later. Earlier versions use the required Material3 content slot.

`expanded` owns visibility. Opening emits no dismissal callback. A native close
can emit one callback after the animation, while caller-driven close and disposal
suppress it. A new open waits for the previous close to complete. When a descriptor
changes, the current menu retires and a still-expanded owner gets the latest menu.
Top-level and nested descriptor snapshots protect against reordering, duplicate
titles, callback-only replacement and mutation of a supplied list. Each opening
accepts at most one action from its current presentation.

Run `DropDownActionStateTest`, `DropDownPresentationStateTest` and
`DropDownAvailabilityTest` through the UI module's host tests. Run
`NativeDropDownLifecycleTest` in the UIKit application harness. In the native
matrix, exercise owner close/reopen during opening and closing, outside dismissal,
item selection, model replacement, blank and duplicate titles, disabled items,
and disposal during the animation. Record callback ordering and cardinality.
Verify offset and RTL in a nested layout and after resizing or rotation. Exercise
the Material fallback on a supported pre-17.4 runtime and check VoiceOver and
caller-specified popup behavior on the native branch.

The coordinator can retry after a rejected configuration. A request ignored by
UIKit without any configuration, display or end callback still needs native
investigation.
