package com.basharat.neet.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * "The coin splash" (v0.34.0). When a tick's badge drops back after its spin and lands, it lands like a coin dropped
 * into a shallow dish of water: a thin pool shows under it, the impact throws two sheets of water out from under the
 * badge to the left and right, a crown of droplets flies up and out on real ballistic arcs (gravity, air drag), they
 * fall back and either drip into the pool (a small ring where each lands) or fall away and fade, rings spread across
 * the pool, and the impact sends a wave through the whole page (the [TickRippleState] water).
 *
 * Side view, like the dish seen from the front: gravity points down the screen, the pool's surface is a line at the
 * badge's lower edge. Units: dp-based, so it looks the same on every screen; times at Motion speed Normal.
 *
 * Driven from [RoundCheck]'s award at its landing moment (ImpactAt), only on screens that provide [LocalSplash]
 * (Today). Effects > Ticks > Splash; needs Badge animation; Reduce Motion: none. One overlay Canvas, frame clock only
 * while a splash plays, at most [Max] at once (each 1.1 s).
 */
@Stable
class SplashState {
    var enabled = true
    /** The page water to disturb at the impact (null = none). */
    var water: TickRippleState? = null
    internal var origin = Offset.Zero
    internal var density = 3f
    internal val splashes = arrayOfNulls<Splash>(Max)
    private var next = 0
    internal var generation by mutableIntStateOf(0)
    internal var frame by mutableLongStateOf(0L)

    /** The badge at [center] (root coordinates) with radius [radiusPx] has just landed. */
    fun impact(center: Offset, radiusPx: Float, color: Color) {
        if (!enabled || !center.isValid()) return
        val s = Splash(center.x - origin.x, center.y - origin.y, radiusPx, color, density, System.nanoTime(), Random(System.nanoTime()))
        splashes[next] = s
        next = (next + 1) % Max
        water?.launch(Offset(center.x, center.y + radiusPx * 0.6f), strength = 1.25f, radiusDp = radiusPx / density * 1.3f)
        generation++
    }

    internal fun anyLive(now: Long): Boolean = splashes.any { it != null && (now - it.start) / 1e9f < Splash.Life }

    internal companion object { const val Max = 4 }
}

val LocalSplash = staticCompositionLocalOf<SplashState?> { null }

@Composable
fun rememberSplash(): SplashState = remember { SplashState() }

internal class Splash(
    val x: Float,
    val y: Float,
    val r: Float,
    val color: Color,
    val dp: Float,
    val start: Long,
    rnd: Random,
) {
    /** The pool's surface, at the badge's lower edge. */
    val surface = y + r * 0.78f
    val poolHalf = r * 2.3f

    // Droplets: position, velocity (px, px/s), radius, alive, landed time.
    val n = 30
    val px = FloatArray(n)
    val py = FloatArray(n)
    val vx = FloatArray(n)
    val vy = FloatArray(n)
    val pr = FloatArray(n)
    val born = FloatArray(n)
    val landed = FloatArray(n) { -1f }
    val landX = FloatArray(n)
    var simT = 0f

    init {
        for (i in 0 until n) {
            val side = if (i % 2 == 0) -1f else 1f
            // Most water squirts out low and sideways from under the badge; some is thrown high (the crown).
            val crown = i % 5 == 0
            val speed = (if (crown) 260f + rnd.nextFloat() * 160f else 170f + rnd.nextFloat() * 230f) * dp
            val ang = if (crown) (68f + rnd.nextFloat() * 16f) else (18f + rnd.nextFloat() * 42f)
            val a = ang * PI.toFloat() / 180f
            px[i] = x + side * r * (0.55f + rnd.nextFloat() * 0.4f)
            py[i] = surface - r * 0.05f
            vx[i] = side * speed * kotlin.math.cos(a)
            vy[i] = -speed * sin(a)
            pr[i] = (0.9f + rnd.nextFloat() * (if (crown) 1.6f else 2.1f)) * dp
            born[i] = rnd.nextFloat() * 0.045f // the sheet breaks up over ~45 ms
        }
    }

    fun step(t: Float) {
        val g = 1900f * dp
        while (simT < t) {
            val dt = min(1f / 240f, t - simT).coerceAtLeast(1e-4f)
            simT += dt
            for (i in 0 until n) {
                if (simT < born[i] || landed[i] >= 0f) continue
                // Quadratic air drag (small drops slow faster), then gravity.
                val sp = sqrt(vx[i] * vx[i] + vy[i] * vy[i])
                val k = 0.0016f / (pr[i] / dp) * sp / dp
                vx[i] -= vx[i] * k * dt
                vy[i] -= vy[i] * k * dt
                vy[i] += g * dt
                px[i] += vx[i] * dt
                py[i] += vy[i] * dt
                // Falling back through the pool's surface inside the dish: it drips in.
                if (vy[i] > 0f && py[i] >= surface && kotlin.math.abs(px[i] - x) < poolHalf) {
                    landed[i] = simT
                    landX[i] = px[i]
                }
            }
        }
    }

    companion object { const val Life = 1.1f }
}

/** The overlay all splashes draw on. Put it over the page, inside the page's root Box. */
@Composable
fun SplashOverlay(state: SplashState, modifier: Modifier = Modifier) {
    state.density = LocalDensity.current.density
    LaunchedEffect(state.generation) {
        if (state.generation == 0) return@LaunchedEffect
        while (true) {
            val now = withFrameNanos { System.nanoTime() }
            if (!state.anyLive(now)) {
                for (i in state.splashes.indices) state.splashes[i] = null
                state.frame = 0L
                break
            }
            state.frame = now
        }
    }
    val path = remember { Path() }
    Canvas(modifier.fillMaxSize().onGloballyPositioned { state.origin = it.positionInRoot() }) {
        val now = state.frame
        if (now == 0L) return@Canvas
        for (s in state.splashes) {
            if (s == null) continue
            val t = (now - s.start) / 1e9f
            if (t < 0f || t >= Splash.Life) continue
            s.step(t)
            drawSplash(s, t, path)
        }
    }
}

private fun DrawScope.drawSplash(s: Splash, t: Float, path: Path) {
    val dp = s.dp
    val water = lerp(s.color, Color.White, 0.35f)
    val deep = s.color
    val life = t / Splash.Life

    // 1. The pool: a shallow lens of water under the badge (front view of the dish's water), easing in at the
    //    impact and out at the end. Its surface dips under the badge and rebounds (a damped bounce).
    val poolIn = min(1f, t / 0.06f)
    val poolOut = 1f - ((life - 0.7f) / 0.3f).coerceIn(0f, 1f)
    val pa = poolIn * poolOut
    if (pa > 0.01f) {
        val half = s.poolHalf
        val depth = s.r * 0.42f
        val dip = s.r * 0.22f * exp(-t / 0.16f) * kotlin.math.cos(t * 2f * PI.toFloat() / 0.22f)
        path.reset()
        path.moveTo(s.x - half, s.surface)
        // Surface: flat at the rims, dipping under the badge.
        path.cubicTo(s.x - half * 0.45f, s.surface, s.x - s.r * 0.6f, s.surface + dip, s.x, s.surface + dip)
        path.cubicTo(s.x + s.r * 0.6f, s.surface + dip, s.x + half * 0.45f, s.surface, s.x + half, s.surface)
        // Bowl.
        path.cubicTo(s.x + half * 0.8f, s.surface + depth, s.x - half * 0.8f, s.surface + depth, s.x - half, s.surface)
        path.close()
        drawPath(
            path,
            Brush.verticalGradient(
                listOf(water.copy(alpha = 0.5f * pa), deep.copy(alpha = 0.32f * pa)),
                startY = s.surface - dip.coerceAtLeast(0f),
                endY = s.surface + depth,
            ),
        )
        // The meniscus: a bright line along the surface.
        drawLine(Color.White.copy(alpha = 0.7f * pa), Offset(s.x - half * 0.92f, s.surface), Offset(s.x - s.r * 0.9f, s.surface), strokeWidth = 1f * dp)
        drawLine(Color.White.copy(alpha = 0.7f * pa), Offset(s.x + s.r * 0.9f, s.surface), Offset(s.x + half * 0.92f, s.surface), strokeWidth = 1f * dp)
        // Rings spreading over the pool from the impact (squashed: seen at an angle).
        for (k in 0 until 3) {
            val rt = (t - k * 0.09f) / 0.6f
            if (rt <= 0f || rt >= 1f) continue
            val rw = s.r * (0.9f + 1.4f * rt)
            drawOval(
                Color.White.copy(alpha = 0.5f * (1f - rt) * pa),
                topLeft = Offset(s.x - rw, s.surface - rw * 0.12f),
                size = Size(rw * 2f, rw * 0.24f),
                style = Stroke(0.9f * dp),
            )
        }
    }

    // 2. The two sheets thrown out from under the badge: thin curved films that shoot out and up, then thin and fall.
    val st = t / 0.3f
    if (st < 1f) {
        val grow = 1f - (1f - st) * (1f - st)
        val fade = 1f - st * st
        for (side in intArrayOf(-1, 1)) {
            val sx = side.toFloat()
            val baseX = s.x + sx * s.r * 0.62f
            val reach = s.r * (0.4f + 1.35f * grow)
            val lift = s.r * (0.95f * sin(min(1f, st * 1.4f) * PI.toFloat()))
            path.reset()
            path.moveTo(baseX, s.surface)
            path.quadraticBezierTo(baseX + sx * reach * 0.35f, s.surface - lift * 1.1f, baseX + sx * reach, s.surface - lift * 0.55f)
            path.quadraticBezierTo(baseX + sx * reach * 0.5f, s.surface - lift * 0.35f, baseX + sx * s.r * 0.05f, s.surface)
            path.close()
            drawPath(path, water.copy(alpha = 0.55f * fade))
            drawPath(path, Color.White.copy(alpha = 0.55f * fade), style = Stroke(0.8f * dp))
        }
    }

    // 3. Droplets: stretched along their motion (motion blur, like a real drop in flight), with a highlight.
    for (i in 0 until s.n) {
        if (s.simT < s.born[i]) continue
        if (s.landed[i] >= 0f) {
            // Dripped back into the pool: a tiny ring.
            val lt = (t - s.landed[i]) / 0.3f
            if (lt < 1f) {
                val rw = s.pr[i] * (1.2f + 3f * lt)
                drawOval(
                    Color.White.copy(alpha = 0.6f * (1f - lt)),
                    topLeft = Offset(s.landX[i] - rw, s.surface - rw * 0.25f),
                    size = Size(rw * 2f, rw * 0.5f),
                    style = Stroke(0.7f * dp),
                )
            }
            continue
        }
        val a = (1f - ((life - 0.6f) / 0.4f).coerceIn(0f, 1f))
        if (a <= 0.01f) continue
        val vx = s.vx[i]
        val vy = s.vy[i]
        val sp = sqrt(vx * vx + vy * vy)
        val stretch = 1f + min(1.8f, sp / (420f * dp))
        val ang = atan2(vy, vx) * 180f / PI.toFloat()
        val c = Offset(s.px[i], s.py[i])
        val r = s.pr[i]
        rotate(ang, c) {
            drawOval(water.copy(alpha = 0.85f * a), topLeft = Offset(c.x - r * stretch, c.y - r), size = Size(r * 2f * stretch, r * 2f))
            drawOval(deep.copy(alpha = 0.35f * a), topLeft = Offset(c.x - r * stretch, c.y - r), size = Size(r * 2f * stretch, r * 2f), style = Stroke(0.6f * dp))
        }
        drawCircle(Color.White.copy(alpha = 0.9f * a), max(0.5f * dp, r * 0.35f), Offset(c.x - r * 0.25f, c.y - r * 0.3f))
    }
}
