// Copyright 2026, mochi-compose contributors
// SPDX-License-Identifier: Apache-2.0
//
// The gesture, fling and settle code below is adapted for Finnish (v0.11.0) from Mochi Compose
// `picker/MochiWheelPicker.kt` (WheelColumn; feice11/mochi-compose b22d6a5, Apache License 2.0): turned horizontal,
// not cyclic, projected with an exponential decay instead of splineBasedDecay, plus a "flick moves at least one
// day" rule. The day cards, liquid, tilt and sound are Finnish's own.

package com.basharat.neet.ui.today

import android.content.Context
import android.os.PowerManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.basharat.neet.data.DayProgress
import com.basharat.neet.ui.theme.AppType
import com.basharat.neet.ui.theme.LocalAppColors
import com.basharat.neet.ui.theme.LocalSettings
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.effect.content.MochiBlurText
import ui.feice.mochi.theme.MochiTheme

/** What the wheel shows: one card per day, oldest first; the last scrollable card is today. */
@Immutable
internal data class DayWheelData(
    /** Epoch day of index 0. */
    val firstDay: Long,
    /** Index of today (the last day you can land on; a few upcoming days are drawn dimmed after it). */
    val todayIndex: Int,
    /** Past days: how much of that day's list got done, 0..1 (subtask-weighted). */
    val fractions: ImmutableList<Float>,
    /** Past days: weighted tasks finished, for the caption. */
    val counts: ImmutableList<Float>,
    val todayFraction: Float,
    val todayUnits: Float,
    val todayTotal: Int,
    /** v0.14.0: top-level tasks planned on each upcoming day, by epoch day (a dot under the date). */
    val planned: Map<Long, Int> = emptyMap(),
)

private const val Visible = 7
/** v0.14.0: upcoming days you can spin to (and open in the day sheet); was 3 dimmed, unreachable days. */
internal const val FutureDays = 30

/** Projection rate between iOS .normal (0.48) and .fast (2.39), research §3.6. */
private val DayDecay = exponentialDecay<Float>(frictionMultiplier = 0.9f)
private const val SettleStiffness = 220f
private val SettleOmega = sqrt(SettleStiffness)
private val SettleSpring = spring<Float>(dampingRatio = 1f, stiffness = SettleStiffness, visibilityThreshold = 0.5f)

private val CaptionDate = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault())
private val WeekdayShort = DateTimeFormatter.ofPattern("EEE", Locale.getDefault()) // v0.13.0: short word (Mon, Tue)
private val MonthShort = DateTimeFormatter.ofPattern("MMM", Locale.getDefault())

/** Tile proportions per shape (v0.13.0): height / width, corner / width. */
private fun tileRatio(t: com.basharat.neet.data.settings.WheelTile): Float = when (t) {
    com.basharat.neet.data.settings.WheelTile.Rounded -> 1.34f
    com.basharat.neet.data.settings.WheelTile.Pill -> 1.62f
    com.basharat.neet.data.settings.WheelTile.Circle -> 1f
}

/**
 * Per-wheel motion state. Plain fields (no Compose state) except [frame], which the frame loop bumps so the Canvas
 * redraws; nothing here ever recomposes the screen.
 */
@Stable
private class WheelMotion {
    var frame by mutableLongStateOf(0L)
    var dragging = false
    var dragSpeed = 0f
    var lastTick = Int.MIN_VALUE
    val wake = Channel<Unit>(Channel.CONFLATED)

    // Liquid: one surface slope for every card (rotation about the vertical axis does not change "down").
    var slope = 0f
    var slopeVel = 0f
    var target = 0f
    var energy = 0f
    var phase = 0f
    var speed = 0f // days per second, smoothed

    private var prevOffset = Float.NaN
    private var prevV = 0f
    private var accel = 0f

    fun poke() {
        wake.trySend(Unit)
    }

    fun reset(offset: Float) {
        prevOffset = offset
        prevV = 0f
        accel = 0f
    }

    fun step(dt: Float, offset: Float, itemPx: Float, gravity: Float) {
        if (prevOffset.isNaN()) reset(offset)
        val v = (offset - prevOffset) / dt
        prevOffset = offset
        val a = (v - prevV) / dt
        prevV = v
        accel = 0.7f * accel + 0.3f * a
        speed = 0.6f * speed + 0.4f * (abs(v) / itemPx)
        // The cards accelerate on screen opposite to the offset; the liquid lags behind (piles up at the back).
        val inertial = (-accel / (itemPx * 60f)).coerceIn(-0.45f, 0.45f)
        target = (gravity + inertial).coerceIn(-0.8f, 0.8f)
        var t = dt
        while (t > 0f) {
            val h = min(t, 1f / 120f)
            slopeVel += (30f * (target - slope) - 5.4f * slopeVel) * h
            slope = (slope + slopeVel * h).coerceIn(-0.8f, 0.8f)
            energy = ((energy + abs(slopeVel) * 0.05f * h * 60f) * exp(-h / 0.9f)).coerceAtMost(1f)
            t -= h
        }
        phase += dt * 6.9f
    }

    fun kick(amount: Float) {
        energy = (energy + amount).coerceAtMost(1f)
    }

    fun idle(offsetMoving: Boolean, levelMoving: Boolean): Boolean =
        !dragging && !offsetMoving && !levelMoving && abs(slopeVel) < 0.003f && abs(slope - target) < 0.003f &&
            energy < 0.004f && speed < 0.05f
}

/**
 * Today's alternative progress view (v0.11.0, Settings > Today > Progress view): the recent days on a horizontal
 * drum, like an iOS wheel picker turned sideways. The centre day bulges; each card is filled with liquid as far
 * as that day's list got done (subtask-weighted), and the liquid stays level when the phone tilts and lags behind
 * a fling. One lens-ring click and one haptic tick per day. Reduce motion = no sensor, flat liquid, quick settle.
 */
@Composable
internal fun DayWheel(
    data: DayWheelData,
    modifier: Modifier = Modifier,
    showCaption: Boolean = true,
    /** v0.14.0: tap the centred day (not today) = open it; gets the epoch day and the tile's window rect + corner. */
    onOpenDay: ((day: Long, rect: androidx.compose.ui.geometry.Rect, corner: Float, look: DaySourceLook?) -> Unit)? = null,
    /** v0.22.0: the day turning over (DayTurn.kt): starts on the last day you saw, seals it, turns to today. */
    turn: com.basharat.neet.ui.components.DayTurnPlan? = null,
) {
    // v0.15.0: the day sheet takes the tapped tile over (container transform): that tile is not drawn meanwhile.
    val daySheet = if (onOpenDay != null) LocalDaySheet.current else null
    // v0.19.0: the day-done moment (today's vial waits for the fish, then one bubble rises). Never in previews.
    val dayDone = if (onOpenDay != null) com.basharat.neet.ui.components.LocalDayDone.current else null
    // v0.20.0: a new task drops into its day's tile (Drop.kt). Never in previews.
    val dropM = if (onOpenDay != null) com.basharat.neet.ui.components.LocalDrop.current else null
    val turnM = if (onOpenDay != null) com.basharat.neet.ui.components.LocalDayTurn.current else null
    val speedFactor by rememberUpdatedState(LocalSettings.current.speed.factor)
    val centreTile = remember { CentreTile() }
    val density = LocalDensity.current
    val context = LocalContext.current
    val reduce = mochiReduceMotion()
    val feedback = MochiTheme.feedback
    val app = LocalAppColors.current
    val cs = MochiTheme.colorScheme
    val tile = LocalSettings.current.wheelTile
    // v0.14.0: the lens click is the wheel's sound; Mochi's wheel tick (which also plays a tick sound) only when
    // Vibration is on, so a detent never sounds twice.
    val vibrate by rememberUpdatedState(LocalSettings.current.vibration)
    val scope = rememberCoroutineScope()
    val motion = remember { WheelMotion() }
    // v0.14.0: today plus FutureDays upcoming days are reachable (the wheel still opens on today).
    val count = data.todayIndex + 1 + FutureDays
    val currentData by rememberUpdatedState(data)
    val currentOpen by rememberUpdatedState(onOpenDay)
    val canvasCoords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }

    remember(context) { LensClick.preload(context); 0 }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        run {
            val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            val geo = remember(widthPx) { DayWheelGeometry.layout(widthPx, Visible) }
            val radius = geo.first
            val itemPx = geo.second
            // v0.13.0: tile shape from Settings > Today (rounded square by default, pill, circle); 12 % gap per slot.
            val cardPx = itemPx * 0.88f
            val cardHPx = cardPx * tileRatio(tile)
            val heightPx = cardHPx * (1f + DayWheelGeometry.Bulge) + with(density) { 10.dp.toPx() }

            val offset = remember { Animatable(data.todayIndex.coerceAtLeast(0) * itemPx) }
            val lastItemPx = remember { floatArrayOf(itemPx) }
            LaunchedEffect(itemPx) {
                if (lastItemPx[0] != itemPx && lastItemPx[0] > 0f) {
                    offset.snapTo(offset.value / lastItemPx[0] * itemPx)
                    lastItemPx[0] = itemPx
                }
            }

            val todayLevel = remember { Animatable(data.todayFraction) }
            // v0.20.0: the off-screen peek (a third of a tile towards the drop's day, then back), visual only.
            val peek = remember { Animatable(0f) }
            // v0.22.0: the day turning over is a visual offset on top of the real one (which is on today all along),
            // so a finger that catches the wheel mid-turn catches it on today, with no jump. Any touch snaps it home.
            val turnShift = remember {
                val full = turn != null && !turn.calm && !turn.finished && turnM != null
                val from = if (full) (turn!!.fromDay - data.firstDay).toInt().coerceIn(0, data.todayIndex) else data.todayIndex
                Animatable((from - data.todayIndex) * itemPx)
            }
            LaunchedEffect(data.todayFraction, reduce) {
                motion.poke()
                val wait = if (data.todayFraction >= 0.999f) dayDone?.fillDelayMs() ?: 0L else 0L
                // v0.20.0: a task added to today. v0.25.0: the level no longer waits for the drop and then falls
                // (a drop landing and the liquid draining read as cause and effect, backwards: adding work lowers
                // done / total). It eases to its new level at once, calmly, like the "n of m" text, and the drop then
                // lands on a still surface: the slosh is the landing's own (contact()).
                val land = dropM?.landDelayMs(data.firstDay + data.todayIndex) ?: 0L
                if (land > 0L && !reduce && abs(todayLevel.value - data.todayFraction) > 0.0005f) {
                    motion.poke()
                    todayLevel.animateTo(data.todayFraction, spring(dampingRatio = 1f, stiffness = 140f))
                } else if (reduce) {
                    todayLevel.snapTo(data.todayFraction)
                } else if (wait > 0L && abs(todayLevel.value - data.todayFraction) > 0.0005f) {
                    // v0.19.0: the day's last tick: the vial fills to the brim as Tickfish leaves its row.
                    kotlinx.coroutines.delay(wait)
                    motion.poke()
                    motion.kick(0.5f)
                    todayLevel.animateTo(data.todayFraction, spring(dampingRatio = 0.8f, stiffness = 150f))
                } else if (abs(todayLevel.value - data.todayFraction) > 0.0005f) {
                    motion.kick(0.35f)
                    todayLevel.animateTo(data.todayFraction, spring(dampingRatio = 0.86f, stiffness = 90f))
                }
            }

            // Frame loop: only while resumed, Reduce motion off, and something moves; the tilt sensor runs with it.
            val lifecycle = LocalLifecycleOwner.current.lifecycle
            LaunchedEffect(lifecycle, reduce, itemPx) {
                if (reduce) return@LaunchedEffect
                lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    val tilt = power?.isPowerSaveMode != true // battery saver: liquid still follows flings, no sensor
                    val listener: () -> Unit = { motion.poke() }
                    if (tilt) {
                        GravitySource.listeners += listener
                        GravitySource.acquire(context)
                    }
                    try {
                        var lastNs = 0L
                        while (isActive) {
                            if (motion.idle(offset.isRunning || turnShift.isRunning, todayLevel.isRunning) && abs(GravitySource.slope().let { if (tilt) it else 0f } - motion.target) < 0.01f) {
                                lastNs = 0L
                                motion.wake.receive()
                            }
                            androidx.compose.runtime.withFrameNanos { now ->
                                val dt = if (lastNs == 0L) {
                                    motion.reset(offset.value + turnShift.value)
                                    1f / 60f
                                } else {
                                    ((now - lastNs) / 1e9f).coerceIn(0.001f, 0.05f)
                                }
                                lastNs = now
                                motion.step(dt, offset.value + turnShift.value, itemPx, if (tilt) GravitySource.slope() else 0f)
                                motion.frame++
                            }
                        }
                    } finally {
                        if (tilt) {
                            GravitySource.listeners -= listener
                            GravitySource.release()
                        }
                    }
                }
            }

            fun itemsPerSec(): Float = if (motion.dragging) motion.dragSpeed else abs(offset.velocity) / itemPx

            fun checkTick(value: Float) {
                val next = DayWheelGeometry.hapticIndex(value, itemPx, count, motion.lastTick)
                if (next != motion.lastTick) {
                    val first = motion.lastTick == Int.MIN_VALUE
                    motion.lastTick = next
                    if (!first) {
                        val w = itemsPerSec()
                        // v0.13.0: straight to the Vibrator when "Haptics: ignore phone settings" is on.
                        if (!com.basharat.neet.ui.components.AppHaptics.play(
                                com.basharat.neet.ui.components.AppHaptics.Kind.Tick,
                                (0.75f / (1f + w / 18f)).coerceAtLeast(0.3f),
                            )
                        ) {
                            if (vibrate) feedback.wheelTick(w)
                        }
                        LensClick.play(w)
                    }
                }
            }
            if (motion.lastTick == Int.MIN_VALUE) motion.lastTick = DayWheelGeometry.hapticIndex(offset.value, itemPx, count, Int.MIN_VALUE)

            suspend fun settle(velocity: Float) {
                motion.poke()
                if (count <= 0) return
                val max = DayWheelGeometry.maxOffset(count, itemPx)
                val cur = offset.value
                if (reduce) {
                    offset.animateTo(DayWheelGeometry.snap(cur, itemPx, count), tween(220, easing = FastOutSlowInEasing)) { checkTick(value) }
                    return
                }
                val proj = DayDecay.calculateTargetValue(cur, velocity)
                var target = DayWheelGeometry.snap(proj, itemPx, count)
                // A deliberate short flick always moves at least one day.
                val minFlick = with(density) { 400.dp.toPx() }
                if (abs(velocity) > minFlick && target == DayWheelGeometry.snap(cur, itemPx, count)) {
                    target = (target + sign(velocity) * itemPx).coerceIn(0f, max)
                }
                val excess = when {
                    velocity < 0f && cur > 0f && proj < -0.5f * itemPx -> -proj
                    velocity > 0f && cur < max && proj > max + 0.5f * itemPx -> proj - max
                    else -> 0f
                }
                val impact = if (excess > 0f) {
                    val omega = abs(velocity) / itemPx * sqrt((excess / abs(proj - cur).coerceAtLeast(1f)).coerceIn(0f, 1f))
                    (0.2f + omega / 30f).coerceIn(0.2f, 1f)
                } else {
                    0f
                }
                var v = velocity
                // One critically damped spring from the release velocity, whatever the distance (Mochi's model:
                // no decay-to-spring seam). A two-phase coast for very long throws can come later if it feels slow.
                val now = offset.value
                // Mochi: cap the speed into a hard end so the critically damped spring cannot overshoot into blank space.
                v = when {
                    now <= 0f && v < 0f -> 0f
                    now >= max && v > 0f -> 0f
                    target <= 0f && v < 0f -> v.coerceAtLeast(-SettleOmega * abs(target - now))
                    target >= max && v > 0f -> v.coerceAtMost(SettleOmega * abs(target - now))
                    else -> v
                }
                var bumped = impact <= 0f
                offset.animateTo(target, SettleSpring, initialVelocity = v) {
                    if (!bumped && abs(value - target) <= 0.44f * itemPx) {
                        bumped = true
                        motion.lastTick = if (target <= 0f) 0 else count - 1
                        if (!com.basharat.neet.ui.components.AppHaptics.play(com.basharat.neet.ui.components.AppHaptics.Kind.Click, 0.5f + 0.5f * impact)) {
                            feedback.boundary(impact)
                        }
                    }
                    checkTick(value)
                }
            }

            if (turnM != null) {
                LaunchedEffect(turn, itemPx) {
                    val ti = currentData.todayIndex
                    val fromI = if (turn == null || turn.calm) ti else (turn.fromDay - currentData.firstDay).toInt().coerceIn(0, ti)
                    if (turn == null || turn.calm || turn.finished || fromI == ti) {
                        if (turnShift.value != 0f) turnShift.snapTo(0f)
                        return@LaunchedEffect
                    }
                    turnShift.snapTo((fromI - ti) * itemPx)
                    motion.lastTick = DayWheelGeometry.hapticIndex(offset.value + turnShift.value, itemPx, count, Int.MIN_VALUE)
                    turnM.onSkip = {
                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            turnShift.snapTo(0f)
                            motion.lastTick = DayWheelGeometry.hapticIndex(offset.value, itemPx, count, Int.MIN_VALUE)
                            motion.poke()
                        }
                    }
                    motion.poke()
                    androidx.compose.runtime.snapshotFlow { turn.t() }.first { it >= com.basharat.neet.ui.components.DayTurnBeats.TurnStart }
                    if (turn.finished) {
                        turnShift.snapTo(0f)
                        return@LaunchedEffect
                    }
                    motion.poke()
                    var clicked = false
                    // The wheel's own settle spring from rest; ticks muted, one click as it enters today's detent.
                    turnShift.animateTo(0f, SettleSpring) {
                        val idx = DayWheelGeometry.hapticIndex(offset.value + value, itemPx, count, motion.lastTick)
                        if (idx != motion.lastTick) {
                            motion.lastTick = idx
                            if (idx == ti && !clicked) {
                                clicked = true
                                val w = abs(velocity) / itemPx
                                if (!com.basharat.neet.ui.components.AppHaptics.play(
                                        com.basharat.neet.ui.components.AppHaptics.Kind.Tick,
                                        (0.75f / (1f + w / 18f)).coerceAtLeast(0.3f),
                                    )
                                ) {
                                    if (vibrate) feedback.wheelTick(w)
                                }
                                LensClick.play(w)
                            }
                        }
                    }
                }
            }

            if (dropM != null) {
                val spotPts = remember { FloatArray(8) }
                val target = remember(itemPx, radius, cardPx, cardHPx, tile, heightPx) {
                    object : com.basharat.neet.ui.components.DropTarget {
                        override fun locate(day: Long, out: com.basharat.neet.ui.components.DropSpot): Boolean {
                            val co = canvasCoords[0] ?: return false
                            if (!co.isAttached) return false
                            val d = currentData
                            val i = (day - d.firstDay).toInt()
                            val off = offset.value + peek.value
                            val u = (i * itemPx - off) / itemPx
                            val cx = widthPx / 2f
                            val cy = heightPx / 2f
                            if (i < 0 || i > d.todayIndex + FutureDays || abs(u) > 2.5f) {
                                val side = if (u >= 0f) 1 else -1
                                val edge = if (side > 0) widthPx + cardPx * 0.4f else -cardPx * 0.4f
                                // Just above the tiles' tops, so the drop leaves over the wheel, not through it.
                                out.land = co.localToWindow(Offset(edge, cy - cardHPx * 0.62f))
                                out.rect = androidx.compose.ui.geometry.Rect(out.land, androidx.compose.ui.geometry.Size(cardPx, cardHPx))
                                out.side = side
                                out.onLiquid = false
                                out.valid = true
                                return true
                            }
                            val delta = i * itemPx - off
                            val theta = delta / radius
                            val b = DayWheelGeometry.bulge(delta, itemPx, 0f)
                            val hw = cardPx * b / 2f
                            val hh = cardHPx * b / 2f
                            val push = DayWheelGeometry.push(delta, itemPx, cardPx, 0f)
                            DayWheelGeometry.project(theta, radius, -hw, -hh, spotPts, 0)
                            DayWheelGeometry.project(theta, radius, hw, -hh, spotPts, 2)
                            DayWheelGeometry.project(theta, radius, hw, hh, spotPts, 4)
                            DayWheelGeometry.project(theta, radius, -hw, hh, spotPts, 6)
                            var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var bt = -Float.MAX_VALUE
                            for (k in 0 until 4) {
                                val x = spotPts[2 * k] + cx + push
                                val y = spotPts[2 * k + 1] + cy
                                l = min(l, x); r = max(r, x); t = min(t, y); bt = max(bt, y)
                            }
                            val tl = co.localToWindow(Offset(l, t))
                            val rect = androidx.compose.ui.geometry.Rect(tl, androidx.compose.ui.geometry.Size(r - l, bt - t))
                            val level = when {
                                i > d.todayIndex -> 0f
                                i == d.todayIndex -> todayLevel.value.coerceIn(0f, 1f)
                                else -> d.fractions.getOrElse(i) { 0f }
                            }
                            out.rect = rect
                            out.corner = if (tile == com.basharat.neet.data.settings.WheelTile.Rounded) rect.width * 0.30f else rect.width / 2f
                            // v0.25.0: decided on today's settled level, so a level easing down never moves the
                            // landing from the surface to the dot mid-flight.
                            out.onLiquid = (if (i == d.todayIndex) min(level, d.todayFraction) else level) >= 0.1f
                            val y = if (out.onLiquid) rect.top + rect.height * (1f - level) else rect.top + rect.height * (if (circle(tile)) 0.84f else 0.83f)
                            out.land = Offset(rect.center.x, y)
                            out.side = 0
                            out.valid = true
                            return true
                        }

                        override fun contact(day: Long) {
                            // v0.25.0: the drop lands in today's liquid: one slosh, from the landing.
                            if (reduce) return
                            val d = currentData
                            if (day != d.firstDay + d.todayIndex) return
                            motion.poke()
                            motion.kick(0.4f)
                        }

                        override fun peek(side: Int) {
                            if (reduce) return
                            // Mochi's Present token (response 0.42 s, damping 0.86) released with a velocity: it
                            // travels a third of a tile out by itself and comes back.
                            val zeta = 0.86f
                            val omega = 2f * Math.PI.toFloat() / 0.42f * speedFactor
                            val wd = omega * sqrt(1f - zeta * zeta)
                            val tp = kotlin.math.atan2(wd, zeta * omega) / wd
                            val reach = exp(-zeta * omega * tp) * sin(wd * tp) / wd
                            val v = side * (itemPx / 3f) / reach
                            scope.launch {
                                peek.animateTo(0f, spring(dampingRatio = zeta, stiffness = omega * omega, visibilityThreshold = 0.5f), initialVelocity = v)
                            }
                        }
                    }
                }
                androidx.compose.runtime.DisposableEffect(dropM, target) {
                    dropM.register(target)
                    onDispose { dropM.unregister(target) }
                }
            }

            val gestures = Modifier.pointerInput(count, itemPx, reduce) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val wasMoving = offset.isRunning
                    if (wasMoving) scope.launch(start = CoroutineStart.UNDISPATCHED) { offset.stop() }
                    var settled = false
                    var channel: Channel<Float>? = null
                    var job: Job? = null
                    try {
                        val tracker = VelocityTracker()
                        tracker.addPosition(down.uptimeMillis, down.position)
                        var lastMs = down.uptimeMillis
                        var raw = offset.value
                        val max = DayWheelGeometry.maxOffset(count, itemPx)
                        motion.dragSpeed = 0f
                        fun speed(dx: Float, ms: Long) {
                            val dt = ms - lastMs
                            if (dt <= 0L) return
                            lastMs = ms
                            val inst = abs(dx) * 1000f / dt / itemPx
                            motion.dragSpeed = if (motion.dragSpeed <= 0f || dt > 80L) inst else 0.45f * inst + 0.55f * motion.dragSpeed
                        }
                        fun apply(dx: Float) {
                            raw -= dx
                            val v = DayWheelGeometry.rubberBand(raw, 0f, max, size.width / 2f)
                            checkTick(v)
                            motion.poke()
                            val ch = channel ?: Channel<Float>(Channel.CONFLATED).also { c ->
                                channel = c
                                job = scope.launch(start = CoroutineStart.UNDISPATCHED) { for (next in c) offset.snapTo(next) }
                            }
                            ch.trySend(v)
                        }
                        // Claim the drag once it is clearly sideways (vertical drags scroll the page), and consume it
                        // so a swipe-back or any other horizontal gesture never starts underneath.
                        val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                            change.consume()
                            motion.dragging = true
                            speed(change.position.x - down.position.x, change.uptimeMillis)
                            apply(over)
                        }
                        if (start == null) {
                            motion.dragging = false
                            settled = true
                            channel?.close()
                            val j = job
                            val up = currentEvent.changes.firstOrNull { it.id == down.id }
                            val tapped = up != null && up.changedToUpIgnoreConsumed() && !up.isConsumed && !wasMoving
                            scope.launch {
                                j?.join()
                                if (tapped) {
                                    val d = DayWheelGeometry.tapDelta(down.position.x - size.width / 2f, offset.value, radius, itemPx, cardPx)
                                    val c = DayWheelGeometry.centerIndex(offset.value, itemPx)
                                    val t = (c + d).coerceIn(0, count - 1)
                                    if (t != c) {
                                        motion.poke()
                                        offset.animateTo(t * itemPx, if (reduce) tween(220) else SettleSpring) { checkTick(value) }
                                        return@launch
                                    }
                                    // v0.14.0: tap the centred day = open it in the day sheet (today is the page itself).
                                    val open = currentOpen
                                    val co = canvasCoords[0]
                                    if (open != null && t != currentData.todayIndex && co != null && co.isAttached) {
                                        val b = DayWheelGeometry.bulge(0f, itemPx, 0f)
                                        val w = cardPx * b
                                        val h = cardHPx * b
                                        val tl = co.localToWindow(androidx.compose.ui.geometry.Offset(size.width / 2f - w / 2f, size.height / 2f - h / 2f))
                                        val corner = when (tile) {
                                            com.basharat.neet.data.settings.WheelTile.Rounded -> w * 0.30f
                                            else -> w / 2f
                                        }
                                        settle(0f)
                                        open(currentData.firstDay + t, androidx.compose.ui.geometry.Rect(tl, androidx.compose.ui.geometry.Size(w, h)), corner, centreTile.look(b, w, h))
                                        return@launch
                                    }
                                }
                                settle(0f)
                            }
                            return@awaitEachGesture
                        }
                        horizontalDrag(start.id) { change ->
                            tracker.addPosition(change.uptimeMillis, change.position)
                            val dx = change.positionChange().x
                            speed(dx, change.uptimeMillis)
                            apply(dx)
                            change.consume()
                        }
                        motion.dragging = false
                        settled = true
                        channel?.close()
                        val j = job
                        val v = -tracker.calculateVelocity().x
                        scope.launch {
                            j?.join()
                            settle(v)
                        }
                    } finally {
                        motion.dragging = false
                        channel?.close()
                        if (!settled) {
                            val j = job
                            scope.launch {
                                j?.join()
                                settle(0f)
                            }
                        }
                    }
                }
            }

            val center by remember(itemPx) { derivedStateOf { DayWheelGeometry.centerIndex(offset.value, itemPx).coerceIn(0, (count - 1).coerceAtLeast(0)) } }
            val a11y = captionFor(data, center)
            val measurer = rememberTextMeasurer(cacheSize = 48)
            // v0.13.0: type sized from the tile (always fits, at any text or display size): weekday word, big date,
            // and a tiny month on the 1st. The centre day's date is a weight heavier.
            val circle = tile == com.basharat.neet.data.settings.WheelTile.Circle
            val weekStyle = AppType.rounded(with(density) { (cardPx * if (circle) 0.22f else 0.25f).toSp() }, FontWeight.SemiBold)
                .copy(letterSpacing = 0.01.em)
            val dateStyle = AppType.rounded(with(density) { (cardPx * if (circle) 0.40f else 0.46f).toSp() }, FontWeight.Medium)
                .copy(letterSpacing = (-0.02).em)
            val dateBold = dateStyle.copy(fontWeight = FontWeight.Bold)
            val monthStyle = AppType.rounded(with(density) { (cardPx * 0.2f).toSp() }, FontWeight.Bold)
            val layouts = remember(weekStyle, dateStyle, density, tile) { HashMap<String, TextLayoutResult>() }
            val shapes = remember { CardPaths() }
            val heightDp = with(density) { heightPx.toDp() }
            val ink = cs.onSurface
            val ink2 = cs.onSurfaceVariant
            val onLiquid = Color.White

            Column(Modifier.fillMaxWidth()) {
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(heightDp)
                    .clipToBounds()
                    .onGloballyPositioned { canvasCoords[0] = it }
                    .semantics {
                        contentDescription = "Day wheel. $a11y"
                        customActions = listOf(
                            CustomAccessibilityAction("Previous day") {
                                scope.launch { offset.animateTo(((center - 1).coerceAtLeast(0)) * itemPx, SettleSpring) }
                                true
                            },
                            CustomAccessibilityAction("Next day") {
                                scope.launch { offset.animateTo(((center + 1).coerceAtMost(count - 1)) * itemPx, SettleSpring) }
                                true
                            },
                            CustomAccessibilityAction("Open this day") {
                                val co = canvasCoords[0]
                                if (onOpenDay != null && center != data.todayIndex && co != null && co.isAttached) {
                                    val r = co.boundsInWindow()
                                    onOpenDay(data.firstDay + center, androidx.compose.ui.geometry.Rect(r.center, androidx.compose.ui.geometry.Size(1f, 1f)), 0f, null)
                                }
                                true
                            },
                        )
                    }
                    .then(gestures),
            ) {
                @Suppress("UNUSED_VARIABLE")
                val frame = motion.frame // redraw on every frame of the loop
                val off = offset.value + peek.value + turnShift.value
                val d = currentData
                // v0.22.0: the day turning over (tt = base ms into it, -1 = not playing).
                val tt = if (turn != null && !turn.calm && turnM != null) turn.t() else -1f
                val sealI = if (tt >= 0f && turn!!.sealed && tt < turn.end) (turn.fromDay - d.firstDay).toInt() else Int.MIN_VALUE
                val relax = if (reduce) 0f else smooth((motion.speed - 2f) / 10f)
                val slope = if (reduce) 0f else motion.slope
                val waveAmp = if (reduce) 0f else motion.energy * 6.dp.toPx()
                val c = DayWheelGeometry.centerIndex(off, itemPx)
                val order = IntArray(13)
                var n = 0
                for (i in c - 6..c + 6) {
                    if (i < 0 || i > d.todayIndex + FutureDays) continue
                    val theta = (i * itemPx - off) / radius
                    if (abs(theta) > DayWheelGeometry.ThetaMax + 0.25f || cos(theta) < 0.08f) continue
                    order[n++] = i
                }
                // Far cards first, so the bulged centre card draws on top.
                val sorted = order.copyOf(n).sortedByDescending { abs(it * itemPx - off) }
                val pts = FloatArray(8)
                val src = floatArrayOf(0f, 0f, cardPx, 0f, cardPx, cardHPx, 0f, cardHPx)
                val matrix = android.graphics.Matrix()
                val cx = size.width / 2f
                val cy = size.height / 2f
                // v0.13.0: the tile shape (continuous corners, like iOS); the grid's corner setting is the grid's own.
                shapes.ensure(cardPx, cardHPx, tile, this)
                val hidden = daySheet?.hiddenDay
                for (i in sorted) {
                    if (hidden != null && hidden == d.firstDay + i) continue
                    val delta = i * itemPx - off
                    val theta = delta / radius
                    // v0.20.0: the tile presses in a touch as a drop lands in it (and springs back).
                    var b = DayWheelGeometry.bulge(delta, itemPx, relax) * (dropM?.press(d.firstDay + i) ?: 1f)
                    // Sealing the last day: its surface goes flat and a cap draws across it; a full day bobs once.
                    var flat = 0f
                    var cap = -1f
                    var capAlpha = 0f
                    if (i == sealI) {
                        val lv = d.fractions.getOrElse(i) { if (i == d.todayIndex) 0f else 0f }
                        capAlpha = 1f - com.basharat.neet.ui.components.DayTurnBeats.smooth(
                            (tt - com.basharat.neet.ui.components.DayTurnBeats.CapFadeFrom) /
                                (com.basharat.neet.ui.components.DayTurnBeats.CapFadeTo - com.basharat.neet.ui.components.DayTurnBeats.CapFadeFrom),
                        )
                        flat = com.basharat.neet.ui.components.DayTurnBeats.smooth(tt / com.basharat.neet.ui.components.DayTurnBeats.SealEnd) * capAlpha
                        if (lv > 0.04f) cap = com.basharat.neet.ui.components.DayTurnBeats.ease((tt - 40f) / 260f)
                        if (lv >= 0.998f && tt in 140f..460f) b *= 1f + 0.045f * sin(Math.PI.toFloat() * (tt - 140f) / 320f)
                    }
                    val dotScale = if (tt >= 0f && i == d.todayIndex) dotPop((tt - com.basharat.neet.ui.components.DayTurnBeats.DotFrom) / 380f) else 1f
                    val hw = cardPx * b / 2f
                    val hh = cardHPx * b / 2f
                    val push = DayWheelGeometry.push(delta, itemPx, cardPx, relax)
                    DayWheelGeometry.project(theta, radius, -hw, -hh, pts, 0)
                    DayWheelGeometry.project(theta, radius, hw, -hh, pts, 2)
                    DayWheelGeometry.project(theta, radius, hw, hh, pts, 4)
                    DayWheelGeometry.project(theta, radius, -hw, hh, pts, 6)
                    for (k in 0 until 4) {
                        pts[2 * k] += cx + push
                        pts[2 * k + 1] += cy
                    }
                    if (!matrix.setPolyToPoly(src, 0, pts, 0, 4)) continue
                    val cosT = cos(theta)
                    val future = i > d.todayIndex
                    val alpha = ((0.25f + 0.75f * cosT * cosT) * (if (future) 0.72f else 1f)).coerceIn(0f, 1f)
                    val level = when {
                        future -> 0f
                        i == d.todayIndex -> todayLevel.value.coerceIn(0f, 1f)
                        else -> d.fractions.getOrElse(i) { 0f }
                    }
                    val day = LocalDate.ofEpochDay(d.firstDay + i)
                    // How centred this tile is (1 = in the middle): drives the emphasis.
                    val u = delta / itemPx
                    val focus = exp(-u * u * 2.2f)
                    val centre = abs(u) < 0.5f
                    val week = layouts.getOrPut("w" + day.dayOfWeek.value) { measurer.measure(day.format(WeekdayShort), weekStyle) }
                    val date = layouts.getOrPut((if (centre) "D" else "d") + day.dayOfMonth) {
                        measurer.measure(day.dayOfMonth.toString(), if (centre) dateBold else dateStyle)
                    }
                    val month = if (day.dayOfMonth == 1 && !circle) {
                        layouts.getOrPut("m" + day.monthValue) { measurer.measure(day.format(MonthShort).uppercase(), monthStyle) }
                    } else {
                        null
                    }
                    if (centre && onOpenDay != null) {
                        // Remember how the centre tile looks, for the day sheet's container transform (plain holder).
                        val onFill = level >= 0.5f
                        centreTile.set(
                            shapes = shapes, cardW = cardPx, cardH = cardHPx, level = level,
                            base = ink.copy(alpha = (if (cs.isDark) 0.08f else 0.045f) + focus * (if (cs.isDark) 0.05f else 0.03f)),
                            liquid = app.accent, week = week, date = date, month = month,
                            weekColor = if (onFill) onLiquid.copy(alpha = 0.82f) else androidx.compose.ui.graphics.lerp(ink2, ink, focus * 0.35f).copy(alpha = 0.75f + 0.25f * focus),
                            dateColor = if (onFill) onLiquid else ink,
                            accent = if (onFill) onLiquid else app.accent, circle = circle,
                            planned = future && (d.planned[d.firstDay + i] ?: 0) > 0, plannedColor = ink2,
                            rim = ink.copy(alpha = (if (cs.isDark) 0.12f else 0.07f) + focus * (if (cs.isDark) 0.10f else 0.07f)),
                            alpha = alpha,
                        )
                    }
                    val canvas = drawContext.canvas.nativeCanvas
                    canvas.save()
                    canvas.concat(matrix)
                    drawCard(
                        shapes = shapes,
                        w = cardPx,
                        h = cardHPx,
                        level = level,
                        slope = slope * (1f - flat),
                        amp = waveAmp * (1f - flat),
                        phase = motion.phase + i * 1.7f,
                        alpha = alpha,
                        base = ink.copy(alpha = (if (cs.isDark) 0.08f else 0.045f) + focus * (if (cs.isDark) 0.05f else 0.03f)),
                        rim = ink.copy(alpha = (if (cs.isDark) 0.12f else 0.07f) + focus * (if (cs.isDark) 0.10f else 0.07f)),
                        liquid = app.accent,
                        week = week,
                        date = date,
                        month = month,
                        weekColor = androidx.compose.ui.graphics.lerp(ink2, ink, focus * 0.35f).copy(alpha = 0.75f + 0.25f * focus),
                        dateColor = ink,
                        accent = app.accent,
                        onLiquid = onLiquid,
                        today = i == d.todayIndex,
                        circle = circle,
                        bubble = if (i == d.todayIndex) dayDone?.bubble() ?: -1f else -1f,
                        // v0.20.0: the planned dot waits for its drop.
                        planned = future && (d.planned[d.firstDay + i] ?: 0) - (dropM?.pending(d.firstDay + i) ?: 0) > 0,
                        plannedColor = ink2,
                        cap = cap,
                        capAlpha = capAlpha,
                        dotScale = dotScale,
                    )
                    canvas.restore()
                }
            }
            if (showCaption) {
                Spacer(Modifier.height(6.dp))
                MochiBlurText(
                    text = a11y,
                    style = MochiTheme.textStyles.footnote,
                    color = MochiTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
            }
        }
    }
}

internal fun captionFor(data: DayWheelData, index: Int): String {
    val day = LocalDate.ofEpochDay(data.firstDay + index)
    return when {
        index == data.todayIndex -> if (data.todayTotal == 0) "Today · nothing planned" else "Today · ${DayProgress.format(data.todayUnits)} of ${data.todayTotal} done"
        index > data.todayIndex -> (data.planned[day.toEpochDay()] ?: 0).let { n -> "${day.format(CaptionDate)} · " + if (n == 0) "nothing planned" else if (n == 1) "1 task planned" else "$n tasks planned" }
        else -> "${day.format(CaptionDate)} · ${DayProgress.doneLabel(data.counts.getOrElse(index) { 0f })}"
    }
}

private fun circle(t: com.basharat.neet.data.settings.WheelTile) = t == com.basharat.neet.data.settings.WheelTile.Circle

/** v0.22.0: today's dot pops in (0 -> a touch over 1 -> 1); [k] 0..1 over ~380 ms. */
private fun dotPop(k: Float): Float {
    if (k <= 0f) return 0f
    if (k >= 1f) return 1f
    return (1f - exp(-5f * k) * cos(8f * k)).coerceAtLeast(0f)
}

private fun smooth(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * v0.15.0: the centred tile's look as last drawn (plain holder, written in the draw phase), turned into the day
 * sheet's starting look when it is tapped.
 */
private class CentreTile {
    private var shapes: CardPaths? = null
    private var cardW = 0f
    private var cardH = 0f
    private var level = 0f
    private var base = Color.Transparent
    private var liquid = Color.Transparent
    private var week: TextLayoutResult? = null
    private var date: TextLayoutResult? = null
    private var month: TextLayoutResult? = null
    private var weekColor = Color.Transparent
    private var dateColor = Color.Transparent
    private var accent = Color.Transparent
    private var circle = false
    private var planned = false
    private var plannedColor = Color.Transparent
    private var rim = Color.Transparent
    private var alpha = 1f

    fun set(
        shapes: CardPaths, cardW: Float, cardH: Float, level: Float, base: Color, liquid: Color,
        week: TextLayoutResult, date: TextLayoutResult, month: TextLayoutResult?, weekColor: Color, dateColor: Color,
        accent: Color, circle: Boolean, planned: Boolean, plannedColor: Color, rim: Color, alpha: Float,
    ) {
        this.rim = rim
        this.alpha = alpha
        this.shapes = shapes; this.cardW = cardW; this.cardH = cardH; this.level = level; this.base = base
        this.liquid = liquid; this.week = week; this.date = date; this.month = month; this.weekColor = weekColor
        this.dateColor = dateColor; this.accent = accent; this.circle = circle; this.planned = planned
        this.plannedColor = plannedColor
    }

    /** The look at bulge [b] (the tile's on-screen size is [w] x [h]). */
    fun look(b: Float, w: Float, h: Float): DaySourceLook? {
        val sh = shapes ?: return null
        val wk = week ?: return null
        val dt = date ?: return null
        val mo = month
        val lv = level
        val cw = cardW
        val ch = cardH
        val wc = weekColor
        val dc = dateColor
        val ac = accent
        val ci = circle
        val pl = planned
        val pc = plannedColor
        val a = alpha
        return DaySourceLook(
            base = base.copy(alpha = base.alpha * a),
            rim = rim.copy(alpha = rim.alpha * a),
            fill = liquid.copy(alpha = liquid.alpha * a),
            level = lv,
            markSize = androidx.compose.ui.geometry.Size(w, h),
            marks = {
                scale(b, b, Offset.Zero) {
                    // The tile's weekday, date and marker only (body and liquid are the morph's own container).
                    drawCard(
                        shapes = sh, w = cw, h = ch, level = 0f, slope = 0f, amp = 0f, phase = 0f, alpha = a,
                        base = Color.Transparent, rim = Color.Transparent, liquid = Color.Transparent,
                        week = wk, date = dt, month = mo, weekColor = wc, dateColor = dc, accent = ac,
                        onLiquid = Color.White, today = false, circle = ci, planned = pl, plannedColor = pc,
                    )
                }
            },
        )
    }
}

/** Reused paths for the card shape and its liquid (no allocation per frame). */
private class CardPaths {
    val card = Path()
    val liquid = Path()
    private var kw = -1f
    private var kh = -1f
    private var kt: com.basharat.neet.data.settings.WheelTile? = null

    fun ensure(w: Float, h: Float, tile: com.basharat.neet.data.settings.WheelTile, density: androidx.compose.ui.unit.Density) {
        if (w == kw && h == kh && tile == kt) return
        kw = w
        kh = h
        kt = tile
        card.reset()
        when (tile) {
            com.basharat.neet.data.settings.WheelTile.Rounded -> {
                // iOS continuous corners (Mochi's squircle shape), like an app icon or a Calendar day tile.
                val r = with(density) { (w * 0.30f).toDp() }
                card.addOutline(ui.feice.mochi.shape.MochiRoundedRectangle(r).createOutline(androidx.compose.ui.geometry.Size(w, h), androidx.compose.ui.unit.LayoutDirection.Ltr, density))
            }
            com.basharat.neet.data.settings.WheelTile.Pill -> card.addRoundRect(RoundRect(0f, 0f, w, h, CornerRadius(w / 2f)))
            com.basharat.neet.data.settings.WheelTile.Circle -> card.addOval(androidx.compose.ui.geometry.Rect(0f, 0f, w, h))
        }
    }
}

/** One day card in its own (untransformed) coordinates: the perspective matrix is already on the canvas. */
private fun DrawScope.drawCard(
    shapes: CardPaths,
    w: Float,
    h: Float,
    level: Float,
    slope: Float,
    amp: Float,
    phase: Float,
    alpha: Float,
    base: Color,
    rim: Color,
    liquid: Color,
    week: TextLayoutResult,
    date: TextLayoutResult,
    month: TextLayoutResult?,
    weekColor: Color,
    dateColor: Color,
    accent: Color,
    onLiquid: Color,
    today: Boolean,
    circle: Boolean,
    planned: Boolean = false,
    plannedColor: Color = Color.Gray,
    /** v0.19.0: 0..1 while one bubble rises through a full vial; -1 = none. */
    bubble: Float = -1f,
    /** v0.22.0: the seal's cap line, drawn 0..1 from the left across the surface; -1 = none. */
    cap: Float = -1f,
    capAlpha: Float = 1f,
    /** v0.22.0: today's dot pops in as the wheel lands. */
    dotScale: Float = 1f,
) {
    // v0.13.0: a flat tile (faint body + hairline), weekday word on top, the date big in the middle, and one quiet
    // marker underneath: a dot for today, the month on the 1st. Liquid = how much of that day got done.
    drawPath(shapes.card, base, alpha = alpha)
    drawPath(shapes.card, rim, alpha = alpha, style = Stroke(0.75.dp.toPx()))
    val weekY = if (circle) 0.31f else 0.24f
    val dateY = if (circle) 0.62f else 0.55f
    val markY = 0.83f
    val weekAt = Offset((w - week.size.width) / 2f, h * weekY - week.size.height / 2f)
    val dateAt = Offset((w - date.size.width) / 2f, h * dateY - date.size.height / 2f)
    val monthAt = month?.let { Offset((w - it.size.width) / 2f, h * markY - it.size.height / 2f) }
    val dotR = 2.2.dp.toPx()
    val dotC = if (circle) Offset(w / 2f, h + 0f) else Offset(w / 2f, h * markY)
    fun marks(onFill: Boolean) {
        drawText(week, color = if (onFill) onLiquid.copy(alpha = 0.82f) else weekColor, topLeft = weekAt, alpha = alpha)
        drawText(date, color = if (onFill) onLiquid else dateColor, topLeft = dateAt, alpha = alpha)
        if (month != null && monthAt != null) {
            drawText(month, color = if (onFill) onLiquid.copy(alpha = 0.9f) else accent, topLeft = monthAt, alpha = alpha)
        } else if (today && !circle) {
            if (dotScale > 0.01f) drawCircle(if (onFill) onLiquid else accent, dotR * dotScale, dotC, alpha = alpha)
        } else if (planned) {
            // v0.14.0: a quiet grey dot = tasks planned on this upcoming day.
            drawCircle(plannedColor, dotR, if (circle) Offset(w / 2f, h * 0.84f) else dotC, alpha = alpha * 0.9f)
        }
    }
    marks(false)
    if (level > 0.002f) {
        val p = shapes.liquid
        p.reset()
        if (level >= 0.998f) {
            p.addRect(androidx.compose.ui.geometry.Rect(0f, 0f, w, h))
        } else {
            val baseY = h * (1f - level)
            // Waves only while there is energy, and never on an empty or full card.
            val a = amp * (min(level, 1f - level) * 4f).coerceAtMost(1f)
            val k = (2f * Math.PI.toFloat()) / (w * 0.9f)
            val steps = 24
            p.moveTo(0f, h)
            for (s in 0..steps) {
                val x = w * s / steps
                val y = baseY + slope * (x - w / 2f) + a * sin(k * x + phase) + 0.4f * a * sin(1.9f * k * x - 1.4f * phase)
                p.lineTo(x, y)
            }
            p.lineTo(w, h)
            p.close()
        }
        clipPath(shapes.card) {
            drawPath(p, liquid, alpha = alpha)
            if (level < 0.998f) {
                // Light meniscus along the surface (flat, no glow).
                drawPath(p, androidx.compose.ui.graphics.lerp(liquid, Color.White, 0.35f), alpha = alpha * 0.9f, style = Stroke(1.2.dp.toPx()))
            }
            clipPath(p) { marks(true) }
            if (bubble in 0f..1f && level > 0.3f) {
                // One bubble, once: rises from the bottom with a soft wobble, grows a touch, fades at the surface.
                val e = 1f - (1f - bubble) * (1f - bubble)
                val r = 2.3.dp.toPx() * (1f + 0.35f * bubble)
                val bx = w / 2f + sin(bubble * 11f) * w * 0.07f
                val by = h * (0.93f - 0.86f * e)
                val a = alpha * sin(Math.PI.toFloat() * bubble).coerceIn(0f, 1f).let { kotlin.math.sqrt(it) }
                drawCircle(onLiquid, r, Offset(bx, by), alpha = 0.22f * a)
                drawCircle(onLiquid, r, Offset(bx, by), alpha = 0.8f * a, style = Stroke(1.dp.toPx()))
            }
        }
    }
    if (cap > 0f && capAlpha > 0.003f && level > 0.04f) {
        // v0.22.0: the day is sealed: a cap line across the (now flat) surface; on a full vial, a white line near the top.
        val full = level >= 0.998f
        val y = if (full) h * 0.11f else h * (1f - level)
        val col = if (full) onLiquid else androidx.compose.ui.graphics.lerp(liquid, Color.White, 0.9f)
        clipPath(shapes.card) {
            drawLine(
                col, Offset(0f, y), Offset(w * cap.coerceIn(0f, 1f), y),
                strokeWidth = 2.4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, alpha = alpha * capAlpha * (if (full) 0.9f else 1f),
            )
        }
    }
    // Circle tiles: today is a hairline accent ring just outside the tile (no room for a dot inside).
    if (today && circle && dotScale > 0.01f) {
        val gap = 2.5.dp.toPx()
        drawCircle(accent, w / 2f + gap, Offset(w / 2f, h / 2f), alpha = alpha * 0.9f * dotScale.coerceIn(0f, 1f), style = Stroke(1.2.dp.toPx()))
    }
}

/** Settings > Today preview: the real wheel with two weeks of sample days (nothing is read or written). */
@Composable
internal fun DayWheelPreview(modifier: Modifier = Modifier) {
    val data = remember {
        val today = LocalDate.now().toEpochDay()
        val sample = listOf(0.3f, 1f, 0.6f, 0f, 1f, 0.85f, 0.4f, 1f, 0.7f, 0.2f, 1f, 0.5f, 0.9f, 0.6f)
        DayWheelData(
            firstDay = today - sample.size,
            todayIndex = sample.size,
            fractions = kotlinx.collections.immutable.persistentListOf(*sample.toTypedArray()),
            counts = kotlinx.collections.immutable.persistentListOf(*sample.map { it * 4f }.toTypedArray()),
            todayFraction = 0.5f,
            todayUnits = 1.5f,
            todayTotal = 3,
        )
    }
    DayWheel(data, modifier, showCaption = false)
}
