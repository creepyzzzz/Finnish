package com.basharat.neet.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basharat.neet.ui.theme.AppType
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import ui.feice.mochi.effect.content.MochiCounterText
import ui.feice.mochi.effect.content.mochiBlurReveal
import ui.feice.mochi.theme.MochiTheme
import kotlin.math.max

/*
 * v0.22.0, creative moment #3: "The day turns over". The first time Today shows on a new calendar day, the date wheel
 * starts on the last day you saw, seals it, and turns once to today on its own settle spring (one lens click); a small
 * streak line blurs in under today and its number rolls; the list arrives. Day grid: the last day's cell takes its
 * final shade, today's cell draws its outline, the streak number rolls in place. Spec: project workspace
 * research/creative-moments.md section 3; notes: research/day-turns-over-research.md.
 *
 * Never blocks input: the wheel's real position is today all along (the turn is a visual offset) and any touch ends
 * the moment in that frame. Shown once per day (lastSeenDay in the settings DataStore).
 */

/** The once-per-day rule, kept pure for tests. */
object DayTurnRules {
    /** The turn spins at most this many tiles; an older last day starts the wheel this far back (nothing sealed). */
    const val MaxSpin = 7

    data class Decision(
        val play: Boolean,
        /** Day the wheel starts on. */
        val fromDay: Long,
        /** The start tile is the last day you saw (it gets sealed). */
        val sealed: Boolean,
        /** Days since the last open (0 when nothing plays). */
        val gap: Int,
        /** Epoch day to store as last seen, or null to leave it. */
        val write: Long?,
    )

    fun decide(lastSeen: Long, today: Long): Decision = when {
        // Never stored: first install, or the first run of v0.22. Nothing to turn over from.
        lastSeen <= 0L -> Decision(false, today, false, 0, today)
        lastSeen == today -> Decision(false, today, false, 0, null)
        // The clock went back (travel, manual change): no moment, follow the clock.
        lastSeen > today -> Decision(false, today, false, 0, today)
        else -> {
            val gap = (today - lastSeen).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val from = max(lastSeen, today - MaxSpin)
            Decision(true, from, from == lastSeen, gap, today)
        }
    }

    /** Streak roll: from [to] - 1 to [to] when the day before was part of it; never through 0. */
    fun streakFrom(to: Int, gap: Int): Int = if (to >= 2 && gap == 1) to - 1 else to
}

/** Beats in base ms (Motion speed Normal); the clock runs at the Motion speed. */
object DayTurnBeats {
    const val SealEnd = 300f
    const val TurnStart = 300f
    const val CapFadeFrom = 1100f
    const val CapFadeTo = 1500f
    const val DotFrom = 620f
    const val ArriveFrom = 450f
    const val ArriveStagger = 45f
    const val ArriveFor = 420f
    const val LineIn = 900f
    const val LineInFor = 350f
    const val Roll = 1000f
    const val LineOut = 2500f
    const val LineOutFor = 350f
    const val End = 2900f
    // Grid
    const val CellShadeFor = 420f
    const val OutlineFrom = 380f
    const val OutlineFor = 520f
    // Calm version (Reduce motion): only the line, fading.
    const val CalmIn = 0f
    const val CalmOut = 2100f
    const val CalmEnd = 2500f

    fun ease(x: Float): Float {
        val t = x.coerceIn(0f, 1f)
        return 1f - (1f - t) * (1f - t) * (1f - t)
    }

    fun smooth(x: Float): Float {
        val t = x.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}

/** One day's turn. [clock] runs 0..[end] base ms; read [t] in the draw phase only. */
@Stable
class DayTurnPlan internal constructor(
    val today: Long,
    val fromDay: Long,
    val sealed: Boolean,
    val gap: Int,
    /** Calm version: no turn, no seal, no sound; the streak line only fades. */
    val calm: Boolean,
    private val moment: DayTurnMoment,
) {
    internal val clock = Animatable(0f)
    val end: Float get() = if (calm) DayTurnBeats.CalmEnd else DayTurnBeats.End

    /** Base ms into the moment (the end once it finished or was skipped). */
    fun t(): Float {
        @Suppress("UNUSED_VARIABLE") val tick = moment.finishTick // invalidate readers on skip
        return if (moment.isFinished(this)) end else clock.value
    }

    val finished: Boolean get() {
        @Suppress("UNUSED_VARIABLE") val tick = moment.finishTick
        return moment.isFinished(this)
    }

    /** 0..1 visibility of the streak line. */
    fun line(): Float {
        val t = t()
        return if (calm) {
            DayTurnBeats.smooth((t - DayTurnBeats.CalmIn) / 300f) * (1f - DayTurnBeats.smooth((t - DayTurnBeats.CalmOut) / 350f))
        } else {
            DayTurnBeats.ease((t - DayTurnBeats.LineIn) / DayTurnBeats.LineInFor) *
                (1f - DayTurnBeats.smooth((t - DayTurnBeats.LineOut) / DayTurnBeats.LineOutFor))
        }
    }

    /** 0..1 arrival of the [index]th thing under the wheel / grid (rows, the empty block). */
    fun arrive(index: Int): Float {
        if (calm) return 1f
        val start = DayTurnBeats.ArriveFrom + DayTurnBeats.ArriveStagger * index.coerceIn(0, 5)
        return DayTurnBeats.ease((t() - start) / DayTurnBeats.ArriveFor)
    }
}

/** Process-wide memory of which day was handled (also reset by the test hook and "Play it now"). */
object DayTurnSession {
    internal var handledDay = Long.MIN_VALUE
    /** Bumped by [forget]: Today asks again. */
    var generation by mutableIntStateOf(0)
        private set

    fun forget() {
        handledDay = Long.MIN_VALUE
        generation++
    }
}

@Stable
class DayTurnMoment {
    // Settings (NeetApp keeps them current).
    var enabled = true
    var reduce = false
    var speed = 1f
    var hapticsOn = false
    var lastSeen: () -> Int = { 0 }
    var markSeen: (Long) -> Unit = {}
    var todayShown: () -> Boolean = { true }
    var playSettle: () -> Unit = {}
    /** Settings > Effects > New Day > Play it now. */
    var replay: () -> Unit = {}

    var plan: DayTurnPlan? = null
        private set
    private var finishedPlan: DayTurnPlan? = null
    private var pendingWrite: Long? = null
    private var runJob: Job? = null
    internal var finishTick by mutableIntStateOf(0)
        private set
    /** The wheel's visual turn snaps home (registered while a wheel shows a plan). */
    internal var onSkip: (() -> Unit)? = null

    fun isFinished(p: DayTurnPlan): Boolean = finishedPlan === p || plan !== p

    /** Plan for [today] while it plays; the list rows use it to arrive. */
    fun active(today: Long): DayTurnPlan? = plan?.takeIf { it.today == today && !isFinished(it) }

    /**
     * Called from Today's composition once its data is there. Decides once per day (idempotent for the same day):
     * returns the plan to play, or null.
     */
    fun begin(today: Long): DayTurnPlan? {
        if (DayTurnSession.handledDay == today) return active(today)
        if (!todayShown()) return null
        DayTurnSession.handledDay = today
        val d = DayTurnRules.decide(lastSeen().toLong(), today)
        pendingWrite = d.write
        plan = if (d.play && enabled) DayTurnPlan(today, d.fromDay, d.sealed, d.gap, reduce, this) else null
        finishedPlan = null
        return plan
    }

    /** Runs [p]'s clock to the end (from a LaunchedEffect); stores the day when it ends, is skipped or cancelled. */
    suspend fun run(p: DayTurnPlan) {
        if (isFinished(p)) return
        runJob = currentCoroutineContext()[Job]
        try {
            p.clock.animateTo(p.end, tween((p.end / speed.coerceAtLeast(0.1f)).toInt(), easing = LinearEasing))
        } finally {
            finish(p)
        }
    }

    /** Stores the day when nothing plays (first install, same day, clock went back). */
    fun flushWrite() {
        if (plan != null && plan?.let { isFinished(it) } == false) return
        pendingWrite?.let { day ->
            pendingWrite = null
            markSeen(day)
        }
    }

    /** Any touch: the moment jumps to its end state. */
    fun skip() {
        val p = plan ?: return
        if (isFinished(p)) return
        onSkip?.invoke()
        finish(p)
        runJob?.cancel()
    }

    private fun finish(p: DayTurnPlan) {
        if (finishedPlan === p) return
        finishedPlan = p
        finishTick++
        onSkip = null
        pendingWrite = null
        markSeen(p.today)
    }
}

val LocalDayTurn = staticCompositionLocalOf<DayTurnMoment?> { null }

/** Rows and the empty block under the wheel / grid arrive with the turn (rise + blur in, staggered by [index]). */
@Composable
fun Modifier.dayTurnArrive(today: Long, index: Int, blur: androidx.compose.ui.unit.Dp = 6.dp): Modifier {
    val m = LocalDayTurn.current ?: return this
    @Suppress("UNUSED_VARIABLE") val gen = m.finishTick
    val p = m.active(today) ?: return this
    if (p.calm) return this
    // Card slices rise without blur (each slice blurred alone would show its seams).
    return if (blur.value <= 0f) {
        this.graphicsLayer {
            val v = p.arrive(index)
            alpha = v
            translationY = (1f - v) * 14.dp.toPx()
        }
    } else {
        this.mochiBlurReveal(visible = { p.arrive(index) }, blur = blur, rise = 14.dp)
    }
}

/**
 * The small streak line under today's tile ("12 days"): blurs in, its number rolls up by one, blurs away. Drawn in
 * a zero-height layout (no layout change); the caller places it.
 */
@Composable
fun DayTurnStreakLine(plan: DayTurnPlan, streak: Int, modifier: Modifier = Modifier) {
    if (streak <= 0) return
    val from = remember(plan) { DayTurnRules.streakFrom(streak, plan.gap) }
    val rolled by remember(plan) { derivedStateOf { plan.calm || plan.t() >= DayTurnBeats.Roll } }
    val shown = if (rolled) streak else from
    val cs = MochiTheme.colorScheme
    Row(
        modifier
            .clearAndSetSemantics { }
            .then(
                if (plan.calm) {
                    Modifier.mochiBlurReveal(visible = { plan.line() }, blur = 0.dp, rise = 0.dp)
                } else {
                    Modifier.mochiBlurReveal(visible = { plan.line() }, blur = 5.dp, rise = 4.dp)
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        // v0.23.0: the fire emoji does one small pop as the number rolls up (not in the calm version).
        StreakFlame(
            size = 15.dp,
            lit = true,
            pop = if (plan.calm) null else ({ StreakFlameDefaults.bump(plan.t(), DayTurnBeats.Roll - 40f) }),
        )
        MochiCounterText(
            value = shown.toLong(),
            style = AppType.rounded(13.sp, FontWeight.SemiBold),
            color = cs.onSurfaceVariant,
            format = { if (it == 1L) "1 day" else "$it days" },
        )
    }
}
