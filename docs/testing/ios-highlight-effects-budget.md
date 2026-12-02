# iOS highlight resource lifetime and effects budget (#162 / UI-041)

`InteractiveHighlight` constructs its drawing shader only when the drawing
modifier runs with positive press progress and nonzero bounds. Gesture-only
users such as `LiquidGlassButton` can read the animation state while keeping the
drawing shader unallocated. The helper reuses its shader effect across pressed
frames, closes each temporary draw shader, and disposes its owned effect and
jobs when retired. SkSL compilation capability is probed separately. If creating
the highlight shader fails, the drawing path uses a solid highlight.

## Qualification

1. Compare a 100-button screen on the baseline and candidate. Record shader
   construction counts, allocation stacks, peak and retained memory, first
   composition and first press. Include gesture-only buttons, an idle drawing
   modifier, repeated pressed draws, and disposing and recreating owners. Run
   `InteractiveHighlightResourceLifecycleTest` in the UIKit harness.
2. Measure median and tail frame times, dropped frames, CPU/GPU utilization and
   overdraw on supported older and current Apple hardware. Exercise idle,
   scrolling backgrounds, repeated input and route transitions. Record device,
   OS, build revision, configuration, warm-up and sample counts before proposing
   an effects budget.
3. Exercise Reduce Motion and Reduce Transparency separately and together,
   including settings changes while the control is visible. Check light/dark
   appearance, static and scrolling backgrounds, supplied and absent backdrop,
   disabled controls, cancellation and disposal. Inspect VoiceOver and Switch
   Control for the related UI-029 accessibility gate. Record the actual effects
   and interaction behavior.
