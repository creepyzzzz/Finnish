# Animated background research (NEET Tracker v0.2.0)

Goal: a premium, very slow, low-contrast animated background behind all pages. Light = mostly white with soft
pastel drift; dark = near-black with a faint moving tint. Cheap on battery, paused in background, static under
reduce-motion, AGSL on API 33+ with a static fallback below.

Researched 13 Dec 2026.

## What exists (2025-2026)

| Option | What it is | Verdict for us |
|---|---|---|
| Compose `MeshGradientPainter` (androidx.compose.ui.graphics) | First-party Painter, bicubic mesh, uses hardware `Canvas.drawMesh`. Docs: https://developer.android.com/develop/ui/compose/graphics/draw/mesh-gradient | Still in the Compose UI **alpha** channel (https://proandroiddev.com/mesh-gradients-in-jetpack-compose-a8a6795eb8ee). We pin the Compose BOM 2025.04.01 + Mochi; moving to an alpha Compose UI is not worth it. Revisit when stable. |
| Hand-written AGSL `RuntimeShader` | One fragment pass, uniforms for time/size/colours. | **Chosen.** Cheapest per frame (one full-screen pass, a few `mix`/`exp`), zero dependencies, full control of palette. Needs a fallback below API 33. |
| om252345/composemeshgradient (https://github.com/om252345/composemeshgradient) | SwiftUI-like mesh gradient library, 2025. | Extra dependency for a 40-line shader. Not needed. |
| mikepenz/HypnoticCanvas (https://github.com/mikepenz/HypnoticCanvas) | `Modifier.shaderBackground(MeshGradient(...))`, Brush fallback < 33. | Nice API, but its mesh shader is high-contrast and fast by default; we'd still tune everything. Not needed. |
| AndroidPoet/mirage (https://github.com/AndroidPoet/mirage), paper-shaders-android (https://github.com/AndreFrelicot/paper-shaders-android) | Collections of AGSL shaders (mesh gradient, metaballs...). | Good references for structure; too much for one background. |
| Stacked `Brush.radialGradient` layers | The classic workaround. | Several full-screen alpha layers = more fill per frame (worse p99, per the benchmark write-up below). Used only as the **static** fallback (drawn once, no animation). |
| sinasamaki mesh modifier (https://www.sinasamaki.com/mesh-gradients-in-jetpack-compose) | Mesh drawn with vertices. | Good explainer; not needed. |

Reference write-up with a performance comparison (MeshGradientPainter vs AGSL vs stacked radials) and the
pitfalls list we follow: https://dev.to/sivavishnu_r_1ee8971ed42d/liquid-backdrops-animated-mesh-gradients-in-jetpack-compose-from-first-vertex-to-shipped-component-5bdb
(Nov 2026). Key points taken from it:
- AGSL is the cheapest of the three because it is one fragment pass.
- Read the animated time **only in the draw phase** (inside the draw lambda), never in the composable body,
  so each tick invalidates draw only, never recomposition.
- Remove opaque containers above the background (pay once, see it).
- Gate the clock on lifecycle and on system animator scale 0.
- AGSL follows the GLSL ES 1.00 subset: avoid dynamic indexing of uniform arrays.

Apple reference for the look: SwiftUI `MeshGradient` (iOS 18) https://developer.apple.com/documentation/swiftui/meshgradient
and WWDC24 "Create custom visual effects with SwiftUI" https://developer.apple.com/videos/play/wwdc2024/10151

## Design decisions

- **Look:** four large soft colour fields ("blobs") on slow Lissajous paths over a base colour. Weight per blob is a
  wide Gaussian, so there are no edges, only drift. Light base #F6F6F9 with very pale lavender, peach, mint and sky.
  Dark base #050507 with deep indigo, teal, plum and navy at a few percent luminance. Fine noise dither (±0.5/255)
  stops banding on low-contrast gradients.
- **Speed:** one full drift cycle is minutes, not seconds (~0.02 rad/s base). You notice it only if you look.
- **Frame rate:** the shader time is a state updated ~24 times a second (not every 120 Hz vsync) and read only in
  draw. Movement per frame is far below a pixel, so 24 fps looks continuous and costs a fraction of 120 fps.
- **One clock for all pages:** pages draw their own background (so page transitions stay opaque) but share one
  time source from the app root, so the background is continuous across a push.
- **Pause:** the clock runs only while the activity is RESUMED (`repeatOnLifecycle`). In the background nothing ticks.
- **Reduce motion:** `mochiReduceMotion()` (Mochi follows Settings.Global animator scale = 0, live) -> static frame.
- **API < 33:** static radial-gradient composition drawn once (no animation).
- **Readability:** content cards keep Mochi's solid grouped containers. The page "veil" (grouped background at
  partial alpha) sits between the shader and content and is also used by Mochi's top bar fill, so titles stay legible.
