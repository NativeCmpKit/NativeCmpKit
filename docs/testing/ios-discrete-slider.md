# iOS discrete slider (#133 / UI-028)

`AdaptiveSlider` uses the shared `SliderValueDomain` and input implementation for
Cupertino and Liquid Glass. `steps` counts interior points. Zero selects continuous
input. Pointer, keyboard and accessibility requests snap to the same numeric grid,
with ties selecting the greater value in both layout directions. The public
`LiquidGlassSlider` entry point uses continuous input.

Taps request a value atomically and finish once. Rendering follows the caller's
value, so a later owner update cannot compete with a tap animation writing back
into state. Horizontal drag starts after touch slop and cancellation pairs the
interaction without reporting completion. Dense grids keep numeric snapping and
omit dense decorative ticks.

Run `SliderValueDomainTest` and `CupertinoSliderInteractionTest` on desktop. On
pre-26 and 26+ iOS, use steps 0, 1 and 3 with positive, negative and crossing-zero
ranges. Check endpoint taps, half-step ties, RTL, visual progress, drag cancellation,
keyboard and VoiceOver. Change the value programmatically, tap within the same
cell, then drag and tap in quick succession. Record callbacks while changing the
range, steps, width, direction, enabled state and interaction source. Repeat while
navigating away or replacing the control. Check that the iOS 26 path still renders
glass effects and that dense grids remain responsive.
