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
    private val fishDepth = floatArrayOf(0.5f, 0.36f, 0.64f, 0.44f, 0.58f, 0.4f)
    private val fishSpeed = floatArrayOf(10f, 13f, 7.5f, 11.5f, 8.5f, 12.5f) // dp per second
    private val fishScale = floatArrayOf(1f, 0.86f, 0.94f, 0.8f, 0.9f, 0.84f)
    private val fishPhase = floatArrayOf(0f, 1.7f, 3.1f, 4.4f, 2.3f, 5.2f)
    private val fishU = floatArrayOf(0.25f, 0.7f, 0.5f, 0.12f, 0.88f, 0.4f) // place in the swim range, 0..1
    private val fishDir = floatArrayOf(1f, -1f, 1f, -1f, -1f, 1f)
    private val fishFace = floatArrayOf(1f, -1f, 1f, -1f, -1f, 1f)
    private val fishShown = FloatArray(FishCount)
    private val fishBeat = FloatArray(FishCount) // tail-beat phase, advances with swim speed
    private val fishDrift = FloatArray(FishCount) // current depth offset (share of height), eases toward fishDriftGoal
    private val fishDriftGoal = FloatArray(FishCount)
    private val species = IntArray(FishCount) { it }
    private var schoolKey: Any? = Unit

    /** Each subject gets its own mix of home-aquarium species (stable per subject). */
    fun school(key: Any?) {
        if (key == schoolKey) return
        schoolKey = key
        val start = ((key?.hashCode() ?: 0) and 0x7fffffff) % SchoolOrder.size
        for (i in 0 until FishCount) species[i] = SchoolOrder[(start + i) % SchoolOrder.size]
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
        for (i in 0 until FishCount) if (rnd.nextFloat() < 0.5f) fishDir[i] = -fishDir[i]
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
        val (xmin, xmax) = swimRange(level, wPx, h, d)
        val baseLen = h * FishLength
        for (i in 0 until FishCount) {
            val len = baseLen * fishScale[i] * fitScale(xmax - xmin, baseLen)
            val fits = fishOn && level > 0.0005f && (xmax - xmin) > len * (0.9f + i * 1.45f)
            val goal = if (fits) 1f else 0f
            fishShown[i] += (goal - fishShown[i]) * min(1f, dt * 5f)
            val range = (xmax - xmin).coerceAtLeast(1f)
            // Varied speed: a slow surge plus the odd quick dart, faster while celebrating.
            val surge = 1f + 0.35f * sin(time * 0.7f + fishPhase[i] * 1.3f) + max(0f, sin(time * 0.31f + fishPhase[i] * 2.1f) - 0.6f) * 1.6f
            val pxs = fishSpeed[i] * d * surge * (1f + happy * 1.6f + poked() * 2.4f)
            val v = pxs / range
            fishU[i] += fishDir[i] * v * dt * abs(fishFace[i]).coerceAtLeast(0.25f)
            if (fishU[i] >= 1f) { fishU[i] = 1f; fishDir[i] = -1f }
            if (fishU[i] <= 0f) { fishU[i] = 0f; fishDir[i] = 1f }
            // Now and then a fish changes its mind mid-tank.
            if (rnd.nextFloat() < dt * 0.06f) fishDir[i] = -fishDir[i]
            fishFace[i] += (fishDir[i] - fishFace[i]) * min(1f, dt * 5.5f)
            // Tail beats faster when it swims faster (and while turning).
            fishBeat[i] += dt * (7f + pxs / d * 0.35f + (1f - abs(fishFace[i])) * 6f)
            if (fishBeat[i] > 6283f) fishBeat[i] -= 6283.1853f
            // Gentle depth drift: pick a new depth now and then and ease toward it.
            if (rnd.nextFloat() < dt * 0.12f) fishDriftGoal[i] = (rnd.nextFloat() - 0.5f) * 0.22f
            fishDrift[i] += (fishDriftGoal[i] - fishDrift[i]) * min(1f, dt * 0.6f)
            // A little bubble from the fish's mouth now and then (re-uses a bubble slot).
            if (fishShown[i] > 0.9f && rnd.nextFloat() < dt * 0.18f) {
                val b = rnd.nextInt(BubbleCount)
                val fillW = min(edgeBase(level, wPx, h, d), wPx).coerceAtLeast(1f)
                val cx = xmin + (xmax - xmin) * fishU[i]
                bubX[b] = ((cx + fishFace[i] * len * 0.5f) / fillW).coerceIn(0f, 1f)
                bubY[b] = ((fishDepth[i] + fishDrift[i]) - 0.08f).coerceIn(0.15f, 0.8f)
                bubR[b] = 0.45f + rnd.nextFloat() * 0.3f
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

    /**
     * Draws the school. Each fish is built every frame from its species' profile in fish-length units (nose at +0.5,
     * tail tip at -0.5, facing +x) with a travelling body wave (bigger toward the tail), a beating tail and fins
     * that trail the wave, then turned (scaleX through 0) and placed. One shared Path per part, no allocation.
     */
    private fun drawFish(scope: DrawScope, level: Float, tint: Color, dark: Boolean, w: Float, h: Float, d: Float) = with(scope) {
        val (xmin, xmax) = swimRange(level, w, h, d)
        if (xmax <= xmin) return@with
        val happy = celebrating()
        val baseLen = h * FishLength
        val shadow = lerp(tint, Color.Black, 0.6f).copy(alpha = if (dark) 0.28f else 0.2f)
        for (i in 0 until FishCount) {
            val shown = fishShown[i]
            if (shown <= 0.02f) continue
            val sp = Species[species[i]]
            val len = baseLen * fishScale[i] * fitScale(xmax - xmin, baseLen) * sp.size
            val cx = xmin + (xmax - xmin) * fishU[i]
            val hop = if (happy > 0f) -abs(sin(time * 9f + i)) * 2.2f * d * happy else 0f
            val bob = sin(time * 1.6f + fishPhase[i]) * 0.8f * d
            val half = len * sp.reach
            val depth = fishDepth[i] + fishDrift[i]
            val cy = (h * depth + bob + hop).coerceIn(half + 1.2f * d, h - half - 1.2f * d)
            // Depth cue: fish lower in the tank read a touch smaller and softer.
            val z = ((depth - 0.3f) / 0.4f).coerceIn(0f, 1f)
            val zScale = 1.04f - 0.1f * z
            val alpha = shown * (1f - 0.12f * z)
            val face = fishFace[i]
            val sx = if (abs(face) < 0.08f) 0.08f * (if (face < 0f) -1f else 1f) else face
            val beat = fishBeat[i] * (1f + happy * 0.6f)
            buildFish(sp, beat)
            withTransform({
                translate(cx, cy)
                scale(sx * shown * zScale * len, shown * zScale * len, Offset.Zero)
            }) {
                // Soft contact shadow under the body for depth on any liquid colour.
                withTransform({ translate(0f, 0.06f) }) { drawPath(body, shadow, alpha = alpha) }
                drawPath(fins, sp.fin, alpha = alpha * sp.finAlpha)
                drawPath(tail, sp.tailBrush ?: SolidTail(sp.tail), alpha = alpha * sp.finAlpha)
                drawPath(body, sp.body, alpha = alpha)
                clipPath(body) { drawPattern(sp, alpha, beat) }
                // Eye: white with a dark pupil, rides the head.
                val ey = -0.035f + wave(0.33f, beat)
                drawCircle(Color.White, 0.055f, Offset(0.33f, ey), alpha = alpha)
                drawCircle(Color(0xFF14161A), 0.03f, Offset(0.345f, ey), alpha = alpha)
            }
        }
    }

    /** Lateral offset of the spine at x (fish units): a travelling wave that grows toward the tail. */
    private fun wave(x: Float, beat: Float): Float {
        val t = (0.5f - x).coerceIn(0f, 1f)
        return 0.055f * t * t * sin(beat - 6.5f * t)
    }

    private fun buildFish(sp: FishSpecies, beat: Float) {
        body.rewind()
        tail.rewind()
        fins.rewind()
        val xn = 0.5f
        val xp = sp.peduncle
        val n = 9
        // Top contour nose -> peduncle, then bottom contour back to the nose.
        for (k in 0..n) {
            val u = 1f - k / n.toFloat() // 1 = nose, 0 = peduncle
            val x = xp + (xn - xp) * u
            val hb = sp.height * profile(u, sp.ped)
            val y = -hb * sp.topBias + wave(x, beat)
            if (k == 0) body.moveTo(x, y) else body.lineTo(x, y)
        }
        for (k in n downTo 0) {
            val u = 1f - k / n.toFloat()
            val x = xp + (xn - xp) * u
            val hb = sp.height * profile(u, sp.ped) * (1f + sp.belly * max(0f, sin(PI.toFloat() * u)))
            body.lineTo(x, hb * (2f - sp.topBias) + wave(x, beat))
        }
        body.close()

        // Tail from the peduncle, beating a little behind the body wave.
        val py = wave(xp, beat)
        val ph = sp.height * sp.ped
        val tipX = xp - sp.tailLen
        val wag = 0.11f * sin(beat - 7.4f)
        val tipY = py + wag
        val spread = sp.tailSpread * (1f + 0.08f * sin(beat * 2f))
        when (sp.tailKind) {
            TailKind.Forked -> {
                tail.moveTo(xp + 0.02f, py - ph)
                tail.quadraticTo(xp - sp.tailLen * 0.5f, tipY - spread * 0.6f, tipX, tipY - spread)
                tail.lineTo(tipX + sp.tailLen * 0.42f, tipY)
                tail.lineTo(tipX, tipY + spread)
                tail.quadraticTo(xp - sp.tailLen * 0.5f, tipY + spread * 0.6f, xp + 0.02f, py + ph)
                tail.close()
            }
            TailKind.Round -> {
                tail.moveTo(xp + 0.02f, py - ph)
                tail.cubicTo(xp - sp.tailLen * 0.6f, tipY - spread * 1.1f, tipX - 0.04f, tipY - spread * 0.4f, tipX - 0.04f, tipY)
                tail.cubicTo(tipX - 0.04f, tipY + spread * 0.4f, xp - sp.tailLen * 0.6f, tipY + spread * 1.1f, xp + 0.02f, py + ph)
                tail.close()
            }
            TailKind.Fan -> {
                // Guppy / molly: a wide rounded fan that ripples.
                tail.moveTo(xp + 0.02f, py - ph)
                tail.lineTo(tipX + 0.02f, tipY - spread)
                tail.quadraticTo(tipX - 0.08f, tipY + 0.03f * sin(beat * 2f), tipX + 0.02f, tipY + spread)
                tail.lineTo(xp + 0.02f, py + ph)
                tail.close()
            }
            TailKind.Veil -> {
                // Betta: a long flowing veil that trails the wave and droops.
                val droop = 0.06f
                tail.moveTo(xp + 0.04f, py - ph)
                tail.cubicTo(xp - 0.12f, py - spread, tipX + 0.1f, tipY - spread * 0.9f + droop, tipX, tipY + droop * 0.5f + 0.04f * sin(beat * 1.5f))
                tail.cubicTo(tipX + 0.06f, tipY + spread + droop, xp - 0.12f, py + spread * 1.1f, xp + 0.04f, py + ph)
                tail.close()
            }
        }

        // Fins that trail the body wave: dorsal (top) and anal (bottom).
        if (sp.dorsal > 0f) {
            val x0 = sp.finStart
            val x1 = x0 - sp.finLen
            val y0 = -sp.height * profile(((x0 - xp) / (xn - xp)).coerceIn(0f, 1f), sp.ped) * sp.topBias + wave(x0, beat)
            val y1 = -sp.height * sp.ped + wave(x1, beat)
            val lag = wave(x1 - 0.1f, beat - 0.6f)
            fins.moveTo(x0, y0 + 0.01f)
            fins.quadraticTo(x0 - sp.finLen * 0.35f, y0 - sp.dorsal, x1 - sp.finSweep, y1 - sp.dorsal * 0.85f + lag)
            fins.lineTo(x1, y1 + 0.01f)
            fins.close()
        }
        if (sp.anal > 0f) {
            val x0 = sp.finStart - 0.04f
            val x1 = x0 - sp.finLen
            val y0 = sp.height * profile(((x0 - xp) / (xn - xp)).coerceIn(0f, 1f), sp.ped) * (2f - sp.topBias) + wave(x0, beat)
            val y1 = sp.height * sp.ped + wave(x1, beat)
            val lag = wave(x1 - 0.1f, beat - 0.6f)
            fins.moveTo(x0, y0 - 0.01f)
            fins.quadraticTo(x0 - sp.finLen * 0.35f, y0 + sp.anal, x1 - sp.finSweep, y1 + sp.anal * 0.85f + lag)
            fins.lineTo(x1, y1 - 0.01f)
            fins.close()
        }
        // A small pectoral fin that flutters.
        val fx = 0.18f
        val fy = sp.height * 0.35f + wave(fx, beat)
        val flap = 0.05f + 0.035f * sin(beat * 1.7f)
        fins.moveTo(fx, fy)
        fins.lineTo(fx - 0.13f, fy + flap)
        fins.lineTo(fx - 0.09f, fy - 0.01f)
        fins.close()
    }

    /** Half-height of the body along it (u: 0 = peduncle, 1 = nose), never below the peduncle ratio. */
    private fun profile(u: Float, ped: Float): Float {
        val s = sin(PI.toFloat() * (u * 0.86f + 0.07f))
        val nose = if (u > 0.82f) 1f - (u - 0.82f) / 0.18f * 0.55f else 1f
        return max(ped, (ped + (1f - ped) * s) * nose)
    }

    private fun DrawScope.drawPattern(sp: FishSpecies, alpha: Float, beat: Float) {
        val top = -0.5f
        when (sp.pattern) {
            Pattern.Neon -> {
                // Electric blue stripe along the side, red on the rear belly.
                drawRect(Color(0xFFFF2E4D), Offset(-0.35f, 0.0f + wave(-0.1f, beat)), Size(0.5f, 0.2f), alpha = alpha)
                drawRect(Color(0xFF1FB8FF), Offset(-0.3f, -0.055f + wave(0.1f, beat)), Size(0.82f, 0.055f), alpha = alpha)
            }
            Pattern.Clown -> {
                for (x in floatArrayOf(0.25f, 0.02f, -0.2f)) {
                    val wx = x + 0f
                    drawRect(Color(0xFF111214), Offset(wx - 0.055f, top), Size(0.11f, 1f), alpha = alpha * 0.85f)
                    drawRect(Color.White, Offset(wx - 0.035f, top), Size(0.07f, 1f), alpha = alpha)
                }
            }
            Pattern.Angel -> {
                for (x in floatArrayOf(0.2f, -0.02f)) {
                    drawRect(Color(0xFF26282C), Offset(x - 0.03f, top), Size(0.06f, 1f), alpha = alpha * 0.9f)
                }
            }
            Pattern.Zebra -> {
                for (k in 0 until 4) {
                    val y = -0.075f + k * 0.045f
                    drawRect(Color(0xFF2F5BD8), Offset(-0.3f, y + wave(0f, beat)), Size(0.8f, 0.022f), alpha = alpha)
                }
            }
            Pattern.Gold -> {
                drawRect(Color(0xFFFFD866), Offset(-0.3f, 0.03f + wave(0f, beat)), Size(0.8f, 0.2f), alpha = alpha * 0.7f)
            }
            Pattern.Molly -> {
                drawRect(Color.White, Offset(-0.1f, -0.1f + wave(0.1f, beat)), Size(0.5f, 0.03f), alpha = alpha * 0.12f)
            }
            Pattern.Guppy -> {
                drawRect(Color(0xFFFF8A3D), Offset(-0.25f, -0.03f + wave(-0.15f, beat)), Size(0.14f, 0.07f), alpha = alpha * 0.8f)
            }
            Pattern.Betta -> {
                drawRect(Color(0xFF6E5BFF), Offset(-0.3f, -0.2f), Size(0.4f, 0.4f), alpha = alpha * 0.35f)
            }
        }
    }

    private val tail = Path()
    private val fins = Path()

    private companion object {
        const val FishCount = 6
        const val BubbleCount = 10
        const val FishLength = 0.6f // of bar height
        const val CelebrateSeconds = 1.8f

        /** Spreads species so neighbours in a school differ. */
        val SchoolOrder = intArrayOf(0, 3, 6, 1, 4, 7, 2, 5)

        /** Home-aquarium species, drawn from their real silhouettes and colours (no external art). */
        val Species: Array<FishSpecies> = arrayOf(
            // 0 Neon tetra: slim, silver-grey, blue line and red rear belly, small forked tail.
            FishSpecies("Neon tetra", Color(0xFFCAD3DE), Color(0xFFB9C4D2), Color(0xFFD9E1EA), height = 0.15f, ped = 0.32f, tailLen = 0.24f, tailSpread = 0.13f,
                tailKind = TailKind.Forked, dorsal = 0.06f, anal = 0.05f, finStart = 0.02f, finLen = 0.1f, pattern = Pattern.Neon, size = 0.92f),
            // 1 Guppy: small grey body, big orange-to-blue fan tail.
            FishSpecies("Guppy", Color(0xFFC3C9D3), Color(0xFFFFB066), Color(0xFFFF8A3D), height = 0.13f, ped = 0.36f, tailLen = 0.36f, tailSpread = 0.26f,
                tailKind = TailKind.Fan, dorsal = 0.06f, anal = 0f, finStart = -0.02f, finLen = 0.14f, pattern = Pattern.Guppy, size = 0.95f,
                tailBrush = Brush.horizontalGradient(listOf(Color(0xFF3D7BFF), Color(0xFFFF8A3D)), startX = -0.6f, endX = -0.2f)),
            // 2 Betta: royal blue, long flowing red-violet fins and veil tail.
            FishSpecies("Betta", Color(0xFF3346D6), Color(0xFFE0315A), Color(0xFFD8336B), height = 0.15f, ped = 0.4f, tailLen = 0.36f, tailSpread = 0.3f,
                tailKind = TailKind.Veil, dorsal = 0.16f, anal = 0.2f, finStart = 0.08f, finLen = 0.26f, finSweep = 0.1f, pattern = Pattern.Betta, size = 1.02f,
                finAlpha = 0.9f, reach = 0.42f,
                tailBrush = Brush.horizontalGradient(listOf(Color(0xFF8A3FFC), Color(0xFFE0315A)), startX = -0.7f, endX = -0.2f)),
            // 3 Clownfish: orange with three white bands edged in black, rounded tail.
            FishSpecies("Clownfish", Color(0xFFFF7A1A), Color(0xFFFF8F33), Color(0xFFFF7A1A), height = 0.2f, ped = 0.34f, tailLen = 0.2f, tailSpread = 0.15f,
                tailKind = TailKind.Round, dorsal = 0.06f, anal = 0.05f, finStart = 0.12f, finLen = 0.22f, pattern = Pattern.Clown, size = 0.95f),
            // 4 Angelfish: tall silver disc with dark vertical bars and long triangular fins.
            FishSpecies("Angelfish", Color(0xFFE6E2D6), Color(0xFFD9D4C6), Color(0xFFCFC9BA), height = 0.24f, ped = 0.3f, tailLen = 0.2f, tailSpread = 0.17f,
                tailKind = TailKind.Forked, dorsal = 0.3f, anal = 0.32f, finStart = 0.12f, finLen = 0.2f, finSweep = 0.12f, pattern = Pattern.Angel, size = 0.9f,
                reach = 0.52f),
            // 5 Goldfish: chubby orange-gold, lighter belly, flowing forked tail.
            FishSpecies("Goldfish", Color(0xFFFF9A1F), Color(0xFFFFB347), Color(0xFFFFA733), height = 0.21f, ped = 0.33f, tailLen = 0.3f, tailSpread = 0.2f,
                tailKind = TailKind.Forked, dorsal = 0.08f, anal = 0.04f, finStart = 0.12f, finLen = 0.16f, pattern = Pattern.Gold, size = 1f, belly = 0.12f,
                finAlpha = 0.85f),
            // 6 Zebra danio: slim, pale with blue horizontal stripes.
            FishSpecies("Zebra danio", Color(0xFFEAF0F7), Color(0xFFD8E1EE), Color(0xFFDDE5F0), height = 0.14f, ped = 0.32f, tailLen = 0.24f, tailSpread = 0.13f,
                tailKind = TailKind.Forked, dorsal = 0.05f, anal = 0.05f, finStart = 0.0f, finLen = 0.12f, pattern = Pattern.Zebra, size = 0.95f),
            // 7 Molly: velvety black, deep body, fan tail.
            FishSpecies("Black molly", Color(0xFF1F2026), Color(0xFF26272E), Color(0xFF26272E), height = 0.19f, ped = 0.42f, tailLen = 0.24f, tailSpread = 0.19f,
                tailKind = TailKind.Fan, dorsal = 0.1f, anal = 0.05f, finStart = 0.06f, finLen = 0.2f, pattern = Pattern.Molly, size = 0.96f),
        )
    }
}

private enum class TailKind { Forked, Round, Fan, Veil }

private enum class Pattern { Neon, Guppy, Betta, Clown, Angel, Gold, Zebra, Molly }

private fun SolidTail(c: Color): Brush = androidx.compose.ui.graphics.SolidColor(c)

/** One species, in fish-length units. [reach] = half its full height with fins (keeps it inside the liquid). */
private class FishSpecies(
    val name: String,
    val body: Color,
    val tail: Color,
    val fin: Color,
    val height: Float,
    val ped: Float,
    val tailLen: Float,
    val tailSpread: Float,
    val tailKind: TailKind,
    val dorsal: Float,
    val anal: Float,
    val finStart: Float,
    val finLen: Float,
    val pattern: Pattern,
    val size: Float,
    val finSweep: Float = 0.04f,
    val belly: Float = 0f,
    val topBias: Float = 1f,
    val finAlpha: Float = 0.8f,
    val reach: Float = 0.34f,
    val tailBrush: Brush? = null,
) {
    val peduncle: Float get() = 0.5f - (1f - tailLen) // body spans nose .. 1 - tailLen
}
