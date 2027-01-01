package com.finnish.app.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.theme.MochiTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * v0.47.0 "Ink Strike" (round-3 idea #4). Ticking a task or subtask strikes its title through with a hand-drawn ink
 * line: tapered start and end (pen pressure), a gentle organic wobble and slant seeded per task (the same line every
 * time it is drawn), a soft bleed halo and a slightly ragged edge. The pen starts from the side nearest the tap and
 * goes line by line through a wrapped title; a quick tap strikes fast (~180 ms for one line), a slow press slower
 * (~350 ms). Unticking lifts the ink back toward where the pen started (~170 ms). Finished rows show the still line;
 * nothing replays on scroll, recomposition or app start (only a cue from a real tick, less than ~1.6 s old, animates).
 *
 * Switch: Settings > Motion & Effects > Effects > Ticks > "Ink Strike" (`AppSettings.inkStrike`). Off = no line (the
 * titles only turn grey, as before). Reduce Motion: the line fades in / out in 140 ms.
 *
 * Performance: draw phase only. The progress is an [Animatable] read only inside the title's draw; geometry (samples
 * along each line, built from a TextMeasurer layout of the same text / style / width as the title) is cached in a small
 * LRU per task + title + width + direction, and a finished line is one cached [Path] pair (halo + core). Only a row that
 * is animating builds a partial path each frame. No layers, no state writes, no recomposition per frame.
 */
object InkStrike {
    /** A strike in flight, shared by every composition of the same task (the row may move to Done mid-stroke). */
    class Cue(
        val strike: Boolean,
        val fromRight: Boolean?,
        /** ms for one average line at normal speed (before the speed setting). */
        val lineMs: Int,
        val createdAt: Long,
    ) {
        /** Fraction of the timeline reached (written by the animating row each frame). */
        @Volatile var progress: Float = 0f
        @Volatile var touchedAt: Long = createdAt
        @Volatile var started: Boolean = false
    }

    private val cues = HashMap<Long, Cue>()
    /** Which side the pen started from, per task, for this session (the still line keeps its taper direction). */
    private val sides = HashMap<Long, Boolean>()

    // The last finger down on a task title (from [pressProbe]): a tap's length sets the pen's speed, its x the side.
    private var pressKey = Long.MIN_VALUE
    private var pressAt = 0L
    private var pressRight = false

    internal fun pressed(key: Long, right: Boolean) {
        pressKey = key
        pressAt = SystemClock.uptimeMillis()
        pressRight = right
    }

    /**
     * Call when the user ticks ([strike] = true) or unticks task [id]. Uses the press just seen on that row (a tap) for
     * speed and side; otherwise (a swipe, Complete all) a calm default from the start side.
     */
    fun cue(id: Long, strike: Boolean) {
        val now = SystemClock.uptimeMillis()
        val tapped = pressKey == id && now - pressAt < 1500
        val held = if (tapped) (now - pressAt).toInt() else 160
        val t = ((held - 70) / 260f).coerceIn(0f, 1f)
        val ms = (180 + 170 * t).toInt()
        val side = if (tapped) pressRight else null
        synchronized(cues) {
            cues[id] = Cue(strike, side, if (strike) ms else 170, now)
            if (strike) { if (side != null) sides[id] = side else sides.remove(id) }
            if (cues.size > 64) cues.entries.removeAll { now - it.value.createdAt > 4000 }
        }
        if (tapped) pressKey = Long.MIN_VALUE
    }

    /** The live cue for [id] in direction [strike], if it is recent and not finished. */
    internal fun live(id: Long, strike: Boolean): Cue? {
        val now = SystemClock.uptimeMillis()
        val c = synchronized(cues) { cues[id] } ?: return null
        if (c.strike != strike) return null
        if (c.progress >= 1f) return null
        // Not picked up within 1.6 s (row off screen), or stalled (its row went away and none took over): still.
        if (!c.started && now - c.createdAt > 1600) return null
        if (c.started && now - c.touchedAt > 700) return null
        return c
    }

    internal fun side(id: Long): Boolean? = synchronized(cues) { sides[id] }

    // ---------------------------------------------------------------------------------------------------------- geometry

    /** One struck line: samples in pen order (x, centre y, half width top / bottom), plus cached full paths. */
    internal class Stroke(val x: FloatArray, val y: FloatArray, val up: FloatArray, val dn: FloatArray, val length: Float) {
        val n get() = x.size
    }

    internal class Geometry(val strokes: List<Stroke>, val starts: FloatArray, val ends: FloatArray, val halo: Float) {
        var fullCore: Path? = null
        var fullHalo: Path? = null
    }

    private val lru = object : LinkedHashMap<String, Geometry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Geometry>?): Boolean = size > 160
    }

    internal fun geometry(
        id: Long,
        text: String,
        style: TextStyle,
        maxLines: Int,
        width: Int,
        rtlDefault: Boolean,
        fromRight: Boolean?,
        density: Float,
        fontPx: Float,
        measurer: TextMeasurer,
    ): Geometry {
        val right = fromRight ?: rtlDefault
        val key = "$id|$width|$right|$fontPx|$maxLines|${style.hashCode()}|$text"
        synchronized(lru) { lru[key] }?.let { return it }
        val layout = measurer.measure(
            text,
            style,
            overflow = TextOverflow.Clip,
            softWrap = true,
            maxLines = maxLines,
            constraints = Constraints(maxWidth = max(width, 1)),
        )
        val g = build(layout, id, right, density, fontPx)
        synchronized(lru) { lru[key] = g }
        return g
    }

    private fun build(layout: TextLayoutResult, id: Long, right: Boolean, dp: Float, fontPx: Float): Geometry {
        val strokes = ArrayList<Stroke>()
        val seed0 = mix(id)
        val base = (fontPx * 0.12f).coerceIn(1.6f * dp, 3.6f * dp) // full pen width
        for (line in 0 until layout.lineCount) {
            var l = layout.getLineLeft(line)
            var r = layout.getLineRight(line)
            // Trim trailing / leading spaces the layout counts in the line box.
            val s0 = layout.getLineStart(line)
            val e0 = layout.getLineEnd(line, visibleEnd = true)
            if (e0 <= s0) continue
            val b1 = layout.getBoundingBox(s0)
            val b2 = layout.getBoundingBox(e0 - 1)
            l = max(l, min(b1.left, b2.left))
            r = min(r, max(b1.right, b2.right))
            if (r - l < 2f * dp) continue
            val seed = seed0 + line * 0x9E37
            val rnd = Rnd(seed)
            val baseline = layout.getLineBaseline(line)
            val yc = baseline - fontPx * (0.285f + 0.025f * rnd.next())
            // A pen over-runs a little at both ends, more where it lifts off.
            val overStart = (1.5f + 2.5f * rnd.next()) * dp
            val overEnd = (2.5f + 3.5f * rnd.next()) * dp
            val xs = if (right) r + overStart else l - overStart
            val xe = if (right) l - overEnd else r + overEnd
            val len = abs(xe - xs)
            // Hand-drawn: a slight slant (rising a touch, like most right-handed strikes), a shallow bow, a slow wobble.
            val slant = (0.35f + 1.1f * rnd.next()) * dp * (if (rnd.next() < 0.75f) -1f else 1f)
            val bow = (rnd.next() - 0.5f) * 1.6f * dp
            val w1 = (0.35f + 0.45f * rnd.next()) * dp
            val f1 = 0.6f + 0.9f * rnd.next()
            val p1 = rnd.next() * 6.283f
            val w2 = (0.12f + 0.18f * rnd.next()) * dp
            val f2 = len / (38f * dp) + 0.5f
            val p2 = rnd.next() * 6.283f
            val step = 2f * dp
            val n = max(6, (len / step).toInt() + 1)
            val xa = FloatArray(n); val ya = FloatArray(n); val ua = FloatArray(n); val da = FloatArray(n)
            val ph = rnd.next() * 100f
            val ph2 = rnd.next() * 100f
            val attack = (0.06f + 0.05f * rnd.next())
            val tail = (0.16f + 0.1f * rnd.next())
            for (i in 0 until n) {
                val s = i / (n - 1f)
                xa[i] = xs + (xe - xs) * s
                ya[i] = yc + slant * (s - 0.5f) * (if (right) -1f else 1f) + bow * 4f * s * (1f - s) +
                    w1 * sin(2f * PI.toFloat() * f1 * s + p1) + w2 * sin(2f * PI.toFloat() * f2 * s + p2)
                // Pressure: a quick attack from a light touch, a steady middle that thins as the ink runs, a long lift.
                val a = smooth(0f, attack, s)
                val lift = 1f - smooth(1f - tail, 1f, s)
                val p = (0.38f + 0.62f * a) * (1f - 0.12f * s) * (0.14f + 0.86f * lift)
                val dist = s * len / dp
                val ragA = 1f + 0.13f * (vnoise(dist / 5f + ph) - 0.5f) * 2f
                val ragB = 1f + 0.13f * (vnoise(dist / 5f + ph2) - 0.5f) * 2f
                ua[i] = base * 0.5f * p * ragA
                da[i] = base * 0.5f * p * ragB
            }
            strokes += Stroke(xa, ya, ua, da, len)
        }
        // Timeline: each line gets time by its length; a short pen-lift gap between lines.
        val gap = 0.18f
        var total = 0f
        strokes.forEachIndexed { i, s -> total += s.length / max(1f, avgLen(strokes)) + if (i > 0) gap else 0f }
        val starts = FloatArray(strokes.size)
        val ends = FloatArray(strokes.size)
        var acc = 0f
        strokes.forEachIndexed { i, s ->
            if (i > 0) acc += gap
            starts[i] = acc / max(total, 1e-3f)
            acc += s.length / max(1f, avgLen(strokes))
            ends[i] = acc / max(total, 1e-3f)
        }
        return Geometry(strokes, starts, ends, 0.55f * dp)
    }

    private fun avgLen(s: List<Stroke>): Float = if (s.isEmpty()) 1f else s.sumOf { it.length.toDouble() }.toFloat() / s.size

    /** Builds the stroke of [st] from its pen start up to [head] (0..1 of its samples) into [out]. */
    internal fun trace(st: Stroke, head: Float, extra: Float, out: Path) {
        val n = st.n
        if (head <= 0f || n < 2) return
        val hx = head.coerceAtMost(1f) * (n - 1)
        val last = floor(hx).toInt().coerceIn(0, n - 1)
        val frac = hx - last
        // Head point (interpolated).
        val nx: Float; val ny: Float; val nu: Float; val nd: Float
        if (last >= n - 1) {
            nx = st.x[n - 1]; ny = st.y[n - 1]; nu = st.up[n - 1]; nd = st.dn[n - 1]
        } else {
            nx = st.x[last] + (st.x[last + 1] - st.x[last]) * frac
            ny = st.y[last] + (st.y[last + 1] - st.y[last]) * frac
            nu = st.up[last] + (st.up[last + 1] - st.up[last]) * frac
            nd = st.dn[last] + (st.dn[last + 1] - st.dn[last]) * frac
        }
        val dir = if (st.x[n - 1] >= st.x[0]) 1f else -1f
        // Start cap (a small round dab), then the top edge forward.
        val u0 = st.up[0] + extra; val d0 = st.dn[0] + extra
        out.moveTo(st.x[0], st.y[0] + d0)
        for (k in 1..4) {
            val a = PI.toFloat() * k / 4f
            val rr = if (k <= 2) d0 + (u0 - d0) * (k / 2f) else u0
            out.lineTo(st.x[0] - dir * sin(a) * rr * 0.9f, st.y[0] + cos(a) * rr)
        }
        for (i in 1..last) out.lineTo(st.x[i], st.y[i] - st.up[i] - extra)
        out.lineTo(nx, ny - nu - extra)
        // Round head (the nib), then the bottom edge back.
        val ru = nu + extra; val rd = nd + extra
        for (k in 1..5) {
            val a = PI.toFloat() * k / 6f
            val rr = ru + (rd - ru) * (k / 6f)
            out.lineTo(nx + dir * sin(a) * rr * 0.9f, ny - cos(a) * rr)
        }
        out.lineTo(nx, ny + nd + extra)
        for (i in last downTo 1) out.lineTo(st.x[i], st.y[i] + st.dn[i] + extra)
        out.close()
    }

    private fun smooth(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun hash(i: Int): Float {
        var h = i * 374761393 + 668265263
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xffffff) / 16777215f
    }

    private fun vnoise(x: Float): Float {
        val i = floor(x).toInt()
        val f = x - i
        val u = f * f * (3f - 2f * f)
        return hash(i) + (hash(i + 1) - hash(i)) * u
    }

    private fun mix(id: Long): Int {
        var h = (id xor (id ushr 32)).toInt() * -0x61c88647
        h = h xor (h ushr 15)
        return h
    }

    private class Rnd(seed: Int) {
        private var s = seed.toLong() and 0xffffffffL or 1L
        fun next(): Float {
            s = (s * 6364136223846793005L + 1442695040888963407L)
            return ((s ushr 40) and 0xffffff).toFloat() / 16777215f
        }
    }

    // -------------------------------------------------------------------------------------------------- pen easing

    /** Pen timing inside one line: a quick start, a steady run, a soft lift (CubicBezier 0.32, 0.02, 0.2, 1 like). */
    internal fun pen(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        // Smooth ease-out with a light ease-in: 1 - (1 - x)^2.2 blended with x^1.4.
        val out = 1f - Math.pow((1.0 - x), 2.2).toFloat()
        val inn = Math.pow(x.toDouble(), 1.4).toFloat()
        return inn * (1f - x) + out * x
    }

    /** Timeline -> heads per line. */
    internal fun headOf(g: Geometry, i: Int, t: Float): Float {
        val a = g.starts[i]; val b = g.ends[i]
        if (t <= a) return 0f
        if (t >= b) return 1f
        return pen((t - a) / max(b - a, 1e-4f))
    }

    internal fun inkColor(onSurface: Color, accent: Color, dark: Boolean): Color =
        lerp(onSurface, accent, if (dark) 0.28f else 0.34f).copy(alpha = if (dark) 0.86f else 0.82f)
}

/**
 * Records where and when a finger touches a task row (Initial pass, never consumed), for [InkStrike.cue].
 */
fun Modifier.inkStrikePress(key: Long?): Modifier = if (key == null) this else this.pointerInput(key) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        InkStrike.pressed(key, down.position.x > size.width * 0.5f)
    }
}

/**
 * The strike on a task title. [done] is the row's state; [maxLines] / [style] must match the title's Text.
 */
@Composable
fun Modifier.inkStrike(id: Long, text: String, done: Boolean, style: TextStyle, maxLines: Int): Modifier {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val reduce = mochiReduceMotion()
    val cs = MochiTheme.colorScheme
    val dark = cs.isDark
    val color = InkStrike.inkColor(cs.onSurface, cs.primary, dark)
    val speed = com.finnish.app.ui.theme.LocalSettings.current.speed.factor
    // t: 0..1 timeline. mode: 0 = still, 1 = drawing, 2 = lifting, 3 = fading in (reduce), 4 = fading out (reduce).
    // A row that appears mid-stroke (it just moved to Done) starts where the pen is, never a flash of the whole line.
    val t = remember(id) { Animatable(if (done) (InkStrike.live(id, true)?.progress ?: 1f) else 0f) }
    val state = remember(id) { StrikeState(done) }
    LaunchedEffect(id, done) {
        val was = state.lastDone
        state.lastDone = done
        var cue = InkStrike.live(id, done)
        if (cue == null && was != done) {
            // A change seen while on screen that had no cue (a list completing with its last subtask, the widget).
            InkStrike.cue(id, done)
            cue = InkStrike.live(id, done)
        }
        if (cue == null) {
            state.mode = 0
            state.fromRight = InkStrike.side(id)
            t.snapTo(if (done) 1f else 0f)
            return@LaunchedEffect
        }
        state.fromRight = if (done) cue.fromRight else InkStrike.side(id)
        cue.started = true
        cue.touchedAt = SystemClock.uptimeMillis()
        val from = cue.progress
        state.mode = if (reduce) (if (done) 3 else 4) else (if (done) 1 else 2)
        t.snapTo(from)
        // One frame so the draw has measured the title (how many lines the pen has to cross).
        if (done && from <= 0f && !reduce) androidx.compose.runtime.withFrameNanos { }
        val lines = state.lines.coerceAtLeast(1)
        val ms = if (reduce) 140 else if (done) (cue.lineMs * (0.62f + 0.38f * lines)).coerceAtMost(680f).toInt() else cue.lineMs
        val remain = ((1f - from) * ms / speed).toInt().coerceAtLeast(16)
        try {
            t.animateTo(1f, tween(remain, easing = LinearEasing)) {
                cue.progress = value
                cue.touchedAt = SystemClock.uptimeMillis()
            }
        } finally {
            if (cue.progress >= 0.999f) cue.progress = 1f
        }
        state.mode = 0
        t.snapTo(if (done) 1f else 0f)
    }
    return this.drawWithCache {
        val rtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
        val fontPx = style.fontSize.toPx()
        val w = size.width.toInt()
        var geo: InkStrike.Geometry? = null
        var geoSide: Boolean? = null
        val core = Path()
        val halo = Path()
        onDrawWithContent {
            drawContent()
            val mode = state.mode
            val v = t.value
            // Still at 0: nothing (no measuring for open tasks). An untick keeps the still line (t = 1) for the frame
            // before its lift starts, so the line never blinks out.
            if (mode == 0 && v <= 0f) return@onDrawWithContent
            val side = state.fromRight
            if (geo == null || geoSide != side) {
                geo = InkStrike.geometry(id, text, style, maxLines, w, rtl, side, density, fontPx, measurer)
                geoSide = side
                state.lines = geo!!.strokes.size
            }
            drawStrike(geo!!, mode, v, color, if (dark) 0.12f else 0.2f, core, halo)
        }
    }
}

private class StrikeState(done: Boolean) {
    var lastDone = done
    var mode = 0
    var fromRight: Boolean? = null
    var lines = 1
}

private fun DrawScope.drawStrike(g: InkStrike.Geometry, mode: Int, v: Float, color: Color, haloA: Float, core: Path, halo: Path) {
    if (g.strokes.isEmpty()) return
    when (mode) {
        0, 3, 4 -> {
            val full = g.fullCore ?: Path().also { p -> g.strokes.forEach { InkStrike.trace(it, 1f, 0f, p) }; g.fullCore = p }
            val fh = g.fullHalo ?: Path().also { p -> g.strokes.forEach { InkStrike.trace(it, 1f, g.halo, p) }; g.fullHalo = p }
            val a = when (mode) { 3 -> v; 4 -> 1f - v; else -> 1f }
            if (a <= 0f) return
            drawPath(fh, color, alpha = haloA * a)
            drawPath(full, color, alpha = a)
        }
        1 -> {
            core.rewind(); halo.rewind()
            for (i in g.strokes.indices) {
                val h = InkStrike.headOf(g, i, v)
                if (h <= 0f) break
                InkStrike.trace(g.strokes[i], h, 0f, core)
                InkStrike.trace(g.strokes[i], h, g.halo, halo)
            }
            // The halo soaks in just behind the pen.
            drawPath(halo, color, alpha = haloA * (0.4f + 0.6f * v))
            drawPath(core, color)
        }
        2 -> {
            // Lift: the ink draws back toward where the pen started (last line first) and pales as it goes.
            core.rewind()
            val left = 1f - v
            val ease = left * left * (3f - 2f * left)
            for (i in g.strokes.indices) {
                val a = g.starts[i]; val b = g.ends[i]
                val h = ((ease - a) / max(b - a, 1e-4f)).coerceIn(0f, 1f)
                if (h <= 0f) break
                InkStrike.trace(g.strokes[i], h, 0f, core)
            }
            drawPath(core, color, alpha = (0.25f + 0.75f * ease))
        }
    }
}

