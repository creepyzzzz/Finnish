package com.basharat.neet.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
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
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * "Real water" (v0.33.0, replaces the v0.28.0 ring shader). The whole Today page behaves like the surface of a shallow
 * pool: a tick drops into it and real waves run out over every row, reflect off the screen edges, cross and interfere,
 * and die away.
 *
 * Physics: a 2D wave equation on a height field (the classic finite-difference water of Hugo Elias / every GPU pond
 * demo; the same model as the ping-pong-framebuffer water sims): next = (sum of 4 neighbours / 2 - previous) x damping,
 * on a grid of [CellDp] cells, at a fixed [StepsPerSecond] (so waves move at the same speed on 60 / 90 / 120 Hz), with
 * fixed (zero) edges, so waves bounce off the screen's sides like a tank's walls. The CPU does the simulation (AGSL
 * can't keep state between frames); each frame the surface slope (and height) is packed into a small bitmap, one
 * pixel per cell, and one AGSL pass (Android 13+) bends the page through it: refraction (the page is sampled along the
 * slope), a specular glint where the surface tilts towards the light, and crests a touch brighter, troughs a touch
 * darker. Linear filtering of the bitmap gives a smooth surface between cells.
 *
 * Cost: zero at rest. The simulation, the frame clock and the RenderEffect run only while the water moves, and stop
 * (everything cleared) once the largest wave is below [CalmHeight]. ~13k cells x 4 steps a frame at most.
 * Older Android, Effects > Ticks > Ripple off, or Reduce Motion: nothing.
 */
@Stable
class TickRippleState {
    /** Effects > Ticks > Ripple and not Reduce Motion (set by the screen). */
    var enabled = true
    internal var origin = Offset.Zero
    internal val sim = WaterSim()
    /** Bumped when a drop lands; the clock restarts on it. */
    internal var generation by mutableIntStateOf(0)
    /** Frame time (ns) while the water moves; read in the layer block only (no recomposition). */
    internal var frame by mutableLongStateOf(0L)
    internal var density = 3f

    /**
     * Drop into the water at [rootPosition] (root coordinates). [strength] 1 = a tick; the splash's coin passes more.
     * [radiusDp] = the size of what hits the water.
     */
    fun launch(rootPosition: Offset, strength: Float = 1f, radiusDp: Float = 11f) {
        if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (rootPosition == Offset.Unspecified || !rootPosition.isValid()) return
        sim.drop(rootPosition.x - origin.x, rootPosition.y - origin.y, strength, radiusDp * density)
        generation++
    }

    internal companion object {
        const val CellDp = 5f
        const val StepsPerSecond = 240f
        const val CalmHeight = 0.006f
    }
}

/** The height field. Units: height 1 = a normal tick's push. */
internal class WaterSim {
    var cols = 0; private set
    var rows = 0; private set
    var cell = 1f; private set
    private var cur = FloatArray(0)
    private var prev = FloatArray(0)
    var pixels = IntArray(0); private set
    var bitmap: Bitmap? = null; private set
    private var pending = ArrayList<FloatArray>()
    private var acc = 0f
    var active = false; private set

    fun resize(w: Float, h: Float, density: Float) {
        val c = TickRippleState.CellDp * density
        val nc = ceil(w / c).toInt() + 2
        val nr = ceil(h / c).toInt() + 2
        if (nc == cols && nr == rows && c == cell) return
        cols = nc; rows = nr; cell = c
        cur = FloatArray(nc * nr)
        prev = FloatArray(nc * nr)
        pixels = IntArray(nc * nr)
        bitmap?.recycle()
        bitmap = Bitmap.createBitmap(nc, nr, Bitmap.Config.ARGB_8888)
        active = false
    }

    /** Queue a drop (applied on the next step, once the grid knows its size). */
    fun drop(x: Float, y: Float, strength: Float, radiusPx: Float) {
        pending += floatArrayOf(x, y, strength, radiusPx)
    }

    private fun applyDrops() {
        if (pending.isEmpty() || cols == 0) return
        for (d in pending) {
            val cx = d[0] / cell
            val cy = d[1] / cell
            val r = max(1.5f, d[3] / cell)
            val x0 = max(1, (cx - r).toInt()); val x1 = min(cols - 2, ceil(cx + r).toInt())
            val y0 = max(1, (cy - r).toInt()); val y1 = min(rows - 2, ceil(cy + r).toInt())
            for (y in y0..y1) for (x in x0..x1) {
                val dx = x - cx; val dy = y - cy
                val dist = sqrt(dx * dx + dy * dy) / r
                if (dist >= 1f) continue
                // A smooth dent (what's dropped pushes the water down), deepest under the centre.
                val k = 0.5f + 0.5f * cos(dist * Math.PI.toFloat())
                cur[y * cols + x] -= d[2] * k
            }
        }
        pending.clear()
        active = true
    }

    /** Advance by [dt] seconds. Returns false once calm (and clears the field). */
    fun advance(dt: Float): Boolean {
        applyDrops()
        if (!active) return false
        acc += min(dt, 0.05f) * TickRippleState.StepsPerSecond
        var steps = acc.toInt()
        acc -= steps
        if (steps > 6) steps = 6
        repeat(steps) { step() }
        var peak = 0f
        for (v in cur) { val a = abs(v); if (a > peak) peak = a }
        if (peak < TickRippleState.CalmHeight) {
            cur.fill(0f); prev.fill(0f); acc = 0f; active = false
            return false
        }
        encode()
        return true
    }

    private fun step() {
        val c = cols
        val damp = 0.9935f
        for (y in 1 until rows - 1) {
            var i = y * c + 1
            for (x in 1 until c - 1) {
                val n = (cur[i - 1] + cur[i + 1] + cur[i - c] + cur[i + c]) * 0.5f - prev[i]
                prev[i] = n * damp
                i++
            }
        }
        val t = cur; cur = prev; prev = t
    }

    /** R, G = surface slope x / y (signed, square-root encoded for precision in the small waves); B = height. */
    private fun encode() {
        val c = cols
        val gmax = 0.5f
        for (y in 0 until rows) {
            for (x in 0 until c) {
                val i = y * c + x
                val l = if (x > 0) cur[i - 1] else 0f
                val r = if (x < c - 1) cur[i + 1] else 0f
                val u = if (y > 0) cur[i - c] else 0f
                val dn = if (y < rows - 1) cur[i + c] else 0f
                val gx = ((r - l) * 0.5f / gmax).coerceIn(-1f, 1f)
                val gy = ((dn - u) * 0.5f / gmax).coerceIn(-1f, 1f)
                val ex = enc(gx)
                val ey = enc(gy)
                val hz = ((cur[i] * 0.5f).coerceIn(-1f, 1f) * 0.5f + 0.5f) * 255f
                pixels[i] = (0xFF shl 24) or (ex shl 16) or (ey shl 8) or hz.toInt()
            }
        }
        bitmap?.setPixels(pixels, 0, c, 0, 0, c, rows)
    }

    private fun enc(g: Float): Int {
        val s = if (g < 0f) -sqrt(-g) else sqrt(g)
        return ((s * 0.5f + 0.5f) * 255f + 0.5f).toInt().coerceIn(0, 255)
    }
}

@Composable
fun rememberTickRipple(): TickRippleState = remember { TickRippleState() }

/** The page the water runs over. Put it on the page's root. */
@Composable
fun Modifier.tickRipple(state: TickRippleState): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return this
    val density = LocalDensity.current
    state.density = density.density
    val shader = remember { WaterShader.create() } ?: return this
    LaunchedEffect(state.generation) {
        if (state.generation == 0) return@LaunchedEffect
        var last = 0L
        while (true) {
            val now = withFrameNanos { it }
            val dt = if (last == 0L) 1f / 60f else (now - last) / 1e9f
            last = now
            if (!state.sim.advance(dt)) {
                state.frame = 0L
                break
            }
            state.frame = now
        }
    }
    return this
        .onGloballyPositioned {
            state.origin = it.positionInRoot()
            state.sim.resize(it.size.width.toFloat(), it.size.height.toFloat(), density.density)
        }
        .graphicsLayer {
            val now = state.frame
            renderEffect = if (now == 0L) null else WaterShader.effect(shader, state.sim, size.width, size.height, density.density)
        }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object WaterShader {
    fun create(): RuntimeShader? = runCatching { RuntimeShader(Source) }.getOrNull()

    fun effect(shader: RuntimeShader, sim: WaterSim, w: Float, h: Float, dp: Float): androidx.compose.ui.graphics.RenderEffect? {
        val bmp = sim.bitmap ?: return null
        if (w < 1f || h < 1f || bmp.isRecycled) return null
        val field = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            filterMode = BitmapShader.FILTER_MODE_LINEAR
        }
        shader.setInputShader("field", field)
        shader.setFloatUniform("cell", sim.cell)
        shader.setFloatUniform("bend", 16f * dp)
        return RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }

    // field.eval takes the bitmap's own pixel space: cell i's centre is at i + 0.5 and sits at page x = i * cell.
    private const val Source = """
uniform shader content;
uniform shader field;
uniform float cell;
uniform float bend;

half4 main(float2 p) {
    half4 f = field.eval(p / cell + 0.5);
    float2 s = float2(f.r, f.g) * 2.0 - 1.0;
    float2 g = s * abs(s);
    float hgt = f.b * 2.0 - 1.0;
    if (abs(g.x) + abs(g.y) < 0.002 && abs(hgt) < 0.01) return content.eval(p);
    half4 c = content.eval(p + g * bend);
    // Light from the top left: a glint where the surface faces it, a soft shade where it faces away.
    float3 n = normalize(float3(-g * 2.4, 1.0));
    float3 l = normalize(float3(-0.45, -0.6, 0.66));
    float3 r = reflect(-l, n);
    float spec = pow(max(r.z, 0.0), 36.0);
    float shade = dot(n, l) - 0.66;
    float glow = spec * 0.32 + shade * 0.22 + hgt * 0.05;
    c.rgb = clamp(c.rgb + half3(glow) * c.a, 0.0, 1.0);
    return c;
}
"""
}
