package com.basharat.neet.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.basharat.neet.ui.fish.KoiFish
import com.basharat.neet.ui.guide.TickfishHeading
import com.basharat.neet.ui.guide.TickfishRenderer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import ui.feice.mochi.effect.content.MochiBlurRevealText
import ui.feice.mochi.effect.content.MochiBlurRevealUnit
import ui.feice.mochi.sound.MochiSoundCue
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.emphasized

/*
 * v0.19.0 creative moment #2, "The tick swims free" (research/creative-moments.md section 2).
 *
 * The tick that finishes the day plays the badge award (no shine), then its white tick lifts off the badge, morphs
 * into Tickfish's checkmark silhouette (pixel-exact at both ends: it starts as the badge's own stroke and ends as the
 * koi's own body outline), cross-fades into the real koi, unbends into a swimming fish while it turns the accent
 * colour (a ring ripples on the badge it left), swims up in one smooth curve, hovers in one small loop, and bends
 * back into the tick above "All done for today", which blurs in word by word with a soft settle sound. Then it is
 * a still mark (AllDoneMark). Today's vial on the date wheel fills to the brim with one bubble as the fish leaves.
 *
 * One clock: [DayDoneMoment.time] (base ms at Motion speed Normal) drives the bound badge (RoundCheck handoffId),
 * the overlay, the mark, the words and the wheel's bubble. A frame loop bumps one Long state; everything reads it in
 * the draw phase only (no recomposition per frame). A tap anywhere jumps the clock to the end; Undo sends the fish
 * back (~400 ms) to lie down on the badge as its tick, which then unticks. Effects > Badge animation off, or Reduce
 * motion = the calm version (the mark and words fade in; the tap keeps its Strong success burst).
 */

val LocalDayDone = staticCompositionLocalOf<DayDoneMoment?> { null }

enum class DayDoneStage { Idle, Waiting, Running, Return, Cancel }

/** Beats in base milliseconds (Motion speed Normal). */
internal object DayDoneBeats {
    const val Lift = 760f // the award has settled: the tick lifts off
    const val Free = 950f // the tick is the fish's silhouette: cross-fade to the koi, ripple on the badge
    const val Fade = 60f // tick -> koi cross-fade
    const val Leave = 1250f // swimming away: today's vial fills, one bubble
    const val Arrive = 2250f
    const val LoopEnd = 2620f
    const val BendStart = 2600f
    const val End = 2900f // the fish is the mark
    const val Settle = 2700f // settle sound
    const val TitleFrom = 2300f
    const val TitleTo = 2950f
    const val SubFrom = 2430f
    const val SubTo = 3060f
    const val Finish = 3080f // everything still; the source badge has its tick back
    const val TickBack = 160f // the source badge redraws its tick after End
    const val WaitMs = 260L // no bound badge started by then: the overlay draws the badge itself
    const val Land = 400f // Undo: the fish lies down on the badge
    const val LandSwim = 300f
    const val LandMorph = 60f
    /** How long the finishing row stays in place before moving to Done (real ms at speed 1). */
    const val LingerMs = 1450L
}

@Stable
class DayDoneMoment {
    // Settings (NeetApp keeps them current).
    var full = true
    var speed = 1f
    var hapticsOn = false

    var stage by mutableStateOf(DayDoneStage.Idle)
        private set
    var sourceId by mutableLongStateOf(-1L)
        private set
    /** The overlay draws the badge itself (no bound badge started in time: swipe with Done hidden, off screen). */
    var ownBadge by mutableStateOf(false)
        private set
    /** Bumped every frame while the moment runs; read it (through [time]) in the draw phase only. */
    var frame by mutableLongStateOf(0L)
        private set
    internal var generation by mutableIntStateOf(0)
        private set
    /** The calm version is waiting for its empty state to fade in. */
    var calmPending = false
    /** Phase of the still mark's fins (the fish ends exactly in this pose). */
    var markPhase = 0f
        private set

    private var t0 = -1L
    private var startNanos = -1L
    private var lastFinishedId = -1L

    // Live geometry (root px).
    private val badges = HashMap<Long, LayoutCoordinates>()
    private val marks = HashMap<String, Pair<Int, LayoutCoordinates>>()
    internal var home = Offset.Unspecified
    internal var srcCenter = Offset.Unspecified
    internal var srcW = 0f
    internal var origin = Offset.Zero
    internal var screen = IntSize.Zero
    internal var density = 1f

    // Fish (overlay) state, stepped in [onFrame], read in draw.
    internal val sim = SwimSim()
    internal var returnStart = 0f
    internal var cancelStart = 0f
    internal val cancelFrom = Pose()
    private var settlePlayed = false
    internal var onSettle: (() -> Unit)? = null

    /** Base ms since the award started (reads [frame]: draw phase only). */
    fun time(): Float {
        val f = frame
        if (t0 < 0L || f == 0L) return 0f
        return (f - t0) / 1e6f * speed
    }

    // ---- triggers ----------------------------------------------------------------------------------------------

    /** The tick that finishes today starts the moment from badge [id] (task or subtask), tapped at [at] (root px). */
    fun start(id: Long, at: Offset) {
        sourceId = id
        home = at
        srcCenter = at
        srcW = 22f * density
        ownBadge = false
        t0 = -1L
        startNanos = -1L
        settlePlayed = false
        sim.reset()
        stage = DayDoneStage.Waiting
        generation++
    }

    /** The calm version: no fish; the empty state fades in. */
    fun startCalm() {
        calmPending = true
        if (stage != DayDoneStage.Idle) finish()
    }

    /** A badge bound to [id] shows ticked: the award (and the clock) starts now. */
    fun badgeStarted(id: Long) {
        if (id != sourceId || stage != DayDoneStage.Waiting) return
        t0 = -2L // set on the next frame, so the badge's first frame is t = 0
    }

    /** Tap anywhere: jump to the end (everything still). */
    fun skip() {
        if (stage != DayDoneStage.Running) return
        val t = timeNow()
        if (t >= DayDoneBeats.End) return
        t0 = frame - (DayDoneBeats.End / speed * 1e6f).toLong()
        sim.jumpToEnd(this)
    }

    /** Undo of the last tick: the fish swims back to the badge and lies down as its tick (~400 ms), then unticks. */
    fun undo() {
        val t = timeNow()
        when {
            stage == DayDoneStage.Waiting -> finish()
            stage == DayDoneStage.Running && t < DayDoneBeats.Free -> {
                // Still on the badge: a calm reverse from the pose on screen.
                badgePose(cancelFrom, sourceId, true)
                if (t >= DayDoneBeats.Lift) cancelFrom.tick = 1f
                cancelStart = t
                stage = DayDoneStage.Cancel
            }
            stage == DayDoneStage.Running -> {
                if (t >= DayDoneBeats.End) sim.captureFromMark(this) else sim.captureCurrent()
                returnStart = t
                stage = DayDoneStage.Return
            }
            stage == DayDoneStage.Idle && lastFinishedId == sourceId && markRect() != null -> {
                // Already still: start from the mark, on a fresh clock.
                t0 = frame
                sim.captureFromMark(this)
                returnStart = 0f
                stage = DayDoneStage.Return
                generation++
            }
        }
    }

    private fun timeNow(): Float = if (t0 < 0L || frame == 0L) 0f else (frame - t0) / 1e6f * speed

    private fun finish() {
        if (stage == DayDoneStage.Running) lastFinishedId = sourceId
        stage = DayDoneStage.Idle
        ownBadge = false
    }

    // ---- binding (RoundCheck) ----------------------------------------------------------------------------------

    /** Does the badge for [id] take its pose from this moment? */
    fun binds(id: Long, checked: Boolean): Boolean {
        if (id != sourceId) return false
        return when (stage) {
            DayDoneStage.Waiting, DayDoneStage.Running -> checked
            DayDoneStage.Return, DayDoneStage.Cancel -> true
            DayDoneStage.Idle -> false
        }
    }

    internal fun placeBadge(id: Long, c: LayoutCoordinates) {
        badges[id] = c
    }

    internal fun badgePose(p: Pose, id: Long, checked: Boolean) {
        val t = time()
        when (stage) {
            DayDoneStage.Waiting -> p.rest(false)
            DayDoneStage.Running -> when {
                !ownBadge && t < DayDoneBeats.Lift -> badgeAward(p, t, EmptyPose, shine = false)
                t < DayDoneBeats.End -> { p.rest(true); p.tick = 0f }
                else -> { p.rest(true); p.tick = inOutSine(c01((t - DayDoneBeats.End) / DayDoneBeats.TickBack)) }
            }
            DayDoneStage.Return -> {
                val r = t - returnStart
                if (r < DayDoneBeats.Land) { p.rest(true); p.tick = 0f } else badgeReverse(p, r - DayDoneBeats.Land, FullPose)
            }
            DayDoneStage.Cancel -> badgeReverse(p, t - cancelStart, cancelFrom)
            DayDoneStage.Idle -> p.rest(checked)
        }
    }

    /** The live badge for the source, in root px (centre, width), or null. */
    internal fun sourceBadge(): Pair<Offset, Float>? {
        val c = badges[sourceId]?.takeIf { it.isAttached } ?: return null
        val w = c.size.width.toFloat()
        return c.localToRoot(Offset(w / 2f, c.size.height / 2f)) to w
    }

    // ---- the mark (target) -------------------------------------------------------------------------------------

    internal fun placeMark(key: String, priority: Int, c: LayoutCoordinates) {
        marks[key] = priority to c
    }

    internal fun dropMark(key: String, c: LayoutCoordinates?) {
        if (c == null || marks[key]?.second === c) marks.remove(key)
    }

    /** The highest-priority attached mark: its root rect. */
    internal fun markRect(): Rect? {
        var best: Pair<Int, LayoutCoordinates>? = null
        for (m in marks.values) if (m.second.isAttached && (best == null || m.first > best.first)) best = m
        val c = best?.second ?: return null
        val tl = c.localToRoot(Offset.Zero)
        return Rect(tl, androidx.compose.ui.geometry.Size(c.size.width.toFloat(), c.size.height.toFloat()))
    }

    /** Mark visibility: hidden while the fish is out (it becomes the mark at End). */
    fun markAlpha(): Float {
        val t = time()
        return when (stage) {
            DayDoneStage.Waiting -> 0f
            DayDoneStage.Running -> if (t >= DayDoneBeats.End) 1f else 0f
            DayDoneStage.Return -> 0f
            else -> 1f
        }
    }

    /** Word-by-word reveal progress of the title (1 = shown). */
    fun titleReveal(): Float = reveal(DayDoneBeats.TitleFrom, DayDoneBeats.TitleTo)

    fun subtitleReveal(): Float = reveal(DayDoneBeats.SubFrom, DayDoneBeats.SubTo)

    private fun reveal(a: Float, b: Float): Float = when (stage) {
        DayDoneStage.Waiting -> 0f
        DayDoneStage.Running -> c01((time() - a) / (b - a))
        else -> 1f
    }

    // ---- the date wheel ----------------------------------------------------------------------------------------

    /** Real ms the wheel waits before filling today's vial (so it fills as the fish leaves). */
    fun fillDelayMs(): Long {
        if (stage == DayDoneStage.Waiting) return (DayDoneBeats.Leave / speed).toLong()
        if (stage != DayDoneStage.Running) return 0L
        return max(0f, (DayDoneBeats.Leave - timeNow()) / speed).toLong()
    }

    /** 0..1 while today's single bubble rises (draw phase), else -1. */
    fun bubble(): Float {
        if (stage != DayDoneStage.Running) return -1f
        val u = (time() - DayDoneBeats.Leave) / 1150f
        return if (u in 0f..1f) u else -1f
    }

    // ---- frame -------------------------------------------------------------------------------------------------

    internal fun onFrame(now: Long) {
        if (startNanos < 0L) startNanos = now
        if (stage == DayDoneStage.Waiting) {
            if (t0 == -2L) {
                t0 = now
                stage = DayDoneStage.Running
            } else if ((now - startNanos) / 1_000_000L > DayDoneBeats.WaitMs) {
                // No badge showed ticked in time: the overlay plays the badge where the tap was.
                ownBadge = true
                t0 = now
                stage = DayDoneStage.Running
            }
        }
        frame = now
        val t = timeNow()
        when (stage) {
            DayDoneStage.Running -> {
                if (t < DayDoneBeats.Free) {
                    // Follow the badge while the tick is on it (a scroll moves both).
                    sourceBadge()?.let { (c, w) -> srcCenter = c; srcW = w }
                    if (srcCenter == Offset.Unspecified || ownBadge) {
                        srcCenter = clampHome(home)
                    }
                }
                if (t >= DayDoneBeats.Free) sim.step(this, t)
                if (!settlePlayed && t >= DayDoneBeats.Settle) {
                    settlePlayed = true
                    onSettle?.invoke()
                }
                if (t >= DayDoneBeats.End && sim.active) markPhase = sim.phase
                if (t >= DayDoneBeats.Finish) finish()
            }
            DayDoneStage.Return -> {
                sim.stepReturn(this, t - returnStart)
                if (t - returnStart >= DayDoneBeats.Land + ReverseTotal) { stage = DayDoneStage.Idle; ownBadge = false }
            }
            DayDoneStage.Cancel -> if (t - cancelStart >= ReverseTotal) { stage = DayDoneStage.Idle; ownBadge = false }
            else -> Unit
        }
    }

    private fun clampHome(p: Offset): Offset {
        if (p == Offset.Unspecified) return Offset(screen.width / 2f, screen.height * 0.45f)
        val m = 28f * density
        return Offset(p.x.coerceIn(m, max(m, screen.width - m)), p.y.coerceIn(m, max(m, screen.height - m)))
    }

    internal val running: Boolean get() = stage != DayDoneStage.Idle
}

private val EmptyPose = Pose()
private val FullPose = Pose().apply { rest(true) }

// ---- the tick -> fish fit (Procrustes, once) -----------------------------------------------------------------------

/**
 * Where Tickfish's checkmark pose must sit so its spine lies on the badge's tick (badge width = 1): the similarity
 * (scale [k] box units -> badge widths, rotation [theta] rad, offset) with least squared distance between the
 * spine's slices and the tick polyline sampled at the same arc-length fractions (head = the long stroke's end).
 */
internal class TickFit(renderer: TickfishRenderer) {
    val n = KoiFish.SPINE_POINTS
    val spine = FloatArray(n * 3)
    /** The badge tick at each slice's fraction (badge widths). */
    val bx = FloatArray(n)
    val by = FloatArray(n)
    /** The fitted fish spine (badge widths) and its half-widths. */
    val fx = FloatArray(n)
    val fy = FloatArray(n)
    val fr = FloatArray(n)
    val k: Float
    val theta: Float
    /** The renderer's box centre (50, 50) after the fit, in badge widths. */
    val cx: Float
    val cy: Float

    init {
        renderer.tickSpine(spine)
        val frac = FloatArray(n)
        var len = 0f
        for (i in 1 until n) {
            len += hypot(spine[i * 3] - spine[(i - 1) * 3], spine[i * 3 + 1] - spine[(i - 1) * 3 + 1])
            frac[i] = len
        }
        for (i in 0 until n) frac[i] /= max(len, 1e-3f)
        // Tick polyline, head (long stroke end) first: H -> C -> T (RoundCheck's tick, badge widths).
        val hx = 0.72f; val hy = 0.36f; val cxp = 0.44f; val cyp = 0.665f; val tx = 0.29f; val ty = 0.52f
        val l1 = hypot(cxp - hx, cyp - hy)
        val l2 = hypot(tx - cxp, ty - cyp)
        for (i in 0 until n) {
            val d = frac[i] * (l1 + l2)
            if (d <= l1) { val u = d / l1; bx[i] = hx + (cxp - hx) * u; by[i] = hy + (cyp - hy) * u }
            else { val u = (d - l1) / l2; bx[i] = cxp + (tx - cxp) * u; by[i] = cyp + (ty - cyp) * u }
        }
        var max0 = 0f; var may = 0f; var mbx = 0f; var mby = 0f
        for (i in 0 until n) { max0 += spine[i * 3]; may += spine[i * 3 + 1]; mbx += bx[i]; mby += by[i] }
        max0 /= n; may /= n; mbx /= n; mby /= n
        var sxx = 0f; var sxy = 0f; var aa = 0f
        for (i in 0 until n) {
            val ax = spine[i * 3] - max0; val ay = spine[i * 3 + 1] - may
            val qx = bx[i] - mbx; val qy = by[i] - mby
            sxx += ax * qx + ay * qy
            sxy += ax * qy - ay * qx
            aa += ax * ax + ay * ay
        }
        theta = atan2(sxy, sxx)
        k = sqrt(sxx * sxx + sxy * sxy) / max(aa, 1e-6f)
        val c = cos(theta); val s = sin(theta)
        val txo = mbx - k * (c * max0 - s * may)
        val tyo = mby - k * (s * max0 + c * may)
        for (i in 0 until n) {
            val x = spine[i * 3]; val y = spine[i * 3 + 1]
            fx[i] = k * (c * x - s * y) + txo
            fy[i] = k * (s * x + c * y) + tyo
            fr[i] = spine[i * 3 + 2] * k
        }
        cx = k * (c * 50f - s * 50f) + txo
        cy = k * (s * 50f + c * 50f) + tyo
    }

    val thetaDeg: Float get() = theta * 180f / PI.toFloat()
}

// ---- the swim ------------------------------------------------------------------------------------------------------

/** Tickfish out of the badge: position, size, heading and pose, stepped from the moment's clock (fixed sub-steps). */
internal class SwimSim {
    var active = false
    var x = 0f; var y = 0f
    var size = 0f
    var rotDeg = 0f
    var colorMix = 0f
    var alpha = 1f
    val pose = TickfishRenderer.Pose()
    val phase: Float get() = pose.phase

    private var last = 0f
    private var hd = 0f
    private var hw = 0f
    private var px = 0f; private var py = 0f
    private var p0x = 0f; private var p0y = 0f
    private var gx = Float.NaN; private var gy = 0f; private var gvx = 0f; private var gvy = 0f
    private var size0 = 0f
    private var rot0 = 0f
    private var side = 1f
    // Undo: where it was.
    private var fromX = 0f; private var fromY = 0f; private var fromSize = 0f; private var fromRot = 0f
    private var fromTick = 0f; private var fromColor = 1f

    fun reset() { active = false; gx = Float.NaN; pose.phase = 0f; pose.tick = 1f; pose.swim = 0f; alpha = 1f }

    private fun start(m: DayDoneMoment, fit: TickFit) {
        val w = m.srcW
        val tlx = m.srcCenter.x - w / 2f
        val tly = m.srcCenter.y - w / 2f
        x = tlx + fit.cx * w
        y = tly + fit.cy * w - 4f * m.density
        size0 = 100f * fit.k * w
        size = size0
        rot0 = fit.thetaDeg
        rotDeg = rot0
        hd = (rot0 + TickfishHeading) * DEG
        hw = 0f
        px = x; py = y; p0x = x; p0y = y
        pose.tick = 1f; pose.swim = 0f; pose.turn = 0f; pose.wag = 0f; pose.phase = 0f; pose.draw = 1f; pose.eyePop = 1f
        colorMix = 0f
        alpha = 1f
        side = if (x < m.screen.width / 2f) 1f else -1f
        last = DayDoneBeats.Free
        active = true
    }

    var fit: TickFit? = null

    fun step(m: DayDoneMoment, t: Float) {
        val f = fit ?: return
        if (!active) start(m, f)
        val d = m.density
        val mark = m.markRect()
        // Target: the mark's centre, or a guess (where the empty state will appear) until it is laid out.
        val goalX = mark?.center?.x ?: (m.screen.width / 2f)
        val goalY = mark?.center?.y ?: (m.srcCenter.y + 34f * d)
        val markSize = mark?.width ?: (MarkSize.value * d)
        if (gx.isNaN()) { gx = goalX; gy = goalY }
        var now = last
        while (now < t) {
            val hMs = min(t - now, 1000f / 240f)
            now += hMs
            val h = hMs / 1000f
            // Critically damped follow of the live target (a layout change or a scroll never makes the path jump).
            val om = 18f
            gvx += (om * om * (goalX - gx) - 2f * om * gvx) * h; gx += gvx * h
            gvy += (om * om * (goalY - gy) - 2f * om * gvy) * h; gy += gvy * h
            place(now, d)
            // Heading follows the path with angular inertia (GuideHost-style steering); docks into the icon heading.
            val vx = (x - px) / h
            val vy = (y - py) / h
            px = x; py = y
            val sp = hypot(vx, vy)
            val desired = if (now >= DayDoneBeats.LoopEnd - 40f || sp < 30f * d) RestHeading else atan2(vy, vx)
            val err = wrapRad(desired - hd)
            hw += (95f * err - 17f * hw) * h
            hw = hw.coerceIn(-9f, 9f)
            hd = wrapRad(hd + hw * h)
            // Body: wave and tail beat from speed, bend into turns; all calm down for the dock.
            val alive = smooth01((now - DayDoneBeats.Free) / 220f) * (1f - smooth01((now - 2540f) / 300f))
            val swimming = (sp / (340f * d)).coerceIn(0f, 1f)
            pose.swim = (0.25f + 0.75f * swimming) * alive
            // Fins and tail settle with the dock and stop at End (the mark is drawn with this phase).
            val rate = if (now < 2000f) 0.15f + 0.85f * alive else alive
            if (now < DayDoneBeats.End) pose.phase += h * (4.2f + swimming * 15f + min(abs(hw), 4f) * 1.2f) * rate
            val seg = size * 0.92f / 11.8f
            val bend = (-hw * seg / max(sp, 90f * d)).coerceIn(-0.16f, 0.16f) * alive
            pose.turn += (bend - pose.turn) * min(1f, h * 10f)
            pose.wag = (hw * 0.035f).coerceIn(-0.18f, 0.18f) * alive
        }
        last = t
        // Size: grows as it comes alive, then becomes the mark's size.
        val swimSize = markSize * 1.15f
        size = lerp(lerp(size0, swimSize, outCubic(c01((t - DayDoneBeats.Free) / 450f))), markSize, smooth01((t - 2450f) / (DayDoneBeats.End - 2450f)))
        // Unbend (tick 1 -> 0), then bend back into the tick for the dock.
        pose.tick = if (t < 2000f) 1f - inOutSine(c01((t - DayDoneBeats.Free) / 300f)) else inOutSine(c01((t - DayDoneBeats.BendStart) / (DayDoneBeats.End - DayDoneBeats.BendStart)))
        colorMix = smooth01((t - 980f) / 260f)
        // Exact at the end: the live mark's centre, the icon pose.
        val dock = smooth01((t - 2700f) / (DayDoneBeats.End - 2700f))
        rotDeg = lerp(hd / DEG - TickfishHeading, 0f, smooth01((t - 2760f) / (DayDoneBeats.End - 2760f)))
        if (mark != null) { x = lerp(x, mark.center.x, dock); y = lerp(y, mark.center.y, dock) }
        alpha = if (mark == null && t > DayDoneBeats.End) 1f - c01((t - DayDoneBeats.End) / 180f) else 1f
    }

    /** Position on the trip (curve, hover loop, dock) at base time [t]. */
    private fun place(t: Float, d: Float) {
        if (t < DayDoneBeats.Arrive) {
            val tau = c01((t - DayDoneBeats.Free) / (DayDoneBeats.Arrive - DayDoneBeats.Free))
            val u = tau * tau * (3f - 2f * tau)
            val l = hypot(gx - p0x, gy - p0y).coerceAtLeast(40f * d)
            // Up out of the row, over, and into the mark nose-first in the icon heading.
            val c1x = p0x + side * l * 0.18f
            val c1y = p0y - max(96f * d, l * 0.55f)
            val back = 44f * d
            val c2x = gx - cos(RestHeading) * back
            val c2y = gy - sin(RestHeading) * back
            var bx = bez(u, p0x, c1x, c2x, gx)
            var by = bez(u, p0y, c1y, c2y, gy)
            val tx = bezD(u, p0x, c1x, c2x, gx)
            val ty = bezD(u, p0y, c1y, c2y, gy)
            val tl = max(1e-3f, hypot(tx, ty))
            val wob = sin(t * 0.0047f + 1.3f) * 5f * d * sin(PI.toFloat() * tau)
            bx += -ty / tl * wob
            by += tx / tl * wob
            x = bx; y = by
        } else {
            // One small hover loop that leaves and returns along the icon heading, then rests.
            val tau = c01((t - DayDoneBeats.Arrive) / (DayDoneBeats.LoopEnd - DayDoneBeats.Arrive))
            val phi = 2f * PI.toFloat() * (tau * tau * (3f - 2f * tau))
            val r = 11f * d
            val dx = cos(RestHeading); val dy = sin(RestHeading)
            val nx = -dy; val ny = dx
            x = gx + r * (dx * sin(phi) + nx * (1f - cos(phi)))
            y = gy + r * (dy * sin(phi) + ny * (1f - cos(phi)))
        }
    }

    fun jumpToEnd(m: DayDoneMoment) {
        val mark = m.markRect()
        if (mark != null) { x = mark.center.x; y = mark.center.y; size = mark.width }
        rotDeg = 0f
        pose.tick = 1f; pose.swim = 0f; pose.turn = 0f; pose.wag = 0f
        colorMix = 1f
        active = true
        last = DayDoneBeats.End
    }

    fun captureCurrent() {
        fromX = x; fromY = y; fromSize = size; fromRot = rotDeg; fromTick = pose.tick; fromColor = colorMix
    }

    fun captureFromMark(m: DayDoneMoment) {
        val r = m.markRect()
        if (r != null) { x = r.center.x; y = r.center.y; size = r.width }
        rotDeg = 0f; pose.tick = 1f; colorMix = 1f; pose.phase = m.markPhase
        captureCurrent()
        fromTick = 1f; fromColor = 1f
        active = true
    }

    /** Undo: back onto the badge in [DayDoneBeats.LandSwim] ms, shrinking into the fitted tick pose, turning white. */
    fun stepReturn(m: DayDoneMoment, r: Float) {
        val f = fit ?: return
        m.sourceBadge()?.let { (c, w) -> m.srcCenter = c; m.srcW = w }
        val w = m.srcW
        val tlx = m.srcCenter.x - w / 2f
        val tly = m.srcCenter.y - w / 2f
        val toX = tlx + f.cx * w
        val toY = tly + f.cy * w - 4f * m.density
        val e = inOutCubic(c01(r / DayDoneBeats.LandSwim))
        val arc = sin(PI.toFloat() * e) * 22f * m.density
        val dx = toX - fromX; val dy = toY - fromY
        val l = max(1f, hypot(dx, dy))
        x = lerp(fromX, toX, e) + (-dy / l) * arc
        y = lerp(fromY, toY, e) + (dx / l) * arc
        size = lerp(fromSize, 100f * f.k * w, e)
        rotDeg = fromRot + wrapDeg(f.thetaDeg - fromRot) * e
        pose.tick = lerp(fromTick, 1f, smooth01(r / 260f))
        pose.swim = 0.5f * (1f - e)
        pose.turn = 0f; pose.wag = 0f
        pose.phase += 0.12f * (1f - e)
        colorMix = fromColor * (1f - smooth01((r - 120f) / 180f))
        alpha = 1f
    }
}

// ---- drawing -------------------------------------------------------------------------------------------------------

/**
 * Root overlay (NeetApp, above the sheets and toasts, below confetti): draws the lifted tick, Tickfish and the
 * ripple, runs the moment's one frame loop and listens for the tap that skips (shared with what is under it, never
 * consumed).
 */
@Composable
fun DayDoneOverlay(moment: DayDoneMoment, accent: Color) {
    val density = LocalDensity.current
    val sound = ui.feice.mochi.sound.rememberMochiSound()
    val renderer = remember { TickfishRenderer() }
    val fit = remember(renderer) { TickFit(renderer) }
    val eye = if (MochiTheme.colorScheme.isDark) Color(0xFF0B0B1E) else Color(0xFF1C1B4B)
    SideEffect {
        moment.density = density.density
        moment.sim.fit = fit
        moment.onSettle = {
            sound.play(MochiSoundCue.Settle)
            if (moment.hapticsOn && AppHaptics.on) AppHaptics.play(AppHaptics.Kind.Click, 0.7f)
        }
    }
    LaunchedEffect(moment.generation) {
        while (moment.running) {
            withFrameNanos { now -> moment.onFrame(now) }
        }
    }
    val layer = remember { Paint() }
    Canvas(
        Modifier
            .fillMaxSize()
            .then(SkipOnTouchElement(moment))
            .onPlaced { moment.origin = it.positionInRoot(); moment.screen = it.size },
    ) {
        if (!moment.running) return@Canvas
        val t = moment.time()
        translate(-moment.origin.x, -moment.origin.y) {
            when (moment.stage) {
                DayDoneStage.Running -> drawRunning(moment, fit, renderer, t, accent, eye, layer)
                DayDoneStage.Return -> drawReturn(moment, fit, renderer, t - moment.returnStart, accent, eye, layer)
                else -> Unit
            }
        }
    }
}

private fun DrawScope.drawRunning(m: DayDoneMoment, fit: TickFit, renderer: TickfishRenderer, t: Float, accent: Color, eye: Color, layer: Paint) {
    val d = m.density
    val w = m.srcW
    val c = m.srcCenter
    if (c == Offset.Unspecified || w <= 0f) return
    val tl = Offset(c.x - w / 2f, c.y - w / 2f)
    // The overlay's own badge (when no badge in a row could play it), then it shrinks away once the fish is out.
    if (m.ownBadge && t < DayDoneBeats.Free + 320f) {
        val p = OverlayPose
        if (t < DayDoneBeats.Lift) badgeAward(p, t, EmptyPose, shine = false) else { p.rest(true); p.tick = 0f }
        p.rot = 0f // no 3D turn in the overlay (it has no camera layer); the lift and press still play
        val out = c01((t - DayDoneBeats.Free) / 320f)
        val s = 1f - outCubic(out) * 0.6f
        translate(tl.x, tl.y) {
            withBadgeSize(w) {
                drawGround(p, accent, OverlayCache)
                drawContextScale(p.scale * p.sx * s, p.scale * p.sy * s, Offset(w / 2f, w / 2f)) {
                    drawBadgeAlpha(p, accent, 1f - out)
                }
            }
        }
    }
    // Ripple on the badge the fish left.
    val rp = (t - DayDoneBeats.Free) / 340f
    if (rp in 0f..1f) {
        val e = outCubic(rp)
        val fade = 1f - rp
        drawCircle(accent.copy(alpha = 0.3f * fade * fade), radius = w * (0.5f + 0.42f * e), center = c, style = Stroke(1.5f * d * (1f - 0.6f * rp)))
    }
    when {
        t < DayDoneBeats.Lift -> Unit
        t < DayDoneBeats.Free -> {
            val b = inOutCubic(c01((t - DayDoneBeats.Lift) / (DayDoneBeats.Free - DayDoneBeats.Lift)))
            drawTickChain(fit, tl, w, b, 4f * d * b, Color.White, 1f, layer)
        }
        else -> {
            val x = c01((t - DayDoneBeats.Free) / DayDoneBeats.Fade)
            val sim = m.sim
            if (!sim.active) return
            val endHandOff = t >= DayDoneBeats.End && m.markRect() != null
            if (!endHandOff) {
                val col = lerpColor(Color.White, accent, sim.colorMix)
                renderer.draw(this, Offset(sim.x, sim.y), sim.size, col, eye, sim.pose, rotation = sim.rotDeg, alpha = x * sim.alpha, water = col)
            }
            if (x < 1f) drawTickChain(fit, tl, w, 1f, 4f * d, Color.White, 1f - x, layer)
        }
    }
}

private fun DrawScope.drawReturn(m: DayDoneMoment, fit: TickFit, renderer: TickfishRenderer, r: Float, accent: Color, eye: Color, layer: Paint) {
    val sim = m.sim
    val w = m.srcW
    val c = m.srcCenter
    if (c == Offset.Unspecified || r >= DayDoneBeats.Land) return
    val tl = Offset(c.x - w / 2f, c.y - w / 2f)
    val d = m.density
    val swimEnd = DayDoneBeats.LandSwim
    val morphAt = DayDoneBeats.Land - DayDoneBeats.LandMorph
    // Without a badge to land on (row off screen) it just fades where it was going.
    val gone = if (m.sourceBadge() == null) c01((r - 200f) / 200f) else 0f
    if (r < morphAt) {
        val x = 1f - c01((r - swimEnd) / (morphAt - swimEnd))
        val col = lerpColor(Color.White, accent, sim.colorMix)
        renderer.draw(this, Offset(sim.x, sim.y), sim.size, col, eye, sim.pose, rotation = sim.rotDeg, alpha = x * (1f - gone), water = col)
        if (x < 1f && gone == 0f) drawTickChain(fit, tl, w, 1f, 4f * d, Color.White, 1f - x, layer)
    } else if (gone == 0f) {
        val b = 1f - inOutCubic(c01((r - morphAt) / DayDoneBeats.LandMorph))
        drawTickChain(fit, tl, w, b, 4f * d * b, Color.White, 1f, layer)
    }
}

/**
 * The lifted tick at morph [b]: 0 = exactly the badge's stroke (centre line, 9 % width, round caps and join), 1 =
 * exactly the koi's checkmark body (its spine and half-widths at the fitted place). Drawn as round-capped segments
 * along the centre line (one layer when it fades, so overlaps never double up).
 */
private fun DrawScope.drawTickChain(fit: TickFit, tl: Offset, w: Float, b: Float, lift: Float, color: Color, alpha: Float, layer: Paint) {
    if (alpha <= 0.004f) return
    val n = fit.n
    val half = 0.045f * w
    val faded = alpha < 0.999f
    if (faded) {
        layer.alpha = alpha
        var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        for (i in 0 until n) {
            val x = tl.x + w * lerp(fit.bx[i], fit.fx[i], b); val y = tl.y + w * lerp(fit.by[i], fit.fy[i], b) - lift
            x0 = min(x0, x); y0 = min(y0, y); x1 = max(x1, x); y1 = max(y1, y)
        }
        val pad = w * 0.4f
        drawContext.canvas.saveLayer(Rect(x0 - pad, y0 - pad, x1 + pad, y1 + pad), layer)
    }
    var lx = 0f; var ly = 0f; var lr = 0f
    for (i in 0 until n) {
        val x = tl.x + w * lerp(fit.bx[i], fit.fx[i], b)
        val y = tl.y + w * lerp(fit.by[i], fit.fy[i], b) - lift
        val r = lerp(half, fit.fr[i] * w, b)
        if (i > 0) drawLine(color, Offset(lx, ly), Offset(x, y), strokeWidth = lr + r, cap = StrokeCap.Round)
        lx = x; ly = y; lr = r
    }
    if (faded) drawContext.canvas.restore()
}

private val OverlayPose = Pose()
private val OverlayCache = BrushCache()
private val OverlayPaths = BadgePaths()

internal class BadgePaths {
    val path = androidx.compose.ui.graphics.Path()
    val tick = androidx.compose.ui.graphics.Path()
    val measure = androidx.compose.ui.graphics.PathMeasure()
    val segment = androidx.compose.ui.graphics.Path()
}

/** Draws [block] in a w x w box at the origin (the badge's own coordinate space). */
private fun DrawScope.withBadgeSize(w: Float, block: DrawScope.() -> Unit) {
    val old = drawContext.size
    drawContext.size = androidx.compose.ui.geometry.Size(w, w)
    try { block() } finally { drawContext.size = old }
}

private fun DrawScope.drawContextScale(sx: Float, sy: Float, pivot: Offset, block: DrawScope.() -> Unit) {
    scale(sx, sy, pivot) { block() }
}

private fun DrawScope.drawBadgeAlpha(p: Pose, accent: Color, alpha: Float) {
    drawBadge(p, accent.copy(alpha = accent.alpha * alpha), Color.Transparent, OverlayPaths.path, OverlayPaths.tick, OverlayPaths.measure, OverlayPaths.segment, OverlayCache)
}

/** A tap anywhere skips the moment to its end. Never consumes, and shares the touch with whatever is underneath. */
private class SkipOnTouchElement(val moment: DayDoneMoment) : ModifierNodeElement<SkipOnTouchNode>() {
    override fun create() = SkipOnTouchNode(moment)
    override fun update(node: SkipOnTouchNode) { node.moment = moment }
    override fun hashCode() = moment.hashCode()
    override fun equals(other: Any?) = other is SkipOnTouchElement && other.moment === moment
}

private class SkipOnTouchNode(var moment: DayDoneMoment) : Modifier.Node(), PointerInputModifierNode {
    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass == PointerEventPass.Initial && pointerEvent.type == PointerEventType.Press) moment.skip()
    }
    override fun onCancelPointerInput() = Unit
    override fun sharePointerInputWithSiblings() = true
}

// ---- the end state: the still mark and the words -------------------------------------------------------------------

internal val MarkSize = 76.dp

/**
 * "All done for today": the still Tickfish tick mark above the words. During the moment the mark is hidden (the
 * fish becomes it at the end) and the words blur in word by word on the moment's clock; the calm version fades the
 * whole block in. [priority] = which mark the fish swims to when several are on screen (the day sheet's wins).
 */
@Composable
fun AllDoneBlock(markKey: String, priority: Int, modifier: Modifier = Modifier, compact: Boolean = false) {
    val moment = LocalDayDone.current
    val cs = MochiTheme.colorScheme
    val accent = cs.primary
    val eye = if (cs.isDark) Color(0xFF0B0B1E) else Color(0xFF1C1B4B)
    val renderer = remember { TickfishRenderer() }
    val pose = remember { TickfishRenderer.Pose().apply { tick = 1f; swim = 0f } }
    val fade = remember { Animatable(if (moment?.calmPending == true) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (moment?.calmPending == true) {
            moment.calmPending = false
            fade.animateTo(1f, tween(420))
        }
    }
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    DisposableEffect(moment, markKey) { onDispose { moment?.dropMark(markKey, coords[0]) } }
    Column(
        modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = fade.value }
            .padding(horizontal = 32.dp, vertical = if (compact) 12.dp else 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(
            Modifier
                .size(MarkSize)
                .onPlaced { coords[0] = it; moment?.placeMark(markKey, priority, it) },
        ) {
            val a = moment?.markAlpha() ?: 1f
            if (a <= 0.001f) return@Canvas
            pose.phase = moment?.markPhase ?: 0f
            renderer.draw(this, Offset(size.width / 2f, size.height / 2f), size.width, accent, eye, pose, alpha = a, water = accent)
        }
        Spacer(Modifier.height(4.dp))
        MochiBlurRevealText(
            text = "All done for today",
            progress = { moment?.titleReveal() ?: 1f },
            unit = MochiBlurRevealUnit.Word,
            style = MochiTheme.textStyles.body.emphasized().copy(textAlign = TextAlign.Center),
            color = cs.onSurface,
            maxLines = 2,
        )
        Spacer(Modifier.height(4.dp))
        MochiBlurRevealText(
            text = "Enjoy the break.",
            progress = { moment?.subtitleReveal() ?: 1f },
            unit = MochiBlurRevealUnit.Word,
            style = MochiTheme.textStyles.subhead.copy(textAlign = TextAlign.Center),
            color = cs.onSurfaceVariant,
            maxLines = 2,
        )
    }
}

// ---- small math ----------------------------------------------------------------------------------------------------

private const val DEG = (PI / 180.0).toFloat()
private val RestHeading = TickfishHeading * DEG

private fun smooth01(x: Float): Float { val t = c01(x); return t * t * (3f - 2f * t) }

private fun bez(u: Float, a: Float, b: Float, c: Float, e: Float): Float {
    val m = 1f - u
    return m * m * m * a + 3f * m * m * u * b + 3f * m * u * u * c + u * u * u * e
}

private fun bezD(u: Float, a: Float, b: Float, c: Float, e: Float): Float {
    val m = 1f - u
    return 3f * m * m * (b - a) + 6f * m * u * (c - b) + 3f * u * u * (e - c)
}

private fun wrapRad(a: Float): Float {
    var x = a
    val tau = 2f * PI.toFloat()
    while (x > PI.toFloat()) x -= tau
    while (x < -PI.toFloat()) x += tau
    return x
}

private fun wrapDeg(a: Float): Float {
    var x = a
    while (x > 180f) x -= 360f
    while (x < -180f) x += 360f
    return x
}
