@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.finnish.app.ui.components.paperplane

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas as NativeCanvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import android.util.Log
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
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
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize
import com.finnish.app.ui.components.CardClip
import com.finnish.app.ui.components.LocalCardClip
import com.finnish.app.ui.components.showUndo
import com.finnish.app.ui.theme.LocalPageVeil
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.haptic.MochiFeedback
import ui.feice.mochi.haptic.MochiFeedbackKind
import ui.feice.mochi.list.ListCardClip
import ui.feice.mochi.list.LocalListCardClip
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.sound.MochiSoundCue
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.feedback

/*
 * v0.44.0, Tariq's idea "Paper Plane Delete" (replaces v0.43.0 Fold Away).
 *
 * Swipe-deleting a task, a list or a subtask on Today or in the day sheet: the row's own pixels lift off the list as
 * a sheet of paper (its margins unfold from behind it, a soft shadow grows under it) while the list closes the gap;
 * a glass recycle bin springs in at the top; the sheet folds into a classic dart crease by crease (rigid panels in
 * perspective, lit per face from one light, the back of the paper a little darker); the dart is thrown at the bin,
 * crumples into a ball mid-flight, drops in, bounces and settles; the bin then shrinks into the ring end of Mochi's
 * undo toast. Undo runs it backwards: the bin comes out of the toast, the ball pops out, uncrumples into the dart,
 * flies home, is caught, unfolds and becomes the row again (the real row takes over in the frame the overlay stops).
 *
 * Files: PaperMath (math), PaperFold (sheet + creases), PaperSim (physics + timeline), PaperCrumple (mesh),
 * GlassBin (the bin), this file (Compose: the row source, the page backdrop, the moment, the overlay + drawing).
 * Decisions and research: project workspace work/paper-plane-notes.md.
 *
 * Never silent: every reason a delete does NOT get the plane is logged (logcat tag "PaperPlane"), and a missing
 * snapshot is never a reason (the paper then carries the title drawn as text). The only switches are the app's own:
 * Settings > Paper Plane and Reduce Motion (the system animator scale is NOT consulted: the clock here is the frame
 * clock, and v0.43.0's Fold Away was silently disabled when Mochi's reduce-motion followed it).
 */

internal const val TAG = "PaperPlane"

/** Which surface a block belongs to (Today = 0, the day sheet = 1): Undo returns to a row of the same surface. */
val LocalPaperSurface = staticCompositionLocalOf { 0 }

val LocalPaperPlane = staticCompositionLocalOf<PaperPlaneMoment?> { null }

/** One delete in progress, handed to the swipe row: it runs the real delete once [collapsed] completes. */
class PaperPlane internal constructor(
    internal val key: Long,
    internal val surface: Int,
    internal val title: String,
    internal val sim: PlaneSim,
    internal val model: FoldModel,
) {
    /** The list's gap is closed and the row's pixels are captured: delete it now. */
    val collapsed = CompletableDeferred<Unit>()
    internal var node: PaperSourceNode? = null
    internal var atRest = false
    internal var snapshotStarted = false
    internal var snapshotDone = false
    /** The sheet texture: paper + grain + the row's pixels in the band (sheet px x [texScale]). */
    internal var sheet: Bitmap? = null
    internal var texScale = 1f
    internal var art: PlaneArt? = null
    // Toast.
    internal var pendingTitle: String? = null
    internal var pendingRestore: (() -> Unit)? = null
    internal var toastData: Any? = null
    internal var toastNanos = 0L
    internal var toastFresh = true
    internal var toastW = 0f
    internal var toastH = 0f
    internal var wantToastAt = -1L
    internal var undone = false
    /** Undo's restore, run when the plane is caught at its slot (so the list does not open a gap during the flight). */
    internal var restoreOnCatch: (() -> Unit)? = null
    internal var undoNanos = 0L
    internal var landTicked = false

    /** The swipe row's content has slid home (so the snapshot shows the row at rest). */
    fun rowAtRest() {
        atRest = true
    }
}

@Stable
class PaperPlaneMoment {
    /** Settings > Paper Plane and not Reduce Motion (NeetApp keeps it current). */
    var enabled by mutableStateOf(true)
    var speed = 1f
    /** v0.44.1 Paper Plane speed (1 = Normal): real-clock waits around the effect (toast, safeties) stretch by it. */
    var slow = 1f
    /** v0.44.2: the whole effect's length on the real clock vs the sim's base timeline (Normal plays 1.3x slower). */
    val stretch: Float get() = slow * NormalStretch

    companion object {
        /** v0.44.2: Normal plays the sim 1.3x slower (time scaled, so the physics looks the same); with the jerk-limited hand-offs the delete runs ~1.35x longer than v0.44.1. */
        const val NormalStretch = 1.3f
    }

    internal var frame by mutableLongStateOf(0L)
        private set
    internal var generation by mutableIntStateOf(0)
        private set
    internal var looping = false

    internal val planes = ArrayList<PaperPlane>(4)
    private val sources = ArrayList<PaperSourceNode>(32)
    internal var bin: BinSim? = null
    internal var binArt: GlassBinPainter? = null
    private var lastNanos = -1L
    private var acc = 0f
    internal var alpha = 1f
    private var seed = (System.nanoTime() and 0x7fffffff).toInt()

    // Kept current by the overlay.
    internal var density = 1f
    internal var origin = Offset.Zero
    internal var overlayW = 0f
    internal var overlayH = 0f
    internal var statusTop = 0f
    internal var measurer: TextMeasurer? = null
    internal var toastStyle: TextStyle = TextStyle.Default
    internal var feedback: MochiFeedback? = null
    internal var scope: CoroutineScope? = null
    internal var paper = Color.White
    internal var ink = Color.Black
    internal var dark = false
    /** The page behind the overlay, recorded by [paperBackdrop] while a bin is up (glass refraction). */
    internal var backdrop: GraphicsLayer? = null
    private var lastTick = 0L

    internal val running: Boolean
        get() = planes.isNotEmpty() || bin?.visible == true

    /** The bin needs the page behind it (the backdrop source records only then). */
    internal var wantsBackdrop by mutableStateOf(false)

    // ---- sources ---------------------------------------------------------------------------------------------

    internal fun attach(n: PaperSourceNode) {
        sources += n
        // Undo: the restored row (same id, same surface) composes hidden with no height; it opens as the paper lands.
        for (p in planes) {
            if (p.undone && p.node == null && p.key == n.key && p.surface == n.surface && n.owner == null) {
                p.node = n
                n.own(p, fraction = 0f)
                p.sim.targetLive = true
                Log.i(TAG, "undo: restored row ${p.key} claimed")
                return
            }
        }
    }

    internal fun detach(n: PaperSourceNode) {
        sources.remove(n)
        for (p in planes) if (p.node === n) { p.node = null; if (p.undone) p.sim.targetLive = false }
    }

    /**
     * The row's Delete was pressed: starts the plane for the block of [key] on [surface]. Null = no plane (logged
     * with the reason): the caller deletes as before.
     */
    fun begin(key: Long, surface: Int): PaperPlane? {
        if (!enabled) { Log.i(TAG, "skip $key: off (setting or Reduce Motion)"); return null }
        if (overlayW <= 0f) { Log.w(TAG, "skip $key: overlay not laid out"); return null }
        var n: PaperSourceNode? = null
        for (s in sources) if (s.key == key && s.surface == surface && s.owner == null) { n = s; break }
        val node = n ?: run { Log.w(TAG, "skip $key: no paper source on surface $surface (${sources.size} sources)"); return null }
        val c = node.coords?.takeIf { it.isAttached } ?: run { Log.w(TAG, "skip $key: block not attached"); return null }
        if (node.fullW <= 0 || node.fullH <= 0) { Log.w(TAG, "skip $key: block not measured"); return null }
        if (planes.size >= 3) { Log.i(TAG, "skip $key: three planes already in the air"); return null }
        val p0 = c.positionInWindow()
        val w = node.fullW.toFloat()
        val h = node.fullH.toFloat()
        // Margins (up to twice the row: a z-folded letter) bring the sheet near A4's 1 : 1.41, so the dart has wings.
        val margin = min(2f * h, max(0f, (0.70f * w - h) / 2f))
        val model = FoldModel(w, h + 2f * margin, margin)
        val b = bin ?: BinSim(density).also { bin = it }
        b.restX = origin.x + overlayW / 2f
        b.restY = statusTop + 74f * density
        seed = seed * 1103515245 + 12345
        val sim = PlaneSim(model, b, density, seed, p0.x, p0.y, w, h, origin.x + overlayW, origin.y + overlayH)
        val plane = PaperPlane(key, surface, node.title, sim, model)
        plane.node = node
        node.own(plane, fraction = 1f)
        // Older planes still folding keep going; only the newest gets the undo toast.
        planes += plane
        wantsBackdrop = true
        Log.i(TAG, "begin $key: ${w.roundToInt()}x${h.roundToInt()} px, margin ${margin.roundToInt()}, ${model.pieceCount} panels, recorded=${node.recorded}")
        snapshot(plane, node)
        kick()
        return plane
    }

    /** Captures the row's pixels once it rests (or after 160 ms); falls back to the title drawn on paper. */
    private fun snapshot(plane: PaperPlane, node: PaperSourceNode) {
        val sc = scope ?: return
        sc.launch {
            val start = System.nanoTime()
            while (!plane.atRest && System.nanoTime() - start < 160_000_000L) withFrameNanos { }
            // One more frame so the row's last (rest) frame is recorded.
            withFrameNanos { }
            plane.snapshotStarted = true
            val layer = node.layer?.takeIf { node.recorded && node.key == plane.key }
            var row: Bitmap? = null
            if (layer != null) {
                row = runCatching { withTimeoutOrNull(500L) { layer.toImageBitmap().asAndroidBitmap() } }
                    .onFailure { Log.w(TAG, "snapshot ${plane.key} failed: $it") }.getOrNull()
                if (row == null) Log.w(TAG, "snapshot ${plane.key}: no bitmap, drawing the title instead")
            } else {
                Log.w(TAG, "snapshot ${plane.key}: block not recorded, drawing the title instead")
            }
            plane.sheet = buildSheet(plane, row)
            plane.snapshotDone = true
            plane.art?.onSheet()
            maybeCollapsed(plane)
        }
    }

    private fun buildSheet(plane: PaperPlane, row: Bitmap?): Bitmap {
        val m = plane.model
        val w = m.w
        val h = m.h
        val ts = min(1f, sqrt(1_600_000f / (w * h)))
        plane.texScale = ts
        val bw = (w * ts).roundToInt().coerceAtLeast(1)
        val bh = (h * ts).roundToInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val cv = NativeCanvas(bmp)
        cv.drawColor(paper.toArgb())
        // Paper grain: fine seeded speckle, very faint (a real sheet is not a flat colour up close).
        val grain = grainTile(if (dark) 0.05f else 0.035f)
        val gp = Paint().apply { shader = BitmapShader(grain, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
        cv.drawRect(0f, 0f, bw.toFloat(), bh.toFloat(), gp)
        val bandTop = m.margin * ts
        val bandH = (h - 2f * m.margin) * ts
        if (row != null) {
            val soft = if (Build.VERSION.SDK_INT >= 26 && row.config == Bitmap.Config.HARDWARE) row.copy(Bitmap.Config.ARGB_8888, false) else row
            if (soft != null) {
                cv.drawBitmap(soft, null, android.graphics.RectF(0f, bandTop, bw.toFloat(), bandTop + bandH), Paint(Paint.FILTER_BITMAP_FLAG))
            }
        } else {
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ink.toArgb()
                textSize = 17f * density * ts
            }
            val y = bandTop + bandH / 2f + tp.textSize * 0.35f
            cv.drawText(plane.title.take(80), 56f * density * ts, y, tp)
        }
        return bmp
    }

    private fun grainTile(strength: Float): Bitmap {
        val n = 64
        val px = IntArray(n * n)
        val r = PaperRandom(0x51F00D)
        for (i in px.indices) {
            val v = r.next()
            val a = (strength * 255f * v * v).roundToInt().coerceIn(0, 255)
            px[i] = (a shl 24) or (if (dark) 0xFFFFFF else 0x000000)
        }
        return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
    }

    private fun maybeCollapsed(p: PaperPlane) {
        if (!p.collapsed.isCompleted && p.sim.collapsedFired && p.snapshotDone) p.collapsed.complete(Unit)
    }

    /**
     * The delete of [key] reached the screen. If a plane carries that row, its undo toast is shown when the ball is
     * in the bin (returns true); false = show the plain toast as before.
     */
    fun showUndo(key: Long, toast: MochiToastState, title: String, restore: () -> Unit): Boolean {
        val p = planes.lastOrNull { it.key == key && !it.undone && it.toastData == null && it.pendingRestore == null }
            ?: run { Log.i(TAG, "toast $key: no plane, plain toast"); return false }
        if (p.sim.phase == PlanePhase.Fading || p.sim.phase == PlanePhase.Done) return false
        p.pendingTitle = title
        p.pendingRestore = restore
        currentToast = toast
        if (p.sim.phase == PlanePhase.InBin) presentToast(p)
        return true
    }

    private var currentToast: MochiToastState? = null

    private fun presentToast(p: PaperPlane) {
        val toast = currentToast ?: return
        val title = p.pendingTitle ?: return
        val restore = p.pendingRestore ?: return
        val fresh = toast.current == null
        // Slow motion: the countdown lasts [slow] x 5 s so the bin's dive and Undo play out before it runs out.
        val duration = if (slow == 1f) 5000L else (5000f * slow).toLong()
        val data = toast.showUndo(title, actionLabel = "Undo", feedback = MochiFeedbackKind.None, durationMillis = duration) {
            p.undone = true
            p.toastData = null
            p.sim.undo()
            // The row comes back when the plane is caught at its slot (runRestore); its node is claimed in attach().
            p.restoreOnCatch = restore
            p.undoNanos = System.nanoTime()
            kick()
        } ?: run { Log.w(TAG, "toast ${p.key}: Mochi returned no toast"); p.sim.toastGone(); return }
        measureToast(p, title)
        p.toastData = data
        p.toastFresh = fresh
        p.toastNanos = System.nanoTime()
        p.sim.toastShown()
        kick()
    }

    internal fun toastChanged(current: Any?) {
        for (p in planes) {
            val d = p.toastData ?: continue
            if (d === current) continue
            p.toastData = null
            if (!p.undone) p.sim.toastGone()
        }
        kick()
    }

    // ---- frame -----------------------------------------------------------------------------------------------

    internal fun kick() {
        frame++
        if (!looping && running) generation++
    }

    internal fun loopStarted() { lastNanos = -1L; acc = 0f }

    internal fun onFrame(now: Long) {
        val dt = if (lastNanos < 0L) 0f else ((now - lastNanos) / 1e9f).coerceAtMost(0.05f)
        lastNanos = now
        val b = bin
        if (b != null) {
            b.restX = origin.x + overlayW / 2f
            b.restY = statusTop + 74f * density
        }
        // Live targets in: the toast ring, the restored rows.
        for (p in planes) {
            val n = p.node
            if (p.undone && n != null && n.key == p.key) {
                val c = n.coords?.takeIf { it.isAttached }
                if (c != null) {
                    val pos = c.positionInWindow()
                    p.sim.targetLeft = pos.x; p.sim.targetTop = pos.y
                }
            }
            if (p.toastData != null && b != null) ringTarget(p, b, now)
        }
        acc += dt * speed
        var steps = 0
        while (acc >= SimH && steps < 10) {
            b?.let { it.s.copyInto(it.p); it.step(SimH) }
            for (p in planes) p.sim.step()
            acc -= SimH
            steps++
            events()
        }
        if (steps == 10) acc = 0f
        alpha = (acc / SimH).coerceIn(0f, 1f)
        // Slots and hand-offs out.
        var i = 0
        while (i < planes.size) {
            val p = planes[i]
            val n = p.node
            if (n != null && n.owner === p && n.key == p.key) {
                val f = p.sim.lerp(PlaneSim.SLOT, alpha)
                if (abs(n.fraction - f) > 1e-4f) n.fraction = f
            }
            if (p.sim.phase == PlanePhase.Done) {
                runRestore(p)
                p.node?.release(p)
                p.node = null
                if (!p.collapsed.isCompleted) p.collapsed.complete(Unit)
                p.art?.dispose()
                planes.removeAt(i)
                continue
            }
            i++
        }
        if (planes.isEmpty() && b != null && b.visible && b.mode != 0) b.mode = 0
        wantsBackdrop = b?.visible == true
        frame++
    }

    private fun events() {
        for (p in planes) {
            val s = p.sim
            if (s.evCollapsed) { s.evCollapsed = false; maybeCollapsed(p) }
            if (s.evFoldTick) { s.evFoldTick = false; tick(0.28f) }
            if (s.evLand) {
                s.evLand = false
                if (!p.landTicked) { p.landTicked = true; tick((0.35f + s.evLandSpeed / (2400f * density)).coerceAtMost(0.7f)) }
            }
            if (s.evWantToast) {
                s.evWantToast = false
                if (p.pendingRestore != null) presentToast(p) else p.wantToastAt = System.nanoTime()
            }
            if (p.wantToastAt > 0L && p.toastData == null) {
                if (p.pendingRestore != null) { p.wantToastAt = -1L; presentToast(p) }
                else if (System.nanoTime() - p.wantToastAt > (1_200_000_000L * stretch).toLong()) { p.wantToastAt = -1L; Log.w(TAG, "toast ${p.key}: no delete event, fading"); s.toastGone() }
            }
            if (s.evTucked) s.evTucked = false
            if (s.evHandoff) { s.evHandoff = false; Log.i(TAG, "undo ${p.key}: handed back to the row") }
            if (s.evDone) s.evDone = false
            // Undo: put the row back as the plane is caught (or at the latest 2.5 s after the tap, or if it ended).
            if (p.restoreOnCatch != null && (s.phase == PlanePhase.Landing || s.phase == PlanePhase.Fading ||
                    s.phase == PlanePhase.Done || System.nanoTime() - p.undoNanos > (2_500_000_000L * stretch).toLong())) runRestore(p)
        }
    }

    private fun runRestore(p: PaperPlane) {
        val r = p.restoreOnCatch ?: return
        p.restoreOnCatch = null
        r()
    }

    private fun tick(scale: Float) {
        val now = System.nanoTime()
        if (now - lastTick < 60_000_000L) return
        lastTick = now
        feedback?.perform(MochiSoundCue.SoftTick, scale = scale)
    }

    internal fun releaseAll() {
        for (p in planes) {
            runRestore(p)
            p.node?.release(p)
            p.node = null
            if (!p.collapsed.isCompleted) p.collapsed.complete(Unit)
            p.art?.dispose()
        }
        planes.clear()
        bin?.visible = false
        wantsBackdrop = false
    }

    // ---- the toast (Mochi's MochiToastHost, modelled as in v0.43.0) -------------------------------------------

    private fun measureToast(p: PaperPlane, title: String) {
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
        p.toastH = inner + 20f * d
        p.toastW = min(10f * d + inner + 12f * d + titleW + 16f * d + undoW + 20f * d, min(360f * d, overlayW - 32f * d))
    }

    /** Mochi's TopBannerEnterSpring (0.57 s, 0.64) step response on the real clock: the toast's presence. */
    private fun presence(p: PaperPlane, now: Long): Float {
        if (!p.toastFresh) return 1f
        val s = (now - p.toastNanos) / 1e9f - 0.03f
        if (s <= 0f) return 0f
        val z = 0.64f
        val w = (2f * PI.toFloat()) / 0.57f
        val wd = w * sqrt(1f - z * z)
        return 1f - exp(-z * w * s) * (cos(wd * s) + z * w / wd * sin(wd * s))
    }

    /** The ring's centre (the toast's leading icon box) at the toast's current entrance, as the bin's target. */
    private fun ringTarget(p: PaperPlane, b: BinSim, now: Long) {
        val d = density
        val pr = presence(p, now)
        val sx = mix(0.42f, 1f, pr)
        val sy = mix(1.82f, 1f, pr)
        val inset = statusTop + 8f * d
        val restCy = inset + p.toastH / 2f
        val shift = -(inset + 0.5f * p.toastH * (1f + 1.82f))
        val cy = restCy + shift * (1f - pr)
        val inner = p.toastH - 20f * d
        val cx = origin.x + overlayW / 2f + (-p.toastW / 2f + 10f * d + inner / 2f) * sx
        // The bin waits at rest until the toast is visibly arriving, then dives for the ring's resting place.
        if (pr < 0.3f) {
            b.ringScale = 1f; b.ringX = b.restX; b.ringY = b.restY; b.ringAlpha = 1f
            return
        }
        val restRingX = origin.x + overlayW / 2f + (-p.toastW / 2f + 10f * d + inner / 2f)
        val ringScale = 28f * d / b.height
        b.ringScale = ringScale
        b.ringX = restRingX
        b.ringY = restCy - b.height * ringScale / 2f
        // Slips under the ring: fades only as it arrives there and the toast is in place (hidden by it anyway).
        val dx = b.s[BinSim.X] - b.ringX
        val dy = b.s[BinSim.Y] - b.ringY
        val near = 1f - (sqrt(dx * dx + dy * dy) / (36f * d)).coerceIn(0f, 1f)
        b.ringAlpha = 1f - smoothstep(0.55f, 1f, near) * smoothstep(0.6f, 1f, pr)
    }
}

// ---- the row source --------------------------------------------------------------------------------------------

/**
 * A task's / list's / subtask's block on Today or in the day sheet ([key] = its task id, [title] for the fallback
 * texture). Records its pixels for the paper, and follows the plane that owns it (hidden, height x fraction).
 */
@Composable
fun Modifier.paperSource(key: Long, title: String): Modifier {
    val moment = LocalPaperPlane.current ?: return this
    return this then PaperSourceElement(moment, key, title, LocalPaperSurface.current, LocalCardClip.current, LocalListCardClip.current)
}

private data class PaperSourceElement(
    val moment: PaperPlaneMoment,
    val key: Long,
    val title: String,
    val surface: Int,
    val card: CardClip?,
    val listClip: Any?,
) : ModifierNodeElement<PaperSourceNode>() {
    override fun create() = PaperSourceNode(moment, key, title, surface, card, listClip)

    override fun update(node: PaperSourceNode) = node.update(moment, key, title, surface, card, listClip)

    override fun InspectorInfo.inspectableProperties() {
        name = "paperSource"
    }
}

internal class PaperSourceNode(
    var moment: PaperPlaneMoment,
    var key: Long,
    var title: String,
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
    var fraction by mutableFloatStateOf(1f)
    private var hidden by mutableStateOf(false)
    var owner: PaperPlane? = null
        private set
    private var holdsCard = false
    private var scope: ContentDrawScope? = null
    private val recordBlock: DrawScope.() -> Unit = { scope?.drawContent() }

    fun update(moment: PaperPlaneMoment, key: Long, title: String, surface: Int, card: CardClip?, listClip: Any?) {
        this.card = card
        this.title = title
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

    fun own(p: PaperPlane, fraction: Float) {
        owner = p
        this.fraction = fraction
        hidden = true
        if (!holdsCard) { (listClip as? ListCardClip)?.let { it.heightAnimations++ }; holdsCard = true }
    }

    fun release(p: PaperPlane) {
        if (owner !== p) return
        owner = null
        hidden = false
        fraction = 1f
        if (holdsCard) { (listClip as? ListCardClip)?.let { it.heightAnimations-- }; holdsCard = false }
    }

    /** The card's outline cut to this block, in block px (rounded where the card is), or null for a plain rect. */
    fun cardPath(): androidx.compose.ui.graphics.Path? {
        val c = card ?: return null
        val cc = c.coords?.takeIf { it.isAttached } ?: return null
        val own = coords?.takeIf { it.isAttached } ?: return null
        val outline = c.shape.createOutline(cc.size.toSize(), LayoutDirection.Ltr, androidx.compose.ui.unit.Density(moment.density))
        val shape = androidx.compose.ui.graphics.Path().apply { addOutline(outline) }
        shape.translate(own.localPositionOf(cc, Offset.Zero))
        return shape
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

// ---- the page backdrop (what the glass bin refracts) -----------------------------------------------------------

/** Records this content into a layer while a bin is up, so the bin's glass can refract it. Put it on the page. */
fun Modifier.paperBackdrop(moment: PaperPlaneMoment?): Modifier = if (moment == null) this else this then PaperBackdropElement(moment)

/** [paperBackdrop] as a plain value (for call sites that build modifiers from `Modifier`). */
@Suppress("FunctionName")
fun PaperBackdrop(moment: PaperPlaneMoment?): Modifier = Modifier.paperBackdrop(moment)

private data class PaperBackdropElement(val moment: PaperPlaneMoment) : ModifierNodeElement<PaperBackdropNode>() {
    override fun create() = PaperBackdropNode(moment)
    override fun update(node: PaperBackdropNode) { node.moment = moment }
    override fun InspectorInfo.inspectableProperties() { name = "paperBackdrop" }
}

private class PaperBackdropNode(var moment: PaperPlaneMoment) : Modifier.Node(), DrawModifierNode {
    private var layer: GraphicsLayer? = null
    private var scope: ContentDrawScope? = null
    private val block: DrawScope.() -> Unit = { scope?.drawContent() }

    override fun ContentDrawScope.draw() {
        if (!moment.wantsBackdrop) {
            if (moment.backdrop != null && moment.backdrop === layer) moment.backdrop = null
            drawContent()
            return
        }
        val l = layer ?: requireGraphicsContext().createGraphicsLayer().also { layer = it }
        scope = this
        l.record(IntSize(size.width.roundToInt(), size.height.roundToInt()), block)
        scope = null
        moment.backdrop = l
        drawLayer(l)
    }

    override fun onDetach() {
        layer?.let { runCatching { requireGraphicsContext().releaseGraphicsLayer(it) } }
        if (moment.backdrop === layer) moment.backdrop = null
        layer = null
    }
}

// ---- the overlay -----------------------------------------------------------------------------------------------

/**
 * The paper, the plane, the ball and the glass bin (window coordinates, no touches). Put it with the drop: above the
 * lists and both sheets, below the toast host (Mochi's toast is a window overlay, so the bin slips under its ring).
 */
@Composable
fun PaperPlaneOverlay(moment: PaperPlaneMoment, toast: MochiToastState) {
    val density = LocalDensity.current
    val veil = LocalPageVeil.current
    val card = MochiListDefaults.colors().container
    val ink = MochiTheme.colorScheme.onSurface
    val dark = MochiTheme.colorScheme.isDark
    val paper = card.compositeOver(veil)
    val statusTop = WindowInsets.statusBars.getTop(density)
    val measurer = rememberTextMeasurer(cacheSize = 4)
    val labelLarge = MochiTheme.textStyles.labelLarge
    val style = remember(labelLarge) { labelLarge.copy(fontWeight = FontWeight.SemiBold) }
    val feedback = MochiTheme.feedback
    val scope = rememberCoroutineScope()
    val graphics = LocalGraphicsContext.current
    SideEffect {
        moment.density = density.density
        moment.statusTop = statusTop.toFloat()
        moment.measurer = measurer
        moment.toastStyle = style
        moment.feedback = feedback
        moment.scope = scope
        moment.paper = paper
        moment.ink = ink
        if (moment.dark != dark) { moment.dark = dark; moment.binArt = null }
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
    val shadowLayer = remember(graphics) { graphics.createGraphicsLayer() }
    val glassLayer = remember(graphics) { graphics.createGraphicsLayer() }
    DisposableEffect(graphics) {
        onDispose {
            graphics.releaseGraphicsLayer(shadowLayer)
            graphics.releaseGraphicsLayer(glassLayer)
        }
    }
    Canvas(
        Modifier.fillMaxSize().onPlaced {
            moment.origin = it.positionInWindow()
            moment.overlayW = it.size.width.toFloat()
            moment.overlayH = it.size.height.toFloat()
        },
    ) {
        @Suppress("UNUSED_VARIABLE") val f = moment.frame
        if (moment.planes.isEmpty() && moment.bin?.visible != true) return@Canvas
        val a = moment.alpha
        translate(-moment.origin.x, -moment.origin.y) {
            val b = moment.bin
            var art = moment.binArt
            if (b != null && art == null) { art = GlassBinPainter(b, dark).also { it.glassLayer = glassLayer; moment.binArt = it } }
            for (p in moment.planes) {
                if (p.art == null) p.art = PlaneArt(p, moment)
                if (!p.sim.ballInside) p.art?.drawShadow(this, shadowLayer, a)
            }
            val binOn = b != null && b.visible && art != null
            var bx = 0f; var by = 0f; var bs = 0f; var bsq = 1f; var bj = 0f; var ba = 0f; var bg = 0f
            if (binOn) {
                bx = b!!.p[BinSim.X] + (b.s[BinSim.X] - b.p[BinSim.X]) * a
                by = b.p[BinSim.Y] + (b.s[BinSim.Y] - b.p[BinSim.Y]) * a
                bs = b.p[BinSim.S] + (b.s[BinSim.S] - b.p[BinSim.S]) * a
                bsq = b.p[BinSim.SQ] + (b.s[BinSim.SQ] - b.p[BinSim.SQ]) * a
                bj = b.p[BinSim.J] + (b.s[BinSim.J] - b.p[BinSim.J]) * a
                ba = (b.p[BinSim.A] + (b.s[BinSim.A] - b.p[BinSim.A]) * a).coerceIn(0f, 1f)
                bg = b.s[BinSim.G].coerceIn(0f, 1f)
                art!!.drawBack(this, moment.backdrop, moment.origin, bx, by, bs.coerceAtLeast(0f), bsq, bj, ba)
            }
            // Balls in the bin are seen through its front wall.
            for (p in moment.planes) if (p.sim.ballInside && visible(p)) p.art?.draw(this, a, binAlpha = if (binOn) ba else 1f)
            if (binOn) art!!.drawFront(this, bx, by, bs.coerceAtLeast(0f), bsq, bj, ba, bg)
            for (p in moment.planes) if (!p.sim.ballInside && visible(p)) p.art?.draw(this, a, 1f)
        }
    }
}

/** v0.44.2 face light range: the face turned furthest from the light is this bright (paper stays paper-white). */
private const val LightMin = 0.92f
private const val LightLevels = 32
private const val ShadowBlurMinDp = 3f
private const val ShadowBlurMaxDp = 12f
private const val ShadowBlurSteps = 12

private fun visible(p: PaperPlane) = p.sim.phase != PlanePhase.Tucked && p.sim.phase != PlanePhase.Done

// ---- drawing one plane ------------------------------------------------------------------------------------------

/** Paths, paints and scratch arrays for one plane (built once per delete; nothing allocated per frame). */
internal class PlaneArt(private val plane: PaperPlane, private val m: PaperPlaneMoment) {
    private val model = plane.model
    private val sim = plane.sim
    private val n = model.pieceCount
    private val d = m.density
    private val tr = FloatArray(n * 12)
    private val ang = FloatArray(model.stepCount)
    private val paths = Array(n) { android.graphics.Path() }
    private val pcx = FloatArray(n)
    private val pcy = FloatArray(n)
    private val depth = FloatArray(n)
    private val order = IntArray(n) { it }
    private val hom = FloatArray(n * 9)
    private val front = BooleanArray(n)
    private val shade = FloatArray(n)
    private val spec = FloatArray(n)
    private val mat = Matrix()
    private val mat9 = FloatArray(9)
    private val rr = FloatArray(9)
    private val cameraD = 900f * d
    private val lx = -0.35f / 1.0013f
    private val ly = -0.55f / 1.0013f
    private val lz = -0.76f / 1.0013f
    private val hx: Float
    private val hy: Float
    private val hz: Float
    private val specFlat: Float
    private val bandClip: android.graphics.Path?

    // Paints.
    private val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL_AND_STROKE; color = m.paper.toArgb() }
    private val texPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { style = Paint.Style.FILL_AND_STROKE }
    private val backPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL_AND_STROKE }
    private val bleedPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = if (m.dark) 26 else 18 }
    /** v0.44.2: crease / edge hairline (screen-constant width, set per frame; never a dark band). */
    private val creasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
    }
    private val creaseRgb = if (m.dark) 0xFFFFFF else 0x000000
    /** Opaque silhouette paint for the shadow layer (its softness and strength come from the layer). */
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK }
    /**
     * v0.44.2 face light: one cached LightingColorFilter per light level (multiplies the paper texture), so every face
     * is ONE draw (v0.44.1 drew a translucent black / white overlay path over each face: up to 38 % black on faces
     * turned from the light, which read as grey blotches and a dark keel band, plus a doubled AA edge on every panel).
     */
    private val lightFilters = arrayOfNulls<android.graphics.LightingColorFilter>(LightLevels + 1)
    private val paperArgb = m.paper.toArgb()
    private val backArgb: Int
    // v0.44.2: the back of the paper is the same paper, a hair darker (was 6 % ink + 2.5 % black: a grey keel).
    private val backColor = lerpColor(m.paper, m.ink, if (m.dark) 0.05f else 0.02f)
    private var texShader: BitmapShader? = null

    // Crumple mesh.
    private val mesh: CrumpleMesh
    private val mv: FloatArray
    private val sx: FloatArray
    private val sy: FloatArray
    private val wz: FloatArray
    private val wxa: FloatArray
    private val wya: FloatArray
    private val triDepth: FloatArray
    private val triOrder: IntArray
    private val verts: FloatArray
    private val texs: FloatArray
    private val colors: IntArray
    private val meshPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var meshShader: BitmapShader? = null
    private val triPath = android.graphics.Path()
    private val triPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        val w = model.w
        val h = model.h
        val round = android.graphics.Path().apply {
            addRoundRect(-w / 2f, -h / 2f, w / 2f, h / 2f, 5f * d, 5f * d, android.graphics.Path.Direction.CW)
        }
        for (i in 0 until n) {
            val o = model.polyStart[i]
            val k = (model.polyStart[i + 1] - o) / 2
            val p = paths[i]
            var cx = 0f; var cy = 0f
            for (j in 0 until k) {
                val x = model.poly[o + 2 * j]; val y = model.poly[o + 2 * j + 1]
                if (j == 0) p.moveTo(x, y) else p.lineTo(x, y)
                cx += x; cy += y
            }
            p.close()
            p.op(round, android.graphics.Path.Op.INTERSECT)
            pcx[i] = cx / k; pcy[i] = cy / k
        }
        // Frame 0 is the row itself: its band carries the card's corners (first / last row) until the margins open.
        bandClip = plane.node?.cardPath()?.asAndroidPath()?.let { cp ->
            android.graphics.Path(cp).apply { offset(-w / 2f, -h / 2f + model.margin) }
        }
        var hxx = lx; var hyy = ly; var hzz = lz - 1f
        val hl = sqrt(hxx * hxx + hyy * hyy + hzz * hzz)
        hxx /= hl; hyy /= hl; hzz /= hl
        hx = hxx; hy = hyy; hz = hzz
        specFlat = (-hz).coerceAtLeast(0f).pow(40f)
        val strokeModel = 1.1f // px at scale 1, covers the AA seams between coplanar panels
        paperPaint.strokeWidth = strokeModel
        texPaint.strokeWidth = strokeModel
        backPaint.strokeWidth = strokeModel
        // Mesh: denser on newer phones (drawVertices is hardware-accelerated from Android 10).
        val nu = if (Build.VERSION.SDK_INT >= 29) 26 else 16
        val nv = (nu * h / w).roundToInt().coerceIn(6, 22)
        mesh = CrumpleMesh(model, PaperRandom(sim.rnd.nextInt()), nu, nv)
        mv = FloatArray(mesh.vertexCount * 3)
        sx = FloatArray(mesh.vertexCount)
        sy = FloatArray(mesh.vertexCount)
        wz = FloatArray(mesh.vertexCount)
        wxa = FloatArray(mesh.vertexCount)
        wya = FloatArray(mesh.vertexCount)
        triDepth = FloatArray(mesh.triCount)
        triOrder = IntArray(mesh.triCount) { it }
        verts = FloatArray(mesh.triCount * 6)
        texs = FloatArray(mesh.triCount * 6)
        colors = IntArray(mesh.triCount * 6)
        backArgb = backColor.toArgb()
        onSheet()
    }

    /** Light level (0..1 = [LightMin]..1) -> its cached filter (built on first use, then reused every frame). */
    private fun lightFilter(level: Float): android.graphics.LightingColorFilter? {
        val q = ((level - LightMin) / (1f - LightMin) * LightLevels).roundToInt().coerceIn(0, LightLevels)
        if (q == LightLevels) return null
        lightFilters[q]?.let { return it }
        val v = LightMin + (1f - LightMin) * q / LightLevels
        val c = (v * 255f).roundToInt().coerceIn(0, 255)
        return android.graphics.LightingColorFilter(android.graphics.Color.rgb(c, c, c), 0).also { lightFilters[q] = it }
    }

    private fun scaleRgb(argb: Int, k: Float, alpha: Int): Int {
        val r = ((argb shr 16 and 0xFF) * k).roundToInt().coerceIn(0, 255)
        val g = ((argb shr 8 and 0xFF) * k).roundToInt().coerceIn(0, 255)
        val b = ((argb and 0xFF) * k).roundToInt().coerceIn(0, 255)
        return (alpha shl 24) or (r shl 16) or (g shl 8) or b
    }

    private var evalT = -1f
    private var evalA = -1f

    /** Folds + attitude at blend [a], evaluated once per frame (the shadow and the paper share it). */
    private fun evalPose(a: Float) {
        if (evalT == sim.t && evalA == a) return
        evalT = sim.t; evalA = a
        lerpState(a)
        model.eval(ang, tr)
    }

    /** The sheet texture arrived: shaders for the panels (model coords) and the mesh (bitmap px). */
    fun onSheet() {
        val bmp = plane.sheet ?: return
        val ts = plane.texScale
        texShader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply {
                setScale(1f / ts, 1f / ts)
                postTranslate(-model.w / 2f, -model.h / 2f)
            })
        }
        texPaint.shader = texShader
        bleedPaint.shader = texShader
        meshShader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        meshPaint.shader = meshShader
    }

    fun dispose() {
        texPaint.shader = null
        meshPaint.shader = null
    }

    private fun lerpState(a: Float) {
        for (k in 0 until model.stepCount) ang[k] = sim.lerp(PlaneSim.ANG + k, a)
        for (k in 0 until 9) rr[k] = sim.lerp(PlaneSim.R0 + k, a)
    }

    /** Lighting amount: 0 on the list (frame 0 is exactly the row), 1 once lifted. */
    private fun litNow(a: Float): Float {
        val z = sim.lerp(PlaneSim.Z, a)
        val l = clamp01(z / sim.zLift)
        return if (sim.phase == PlanePhase.Folding || sim.phase == PlanePhase.Landing) l else 1f
    }

    fun draw(scope: DrawScope, a: Float, binAlpha: Float) {
        val c = sim.lerp(PlaneSim.C, a)
        val fade = sim.fade * (if (sim.ballInside) binAlpha else 1f)
        if (fade <= 0.004f) return
        evalPose(a)
        if (c > 0.0005f && meshShader != null) drawMesh(scope, a, c, fade) else drawPanels(scope, a, fade)
    }

    // -- panels --------------------------------------------------------------------------------------------------

    private fun drawPanels(scope: DrawScope, a: Float, fade: Float) = with(scope) {
        val X = sim.lerp(PlaneSim.X, a); val Y = sim.lerp(PlaneSim.Y, a); val Z = sim.lerp(PlaneSim.Z, a)
        val S = sim.lerp(PlaneSim.S, a)
        val lit = litNow(a)
        val cx = m.origin.x + m.overlayW / 2f
        val cy = m.origin.y + m.overlayH / 2f
        val D = cameraD
        for (i in 0 until n) {
            val o = i * 12
            // A = S R Mrot (columns 0..2), b = T + S R Mt.
            var a00 = 0f; var a01 = 0f; var a02 = 0f; var a10 = 0f; var a11 = 0f; var a12 = 0f; var a20 = 0f; var a21 = 0f; var a22 = 0f
            var b0 = 0f; var b1 = 0f; var b2 = 0f
            for (r in 0 until 3) {
                val r0 = rr[r * 3]; val r1 = rr[r * 3 + 1]; val r2 = rr[r * 3 + 2]
                val c0 = S * (r0 * tr[o] + r1 * tr[o + 4] + r2 * tr[o + 8])
                val c1 = S * (r0 * tr[o + 1] + r1 * tr[o + 5] + r2 * tr[o + 9])
                val c2 = S * (r0 * tr[o + 2] + r1 * tr[o + 6] + r2 * tr[o + 10])
                val t = S * (r0 * tr[o + 3] + r1 * tr[o + 7] + r2 * tr[o + 11])
                when (r) {
                    0 -> { a00 = c0; a01 = c1; a02 = c2; b0 = t + X }
                    1 -> { a10 = c0; a11 = c1; a12 = c2; b1 = t + Y }
                    else -> { a20 = c0; a21 = c1; a22 = c2; b2 = t + Z }
                }
            }
            val h = i * 9
            hom[h] = D * a00 + cx * a20; hom[h + 1] = D * a01 + cx * a21; hom[h + 2] = D * b0 + cx * b2
            hom[h + 3] = D * a10 + cy * a20; hom[h + 4] = D * a11 + cy * a21; hom[h + 5] = D * b1 + cy * b2
            hom[h + 6] = a20; hom[h + 7] = a21; hom[h + 8] = D + b2
            // Centroid (world) for depth and the view ray.
            val px = a00 * pcx[i] + a01 * pcy[i] + b0
            val py = a10 * pcx[i] + a11 * pcy[i] + b1
            val pz = a20 * pcx[i] + a21 * pcy[i] + b2
            depth[i] = pz - (model.bias[i] - marginBehind(model.member[i])) * 0.6f * d * S
            // Front normal = -(third column) normalised; visible if it faces the eye (cx, cy, -D).
            val nl = sqrt(a02 * a02 + a12 * a12 + a22 * a22).coerceAtLeast(1e-6f)
            var nx = -a02 / nl; var ny = -a12 / nl; var nz = -a22 / nl
            val vx = px - cx; val vy = py - cy; val vz = pz + D
            val isFront = nx * vx + ny * vy + nz * vz < 0f
            front[i] = isFront
            if (!isFront) { nx = -nx; ny = -ny; nz = -nz }
            // v0.44.2: gentle, narrow light (paper white; wing vs body differ by a few percent, never grey).
            val diff = (nx * lx + ny * ly + nz * lz).coerceAtLeast(0f)
            val sh = (LightMin + (1f - LightMin) * diff / 0.76f).coerceAtMost(1f)
            shade[i] = 1f + (sh - 1f) * lit
        }
        CrumpleMesh.sortFarFirst(depth, order, n)
        // Creases show only where paper is really folded: each piece's edges get a line as the dart folds that move it
        // start (the flap draws the shared crease), so the flat, not yet folded sheet is never pre-scored with lines.
        for (k in 0 until model.stepCount) {
            val span = model.folded[k] - model.rest[k]
            foldProg[k] = if (FoldModel.isMargin(k) || abs(span) < 1e-3f) 0f else smoothstep(0.02f, 0.3f, (ang[k] - model.rest[k]) / span)
        }
        creaseA = ((if (m.dark) 0.16f else 0.13f) * lit * fade * 255f).roundToInt().coerceIn(0, 255)
        creaseW = max(1f, 0.4f * d) / S.coerceAtLeast(0.05f)
        val layer = plane.node?.takeIf { it.key == plane.key && it.recorded }?.layer
        val useLive = texShader == null
        val alpha255 = (fade * 255f).roundToInt().coerceIn(0, 255)
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            for (q in 0 until n) {
                val i = order[q]
                val h = i * 9
                val k = hom[h + 8]
                for (e in 0 until 9) mat9[e] = hom[h + e] / k
                mat.setValues(mat9)
                nc.save()
                nc.concat(mat)
                val path = paths[i]
                if (front[i]) {
                    val clipBand = bandClip != null && model.inBand[i] && (model.margin <= 0.5f && lit < 0.35f || model.margin > 0.5f && ang[FoldModel.M1] > 1.3f)
                    if (clipBand) { nc.save(); nc.clipPath(bandClip!!) }
                    if (!useLive) {
                        texPaint.alpha = alpha255
                        texPaint.colorFilter = lightFilter(shade[i])
                        nc.drawPath(path, texPaint)
                    } else {
                        paperPaint.color = scaleRgb(paperArgb, shade[i], alpha255)
                        nc.drawPath(path, paperPaint)
                        if (layer != null && model.inBand[i]) {
                            nc.save()
                            nc.clipPath(path)
                            nc.translate(-model.w / 2f, -model.h / 2f + model.margin)
                            drawLayer(layer)
                            nc.restore()
                        }
                    }
                    if (clipBand) nc.restore()
                } else {
                    backPaint.color = scaleRgb(backArgb, shade[i], alpha255)
                    nc.drawPath(path, backPaint)
                    if (!useLive) { bleedPaint.alpha = ((if (m.dark) 18 else 12) * fade).roundToInt(); nc.drawPath(path, bleedPaint) }
                }
                // Crisp crease: a hairline on the panel's edges, the same width on screen at any scale or tilt.
                if (creaseA > 0) {
                    var cp = 0f
                    val mem = model.member[i]
                    for (k in 0 until model.stepCount) if (mem and (1 shl k) != 0 && foldProg[k] > cp) cp = foldProg[k]
                    val ca = (creaseA * cp).roundToInt()
                    if (ca > 0) {
                        creasePaint.strokeWidth = creaseW
                        creasePaint.color = (ca shl 24) or creaseRgb
                        nc.drawPath(path, creasePaint)
                    }
                }
                nc.restore()
            }
        }
    }

    /**
     * A margin panel folded back behind the band lies in the band's plane: the static bias cannot know that, so a
     * margin piece the nose creases cut (bias 0, like the band) could be sorted over the row at the very start of a
     * delete or the end of an undo. Each margin crease that is currently closed (past 90 degrees) sends the piece
     * two layers further back (an outer z-fold panel, closed twice, ends behind its inner panel, as in real paper).
     */
    private var creaseA = 0
    private val foldProg = FloatArray(model.stepCount)
    private var creaseW = 1f

    private fun marginBehind(member: Int): Float {
        if (member and FoldModel.MarginBits == 0) return 0f
        var b = 0f
        if (member and (1 shl FoldModel.M1) != 0 && ang[FoldModel.M1] > PI_F / 2f) b += 2f
        if (member and (1 shl FoldModel.M2) != 0 && ang[FoldModel.M2] > PI_F / 2f) b += 2f
        if (member and (1 shl FoldModel.M3) != 0 && ang[FoldModel.M3] > PI_F / 2f) b += 2f
        if (member and (1 shl FoldModel.M4) != 0 && ang[FoldModel.M4] > PI_F / 2f) b += 2f
        return b
    }

    // -- shadow on the list --------------------------------------------------------------------------------------

    // v0.44.2 shadow. v0.44.1 drew every panel of the folded dart into the shadow layer at 20 % alpha: where 6-10
    // layers of paper overlap (keel, nose) the alphas stacked to 70-90 % black, and that blurred blob hugged the
    // plane's lower-right edges like a thick dark smear. Now the layer holds ONE opaque silhouette (all panels at
    // full alpha, so overlaps cannot add up), blurred by height, and the layer's own alpha sets one faint strength.
    // The plane is drawn after it with opaque paper, so the shadow only ever shows on the page beside the plane.
    private val blurCache = arrayOfNulls<androidx.compose.ui.graphics.RenderEffect>(ShadowBlurSteps + 1)
    private var shLeft = 0f
    private var shTop = 0f
    private var shS = 1f
    private var shX0 = 0f
    private var shY0 = 0f
    private var shZ0 = 0f
    private var shKx = 0f
    private var shKy = 0f
    private var shOff = true
    /** Records the silhouette (one lambda for the plane's life: nothing allocated per frame). */
    private val shadowBlock: DrawScope.() -> Unit = { drawIntoCanvas { canvas -> silhouette(canvas.nativeCanvas) } }

    private fun silhouette(nc: NativeCanvas) {
        val ox = if (shOff) shLeft else 0f
        val oy = if (shOff) shTop else 0f
        val S = shS; val X = shX0; val Y = shY0; val Z = shZ0; val kx = shKx; val ky = shKy
        for (i in 0 until n) {
            val o = i * 12
            // Affine: model (x, y) -> folded -> world -> its shadow on the page.
            mat9[0] = shX(tr[o], tr[o + 4], tr[o + 8], S, 0f, 0f, kx, 0f)
            mat9[3] = shY(tr[o], tr[o + 4], tr[o + 8], S, 0f, 0f, ky, 0f)
            mat9[1] = shX(tr[o + 1], tr[o + 5], tr[o + 9], S, 0f, 0f, kx, 0f)
            mat9[4] = shY(tr[o + 1], tr[o + 5], tr[o + 9], S, 0f, 0f, ky, 0f)
            mat9[2] = shX(tr[o + 3], tr[o + 7], tr[o + 11], S, X, Z, kx, ox)
            mat9[5] = shY(tr[o + 3], tr[o + 7], tr[o + 11], S, Y, Z, ky, oy)
            mat9[6] = 0f; mat9[7] = 0f; mat9[8] = 1f
            mat.setValues(mat9)
            nc.save()
            nc.concat(mat)
            nc.drawPath(paths[i], shadowPaint)
            nc.restore()
        }
    }

    /** The paper's shadow on the page (light from top-left-front): one soft silhouette, offset and blurred by height. */
    fun drawShadow(scope: DrawScope, layer: GraphicsLayer, a: Float) = with(scope) {
        val ph = sim.phase
        if (ph != PlanePhase.Folding && ph != PlanePhase.Landing && ph != PlanePhase.Flight && ph != PlanePhase.Return) return@with
        val Z = sim.lerp(PlaneSim.Z, a)
        val lift = clamp01(Z / sim.zLift)
        val c = sim.lerp(PlaneSim.C, a)
        // Fades out as it crumples / lands (v0.44.1 cut it off at c = 0.3 in one frame).
        val strength = (if (m.dark) 0.30f else 0.12f) * smoothstep(0f, 1f, lift) * (1f - smoothstep(0.05f, 0.3f, c)) * sim.fade
        if (strength < 0.004f) return@with
        val X = sim.lerp(PlaneSim.X, a); val Y = sim.lerp(PlaneSim.Y, a); val S = sim.lerp(PlaneSim.S, a)
        evalPose(a)
        // Shadow of world point P on the page z = 0 along the light: S = P - z * (lx / lz, ly / lz).
        val kx = lx / lz
        val ky = ly / lz
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for (i in 0 until n) {
            val o = i * 12
            val so = model.polyStart[i]
            val cnt = (model.polyStart[i + 1] - so) / 2
            for (j in 0 until cnt) {
                val x = model.poly[so + 2 * j]; val y = model.poly[so + 2 * j + 1]
                val fx = tr[o] * x + tr[o + 1] * y + tr[o + 3]
                val fy = tr[o + 4] * x + tr[o + 5] * y + tr[o + 7]
                val fz = tr[o + 8] * x + tr[o + 9] * y + tr[o + 11]
                val wx = X + S * (rr[0] * fx + rr[1] * fy + rr[2] * fz)
                val wy = Y + S * (rr[3] * fx + rr[4] * fy + rr[5] * fz)
                val wzz = Z + S * (rr[6] * fx + rr[7] * fy + rr[8] * fz)
                val shx = wx - wzz * kx
                val shy = wy - wzz * ky
                if (shx < minX) minX = shx; if (shx > maxX) maxX = shx
                if (shy < minY) minY = shy; if (shy > maxY) maxY = shy
            }
        }
        // Blur grows with the height above the page (a contact shadow is sharp, a lifted one soft).
        val heightDp = (-Z / d).coerceAtLeast(0f)
        val blurDp = (ShadowBlurMinDp + 0.2f * heightDp).coerceAtMost(ShadowBlurMaxDp)
        val bi = ((blurDp - ShadowBlurMinDp) / (ShadowBlurMaxDp - ShadowBlurMinDp) * ShadowBlurSteps).roundToInt().coerceIn(0, ShadowBlurSteps)
        val blurPx = (ShadowBlurMinDp + (ShadowBlurMaxDp - ShadowBlurMinDp) * bi / ShadowBlurSteps) * d
        val padPx = 3f * blurPx
        shLeft = minX - padPx
        shTop = minY - padPx
        val wpx = (maxX - minX + 2f * padPx).roundToInt().coerceIn(1, 4096)
        val hpx = (maxY - minY + 2f * padPx).roundToInt().coerceIn(1, 4096)
        shS = S; shX0 = X; shY0 = Y; shZ0 = Z; shKx = kx; shKy = ky
        val soft = Build.VERSION.SDK_INT >= 31
        if (soft) {
            val fx = blurCache[bi] ?: androidx.compose.ui.graphics.BlurEffect(blurPx, blurPx, TileMode.Decal).also { blurCache[bi] = it }
            // The layer is shared by the planes in flight: set the effect whenever it is not this one's.
            if (layer.renderEffect !== fx) layer.renderEffect = fx
            shOff = true
            layer.alpha = strength
            layer.record(this, layoutDirection, IntSize(wpx, hpx), shadowBlock)
            translate(shLeft, shTop) { drawLayer(layer) }
        } else {
            // No blur below Android 12: a fainter hard silhouette, still one alpha for the whole shape.
            shOff = false
            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                val save = nc.saveLayerAlpha(shLeft, shTop, shLeft + wpx, shTop + hpx, (strength * 0.5f * 255f).roundToInt().coerceIn(0, 255))
                silhouette(nc)
                nc.restoreToCount(save)
            }
        }
    }

    /** x of the page shadow of folded-model vector (tx, ty, tz) (+ translation X, Z when a point). */
    private fun shX(tx: Float, ty: Float, tz: Float, S: Float, X: Float, Z: Float, kx: Float, ox: Float): Float {
        val wx = S * (rr[0] * tx + rr[1] * ty + rr[2] * tz) + X
        val wzz = S * (rr[6] * tx + rr[7] * ty + rr[8] * tz) + Z
        return wx - wzz * kx - ox
    }

    private fun shY(tx: Float, ty: Float, tz: Float, S: Float, Y: Float, Z: Float, ky: Float, oy: Float): Float {
        val wy = S * (rr[3] * tx + rr[4] * ty + rr[5] * tz) + Y
        val wzz = S * (rr[6] * tx + rr[7] * ty + rr[8] * tz) + Z
        return wy - wzz * ky - oy
    }

    // -- crumple mesh --------------------------------------------------------------------------------------------

    private fun drawMesh(scope: DrawScope, a: Float, c: Float, fade: Float) = with(scope) {
        val X = sim.lerp(PlaneSim.X, a); val Y = sim.lerp(PlaneSim.Y, a); val Z = sim.lerp(PlaneSim.Z, a)
        val S = sim.lerp(PlaneSim.S, a)
        val cx = m.origin.x + m.overlayW / 2f
        val cy = m.origin.y + m.overlayH / 2f
        val D = cameraD
        mesh.eval(tr, c, mv)
        for (v in 0 until mesh.vertexCount) {
            val x = mv[v * 3]; val y = mv[v * 3 + 1]; val z = mv[v * 3 + 2]
            val wx = X + S * (rr[0] * x + rr[1] * y + rr[2] * z)
            val wy = Y + S * (rr[3] * x + rr[4] * y + rr[5] * z)
            val wzz = Z + S * (rr[6] * x + rr[7] * y + rr[8] * z)
            val k = D / (D + wzz)
            sx[v] = cx + (wx - cx) * k
            sy[v] = cy + (wy - cy) * k
            wz[v] = wzz
            wxa[v] = wx; wya[v] = wy
        }
        val tc = mesh.triCount
        for (t in 0 until tc) {
            val i0 = mesh.tri[t * 3]; val i1 = mesh.tri[t * 3 + 1]; val i2 = mesh.tri[t * 3 + 2]
            triDepth[t] = (wz[i0] + wz[i1] + wz[i2]) / 3f
        }
        CrumpleMesh.sortFarFirst(triDepth, triOrder, tc)
        val ts = plane.texScale
        val ok29 = Build.VERSION.SDK_INT >= 29
        val alphaI = (fade * 255f).roundToInt().coerceIn(0, 255)
        val back = backColor
        var q = 0
        for (oi in 0 until tc) {
            val t = triOrder[oi]
            val i0 = mesh.tri[t * 3]; val i1 = mesh.tri[t * 3 + 1]; val i2 = mesh.tri[t * 3 + 2]
            // World normal of the facet (flat shading: the crumpled look is in the facets).
            val ux = wxa[i1] - wxa[i0]; val uy = wya[i1] - wya[i0]; val uz = wz[i1] - wz[i0]
            val vx = wxa[i2] - wxa[i0]; val vy = wya[i2] - wya[i0]; val vz = wz[i2] - wz[i0]
            var nx = uy * vz - uz * vy
            var ny = uz * vx - ux * vz
            var nz = ux * vy - uy * vx
            val nl = sqrt(nx * nx + ny * ny + nz * nz)
            var sh = 1f
            var isBack = false
            if (nl > 1e-6f) {
                nx /= nl; ny /= nl; nz /= nl
                // Face the viewer (either side of the paper can).
                if (nz > 0f) { nx = -nx; ny = -ny; nz = -nz; isBack = true }
                val diff = (nx * lx + ny * ly + nz * lz).coerceAtLeast(0f)
                // v0.44.2: softer facets while it is still mostly a dart (c small), full crumple contrast as a ball.
                sh = mix(0.86f + 0.18f * diff, 0.62f + 0.48f * diff, smoothstep(0.15f, 0.7f, c))
            }
            sh *= 1f - 0.26f * mesh.dark[t] * c * c
            if (isBack) sh *= if (m.dark) 0.94f else 0.97f
            val sp = if (nl > 1e-6f) ((nx * hx + ny * hy + nz * hz).coerceAtLeast(0f).pow(30f)) * 0.25f * c else 0f
            if (ok29) {
                val g = (sh.coerceIn(0f, 1f) * 255f).roundToInt()
                val col = (alphaI shl 24) or (g shl 16) or (g shl 8) or g
                for (k in 0 until 3) {
                    val vi = mesh.tri[t * 3 + k]
                    verts[q * 2] = sx[vi]; verts[q * 2 + 1] = sy[vi]
                    texs[q * 2] = mesh.tu[vi] * ts; texs[q * 2 + 1] = mesh.tv[vi] * ts
                    colors[q] = col
                    q++
                }
            } else {
                // Android 9 and below: flat-shaded facets (drawVertices is not hardware-accelerated there).
                triPath.rewind()
                triPath.moveTo(sx[i0], sy[i0]); triPath.lineTo(sx[i1], sy[i1]); triPath.lineTo(sx[i2], sy[i2]); triPath.close()
                val base = if (isBack) back else m.paper
                val r = (base.red * sh + sp).coerceIn(0f, 1f)
                val gg = (base.green * sh + sp).coerceIn(0f, 1f)
                val bb = (base.blue * sh + sp).coerceIn(0f, 1f)
                triPaint.color = android.graphics.Color.argb(alphaI, (r * 255f).roundToInt(), (gg * 255f).roundToInt(), (bb * 255f).roundToInt())
                drawIntoCanvas { it.nativeCanvas.drawPath(triPath, triPaint) }
            }
        }
        if (ok29 && q > 0) {
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawVertices(
                    android.graphics.Canvas.VertexMode.TRIANGLES, q * 2, verts, 0, texs, 0, colors, 0, null, 0, 0, meshPaint,
                )
            }
        }
    }
}
