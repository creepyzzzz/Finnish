@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.finnish.app.ui.components

import ui.feice.mochi.theme.haptic
import ui.feice.mochi.effect.glass.mochiBackdropSource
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import android.graphics.RuntimeShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.BlendMode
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
import com.finnish.app.ui.theme.LocalSettings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import com.finnish.app.ui.fish.KoiFish
import com.finnish.app.ui.fish.KoiVariety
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
    /**
     * v0.29.0 "Every chapter hatches a koi": how many koi live in the pond (the Syllabus passes the subject's finished
     * chapters; 1..10). Null = the old school of six. A rise on the same [key] hatches the new koi.
     */
    koi: Int? = null,
    /** v0.39.0: the trough is a Mochi liquid-glass capsule (Liquid Glass style only); the water swims on top of it. */
    glass: Boolean = false,
    /**
     * v0.46.0 "Fish Switch": a change of [key] (the subject) sends this school swimming out the way of the switch,
     * the next subject's school swims in from the other side and the water sloshes to its level. Off = the old
     * change (colour + level spring, the school simply changes).
     */
    switchFish: Boolean = false,
) {
    val glassMat = if (glass) MochiTheme.materials.controlGlass else null
    val reduce = mochiReduceMotion()
    val speed = LocalSettings.current.speed.factor
    val dark = MochiTheme.colorScheme.isDark
    val onSurface = MochiTheme.colorScheme.onSurface
    val target = (progress ?: 0f).coerceIn(0f, 1f)
    val level = remember { Animatable(target) }
    val sim = remember { LiquidSim() }
    sim.switchOn = switchFish && fish && !reduce && progress != null
    sim.rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Rtl
    sim.school(key)
    val hatchOn = LocalSettings.current.koiHatch
    SideEffect {
        val count = if (hatchOn) koi else null
        sim.koi(count, key, animate = !reduce && fish && progress != null, previous = if (count != null) KoiSeen.get(key) else null)
        if (count != null && progress != null) KoiSeen.put(key, count)
    }
    val tint by animateColorAsState(color, if (reduce) snap() else tween(420), label = "liquidTint")
    var frame by remember { mutableLongStateOf(0L) }
    val seen = remember { arrayOfNulls<Any>(1) }
    val loaded = remember { booleanArrayOf(false) }

    LaunchedEffect(target, key, reduce, progress == null) {
        if (progress == null) return@LaunchedEffect
        val sameKey = loaded[0] && seen[0] == key
        val switched = loaded[0] && seen[0] != key
        val first = !loaded[0]
        loaded[0] = true
        seen[0] = key
        val from = level.value
        if (reduce || first) {
            level.snapTo(target)
            return@LaunchedEffect
        }
        if (switched && sim.switchOn) {
            // Fish Switch: the water runs to the new level on a softer spring (a little overshoot = the slosh), starting
            // from however fast it was already moving, so a second switch mid-way never jerks it.
            level.animateTo(target, spring(dampingRatio = 0.6f, stiffness = 95f * speed * speed), initialVelocity = sim.levelVelocity())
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
            // v0.44.4: hold still while a menu / sheet is over the page (PageCalm): its glass re-renders the page
            // behind it every frame the pond moves.
            !PageCalm.calm &&
            !(entry != null && navigator?.isMovingOrCovered(entry) == true) &&
            sim.wantsFrames(level.value)
        while (true) {
            snapshotFlow { shouldTick() }.first { it }
            var prev = 0L
            while (shouldTick()) {
                withFrameNanos { now ->
                    val dt = if (prev == 0L) 0f else ((now - prev) / 1e9f).coerceAtMost(0.05f)
                    prev = now
                    sim.step(dt * speed, level.value.coerceIn(0f, 1f), fish)
                    frame = now
                }
            }
        }
    }

    val percent = (target * 100f).toInt()
    val haptic = MochiTheme.haptic
    val currentTap by rememberUpdatedState(onTap)
    val currentTarget by rememberUpdatedState(target)
    val pond = fish && !reduce
    val dir = androidx.compose.ui.platform.LocalLayoutDirection.current
    // v0.12.0 pond: tap = drop a food pellet where you tap (the nearest koi come to eat it); a full bar still replays
    // the celebration. Drag sideways = stir (ripples, the fish scatter). Vertical drags are left to the page scroll.
    val tapModifier = if (onTap == null) Modifier else Modifier
        .pointerInput(pond) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val slop = viewConfiguration.touchSlop
                var stirring = false
                var gaveUp = false
                var last = down.position
                val rtl = dir == LayoutDirection.Rtl
                fun px(x: Float) = if (rtl) size.width - x else x
                while (true) {
                    val e = awaitPointerEvent()
                    val c = e.changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed) break
                    val dx = c.position.x - down.position.x
                    val dy = c.position.y - down.position.y
                    if (!stirring && !gaveUp) {
                        if (abs(dy) > slop && abs(dy) > abs(dx)) gaveUp = true
                        else if (abs(dx) > slop) { stirring = true; if (pond) haptic.tick(0.2f, 0.3f) }
                    }
                    if (stirring) {
                        c.consume()
                        if (pond) sim.stir(px(c.position.x), c.position.y, if (rtl) -(c.position.x - last.x) else c.position.x - last.x)
                        last = c.position
                    }
                }
                sim.stirEnd()
                if (!stirring && !gaveUp) {
                    val full = currentTarget >= 0.9999f
                    if (!full && pond && level.value > 0.0005f) {
                        sim.feed(px(down.position.x), down.position.y)
                        haptic.tick(0.3f, 0.4f)
                    }
                    currentTap?.invoke(full)
                }
            }
        }
        .semantics {
            onClick(label = if (target >= 0.9999f) "Replay the celebration" else "Feed the fish") {
                val full = target >= 0.9999f
                if (!full && pond) sim.feed(-1f, -1f)
                onTap(full)
                true
            }
        }
    sim.trough = glassMat == null
    androidx.compose.foundation.layout.Box(modifier.fillMaxWidth().height(height)) {
    if (glassMat != null) {
        val backdrop = ui.feice.mochi.effect.glass.rememberMochiBackdrop()
        androidx.compose.foundation.layout.Box(Modifier.matchParentSize().mochiBackdropSource(backdrop))
        ui.feice.mochi.effect.glass.MochiGlassSurface(Modifier.matchParentSize(), material = glassMat, backdrop = backdrop) {}
    }
    Spacer(
        Modifier
            .matchParentSize()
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
                val rtl = dir == LayoutDirection.Rtl
                if (rtl) {
                    withTransform({ scale(-1f, 1f, Offset(size.width / 2f, size.height / 2f)) }) {
                        sim.draw(this, level.value.coerceIn(0f, 1f), tint, onSurface, dark, fish && !reduce)
                    }
                } else {
                    sim.draw(this, level.value.coerceIn(0f, 1f), tint, onSurface, dark, fish && !reduce)
                }
            },
    )
    }
}


/**
 * v0.46.0 Fish Switch: a subject change made by a swipe leaves its finger velocity here (px/s, screen direction, + =
 * to the right) just before it changes the subject, so the pond sends the schools the same way, as fast as the flick.
 * A change with no fresh swipe (a pill tap) goes by the subjects' order instead.
 */
object FishSwitchCue {
    private var vx = 0f
    private var at = 0L
    fun swipe(velocityPx: Float) {
        vx = velocityPx
        at = android.os.SystemClock.uptimeMillis()
    }
    internal fun take(): Float? {
        val fresh = at != 0L && android.os.SystemClock.uptimeMillis() - at < 600L
        at = 0L
        return if (fresh) vx else null
    }
}

/** v0.29.0: the koi count each pond (by key) last showed in this run, so a hatch missed while disposed still plays. */
private object KoiSeen {
    private val map = HashMap<Any?, Int>()
    fun get(key: Any?): Int? = map[key]
    fun put(key: Any?, n: Int) { map[key] = n }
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
    private val fishDepth = floatArrayOf(0.5f, 0.36f, 0.64f, 0.44f, 0.58f, 0.4f, 0.52f, 0.33f, 0.62f, 0.47f) // starting lane (share of height)
    private val fishSpeed = floatArrayOf(13f, 16f, 10f, 14.5f, 11f, 15.5f, 12f, 14f, 10.5f, 13.5f) // cruise, dp per second
    private val fishScale = floatArrayOf(1f, 0.86f, 0.94f, 0.8f, 0.9f, 0.84f, 0.78f, 0.88f, 0.82f, 0.76f)
    private val fishPhase = floatArrayOf(0f, 1.7f, 3.1f, 4.4f, 2.3f, 5.2f, 0.9f, 3.8f, 2.7f, 5.9f)
    private val fishFreq = floatArrayOf(1f, 1.23f, 0.81f, 1.11f, 0.92f, 1.37f, 1.05f, 0.87f, 1.29f, 0.96f) // personal wander tempo
    private val fishX = FloatArray(FishCount) // centre, px
    private val fishY = FloatArray(FishCount)
    private val fishA = floatArrayOf(0f, PI.toFloat(), 0.3f, PI.toFloat() - 0.4f, -0.2f, PI.toFloat() + 0.3f, 0.6f, PI.toFloat() - 0.7f, -0.5f, PI.toFloat() + 0.6f) // heading, rad
    private val fishW = FloatArray(FishCount) // angular velocity, rad/s
    private val fishS = FloatArray(FishCount) // speed, px/s
    private val fishFlip = FloatArray(FishCount) // seconds left of a change of mind (a wide U-turn)
    private val fishFlipSide = floatArrayOf(1f, -1f, -1f, 1f, 1f, -1f, 1f, -1f, 1f, -1f)
    private var fishPlaced = false
    private val fishShown = FloatArray(FishCount)
    private val fishBeat = FloatArray(FishCount) // tail-beat phase, advances with swim speed
    // v0.10.0: realistic koi (ported from KoiPondEffect, MIT), one per slot; varieties change with the subject.
    private val koi = Array(FishCount) { KoiFish(KoiVariety.Kohaku, seed = it * 5 + 1) }
    private var schoolKey: Any? = Unit

    // v0.29.0 "Every chapter hatches a koi": how many koi live in this pond (the subject's finished chapters, at least
    // one, at most FishCount). Raising it on the same subject hatches the new koi; a new subject just sets it.
    private var koiLimit = LegacyKoi
    /** v0.32.0: true when the pond holds one koi per finished chapter (never hide koi for lack of room; shrink them). */
    private var koiMode = false
    private var limitKey: Any? = Unit
    private val hatchAge = FloatArray(FishCount) { -1f } // seconds since it hatched, < 0 = not hatching

    /**
     * [previous] = how many koi this pond last showed for [key] anywhere in this run ([KoiSeen]), so a chapter finished
     * while the pond was scrolled away (and disposed) still hatches when the pond comes back.
     */
    fun koi(count: Int?, key: Any?, animate: Boolean, previous: Int?) {
        val n = (count ?: LegacyKoi).coerceIn(1, FishCount)
        koiMode = count != null
        if (limitKey != key) {
            limitKey = key
            for (i in 0 until FishCount) hatchAge[i] = -1f
            koiLimit = if (count != null && previous != null) previous.coerceIn(1, FishCount) else n
        }
        if (n == koiLimit) return
        if (n < koiLimit) for (i in n until FishCount) hatchAge[i] = -1f
        if (animate && n > koiLimit) {
            for (i in koiLimit until n) hatchAge[i] = Pending
        }
        koiLimit = n
    }

    /** A new koi: it appears small in the open water with a ring and a few bubbles, and grows in with a happy wiggle. */
    private fun hatch(i: Int) {
        val h = lastH
        val d = lastDensity
        val fillEnd = (min(edgeBase(lastLevel, lastW, h, d), lastW) - h * 0.6f).coerceAtLeast(h * 0.8f)
        val x = h * 0.6f + (fillEnd - h * 0.6f) * (0.25f + 0.5f * rnd.nextFloat())
        val y = h * (0.35f + 0.3f * rnd.nextFloat())
        fishX[i] = x; fishY[i] = y
        fishShown[i] = 0f
        hatchAge[i] = 0f
        fishA[i] = if (rnd.nextBoolean()) 0f else PI.toFloat()
        ripple(x, y, 1.1f)
        for (k in 0 until 3) {
            val bi = rnd.nextInt(BubbleCount)
            val fillW = min(edgeBase(lastLevel, lastW, h, d), lastW).coerceAtLeast(1f)
            bubX[bi] = (x / fillW + (rnd.nextFloat() - 0.5f) * 0.04f).coerceIn(0f, 1f)
            bubY[bi] = (y / h - 0.05f * k).coerceIn(0.15f, 0.85f)
            bubR[bi] = 0.5f + rnd.nextFloat() * 0.4f
        }
    }

    private fun hatching(): Boolean {
        for (i in 0 until FishCount) if (hatchAge[i] >= 0f) return true
        return false
    }

    /**
     * Each subject gets its own school (stable per subject). v0.46.0: a subject (an enum key) has its own species: a
     * leading variety, a few of a second one, and its own build (slimmer or rounder), so a Fish Switch reads as one
     * school leaving and another arriving. Other keys keep the old hashed mix.
     */
    fun school(key: Any?) {
        if (key == schoolKey) return
        val old = schoolKey
        schoolKey = key
        val cue = FishSwitchCue.take()
        if (switchOn && fishPlaced && lastW > 0f && lastH > 0f && old != Unit) startSwitch(old, key, cue)
        val v = KoiVariety.entries
        val ord = (key as? Enum<*>)?.ordinal
        if (ord != null) {
            val sp = Species[ord % Species.size]
            for (i in 0 until FishCount) {
                koi[i].variety = v[if (i % 3 == 2) sp[1] else sp[0]]
                koi[i].girth = Girth[ord % Girth.size] * (1f + ((i * 7) % 5 - 2) * 0.015f)
            }
        } else {
            val start = ((key?.hashCode() ?: 0) and 0x7fffffff) % v.size
            for (i in 0 until FishCount) { koi[i].variety = v[(start + i * 2) % v.size]; koi[i].girth = 1f }
        }
    }

    // ---- v0.46.0 Fish Switch ------------------------------------------------------------------------------------
    /** Set by the composable: the switch is on, fish are on, motion is allowed and the bar has its value. */
    var switchOn = false
    var rtl = false
    /** The leaving school(s): a small pool of koi that swim out and are gone (fixed arrays, allocated once). */
    private var ghostKoi: Array<KoiFish>? = null
    private val gAlive = BooleanArray(GhostCount)
    private val gX = FloatArray(GhostCount)
    private val gY = FloatArray(GhostCount)
    private val gA = FloatArray(GhostCount)
    private val gW = FloatArray(GhostCount)
    private val gS = FloatArray(GhostCount)
    private val gBeat = FloatArray(GhostCount)
    private val gLen = FloatArray(GhostCount)
    private val gAge = FloatArray(GhostCount)
    private val gDelay = FloatArray(GhostCount)
    private val gDir = FloatArray(GhostCount)
    private val gShown = FloatArray(GhostCount)
    private val gFrom = IntArray(GhostCount)
    private val gKey = arrayOfNulls<Any>(GhostCount)
    /** Per pond fish: 0 = at home, 1 = waiting its turn to swim in, 2 = swimming in. */
    private val enter = IntArray(FishCount)
    private val enterWait = FloatArray(FishCount)
    private val enterAge = FloatArray(FishCount)
    private var swimDir = -1f // the way both schools swim (+1 = right in sim coords)
    private var switchPower = 1f
    private var switchAt = -10f
    private var swellAmp = 0f
    private var levelPrev = -1f
    private var levelVel = 0f
    private var lastStepAt = -10f

    /** How fast the water level is moving now (level per second), so a new spring starts from it. */
    fun levelVelocity(): Float = if (time - lastStepAt < 0.1f) levelVel else 0f

    fun switching(): Boolean {
        if (time - switchAt < 1.6f) return true
        for (g in 0 until GhostCount) if (gAlive[g]) return true
        for (i in 0 until FishCount) if (enter[i] != 0) return true
        return false
    }

    private fun startSwitch(old: Any?, key: Any?, cueVx: Float?) {
        val h = lastH
        val d = lastDensity
        val ord = (key as? Enum<*>)?.ordinal
        val oldOrd = (old as? Enum<*>)?.ordinal
        // Which way: a swipe goes with the finger; a tap goes like a page turn (a later subject = the fish swim left).
        val dir = when {
            cueVx != null && abs(cueVx) > 1f -> sign(cueVx) * (if (rtl) -1f else 1f)
            ord != null && oldOrd != null && ord != oldOrd -> if (ord > oldOrd) -1f else 1f
            else -> -1f
        }
        val power = if (cueVx != null) (abs(cueVx) / d / 1400f).coerceIn(0.8f, 1.6f) else 1f
        swimDir = dir
        switchPower = power
        switchAt = time
        val pool = ghostKoi ?: Array(GhostCount) { KoiFish(KoiVariety.Kohaku, seed = it * 5 + 3) }.also { ghostKoi = it }
        swimRange(lastLevel, lastW, h, d)
        val xmin = rangeMin
        val xmax = max(rangeMax, rangeMin + 1f)
        val baseLen = h * FishLength
        val fit = fitScale(xmax - xmin, baseLen)
        val hurry = 1f / sqrt(power)
        // 1. The school on screen leaves: the fish nearest the way out go first (a wave through the school).
        for (i in 0 until FishCount) {
            val was = enter[i]
            enter[i] = 0
            hatchAge[i] = -1f
            if (was == 1 || fishShown[i] <= 0.02f) { fishShown[i] = 0f; continue }
            val g = freeGhost()
            gAlive[g] = true
            gX[g] = fishX[i]; gY[g] = fishY[i]; gA[g] = fishA[i]; gW[g] = fishW[i]; gS[g] = fishS[i]; gBeat[g] = fishBeat[i]
            gLen[g] = baseLen * fishScale[i] * fit
            gShown[g] = min(1f, fishShown[i])
            gKey[g] = old; gFrom[g] = i; gAge[g] = 0f; gDir[g] = dir
            val u = ((fishX[i] - xmin) / (xmax - xmin)).coerceIn(0f, 1f)
            val behind = if (dir < 0f) u else 1f - u
            gDelay[g] = (0.01f + 0.09f * behind + rnd.nextFloat() * 0.03f) * hurry
            pool[g].variety = koi[i].variety
            pool[g].girth = koi[i].girth
            fishShown[i] = 0f
        }
        // 2. The next school: fish still on their way out from an earlier switch to it turn round and come back
        //    (same place, same speed: a reversal is one continuous arc); the rest swim in one after another.
        var order = 0
        for (i in 0 until FishCount) {
            var back = -1
            for (g in 0 until GhostCount) if (gAlive[g] && gFrom[g] == i && gKey[g] == key) { back = g; break }
            if (back >= 0) {
                fishX[i] = gX[back]; fishY[i] = gY[back]; fishA[i] = gA[back]; fishW[i] = gW[back]; fishS[i] = gS[back]
                fishBeat[i] = gBeat[back]; fishShown[i] = gShown[back]
                enter[i] = 2; enterAge[i] = 0f
                gAlive[back] = false
            } else {
                enter[i] = 1
                enterWait[i] = (0.16f + order * 0.055f + rnd.nextFloat() * 0.035f) * hurry
                order++
            }
        }
        // 3. The water: the surface leans the way the schools go and a swell runs along it.
        tiltVel += dir * 0.7f * power
        swellAmp = power
    }

    /** A free slot in the leaving pool; when all are busy, the one furthest on its way out. */
    private fun freeGhost(): Int {
        var best = 0
        var bestAge = -1f
        for (g in 0 until GhostCount) {
            if (!gAlive[g]) return g
            if (gAge[g] > bestAge) { bestAge = gAge[g]; best = g }
        }
        return best
    }

    private fun stepGhosts(dt: Float, level: Float, w: Float, h: Float, d: Float) {
        val out = min(edgeBase(level, w, h, d), w)
        for (g in 0 until GhostCount) {
            if (!gAlive[g]) continue
            gAge[g] += dt
            val go = gAge[g] >= gDelay[g]
            val err = wrapAngle((if (gDir[g] > 0f) 0f else PI.toFloat()) - gA[g] + (gY[g] / h - 0.5f) * -0.25f * gDir[g])
            // A startled turn (fast, like a C-start) then a straight dash out with a burst of tail beats.
            gW[g] = if (go) (gW[g] + (16f * err - 5.5f * gW[g]) * dt).coerceIn(-5f, 5f) else gW[g] * (1f - min(1f, dt * 2f))
            gA[g] = wrapAngle(gA[g] + gW[g] * dt)
            val sDes = if (go) d * (170f + 130f * switchPower) * (if (abs(err) > 1.2f) 0.7f else 1f) else gS[g]
            gS[g] += (sDes - gS[g]) * min(1f, dt * 4.5f)
            gX[g] += cos(gA[g]) * gS[g] * dt
            gY[g] = (gY[g] + sin(gA[g]) * gS[g] * dt).coerceIn(h * 0.06f, h * 0.94f)
            gBeat[g] += dt * (7f + min(gS[g] / d, 200f) * 0.16f + abs(gW[g]) * 2.5f)
            if (gBeat[g] > 6283f) gBeat[g] -= 6283.1853f
            val len = gLen[g]
            val gone = if (gDir[g] < 0f) gX[g] < -len * 1.3f else gX[g] > out + len * 1.3f
            if (gone || gAge[g] > 3.5f || level <= 0.0005f) gAlive[g] = false
        }
    }

    /** One fish of the arriving school: waits its turn, then swims in from the far side and settles at home. */
    private fun stepEnter(i: Int, dt: Float, len: Float, fits: Boolean, xmin: Float, xmax: Float, level: Float, w: Float, h: Float, d: Float) {
        if (enter[i] == 1) {
            enterWait[i] -= dt
            if (enterWait[i] > 0f) return
            if (!fits) { enter[i] = 0; fishShown[i] = 0f; return }
            val out = min(edgeBase(level, w, h, d), w)
            fishX[i] = if (swimDir < 0f) out + len * 0.75f else -len * 0.75f
            fishY[i] = h * fishDepth[i]
            fishA[i] = (if (swimDir < 0f) PI.toFloat() else 0f) + (fishDepth[i] - 0.5f) * 0.5f * -swimDir
            fishW[i] = 0f
            fishS[i] = d * (150f + 110f * switchPower)
            fishShown[i] = 1f
            enter[i] = 2
            enterAge[i] = 0f
            return
        }
        enterAge[i] += dt
        if (!fits) { enter[i] = 0; return } // the normal loop fades it out
        val gx = xmin + (xmax - xmin) * (0.14f + 0.72f * ((i * 0.37f + 0.15f) % 1f))
        val gy = h * fishDepth[i]
        val ox = gx - fishX[i]
        val oy = gy - fishY[i]
        val dist = sqrt(ox * ox + oy * oy)
        val err = wrapAngle(atan2(oy, ox) - fishA[i])
        fishW[i] = (fishW[i] + (9f * err - 4.2f * fishW[i]) * dt).coerceIn(-3.4f, 3.4f)
        fishA[i] = wrapAngle(fishA[i] + fishW[i] * dt)
        // Arrive: fast from outside, easing off as it nears its place; slower while turning round.
        val cruise = fishSpeed[i] * d
        var sDes = max(cruise * 1.1f, min(d * (150f + 110f * switchPower), dist * 3f))
        if (abs(err) > 1.2f) sDes *= 0.6f
        fishS[i] += (sDes - fishS[i]) * min(1f, dt * (if (sDes < fishS[i]) 6.5f else 4f))
        fishX[i] += cos(fishA[i]) * fishS[i] * dt
        fishY[i] = (fishY[i] + sin(fishA[i]) * fishS[i] * dt).coerceIn(h * 0.06f, h * 0.94f)
        fishBeat[i] += dt * (7f + min(fishS[i] / d, 200f) * 0.16f + abs(fishW[i]) * 2.5f)
        if (fishBeat[i] > 6283f) fishBeat[i] -= 6283.1853f
        // Home: at its place and calmed to a cruise, it hands over to the usual wander (no jump in speed or heading).
        val home = fishX[i] in (xmin + len * 0.3f)..(xmax - len * 0.3f)
        val calm = fishS[i] < cruise * 2.2f
        if (home && ((dist < len * 1.6f && calm) || enterAge[i] > 2.2f)) { enter[i] = 0; fishS[i] = min(fishS[i], cruise * 2.2f) }
        else if (enterAge[i] > 3.5f && fishX[i] in (xmin - len * 0.6f)..(xmax + len * 0.5f)) { enter[i] = 0; fishS[i] = min(fishS[i], cruise * 2.2f) }
    }

    /** 1 well inside the water, 0 a little past its edge (a fish crossing the water's edge fades, no hard cut). */
    private fun edgeFade(cx: Float, len: Float, base: Float): Float = ((base + len * 0.25f - cx) / (len * 0.9f)).coerceIn(0f, 1f)

    // Bubbles: x as a share of the fill, y as share of height (1 = bottom), size.
    private val bubX = FloatArray(BubbleCount) { rnd.nextFloat() }
    private val bubY = FloatArray(BubbleCount) { rnd.nextFloat() }
    private val bubR = FloatArray(BubbleCount) { 0.6f + rnd.nextFloat() * 0.7f }
    private val bubV = FloatArray(BubbleCount) { 0.12f + rnd.nextFloat() * 0.18f }

    private val fill = Path()
    private val edge = Path()
    private val track = Path()
    var trough = true
    private val body = Path()
    private var trackKey = 0L

    // Geometry the draw pass leaves for the next step (px).
    private var lastW = 0f
    private var lastH = 0f
    private var lastDensity = 3f

    // ---- Pond (v0.12.0), after KoiPondEffect (mejdi14/Android-AGSL-Shader-Playground, MIT, notice in ui/fish/Koi.kt):
    // food pellets, ripple rings, two small lilypads (one with a lotus), stirring, caustic light. Fixed arrays only.
    private val pelX = FloatArray(PelletCount)
    private val pelY = FloatArray(PelletCount)
    private val pelAge = FloatArray(PelletCount) { -1f } // < 0 = none
    private val pelEaten = FloatArray(PelletCount) { -1f } // seconds since eaten (a little gulp ring), < 0 = not
    private val pelFishA = IntArray(PelletCount) { -1 } // the two nearest koi go for it
    private val pelFishB = IntArray(PelletCount) { -1 }
    private var nextPellet = 0
    private val ripX = FloatArray(RippleCount)
    private val ripY = FloatArray(RippleCount)
    private val ripAge = FloatArray(RippleCount) { 9f }
    private val ripSize = FloatArray(RippleCount)
    private var nextRipple = 0
    private var lastRippleAt = -10f
    private var stirX = 0f
    private var stirY = 0f
    private var stirAt = -10f
    private var stirring = false
    // Lilypads: place along the fill (share of fill width), lane (share of height), radius (share of height), spin.
    private val padU = floatArrayOf(0.34f, 0.74f)
    private val padV = floatArrayOf(0.34f, 0.66f)
    private val padR = floatArrayOf(0.2f, 0.15f)
    private val padRot = floatArrayOf(25f, 210f)
    private val padOx = FloatArray(2) // pushed offset (px) and its velocity
    private val padOy = FloatArray(2)
    private val padVx = FloatArray(2)
    private val padVy = FloatArray(2)
    private val padShown = FloatArray(2)

    /** Tap (not full): a pellet drops where you tapped, in a ripple. x < 0 = somewhere in the middle (TalkBack). */
    fun feed(x: Float, y: Float) {
        val w = lastW
        val h = lastH
        if (w <= 0f || h <= 0f) return
        val d = lastDensity
        val fillEnd = (min(edgeBase(lastLevel, w, h, d), w) - h * 0.35f).coerceAtLeast(h * 0.5f)
        val px = (if (x < 0f) fillEnd * 0.5f else x).coerceIn(h * 0.45f, fillEnd)
        val py = (if (y < 0f) h * 0.5f else y).coerceIn(h * 0.22f, h * 0.78f)
        val i = nextPellet
        nextPellet = (nextPellet + 1) % PelletCount
        pelX[i] = px; pelY[i] = py; pelAge[i] = 0f; pelEaten[i] = -1f
        // The two nearest visible koi go for it.
        var a = -1; var b = -1; var da = Float.MAX_VALUE; var db = Float.MAX_VALUE
        for (f in 0 until FishCount) {
            if (fishShown[f] < 0.5f) continue
            val dd = (fishX[f] - px) * (fishX[f] - px) + (fishY[f] - py) * (fishY[f] - py)
            if (dd < da) { b = a; db = da; a = f; da = dd } else if (dd < db) { b = f; db = dd }
        }
        pelFishA[i] = a; pelFishB[i] = b
        ripple(px, py, 1f)
    }

    /** Drag: stirs the water under the finger; fish nearby scatter, lilypads get nudged, the surface sloshes. */
    fun stir(x: Float, y: Float, dx: Float) {
        stirX = x; stirY = y; stirAt = time; stirring = true
        if (time - lastRippleAt > 0.07f) { ripple(x, y, 0.7f); lastRippleAt = time }
        if (lastW > 0f) tiltVel += (dx / lastW) * 2.2f
        val h = lastH
        for (k in 0 until 2) {
            val ddx = padCx(k) - x
            val ddy = padCy(k) - y
            val dist = sqrt(ddx * ddx + ddy * ddy)
            val reach = h * 0.9f
            if (dist < reach && dist > 0.5f) {
                val push = (1f - dist / reach) * h * 3f
                padVx[k] += ddx / dist * push
                padVy[k] += ddy / dist * push * 0.4f
            }
        }
    }

    fun stirEnd() { stirring = false }

    private fun ripple(x: Float, y: Float, size: Float) {
        val i = nextRipple
        nextRipple = (nextRipple + 1) % RippleCount
        ripX[i] = x; ripY[i] = y; ripAge[i] = 0f; ripSize[i] = size
    }

    private var lastLevel = 0f
    private fun padCx(k: Int): Float {
        val fillW = min(edgeBase(lastLevel, lastW, lastH, lastDensity), lastW)
        return fillW * padU[k] + sin(time * 0.11f + k * 2.3f) * lastH * 0.35f + padOx[k]
    }
    private fun padCy(k: Int): Float = lastH * padV[k] + sin(time * 0.17f + k * 1.4f) * lastH * 0.08f + padOy[k]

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

    fun wantsFrames(level: Float): Boolean = level > 0.0005f || abs(tilt) > 0.002f || abs(tiltVel) > 0.002f || celebrating() > 0f || hatching() || switching()

    fun step(dt: Float, level: Float, fishOn: Boolean) {
        if (dt <= 0f) return
        // v0.46.0: how fast the level moves (for a spring that starts mid-switch), and during a switch the surface
        // leans against the water's rush (what a real tank does when its water is pushed: volume-preserving lean).
        val fresh = time - lastStepAt < 0.1f && levelPrev >= 0f
        val lv = if (fresh) (level - levelPrev) / dt else 0f
        if (fresh && time - switchAt < 2f) tiltVel -= (lv - levelVel) * 0.55f
        levelVel = lv
        levelPrev = level
        time = (time + dt) % 3600f
        lastStepAt = time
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
        lastLevel = level
        if (fishOn && level > 0.0005f) for (i in 0 until FishCount) if (hatchAge[i] == Pending) hatch(i)
        // Pond: pellets sink a touch and expire, ripples spread, lilypads spring back after a push.
        for (k in 0 until PelletCount) {
            if (pelEaten[k] >= 0f) { pelEaten[k] += dt; if (pelEaten[k] > 0.5f) pelEaten[k] = -1f }
            if (pelAge[k] < 0f) continue
            pelAge[k] += dt
            pelY[k] += sin(pelAge[k] * 2.1f + k) * 0.6f * d * dt
            if (pelAge[k] > 12f) pelAge[k] = -1f
        }
        for (k in 0 until RippleCount) if (ripAge[k] < 9f) ripAge[k] += dt
        val fillW = min(edgeBase(level, wPx, h, d), wPx)
        for (k in 0 until 2) {
            padVx[k] += (-padOx[k] * 6f - padVx[k] * 2.6f) * dt
            padVy[k] += (-padOy[k] * 6f - padVy[k] * 2.6f) * dt
            padOx[k] += padVx[k] * dt
            padOy[k] += padVy[k] * dt
            val r = h * padR[k]
            val ok = fishOn && padCx(k) < fillW - r * 2.2f && fillW > h * (2.6f + k * 3f)
            padShown[k] += ((if (ok) 1f else 0f) - padShown[k]) * min(1f, dt * 3f)
        }
        val stirLive = stirring || time - stirAt < 0.25f
        val fit = fitScale(xmax - xmin, baseLen)
        val y0 = h * 0.2f
        val y1 = h * 0.8f
        stepGhosts(dt, level, wPx, h, d)
        for (i in 0 until FishCount) {
            val len = baseLen * fishScale[i] * fit
            // v0.29.0: only the pond's own koi (koiLimit); past the first six they pack a little closer.
            val hatchingNow = hatchAge[i] >= 0f
            val need = if (koiMode) 0.9f else room(i)
            val fits = fishOn && level > 0.0005f && i < koiLimit && ((xmax - xmin) > len * need || hatchingNow)
            if (enter[i] != 0) {
                stepEnter(i, dt, len, fits, xmin, xmax, level, wPx, h, d)
                if (enter[i] != 0) continue
            }
            val goal = if (fits) 1f else 0f
            if (hatchingNow) {
                hatchAge[i] += dt
                val t = (hatchAge[i] / HatchSeconds).coerceIn(0f, 1f)
                // Grows from a speck with a small overshoot (easeOutBack), then hands over to the normal fade.
                val c = 1.9f
                fishShown[i] = if (fits) (1f + (c + 1f) * (t - 1f) * (t - 1f) * (t - 1f) + c * (t - 1f) * (t - 1f)).coerceIn(0f, 1.12f) else 0f
                fishBeat[i] += dt * 9f // the happy wiggle
                if (t >= 1f) { hatchAge[i] = -1f; fishShown[i] = min(fishShown[i], 1f) }
            } else {
                fishShown[i] += (goal - fishShown[i]) * min(1f, dt * 5f)
            }
            // A hidden fish waits somewhere random in the current tank, so the school spreads out as it grows.
            if (!hatchingNow && enter[i] == 0 && fishShown[i] < 0.02f && rnd.nextFloat() < dt * 2f) {
                fishX[i] = xmin + (xmax - xmin) * rnd.nextFloat()
                fishY[i] = h * (0.25f + 0.5f * rnd.nextFloat())
            }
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
            // Food: the two koi picked for a pellet steer to it (harder) and gulp it when the head gets there.
            var hungry = 0f
            for (k in 0 until PelletCount) {
                if (pelAge[k] < 0f || (pelFishA[k] != i && pelFishB[k] != i)) continue
                val hx = x + ca * len * 0.5f
                val hy = y + sa * len * 0.5f
                val ox = pelX[k] - hx
                val oy = pelY[k] - hy
                val dist = sqrt(ox * ox + oy * oy).coerceAtLeast(0.5f)
                if (dist < len * 0.28f) {
                    pelAge[k] = -1f; pelEaten[k] = 0f; ripple(pelX[k], pelY[k], 0.45f)
                    fishFlip[i] = 0f
                    continue
                }
                sx += ox / dist * 3.2f
                sy += oy / dist * 3.2f
                hungry = 1f
            }
            // Stirring: fish near the finger dart away from it.
            var scared = 0f
            if (stirLive) {
                val ox = x - stirX
                val oy = y - stirY
                val r = h * 1.4f
                val dd = ox * ox + oy * oy
                if (dd < r * r && dd > 1e-3f) {
                    val dist = sqrt(dd)
                    scared = 1f - dist / r
                    sx += ox / dist * 4f * scared
                    sy += oy / dist * 4f * scared
                }
            }
            if (hungry > 0f || scared > 0.2f) fishFlip[i] = 0f
            // Angular inertia and a limited turn rate: no flips, only arcs.
            val err = wrapAngle(atan2(sy, sx) - a)
            val wMax = 1.7f + poke * 1.6f + happy * 0.8f + hungry * 0.9f + scared * 1.8f
            fishW[i] = (fishW[i] + (6f * err - 3.8f * fishW[i]) * dt).coerceIn(-wMax, wMax)
            fishA[i] = wrapAngle(a + fishW[i] * dt)
            // Varied speed: a slow surge plus the odd quick dart; slower in tight turns; faster while celebrating.
            val surge = 1f + 0.35f * sin(time * 0.7f + fishPhase[i] * 1.3f) + max(0f, sin(time * 0.31f + fishPhase[i] * 2.1f) - 0.6f) * 1.6f
            val sDes = fishSpeed[i] * d * surge * (1f + happy * 1.6f + poke * 2.4f + hungry * 1.1f + scared * 2.6f) * (1f - 0.3f * min(1f, abs(fishW[i]) / 1.7f))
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
    private fun fitScale(range: Float, len: Float): Float {
        val fit = (range / (len * 1.6f)).coerceIn(0.6f, 1f)
        if (!koiMode || koiLimit <= 1) return fit
        // v0.32.0 fix: a pond with many koi but little water shrinks them all so every koi fits (they used to fade out
        // right after hatching when the bar was short).
        val need = len * fit * room(koiLimit - 1)
        return fit * (range / need).coerceIn(0.4f, 1f)
    }

    private fun room(i: Int): Float =
        if (i < LegacyKoi) 0.9f + i * 1.45f else 0.9f + (LegacyKoi - 1) * 1.45f + (i - LegacyKoi + 1) * 0.8f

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
        // Trough: quiet, like Mochi's 10 % track, with a hairline (v0.39.0: none when a glass capsule is the trough).
        if (trough) {
            drawPath(track, onSurface.copy(alpha = if (dark) 0.13f else 0.07f))
            drawPath(track, onSurface.copy(alpha = if (dark) 0.10f else 0.06f), style = Stroke(0.5f * d))
        }
        if (level <= 0.0005f) return@with

        val amp = waveAmp(d, level, w, h)
        val base = edgeBase(level, w, h, d)
        val k1 = 2f * PI.toFloat() / (h * 1.15f)
        val k2 = 2f * PI.toFloat() / (h * 0.62f)
        val ph = time * 2.6f
        // v0.46.0 Fish Switch: a swell runs down the surface and dies away (~1.2 s).
        val st = time - switchAt
        val swell = if (st in 0f..1.4f) swellAmp * 1.7f * d * kotlin.math.exp(-st * 2.8f) * min(1f, st * 10f) * (amp / (1.4f * d * (1f + abs(tilt) * 2.2f))).coerceIn(0f, 1f) else 0f
        val k3 = 2f * PI.toFloat() / (h * 1.4f)
        fun surface(y: Float): Float =
            base + amp * sin(k1 * y + ph) + amp * 0.45f * sin(k2 * y - ph * 1.4f) + tilt * (y - h / 2f) +
                (if (swell != 0f) swell * sin(k3 * y - st * 11f) else 0f)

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
                // v0.12.0: caustic light webs drifting on the water (Android 13+; very soft so the level stays clear).
                if (fishOn) drawCaustics(this, base, h, d, dark)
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
                if (fishOn) drawPond(this, h, d, dark)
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
        val waterEdge = edgeBase(level, w, h, d)
        // v0.46.0: the leaving school first (under the arriving one).
        val pool = ghostKoi
        if (pool != null) for (g in 0 until GhostCount) {
            if (!gAlive[g]) continue
            val i = gFrom[g]
            val len = gLen[g]
            val fade = if (gDir[g] > 0f) edgeFade(gX[g], len, waterEdge) else 1f
            val alpha = gShown[g] * fade
            if (alpha <= 0.01f) continue
            val cy = gY[g] + sin(time * 1.6f + fishPhase[i]) * 0.5f * d
            val seg = len / KoiFish.LENGTH_IN_SEGMENTS
            val turn = (-gW[g] * seg / max(gS[g], 5f * d)).coerceIn(-0.13f, 0.13f)
            val fish = pool[g]
            fish.pose(gX[g] + cos(gA[g]) * len * 0.5f, cy + sin(gA[g]) * len * 0.5f, gA[g], len, gBeat[g], swim = 1f, turn = turn)
            fish.draw(this, tint, alpha = alpha, shadow = Offset(0.04f * len, 0.1f * len), shadowAlpha = if (dark) 0.3f else 0.22f)
        }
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
            val alpha = shown * (1f - 0.16f * z) * (if (enter[i] == 2) edgeFade(cx, len, waterEdge) else 1f)
            val fish = koi[i]
            fish.pose(cx + cos(heading) * len * 0.5f, cy + sin(heading) * len * 0.5f, heading, len, fishBeat[i] * (1f + happy * 0.6f), swim = 1f, turn = turn)
            val sh = 0.75f + 0.6f * z
            fish.draw(this, tint, alpha = alpha, shadow = Offset(0.04f * len * sh, 0.1f * len * sh), shadowAlpha = (if (dark) 0.3f else 0.22f) * (1.1f - 0.3f * z))
        }
    }

    private var caustic: Any? = null // RuntimeShader on 33+, created once
    private var causticBrush: ShaderBrush? = null

    private fun drawCaustics(scope: DrawScope, fillW: Float, h: Float, d: Float, dark: Boolean) = with(scope) {
        if (android.os.Build.VERSION.SDK_INT < 33) return@with
        val sh = (caustic ?: runCatching { RuntimeShader(CAUSTIC_AGSL) }.getOrNull()?.also { caustic = it; causticBrush = ShaderBrush(it) }) as? RuntimeShader ?: return@with
        sh.setFloatUniform("uTime", time)
        sh.setFloatUniform("uScale", 1f / (h * 0.5f))
        sh.setFloatUniform("uOff", sin(tilt) * h)
        drawRect(causticBrush!!, size = Size(min(fillW, size.width), h), alpha = if (dark) 0.08f else 0.11f, blendMode = BlendMode.Plus)
    }

    private fun drawPond(scope: DrawScope, h: Float, d: Float, dark: Boolean) = with(scope) {
        // Ripples: thin rings that widen and fade.
        for (k in 0 until RippleCount) {
            val age = ripAge[k]
            if (age >= 1.1f) continue
            val t = age / 1.1f
            val r = h * (0.08f + 0.7f * ripSize[k] * (1f - (1f - t) * (1f - t)))
            drawCircle(Color.White, r, Offset(ripX[k], ripY[k]), alpha = 0.5f * (1f - t) * ripSize[k].coerceAtMost(1f), style = Stroke(0.8f * d))
        }
        // Pellets: small warm grains with a highlight.
        for (k in 0 until PelletCount) {
            if (pelAge[k] < 0f) continue
            val a = (pelAge[k] / 0.15f).coerceIn(0f, 1f) * (1f - ((pelAge[k] - 11f) / 1f).coerceIn(0f, 1f))
            val r = 1.3f * d
            drawCircle(Color(0x33000000), r, Offset(pelX[k] + 0.6f * d, pelY[k] + 1f * d), alpha = a)
            drawCircle(Color(0xFFC98A3D), r, Offset(pelX[k], pelY[k]), alpha = a)
            drawCircle(Color(0xFFF2D19B), r * 0.4f, Offset(pelX[k] - r * 0.3f, pelY[k] - r * 0.3f), alpha = a)
        }
        // Lilypads (above the fish, so the koi swim beneath them), one with a small lotus.
        for (k in 0 until 2) {
            val shown = padShown[k]
            if (shown <= 0.02f) continue
            val cx = padCx(k)
            val cy = padCy(k)
            val r = h * padR[k] * (0.7f + 0.3f * shown)
            val rot = padRot[k] + sin(time * 0.09f + k) * 14f
            val sz = Size(r * 2f, r * 2f)
            drawArc(Color(0x361B526B), rot + 14f, 332f, true, Offset(cx - r + 0.12f * r, cy - r + 0.35f * r), sz, alpha = shown)
            drawArc(Color(0xFF285E48), rot + 14f, 332f, true, Offset(cx - r, cy - r), sz, alpha = shown)
            val ir = r * 0.9f
            drawArc(Color(0xFF3A7D5C), rot + 15f, 330f, true, Offset(cx - ir, cy - ir), Size(ir * 2f, ir * 2f), alpha = shown)
            for (v in 0 until 5) {
                val ang = (rot + 40f + v * 66f) * (PI.toFloat() / 180f)
                drawLine(Color(0x5568B088), Offset(cx, cy), Offset(cx + cos(ang) * r * 0.82f, cy + sin(ang) * r * 0.82f), strokeWidth = max(0.6f, r * 0.05f), alpha = shown)
            }
            if (k == 0) {
                val lx = cx + r * 0.12f
                val ly = cy - r * 0.08f
                val pl = r * 0.55f
                for (pp in 0 until 6) {
                    val ang = (pp * 60f + rot * 0.5f) * (PI.toFloat() / 180f)
                    drawCircle(Color(0xFFF39BB2), pl * 0.36f, Offset(lx + cos(ang) * pl * 0.5f, ly + sin(ang) * pl * 0.5f), alpha = shown)
                }
                for (pp in 0 until 6) {
                    val ang = ((pp + 0.5f) * 60f + rot * 0.5f) * (PI.toFloat() / 180f)
                    drawCircle(Color(0xFFFCE4EC), pl * 0.25f, Offset(lx + cos(ang) * pl * 0.3f, ly + sin(ang) * pl * 0.3f), alpha = shown)
                }
                drawCircle(Color(0xFFF5C044), pl * 0.18f, Offset(lx, ly), alpha = shown)
            }
        }
    }

    private companion object {
        const val PelletCount = 4
        const val RippleCount = 8
        const val FishCount = 10
        /** Without a koi count (the Settings preview): the old school of six. */
        const val LegacyKoi = 6
        const val HatchSeconds = 1.5f
        const val Pending = -2f
        const val BubbleCount = 10
        const val FishLength = 0.68f // of bar height (koi are slender)
        const val CelebrateSeconds = 1.8f
        /** v0.46.0: leaving koi at once (two schools' worth, for quick switching). */
        const val GhostCount = 20
        /** v0.46.0: per subject (enum order: Physics, Physical, Inorganic, Organic, Zoology, Botany) the leading and
         *  the second koi variety (KoiVariety order: Kohaku, Sanke, Showa, Ogon, Tancho) and the build. */
        val Species = arrayOf(intArrayOf(0, 4), intArrayOf(3, 0), intArrayOf(2, 1), intArrayOf(1, 3), intArrayOf(4, 2), intArrayOf(0, 3))
        val Girth = floatArrayOf(1f, 1.12f, 0.95f, 1.04f, 0.86f, 0.92f)

    }
}

/**
 * Caustic light for the progress-bar pond (v0.12.0), after the water shader in KoiPondEffect (MIT): two fBm fields,
 * ridge of their difference = the bright web; drifts slowly with time and the slosh. White, drawn with Plus.
 */
private const val CAUSTIC_AGSL = """
uniform float uTime;
uniform float uScale;
uniform float uOff;

float hash21(float2 p) {
    float3 p3 = fract(float3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}
float vnoise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash21(i), hash21(i + float2(1.0, 0.0)), u.x), mix(hash21(i + float2(0.0, 1.0)), hash21(i + float2(1.0, 1.0)), u.x), u.y);
}
float fbm(float2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 3; i++) {
        v += a * vnoise(p);
        p = float2(p.x * 1.6 - p.y * 1.2, p.x * 1.2 + p.y * 1.6) + float2(13.5, 7.1);
        a *= 0.5;
    }
    return v;
}
half4 main(float2 c) {
    float2 p = float2(c.x + uOff, c.y) * uScale;
    float t = uTime * 0.18;
    float n1 = fbm(p * 1.4 + float2(t, -t * 0.6));
    float n2 = fbm(p * 1.5 + float2(n1 * 0.65) - float2(t * 0.7, t * 0.3));
    float ridge = 1.0 - abs(n1 - n2) * 2.6;
    float k = smoothstep(0.7, 0.97, ridge);
    return half4(half3(k), half(k));
}
"""
