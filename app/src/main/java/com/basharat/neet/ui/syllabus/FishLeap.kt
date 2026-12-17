package com.basharat.neet.ui.syllabus

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.sp
import ui.feice.mochi.basic.Text
import com.basharat.neet.ui.components.Pose
import com.basharat.neet.ui.fish.KoiFish
import com.basharat.neet.ui.fish.KoiVariety
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.delay

/*
 * v0.24.0, creative moment #6 "The fish leaps the row" (spec: project workspace research/creative-moments.md section 6,
 * research: research/fish-leap-research.md).
 *
 * The tap that completes a chapter row (its last column, whatever the column count) arms the moment; when the row
 * shows complete the clock starts with the last badge's award. At 600 ms a small koi (the app's KoiFish, markings in
 * the darker subject colour) slips out of the first badge and skips along the row badge to badge like a stone
 * (ballistic arcs, each a little shorter and lower, touch-and-go). Each landing dips that badge (RoundCheck `ping`:
 * a mini cloth dent + its ripple ring), throws four droplets and plays the tick's own click a little higher. The last
 * leap dives into the counter, which rolls "5/6" -> "6/6" in the subject colour, and one light band sweeps the badges.
 *
 * One linear clock (base ms x Motion speed x 1.3 when rapid), stepped by the overlay's frame loop into one Long state
 * that is read only in the draw / layer phases (no recomposition per frame). Nothing is allocated per frame.
 * Edge cases and decisions: research/fish-leap-research.md section 8, AGENTS.md "v0.24.0 changes".
 */

/** Pure rules and timings (base milliseconds at Motion speed Normal). */
object FishLeapRules {
    const val RapidWindowMs = 650L
    const val RapidRate = 1.3f
    /** The fish slips out of the first badge this long after the last badge's award starts. */
    const val FishIn = 600f
    /** Home / preview versions start the clock here (no award to wait for). */
    const val PreviewStart = 520f
    const val ArmTimeoutMs = 2500L
    const val HomeTimeoutMs = 30_000L
    const val HomeSettleMs = 350L
    const val MaxBadges = 16
    const val MaxColumns = 32
    const val HopSpan = 550f
    const val HopMin = 85f
    const val HopMax = 130f
    const val HopShrink = 0.93f
    const val Dive = 210f
    const val Roll = 300f
    const val ShineLead = 60f
    const val ShineSpread = 140f
    const val ShineLen = 280f
    const val FadeOut = 180f
    const val Emerge = 80f
    const val DipLen = 420f
    const val Splash = 260f
    const val NoteLow = 0.90f
    const val NoteHigh = 1.12f
    const val NoteDive = 1.14f

    /** Does ticking [column] ([next] = ticked) of this row make it complete? */
    fun completesRow(doneCount: Int, columnCount: Int, wasDone: Boolean, next: Boolean): Boolean =
        next && !wasDone && columnCount > 0 && doneCount < columnCount && doneCount + 1 == columnCount

    fun completesRow(row: ChapterRowUi, column: Int, next: Boolean): Boolean =
        completesRow(row.doneCount, row.columnCount, row.isDone(column), next)

    /** Effects > Ticks > Fish Leap on and Reduce Motion off (calm version = nothing extra). */
    fun enabled(setting: Boolean, reduceMotion: Boolean): Boolean = setting && !reduceMotion

    fun rapid(nowMs: Long, lastTapMs: Long): Boolean = lastTapMs > 0L && nowMs - lastTapMs in 0L until RapidWindowMs

    /** Base hop length for [n] badges (n - 1 hops share ~550 ms, each 85..130 ms). */
    fun hop(n: Int): Float = if (n < 2) 0f else (HopSpan / (n - 1)).coerceIn(HopMin, HopMax)

    /** Pitch of landing [k] (1..n-1) of [n]: even steps in log-pitch from [NoteLow] to [NoteHigh]. */
    fun noteRate(k: Int, n: Int): Float {
        if (n <= 2) return NoteHigh
        val f = ((k - 1).toFloat() / (n - 2)).coerceIn(0f, 1f)
        return (NoteLow * (NoteHigh / NoteLow).pow(f))
    }

    /** Fills [p] for [n] waypoints. */
    fun plan(n: Int, p: LeapPlan) {
        val m = n.coerceIn(0, MaxBadges)
        p.n = m
        if (m == 0) {
            p.impact = FishIn
            p.end = FishIn + Roll + 20f
            return
        }
        p.land[0] = FishIn
        if (m > 1) {
            val total = hop(m) * (m - 1)
            var sum = 0f
            for (k in 0 until m - 1) { p.dur[k] = HopShrink.pow(k); sum += p.dur[k] }
            for (k in 0 until m - 1) {
                p.dur[k] = p.dur[k] / sum * total
                p.land[k + 1] = p.land[k] + p.dur[k]
            }
        }
        p.impact = p.land[m - 1] + Dive
        p.end = max(p.impact + Roll, p.shineStart(m - 1) + ShineLen) + 20f
    }
}

/** Landing times of one leap (base ms). Preallocated, reused. */
class LeapPlan {
    var n = 0
    val land = FloatArray(FishLeapRules.MaxBadges)
    val dur = FloatArray(FishLeapRules.MaxBadges)
    var impact = 0f
    var end = 0f

    fun shineStart(i: Int): Float {
        val f = if (n <= 1) 0f else i.toFloat() / (n - 1)
        return impact - FishLeapRules.ShineLead + FishLeapRules.ShineSpread * f
    }
}

/** The leap row's live layout: badges by column, the counter, and the sideways strip (null = not scrolling). */
class RowGeo {
    val badges = arrayOfNulls<LayoutCoordinates>(FishLeapRules.MaxColumns)
    var counter: LayoutCoordinates? = null
    var strip: LayoutCoordinates? = null
}

enum class LeapStage { Idle, Armed, Running, Cancel }

@Stable
class FishLeapMoment {
    // ---- settings and hooks (NeetApp keeps them current; plain fields) -------------------------------------------
    var setting = true
    var reduce = false
    var speed = 1f
    var shown: () -> Boolean = { true }
    /** One note per landing: pitch [rate], loudness [scale], [dive] = the last one. */
    var playNote: ((rate: Float, scale: Float, dive: Boolean) -> Unit)? = null
    var clock: () -> Long = { SystemClock.uptimeMillis() }

    val enabled: Boolean get() = FishLeapRules.enabled(setting, reduce)

    // ---- observable (changes a few times per leap) ---------------------------------------------------------------
    /** The row this moment is about (armed .. end). Rows compare their id to it in a derivedStateOf. */
    var rowId: String? by mutableStateOf(null)
        private set
    /** The overlay is composed (running or fading). */
    var active: Boolean by mutableStateOf(false)
        private set
    var generation by mutableIntStateOf(0)
        private set
    /** Bumped every frame while active; read it (through [time]) in the draw / layer phases only. */
    var frame by mutableLongStateOf(0L)
        private set
    /** A tick on the chapter page completed this chapter: play once its row is back home. */
    var homeRow: String? by mutableStateOf(null)
        private set
    var homeReady: Boolean by mutableStateOf(false)
        private set
    /** Settings > Play it now / the test hook: play on the first chapter row fully on screen. */
    var demoWanted: Boolean by mutableStateOf(false)
        private set

    // ---- plain state ---------------------------------------------------------------------------------------------
    var stage = LeapStage.Idle
        private set
    /** Counter: roll from [holdFrom] (true) or pop in place (false: home, preview). */
    var roll = true
        private set
    var holdFrom = 0
        private set
    var preview = false
        private set
    var rate = 1f
        private set
    private var armedAt = 0L
    private var lastTapAt = 0L
    private var homeAt = 0L
    private var demoAt = 0L
    private var t0 = -1L
    private var tStart = 0f
    private var cancelAt = 0f
    private var planned = false
    private var noteNext = 1
    val plan = LeapPlan()

    // Geometry (window px). Bound by the leap row while it is the leap row.
    var geo: RowGeo? = null
        private set
    var columns = 0
        private set
    var color: Color = Color.Unspecified
    var badgePx = 0f
    var density = 1f
    var clipTop = 0f
    var clipBottom = Float.MAX_VALUE
    /** The Syllabus list's window rect (set on placement by SyllabusScreen). */
    var listTop = 0f
    var listBottom = Float.MAX_VALUE
    internal var origin = Offset.Zero
    /** Waypoint -> column, column -> waypoint (-1 = not leapt on). */
    val wp = IntArray(FishLeapRules.MaxBadges)
    val wpOf = IntArray(FishLeapRules.MaxColumns) { -1 }
    private val cx = FloatArray(FishLeapRules.MaxBadges)
    private val cy = FloatArray(FishLeapRules.MaxBadges)
    private var kx = 0f
    private var ky = 0f
    private var lostSince = -1f

    // Fish sim (stepped in onFrame, read in draw).
    internal val sim = LeapSim()

    // ---- time ----------------------------------------------------------------------------------------------------

    /** Base ms on the leap clock (reads [frame]: draw / layer phase only, or from onFrame). */
    fun time(): Float {
        val f = frame
        if (t0 < 0L || f == 0L) return tStart
        return tStart + (f - t0) / 1e6f * rate
    }

    fun busy(): Boolean = stage != LeapStage.Idle

    /** The chapter-complete toast waits for the dive (real ms), and the leap is the feel (no heavy haptic). */
    fun toastDelayMs(): Long {
        if (stage == LeapStage.Armed) return ((FishLeapRules.FishIn + FishLeapRules.HopSpan + FishLeapRules.Dive) / rate).toLong().coerceIn(0L, 1600L)
        if (stage != LeapStage.Running) return 0L
        val impact = if (planned) plan.impact else FishLeapRules.FishIn + FishLeapRules.HopSpan + FishLeapRules.Dive
        return ((impact - time()) / rate).toLong().coerceIn(0L, 1600L)
    }

    // ---- triggers ------------------------------------------------------------------------------------------------

    /** Every grid badge tap. [completes] = this tap makes the row complete. */
    fun onGridTap(id: String, completes: Boolean, next: Boolean, doneBefore: Int = 0) {
        val now = clock()
        val rapid = FishLeapRules.rapid(now, lastTapAt)
        lastTapAt = now
        if (!next) {
            if (id == rowId) cancel()
            if (id == homeRow) clearHome()
            return
        }
        if (!completes || !enabled) return
        // Play once: a leap in flight is never restarted, a second row gets none.
        if (stage != LeapStage.Idle) return
        clearHome()
        stage = LeapStage.Armed
        armedAt = now
        rowId = id
        roll = true
        preview = false
        holdFrom = doneBefore
        rate = speed * (if (rapid) FishLeapRules.RapidRate else 1f)
        geo = null
    }

    /** A grid row composed with [complete]: starts the armed leap (once) or cancels it on an untick. */
    fun rowComplete(id: String, complete: Boolean) {
        if (id != rowId) return
        if (complete && stage == LeapStage.Armed) {
            if (clock() - armedAt > FishLeapRules.ArmTimeoutMs) { reset(); return }
            begin(0f)
        } else if (!complete && roll && !preview && stage == LeapStage.Running) {
            cancel()
        }
    }

    /** The row left the list (scrolled away, recycled, another subject): end at once. */
    fun rowGone(id: String) {
        if (id == rowId && stage != LeapStage.Idle) reset()
    }

    /** A tick on the chapter page made it complete. */
    fun armHome(id: String) {
        if (!enabled) return
        homeRow = id
        homeAt = clock()
        homeReady = false
    }

    fun disarmHome(id: String) {
        if (homeRow == id) clearHome()
    }

    /** The host's wait for the page to close and the badges to land (polled every 100 ms). */
    internal suspend fun awaitHome(coveredNow: () -> String?) {
        while (true) {
            val id = homeRow ?: return
            if (clock() - homeAt > FishLeapRules.HomeTimeoutMs) { clearHome(); return }
            if (coveredNow() == null && shown()) {
                delay(FishLeapRules.HomeSettleMs)
                if (homeRow != id || coveredNow() != null || !shown()) continue
                homeReady = true
                delay(1000L)
                // The row never claimed it (off screen, another subject): drop it.
                if (homeRow == id) clearHome()
                return
            }
            delay(100L)
        }
    }

    /** The home row arrived (GridRow saw homeReady). */
    fun homeArrived(id: String, complete: Boolean) {
        if (homeRow != id || !homeReady) return
        clearHome()
        if (!complete || !enabled || stage != LeapStage.Idle) return
        rowId = id
        roll = false
        preview = false
        rate = speed
        geo = null
        begin(FishLeapRules.PreviewStart)
    }

    /** The 100 % moment started: it owns the stage (no leap under it, no leap after it). */
    fun onCelebration() {
        clearHome()
        if (stage != LeapStage.Idle) reset()
    }

    /** Settings > Play it now and the test hook. NeetApp goes to Syllabus; the host picks the row. */
    fun replay() {
        if (!enabled) return
        demoWanted = true
        demoAt = clock()
    }

    /** The host found the first row fully on screen ([id]) or gave up (null). */
    internal fun startDemo(id: String?) {
        demoWanted = false
        if (id == null || stage != LeapStage.Idle) return
        rowId = id
        roll = false
        preview = true
        rate = speed
        geo = null
        begin(FishLeapRules.PreviewStart)
    }

    internal fun demoExpired(): Boolean = clock() - demoAt > 4000L

    private fun begin(at: Float) {
        stage = LeapStage.Running
        t0 = -1L
        tStart = at
        frame = 0L
        planned = false
        noteNext = 1
        lostSince = -1f
        sim.reset()
        active = true
        generation++
    }

    private fun cancel() {
        when (stage) {
            LeapStage.Armed -> reset()
            LeapStage.Running -> {
                cancelAt = time()
                stage = LeapStage.Cancel
            }
            else -> Unit
        }
    }

    private fun clearHome() {
        homeRow = null
        homeReady = false
    }

    /** Back to idle at once. */
    fun reset() {
        stage = LeapStage.Idle
        rowId = null
        active = false
        geo = null
        planned = false
        for (i in wpOf.indices) wpOf[i] = -1
    }

    // ---- binding (the leap row) ----------------------------------------------------------------------------------

    fun bind(id: String, g: RowGeo, columnCount: Int, tint: Color, badge: Float, dens: Float) {
        if (id != rowId) return
        geo = g
        columns = min(columnCount, FishLeapRules.MaxColumns)
        color = tint
        badgePx = badge
        density = dens
    }

    private fun center(c: LayoutCoordinates?): Offset? {
        if (c == null || !c.isAttached) return null
        return c.localToWindow(Offset(c.size.width / 2f, c.size.height / 2f))
    }

    /** Picks the waypoints: badges in column order (RTL leaps right to left), only those inside a sideways strip. */
    private fun planNow(): Boolean {
        val g = geo ?: return false
        var stripL = -Float.MAX_VALUE
        var stripR = Float.MAX_VALUE
        val s = g.strip
        if (s != null && s.isAttached) {
            val l = s.localToWindow(Offset.Zero).x
            val fade = 14f * density
            stripL = l + fade * 0.5f
            stripR = l + s.size.width - fade * 0.5f
        }
        var n = 0
        for (i in wpOf.indices) wpOf[i] = -1
        for (col in 0 until columns) {
            if (n >= FishLeapRules.MaxBadges) break
            val c = center(g.badges[col]) ?: continue
            if (c.x < stripL || c.x > stripR) continue
            wp[n] = col
            wpOf[col] = n
            n++
        }
        if (n == 0 && center(g.counter) == null) return false
        FishLeapRules.plan(n, plan)
        planned = true
        return true
    }

    /** Live positions (window px): waypoints, counter. False = the row's layout is gone. */
    private fun locate(): Boolean {
        val g = geo ?: return false
        for (k in 0 until plan.n) {
            val c = center(g.badges[wp[k]]) ?: return false
            cx[k] = c.x; cy[k] = c.y
        }
        val k = center(g.counter)
        if (k != null) { kx = k.x; ky = k.y } else if (plan.n > 0) { kx = cx[plan.n - 1]; ky = cy[plan.n - 1] - 20f * density }
        return true
    }

    // ---- frame ---------------------------------------------------------------------------------------------------

    internal fun onFrame(now: Long) {
        if (stage == LeapStage.Idle) { active = false; return }
        if (!shown()) { reset(); return }
        if (t0 < 0L) t0 = now
        frame = now
        val t = time()
        if (!planned) {
            if (t >= FishLeapRules.FishIn - 40f) {
                if (!planNow()) {
                    if (t > FishLeapRules.FishIn + 300f) reset()
                    return
                }
            } else {
                return
            }
        }
        if (!locate()) { reset(); return }
        // Off screen (scrolled under the bars or out of the list): fade out.
        if (stage == LeapStage.Running && plan.n > 0) {
            val m = badgePx
            var seen = false
            for (k in 0 until plan.n) if (cy[k] > clipTop - m && cy[k] < clipBottom + m) { seen = true; break }
            if (!seen) { cancelAt = t; stage = LeapStage.Cancel }
        }
        when (stage) {
            LeapStage.Running -> {
                sim.step(this, t)
                // Notes: landings 1..n-1, then the dive into the counter.
                while (noteNext < plan.n && t >= plan.land[noteNext]) {
                    val k = noteNext
                    playNote?.invoke(FishLeapRules.noteRate(k, plan.n), 0.5f + 0.12f * k / max(1, plan.n - 1), false)
                    noteNext++
                }
                if (noteNext == plan.n && t >= plan.impact) {
                    playNote?.invoke(FishLeapRules.NoteDive, 0.62f, true)
                    noteNext++
                }
                if (t >= plan.end) reset()
            }
            LeapStage.Cancel -> {
                sim.step(this, t)
                if (t - cancelAt >= FishLeapRules.DipLen) reset()
            }
            else -> Unit
        }
    }

    // ---- what the row reads (draw / layer phase) -----------------------------------------------------------------

    /** Adds the landing dip, ripple and the row shine to badge [column]'s pose. */
    fun badgePose(p: Pose, column: Int) {
        // Read the frame first, always: the badge's layer must subscribe to the clock before the leap is planned.
        @Suppress("UNUSED_VARIABLE") val f = frame
        if (stage == LeapStage.Idle || stage == LeapStage.Armed || !planned) return
        val j = if (column in wpOf.indices) wpOf[column] else -1
        if (j < 0) return
        val t = time()
        val landAt = plan.land[j] + if (j == 0) 20f else 0f
        val cut = stage == LeapStage.Cancel && landAt > cancelAt
        val tau = t - landAt
        if (!cut && tau in 0f..FishLeapRules.DipLen) {
            val amp = if (j == 0) 0.6f else 1f
            val d = exp(-tau / 65f) * sin(2f * PI.toFloat() * tau / 180f) * amp
            p.sx *= 1f + 0.08f * d
            p.sy *= 1f - 0.08f * d
            p.scale *= 1f - 0.05f * max(d, 0f)
            p.dent = max(p.dent, 0.6f * max(d, 0f))
            if (j > 0 && p.ripple < 0f && tau <= 300f) p.ripple = tau / 300f
        }
        if (stage == LeapStage.Running && p.shine < 0f) {
            val s = (t - plan.shineStart(j)) / FishLeapRules.ShineLen
            if (s in 0f..1f) p.shine = s
        }
    }

    /** Counter roll 0 (old value) .. 1 (new value). */
    fun counterRoll(): Float {
        @Suppress("UNUSED_VARIABLE") val f = frame
        // Armed: the new count may land a frame before the clock starts, so it is held already.
        if (roll && stage == LeapStage.Armed) return 0f
        if (!roll || stage != LeapStage.Running) return 1f
        if (!planned) return 0f
        val u = ((time() - plan.impact) / FishLeapRules.Roll).coerceIn(0f, 1f)
        return outBack(u)
    }

    /** One small pop of the counter at the dive (0 at rest). */
    fun counterPop(): Float {
        @Suppress("UNUSED_VARIABLE") val f = frame
        if (stage != LeapStage.Running || !planned) return 0f
        val u = (time() - plan.impact) / 260f
        if (u < 0f || u > 1f) return 0f
        return sin(PI.toFloat() * u) * (1f - 0.35f * u)
    }

    // ---- drawing -------------------------------------------------------------------------------------------------

    internal fun liveX(k: Int) = cx[k]
    internal fun liveY(k: Int) = cy[k]
    internal val counterX get() = kx
    internal val counterY get() = ky
    internal val cancelTime get() = cancelAt
    internal val isPlanned get() = planned

    private fun outBack(x: Float): Float { val c1 = 1.2f; val c3 = c1 + 1f; val u = x - 1f; return 1f + c3 * u * u * u + c1 * u * u }

    companion object {
        /** The app's one leap (one row at a time). */
        val shared = FishLeapMoment()
    }
}

/** The fish: where it is, how big, which way it faces and its body pose, stepped in fixed 1/240 s sub-steps. */
internal class LeapSim {
    var visible = false
    var x = 0f; var y = 0f
    var gx = 0f; var gy = 0f
    var z = 1f
    var air = 0f
    var alpha = 0f
    var heading = 0f
    var phase = 0f
    var swim = 0f
    var turn = 0f
    var wag = 0f
    private var hw = 0f
    private var last = -1f
    private var started = false

    fun reset() { visible = false; started = false; last = -1f; phase = 0f; hw = 0f; turn = 0f; wag = 0f; alpha = 0f }

    private val tmp = FloatArray(6)

    /** The fish at base time [t]: x, y, ground x, ground y, height 0..1, contact 0..1. False = not out. */
    private fun sample(m: FishLeapMoment, t: Float, out: FloatArray): Boolean {
        val p = m.plan
        val n = p.n
        if (n == 0 || t < p.land[0] || t >= p.impact) return false
        val d = m.density
        if (n > 1 && t < p.land[n - 1]) {
            var k = 0
            while (k < n - 2 && t >= p.land[k + 1]) k++
            val u = ((t - p.land[k]) / p.dur[k]).coerceIn(0f, 1f)
            val ax = m.liveX(k); val ay = m.liveY(k)
            val bx = m.liveX(k + 1); val by = m.liveY(k + 1)
            val dist = hypot(bx - ax, by - ay)
            val rel = p.dur[k] / FishLeapRules.hop(n)
            val h = min(dist * 0.24f, 13f * d) * rel * rel
            val arc = 4f * u * (1f - u)
            out[0] = ax + (bx - ax) * u
            out[1] = ay + (by - ay) * u - h * arc
            out[2] = ax + (bx - ax) * u
            out[3] = ay + (by - ay) * u
            out[4] = arc * (h / (13f * d)).coerceIn(0f, 1f)
            // contact: near take-off and landing
            val c0 = exp(-(u / 0.2f) * (u / 0.2f)); val c1 = exp(-((1f - u) / 0.2f) * ((1f - u) / 0.2f))
            out[5] = max(c0, c1)
            return true
        }
        // The dive: from the last badge up over it and down into the counter (quadratic Bezier).
        val u = ((t - p.land[n - 1]) / FishLeapRules.Dive).coerceIn(0f, 1f)
        val ax = m.liveX(n - 1); val ay = m.liveY(n - 1)
        val kx = m.counterX; val ky = m.counterY
        val qx = ax + (kx - ax) * 0.55f
        val qy = min(ay, ky) - 18f * d
        val a = (1f - u) * (1f - u); val b = 2f * u * (1f - u); val c = u * u
        out[0] = a * ax + b * qx + c * kx
        out[1] = a * ay + b * qy + c * ky
        out[2] = ax + (kx - ax) * u
        out[3] = ay + (ky - ay) * u
        out[4] = 4f * u * (1f - u)
        out[5] = exp(-(u / 0.2f) * (u / 0.2f))
        return true
    }

    fun step(m: FishLeapMoment, t: Float) {
        val p = m.plan
        if (p.n == 0) { visible = false; return }
        val out = tmp
        if (!sample(m, t, out)) { visible = false; if (t >= p.impact) started = false; return }
        x = out[0]; y = out[1]; gx = out[2]; gy = out[3]; air = out[4]
        val contact = out[5]
        // Target heading from the path's tangent (central difference, live positions).
        val e = 1.2f
        var tx: Float; var ty: Float
        if (sample(m, t + e, out)) { tx = out[0]; ty = out[1] } else { tx = x; ty = y }
        var sx: Float; var sy: Float
        if (sample(m, t - e, out)) { sx = out[0]; sy = out[1] } else { sx = x; sy = y }
        val target = if (hypot(tx - sx, ty - sy) > 0.01f) atan2(ty - sy, tx - sx) else heading
        if (!started) {
            started = true
            heading = target
            hw = 0f
            last = t
        }
        var now = last
        while (now < t) {
            val hMs = min(t - now, 1000f / 240f)
            now += hMs
            val h = hMs / 1000f
            // Critically damped angular spring (omega 40/s, ~40 ms lag): the nose-down -> nose-up flip at each touch.
            val err = wrap(target - heading)
            hw += (1600f * err - 80f * hw) * h
            heading = wrap(heading + hw * h)
            // Tail beat: strong at take-off and landing, calm in the air (fins tucked).
            phase += h * 2f * PI.toFloat() * (4.5f + 8.5f * contact)
        }
        last = t
        swim = 0.3f + 0.6f * contact
        turn = (-hw * 0.008f).coerceIn(-0.12f, 0.12f)
        // A tail flick right after each landing, alternating sides.
        wag = 0f
        for (k in 1 until p.n) {
            val tau = t - p.land[k]
            if (tau in 0f..200f) wag = 0.22f * exp(-tau / 50f) * sin(2f * PI.toFloat() * tau / 90f) * (if (k % 2 == 0) 1f else -1f)
        }
        // Size: slips out of the first badge, grows toward you at each apex, shrinks into the counter.
        val since = t - p.land[0]
        val emerge = (since / FishLeapRules.Emerge).coerceIn(0f, 1f)
        val e3 = 1f - (1f - emerge) * (1f - emerge) * (1f - emerge)
        var zz = (0.55f + 0.45f * e3) * (1f + 0.18f * air)
        var a = e3
        if (t >= p.land[p.n - 1]) {
            val u = ((t - p.land[p.n - 1]) / FishLeapRules.Dive).coerceIn(0f, 1f)
            val s = smooth(0.55f, 1f, u)
            zz *= 1f - 0.5f * s
            a *= 1f - smooth(0.72f, 1f, u)
        }
        if (m.stage == LeapStage.Cancel) a *= 1f - ((t - m.cancelTime) / FishLeapRules.FadeOut).coerceIn(0f, 1f)
        z = zz
        alpha = a
        visible = a > 0.004f
    }

    private fun wrap(a: Float): Float {
        var v = a
        val tp = 2f * PI.toFloat()
        while (v > PI) v -= tp
        while (v < -PI) v += tp
        return v
    }

    private fun smooth(e0: Float, e1: Float, x: Float): Float {
        val k = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return k * k * (3f - 2f * k)
    }
}

/**
 * The leap's overlay: one Canvas over the Syllabus list (under the pinned labels and the tab bar), composed only while
 * a leap runs, clipped to the list viewport ([clipTop] .. window bottom - [clipBottomInset], window px). Takes no
 * touches. Draws the koi (with its shadow on the card) and the droplets of each landing.
 */
@Composable
internal fun FishLeapOverlay(m: FishLeapMoment, clipTop: () -> Float, clipBottomInset: Float, dark: Boolean) {
    LaunchedEffect(m.generation) {
        while (m.active) withFrameNanos { m.onFrame(it) }
    }
    val fish = remember { KoiFish(KoiVariety.Kohaku, seed = 9) }
    Canvas(Modifier.fillMaxSize().onPlaced { m.origin = it.positionInWindow() }) {
        @Suppress("UNUSED_VARIABLE") val f = m.frame
        val o = m.origin
        m.clipTop = clipTop()
        m.clipBottom = o.y + size.height - clipBottomInset
        if (!m.active || !m.isPlanned) return@Canvas
        val t = m.time()
        val p = m.plan
        val col = if (m.color == Color.Unspecified) Color(0xFF5856D6) else m.color
        val d = m.density
        clipRect(0f, m.clipTop - o.y, size.width, size.height - clipBottomInset) {
            translate(-o.x, -o.y) {
                // Droplets: four per landing (and three at the counter), thrown out and down onto the card.
                val drop = lerp(col, Color.White, if (dark) 0.15f else 0.2f)
                for (k in 1..p.n) {
                    val at = if (k < p.n) p.land[k] else p.impact
                    if (m.stage == LeapStage.Cancel && at > m.cancelTime) continue
                    val age = t - at
                    if (age < 0f || age > FishLeapRules.Splash) continue
                    val a = age / FishLeapRules.Splash
                    val e = 1f - (1f - a) * (1f - a) * (1f - a)
                    val cxp = if (k < p.n) m.liveX(k) else m.counterX
                    val cyp = if (k < p.n) m.liveY(k) else m.counterY
                    val count = if (k < p.n) 4 else 3
                    val reach = (if (k < p.n) m.badgePx * 0.42f else 8f * d) + 7f * d * e
                    for (j in 0 until count) {
                        val ang = (-PI.toFloat() / 2f) + (j - (count - 1) / 2f) * 0.85f + k * 0.4f
                        val px = cxp + cos(ang) * reach
                        val py = cyp + sin(ang) * reach * 0.8f + 5f * d * a * a
                        drawCircle(drop, radius = d * (1.25f - 0.6f * a), center = Offset(px, py), alpha = 0.8f * (1f - a) * (1f - a))
                    }
                }
                val s = m.sim
                if (s.visible) {
                    val len = m.badgePx * 0.80f * s.z
                    fish.hi = lerp(col, Color.Black, if (dark) 0.04f else 0.12f)
                    val hx = s.x + cos(s.heading) * len * 0.5f
                    val hy = s.y + sin(s.heading) * len * 0.5f
                    fish.pose(hx, hy, s.heading, len, s.phase, swim = s.swim, turn = s.turn, wag = s.wag)
                    val lift = 1f + 1.4f * s.air
                    val sh = Offset(s.gx - s.x + 0.04f * len * lift, s.gy - s.y + 0.1f * len * lift)
                    fish.draw(this, col, alpha = s.alpha, shadow = sh, shadowAlpha = (if (dark) 0.3f else 0.22f) * (1f - 0.45f * s.air))
                }
            }
        }
    }
}

/** Settings > Play it now: rows on screen offer themselves while [FishLeapMoment.demoWanted]; the topmost whole one wins. */
internal object LeapDemo {
    private val rows = LinkedHashMap<String, RowGeo>()

    fun offer(id: String, g: RowGeo) { rows[id] = g }
    fun withdraw(id: String) { rows.remove(id) }
    fun clear() = rows.clear()

    /** The topmost row whose badges and counter are all inside [top]..[bottom] (window px), or null. */
    fun pick(top: Float, bottom: Float): String? {
        var best: String? = null
        var bestY = Float.MAX_VALUE
        for ((id, g) in rows) {
            val c = g.counter?.takeIf { it.isAttached } ?: continue
            val b = g.badges[0]?.takeIf { it.isAttached } ?: continue
            val ct = c.localToWindow(Offset.Zero).y
            val bb = b.localToWindow(Offset(0f, b.size.height.toFloat())).y
            if (ct >= top && bb <= bottom && ct < bestY) { bestY = ct; best = id }
        }
        return best
    }
}

/**
 * The leap row's "5/6" while it leaps: the number rolls from [FishLeapMoment.holdFrom] (grey) to the new count
 * (subject colour) at the dive and "/6" turns the subject colour; home and preview versions pop in place. Layer
 * phase only. The rest of the time the row shows its plain Text.
 */
@Composable
internal fun LeapCounter(row: ChapterRowUi, color: Color, grey: Color, m: FishLeapMoment, modifier: Modifier) {
    val style = com.basharat.neet.ui.theme.AppType.rounded(13.sp).copy(fontFeatureSettings = "tnum")
    val newColor = if (row.complete) color else grey
    val old = m.holdFrom
    val same = !m.roll || old == row.doneCount
    Row(
        modifier
            .clearAndSetSemantics { contentDescription = "${row.doneCount}/${row.columnCount}" }
            .graphicsLayer {
                val k = 1f + 0.16f * m.counterPop()
                scaleX = k
                scaleY = k
            },
    ) {
        Box {
            if (!same) {
                Text(
                    text = old.toString(), style = style, color = grey, maxLines = 1, softWrap = false,
                    modifier = Modifier.graphicsLayer {
                        val r = m.counterRoll()
                        translationY = -r * size.height * 0.62f
                        alpha = (1f - r * 1.6f).coerceIn(0f, 1f)
                    },
                )
            }
            Text(
                text = row.doneCount.toString(), style = style, color = newColor, maxLines = 1, softWrap = false,
                modifier = Modifier.graphicsLayer {
                    val r = if (same) 1f else m.counterRoll()
                    translationY = (1f - r) * size.height * 0.62f
                    alpha = r.coerceIn(0f, 1f)
                },
            )
        }
        Box {
            Text(
                text = "/${row.columnCount}", style = style, color = grey, maxLines = 1, softWrap = false,
                modifier = Modifier.graphicsLayer {
                    alpha = when {
                        !row.complete -> 1f
                        same -> 0f
                        else -> 1f - m.counterRoll().coerceIn(0f, 1f)
                    }
                },
            )
            if (row.complete) {
                Text(
                    text = "/${row.columnCount}", style = style, color = color, maxLines = 1, softWrap = false,
                    modifier = Modifier.graphicsLayer { alpha = if (same) 1f else m.counterRoll().coerceIn(0f, 1f) },
                )
            }
        }
    }
}
