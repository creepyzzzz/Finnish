package com.basharat.neet.ui.components

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.boundsInRoot
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.basharat.neet.ui.theme.LocalSettings
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.ios.LocalIosPalette
import ui.feice.mochi.shape.MochiExpressiveShapes
import ui.feice.mochi.shape.MochiShapeMorph
import ui.feice.mochi.theme.MochiTheme

/**
 * v0.17.0 badge tick. Every round check (syllabus chapter ticks, Today tasks and subtasks, the day sheet, the guide,
 * the Settings previews) is a badge: a calm hairline circle when empty; when ticked it morphs into Mochi's 7-sided
 * cookie ([MochiShapeMorph] Circle -> Cookie7Sided), lifts toward you (~1.6x, a soft shadow grows under it), turns
 * once on the y-axis like a coin while the colour pours in and the white tick draws (short stroke, then long), drops
 * back, presses into the card like cloth (squash with overshoot, a soft ripple ring), settles on a spring, and one
 * light band sweeps across it. At rest: flat [color] with a faint specular top edge. Unticking: a quick calm
 * reverse (tick un-draws, colour drains, cookie back to the circle, no lift).
 *
 * Performance: one [Animatable] clock per badge, created once; every value is derived from it inside the
 * graphicsLayer block and the draw lambdas, so a tick never recomposes the row, and only the badge whose state
 * changed animates. Interruptible at any frame: a new state starts from the pose on screen. A tap within 520 ms of
 * the last award plays a shorter, lower version (ticking a whole row stays fast).
 *
 * Settings: Effects > Ticks > Badge animation off, or Reduce motion = a quick fill + morph, no lift or spin.
 * Motion speed scales the clock. [badge] = false keeps the v0.16 plain iOS check (App Icon picker selection only).
 */
@Composable
fun RoundCheck(
    checked: Boolean,
    modifier: Modifier = Modifier,
    color: Color = MochiTheme.colorScheme.primary,
    size: Dp = 22.dp,
    /** Empty-state outline colour; null = the quiet iOS grey (tasks). Syllabus passes a light subject tint. */
    ringColor: Color? = null,
    /** Mochi's press squish on the badge itself (rows whose own tap ticks it). */
    press: Boolean = false,
    badge: Boolean = true,
    /**
     * v0.19.0: the task / subtask id this badge shows. When that id finishes the day, [DayDoneMoment] takes the badge
     * over (one clock for the badge award, the tick that swims free and Undo's return); null = never.
     */
    handoffId: Long? = null,
    /**
     * v0.23.0: asked when [checked] changes; true = settle to the new state at once, no award (a grid badge whose
     * chapter page is on top: the tick was made, and seen, on the page).
     */
    quiet: (() -> Boolean)? = null,
    /**
     * v0.24.0 "The fish leaps the row": a draw-phase hook that adds to this badge's pose (the dip as the fish lands,
     * its ripple, the row shine). Only the leap row passes one, so no other badge reads the leap clock.
     */
    ping: ((Pose) -> Unit)? = null,
) {
    if (!badge) {
        PlainRoundCheck(checked, modifier, color, size)
        return
    }
    val ring = ringColor ?: LocalIosPalette.current.tertiaryLabel
    val settings = LocalSettings.current
    val reduce = mochiReduceMotion()
    val full by rememberUpdatedState(settings.tickBadge && !reduce)
    val speed by rememberUpdatedState(settings.speed.factor)
    val m = remember { BadgeMotion(checked) }
    val moment = if (handoffId != null) LocalDayDone.current else null
    val checkedNow by rememberUpdatedState(checked)
    val pingNow by rememberUpdatedState(ping)
    // v0.34.0 "The coin splash": where this badge sits (root), for the splash at its landing.
    val splash = LocalSplash.current
    val colorNow by rememberUpdatedState(color)
    val spot = remember { floatArrayOf(Float.NaN, 0f, 0f) }

    LaunchedEffect(checked) {
        if (moment != null && handoffId != null && moment.binds(handoffId, checked)) {
            // The day's last tick: the moment's clock drives this badge; it starts when the badge shows ticked.
            m.mode = Mode.Rest
            m.rest = checked
            if (checked) moment.badgeStarted(handoffId)
            return@LaunchedEffect
        }
        if (m.mode == Mode.Rest && m.rest == checked) return@LaunchedEffect
        if (quiet?.invoke() == true) {
            m.clock.snapTo(0f)
            m.mode = Mode.Rest
            m.rest = checked
            return@LaunchedEffect
        }
        m.capture()
        m.rest = checked
        val total: Float
        val factor: Float
        if (checked && full) {
            val now = SystemClock.uptimeMillis()
            val short = now - BadgeClock.lastAward < ShortWindowMs
            BadgeClock.lastAward = now
            m.lmax = if (short) 1.35f else LiftScale
            factor = speed * (if (short) 1.35f else 1f)
            TickSound.claim((TickStart / factor).toLong())
            m.mode = Mode.Award
            total = AwardTotal
            if (splash != null && splash.enabled && !spot[0].isNaN()) {
                val at = androidx.compose.ui.geometry.Offset(spot[0], spot[1])
                val r = spot[2]
                launch {
                    kotlinx.coroutines.delay((ImpactAt / factor).toLong())
                    if (checkedNow) splash.impact(at, r, colorNow)
                }
            }
        } else if (checked) {
            factor = speed
            TickSound.claim(0L)
            m.mode = Mode.Quick
            total = QuickTotal
        } else {
            factor = speed
            m.mode = Mode.Reverse
            total = ReverseTotal
        }
        m.clock.snapTo(0f)
        m.clock.animateTo(total, tween((total / factor).toInt().coerceAtLeast(1), easing = LinearEasing))
        m.mode = Mode.Rest
    }

    val path = remember { Path() }
    val tickPath = remember { Path() }
    val measure = remember { PathMeasure() }
    val segment = remember { Path() }
    val pose = remember { Pose() }
    val cache = remember { BrushCache() }
    // Draw phase only: a badge bound to the day-done moment reads its pose from the moment's clock.
    val current: (Pose) -> Unit = remember(m, moment, handoffId) {
        { p ->
            if (moment != null && handoffId != null && moment.binds(handoffId, checkedNow)) moment.badgePose(p, handoffId, checkedNow)
            else m.pose(p)
            pingNow?.invoke(p)
        }
    }

    Box(
        modifier.size(size)
            .then(if (press) Modifier.mochiPressDeform(scale = 0.84f, follow = 1.5.dp) else Modifier)
            .then(if (moment != null && handoffId != null) Modifier.onPlaced { moment.placeBadge(handoffId, it) } else Modifier)
            .then(
                if (splash != null) {
                    Modifier.onPlaced {
                        val b = it.boundsInRoot()
                        spot[0] = b.center.x; spot[1] = b.center.y; spot[2] = b.width / 2f
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        // Shadow, dent and ripple: on the card, never turned with the badge. Own layer, so a frame re-records only it.
        Canvas(Modifier.matchParentSize().graphicsLayer()) {
            current(pose)
            drawGround(pose, color, cache)
        }
        Canvas(
            Modifier
                .matchParentSize()
                .graphicsLayer {
                    current(pose)
                    scaleX = pose.scale * pose.sx
                    scaleY = pose.scale * pose.sy
                    rotationY = pose.rot
                    // Closer than the default 8 so a small badge shows real perspective in its turn.
                    cameraDistance = 5f
                },
        ) {
            current(pose)
            drawBadge(pose, color, ring, path, tickPath, measure, segment, cache)
        }
    }
}

// ---- timeline (base milliseconds at Motion speed Normal) -------------------------------------------------------

internal const val LiftScale = 1.6f
internal const val TickStart = 200f
internal const val AwardTotal = 790f
private const val QuickTotal = 200f
internal const val ReverseTotal = 220f
private const val ImpactAt = 490f
private const val ShortWindowMs = 520L

private object BadgeClock {
    var lastAward = 0L
}

private enum class Mode { Rest, Award, Quick, Reverse }

class Pose {
    var level = 0f; var morph = 0f; var tick = 0f
    var scale = 1f; var sx = 1f; var sy = 1f; var rot = 0f
    var lift = 0f; var dent = 0f; var ripple = -1f; var shine = -1f

    fun set(o: Pose) {
        level = o.level; morph = o.morph; tick = o.tick; scale = o.scale; sx = o.sx; sy = o.sy; rot = o.rot
        lift = o.lift; dent = o.dent; ripple = o.ripple; shine = o.shine
    }

    fun rest(on: Boolean) {
        val v = if (on) 1f else 0f
        level = v; morph = v; tick = v; scale = 1f; sx = 1f; sy = 1f; rot = 0f; lift = 0f; dent = 0f; ripple = -1f; shine = -1f
    }
}

@Stable
private class BadgeMotion(initial: Boolean) {
    var mode by mutableStateOf(Mode.Rest)
    var rest by mutableStateOf(initial)
    val clock = Animatable(0f)
    var lmax = LiftScale
    private val from = Pose()
    private val scratch = Pose()

    /** Freeze the pose on screen as the start of the next motion. */
    fun capture() {
        pose(scratch)
        from.set(scratch)
        from.rot = ((from.rot % 360f) + 360f) % 360f
    }

    fun pose(p: Pose) {
        val t = clock.value
        when (mode) {
            Mode.Rest -> p.rest(rest)
            Mode.Award -> award(p, t)
            Mode.Quick -> quick(p, t)
            Mode.Reverse -> reverse(p, t)
        }
    }

    private fun award(p: Pose, t: Float) = badgeAward(p, t, from, lmax, shine = true)

    private fun quick(p: Pose, t: Float) {
        val f = from
        val k = outCubic(c01(t / 160f))
        p.level = lerp(f.level, 1f, k)
        p.morph = lerp(f.morph, 1f, outCubic(c01(t / QuickTotal)))
        p.tick = lerp(f.tick, 1f, inOutSine(c01((t - 40f) / 160f)))
        settleTransforms(p, k, f)
    }

    private fun reverse(p: Pose, t: Float) = badgeReverse(p, t, from)
}

/** The award at base time [t] ms from pose [f] (v0.17.0 timeline). [shine] = false skips the light sweep (v0.19.0). */
internal fun badgeAward(p: Pose, t: Float, f: Pose, lmax: Float = LiftScale, shine: Boolean = true) {
        val up = outCubic(c01(t / 170f))
        val down = inQuad(c01((t - 400f) / 90f))
        var s = if (down > 0f) lerp(lmax, 1f, down) else lerp(f.scale, lmax, up)
        p.lift = c01((s - 1f) / (lmax - 1f))
        p.rot = lerp(f.rot, 360f, inOutCubic(c01((t - 40f) / 390f)))
        p.level = lerp(f.level, 1f, outCubic(c01((t - 60f) / 200f)))
        p.morph = lerp(f.morph, 1f, outBack(c01((t - 20f) / 300f)))
        p.tick = lerp(f.tick, 1f, inOutSine(c01((t - TickStart) / 230f)))
        // Cloth press-down at the landing: a damped wobble (squash, then a small tall overshoot).
        val tau = t - ImpactAt
        val d = if (tau > 0f) exp(-tau / 70f) * sin(2f * PI.toFloat() * tau / 190f) else 0f
        p.sx = 1f + 0.28f * d
        p.sy = 1f - 0.32f * d
        s *= 1f - 0.06f * maxOf(d, 0f)
        p.scale = s
        p.dent = maxOf(d, 0f)
        p.ripple = if (tau in 0f..320f) tau / 320f else -1f
        p.shine = if (shine && t in 480f..780f) (t - 480f) / 300f else -1f
}

/** The calm untick at base time [t] ms from pose [f]. */
internal fun badgeReverse(p: Pose, t: Float, f: Pose) {
        val k = outCubic(c01(t / ReverseTotal))
        p.level = f.level * (1f - k)
        p.morph = f.morph * (1f - k)
        p.tick = f.tick * (1f - outCubic(c01(t / 120f)))
        settleTransforms(p, k, f)
}

    /** Any lift / spin / squash in flight eases home (to the nearest whole turn). */
private fun settleTransforms(p: Pose, k: Float, f: Pose) {
        p.scale = lerp(f.scale, 1f, k)
        p.sx = lerp(f.sx, 1f, k)
        p.sy = lerp(f.sy, 1f, k)
        p.rot = lerp(f.rot, if (f.rot > 180f) 360f else 0f, k)
        p.lift = f.lift * (1f - k)
        p.dent = f.dent * (1f - k)
        p.ripple = -1f
        p.shine = -1f
}

internal fun c01(x: Float) = x.coerceIn(0f, 1f)
internal fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
internal fun outCubic(x: Float): Float { val u = 1f - x; return 1f - u * u * u }
internal fun inQuad(x: Float) = x * x
internal fun inOutCubic(x: Float) = if (x < 0.5f) 4f * x * x * x else { val u = -2f * x + 2f; 1f - u * u * u / 2f }
internal fun inOutSine(x: Float) = -(cos(PI.toFloat() * x) - 1f) / 2f
internal fun outBack(x: Float): Float { val c1 = 1.4f; val c3 = c1 + 1f; val u = x - 1f; return 1f + c3 * u * u * u + c1 * u * u }

// ---- drawing ------------------------------------------------------------------------------------------------

private val BadgeMorph: MochiShapeMorph by lazy(LazyThreadSafetyMode.PUBLICATION) {
    MochiShapeMorph(MochiExpressiveShapes.Circle, MochiExpressiveShapes.Cookie7Sided)
}

/** Brushes that only depend on the badge size: built once per size, never per frame. */
internal class BrushCache {
    var w = -1f
    var shadow: Brush = Brush.radialGradient(listOf(Color.Black, Color.Transparent))
    var specular: Brush = shadow
    /** v0.24.0: the shine band, built once per size and moved with a translate (was a new Brush every frame). */
    var band: Brush = shadow

    fun ensure(w: Float) {
        if (w == this.w) return
        this.w = w
        val c = Offset(w / 2f, w / 2f)
        shadow = Brush.radialGradient(0f to Color.Black, 0.55f to Color.Black.copy(alpha = 0.55f), 1f to Color.Transparent, center = c, radius = w * 0.62f)
        specular = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.34f), 0.42f to Color.White.copy(alpha = 0.06f), 0.6f to Color.Transparent, startY = 0f, endY = w)
        band = Brush.linearGradient(
            0f to Color.Transparent,
            0.5f to Color.White.copy(alpha = 0.42f),
            1f to Color.Transparent,
            start = Offset(-w * 0.32f, -w * 0.34f),
            end = Offset(w * 0.32f, w * 0.02f),
        )
    }
}

internal fun DrawScope.drawGround(p: Pose, color: Color, cache: BrushCache) {
    val w = size.minDimension
    if (p.lift <= 0.005f && p.dent <= 0.005f && p.ripple < 0f) return
    cache.ensure(w)
    val c = Offset(w / 2f, w / 2f)
    if (p.lift > 0.005f) {
        // Soft shadow: wider, further down and lighter the higher the badge rises.
        withTransform({
            translate(0f, w * (0.06f + 0.14f * p.lift))
            scale(p.scale * (0.95f + 0.15f * p.lift), p.scale * (0.8f + 0.12f * p.lift), c)
        }) {
            drawCircle(cache.shadow, radius = w * 0.62f, center = c, alpha = 0.16f * p.lift)
        }
    }
    if (p.dent > 0.005f) {
        // The card pressed down under the landing badge.
        withTransform({ scale(1.18f, 1.18f, c) }) {
            drawCircle(cache.shadow, radius = w * 0.62f, center = c, alpha = 0.14f * p.dent)
        }
    }
    if (p.ripple >= 0f) {
        val e = outCubic(p.ripple)
        val fade = (1f - p.ripple)
        drawCircle(
            color.copy(alpha = color.alpha * 0.26f * fade * fade),
            radius = w * (0.5f + 0.34f * e),
            center = c,
            style = Stroke(width = 1.4.dp.toPx() * (1f - 0.6f * p.ripple)),
        )
    }
}

internal fun DrawScope.drawBadge(
    p: Pose,
    color: Color,
    ring: Color,
    path: Path,
    tickPath: Path,
    measure: PathMeasure,
    segment: Path,
    cache: BrushCache,
) {
    val w = size.minDimension
    val c = Offset(w / 2f, w / 2f)
    val strokeW = 1.5.dp.toPx()
    val grow = 1f + 0.06f * c01(p.morph)
    // Back of the coin: mirror so the tick always reads the right way round.
    val back = cos(p.rot * (PI.toFloat() / 180f)) < 0f
    scale(if (back) -1f else 1f, 1f, c) {
        val level = c01(p.level)
        if (level < 1f) {
            BadgeMorph.writePath(p.morph, path, size, scaleFactor = (1f - strokeW / w) * grow)
            drawPath(path, ring.copy(alpha = ring.alpha * (1f - level)), style = Stroke(strokeW))
        }
        if (level > 0f) {
            // The colour pours in from the centre and reaches the edge.
            BadgeMorph.writePath(p.morph, path, size, scaleFactor = (0.5f + 0.5f * outCubic(level)) * grow)
            drawPath(path, color.copy(alpha = color.alpha * minOf(1f, level * 1.7f)))
            if (level > 0.6f) {
                val a = (level - 0.6f) / 0.4f
                // Faint specular edge along the top, inside the outline.
                cache.ensure(w)
                BadgeMorph.writePath(p.morph, path, size, scaleFactor = (1f - 1.6.dp.toPx() / w) * grow)
                drawPath(path, cache.specular, alpha = a, style = Stroke(1.dp.toPx()))
                if (p.shine >= 0f) {
                    // One reflective band sweeping across, filled through the badge outline (no clip, so AA).
                    BadgeMorph.writePath(p.morph, path, size, scaleFactor = grow)
                    val x = lerp(-0.55f, 1.55f, inOutSine(p.shine)) * w
                    // The cached band sits at the origin: move the canvas to the band and the path back (no alloc).
                    path.translate(Offset(-x, -x * 0.5f))
                    translate(x, x * 0.5f) { drawPath(path, cache.band, alpha = sin(PI.toFloat() * p.shine).coerceIn(0f, 1f)) }
                }
            }
        }
        val d = c01(p.tick)
        if (d > 0.01f) {
            tickPath.reset()
            tickPath.moveTo(w * 0.29f, w * 0.52f)
            tickPath.lineTo(w * 0.44f, w * 0.665f)
            tickPath.lineTo(w * 0.72f, w * 0.36f)
            measure.setPath(tickPath, false)
            segment.reset()
            measure.getSegment(0f, measure.length * d, segment, true)
            drawPath(segment, Color.White, style = Stroke(width = w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/**
 * v0.17.0: the tick sound plays when the tick draws, not at the tap. A tap hands its sound here ([defer]); the badge
 * that starts its award claims it and plays it at the tick-draw moment ([claim]); if no badge claims it in time
 * (badge off screen, a row that removes itself) it plays on its own after the same delay. [deferMs] = 0 (badge
 * animation off or Reduce motion) plays at once, as before.
 */
object TickSound {
    private val main = Handler(Looper.getMainLooper())
    private var pending: Pending? = null
    @Volatile var deferMs: Long = 0L

    private class Pending(val play: () -> Unit) : Runnable {
        override fun run() {
            if (pending === this) pending = null
            play()
        }
    }

    fun defer(play: () -> Unit) {
        if (deferMs <= 0L) {
            play()
            return
        }
        pending?.let { main.removeCallbacks(it); it.run() }
        val p = Pending(play)
        pending = p
        main.postDelayed(p, deferMs + 40L)
    }

    internal fun claim(delayMs: Long) {
        val p = pending ?: return
        main.removeCallbacks(p)
        if (delayMs <= 0L) p.run() else main.postDelayed(p, delayMs)
    }
}

/**
 * The v0.16 iOS Reminders round check (kept for the App Icon picker's selection badge): a hairline ring that fills
 * from the centre while a white tick draws in, with a small spring pop.
 */
@Composable
private fun PlainRoundCheck(checked: Boolean, modifier: Modifier, color: Color, size: Dp) {
    val ring = LocalIosPalette.current.tertiaryLabel
    val reduce = mochiReduceMotion()
    val fill = animateFloatAsState(
        if (checked) 1f else 0f,
        if (reduce) snap() else spring(dampingRatio = 1f, stiffness = 520f),
        label = "checkFill",
    )
    val draw = animateFloatAsState(
        if (checked) 1f else 0f,
        if (reduce) snap() else spring(dampingRatio = 1f, stiffness = if (checked) 220f else 900f),
        label = "checkDraw",
    )
    val pop = remember { Animatable(1f) }
    LaunchedEffect(checked) {
        if (checked && !reduce && fill.value < 0.5f) {
            pop.snapTo(0.8f)
            pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
        }
    }
    val path = remember { Path() }
    val measure = remember { PathMeasure() }
    val segment = remember { Path() }
    Canvas(
        modifier
            .size(size)
            .graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
            },
    ) {
        val r = this.size.minDimension / 2f
        val c = Offset(r, r)
        val f = fill.value.coerceIn(0f, 1f)
        val strokeW = 1.5.dp.toPx()
        if (f < 1f) drawCircle(ring.copy(alpha = ring.alpha * (1f - f)), radius = r - strokeW / 2f, center = c, style = Stroke(strokeW))
        if (f > 0f) drawCircle(color.copy(alpha = color.alpha * minOf(1f, f * 1.6f)), radius = r * (0.55f + 0.45f * f), center = c)
        val d = draw.value.coerceIn(0f, 1f)
        if (d > 0.01f) {
            val w = this.size.width
            path.reset()
            path.moveTo(w * 0.29f, w * 0.52f)
            path.lineTo(w * 0.44f, w * 0.665f)
            path.lineTo(w * 0.72f, w * 0.36f)
            measure.setPath(path, false)
            segment.reset()
            measure.getSegment(0f, measure.length * d, segment, true)
            drawPath(segment, Color.White, style = Stroke(width = w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
