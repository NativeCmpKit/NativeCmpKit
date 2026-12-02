# Internal iOS expandable FAB (#161 / UI-039)

With nonempty native items on iOS 26+, the FAB uses a Compose-owned `UIKitView`.
The host uses 50 dp for the main button and adds 62 dp per option while expanded,
subject to caller constraints. The caller positions the FAB and supplies scaffold,
safe-area and keyboard insets. Empty native lists and older iOS use the Material
fallback.

Changing models, density or image direction rebuilds the buttons at the current
expansion state. Retired buttons lose their targets, animations, interaction
and accessibility. The current main button exposes its expansion state, and
collapsed options are hidden from accessibility. Titles supply labels, with
action labels for blank titles. Transparent space passes through the native host.

Run `ExpandableFABManagerTest` with the UIKit application harness. The tests
control input and use immediate animations. On iOS 26+, replace models while
opening, expanded, closing and collapsed. Verify the latest button targets
and labels and compare real touch hit regions against transparent gaps.
Exercise caller modifiers, tight bounds, RTL, rotation, keyboard insets and
placement above a tab bar. Use VoiceOver to verify focus and activation across
replacement and navigation. Run the empty-list and pre-26 fallback cases.
