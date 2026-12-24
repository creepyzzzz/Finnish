package com.basharat.neet.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity

/**
 * "A ripple through the list" (v0.28.0, creative moment #8). A tick on Today drops a ring of water at the check: the
 * ring runs outward over the page, the rows bend as its crest passes (refraction: the page is sampled a few dp off
 * along the ring's normal) with a faint highlight on the crest, and it fades out within [DurationS].
 *
 * One AGSL pass as the page layer's RenderEffect (Android 13+), up to three rings at once (three uniforms, no arrays:
 * AGSL can't index uniform arrays dynamically). Zero cost at rest: no RenderEffect at all while no ring is running,
 * and the frame clock runs only while one is. Older Android, Effects > Ticks > Ripple off, or Reduce Motion: nothing.
 */
@Stable
class TickRippleState {
    /** Effects > Ticks > Ripple and not Reduce Motion (set by the screen). */
    var enabled = true
    internal val x = FloatArray(Max)
    internal val y = FloatArray(Max)
    internal val start = LongArray(Max)
    internal var next = 0
    internal var origin = Offset.Zero
    /** Bumped by [launch]; the clock restarts on it. */
    internal var generation by mutableIntStateOf(0)
    /** Frame time (ns) while a ring runs; read in the layer block only (no recomposition). */
    internal var frame by mutableLongStateOf(0L)

    /** Drop a ring at [rootPosition] (root coordinates, as the tick reports it). */
    fun launch(rootPosition: Offset) {
        if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (rootPosition == Offset.Unspecified || !rootPosition.isValid()) return
        val i = next
        next = (next + 1) % Max
        x[i] = rootPosition.x
        y[i] = rootPosition.y
        start[i] = System.nanoTime()
        generation++
    }

    internal fun anyRunning(now: Long): Boolean {
        for (i in 0 until Max) if (start[i] != 0L && (now - start[i]) / 1e9f < DurationS) return true
        return false
    }

    internal companion object {
        const val Max = 3
        const val DurationS = 0.95f
    }
}

@Composable
fun rememberTickRipple(): TickRippleState = remember { TickRippleState() }

/** The page the rings run over. Put it on the page's root (below the bars' own overlays is fine). */
@Composable
fun Modifier.tickRipple(state: TickRippleState): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return this
    val density = LocalDensity.current
    val shader = remember { RippleShader.create() } ?: return this
    LaunchedEffect(state.generation) {
        if (state.generation == 0) return@LaunchedEffect
        while (true) {
            val now = withFrameNanos { System.nanoTime() }
            if (!state.anyRunning(now)) {
                for (i in 0 until TickRippleState.Max) state.start[i] = 0L
                state.frame = 0L
                break
            }
            state.frame = now
        }
    }
    return this
        .onGloballyPositioned { state.origin = it.positionInRoot() }
        .graphicsLayer {
            val now = state.frame
            renderEffect = if (now == 0L) null else RippleShader.effect(shader, state, now, size.width, size.height, density.density)
        }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object RippleShader {
    fun create(): RuntimeShader? = runCatching { RuntimeShader(Source) }.getOrNull()

    fun effect(shader: RuntimeShader, s: TickRippleState, now: Long, w: Float, h: Float, dp: Float): androidx.compose.ui.graphics.RenderEffect? {
        if (w < 1f || h < 1f) return null
        shader.setFloatUniform("size", w, h)
        shader.setFloatUniform("speed", 820f * dp) // px per second
        shader.setFloatUniform("band", 20f * dp) // crest half-width
        for (i in 0 until TickRippleState.Max) {
            val t = if (s.start[i] == 0L) -1f else (now - s.start[i]) / 1e9f
            val live = t >= 0f && t < TickRippleState.DurationS
            val fade = if (live) (1f - t / TickRippleState.DurationS).let { it * it } else 0f
            shader.setFloatUniform(
                "r$i",
                s.x[i] - s.origin.x,
                s.y[i] - s.origin.y,
                if (live) t else 0f,
                6.5f * dp * fade, // displacement in px
            )
        }
        return RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }

    // Each ring: d = distance from its centre, radius = t * speed. Inside the crest band the page is sampled along the
    // ring's normal by a sine of the band coordinate (a lens: in front of the crest pulled out, behind pushed in),
    // weighted by a Gaussian so the edges are soft; the amplitude shrinks with radius as the ring spreads. The crest
    // gets a little light where the surface tilts toward the viewer.
    private const val Source = """
uniform shader content;
uniform float2 size;
uniform float speed;
uniform float band;
uniform float4 r0;
uniform float4 r1;
uniform float4 r2;

void ring(float2 p, float4 r, inout float2 disp, inout float light) {
    if (r.w <= 0.0) return;
    float2 v = p - r.xy;
    float d = length(v);
    float radius = r.z * speed;
    float x = (d - radius) / band;
    if (abs(x) > 3.0) return;
    float g = exp(-x * x);
    float wave = sin(x * 2.2) * g;
    float spread = 1.0 / (1.0 + radius / (size.y * 0.6));
    float a = r.w * spread;
    float2 n = d > 0.001 ? v / d : float2(0.0, 0.0);
    disp += n * wave * a;
    light += max(-wave, 0.0) * a * 0.006;
}

half4 main(float2 p) {
    float2 disp = float2(0.0);
    float light = 0.0;
    ring(p, r0, disp, light);
    ring(p, r1, disp, light);
    ring(p, r2, disp, light);
    half4 c = content.eval(p - disp);
    c.rgb += half3(light) * c.a;
    return c;
}
"""
}
