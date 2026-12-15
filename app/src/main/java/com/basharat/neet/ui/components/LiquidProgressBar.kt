@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.basharat.neet.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.geometry.Size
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
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import com.basharat.neet.ui.fish.KoiFish
import com.basharat.neet.ui.fish.KoiVariety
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
    height: Dp = 30.dp,
    /**
     * v0.9.0: tapping the bar. Below 100 % it stirs the tank (slosh, the fish dart about, a light tick) and calls
     * this with false; a full bar calls it with true (the Syllabus replays the 100 % moment).
     */
    onTap: ((full: Boolean) -> Unit)? = null,
) {
    val reduce = mochiReduceMotion()
    val speed = LocalSettings.current.speed.factor
    val dark = MochiTheme.colorScheme.isDark
    val onSurface = MochiTheme.colorScheme.onSurface
    val target = (progress ?: 0f).coerceIn(0f, 1f)
    val level = remember { Animatable(target) }
    val sim = remember { LiquidSim() }
    sim.school(key)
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
    val haptic = MochiTheme.haptic
    val tapModifier = if (onTap == null) Modifier else Modifier.clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClickLabel = if (target >= 0.9999f) "Replay the celebration" else "Stir the tank",
    ) {
        val full = target >= 0.9999f
        if (!full && !reduce && level.value > 0.0005f) {
            sim.poke()
            haptic.tick(0.3f, 0.4f)
        }
        onTap(full)
    }
    Spacer(
        modifier
            .fillMaxWidth()
            .height(height)
            .then(tapModifier)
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

    // Fish (index = how wide the tank must be before it shows up). Species come from the subject's school.
    // v0.12.0: each fish is a little steering agent (seen from above): position, heading with angular velocity
    // (limited turn rate + angular inertia = wide, smooth arcs), speed. Steering = wander (smooth noise) + soft
    // avoidance of the tank walls (looked at a little ahead) + separation from the others. Up and down are free, so
    // they cruise, climb, dive and cross each other instead of ping-ponging.
    private val fishDepth = floatArrayOf(0.5f, 0.36f, 0.64f, 0.44f, 0.58f, 0.4f) // starting lane (share of height)
    private val fishSpeed = floatArrayOf(10f, 13f, 7.5f, 11.5f, 8.5f, 12.5f) // cruise, dp per second
    private val fishScale = floatArrayOf(1f, 0.86f, 0.94f, 0.8f, 0.9f, 0.84f)
    private val fishPhase = floatArrayOf(0f, 1.7f, 3.1f, 4.4f, 2.3f, 5.2f)
    private val fishFreq = floatArrayOf(1f, 1.23f, 0.81f, 1.11f, 0.92f, 1.37f) // personal wander tempo
    private val fishX = FloatArray(FishCount) // centre, px
    private val fishY = FloatArray(FishCount)
    private val fishA = floatArrayOf(0f, PI.toFloat(), 0.3f, PI.toFloat() - 0.4f, -0.2f, PI.toFloat() + 0.3f) // heading, rad
    private val fishW = FloatArray(FishCount) // angular velocity, rad/s
    private val fishS = FloatArray(FishCount) // speed, px/s
    private val fishFlip = FloatArray(FishCount) // seconds left of a change of mind (a wide U-turn)
    private val fishFlipSide = floatArrayOf(1f, -1f, -1f, 1f, 1f, -1f)
    private var fishPlaced = false
    private val fishShown = FloatArray(FishCount)
    private val fishBeat = FloatArray(FishCount) // tail-beat phase, advances with swim speed
    // v0.10.0: realistic koi (ported from KoiPondEffect, MIT), one per slot; varieties change with the subject.
    private val koi = Array(FishCount) { KoiFish(KoiVariety.Kohaku, seed = it * 5 + 1) }
    private var schoolKey: Any? = Unit

    /** Each subject gets its own mix of koi varieties (stable per subject). */
    fun school(key: Any?) {
        if (key == schoolKey) return
        schoolKey = key
        val v = KoiVariety.entries
        val start = ((key?.hashCode() ?: 0) and 0x7fffffff) % v.size
        for (i in 0 until FishCount) koi[i].variety = v[(start + i * 2) % v.size]
    }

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

    private var pokeAt = -10f

    /** A tap on the tank (v0.9.0): the surface sloshes, the fish dart and some turn round. */
    fun poke() {
        kick(if (rnd.nextBoolean()) 0.14f else -0.14f)
        pokeAt = time
        for (i in 0 until FishCount) if (rnd.nextFloat() < 0.5f) {
            fishFlip[i] = 0.9f + rnd.nextFloat() * 0.5f
            fishFlipSide[i] = if (rnd.nextBoolean()) 1f else -1f
            fishW[i] += fishFlipSide[i] * 1.2f
        }
    }

    private fun poked(): Float {
        val t = time - pokeAt
        return if (t in 0f..0.9f) 1f - t / 0.9f else 0f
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
        val poke = poked()
        swimRange(level, wPx, h, d)
        val xmin = rangeMin
        val xmax = max(rangeMax, rangeMin)
        val baseLen = h * FishLength
        if (!fishPlaced) {
            fishPlaced = true
            for (i in 0 until FishCount) {
                fishX[i] = xmin + (xmax - xmin) * ((i * 0.37f + 0.15f) % 1f)
                fishY[i] = h * fishDepth[i]
                fishS[i] = fishSpeed[i] * d
            }
        }
        val fit = fitScale(xmax - xmin, baseLen)
        val y0 = h * 0.2f
        val y1 = h * 0.8f
        for (i in 0 until FishCount) {
            val len = baseLen * fishScale[i] * fit
            val fits = fishOn && level > 0.0005f && (xmax - xmin) > len * (0.9f + i * 1.45f)
            val goal = if (fits) 1f else 0f
            fishShown[i] += (goal - fishShown[i]) * min(1f, dt * 5f)
            val x = fishX[i]
            val y = fishY[i]
            val a = fishA[i]
            val ca = cos(a)
            val sa = sin(a)
            // Wander: a smooth, personal noise angle relative to the heading (meanders, climbs, dives).
            val f = fishFreq[i]
            var wa = 0.85f * sin(time * 0.37f * f + fishPhase[i]) + 0.5f * sin(time * 0.93f * f + fishPhase[i] * 2.1f)
            if (fishFlip[i] > 0f) { wa += fishFlipSide[i] * 2.3f; fishFlip[i] -= dt }
            // Now and then a fish changes its mind and swings round in a wide arc.
            else if (rnd.nextFloat() < dt * 0.045f) { fishFlip[i] = 1.1f + rnd.nextFloat() * 0.6f; fishFlipSide[i] = if (rnd.nextBoolean()) 1f else -1f }
            var sx = ca + cos(a + wa) * 0.85f
            var sy = sa + sin(a + wa) * 0.85f
            // Soft walls, felt a little ahead of the head so turns start early and stay wide.
            val px = x + ca * len * 0.9f
            val py = y + sa * len * 0.9f
            val mx = len * 1.15f
            val my = h * 0.26f
            sx += 2.4f * sq(((xmin + mx - px) / mx).coerceIn(0f, 1.5f)) - 2.4f * sq(((px - (xmax - mx)) / mx).coerceIn(0f, 1.5f))
            sy += 2.0f * sq(((y0 + my - py) / my).coerceIn(0f, 1.5f)) - 2.0f * sq(((py - (y1 - my)) / my).coerceIn(0f, 1.5f))
            // Separation from the other visible fish.
            if (fishShown[i] > 0.05f) {
                for (j in 0 until FishCount) {
                    if (j == i || fishShown[j] <= 0.05f) continue
                    val ox = x - fishX[j]
                    val oy = y - fishY[j]
                    val r = len * 1.1f
                    val dd = ox * ox + oy * oy
                    if (dd < r * r && dd > 1e-3f) {
                        val dist = sqrt(dd)
                        val push = (1f - dist / r) * 1.3f
                        sx += ox / dist * push
                        sy += oy / dist * push
                    }
                }
            }
            // Angular inertia and a limited turn rate: no flips, only arcs.
            val err = wrapAngle(atan2(sy, sx) - a)
            val wMax = 1.7f + poke * 1.6f + happy * 0.8f
            fishW[i] = (fishW[i] + (6f * err - 3.8f * fishW[i]) * dt).coerceIn(-wMax, wMax)
            fishA[i] = wrapAngle(a + fishW[i] * dt)
            // Varied speed: a slow surge plus the odd quick dart; slower in tight turns; faster while celebrating.
            val surge = 1f + 0.35f * sin(time * 0.7f + fishPhase[i] * 1.3f) + max(0f, sin(time * 0.31f + fishPhase[i] * 2.1f) - 0.6f) * 1.6f
            val sDes = fishSpeed[i] * d * surge * (1f + happy * 1.6f + poke * 2.4f) * (1f - 0.3f * min(1f, abs(fishW[i]) / 1.7f))
            fishS[i] += (sDes - fishS[i]) * min(1f, dt * 2.5f)
            fishX[i] = (x + cos(fishA[i]) * fishS[i] * dt).coerceIn(xmin - len * 0.6f, max(xmin - len * 0.6f, xmax + len * 0.5f))
            fishY[i] = (y + sin(fishA[i]) * fishS[i] * dt).coerceIn(h * 0.06f, h * 0.94f)
            // Tail beats faster when it swims faster (and while turning).
            fishBeat[i] += dt * (7f + fishS[i] / d * 0.35f + abs(fishW[i]) * 2.5f)
            if (fishBeat[i] > 6283f) fishBeat[i] -= 6283.1853f
            // A little bubble from the fish's mouth now and then (re-uses a bubble slot).
            if (fishShown[i] > 0.9f && rnd.nextFloat() < dt * 0.18f) {
                val bi = rnd.nextInt(BubbleCount)
                val fillW = min(edgeBase(level, wPx, h, d), wPx).coerceAtLeast(1f)
                bubX[bi] = ((fishX[i] + cos(fishA[i]) * len * 0.5f) / fillW).coerceIn(0f, 1f)
                bubY[bi] = ((fishY[i] + sin(fishA[i]) * len * 0.5f) / h - 0.08f).coerceIn(0.15f, 0.8f)
                bubR[bi] = 0.45f + rnd.nextFloat() * 0.3f
            }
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

    // Where fish centres may go (px), written by [swimRange] (no Pair: nothing is allocated per frame).
    private var rangeMin = 0f
    private var rangeMax = 0f

    /** Where fish centres may go (px): clear of the rounded start cap and of the leaning, waving surface. */
    private fun swimRange(level: Float, w: Float, h: Float, d: Float) {
        val edgeMin = edgeBase(level, w, h, d) - waveAmp(d, level, w, h) * 2f - abs(tilt) * h / 2f
        val capEnd = if (level >= 0.999f) w - h * 0.55f else Float.MAX_VALUE
        val baseLen = h * FishLength
        rangeMin = h * 0.45f + baseLen * 0.35f
        rangeMax = min(edgeMin, capEnd) - baseLen * 0.55f - 1.5f * d
    }

    private fun sq(x: Float): Float = x * x

    private fun wrapAngle(a: Float): Float {
        var x = a
        val tau = 2f * PI.toFloat()
        while (x > PI.toFloat()) x -= tau
        while (x < -PI.toFloat()) x += tau
        return x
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

    /**
     * Draws the school: each fish is a realistic koi ([KoiFish]) seen from above, its spine posed every frame
     * (undulation faster when it swims faster) and bent along the arc it is turning on (v0.12.0). Fish deeper in the
     * tank (a slow per-fish drift) look a touch smaller and softer, with their shadow further away.
     */
    private fun drawFish(scope: DrawScope, level: Float, tint: Color, dark: Boolean, w: Float, h: Float, d: Float) = with(scope) {
        swimRange(level, w, h, d)
        val xmin = rangeMin
        val xmax = rangeMax
        if (xmax <= xmin) return@with
        val happy = celebrating()
        val baseLen = h * FishLength
        val fit = fitScale(xmax - xmin, baseLen)
        for (i in 0 until FishCount) {
            val shown = fishShown[i]
            if (shown <= 0.02f) continue
            val z = 0.5f + 0.5f * sin(time * 0.13f * fishFreq[i] + fishPhase[i] * 1.7f) // 0 near the top .. 1 deep
            val zScale = 1.05f - 0.12f * z
            val len = baseLen * fishScale[i] * fit * shown * zScale
            val hop = if (happy > 0f) -abs(sin(time * 9f + i)) * 2.2f * d * happy else 0f
            val bob = sin(time * 1.6f + fishPhase[i]) * 0.5f * d
            val heading = fishA[i]
            val cx = fishX[i]
            val cy = fishY[i] + bob + hop
            // Curvature of the arc it swims (turn rate / speed) x one spine segment = the body bend.
            val seg = len / KoiFish.LENGTH_IN_SEGMENTS
            val turn = (-fishW[i] * seg / max(fishS[i], 5f * d)).coerceIn(-0.13f, 0.13f)
            val alpha = shown * (1f - 0.16f * z)
            val fish = koi[i]
            fish.pose(cx + cos(heading) * len * 0.5f, cy + sin(heading) * len * 0.5f, heading, len, fishBeat[i] * (1f + happy * 0.6f), swim = 1f, turn = turn)
            val sh = 0.75f + 0.6f * z
            fish.draw(this, tint, alpha = alpha, shadow = Offset(0.04f * len * sh, 0.1f * len * sh), shadowAlpha = (if (dark) 0.3f else 0.22f) * (1.1f - 0.3f * z))
        }
    }

    private companion object {
        const val FishCount = 6
        const val BubbleCount = 10
        const val FishLength = 0.68f // of bar height (koi are slender)
        const val CelebrateSeconds = 1.8f

    }
}
