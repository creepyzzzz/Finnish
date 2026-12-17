package com.basharat.neet.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import ui.feice.mochi.sound.MochiSoundCue
import ui.feice.mochi.theme.MochiTheme

/*
 * v0.20.0, creative moment #1 "The drop" (research/creative-moments.md section 1, research/drop-research.md).
 *
 * Return in the + sheet: the typed words become a small pill where the text was (the field is already empty and keeps
 * the keyboard), the pill rises out of the sheet through a gooey neck (drawn by GooeyAddSheet with Mochi's metaball,
 * under the form), the neck pinches off with Mochi's LiquidPinchOff cue, the pill rounds into a drop and falls in an
 * arc into its day's tile on the date wheel (or its square on the day grid), lands with LiquidCoalesce, one ring on
 * the liquid, and the tile presses in and springs back. The day's liquid level / planned dot waits for the landing.
 *
 * One clock: [DropMoment.frame] is bumped once per frame while a drop lives; everything is derived from it in draw
 * lambdas (this overlay, the sheet's neck, the wheel's press / held dot, the grid's fill). No recomposition per frame.
 * Base ms below are at Motion speed Normal (the clock runs x speed, x1.35 for a Return within 600 ms of the last).
 */

internal object DropBeats {
    /** Neck pinches off (LiquidPinchOff). */
    const val Pinch = 140f
    /** Words gone. */
    const val WordsOut = 260f
    /** Pill fully rounded into the drop. */
    const val Round = 300f
    /** Contact with the liquid (LiquidCoalesce, ripple, press). */
    const val Land = 460f
    /** Off-screen day: the wheel peeks (the drop has just left past the edge). */
    const val Peek = 400f
    /** Flatten + merge into the surface. */
    const val Merge = 48f
    /** Ring on the liquid. */
    const val Ripple = 220f
    const val End = Land + Ripple + 20f
    /** Calm version: only the tile's soft press. */
    const val CalmEnd = 260f
    /** At most this many drops in the air (before contact); more Returns just add the task. */
    const val MaxInAir = 3
    const val RapidMs = 600L
    const val RapidFactor = 1.35f
    /** v0.25.0: a Return this soon (base ms) after the last, for the same day, rides in the same drop (a pasted list). */
    const val JoinMs = 90f
}

/** Where a day sits for the drop (window px). */
internal class DropSpot {
    /** The tile / cell bounds on screen. */
    var rect = Rect.Zero
    var corner = 0f
    /** The landing point (liquid surface, or the tile's dot when there is no liquid). */
    var land = Offset.Zero
    /** True = lands on the liquid surface (ellipse ring); false = on the dot (small round ring). */
    var onLiquid = false
    /** 0 = on screen; -1 / +1 = off screen to that side ([land] is then just past the edge). */
    var side = 0
    var valid = false

    fun copyFrom(o: DropSpot) {
        rect = o.rect; corner = o.corner; land = o.land; onLiquid = o.onLiquid; side = o.side; valid = o.valid
    }
}

/** A progress view that can receive drops: the date wheel or the day grid (registered while composed). */
internal interface DropTarget {
    /** Fills [out] for epoch day [day]; false = cannot show it (not laid out). */
    fun locate(day: Long, out: DropSpot): Boolean
    /** Off-screen day: the drop has just left past the edge on [side]. */
    fun peek(side: Int) {}
    /** Drop touched [day] (on screen). */
    fun contact(day: Long) {}
}

internal enum class DropKind { Flight, Calm, None }

internal class Drop(
    val day: Long,
    val text: TextLayoutResult?,
    /** The pill at 0 ms (window px). */
    val pill0: Rect,
    /** The sheet's top edge at 0 ms (window px), for the neck; NaN = no sheet. */
    val sheetTop: Float,
    val sheetLeft: Float,
    val sheetRight: Float,
    val rate: Float,
    val calm: Boolean,
) {
    var t0 = -1L
    var t = 0f
    /** v0.25.0: tasks this drop carries (Returns within [DropBeats.JoinMs] of each other share one drop). */
    var count = 1
    var pinched = false
    var landed = false
    var peeked = false
    val spot = DropSpot()
    /** Diameter of the round drop (px). */
    var size = 0f
}

@Stable
class DropMoment {
    // Settings (NeetApp keeps them current).
    var full = true
    /** v0.25.0: Reduce Motion: no flight and no press, the tile just changes (the save sound as before). */
    var reduce = false
    /** v0.25.0: window y (px) of the top bar's lower edge: a tile above it is out of sight. */
    var topLimit = 0f
    var speed = 1f
    var density = 1f
    /**
     * Mochi's sound runtime (not MochiFeedback: its liquid cues are muted unless the haptic spec's liquidTension is
     * on). Haptics only through AppHaptics with Vibration on, like the day-done moment.
     */
    internal var sound: ui.feice.mochi.sound.MochiSound? = null
    var hapticsOn = false
    /** True while Today is the page on screen (no pushed page, Today tab). */
    var todayShown: () -> Boolean = { true }

    /** Bumped every frame while a drop lives; read it in the draw phase only. */
    var frame by mutableLongStateOf(0L)
        private set
    internal var generation by mutableIntStateOf(0)
        private set

    internal val drops = ArrayList<Drop>(6)
    private var target: DropTarget? = null
    private var lastSpawnMs = Long.MIN_VALUE / 2
    internal var origin = Offset.Zero
    /** The + sheet's resting rect (window px), written by GooeyAddSheet's layout; Rect.Zero = closed. */
    internal var sheet = Rect.Zero
    private val scratch = DropSpot()

    internal fun register(t: DropTarget) { target = t }
    internal fun unregister(t: DropTarget) { if (target === t) target = null }

    internal val running: Boolean get() = drops.isNotEmpty()

    /**
     * Return was pressed with [text] for [day]. [field] = the title field (its text starts at its left edge, one line),
     * the sheet's rect comes from [sheet]. Returns what plays, so the caller can keep its own
     * sound for the cases with no flight.
     */
    internal fun launch(day: Long, text: TextLayoutResult?, field: LayoutCoordinates?): DropKind {
        val sheet = this.sheet
        val tg = target ?: return DropKind.None
        if (!todayShown()) return DropKind.None
        if (!tg.locate(day, scratch)) return DropKind.None
        // The progress view scrolled up out of sight (under the status bar): nothing to land in.
        if (scratch.rect.bottom < 48f * density) return DropKind.None
        val now = android.os.SystemClock.uptimeMillis()
        if (reduce) return DropKind.None
        // v0.25.0: the landing point must be in sight: not under the top bar, not behind the + sheet.
        if (!landVisible(scratch, sheet)) return DropKind.None
        if (!full) {
            if (scratch.side != 0) return DropKind.None
            drops += Drop(day, null, Rect.Zero, Float.NaN, 0f, 0f, rate = 1f, calm = true)
            kick()
            return DropKind.Calm
        }
        // v0.25.0: Returns a moment apart for the same day (a pasted list) ride in one drop: one flight, one sound.
        val last = drops.lastOrNull { !it.calm }
        if (last != null && last.day == day && !last.pinched && last.t < DropBeats.JoinMs) {
            last.count++
            return DropKind.Flight
        }
        if (drops.count { !it.calm && !it.landed } >= DropBeats.MaxInAir) return DropKind.None
        val f = field?.takeIf { it.isAttached } ?: return DropKind.None
        val b = f.boundsInWindow()
        if (b.width <= 0f) return DropKind.None
        val d = density
        val padX = 10f * d
        val padY = 5f * d
        val lineH = text?.size?.height?.toFloat() ?: b.height
        val textW = (text?.size?.width?.toFloat() ?: b.width * 0.5f).coerceAtMost(b.width)
        val cy = b.center.y
        val pill = Rect(b.left - padX, cy - lineH / 2f - padY, b.left + textW + padX, cy + lineH / 2f + padY)
        val rapid = now - lastSpawnMs < DropBeats.RapidMs
        lastSpawnMs = now
        drops += Drop(
            day = day, text = text, pill0 = pill,
            sheetTop = if (sheet == Rect.Zero) Float.NaN else sheet.top,
            sheetLeft = sheet.left, sheetRight = sheet.right,
            rate = if (rapid) DropBeats.RapidFactor else 1f, calm = false,
        ).also {
            // v0.25.0: the pill is drawn in the very frame the field empties (no blank frame between them).
            it.spot.copyFrom(scratch)
            it.size = dropSize(it.spot)
        }
        kick()
        return DropKind.Flight
    }

    /** v0.25.0: false when [s]'s landing point would be under the top bar or behind the open + sheet. */
    internal fun landVisible(s: DropSpot, sheet: Rect): Boolean {
        if (s.side != 0) return true
        if (s.land.y < topLimit) return false
        if (sheet != Rect.Zero && s.land.y > sheet.top - 6f * density) return false
        return true
    }

    private fun kick() {
        val wasIdle = drops.size == 1
        frame++
        if (wasIdle) generation++
    }

    internal fun onFrame(now: Long) {
        val tg = target
        var i = 0
        while (i < drops.size) {
            val dr = drops[i]
            if (dr.t0 < 0L) dr.t0 = now
            dr.t = (now - dr.t0) / 1e6f * speed * dr.rate
            if (!dr.calm) {
                if (tg == null || !tg.locate(dr.day, dr.spot)) {
                    if (!dr.spot.valid) { drops.removeAt(i); continue }
                } else {
                    dr.spot.valid = true
                }
                dr.size = dropSize(dr.spot)
                if (!dr.pinched && dr.t >= DropBeats.Pinch) {
                    dr.pinched = true
                    if (!dr.sheetTop.isNaN()) cue(MochiSoundCue.LiquidPinchOff, 0.8f)
                }
                if (dr.spot.side != 0 && !dr.peeked && dr.t >= DropBeats.Peek) {
                    dr.peeked = true
                    tg?.peek(dr.spot.side)
                    cue(MochiSoundCue.LiquidCoalesce, 0.5f)
                }
                if (!dr.landed && dr.t >= DropBeats.Land) {
                    dr.landed = true
                    if (dr.spot.side == 0) {
                        cue(MochiSoundCue.LiquidCoalesce, 0.9f)
                        tg?.contact(dr.day)
                    }
                }
            } else if (!dr.landed) {
                dr.landed = true
                tg?.contact(dr.day)
            }
            val end = if (dr.calm) DropBeats.CalmEnd else DropBeats.End
            if (dr.t >= end) { drops.removeAt(i); continue }
            i++
        }
        frame++
    }

    private fun cue(c: MochiSoundCue, scale: Float) {
        sound?.play(c, dynamicScale = scale)
        if (hapticsOn && AppHaptics.on) AppHaptics.play(AppHaptics.Kind.Tick, scale * 0.6f)
    }

    private fun dropSize(s: DropSpot): Float {
        val w = s.rect.width
        val d = density
        return if (s.side != 0) 11f * d else (w * 0.24f).coerceIn(6f * d, 12f * d)
    }

    // ---- read by the targets (draw phase) ----------------------------------------------------------------------

    /** Base ms since the latest contact with [day], or -1. Reads [frame]. */
    internal fun since(day: Long): Float {
        @Suppress("UNUSED_VARIABLE") val f = frame
        var best = -1f
        for (dr in drops) {
            if (dr.day != day || !dr.landed || dr.spot.side != 0 && !dr.calm) continue
            val s = if (dr.calm) dr.t else dr.t - DropBeats.Land
            if (best < 0f || s < best) best = s
        }
        return best
    }

    /** Scale of [day]'s tile: 1, pressed in a touch after a contact (Mochi PressDown spring's impulse response). */
    internal fun press(day: Long): Float {
        val s = since(day)
        if (s < 0f) return 1f
        val calm = drops.any { it.day == day && it.calm }
        return 1f - (if (calm) 0.03f else 0.04f) * pressImpulse(s)
    }

    /** Drops still on their way to [day] (their day's planned mark waits for them). Reads [frame]. */
    internal fun pending(day: Long): Int {
        @Suppress("UNUSED_VARIABLE") val f = frame
        var n = 0
        for (dr in drops) if (dr.day == day && !dr.calm && !dr.landed && dr.spot.side == 0) n += dr.count
        return n
    }

    /** Real ms until the last drop on its way to [day] lands (0 = none); the day's level waits for it. */
    internal fun landDelayMs(day: Long): Long {
        var ms = 0f
        for (dr in drops) {
            if (dr.day != day || dr.calm || dr.landed || dr.spot.side != 0) continue
            val left = (DropBeats.Land - dr.t) / (speed * dr.rate)
            if (left > ms) ms = left
        }
        return ms.toLong()
    }

    // ---- the neck (drawn by GooeyAddSheet under the form) ---------------------------------------------------------

    /** Extra downward offset of the sheet's top edge: the recoil after a pinch (one small damped wobble). */
    internal fun recoil(): Float {
        @Suppress("UNUSED_VARIABLE") val f = frame
        var y = 0f
        for (dr in drops) {
            if (dr.calm || dr.sheetTop.isNaN() || dr.t < DropBeats.Pinch) continue
            val s = dr.t - DropBeats.Pinch
            if (s > 360f) continue
            y += 1.6f * density * exp(-s / 70f) * sin(2f * PI.toFloat() * s / 150f)
        }
        return y
    }

    /**
     * For each drop still joined to the sheet: the bulge of the sheet's edge ([bump]), the pill, the pill's corner
     * and the metaball fuse (px). Reads [frame].
     */
    internal inline fun forEachNeck(block: (bump: Rect, pill: Rect, corner: Float, fuse: Float) -> Unit) {
        @Suppress("UNUSED_VARIABLE") val f = frame
        for (dr in drops) {
            if (dr.calm || dr.sheetTop.isNaN() || dr.t >= DropBeats.Pinch + 60f) continue
            val g = geometry(dr, dr.t, scratchGeo) ?: continue
            val d = density
            val pull = pullAt(dr.t) * d
            val bw = (g.w * 0.5f).coerceIn(30f * d, 64f * d)
            val cx = g.c.x.coerceIn(dr.sheetLeft + bw / 2f + 8f * d, dr.sheetRight - bw / 2f - 8f * d)
            val bump = Rect(cx - bw / 2f, dr.sheetTop - pull, cx + bw / 2f, dr.sheetTop + 26f * d)
            val pill = Rect(g.c.x - g.w / 2f, g.c.y - g.h / 2f, g.c.x + g.w / 2f, g.c.y + g.h / 2f)
            val restGap = NeckGap * d
            val fuse = if (dr.t >= DropBeats.Pinch) 0f else NeckFuse * d * ui.feice.mochi.effect.metaball.proximityFuse(bump, pill, restGap)
            block(bump, pill, g.h / 2f, fuse)
        }
    }

    internal val scratchGeo = Geo()

    /** The drop's shape this frame: centre, width / height before squash, rotation, squash, colour mix. */
    internal class Geo {
        var c = Offset.Zero
        var w = 0f
        var h = 0f
        /** Velocity, px per base ms. */
        var vx = 0f
        var vy = 0f
        /** 0 = the pill, 1 = the round drop. */
        var m = 0f
    }

    /** Where drop [dr] is at base time [t] (window px); null when it has no target yet. */
    internal fun geometry(dr: Drop, t: Float, out: Geo): Geo? {
        val s = dr.spot
        if (!s.valid) return null
        val d = density
        val p0 = dr.pill0.center
        val w0 = dr.pill0.width
        val h0 = dr.pill0.height
        val m = dSmooth(40f, DropBeats.Round, t)
        out.m = m
        val size = dr.size
        out.w = dLerp(w0, size, m)
        out.h = dLerp(h0, size, m)
        val hAtPinch = dLerp(h0, size, dSmooth(40f, DropBeats.Round, DropBeats.Pinch))
        val target = s.land
        // Rise (0..Pinch): held by the neck, then quick (ease-in from rest), so its speed at the pinch is 2 x mean.
        val top = if (dr.sheetTop.isNaN()) p0.y - h0 else dr.sheetTop
        val p1 = Offset(
            p0.x + (target.x - p0.x) * 0.08f,
            min(top - (PullMax + NeckGap) * d - hAtPinch / 2f, p0.y - 16f * d),
        )
        val v1x = 2f * (p1.x - p0.x) / DropBeats.Pinch
        val v1y = 2f * (p1.y - p0.y) / DropBeats.Pinch
        if (t <= DropBeats.Pinch) {
            val u = (t / DropBeats.Pinch).coerceIn(0f, 1f)
            out.c = Offset(p0.x + (p1.x - p0.x) * u * u, p0.y + (p1.y - p0.y) * u * u)
            out.vx = v1x * u
            out.vy = v1y * u
            return out
        }
        // Flight (Pinch..Land), velocity-matched at the pinch. On screen: two cubic Hermite pieces through an apex just
        // above the tile's rim and beside it (on the side the pill came from), so the drop is tossed over the rim and
        // falls into its own vial instead of crossing it; it arrives falling (gravity-like end speed). Off screen:
        // one piece that leaves past the wheel's edge, still travelling sideways.
        val T = DropBeats.Land - DropBeats.Pinch
        if (s.side == 0) {
            val r = s.rect
            val side = if (p1.x <= target.x) -1f else 1f
            val ax = target.x + side * (r.width * 0.5f + size * 0.35f)
            val ay = r.top - max(r.height * 0.1f, size)
            val t1 = T * 0.64f
            val t2 = T - t1
            val vin = abs(ax - target.x) / t2
            val vAx = -side * vin * 1.1f
            val vTx = -side * vin * 0.35f
            val vTy = max(2f * (target.y - ay) / t2, 0.9f * d)
            val local = t - DropBeats.Pinch
            if (local <= t1) {
                hermite(out, (local / t1).coerceIn(0f, 1f), t1, p1.x, p1.y, v1x, v1y, ax, ay, vAx, 0f)
            } else {
                hermite(out, ((local - t1) / t2).coerceIn(0f, 1f), t2, ax, ay, vAx, 0f, target.x, target.y, vTx, vTy)
            }
            if (t > DropBeats.Land) {
                out.c = target
                out.vx = vTx
                out.vy = vTy
            }
            return out
        }
        val dx = target.x - p1.x
        val vTx = s.side * max(abs(dx) / T * 1.2f, 1.4f * d)
        val vTy = 0.35f * d
        hermite(out, ((t - DropBeats.Pinch) / T).coerceIn(0f, 1f), T, p1.x, p1.y, v1x, v1y, target.x, target.y, vTx, vTy)
        if (t > DropBeats.Land) {
            out.c = target
            out.vx = vTx
            out.vy = vTy
        }
        return out
    }

    /** Cubic Hermite from (x0, y0) with velocity v0 to (x1, y1) with v1 over [T] base ms, at u in 0..1. */
    private fun hermite(out: Geo, u: Float, T: Float, x0: Float, y0: Float, v0x: Float, v0y: Float, x1: Float, y1: Float, v1x: Float, v1y: Float) {
        val u2 = u * u
        val u3 = u2 * u
        val h00 = 2f * u3 - 3f * u2 + 1f
        val h10 = u3 - 2f * u2 + u
        val h01 = -2f * u3 + 3f * u2
        val h11 = u3 - u2
        out.c = Offset(h00 * x0 + h10 * T * v0x + h01 * x1 + h11 * T * v1x, h00 * y0 + h10 * T * v0y + h01 * y1 + h11 * T * v1y)
        val d00 = 6f * u2 - 6f * u
        val d10 = 3f * u2 - 4f * u + 1f
        val d01 = -6f * u2 + 6f * u
        val d11 = 3f * u2 - 2f * u
        out.vx = (d00 * x0 + d10 * T * v0x + d01 * x1 + d11 * T * v1x) / T
        out.vy = (d00 * y0 + d10 * T * v0y + d01 * y1 + d11 * T * v1y) / T
    }
}

internal const val PullMax = 8f // dp: how far the sheet's edge is pulled up after the pill
internal const val NeckGap = 10f // dp: pill-to-edge gap at which the neck breaks (the pinch beat)
internal const val NeckFuse = 22f // dp: the neck's metaball fuse while joined (same as the sheet's own)

/** How far (dp) the sheet's edge is pulled up at base time [t]: it follows the pill, then snaps back at the pinch. */
internal fun pullAt(t: Float): Float = if (t < DropBeats.Pinch) PullMax * dSmooth(30f, DropBeats.Pinch, t) else PullMax * exp(-(t - DropBeats.Pinch) / 22f)

val LocalDrop = staticCompositionLocalOf<DropMoment?> { null }

/** Mochi's PressDown token (response 0.22 s, damping 0.62) as an impulse response, peak normalised to 1. */
internal fun pressImpulse(ms: Float): Float {
    if (ms < 0f || ms > 320f) return 0f
    val zeta = 0.62f
    val omega = 2f * PI.toFloat() / 220f
    val wd = omega * sqrt(1f - zeta * zeta)
    val peakT = atan2(wd, zeta * omega) / wd
    val peak = exp(-zeta * omega * peakT) * sin(wd * peakT)
    return exp(-zeta * omega * ms) * sin(wd * ms) / peak
}

/** The flying drops: above the + sheet (and its scrim), below toasts. Takes no touches. */
@Composable
fun DropOverlay(moment: DropMoment, accent: Color) {
    val sound = ui.feice.mochi.sound.rememberMochiSound()
    val card = ui.feice.mochi.list.MochiListDefaults.colors().container
    val ink = MochiTheme.colorScheme.onSurface
    val dark = MochiTheme.colorScheme.isDark
    val hair = ink.copy(alpha = if (dark) 0.16f else 0.10f)
    SideEffect { moment.sound = sound }
    LaunchedEffect(moment.generation) {
        while (moment.running) {
            withFrameNanos { now -> moment.onFrame(now) }
        }
    }
    val clip = androidx.compose.runtime.remember { Path() }
    val geo = androidx.compose.runtime.remember { DropMoment.Geo() }
    Canvas(Modifier.fillMaxSize().onPlaced { moment.origin = it.positionInWindow() }) {
        @Suppress("UNUSED_VARIABLE") val f = moment.frame
        if (!moment.running) return@Canvas
        translate(-moment.origin.x, -moment.origin.y) {
            for (dr in moment.drops) {
                if (dr.calm) continue
                drawRipple(dr, accent, clip)
                drawDrop(moment, dr, geo, card, hair, ink, accent)
            }
        }
    }
}

private fun DrawScope.drawDrop(m: DropMoment, dr: Drop, g: DropMoment.Geo, card: Color, hair: Color, ink: Color, accent: Color) {
    val t = dr.t
    if (t > DropBeats.Land + DropBeats.Merge) return
    m.geometry(dr, t, g) ?: return
    val d = m.density
    var w = g.w
    var h = g.h
    var c = g.c
    var alpha = 1f
    // Squash and stretch, area kept: stretch along the velocity once it is a drop.
    val speed = hypot(g.vx, g.vy) / d // dp per ms
    var stretch = 1f + (speed / 5.5f).coerceIn(0f, 0.3f) * dSmooth(0.45f, 1f, g.m)
    // One quick prolate / oblate wobble after the pinch (the freed drop rounding up), gone in ~120 ms.
    val since = t - DropBeats.Pinch
    if (since > 0f) stretch *= 1f + 0.1f * exp(-since / 45f) * sin(2f * PI.toFloat() * since / 80f)
    var angle = if (speed > 0.05f) Math.toDegrees(atan2(g.vy, g.vx).toDouble()).toFloat() + 90f else 0f
    var sx = 1f / sqrt(stretch)
    var sy = stretch
    if (t > DropBeats.Land) {
        // Contact: it flattens on the surface (1.45 x 0.55), sinks a little and merges.
        val k = ((t - DropBeats.Land) / DropBeats.Merge).coerceIn(0f, 1f)
        val e = 1f - (1f - k) * (1f - k)
        angle = 0f
        sx = dLerp(1f, 1.45f, e)
        sy = dLerp(1f, 0.55f, e)
        c = Offset(c.x, c.y + w * 0.22f * e)
        alpha = 1f - k
    }
    // Before rounding the pill is upright (no rotation).
    angle *= dSmooth(0.45f, 1f, g.m)
    val fill = lerpColor(card, accent, dSmooth(150f, DropBeats.Round, t))
    val r = min(w, h) / 2f
    val tl = Offset(c.x - w / 2f, c.y - h / 2f)
    withTransform({
        rotate(angle, c)
        scale(sx, sy, c)
    }) {
        drawRoundRect(fill, tl, Size(w, h), CornerRadius(r), alpha = alpha)
        val edge = 1f - dSmooth(0.2f, 0.6f, g.m)
        if (edge > 0f) drawRoundRect(hair, tl, Size(w, h), CornerRadius(r), style = Stroke(0.75f * d), alpha = edge * alpha)
        val text = dr.text
        val ta = 1f - dSmooth(90f, DropBeats.WordsOut, t)
        if (text != null && ta > 0f) {
            // The words shrink with the pill as a whole (never cropped or squashed) and fade by 260 ms.
            val k = min(h / dr.pill0.height, w / dr.pill0.width)
            withTransform({ scale(k, k, c) }) {
                drawText(text, color = ink, topLeft = Offset(c.x - text.size.width / 2f, c.y - text.size.height / 2f), alpha = ta * alpha)
            }
        }
    }
}

private fun DrawScope.drawRipple(dr: Drop, accent: Color, clip: Path) {
    val s = dr.spot
    if (s.side != 0 || !s.valid || dr.t < DropBeats.Land) return
    val k = ((dr.t - DropBeats.Land) / DropBeats.Ripple).coerceIn(0f, 1f)
    if (k >= 1f) return
    val e = 1f - (1f - k) * (1f - k) * (1f - k)
    val w = s.rect.width
    val r0 = dr.size * 0.5f
    val rx = dLerp(r0, if (s.onLiquid) w * 0.38f else w * 0.28f, e)
    val ry = if (s.onLiquid) rx * 0.3f else rx
    val a = (1f - k) * (1f - k)
    clip.reset()
    clip.addRoundRect(RoundRect(s.rect, CornerRadius(s.corner)))
    clipPath(clip) {
        val color = if (s.onLiquid) Color.White else accent
        drawOval(
            color,
            Offset(s.land.x - rx, s.land.y - ry),
            Size(rx * 2f, ry * 2f),
            alpha = (if (s.onLiquid) 0.6f else 0.5f) * a,
            style = Stroke(1.2f * (1f - 0.4f * k) * density),
        )
    }
}

private fun dLerp(a: Float, b: Float, t: Float) = a + (b - a) * t

private fun dSmooth(e0: Float, e1: Float, x: Float): Float {
    val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
