@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.basharat.neet.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.basharat.neet.ui.theme.LocalSettings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.navigation.LocalMochiNavEntry
import ui.feice.mochi.navigation.LocalMochiNavigator
import ui.feice.mochi.theme.MochiTheme

/**
 * Read-only liquid progress bar (v0.5.0), after Mochi's "调整条" MochiIntensitySlider track (24-28 dp capsule, fill
 * with drifting particles), but tinted with the subject colour and filled with liquid: the leading edge is a gentle
 * wave that sloshes when the value changes, a few flat fish swim inside the fill, bubbles rise.
 *
 * Everything is drawn in ONE draw block from a tiny simulation ([LiquidSim]); no per-fish composables, no state
 * writes except one frame counter read in the draw phase (draw-only invalidation).
 *
 * The frame loop runs only while it is worth it: motion allowed, the app RESUMED, the bar laid out in the window
 * (a lazy item scrolled away is disposed anyway), its page not covered by a pushed page or moving, and there is
 * liquid (or a slosh / celebration still settling). Inactive tabs are disposed by the tab scaffold.
 *
 * @param progress 0..1, or null while loading (draws the empty trough and does not animate the first value in)
 * @param key what the bar shows (the subject): a change of key animates colour and level but never celebrates
 */
@Composable
fun LiquidProgressBar(
    progress: Float?,
    color: Color,
    key: Any?,
    label: String,
    modifier: Modifier = Modifier,
    fish: Boolean = true,
    height: Dp = 26.dp,
) {
    val reduce = mochiReduceMotion()
    val speed = LocalSettings.current.speed.factor
    val dark = MochiTheme.colorScheme.isDark
    val onSurface = MochiTheme.colorScheme.onSurface
    val target = (progress ?: 0f).coerceIn(0f, 1f)
    val level = remember { Animatable(target) }
    val sim = remember { LiquidSim() }
    val tint by animateColorAsState(color, if (reduce) snap() else tween(420), label = "liquidTint")
    var frame by remember { mutableLongStateOf(0L) }
    val seen = remember { arrayOfNulls<Any>(1) }
    val loaded = remember { booleanArrayOf(false) }

    LaunchedEffect(target, key, reduce, progress == null) {
        if (progress == null) return@LaunchedEffect
        val sameKey = loaded[0] && seen[0] == key
        val first = !loaded[0]
        loaded[0] = true
        seen[0] = key
        val from = level.value
        if (reduce || first) {
            level.snapTo(target)
            return@LaunchedEffect
        }
        if (abs(target - from) > 1e-5f) sim.kick(target - from)
        if (sameKey && from < 0.9999f && target >= 0.9999f) sim.celebrate()
        level.animateTo(target, spring(dampingRatio = 0.86f, stiffness = 70f * speed * speed))
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifeState by lifecycle.currentStateFlow.collectAsState()
    val navigator = LocalMochiNavigator.current
    val entry = LocalMochiNavEntry.current
    var onScreen by remember { mutableStateOf(true) }

    LaunchedEffect(reduce, fish, speed) {
        if (reduce) {
            frame++ // one redraw in the still pose
            return@LaunchedEffect
        }
        fun shouldTick(): Boolean = lifeState.isAtLeast(Lifecycle.State.RESUMED) &&
            onScreen &&
            !(entry != null && navigator?.isMovingOrCovered(entry) == true) &&
            sim.wantsFrames(level.value)
        while (true) {
            snapshotFlow { shouldTick() }.first { it }
            var prev = 0L
            while (shouldTick()) {
                withFrameNanos { now ->
                    val dt = if (prev == 0L) 0f else ((now - prev) / 1e9f).coerceAtMost(0.05f)
                    prev = now
                    sim.step(dt * speed, level.value, fish)
                    frame = now
                }
            }
        }
    }

    val percent = (target * 100f).toInt()
    Spacer(
        modifier
            .fillMaxWidth()
            .height(height)
            .onGloballyPositioned { c ->
                val b = c.boundsInWindow()
                val v = !b.isEmpty && b.width > 0f && b.height > 0f
                if (onScreen != v) onScreen = v
            }
            .semantics {
                contentDescription = "$label, $percent percent"
                progressBarRangeInfo = ProgressBarRangeInfo(target, 0f..1f)
            }
            .drawBehind {
                @Suppress("UNUSED_EXPRESSION")
                frame
                val rtl = layoutDirection == LayoutDirection.Rtl
                if (rtl) {
                    withTransform({ scale(-1f, 1f, Offset(size.width / 2f, size.height / 2f)) }) {
                        sim.draw(this, level.value, tint, onSurface, dark, fish && !reduce)
                    }
                } else {
                    sim.draw(this, level.value, tint, onSurface, dark, fish && !reduce)
                }
            },
    )
}

/** The whole liquid: slosh oscillator, wave phase, fish, bubbles. Advanced only by the frame loop. */
private class LiquidSim {
    var time = 0f
        private set

    // Slosh: a damped oscillator for how far the surface leans (px of lean per px of height).
    private var tilt = 0f
    private var tiltVel = 0f
    private var celebrateAt = -10f

    private val rnd = Random(7)

    // Fish (index = how wide the tank must be before it shows up).
    private val fishDepth = floatArrayOf(0.5f, 0.34f, 0.66f, 0.44f)
    private val fishSpeed = floatArrayOf(10f, 14f, 7.5f, 12f) // dp per second
    private val fishScale = floatArrayOf(1f, 0.82f, 0.92f, 0.74f)
    private val fishPhase = floatArrayOf(0f, 1.7f, 3.1f, 4.4f)
    private val fishU = floatArrayOf(0.25f, 0.7f, 0.5f, 0.12f) // place in the swim range, 0..1
    private val fishDir = floatArrayOf(1f, -1f, 1f, -1f)
    private val fishFace = floatArrayOf(1f, -1f, 1f, -1f)
    private val fishShown = FloatArray(FishCount)

    // Bubbles: x as a share of the fill, y as share of height (1 = bottom), size.
    private val bubX = FloatArray(BubbleCount) { rnd.nextFloat() }
    private val bubY = FloatArray(BubbleCount) { rnd.nextFloat() }
    private val bubR = FloatArray(BubbleCount) { 0.6f + rnd.nextFloat() * 0.7f }
    private val bubV = FloatArray(BubbleCount) { 0.12f + rnd.nextFloat() * 0.18f }

    private val fill = Path()
    private val edge = Path()
    private val track = Path()
    private val body = Path()
    private var trackKey = 0L

    // Geometry the draw pass leaves for the next step (px).
    private var lastW = 0f
    private var lastH = 0f
    private var lastDensity = 3f

    fun kick(delta: Float) {
        val s = if (delta > 0f) 1f else -1f
        tiltVel += s * (0.9f + min(abs(delta) * 10f, 1f) * 1.4f)
    }

    fun celebrate() {
        celebrateAt = time
    }

    private fun celebrating(): Float {
        val t = time - celebrateAt
        return if (t in 0f..CelebrateSeconds) 1f - t / CelebrateSeconds else 0f
    }

    fun wantsFrames(level: Float): Boolean = level > 0.0005f || abs(tilt) > 0.002f || abs(tiltVel) > 0.002f || celebrating() > 0f

    fun step(dt: Float, level: Float, fishOn: Boolean) {
        if (dt <= 0f) return
        time = (time + dt) % 3600f
        // Slosh: omega ~ 1.3 Hz, damping ratio 0.22.
        val w = 2f * PI.toFloat() * 1.3f
        val acc = -w * w * tilt - 2f * 0.22f * w * tiltVel
        tiltVel += acc * dt
        tilt = (tilt + tiltVel * dt).coerceIn(-0.45f, 0.45f)

        val d = lastDensity
        val h = lastH
        val wPx = lastW
        if (h <= 0f || wPx <= 0f) return
        val happy = celebrating()
        val (xmin, xmax) = swimRange(level, wPx, h, d)
        val baseLen = h * FishLength
        for (i in 0 until FishCount) {
            val len = baseLen * fishScale[i] * fitScale(xmax - xmin, baseLen)
            val fits = fishOn && level > 0.0005f && (xmax - xmin) > len * (0.9f + i * 1.6f)
            val goal = if (fits) 1f else 0f
            fishShown[i] += (goal - fishShown[i]) * min(1f, dt * 5f)
            val range = (xmax - xmin).coerceAtLeast(1f)
            val v = fishSpeed[i] * d * (1f + happy * 1.6f) / range
            fishU[i] += fishDir[i] * v * dt * abs(fishFace[i]).coerceAtLeast(0.25f)
            if (fishU[i] >= 1f) { fishU[i] = 1f; fishDir[i] = -1f }
            if (fishU[i] <= 0f) { fishU[i] = 0f; fishDir[i] = 1f }
            // Now and then a fish changes its mind mid-tank.
            if (rnd.nextFloat() < dt * 0.06f) fishDir[i] = -fishDir[i]
            fishFace[i] += (fishDir[i] - fishFace[i]) * min(1f, dt * 7f)
        }
        // Bubbles rise and wobble; they respawn at the bottom somewhere in the liquid.
        for (i in 0 until BubbleCount) {
            bubY[i] -= bubV[i] * dt * (1f + happy * 2.5f)
            if (bubY[i] < -0.1f) {
                bubY[i] = 1.05f
                bubX[i] = rnd.nextFloat()
            }
        }
    }

    /** Where fish centres may go (px): clear of the rounded start cap and of the leaning, waving surface. */
    private fun swimRange(level: Float, w: Float, h: Float, d: Float): Pair<Float, Float> {
        val edgeMin = edgeBase(level, w, h, d) - waveAmp(d, level, w, h) * 2f - abs(tilt) * h / 2f
        val capEnd = if (level >= 0.999f) w - h * 0.55f else Float.MAX_VALUE
        val baseLen = h * FishLength
        val xmin = h * 0.45f + baseLen * 0.35f
        val xmax = min(edgeMin, capEnd) - baseLen * 0.55f - 1.5f * d
        return xmin to xmax
    }

    /** Fish shrink a little in a narrow tank (down to 60 %) before they hide. */
    private fun fitScale(range: Float, len: Float): Float = (range / (len * 1.6f)).coerceIn(0.6f, 1f)

    private fun waveAmp(d: Float, level: Float, w: Float, h: Float): Float {
        val fillW = level * w
        val roomy = (fillW / (h * 0.8f)).coerceIn(0f, 1f) // a sliver of liquid barely waves
        return (1.4f * d) * (1f + abs(tilt) * 2.2f) * roomy
    }

    private fun edgeBase(level: Float, w: Float, h: Float, d: Float): Float {
        val l = level * w
        // Near 100 % push the surface past the end so a full tank is really full.
        val t = ((level - 0.985f) / 0.015f).coerceIn(0f, 1f)
        return l + (w + 4f * d - l) * t * t
    }

    fun draw(scope: DrawScope, level: Float, tint: Color, onSurface: Color, dark: Boolean, fishOn: Boolean) = with(scope) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@with
        val d = density
        lastW = w
        lastH = h
        lastDensity = d
        val key = (w.toLong() shl 32) or h.toLong()
        if (key != trackKey) {
            track.rewind()
            track.addRoundRect(RoundRect(Rect(0f, 0f, w, h), CornerRadius(h / 2f)))
            trackKey = key
        }
        // Trough: quiet, like Mochi's 10 % track, with a hairline.
        drawPath(track, onSurface.copy(alpha = if (dark) 0.13f else 0.07f))
        drawPath(track, onSurface.copy(alpha = if (dark) 0.10f else 0.06f), style = Stroke(0.5f * d))
        if (level <= 0.0005f) return@with

        val amp = waveAmp(d, level, w, h)
        val base = edgeBase(level, w, h, d)
        val k1 = 2f * PI.toFloat() / (h * 1.15f)
        val k2 = 2f * PI.toFloat() / (h * 0.62f)
        val ph = time * 2.6f
        fun surface(y: Float): Float =
            base + amp * sin(k1 * y + ph) + amp * 0.45f * sin(k2 * y - ph * 1.4f) + tilt * (y - h / 2f)

        fill.rewind()
        edge.rewind()
        fill.moveTo(-1f, -1f)
        val steps = 14
        for (s in 0..steps) {
            val y = h * s / steps
            val x = surface(y)
            fill.lineTo(x, y)
            if (s == 0) edge.moveTo(x, y) else edge.lineTo(x, y)
        }
        fill.lineTo(-1f, h + 1f)
        fill.close()

        val deep = lerp(tint, Color.Black, if (dark) 0.18f else 0.10f)
        val bright = lerp(tint, Color.White, if (dark) 0.10f else 0.22f)
        clipPath(track) {
            drawPath(fill, Brush.horizontalGradient(0f to deep, 1f to bright, startX = 0f, endX = max(base, h)))
            clipPath(fill) {
                // Drifting particles / bubbles, as on Mochi's track.
                val happy = celebrating()
                val fillW = min(base, w)
                for (i in 0 until BubbleCount) {
                    val bx = bubX[i] * fillW + sin(time * 2f + i) * 1.2f * d
                    val by = bubY[i] * h
                    val r = bubR[i] * d * (1f + happy * 0.4f)
                    drawCircle(Color.White, r, Offset(bx, by), alpha = 0.45f)
                }
                if (fishOn) drawFish(this, level, tint, dark, w, h, d)
            }
            // Meniscus: a soft light line along the surface.
            if (base < w) drawPath(edge, Color.White.copy(alpha = if (dark) 0.28f else 0.45f), style = Stroke(1.1f * d, cap = StrokeCap.Round))
        }
    }

    private fun drawFish(scope: DrawScope, level: Float, tint: Color, dark: Boolean, w: Float, h: Float, d: Float) = with(scope) {
        val (xmin, xmax) = swimRange(level, w, h, d)
        if (xmax <= xmin) return@with
        val happy = celebrating()
        val fishColor = lerp(tint, Color.Black, if (dark) 0.55f else 0.42f)
        val baseLen = h * FishLength
        for (i in 0 until FishCount) {
            val shown = fishShown[i]
            if (shown <= 0.02f) continue
            val len = baseLen * fishScale[i] * fitScale(xmax - xmin, baseLen)
            val cx = xmin + (xmax - xmin) * fishU[i]
            val hop = if (happy > 0f) -abs(sin(time * 9f + i)) * 2.2f * d * happy else 0f
            val bob = sin(time * 1.6f + fishPhase[i]) * 0.9f * d
            val half = len * 0.3f
            val cy = (h * fishDepth[i] + bob + hop).coerceIn(half + 1.5f * d, h - half - 1.5f * d)
            val face = fishFace[i]
            val wag = sin(time * (9f + i) * (1f + happy)) * 0.28f
            body.rewind()
            // Body (facing +x): an oval; tail: a triangle that wags.
            body.addOval(Rect(-0.3f * len, -0.23f * len, 0.42f * len, 0.23f * len))
            body.moveTo(-0.26f * len, 0f)
            body.lineTo(-0.56f * len, (-0.24f + wag) * len)
            body.lineTo(-0.5f * len, wag * 0.5f * len)
            body.lineTo(-0.56f * len, (0.24f + wag) * len)
            body.close()
            val sx = if (abs(face) < 0.08f) 0.08f * (if (face < 0f) -1f else 1f) else face
            withTransform({
                translate(cx, cy)
                scale(sx * shown, shown, Offset.Zero)
            }) {
                drawPath(body, fishColor, alpha = 0.78f)
                drawCircle(Color.White, 0.065f * len, Offset(0.22f * len, -0.05f * len), alpha = 0.9f)
            }
        }
    }

    private companion object {
        const val FishCount = 4
        const val BubbleCount = 9
        const val FishLength = 0.46f // of bar height
        const val CelebrateSeconds = 1.8f
    }
}

