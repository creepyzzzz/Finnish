package com.basharat.neet.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import kotlinx.coroutines.launch
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.basharat.neet.data.Subject
import com.basharat.neet.ui.guide.GuideBlocker
import com.basharat.neet.ui.guide.TickfishHeading
import com.basharat.neet.ui.guide.TickfishRenderer
import com.basharat.neet.ui.guide.tickPulse
import com.basharat.neet.ui.fish.KoiFish
import com.basharat.neet.ui.fish.KoiVariety
import com.basharat.neet.ui.theme.AppType
import com.basharat.neet.ui.theme.LocalAppColors
import com.basharat.neet.ui.theme.LocalSettings
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.basic.Text
import ui.feice.mochi.effect.content.MochiBlurRevealText
import ui.feice.mochi.effect.content.MochiBlurRevealUnit
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.emphasized

/** One 100 % moment: a subject ([subject] set) or the whole syllabus ([subject] null). */
@Immutable
data class Moment(val subject: Subject?, val chapters: Int, val ticks: Int, val replay: Boolean, val id: Long = System.nanoTime())

/** Who is celebrating right now. Provided at the root; the Syllabus bar replays through it. */
@Stable
class CelebrationState {
    var playing by mutableStateOf<Moment?>(null)
        private set

    fun play(moment: Moment) { playing = moment }
    internal fun finished(moment: Moment) { if (playing?.id == moment.id) playing = null }
}

val LocalCelebration = staticCompositionLocalOf<CelebrationState?> { null }

/**
 * The 100 % moment (v0.9.0), drawn over everything for about four seconds, one tap skips:
 *  1. the screen calms (page colour veil) and the subject's colour SURGES up from the bottom as liquid that overshoots
 *     and sloshes (a rising haptic charge, a soft knock at the crest);
 *  2. a school of fish swims in from both sides and lines up along a big tick; as the last one arrives they FUSE
 *     into Tickfish, who draws itself over them (a heavy confirm), pops its eye (a light click) and bobs;
 *  3. type-led reveal above the liquid: the subject in its colour, "100 %" rolling up, then what it means in words
 *     (success haptic); the whole syllabus gets four layered liquids, four schools and two confetti bursts;
 *  4. Tickfish swims off, the liquid drains, the veil lifts.
 * Bubbles rise the whole time and pop as rings at the surface. Flat colours only. Everything is drawn in one Canvas
 * from a clock read in the draw phase; the texts only recompose when their beat starts. Reduce motion: a still
 * card (flat liquid, Tickfish, the words) that fades in and out, one success haptic.
 */
@Composable
fun CelebrationOverlay(state: CelebrationState, confetti: ConfettiState?) {
    val moment = state.playing
    GuideBlocker("celebration", moment != null)
    if (moment == null) return
    key(moment.id) { MomentPlayer(moment, confetti) { state.finished(moment) } }
}

private const val ExitAt = 4.1f
private const val ExitLength = 0.8f
private const val RestLevel = 0.56f

@Composable
private fun MomentPlayer(moment: Moment, confetti: ConfettiState?, onDone: () -> Unit) {
    val reduce = mochiReduceMotion()
    val speed = LocalSettings.current.speed.factor
    val haptic = MochiTheme.haptic
    val app = LocalAppColors.current
    val cs = MochiTheme.colorScheme
    val dark = cs.isDark
    val density = LocalDensity.current
    val colors: List<Color> = remember(moment, app) {
        when (moment.subject) {
            null -> listOf(app.physics, app.chemistry, app.botany, app.zoology)
            Subject.PHYSICS -> listOf(app.physics)
            Subject.CHEMISTRY -> listOf(app.chemistry)
            Subject.BOTANY -> listOf(app.botany)
            Subject.ZOOLOGY -> listOf(app.zoology)
        }
    }
    val main = colors.first()
    val sim = remember(moment) { MomentSim(colors.size, if (moment.subject == null) 16 else 14) }
    var clock by remember { mutableFloatStateOf(0f) }
    val exitAt = remember { floatArrayOf(ExitAt) }
    val done by rememberUpdatedState(onDone)
    val veil = MochiDefaults.groupedBackground()

    // The clock (+ the haptic score). Reduce motion: hold the finished pose, then fade.
    LaunchedEffect(moment, reduce) {
        if (reduce) {
            haptic.success()
            sim.still()
            val start = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                clock = (now - start) / 1e9f
                if (clock > 3.0f || exitAt[0] < 3.0f && clock > exitAt[0] + 0.25f) break
            }
            done()
            return@LaunchedEffect
        }
        var prev = 0L
        var t = 0f
        val score = HapticScore(moment.subject == null)
        while (t < exitAt[0] + ExitLength) {
            withFrameNanos { now ->
                val dt = if (prev == 0L) 0f else ((now - prev) / 1e9f).coerceAtMost(1f / 30f)
                prev = now
                t += dt * speed
                sim.step(dt * speed, t, exitAt[0])
                clock = t
            }
            score.play(t, sim, exitAt[0], haptic) { at ->
                if (moment.subject == null) {
                    confetti?.burst(Offset(sim.width * 0.12f, sim.height * 0.92f), Burst.Strong)
                    confetti?.burst(Offset(sim.width * 0.88f, sim.height * 0.92f), Burst.Strong)
                } else Unit
            }
        }
        done()
    }

    val skip = {
        if (exitAt[0] > clock + 0.05f) exitAt[0] = clock.coerceAtLeast(if (reduce) 0f else 0.6f)
    }
    BackHandler { skip() }

    val beat by remember { derivedStateOf { beatOf(clock) } }
    // v0.10.0 type: three quiet lines (what, 100%, one plain fact), nothing shouted.
    val title = moment.subject?.title ?: "NEET syllabus"
    val sub = when {
        moment.chapters == 0 -> "Preview"
        moment.subject == null -> "All ${moment.chapters} chapters complete"
        else -> "${moment.chapters} chapters complete"
    }
    val renderer = remember { TickfishRenderer() }
    val pose = remember { TickfishRenderer.Pose() }
    // Glass number: the Canvas records itself into [backdrop] so the glyphs can refract it.
    val backdrop = rememberGraphicsLayer()
    val canvasBox = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val roll = remember { Animatable(0f) }
    val shownNumber = remember { Animatable(0f) }
    val tilt = rememberTilt(enabled = !reduce)
    val numberOn = reduce || beat >= 2
    LaunchedEffect(numberOn) {
        if (!numberOn) return@LaunchedEffect
        launch { shownNumber.animateTo(1f, tween(220)) }
        roll.animateTo(1f, tween((1100 / speed).toInt().coerceAtLeast(1), easing = LinearEasing))
    }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                // Reduce motion: plain fade in / out.
                if (reduce) {
                    val t = clock
                    val out = if (exitAt[0] < 3f) exitAt[0] else 2.75f
                    alpha = (t / 0.2f).coerceIn(0f, 1f) * (1f - ((t - out) / 0.25f).coerceIn(0f, 1f))
                }
            }
            // Takes every touch while it plays (nothing scrolls underneath); a tap skips to the end.
            .pointerInput(moment) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    var up = false
                    while (!up) {
                        val e = awaitPointerEvent()
                        e.changes.forEach { it.consume() }
                        up = e.changes.all { !it.pressed }
                    }
                    skip()
                }
            }
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = "${moment.subject?.title ?: "Syllabus"} 100 percent complete. $sub. Tap to close."
            },
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .onPlaced { canvasBox[0] = it }
                .drawWithContent {
                    backdrop.record { this@drawWithContent.drawContent() }
                    drawLayer(backdrop)
                },
        ) {
            val t = clock
            sim.width = size.width
            sim.height = size.height
            sim.density = density.density
            // 1. Calm veil.
            val veilIn = if (reduce) 1f else smooth01(t / 0.3f)
            val veilOut = if (reduce) 1f else 1f - smooth01((t - exitAt[0] - 0.35f) / 0.45f)
            drawRect(veil, alpha = veilIn * veilOut) // opaque once in: nothing of the app shows through
            // 2. Liquid (layers, top-most first so lower layers paint over).
            for (i in colors.indices.reversed()) {
                sim.liquidPath(i, t, reduce)
                drawPath(sim.path, colors[i])
            }
            // 3. Bubbles and their pops.
            if (!reduce) sim.drawBubbles(this, t)
            // 4. Fish school, then Tickfish.
            // v0.10.0: Tickfish is a realistic koi whose markings carry the subject colour.
            val fishColor = lerp(main, Color.Black, if (dark) 0.04f else 0.12f)
            if (!reduce) sim.drawSchool(this, t, colors, dark)
            sim.posePrimary(pose, t, reduce, exitAt[0])
            val c = sim.tickCenter(t, reduce, exitAt[0])
            val sz = sim.tickSize()
            val a = sim.tickAlpha(t, reduce, exitAt[0])
            renderer.draw(this, c, sz, fishColor, lerp(main, Color.Black, 0.55f), pose, rotation = sim.tickRotation(t, reduce, exitAt[0]), alpha = a, water = main, shadow = true)
        }

        // Typographic reveal, above the risen liquid (v0.10.0: calm iOS hierarchy, one colour accent, no caps).
        Column(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 56.dp, start = 32.dp, end = 32.dp)
                .graphicsLayer {
                    if (!reduce) {
                        val out = smooth01((clock - exitAt[0]) / 0.4f)
                        alpha = 1f - out
                        translationY = -out * 10.dp.toPx()
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val styles = MochiTheme.textStyles
            MochiBlurRevealText(
                text = title,
                visible = reduce || beat >= 1,
                unit = MochiBlurRevealUnit.Line,
                style = styles.body.emphasized().copy(textAlign = TextAlign.Center),
                color = main,
                maxLines = 1,
            )
            // v0.12.0: the number is Liquid Glass, set like the iOS lock-screen clock (rolls 88 -> 100, never shows 0).
            GlassPercent(
                progress = { if (reduce) 1f else roll.value },
                visible = { if (reduce) 1f else shownNumber.value },
                light = { if (reduce) 0f else glassLightSweep(clock - 1.05f) + tilt[0] * 0.45f - tilt[1] * 0.2f },
                backdrop = backdrop,
                backdropOrigin = { canvasBox[0] },
                tint = main,
                dark = dark,
            )
            MochiBlurRevealText(
                text = sub,
                visible = reduce || beat >= 3,
                unit = MochiBlurRevealUnit.Line,
                style = styles.subhead.copy(textAlign = TextAlign.Center),
                color = cs.onSurfaceVariant,
                maxLines = 2,
            )
        }
        if (!moment.replay) {
            MochiBlurRevealText(
                text = "Tap the full bar to see this again",
                visible = reduce || beat >= 5,
                unit = MochiBlurRevealUnit.Line,
                style = MochiTheme.textStyles.footnote.copy(textAlign = TextAlign.Center),
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 2,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(start = 32.dp, end = 32.dp, bottom = 28.dp)
                    .graphicsLayer { if (!reduce) alpha = 1f - smooth01((clock - exitAt[0]) / 0.3f) },
            )
        }
    }
}

/** 0 before anything, 1 subject, 2 counter, 3 the fact line (at the tick), 5 hint. */
private fun beatOf(t: Float): Int = when {
    t < 0.75f -> 0
    t < 1.05f -> 1
    t < 2.3f -> 2
    t < 2.9f -> 3
    else -> 5
}

private fun smooth01(x: Float): Float { val t = x.coerceIn(0f, 1f); return t * t * (3f - 2f * t) }

/** The crafted haptic rhythm. Each cue fires once, when the clock passes its time. */
private class HapticScore(private val syllabus: Boolean) {
    private var nextCharge = 0
    private var crest = false
    private var lock = false
    private var eye = false
    private var success = false
    private var success2 = false
    private var drain = false
    private var start = false
    private var arrivals = 0

    fun play(t: Float, sim: MomentSim, exitAt: Float, h: ui.feice.mochi.haptic.MochiHaptic, burst: (Float) -> Unit) {
        if (!start) { start = true; h.tick(0.35f, 0.4f) }
        // Rising charge: a tick each time the surge passes another sixth of its height (they come fast, then slow).
        val rise = sim.riseFraction()
        while (nextCharge < 6 && rise >= (nextCharge + 1) / 7f) { h.chargeTick((nextCharge + 1) / 6f); nextCharge++ }
        if (!crest && sim.crested()) { crest = true; h.boundaryHit(0.5f) }
        // Pitter-patter as the school arrives: every second fish.
        val arrived = sim.arrivedCount(t)
        while (arrivals < arrived) { arrivals++; if (arrivals % 2 == 0 && t < exitAt) h.microTick() }
        if (!lock && t >= FuseAt) { lock = true; if (t < exitAt) h.heavyConfirm() }
        if (!eye && t >= EyeAt) { eye = true; if (t < exitAt) h.lightClick() }
        if (!success && t >= 2.15f) { success = true; if (t < exitAt) { h.success(); if (syllabus) burst(t) } }
        if (syllabus && !success2 && t >= 2.55f) { success2 = true; if (t < exitAt) h.success() }
        if (!drain && t >= exitAt + 0.1f) { drain = true; h.liquidPinchOff(0.4f) }
    }
}

private const val FuseAt = 1.62f
private const val EyeAt = 2.02f
private const val TickAt = 1.88f

/** Liquid springs, fish school, bubbles: plain floats stepped by the clock. */
private class MomentSim(private val layers: Int, private val fishCount: Int) {
    var width = 0f
    var height = 0f
    var density = 3f
    val path = Path()

    private val level = FloatArray(layers)
    private val levelV = FloatArray(layers)
    private var tilt = 0f
    private var tiltV = 1.4f
    private var maxLevel = 0f
    private var crestSeen = false
    private val rnd = Random(11)

    // Fish: start side and depth, arrival time.
    private val fStartLeft = BooleanArray(fishCount) { it % 2 == 0 }
    private val fDepth = FloatArray(fishCount) { 0.15f + rnd.nextFloat() * 0.7f }
    private val fArrive = FloatArray(fishCount)
    private val fPhase = FloatArray(fishCount) { rnd.nextFloat() * 6.28f }

    // Bubbles.
    private val bX = FloatArray(BubbleN) { rnd.nextFloat() }
    private val bBorn = FloatArray(BubbleN) { 0.1f + rnd.nextFloat() * 3.6f }
    private val bSpeed = FloatArray(BubbleN) { 70f + rnd.nextFloat() * 90f }
    private val bR = FloatArray(BubbleN) { 1.6f + rnd.nextFloat() * 2.6f }
    private var ringA: Stroke? = null
    private var ringB: Stroke? = null
    private val fishPath = Path()

    init {
        // Arrivals alternate sides and run tail to head along the tick, so the line grows like a pen stroke.
        for (i in 0 until fishCount) { fArrive[i] = 0.82f + i * (0.72f / fishCount) }
    }

    fun still() {
        for (i in 0 until layers) level[i] = RestLevel * (i + 1) / layers
        tilt = 0f; tiltV = 0f
    }

    fun step(dt: Float, t: Float, exitAt: Float) {
        if (dt <= 0f) return
        val draining = t >= exitAt + 0.1f
        for (i in 0 until layers) {
            val delay = 0.04f + i * 0.16f
            if (t < delay) continue
            val goal = if (draining) -0.06f else RestLevel * (i + 1) / layers
            val k = if (draining) 30f else 46f
            val zeta = if (draining) 0.9f else 0.52f
            // Sub-steps keep the spring stable at any frame rate.
            var left = dt
            while (left > 0f) {
                val h = min(left, 1f / 240f)
                val acc = -k * (level[i] - goal) - 2f * zeta * sqrt(k) * levelV[i]
                levelV[i] += acc * h
                level[i] += levelV[i] * h
                left -= h
            }
        }
        val w = 2f * PI.toFloat() * 0.9f
        tiltV += (-w * w * tilt - 2f * 0.18f * w * tiltV) * dt
        tilt += tiltV * dt
        val top = level[layers - 1]
        if (top > maxLevel) maxLevel = top
        if (!crestSeen && t > 0.3f && levelV[layers - 1] < 0f) crestSeen = true
    }

    fun riseFraction(): Float = (level[layers - 1] / RestLevel).coerceIn(0f, 1.2f)
    fun crested(): Boolean = crestSeen
    fun arrivedCount(t: Float): Int = fArrive.count { t >= it }

    private fun surfaceY(i: Int, x: Float, t: Float, reduce: Boolean): Float {
        val base = height * (1f - level[i])
        if (reduce) return base
        val d = density
        val amp = (16f * exp(-1.1f * t) + 3.5f) * d
        val waves = sin(x / (68f * d) + t * 2.6f + i * 1.7f) * amp + sin(x / (31f * d) - t * 3.9f + i * 0.9f) * amp * 0.35f
        return base + waves + tilt * (x - width / 2f) * 0.08f
    }

    fun liquidPath(i: Int, t: Float, reduce: Boolean) {
        path.reset()
        if (level[i] <= -0.05f || width <= 0f) return
        val steps = 48
        path.moveTo(0f, height + 2f)
        for (s in 0..steps) {
            val x = width * s / steps
            path.lineTo(x, surfaceY(i, x, t, reduce))
        }
        path.lineTo(width, height + 2f)
        path.close()
    }

    /** Big Tickfish: centred in the risen liquid. */
    fun tickSize(): Float = min(width * 0.62f, height * RestLevel * 0.78f)
    private fun tickRest(): Offset = Offset(width / 2f, height * (1f - RestLevel * 0.47f))

    fun tickCenter(t: Float, reduce: Boolean, exitAt: Float): Offset {
        val c = tickRest()
        if (reduce) return c
        val bob = sin(t * 2.2f) * 3f * density * smooth01((t - 2.2f) / 0.6f)
        val out = smooth01((t - exitAt) / 0.7f)
        // Leaves the way it faces (up and to the right).
        val head = TickfishHeading * (PI.toFloat() / 180f)
        val dist = out * out * height * 0.7f
        return Offset(c.x + cos(head) * dist, c.y + bob + sin(head) * dist)
    }

    fun tickRotation(t: Float, reduce: Boolean, exitAt: Float): Float {
        if (reduce) return 0f
        val joy = sin((t - EyeAt).coerceAtLeast(0f) * 9f) * 6f * exp(-(t - EyeAt).coerceAtLeast(0f) * 3f) * if (t > EyeAt) 1f else 0f
        return joy - smooth01((t - exitAt) / 0.5f) * 8f
    }

    fun tickAlpha(t: Float, reduce: Boolean, exitAt: Float): Float =
        if (reduce) 1f else 1f - smooth01((t - exitAt - 0.3f) / 0.4f)

    fun posePrimary(pose: TickfishRenderer.Pose, t: Float, reduce: Boolean, exitAt: Float) {
        if (reduce) {
            pose.draw = 1f; pose.eyePop = 1f; pose.swim = 0f; pose.wag = 0f; pose.squash = 0f; pose.blink = 0f; pose.tick = 0f
            return
        }
        pose.draw = smooth01((t - FuseAt) / 0.4f)
        val e = ((t - EyeAt) / 0.32f).coerceIn(0f, 1f)
        pose.eyePop = if (e <= 0f) 0f else 1f + 0.5f * sin(e * PI.toFloat()) * (1f - e)
        val idle = smooth01((t - 2.2f) / 0.5f)
        val away = smooth01((t - exitAt) / 0.4f)
        pose.swim = 0.25f * idle + away * 0.9f
        pose.phase = t * (5f + away * 9f)
        pose.wag = sin(t * 3f) * 0.08f * idle
        pose.squash = sin(((t - FuseAt) / 0.5f).coerceIn(0f, 1f) * PI.toFloat()) * 0.6f
        pose.blink = 0f
        // The climax (v0.10.0): the straight fish bends into the tick with the success haptic, holds, relaxes.
        pose.tick = tickPulse(t - TickAt, hold = 0.85f)
        if (t >= exitAt) pose.tick *= 1f - smooth01((t - exitAt) / 0.25f)
    }

    /** Each koi swims from its side to its slot along the (straight) Tickfish, then fades as Tickfish is drawn in. */
    fun drawSchool(scope: DrawScope, t: Float, colors: List<Color>, dark: Boolean) = with(scope) {
        if (t < 0.35f || t > FuseAt + 0.6f) return@with
        val sz = tickSize()
        val c = tickRest()
        val renderer = slotRenderer
        val len = sz * 0.17f
        val fade = 1f - smooth01((t - FuseAt - 0.05f) / 0.35f)
        for (i in 0 until fishCount) {
            val u = 0.06f + 0.88f * i / (fishCount - 1).coerceAtLeast(1)
            val p = renderer.pointAt(u)
            val q = renderer.pointAt((u + 0.03f).coerceAtMost(1f))
            val slot = Offset(c.x + (p.x - 50f) * sz / 100f, c.y + (p.y - 50f) * sz / 100f)
            val slotAngle = atan2(q.y - p.y, q.x - p.x)
            val leave = fArrive[i] - 0.78f
            val k = ((t - leave) / 0.78f).coerceIn(0f, 1f)
            if (k <= 0f) continue
            val e = 1f - (1f - k) * (1f - k) * (1f - k)
            val sx = if (fStartLeft[i]) -len * 2f else width + len * 2f
            val surfaceRest = height * (1f - RestLevel)
            val sy = surfaceRest + (height - surfaceRest) * (0.18f + fDepth[i] * 0.72f)
            val wig = sin(t * 13f + fPhase[i]) * (1f - e) * 7f * density
            val x = sx + (slot.x - sx) * e
            val y = sy + (slot.y - sy) * e + wig
            val travel = atan2(slot.y - sy, slot.x - sx)
            val ang = if (k < 1f) lerpAngle(travel, slotAngle, e * e * e) else slotAngle
            val col = colors[i % colors.size]
            val fish = school[i]
            fish.hi = lerp(col, Color.Black, if (dark) 0.04f else 0.12f)
            val l = len * (1f + (1f - fade) * 0.25f)
            val speed = if (k < 1f) 16f else 7f
            fish.pose(x + cos(ang) * l / 2f, y + sin(ang) * l / 2f, ang, l, t * speed + fPhase[i], swim = if (k < 1f) 1f else 0.45f)
            fish.draw(this, col, alpha = fade, shadow = Offset(0.05f * l, 0.09f * l), shadowAlpha = 0.18f)
        }
    }

    private val slotRenderer = TickfishRenderer()
    private val school = Array(fishCount) { i -> KoiFish(KoiVariety.entries[(i * 2 + i / 5) % KoiVariety.entries.size], seed = 20 + i) }

    fun drawBubbles(scope: DrawScope, t: Float) = with(scope) {
        val d = density
        val top = level[layers - 1]
        if (top <= 0.01f) return@with
        for (i in 0 until BubbleN) {
            val age = t - bBorn[i]
            if (age < 0f) continue
            val x = bX[i] * width
            val y = height + 8f * d - age * bSpeed[i] * d
            val surf = surfaceY(layers - 1, x, t, false)
            val r = bR[i] * d
            if (y > surf + r) {
                val st = ringA ?: Stroke(1.1f * d).also { ringA = it }
                drawCircle(Color.White, radius = r, center = Offset(x, y), alpha = 0.42f, style = st)
            } else {
                // Pop: a ring that widens and fades over 0.2 s, then the bubble is reborn lower down.
                val popAge = (surf + r - y) / (bSpeed[i] * d)
                if (popAge < 0.2f) {
                    val st = ringB ?: Stroke(1f * d).also { ringB = it }
                    drawCircle(Color.White, radius = r * (1f + popAge * 6f), center = Offset(x, surf), alpha = 0.5f * (1f - popAge / 0.2f), style = st)
                } else if (t < 3.6f) {
                    bBorn[i] = t + rnd.nextFloat() * 0.4f
                    bX[i] = rnd.nextFloat()
                }
            }
        }
    }

    private companion object {
        const val BubbleN = 26
        fun lerpAngle(a: Float, b: Float, f: Float): Float {
            var d = b - a
            while (d > PI) d -= 2f * PI.toFloat()
            while (d < -PI) d += 2f * PI.toFloat()
            return a + d * f
        }
    }
}
