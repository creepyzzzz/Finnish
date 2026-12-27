@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.finnish.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import ui.feice.mochi.haptic.MochiFeedback
import ui.feice.mochi.sound.MochiSoundCue
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.feedback

/*
 * v0.42.0, creative moment "Words land".
 *
 * Return in the inline "New subtask" field (QuickAddRow): the typed glyphs (grapheme clusters) lift out of the field
 * exactly where they were drawn and fly, one by one with a short stagger, into the new subtask's row, landing on that
 * row's own title glyphs. The row's real title stays hidden until every glyph has landed, then shows in the same frame
 * the overlay stops drawing them (no double draw, no gap).
 *
 * How a glyph is drawn: the captured TextLayoutResult (the field's at Return, the row title's once it exists) is drawn
 * clipped to that glyph's box and translated, so shaping, kerning, font and colour are exactly the real text's. A glyph
 * starts from the field's layout (same raster as the field) and switches to the row title's layout a few ms into its
 * flight (the title uses Mochi's TextMotion.Animated raster), so the landing is the row's own pixels.
 *
 * One clock, like the drop: [WordsLandMoment.frame] is bumped once per frame while a flight lives; the overlay, the
 * field's placeholder and the hidden titles read it (or [WordsLandMoment.handoffs]) in the draw phase only. Nothing is
 * allocated per frame (per-glyph state lives in primitive arrays filled once).
 *
 * Off (Effects > Words Land) or Reduce Motion: [WordsLandMoment.launch] returns null and nothing changes (v0.41).
 */

internal object WordsBeats {
    /** Mochi-like spring per glyph (base ms at Motion speed Normal). */
    const val ResponseMs = 380f
    const val Damping = 0.82f
    /** Stagger between glyphs in reading order, capped so the whole word leaves within [StaggerCapMs]. */
    const val StaggerMs = 14f
    const val StaggerCapMs = 180f
    /** Envelope of one glyph's hop (lift, scale, colour); the spring has settled to < 0.5 % by its end. */
    const val FlightMs = 360f
    const val LiftDp = 5f
    const val PeakScale = 0.05f
    /** A glyph swaps the field's raster for the row title's this far into its hop (it is already moving). */
    const val SwitchU = 0.12f
    /** A glyph that the field's edge cut (long text scrolled in the field) un-clips over this long. */
    const val RevealMs = 120f
    /** No destination row on screen within this long after Return: the glyphs fade at the source. */
    const val ReadyTimeoutMs = 450f
    const val FadeMs = 180f
    /** The field's "New subtask" placeholder returns this long after the last glyph left, over [PlaceholderFadeMs]. */
    const val PlaceholderDelayMs = 60f
    const val PlaceholderFadeMs = 140f
    /** Glyph counted as landed (px, px per base ms) once its hop envelope is over. */
    const val LandDistPx = 0.2f
    const val LandSpeed = 0.02f
    /** Safety: a glyph is snapped home this long after its release whatever its spring says. */
    const val ForceLandMs = 1400f
    const val MaxFlights = 6
    /** Graphemes beyond this many (a pasted paragraph) are not drawn; the row shows them at the hand-off. */
    const val MaxGlyphs = 160
    const val SubstepMs = 1000f / 480f

    /** Stagger per glyph for [n] glyphs (base ms). */
    fun stagger(n: Int): Float = if (n <= 1) 0f else min(StaggerMs, StaggerCapMs / (n - 1))
}

/** Identifies one list surface (Today, or the day sheet) so a field and its rows pair up when both show the same task. */
val LocalWordsScope = staticCompositionLocalOf<Any?> { null }

val LocalWordsLand = staticCompositionLocalOf<WordsLandMoment?> { null }

/** The inline field's live geometry, kept by QuickAddRow (plain holder: no recomposition). */
@Stable
class WordsSource internal constructor() {
    internal var layout: (() -> TextLayoutResult?)? = null
    internal var coords: LayoutCoordinates? = null
    internal var scroll: ScrollState? = null
    internal var color: Color = Color.Unspecified
    internal var scope: Any? = null
}

@Composable
fun rememberWordsSource(): WordsSource = remember { WordsSource() }

/** A subtask row's title, as a landing place (plain holder, registered while composed). */
@Stable
class WordsSlot internal constructor(val id: Long, val parentId: Long, internal val scope: Any?) {
    internal var coords: LayoutCoordinates? = null
    internal var layout: TextLayoutResult? = null
    internal var color: Color = Color.Unspecified
}

/** One Return's flight: its glyphs, their springs, and the row they are going to. */
class WordsFlight internal constructor(
    internal val source: TextLayoutResult,
    /** Window px of the source layout's origin at Return. */
    internal val srcX: Float,
    internal val srcY: Float,
    internal val srcColor: Color,
    internal val text: String,
    internal val parentId: Long,
    internal val known: LongArray,
    internal val scope: Any?,
    internal val capture: WordsSource,
    n: Int,
) {
    internal var t0 = -1L
    internal var t = 0f
    internal var id = -1L
    internal var bindFailed = false
    internal var slot: WordsSlot? = null
    internal var ready = false
    internal var readyAt = 0f
    internal var failed = false
    internal var failAt = 0f
    internal var lastRelease = 0f
    internal var destLayout: TextLayoutResult? = null
    internal var destColor = Color.Unspecified

    internal val n = n
    /** Source chars [srcStart, srcEnd) of each glyph; the saved text's index = src - [lead]. */
    internal val srcStart = IntArray(n)
    internal val srcEnd = IntArray(n)
    internal var lead = 0
    /** false = whitespace (never drawn, still takes its stagger slot so words keep their rhythm). */
    internal val ink = BooleanArray(n)
    // Source box (layout px): left, right, line top / bottom, baseline; pads; cut by the field's edges.
    internal val sL = FloatArray(n)
    internal val sR = FloatArray(n)
    internal var sTop = 0f
    internal var sBot = 0f
    internal var sBase = 0f
    internal val padL = FloatArray(n)
    internal val padR = FloatArray(n)
    internal val cutL = FloatArray(n)
    internal val cutR = FloatArray(n)
    /** The field's vertical clip in source layout px (its line box). */
    internal var viewT = 0f
    internal var viewB = 0f
    internal var vPad = 0f
    // Destination box (row title layout px), refreshed when the row's layout changes.
    internal val dL = FloatArray(n)
    internal val dR = FloatArray(n)
    internal val dTop = FloatArray(n)
    internal val dBot = FloatArray(n)
    internal val dBase = FloatArray(n)
    /** Past the row's visible text (maxLines): flies to its end and fades into it. */
    internal val dHidden = BooleanArray(n)
    /** Not drawn at all (whitespace, or cut at the source and hidden at the row). */
    internal val skip = BooleanArray(n)
    // Spring state and live target (window px).
    internal val release = FloatArray(n)
    internal val x = FloatArray(n)
    internal val y = FloatArray(n)
    internal val vx = FloatArray(n)
    internal val vy = FloatArray(n)
    internal val tx = FloatArray(n)
    internal val ty = FloatArray(n)
    internal val landed = BooleanArray(n)

    /** Room gave the new subtask's id (or -1: not added). Main thread. */
    fun bind(newId: Long) {
        if (id >= 0L || failed) return
        if (newId < 0L) bindFailed = true else id = newId
        onBind?.invoke(this)
    }

    internal var onBind: ((WordsFlight) -> Unit)? = null
}

@Stable
class WordsLandMoment {
    // Settings (NeetApp keeps them current).
    var enabled = true
    var speed = 1f
    internal var feedback: MochiFeedback? = null

    /** Bumped every frame while a flight lives; read it in the draw phase only. */
    var frame by mutableLongStateOf(0L)
        private set
    /** Bumped when a title's hidden state may change (bind, hand-off, failure); titles read it in their draw. */
    var handoffs by mutableIntStateOf(0)
        private set
    internal var generation by mutableIntStateOf(0)
        private set

    internal val flights = ArrayList<WordsFlight>(WordsBeats.MaxFlights)
    private val slots = ArrayList<WordsSlot>(32)
    /** Ids already bound to a flight (so a later flight's "new row" rule never hides them). */
    private val claimed = HashSet<Long>()
    internal var origin = Offset.Zero
    private var lastTickNs = 0L

    internal val running: Boolean get() = flights.isNotEmpty()

    internal fun register(s: WordsSlot) { slots += s }
    internal fun unregister(s: WordsSlot) { slots.remove(s) }

    /**
     * Return in a QuickAddRow: [raw] is the field's text (before it is cleared), the subtask goes under [parentId]
     * whose current subtasks are [known]. Returns the flight to [WordsFlight.bind] once Room has the id, or null when
     * nothing flies (off, Reduce Motion, nothing laid out, too many in the air).
     */
    fun launch(src: WordsSource, raw: String, parentId: Long, known: LongArray): WordsFlight? {
        if (!enabled) return null
        if (flights.size >= WordsBeats.MaxFlights) return null
        val layout = src.layout?.invoke() ?: return null
        val coords = src.coords?.takeIf { it.isAttached } ?: return null
        if (layout.layoutInput.text.text != raw) return null
        val saved = raw.trim()
        if (saved.isEmpty()) return null
        val lead = raw.length - raw.trimStart().length
        val endAll = lead + saved.length
        // Graphemes of the saved part (emoji, flags and combining marks stay whole).
        val bi = android.icu.text.BreakIterator.getCharacterInstance()
        bi.setText(raw)
        var count = 0
        var s = lead
        while (s < endAll && count < WordsBeats.MaxGlyphs) {
            val e = bi.following(s)
            if (e == android.icu.text.BreakIterator.DONE) break
            count++
            s = e
        }
        if (count == 0) return null
        // The text's origin in the field: the field's core is scrolled sideways when the text is wider than it.
        val coreW = coords.size.width.toFloat()
        val textW = max(layout.size.width.toFloat(), coreW)
        val scroll = (src.scroll?.value ?: 0).toFloat()
        val rtl = layout.layoutInput.layoutDirection == LayoutDirection.Rtl
        val dx = if (rtl) coreW - textW + scroll else -scroll
        val dy = (coords.size.height - layout.size.height) / 2f
        val o = coords.localToWindow(Offset(dx, dy))
        val f = WordsFlight(
            source = layout, srcX = o.x, srcY = o.y,
            srcColor = src.color.wlOr(Color.Black), text = saved, parentId = parentId, known = known,
            scope = src.scope, capture = src, n = count,
        )
        f.lead = lead
        // Boxes in the source layout, cut by the field's visible window.
        val lineH = layout.getLineBottom(0) - layout.getLineTop(0)
        f.sTop = layout.getLineTop(0)
        f.sBot = layout.getLineBottom(0)
        f.sBase = layout.getLineBaseline(0)
        f.vPad = lineH * 0.35f
        f.viewT = -dy
        f.viewB = -dy + coords.size.height
        val viewL = -dx
        val viewR = -dx + coreW
        // Outward pad at word edges only (keeps side bearings / overhangs; never reaches the next word).
        val pad = lineH * 0.12f
        s = lead
        for (i in 0 until count) {
            val e = bi.following(s)
            f.srcStart[i] = s
            f.srcEnd[i] = e
            var ink = !wlBlank(raw, s, e)
            if (ink && wlBox(layout, s, e, f.sL, f.sR, i)) {
                val w = f.sR[i] - f.sL[i]
                f.cutL[i] = (viewL - f.sL[i]).coerceIn(0f, w)
                f.cutR[i] = (f.sR[i] - viewR).coerceIn(0f, w)
                val prevBlank = s <= lead || wlBlank(raw, s - 1, s)
                val nextBlank = e >= endAll || wlBlank(raw, e, e + 1)
                f.padL[i] = if (prevBlank && f.cutL[i] == 0f) pad else 0f
                f.padR[i] = if (nextBlank && f.cutR[i] == 0f) pad else 0f
            } else {
                ink = false
            }
            f.ink[i] = ink
            f.skip[i] = !ink
            f.x[i] = f.srcX + f.sL[i]
            f.y[i] = f.srcY + f.sBase
            s = e
        }
        f.onBind = { onBind(it) }
        flights += f
        val wasIdle = flights.size == 1
        frame++
        if (wasIdle) generation++
        return f
    }

    private fun onBind(f: WordsFlight) {
        if (f.id >= 0L) claimed += f.id
        handoffs++
    }

    /** Draw phase: may the row title [s] draw itself? Reads [handoffs]. */
    fun titleVisible(s: WordsSlot): Boolean {
        @Suppress("UNUSED_VARIABLE") val h = handoffs
        if (flights.isEmpty()) return true
        for (f in flights) {
            if (f.failed || f.bindFailed || f.parentId != s.parentId || f.scope !== s.scope) continue
            if (f.id == s.id) return false
            if (f.id < 0L && s.id !in claimed && !f.known.contains(s.id)) return false
        }
        return true
    }

    /** Draw phase: alpha of the field's placeholder (it waits until the glyphs have left). Reads [frame]. */
    fun placeholderAlpha(src: WordsSource): Float {
        @Suppress("UNUSED_VARIABLE") val fr = frame
        var a = 1f
        for (f in flights) {
            if (f.capture !== src) continue
            val v = when {
                f.failed -> wlSmooth(f.failAt, f.failAt + WordsBeats.FadeMs, f.t)
                !f.ready -> 0f
                else -> wlSmooth(f.lastRelease + WordsBeats.PlaceholderDelayMs, f.lastRelease + WordsBeats.PlaceholderDelayMs + WordsBeats.PlaceholderFadeMs, f.t)
            }
            if (v < a) a = v
        }
        return a
    }

    internal fun onFrame(now: Long) {
        var i = 0
        var changed = false
        while (i < flights.size) {
            val f = flights[i]
            if (f.t0 < 0L) f.t0 = now
            val prev = f.t
            f.t = (now - f.t0) / 1e6f * speed
            when {
                f.failed -> if (f.t - f.failAt >= WordsBeats.FadeMs) { flights.removeAt(i); changed = true; continue }
                f.bindFailed -> { fail(f); changed = true }
                !f.ready -> {
                    if (tryReady(f)) changed = true
                    else if (f.t >= WordsBeats.ReadyTimeoutMs) { fail(f); changed = true }
                }
            }
            if (f.ready && !f.failed) {
                if (!track(f)) {
                    fail(f)
                    changed = true
                } else {
                    integrate(f, prev)
                    if (allLanded(f)) {
                        flights.removeAt(i)
                        changed = true
                        tick()
                        continue
                    }
                }
            }
            i++
        }
        if (flights.isEmpty()) claimed.clear()
        if (changed) handoffs++
        frame++
    }

    private fun fail(f: WordsFlight) {
        if (f.failed) return
        f.failed = true
        f.failAt = f.t
    }

    /** The bound row is composed, laid out and on screen: compute its glyph boxes and the stagger. */
    private fun tryReady(f: WordsFlight): Boolean {
        if (f.id < 0L) return false
        val s = findSlot(f) ?: return false
        val c = s.coords ?: return false
        if (!c.isAttached) return false
        val l = s.layout ?: return false
        if (l.layoutInput.text.text != f.text) { fail(f); return true }
        val b = c.boundsInWindow()
        if (b.width < 1f || b.height < 1f) { fail(f); return true }
        f.slot = s
        dest(f, l)
        f.ready = true
        f.readyAt = f.t
        val st = WordsBeats.stagger(f.n)
        for (k in 0 until f.n) {
            f.release[k] = f.t + k * st
            if (f.skip[k]) f.landed[k] = true
        }
        f.lastRelease = f.t + (f.n - 1) * st
        return true
    }

    private fun findSlot(f: WordsFlight): WordsSlot? {
        for (s in slots) if (s.id == f.id && s.scope === f.scope) return s
        return null
    }

    /** Glyph boxes in the row title's layout (index = saved text index). */
    private fun dest(f: WordsFlight, l: TextLayoutResult) {
        f.destLayout = l
        val lines = l.lineCount
        val last = lines - 1
        val visibleEnd = l.getLineEnd(last, visibleEnd = true)
        val rtlLast = l.getParagraphDirection(l.getLineStart(last)) == ResolvedTextDirection.Rtl
        val endX = if (rtlLast) l.getLineLeft(last) else l.getLineRight(last)
        val endBase = l.getLineBaseline(last)
        for (k in 0 until f.n) {
            val ds = f.srcStart[k] - f.lead
            val de = f.srcEnd[k] - f.lead
            if (!f.ink[k]) continue
            if (ds >= visibleEnd || de > l.layoutInput.text.length) {
                f.dHidden[k] = true
                f.dL[k] = endX
                f.dR[k] = endX + (f.sR[k] - f.sL[k])
                f.dBase[k] = endBase
                f.dTop[k] = l.getLineTop(last)
                f.dBot[k] = l.getLineBottom(last)
                // Not visible in the field either: nothing to show at any point.
                if (f.cutL[k] >= f.sR[k] - f.sL[k] || f.cutR[k] >= f.sR[k] - f.sL[k]) { f.skip[k] = true; f.landed[k] = true }
                continue
            }
            f.dHidden[k] = false
            if (!wlBox(l, ds, de, f.dL, f.dR, k)) { f.skip[k] = true; f.landed[k] = true; continue }
            val line = l.getLineForOffset(ds)
            f.dTop[k] = l.getLineTop(line) - if (line == 0) f.vPad else 0f
            f.dBot[k] = l.getLineBottom(line) + if (line == last) f.vPad else 0f
            f.dBase[k] = l.getLineBaseline(line)
        }
    }

    /** Live target of every glyph (window px); false = the row is gone or off screen. */
    private fun track(f: WordsFlight): Boolean {
        val s = f.slot ?: return false
        val c = s.coords ?: return false
        if (!c.isAttached || !slots.contains(s)) return false
        val l = s.layout ?: return false
        if (l !== f.destLayout) {
            if (l.layoutInput.text.text != f.text) return false
            dest(f, l)
        }
        f.destColor = s.color
        val b = c.boundsInWindow()
        if (b.width < 1f || b.height < 1f) return false
        val o = c.localToWindow(Offset.Zero)
        for (k in 0 until f.n) {
            f.tx[k] = o.x + f.dL[k]
            f.ty[k] = o.y + f.dBase[k]
        }
        return true
    }

    private fun integrate(f: WordsFlight, prev: Float) {
        val omega = 2f * PI.toFloat() / WordsBeats.ResponseMs
        val k = omega * omega
        val c = 2f * WordsBeats.Damping * omega
        for (g in 0 until f.n) {
            if (f.landed[g]) continue
            val rel = f.release[g]
            if (f.t <= rel) continue
            val from = max(prev, rel)
            val dt = f.t - from
            if (dt > 0f) {
                val steps = ceil(dt / WordsBeats.SubstepMs).toInt().coerceIn(1, 96)
                val h = dt / steps
                var x = f.x[g]; var y = f.y[g]; var vx = f.vx[g]; var vy = f.vy[g]
                val tx = f.tx[g]; val ty = f.ty[g]
                repeat(steps) {
                    vx += (-k * (x - tx) - c * vx) * h
                    vy += (-k * (y - ty) - c * vy) * h
                    x += vx * h
                    y += vy * h
                }
                f.x[g] = x; f.y[g] = y; f.vx[g] = vx; f.vy[g] = vy
            }
            val age = f.t - rel
            if (age >= WordsBeats.FlightMs) {
                val near = abs(f.x[g] - f.tx[g]) < WordsBeats.LandDistPx && abs(f.y[g] - f.ty[g]) < WordsBeats.LandDistPx &&
                    abs(f.vx[g]) + abs(f.vy[g]) < WordsBeats.LandSpeed
                if (near || f.dHidden[g] || age >= WordsBeats.ForceLandMs) f.landed[g] = true
            }
        }
    }

    private fun allLanded(f: WordsFlight): Boolean {
        for (g in 0 until f.n) if (!f.landed[g]) return false
        return true
    }

    /** A very soft landing tick (Sounds / Vibration settings apply through Mochi's feedback). */
    private fun tick() {
        val now = System.nanoTime()
        if (now - lastTickNs < 90_000_000L) return
        lastTickNs = now
        feedback?.perform(MochiSoundCue.SoftTick, scale = 0.35f)
    }

    // ---- drawing (overlay, draw phase) ---------------------------------------------------------------------------

    internal fun DrawScope.drawFlights() {
        for (f in flights) drawFlight(f)
    }

    private fun DrawScope.drawFlight(f: WordsFlight) {
        val fade = if (f.failed) 1f - wlSmooth(f.failAt, f.failAt + WordsBeats.FadeMs, f.t) else 1f
        if (fade <= 0f) return
        val clock = if (f.failed) f.failAt else f.t
        val lift = WordsBeats.LiftDp * density
        val dst = f.destLayout
        val dColor = f.destColor.wlOr(f.srcColor)
        for (g in 0 until f.n) {
            if (f.skip[g]) continue
            val w = f.sR[g] - f.sL[g]
            if (!f.ready || clock <= f.release[g]) {
                // Still in the field: exactly the field's pixels (its own layout, its clip).
                wlGlyph(
                    f.source, f.sL[g], f.sR[g], f.sBase, f.srcX + f.sL[g], f.srcY + f.sBase,
                    -(f.padL[g]) + f.cutL[g], w + f.padR[g] - f.cutR[g],
                    max(f.sTop - f.vPad, f.viewT) - f.sBase, min(f.sBot + f.vPad, f.viewB) - f.sBase,
                    1f, f.srcColor, fade,
                )
                continue
            }
            if (f.landed[g] && !f.failed && dst != null) {
                if (f.dHidden[g]) continue
                wlGlyph(
                    dst, f.dL[g], f.dR[g], f.dBase[g], f.tx[g], f.ty[g],
                    -f.padL[g], (f.dR[g] - f.dL[g]) + f.padR[g],
                    f.dTop[g] - f.dBase[g], f.dBot[g] - f.dBase[g], 1f, dColor, 1f,
                )
                continue
            }
            val age = clock - f.release[g]
            val u = (age / WordsBeats.FlightMs).coerceIn(0f, 1f)
            // Hop envelope: leaves and lands with zero extra speed (no kick at either end), peaks early (u ~ 0.37).
            val sb = sin(PI.toFloat() * u.toDouble().pow(0.7).toFloat())
            val bell = sb * sb
            val e = wlSmooth(0f, WordsBeats.RevealMs, age)
            val ax = f.x[g]
            val ay = f.y[g] - lift * bell
            val scale = 1f + WordsBeats.PeakScale * bell
            val color = if (dColor == f.srcColor) dColor else lerpColor(f.srcColor, dColor, wlSmooth(0f, 1f, u))
            var alpha = fade
            if (f.dHidden[g]) alpha *= 1f - wlSmooth(0.35f, 1f, u)
            if (alpha <= 0f) continue
            val cl = -f.padL[g] + f.cutL[g] * (1f - e)
            if (dst != null && u >= WordsBeats.SwitchU && !f.dHidden[g]) {
                val dw = f.dR[g] - f.dL[g]
                wlGlyph(
                    dst, f.dL[g], f.dR[g], f.dBase[g], ax, ay,
                    cl, dw + f.padR[g] - f.cutR[g] * (1f - e),
                    f.dTop[g] - f.dBase[g], f.dBot[g] - f.dBase[g], scale, color, alpha,
                )
            } else {
                val top = wlLerp(max(f.sTop - f.vPad, f.viewT), f.sTop - f.vPad, e)
                val bot = wlLerp(min(f.sBot + f.vPad, f.viewB), f.sBot + f.vPad, e)
                wlGlyph(
                    f.source, f.sL[g], f.sR[g], f.sBase, ax, ay,
                    cl, w + f.padR[g] - f.cutR[g] * (1f - e),
                    top - f.sBase, bot - f.sBase, scale, color, alpha,
                )
            }
        }
    }
}

/**
 * Draws one glyph of [layout]: the glyph whose box is [l]..[r] with baseline [base] (layout px) is placed with its
 * left-baseline at ([ax], [ay]) (overlay px), clipped to [cl]..[cr] x [ct]..[cb] relative to that anchor, scaled
 * about its centre.
 */
private fun DrawScope.wlGlyph(
    layout: TextLayoutResult, l: Float, r: Float, base: Float, ax: Float, ay: Float,
    cl: Float, cr: Float, ct: Float, cb: Float, scale: Float, color: Color, alpha: Float,
) {
    if (cr <= cl || cb <= ct) return
    val dx = ax - l
    val dy = ay - base
    withTransform({
        if (scale != 1f) scale(scale, scale, Offset(ax + (r - l) / 2f, ay + (ct + cb) / 2f))
        translate(dx, dy)
        clipRect(l + cl, base + ct, l + cr, base + cb)
    }) {
        drawText(layout, color = color, alpha = alpha)
    }
}

/** Union of the per-char boxes of [start, end) in [layout] into [outL] / [outR] at [i]; false = no width. */
private fun wlBox(layout: TextLayoutResult, start: Int, end: Int, outL: FloatArray, outR: FloatArray, i: Int): Boolean {
    val len = layout.layoutInput.text.length
    var lo = Float.POSITIVE_INFINITY
    var hi = Float.NEGATIVE_INFINITY
    var c = start
    while (c < end && c < len) {
        val r = layout.getBoundingBox(c)
        if (r.width > 0f) {
            if (r.left < lo) lo = r.left
            if (r.right > hi) hi = r.right
        }
        c++
    }
    if (hi <= lo) return false
    outL[i] = lo
    outR[i] = hi
    return true
}

private fun wlBlank(s: String, start: Int, end: Int): Boolean {
    if (start < 0 || end > s.length || start >= end) return true
    for (c in start until end) if (!s[c].isWhitespace()) return false
    return true
}

private fun Color.wlOr(other: Color): Color = if (this == Color.Unspecified) other else this

private fun wlLerp(a: Float, b: Float, t: Float) = a + (b - a) * t

private fun wlSmooth(e0: Float, e1: Float, x: Float): Float {
    if (e1 <= e0) return if (x >= e1) 1f else 0f
    val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** The flying glyphs: above the sheets (like the drop), below toasts. Takes no touches. */
@Composable
fun WordsLandOverlay(moment: WordsLandMoment) {
    val feedback = MochiTheme.feedback
    SideEffect { moment.feedback = feedback }
    LaunchedEffect(moment.generation) {
        while (moment.running) {
            withFrameNanos { now -> moment.onFrame(now) }
        }
    }
    Canvas(Modifier.fillMaxSize().onPlaced { moment.origin = it.positionInWindow() }) {
        @Suppress("UNUSED_VARIABLE") val fr = moment.frame
        if (!moment.running) return@Canvas
        translate(-moment.origin.x, -moment.origin.y) {
            with(moment) { drawFlights() }
        }
    }
}

/**
 * A subtask row's title: Mochi's own Text renderer (same layout, raster and colour as [ui.feice.mochi.basic.Text]),
 * exposing its layout and position to Words Land, and hidden while glyphs are flying into it.
 */
@Composable
internal fun WordsTitle(
    slot: WordsSlot,
    text: String,
    style: TextStyle,
    color: Color,
    maxLines: Int,
    modifier: Modifier = Modifier,
) {
    val moment = LocalWordsLand.current
    slot.color = color
    if (moment != null) {
        DisposableEffect(moment, slot) {
            moment.register(slot)
            onDispose { moment.unregister(slot) }
        }
    }
    val onLayout = remember(slot) { { r: TextLayoutResult -> slot.layout = r } }
    ui.feice.mochi.basic.MochiMeasuredText(
        text = text,
        modifier = modifier
            .onPlaced { slot.coords = it }
            .then(if (moment != null) Modifier.drawWithContent { if (moment.titleVisible(slot)) drawContent() } else Modifier),
        color = color,
        style = style,
        maxLines = maxLines,
        onTextLayout = onLayout,
    )
}

/** Remembers a [WordsSlot] for subtask [id] of [parentId] in the current list surface, or null with Words Land absent. */
@Composable
internal fun rememberWordsSlot(id: Long, parentId: Long): WordsSlot? {
    val moment = LocalWordsLand.current ?: return null
    val scope = LocalWordsScope.current
    return remember(moment, id, parentId, scope) { WordsSlot(id, parentId, scope) }
}
