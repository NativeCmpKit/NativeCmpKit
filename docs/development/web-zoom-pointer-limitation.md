# Browser CSS Zoom Pointer Offset (Upstream Compose Multiplatform Web Limitation)

## Summary

Nativra's cross-browser WebDriver verification (`scripts/ci/cross_browser_verify.py` via `.github/workflows/cross-browser-verify.yml`) validates both `sample:web-js` and `sample:web-wasm` across **Chromium**, **Firefox**, and **WebKit** under CSS zoom levels (`0.75`, `1.0`, `1.25`, `1.5`).

Two distinct layers are tested:

1. **Nativra WebView `<iframe>` overlay and focus management (PASSES at all zoom levels):**
   - Overlay geometry stays aligned with the host container across all zoom levels.
   - Hit-testing lands on the `<iframe>`, focus is retained inside the frame, focus returns cleanly to the canvas after blur, and iframe disposal detaches cleanly.
2. **Compose Multiplatform Web `<canvas>` pointer routing under non-1.0 CSS `zoom` (Upstream Engine Limitation):**
   - At `zoom = 1.0`, canvas geometry, backing-store density, window resize tracking, trusted pointer clicks, and keyboard navigation (`Enter`) all pass across Chromium, Firefox, and WebKit on both JS and WasmJS bundles.
   - At non-1.0 `document.documentElement.style.zoom` (`0.75`, `1.25`, `1.5`), canvas geometry scaling and consistent backing density pass, and resetting zoom back to `1.0` restores full pointer and keyboard interactivity (`neutral_recovery_passed = true`).
   - However, while `document.documentElement.style.zoom != 1.0`, trusted W3C WebDriver pointer events reach the Compose `<canvas>` (`trustedCanvasPointerDowns` increments) but Compose Multiplatform Web / Skiko's internal canvas pointer handler translates coordinates without normalizing by CSS `zoom`, causing hit-testing to miss Compose semantics targets.

## Automated Guard Policy

Because this pointer misrouting resides inside Compose Multiplatform Web / Skiko's `<canvas>` input dispatch rather than in Nativra library code:

- `scripts/ci/cross_browser_verify.py` records `zoomed_pointer_passed` and `known_upstream_compose_css_zoom_limitation_observed` explicitly without faking pointer success.
- `css_zoom_guard_passed` enforces a strict fail-closed guard:
  - At `zoom = 1.0`, both geometry scaling and trusted pointer navigation **must** succeed.
  - At `zoom != 1.0`, geometry scaling **must** succeed and the trusted pointer **must** reach the `<canvas>` (or hit the Compose target once fixed upstream).
  - Returning to `zoom = 1.0` **must** pass `neutral_recovery_passed` (resize, pointer click, and keyboard `Enter` navigation) with zero console/page errors.
- If a future Compose Multiplatform Web release resolves CSS `zoom` coordinate normalization, `samples_zoomed_pointer_passed` will automatically flip to `true` and `known_upstream_compose_css_zoom_limitation_observed` to `false`.
