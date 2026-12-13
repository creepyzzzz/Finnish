package com.basharat.neet.ui.theme

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiTheme

/*
 * The app's animated background: four very large, very soft colour fields drifting over a near-white
 * (light) or near-black (dark) base. See research/background-research.md for the reasoning.
 *
 * Cost control:
 * - One AGSL pass per page (API 33+). Time is a State read only in the draw phase: a tick redraws, never recomposes.
 * - The clock ticks ~24 times a second (movement per tick is far below a pixel), only while the activity is
 *   RESUMED, and not at all under reduce motion (system animator scale 0) or below API 33.
 * - Below API 33: a static composition of radial gradients, drawn once.
 */

/** Seconds of drift time, shared by every page so a push never shows a jump. */
val LocalBackdropClock = staticCompositionLocalOf<State<Float>> { mutableFloatStateOf(0f) }

/**
 * Page "veil": the grouped background at partial alpha. Pages pass it to Mochi scaffolds as their background,
 * so the drift shows through softly and Mochi's top bar keeps a translucent fill over scrolled content.
 */
val LocalPageVeil = compositionLocalOf { Color.Transparent }

private const val TickMillis = 42L // ~24 updates a second

/** The shared drift clock. Starts at a phase from the wall clock so each launch looks a little different. */
@Composable
fun rememberBackdropClock(): State<Float> {
    val time = remember { mutableFloatStateOf(((System.currentTimeMillis() / 1000L) % 3600L).toFloat()) }
    val reduce = mochiReduceMotion()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(reduce, lifecycle) {
        if (reduce || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = withFrameNanos { it }
            while (true) {
                delay(TickMillis)
                val now = withFrameNanos { it }
                // Cap a long gap (e.g. a dropped frame burst) so the field never visibly jumps.
                time.floatValue += ((now - last) / 1_000_000_000f).coerceAtMost(0.1f)
                last = now
            }
        }
    }
    return time
}

/** Provides the clock and the veil for everything below. Call once at the app root, inside the Mochi theme. */
@Composable
fun ProvideBackdrop(content: @Composable () -> Unit) {
    val clock = rememberBackdropClock()
    val veil = MochiDefaults.groupedBackground().copy(alpha = if (MochiTheme.colorScheme.isDark) 0.35f else 0.4f)
    CompositionLocalProvider(LocalBackdropClock provides clock, LocalPageVeil provides veil, content = content)
}

/** A full page with the animated background behind [content]. Every page draws its own, so pushes stay opaque. */
@Composable
fun NeetPage(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.fillMaxSize()) {
        NeetBackdrop(Modifier.matchParentSize())
        content()
    }
}

@Composable
fun NeetBackdrop(modifier: Modifier = Modifier) {
    val palette = if (MochiTheme.colorScheme.isDark) DarkPalette else LightPalette
    val shader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) rememberDriftShader() else null
    if (shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ShaderBackdrop(shader, palette, LocalBackdropClock.current, modifier)
    } else {
        StaticBackdrop(palette, modifier)
    }
}

/** Base plus four blob colours, and where each blob rests (fractions of the page). */
private class Palette(val base: Color, val blobs: List<Color>, val strength: Float)

// Light: near-white with pale lavender, peach, mint and sky. Dark: near-black with deep indigo, teal, plum, navy.
private val LightPalette = Palette(
    base = Color(0xFFF7F7FA),
    blobs = listOf(Color(0xFFE4DCFF), Color(0xFFFFE2D3), Color(0xFFD8F3E6), Color(0xFFD9E8FF)),
    strength = 0.95f,
)
private val DarkPalette = Palette(
    base = Color(0xFF050507),
    blobs = listOf(Color(0xFF17123A), Color(0xFF062424), Color(0xFF240F26), Color(0xFF0B1834)),
    strength = 0.8f,
)

private val BlobRest = listOf(Offset(0.18f, 0.16f), Offset(0.88f, 0.30f), Offset(0.28f, 0.78f), Offset(0.82f, 0.92f))

/** Compiles the AGSL once per page; null (static fallback) if this device's compiler ever rejects it. */
@Composable
private fun rememberDriftShader(): Any? = remember {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        runCatching { RuntimeShader(DriftShader) }.onFailure { android.util.Log.e("NeetBackdrop", "AGSL rejected", it) }.getOrNull()
    } else {
        null
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun ShaderBackdrop(shaderAny: Any, palette: Palette, clock: State<Float>, modifier: Modifier) {
    val shader = shaderAny as RuntimeShader
    val brush = remember(shader) { ShaderBrush(shader) }
    Spacer(
        modifier
            .fillMaxSize()
            .drawBehind {
                if (size.width <= 0f || size.height <= 0f) return@drawBehind
                try {
                    shader.setFloatUniform("uSize", size.width, size.height)
                    shader.setFloatUniform("uTime", clock.value) // draw-phase read: ticks redraw only
                    shader.setFloatUniform("uStrength", palette.strength)
                    shader.setColorUniform("uBase", palette.base.toArgbLong())
                    shader.setColorUniform("uC0", palette.blobs[0].toArgbLong())
                    shader.setColorUniform("uC1", palette.blobs[1].toArgbLong())
                    shader.setColorUniform("uC2", palette.blobs[2].toArgbLong())
                    shader.setColorUniform("uC3", palette.blobs[3].toArgbLong())
                    drawRect(brush)
                } catch (_: IllegalArgumentException) {
                    drawRect(palette.base) // a rejected uniform: plain base colour instead
                }
            },
    )
}

private fun Color.toArgbLong(): Long = android.graphics.Color.pack(red, green, blue, alpha)

/** API < 33 and nothing to animate with: the same palette as soft radial fields, drawn once. */
@Composable
private fun StaticBackdrop(palette: Palette, modifier: Modifier) {
    Spacer(
        modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(palette.base)
                val r = size.maxDimension * 0.62f
                palette.blobs.forEachIndexed { i, c ->
                    val p = BlobRest[i]
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(c.copy(alpha = palette.strength * 0.85f), c.copy(alpha = 0f)),
                            center = Offset(p.x * size.width, p.y * size.height),
                            radius = r,
                        ),
                    )
                }
            },
    )
}

/**
 * AGSL. Each blob is a wide Gaussian on a slow Lissajous path (periods of roughly 50-90 s). Coordinates are
 * scaled by the aspect ratio so blobs stay round on a tall phone. A fixed per-pixel dither (±0.5/255) keeps the
 * very low-contrast gradients free of banding; it does not change over time, so there is no shimmer.
 */
private const val DriftShader = """
uniform float2 uSize;
uniform float uTime;
uniform float uStrength;
layout(color) uniform half4 uBase;
layout(color) uniform half4 uC0;
layout(color) uniform half4 uC1;
layout(color) uniform half4 uC2;
layout(color) uniform half4 uC3;

float blob(float2 p, float2 c, float r) {
    float2 d = p - c;
    return exp(-dot(d, d) / (r * r));
}

float hash(float2 p) {
    return fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453);
}

half4 main(float2 frag) {
    float aspect = uSize.x / uSize.y;
    float2 p = frag / uSize;
    p.x *= aspect;
    float t = uTime;

    float2 c0 = float2(aspect * (0.18 + 0.16 * sin(t * 0.110)),        0.16 + 0.10 * cos(t * 0.090));
    float2 c1 = float2(aspect * (0.88 + 0.12 * cos(t * 0.080 + 1.3)), 0.30 + 0.14 * sin(t * 0.120 + 0.7));
    float2 c2 = float2(aspect * (0.28 + 0.18 * sin(t * 0.070 + 2.1)), 0.78 + 0.10 * cos(t * 0.100 + 1.9));
    float2 c3 = float2(aspect * (0.82 + 0.14 * cos(t * 0.090 + 3.4)), 0.92 + 0.08 * sin(t * 0.075 + 2.6));

    float r = 0.42;
    half3 col = uBase.rgb;
    col = mix(col, uC0.rgb, half(blob(p, c0, r) * uStrength));
    col = mix(col, uC1.rgb, half(blob(p, c1, r * 0.95) * uStrength));
    col = mix(col, uC2.rgb, half(blob(p, c2, r * 1.05) * uStrength));
    col = mix(col, uC3.rgb, half(blob(p, c3, r) * uStrength));

    col += half((hash(frag) - 0.5) / 255.0);
    return half4(col, 1.0);
}
"""
