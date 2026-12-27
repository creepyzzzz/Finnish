@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.finnish.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize
import com.finnish.app.ui.theme.LocalPageVeil
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CompletableDeferred
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.haptic.MochiFeedbackKind
import ui.feice.mochi.list.ListCardClip
import ui.feice.mochi.list.LocalListCardClip
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.theme.MochiTheme

/*
 * v0.43.0, creative moment "Fold away".
 *
 * Deleting a task or a list (the first trailing swipe action, Delete: a tap on its capsule, a full swipe, or the
 * accessibility action) on Today or in the day sheet: the row's block (the row, and a list's visible subtasks) folds
 * like paper. Its top half turns down on its midline in perspective (front face lit as it tilts up toward the light,
 * back face shaded until it lies flat), then the folded half compresses into a thin strip while the list closes the
 * gap on its own smooth curve. When the undo toast appears, the strip flies up to it on two springs (y quicker than x,
 * so the path bows) and slips behind it. Undo: the strip comes back out from behind the toast, flies to the restored
 * row's live slot (the list re-opens the gap as it unfolds) and unfolds into the real row; the row takes over in the
 * same frame the overlay stops drawing.
 *
 * Pixels: [Modifier.foldAway] records its block into a GraphicsLayer every time the block draws (a display list, no
 * bitmap) and draws that layer itself, so the overlay draws EXACTLY what the row shows, live, through the fold. While
 * a fold owns a block, the block keeps recording but does not draw (no double draw), and its height follows the fold.
 * After the row is deleted only the blank folded strip is drawn, so nothing needs the row's pixels any more.
 *
 * One clock: [FoldAwayMoment.frame] is bumped once per frame while a fold moves; the overlay reads it in its draw.
 * The block's height and visibility are per-block snapshot states, so only that block re-measures / redraws.
 * Base ms below are at Motion speed Normal (clock x Speed.factor). The toast's own motion is Mochi's and is modelled
 * here on the real clock (TopBannerEnterSpring, start scale / shift) to aim at where the toast really is.
 */

internal object FoldBeats {
    /** Top half turns 0 -> 180 degrees. */
    const val Flip = 260f
    /** The folded paper compresses into the strip. */
    const val CompressAt = 140f
    const val Compress = 180f
    /** The gap is closed (block height 0) and the strip rests on the seam. */
    const val End = 360f
    /** Strip in flight to the toast; tucked by then at the latest. */
    const val ToToastMax = 900f
    /** Strip width eases to the toast's over this much of the flight. */
    const val Narrow = 300f
    /** Undo: no restored row composed by then = the strip fades instead. */
    const val ClaimMax = 700f
    /** Undo: unfold starts by then at the latest (strip snapped onto the slot). */
    const val ReturnMax = 560f
    const val ReturnMin = 160f
    const val Fade = 140f
    /** Real ms a folded strip waits for its toast (Room + the event) before it just fades. */
    const val WaitMaxMs = 1500L
    /** Real ms the row's delete waits for the gap to close at most (safety; normally End / speed). */
    const val CollapseTimeoutMs = 1500L
}

/** Which surface a block belongs to (Today = 0, the day sheet = 1): Undo returns to a row of the same surface. */
val LocalFoldSurface = staticCompositionLocalOf { 0 }

val LocalFoldAway = staticCompositionLocalOf<FoldAwayMoment?> { null }

internal enum class FoldPhase { Folding, Waiting, ToToast, Tucked, Returning, Unfolding, Fading, Done }

internal class Fold(val key: Long, val surface: Int) {
    var phase = FoldPhase.Folding
    /** The block drawn and driven: the deleted row while folding, the restored row once claimed on Undo. */
    var node: FoldSourceNode? = null
    /** Base ms in the current phase. */
    var t = 0f
    var startNanos = 0L
    /** Block geometry, window px (kept from the last frame the block was attached). */
    var left = 0f
    var top = 0f
    var w = 0f
    var h = 0f
    var paper: Path? = null
    /** Strip centre, velocity (px / s) and width. */
    var x = 0f
    var y = 0f
    var vx = 0f
    var vy = 0f
    var sw = 0f
    var sw0 = 0f
    var alpha = 1f
    /** Another delete took over before this one's toast: fade when folded. */
    var orphan = false
    // The undo toast this strip lives in.
    var toast: Any? = null
    var toastW = 0f
    var toastH = 0f
    var toastNanos = 0L
    var toastFresh = true
    val collapsed = CompletableDeferred<Unit>()
}

@Stable
class FoldAwayMoment {
    /** Settings > Effects > Fold Away, and not Reduce Motion (NeetApp keeps it current). Read by every block's draw. */
    var enabled by mutableStateOf(true)
    var speed = 1f

    /** Bumped every frame while a fold moves; read it in the draw phase only. */
    internal var frame by mutableLongStateOf(0L)
        private set
    internal var generation by mutableIntStateOf(0)
        private set
    internal var looping = false

    internal val folds = ArrayList<Fold>(4)
    private val sources = ArrayList<FoldSourceNode>(24)
    private var latest: Fold? = null
    private var lastNanos = -1L

    // Kept current by the overlay.
    internal var density = 1f
    internal var origin = Offset.Zero
    internal var overlayW = 0f
    internal var statusTop = 0f
    internal var measurer: TextMeasurer? = null
    internal var toastStyle: TextStyle = TextStyle.Default

    internal val running: Boolean
        get() {
            for (f in folds) if (f.phase != FoldPhase.Tucked) return true
            return false
        }

    // ---- blocks ----------------------------------------------------------------------------------------------

    internal fun attach(n: FoldSourceNode) {
        sources += n
        // Undo: the restored row (same id, same surface) composes hidden with no height and opens as it unfolds.
        for (f in folds) {
            if (f.phase == FoldPhase.Returning && f.node == null && f.key == n.key && f.surface == n.surface && n.owner == null) {
                f.node = n
                n.own(f, fraction = 0f)
                return
            }
        }
    }

    internal fun detach(n: FoldSourceNode) {
        sources.remove(n)
        for (f in folds) if (f.node === n) f.node = null
    }

    /**
     * The row's Delete was pressed: starts folding the block of [key] on [surface]. Null = no fold (the setting is
     * off, the block is not composed, laid out, on screen or recorded yet): the caller deletes as before.
     */
    internal fun begin(key: Long, surface: Int): Fold? {
        if (!enabled) return null
        var n: FoldSourceNode? = null
        for (s in sources) if (s.key == key && s.surface == surface && s.owner == null) { n = s; break }
        val node = n ?: return null
        if (!node.recorded || node.fullW <= 0 || node.fullH <= 0) return null
        val c = node.coords?.takeIf { it.isAttached } ?: return null
        val p = c.positionInWindow()
        val fold = Fold(key, surface)
        fold.left = p.x; fold.top = p.y; fold.w = node.fullW.toFloat(); fold.h = node.fullH.toFloat()
        fold.paper = node.paperPath()
        fold.node = node
        fold.x = p.x + fold.w / 2f; fold.y = p.y; fold.sw = fold.w
        latest?.let { if (it.phase == FoldPhase.Folding || it.phase == FoldPhase.Waiting) it.orphan = true }
        latest = fold
        folds += fold
        node.own(fold, fraction = 1f)
        kick()
        return fold
    }

    /**
     * The delete of [key] reached the screen ([TodayEvent.Deleted]). If the latest fold is that row's, shows the undo
     * toast it flies into and returns true; false = show the plain toast as before (and an older fold just fades).
     */
    internal fun showUndo(key: Long, toast: MochiToastState, title: String, restore: () -> Unit): Boolean {
        val fold = latest?.takeIf { it.key == key && (it.phase == FoldPhase.Folding || it.phase == FoldPhase.Waiting) && !it.orphan }
        if (fold == null) {
            for (f in folds) if (f.key == key && (f.phase == FoldPhase.Folding || f.phase == FoldPhase.Waiting)) f.orphan = true
            return false
        }
        val fresh = toast.current == null
        val data = toast.showUndo(title, actionLabel = "Undo", feedback = MochiFeedbackKind.None) {
            unfold(fold)
            restore()
        } ?: return false
        measureToast(fold, title)
        fold.toast = data
        fold.toastFresh = fresh
        fold.toastNanos = System.nanoTime()
        if (fold.phase == FoldPhase.Waiting) enter(fold, FoldPhase.ToToast)
        kick()
        return true
    }

    private fun unfold(f: Fold) {
        if (f.phase != FoldPhase.ToToast && f.phase != FoldPhase.Tucked) return
        if (f.phase == FoldPhase.Tucked) {
            // Out from behind the toast at rest.
            f.x = origin.x + overlayW / 2f
            f.y = toastCy(f, Long.MAX_VALUE)
            f.vx = 0f; f.vy = 0f
            f.sw = f.toastW * StripInToast
        }
        f.toast = null
        // The deleted row's node is gone (or pooled for reuse): the restored row's node is claimed in [attach].
        f.node?.release(f)
        f.node = null
        enter(f, FoldPhase.Returning)
        kick()
    }

    internal fun toastChanged(current: Any?) {
        for (f in folds) {
            if (f.toast == null || f.toast === current) continue
            when (f.phase) {
                FoldPhase.ToToast -> { f.toast = null; enter(f, FoldPhase.Fading) }
                FoldPhase.Tucked -> { f.toast = null; finish(f) }
                else -> Unit
            }
        }
        kick()
    }

    private fun enter(f: Fold, p: FoldPhase) {
        f.phase = p
        f.t = 0f
        f.sw0 = f.sw
        f.startNanos = System.nanoTime()
    }

    private fun kick() {
        frame++
        if (!looping && running) generation++
    }

    /** Ends [f]: its block (if it still shows this key) is visible again at full height. */
    private fun finish(f: Fold) {
        f.phase = FoldPhase.Done
        f.node?.release(f)
        f.node = null
        f.collapsed.complete(Unit)
    }

    internal fun releaseAll() {
        for (f in folds) finish(f)
        folds.clear()
        latest = null
    }

    // ---- frame -----------------------------------------------------------------------------------------------

    internal fun loopStarted() { lastNanos = -1L }

    internal fun onFrame(now: Long) {
        val dtMs = if (lastNanos < 0L) 0f else ((now - lastNanos) / 1e6f).coerceAtMost(48f)
        lastNanos = now
        val step = dtMs * speed
        var i = 0
        while (i < folds.size) {
            val f = folds[i]
            f.t += step
            when (f.phase) {
                FoldPhase.Folding -> {
                    track(f)
                    geometry(f.t, f.h)
                    f.node?.fraction = slotH / f.h
                    f.x = f.left + f.w / 2f
                    f.y = f.top + slotH / 2f
                    if (f.t >= FoldBeats.End) {
                        f.node?.fraction = 0f
                        f.collapsed.complete(Unit)
                        f.sw = f.w
                        enter(f, if (f.orphan) FoldPhase.Fading else if (f.toast != null) FoldPhase.ToToast else FoldPhase.Waiting)
                    }
                }
                FoldPhase.Waiting -> {
                    track(f)
                    f.x = f.left + f.w / 2f; f.y = f.top
                    if (f.orphan || (now - f.startNanos) / 1_000_000L > FoldBeats.WaitMaxMs) enter(f, FoldPhase.Fading)
                }
                FoldPhase.ToToast -> {
                    val tx = origin.x + overlayW / 2f
                    val ty = toastCy(f, now)
                    spring(f, tx, ty, step)
                    val p = presence(f, now)
                    val tw = f.toastW * mix(StartScaleX, 1f, p) * StripInToast
                    f.sw = mix(f.sw0, tw, easeInOut(f.t / FoldBeats.Narrow))
                    val d = abs(f.y - ty) / (f.toastH * mix(StartScaleY, 1f, p) / 2f)
                    f.alpha = smooth(0.15f, 0.95f, d)
                    if (d < 0.15f || f.t >= FoldBeats.ToToastMax) { f.alpha = 0f; enter(f, FoldPhase.Tucked) }
                }
                FoldPhase.Tucked -> Unit
                FoldPhase.Returning -> {
                    val n = f.node?.takeIf { it.key == f.key }
                    val c = n?.coords?.takeIf { it.isAttached }
                    var tw = f.w
                    if (n != null && c != null && n.fullW > 0) {
                        val p = c.positionInWindow()
                        f.left = p.x; f.top = p.y; f.w = n.fullW.toFloat(); f.h = n.fullH.toFloat()
                        tw = f.w
                    }
                    val tx = f.left + f.w / 2f
                    val ty = f.top
                    spring(f, tx, ty, step)
                    f.sw = mix(f.sw0, tw, easeInOut(f.t / FoldBeats.Narrow))
                    val toastY = toastCy(f, Long.MAX_VALUE)
                    f.alpha = smooth(0.15f, 0.95f, abs(f.y - toastY) / (max(f.toastH, 1f) / 2f))
                    val dist = hypot(f.x - tx, f.y - ty)
                    when {
                        n != null && c != null && f.h > 0f && (dist < 1.5f * density && f.t >= FoldBeats.ReturnMin || f.t >= FoldBeats.ReturnMax) -> {
                            f.x = tx; f.y = ty; f.vx = 0f; f.vy = 0f; f.alpha = 1f
                            f.paper = n.paperPath()
                            enter(f, FoldPhase.Unfolding)
                        }
                        // No restored row of this surface on screen (another tab, the sheet closed, scrolled away).
                        (n == null || c == null) && f.t >= FoldBeats.ClaimMax -> enter(f, FoldPhase.Fading)
                    }
                }
                FoldPhase.Unfolding -> {
                    val n = f.node?.takeIf { it.key == f.key }
                    if (n == null) {
                        enter(f, FoldPhase.Fading)
                    } else {
                        track(f)
                        val tf = (FoldBeats.End - f.t).coerceAtLeast(0f)
                        geometry(tf, f.h)
                        n.fraction = slotH / f.h
                        f.x = f.left + f.w / 2f
                        f.y = f.top + slotH / 2f
                        // Hand-off: the row draws itself in the same frame the overlay stops.
                        if (f.t >= FoldBeats.End) finish(f)
                    }
                }
                FoldPhase.Fading -> {
                    track(f)
                    if (f.t >= FoldBeats.Fade) finish(f)
                }
                FoldPhase.Done -> Unit
            }
            if (f.phase == FoldPhase.Done) {
                folds.removeAt(i)
                if (latest === f) latest = null
                continue
            }
            i++
        }
        frame++
    }

    /** Follows the block while it is attached (the list may scroll); keeps the last place once it is gone. */
    private fun track(f: Fold) {
        val n = f.node ?: return
        if (n.key != f.key) return
        val c = n.coords?.takeIf { it.isAttached } ?: return
        val p = c.positionInWindow()
        f.left = p.x; f.top = p.y
        if (n.fullW > 0) { f.w = n.fullW.toFloat(); f.h = n.fullH.toFloat() }
    }

    /** Two springs (x slower than y, so the path bows), semi-implicit Euler in 2 ms sub-steps of the motion clock. */
    private fun spring(f: Fold, tx: Float, ty: Float, stepMs: Float) {
        var left = stepMs
        while (left > 0f) {
            val dt = min(left, 2f) / 1000f
            f.vy += (YK * (ty - f.y) - YC * f.vy) * dt
            f.vx += (XK * (tx - f.x) - XC * f.vx) * dt
            f.y += f.vy * dt
            f.x += f.vx * dt
            left -= 2f
        }
    }

    // ---- the toast (Mochi's MochiToastHost, modelled) ----------------------------------------------------------

    private fun measureToast(f: Fold, title: String) {
        val d = density
        val m = measurer
        val titleW: Float
        val undoW: Float
        val lineH: Float
        if (m != null) {
            val tl = m.measure(title, toastStyle, maxLines = 1)
            val ul = m.measure("Undo", toastStyle, maxLines = 1)
            titleW = tl.size.width.toFloat(); undoW = ul.size.width.toFloat()
            lineH = max(tl.size.height, ul.size.height).toFloat()
        } else {
            titleW = 110f * d; undoW = 40f * d; lineH = 20f * d
        }
        val inner = max(28f * d, lineH)
        f.toastH = inner + 20f * d
        f.toastW = min(10f * d + inner + 12f * d + titleW + 16f * d + undoW + 20f * d, min(360f * d, overlayW - 32f * d))
    }

    /** The toast's entrance (0..1, overshooting a little): Mochi's TopBannerEnterSpring step response, real time. */
    private fun presence(f: Fold, now: Long): Float {
        if (!f.toastFresh || now == Long.MAX_VALUE) return 1f
        val s = (now - f.toastNanos) / 1e9f - ToastSettleS
        if (s <= 0f) return 0f
        val z = EnterDamping
        val w = (2f * PI.toFloat()) / EnterResponse
        val wd = w * sqrt(1f - z * z)
        return 1f - exp(-z * w * s) * (cos(wd * s) + z * w / wd * sin(wd * s))
    }

    /** The toast's centre y in window px at [now] (Long.MAX_VALUE = at rest). */
    internal fun toastCy(f: Fold, now: Long): Float {
        val inset = statusTop + 8f * density
        val rest = inset + f.toastH / 2f
        val p = presence(f, now)
        val shift = -(inset + 0.5f * f.toastH * (1f + StartScaleY))
        return rest + shift * (1f - p)
    }

    // ---- fold geometry (shared by the overlay and the block's height) -----------------------------------------

    /** Outputs of [geometry]. */
    internal var flip = 0f
    internal var squeeze = 0f
    internal var footprint = 0f
    internal var slotH = 0f
    internal var scaleY = 1f

    /** Fold state at fold time [t] (base ms) for a block [h] tall. */
    internal fun geometry(t: Float, h: Float) {
        flip = easeInOut(t / FoldBeats.Flip)
        val c = cos(PI.toFloat() * flip)
        footprint = if (flip <= 0.5f) h / 2f + h / 2f * c else h / 2f
        squeeze = easeInOut((t - FoldBeats.CompressAt) / FoldBeats.Compress)
        slotH = h * (1f - easeInOut(t / FoldBeats.End))
        val strip = StripDp * density
        scaleY = mix(1f, (strip / footprint).coerceAtMost(1f), squeeze)
    }

    internal companion object {
        const val StripDp = 4.5f
        /** Strip width inside the toast, of the toast's width. */
        const val StripInToast = 0.72f
        // Mochi: TopBannerEnterSpring = responseSpring(0.57, 0.64), start scale (0.42, 1.82), awaitFrameSettle.
        const val EnterResponse = 0.57f
        const val EnterDamping = 0.64f
        const val StartScaleX = 0.42f
        const val StartScaleY = 1.82f
        const val ToastSettleS = 0.03f
        // Flight springs (per s^2, per s): y response 0.30 s / damping 0.86, x 0.38 s / 0.9.
        val YK = (2f * PI.toFloat() / 0.30f).let { it * it }
        val YC = 2f * 0.86f * (2f * PI.toFloat() / 0.30f)
        val XK = (2f * PI.toFloat() / 0.38f).let { it * it }
        val XC = 2f * 0.9f * (2f * PI.toFloat() / 0.38f)
    }
}

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

/** Cubic ease in-out on a clamped t. */
private fun easeInOut(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).let { it * it * it } / 2f
}

private fun smooth(e0: Float, e1: Float, x: Float): Float {
    val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

// ---- the block ---------------------------------------------------------------------------------------------------

/**
 * A task's or list's whole block on Today / in the day sheet ([key] = its task id). Records its pixels for the fold,
 * and follows the fold that owns it (hidden, height x fraction). Put it outermost on the block, inside any reorder.
 */
@Composable
fun Modifier.foldAway(key: Long): Modifier {
    val moment = LocalFoldAway.current ?: return this
    return this then FoldSourceElement(moment, key, LocalFoldSurface.current, LocalCardClip.current, LocalListCardClip.current)
}

private data class FoldSourceElement(
    val moment: FoldAwayMoment,
    val key: Long,
    val surface: Int,
    val card: CardClip?,
    /** Mochi's ListCardClip (internal type, kept untyped here). */
    val listClip: Any?,
) : ModifierNodeElement<FoldSourceNode>() {
    override fun create() = FoldSourceNode(moment, key, surface, card, listClip)

    override fun update(node: FoldSourceNode) = node.update(moment, key, surface, card, listClip)

    override fun InspectorInfo.inspectableProperties() {
        name = "foldAway"
    }
}

internal class FoldSourceNode(
    var moment: FoldAwayMoment,
    var key: Long,
    var surface: Int,
    private var card: CardClip?,
    private var listClip: Any?,
) : Modifier.Node(), LayoutModifierNode, DrawModifierNode, LayoutAwareModifierNode {
    var layer: GraphicsLayer? = null
        private set
    private var graphics: GraphicsContext? = null
    var recorded = false
        private set
    var coords: LayoutCoordinates? = null
        private set
    var fullW = 0
        private set
    var fullH = 0
        private set
    /** Height fraction and visibility while a fold owns this block (per-block states: only this block reacts). */
    var fraction by mutableFloatStateOf(1f)
    private var hidden by mutableStateOf(false)
    var owner: Fold? = null
        private set
    private var holdsCard = false
    private var scope: ContentDrawScope? = null
    private val recordBlock: DrawScope.() -> Unit = { scope?.drawContent() }

    fun update(moment: FoldAwayMoment, key: Long, surface: Int, card: CardClip?, listClip: Any?) {
        this.card = card
        if (listClip !== this.listClip && holdsCard) {
            (this.listClip as? ListCardClip)?.let { it.heightAnimations-- }
            (listClip as? ListCardClip)?.let { it.heightAnimations++ }
        }
        this.listClip = listClip
        if (moment === this.moment && key == this.key && surface == this.surface) return
        if (isAttached) this.moment.detach(this)
        owner?.let { release(it) }
        this.moment = moment; this.key = key; this.surface = surface
        recorded = false
        if (isAttached) moment.attach(this)
    }

    override fun onAttach() {
        moment.attach(this)
    }

    override fun onDetach() {
        moment.detach(this)
        owner = null
        if (holdsCard) { (listClip as? ListCardClip)?.let { it.heightAnimations-- }; holdsCard = false }
        hidden = false
        fraction = 1f
        layer?.let { graphics?.releaseGraphicsLayer(it) }
        layer = null
        recorded = false
        coords = null
    }

    override fun onReset() {
        owner?.let { release(it) }
        recorded = false
    }

    fun own(f: Fold, fraction: Float) {
        owner = f
        this.fraction = fraction
        hidden = true
        // The card follows this block's height frame by frame (no height animation of its own meanwhile).
        if (!holdsCard) { (listClip as? ListCardClip)?.let { it.heightAnimations++ }; holdsCard = true }
    }

    fun release(f: Fold) {
        if (owner !== f) return
        owner = null
        hidden = false
        fraction = 1f
        if (holdsCard) { (listClip as? ListCardClip)?.let { it.heightAnimations-- }; holdsCard = false }
    }

    /** The paper's outline in block px: the card's own shape (rounded where the card is), cut to this block. */
    fun paperPath(): Path {
        val w = fullW.toFloat()
        val h = fullH.toFloat()
        val rect = Path().apply { addRect(Rect(0f, 0f, w, h)) }
        val c = card ?: return rect
        val cc = c.coords?.takeIf { it.isAttached } ?: return rect
        val own = coords?.takeIf { it.isAttached } ?: return rect
        val outline = c.shape.createOutline(cc.size.toSize(), LayoutDirection.Ltr, androidx.compose.ui.unit.Density(moment.density))
        val shape = Path().apply { addOutline(outline) }
        shape.translate(own.localPositionOf(cc, Offset.Zero))
        return Path().apply { op(rect, shape, PathOperation.Intersect) }
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val p = measurable.measure(constraints)
        fullW = p.width
        fullH = p.height
        val f = fraction
        val h = if (f >= 1f) p.height else (p.height * f.coerceAtLeast(0f)).roundToInt()
        return layout(p.width, h) { p.place(0, 0) }
    }

    override fun onPlaced(coordinates: LayoutCoordinates) {
        coords = coordinates
    }

    override fun ContentDrawScope.draw() {
        if (!moment.enabled && owner == null) {
            drawContent()
            return
        }
        val l = layer ?: requireGraphicsContext().let { g ->
            graphics = g
            g.createGraphicsLayer().also { layer = it }
        }
        scope = this
        l.record(IntSize(fullW, fullH), recordBlock)
        scope = null
        recorded = true
        if (!hidden) drawLayer(l)
    }
}

// ---- the overlay -------------------------------------------------------------------------------------------------

/**
 * The folding paper and the strip (window coordinates, no touches). Put it with the drop: above the lists and both
 * sheets, below the toast host (Mochi's toast is a window overlay, so the strip slips behind it).
 */
@Composable
fun FoldAwayOverlay(moment: FoldAwayMoment, toast: MochiToastState) {
    val density = LocalDensity.current
    val veil = LocalPageVeil.current
    val card = MochiListDefaults.colors().container
    val ink = MochiTheme.colorScheme.onSurface
    val dark = MochiTheme.colorScheme.isDark
    val paper = card.compositeOver(veil)
    val back = lerpColor(paper, ink, 0.035f)
    val hair = ink.copy(alpha = if (dark) 0.16f else 0.10f)
    val statusTop = WindowInsets.statusBars.getTop(density)
    val measurer = rememberTextMeasurer(cacheSize = 4)
    val labelLarge = MochiTheme.textStyles.labelLarge
    val style = remember(labelLarge) { labelLarge.copy(fontWeight = FontWeight.SemiBold) }
    SideEffect {
        moment.density = density.density
        moment.statusTop = statusTop.toFloat()
        moment.measurer = measurer
        moment.toastStyle = style
    }
    LaunchedEffect(moment.generation) {
        if (!moment.running) return@LaunchedEffect
        moment.looping = true
        moment.loopStarted()
        try {
            while (moment.running) withFrameNanos { moment.onFrame(it) }
        } finally {
            moment.looping = false
        }
    }
    LaunchedEffect(moment, toast) { snapshotFlow { toast.current }.collect { moment.toastChanged(it) } }
    DisposableEffect(moment) { onDispose { moment.releaseAll() } }
    val g = remember { FoldPaint() }
    Canvas(
        Modifier.fillMaxSize().onPlaced {
            moment.origin = it.positionInWindow()
            moment.overlayW = it.size.width.toFloat()
        },
    ) {
        @Suppress("UNUSED_VARIABLE") val f = moment.frame
        if (moment.folds.isEmpty()) return@Canvas
        translate(-moment.origin.x, -moment.origin.y) {
            for (fold in moment.folds) drawFold(moment, fold, g, paper, back, hair, dark)
        }
    }
}

/** Scratch for the perspective half (allocated once per overlay). */
private class FoldPaint {
    val matrix = android.graphics.Matrix()
    val src = FloatArray(8)
    val dst = FloatArray(8)
}

private fun DrawScope.drawFold(m: FoldAwayMoment, f: Fold, g: FoldPaint, paper: Color, back: Color, hair: Color, dark: Boolean) {
    when (f.phase) {
        FoldPhase.Folding, FoldPhase.Unfolding -> {
            val t = if (f.phase == FoldPhase.Folding) f.t else (FoldBeats.End - f.t).coerceAtLeast(0f)
            drawPaper(m, f, t, g, paper, back, dark)
        }
        FoldPhase.Waiting, FoldPhase.ToToast, FoldPhase.Returning -> drawStrip(m, f, f.alpha, back, hair)
        FoldPhase.Fading -> {
            val a = 1f - easeInOut(f.t / FoldBeats.Fade)
            drawStrip(m, f, a * f.alpha, back, hair)
        }
        FoldPhase.Tucked, FoldPhase.Done -> Unit
    }
}

private fun DrawScope.drawStrip(m: FoldAwayMoment, f: Fold, alpha: Float, back: Color, hair: Color) {
    if (alpha <= 0.004f) return
    val sh = FoldAwayMoment.StripDp * m.density
    val tl = Offset(f.x - f.sw / 2f, f.y - sh / 2f)
    val sz = Size(f.sw, sh)
    val r = CornerRadius(sh / 2f)
    drawRoundRect(back, tl, sz, r, alpha = alpha)
    drawRoundRect(hair, tl, sz, r, alpha = alpha, style = Stroke(width = 1f))
}

/**
 * The paper at fold time [t]: the block's lower half lies flat; its upper half turns on the midline toward the
 * viewer (perspective from the hinge), its front lit as it tilts up, its back shaded until it lies flat; then the
 * folded paper squeezes into the strip around the slot's centre.
 */
private fun DrawScope.drawPaper(m: FoldAwayMoment, f: Fold, t: Float, g: FoldPaint, paper: Color, back: Color, dark: Boolean) {
    val w = f.w
    val h = f.h
    if (w <= 0f || h <= 0f) return
    m.geometry(t, h)
    val half = h / 2f
    val theta = PI.toFloat() * m.flip
    val c = cos(theta)
    val s = sin(theta)
    val centre = f.top + m.slotH / 2f
    val top = centre - m.footprint / 2f
    val hinge = if (m.flip <= 0.5f) top + half * c else top
    val layer = f.node?.takeIf { it.key == f.key && it.recorded }?.layer
    val path = f.paper
    val sy = m.scaleY
    withTransform({ scale(1f, sy, Offset(f.left + w / 2f, centre)) }) {
        // Lower half: flat; shaded where the upper half casts onto it.
        translate(f.left, hinge - half) {
            clipRect(0f, half, w, h) {
                if (path != null) drawPath(path, paper) else drawRect(paper, Offset.Zero, Size(w, h))
                if (layer != null) drawLayer(layer)
                if (s > 0f) drawRect(Color.Black, Offset(0f, half), Size(w, half), alpha = (if (dark) 0.22f else 0.10f) * s)
            }
        }
        // Upper half, through a perspective map from its flat rect to the turned quad.
        if (abs(c) > 0.015f) {
            val d = 3.2f * h
            val z = half * s
            val k = d / (d - z)
            val cx = f.left + w / 2f
            val yo = hinge + (-half * c) * k
            g.src[0] = 0f; g.src[1] = 0f; g.src[2] = w; g.src[3] = 0f
            g.src[4] = w; g.src[5] = half; g.src[6] = 0f; g.src[7] = half
            g.dst[0] = cx + (f.left - cx) * k; g.dst[1] = yo
            g.dst[2] = cx + (f.left + w - cx) * k; g.dst[3] = yo
            g.dst[4] = f.left + w; g.dst[5] = hinge
            g.dst[6] = f.left; g.dst[7] = hinge
            if (g.matrix.setPolyToPoly(g.src, 0, g.dst, 0, 4)) {
                drawIntoCanvas { canvas ->
                    val nc = canvas.nativeCanvas
                    nc.save()
                    nc.concat(g.matrix)
                    clipRect(0f, 0f, w, half) {
                        if (c > 0f) {
                            // Front, tilting up toward the light.
                            if (path != null) drawPath(path, paper) else drawRect(paper, Offset.Zero, Size(w, half))
                            if (layer != null) drawLayer(layer)
                            drawRect(Color.White, Offset.Zero, Size(w, half), alpha = (if (dark) 0.05f else 0.12f) * s)
                        } else {
                            // Back of the paper, in shadow until it lies flat.
                            if (path != null) drawPath(path, back) else drawRect(back, Offset.Zero, Size(w, half))
                            drawRect(Color.Black, Offset.Zero, Size(w, half), alpha = (if (dark) 0.28f else 0.16f) * s)
                        }
                    }
                    nc.restore()
                }
            }
        }
    }
}
