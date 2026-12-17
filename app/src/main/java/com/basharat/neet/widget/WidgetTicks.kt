package com.basharat.neet.widget

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * v0.25.0 "The badge on your home screen": the timing of a tick made ON the widget (Android 12+ badge mode).
 *
 * The launcher has already flipped the CheckBox and is playing the badge transition by itself (no wait for the app),
 * so the app's job is to store it and then redraw without disturbing that animation:
 *  - the row stays where it is (it is "held" in its old place, open rows above finished ones),
 *  - the ring and "n of m" update at [LandMs] after the tap, as the tick finishes drawing (one redraw),
 *  - after [LingerMs] the finished row moves to the end like in the app (the app lingers 900 ms).
 * Taps in quick succession (several rows, or a double tap on one) share one batch: each new tap restarts the
 * clock, so nothing reorders under a finger that is still ticking. Holds are in memory only (a killed process just
 * means the next redraw uses the plain order) and expire after [HoldMaxMs] in case a batch never finishes.
 */
internal object WidgetTicks {
    const val LandMs = 330L
    const val LingerMs = 1_150L
    const val HoldMaxMs = 4_000L

    private val gate = Any()
    private var seq = 0
    private val held = HashMap<Long, Boolean>()
    private var heldAt = Long.MIN_VALUE / 2

    /** App-side redraws (WidgetSync) wait until this time, so they land on the same beat as the tick's own. */
    @Volatile var quietUntil = 0L
        private set

    /** Writes from widget taps run one at a time, in the order the taps arrived (a double tap ends on its last state). */
    val writes = Mutex()

    var clock: () -> Long = { SystemClock.elapsedRealtime() }

    /**
     * A widget tap on a task whose top-level row ([topId]: the task itself, or its list) was finished
     * ([topWasDone]) before the tap. Returns the batch number for [settle].
     */
    fun begin(topId: Long?, topWasDone: Boolean): Int = synchronized(gate) {
        val now = clock()
        if (now - heldAt > HoldMaxMs) held.clear()
        if (topId != null && topId !in held) held[topId] = topWasDone
        heldAt = now
        quietUntil = now + LandMs
        ++seq
    }

    /** Rows to keep in place, top-level id -> the section it stays in (true = finished). Empty once expired. */
    fun holds(): Map<Long, Boolean> = synchronized(gate) {
        if (held.isEmpty() || clock() - heldAt > HoldMaxMs) emptyMap() else HashMap(held)
    }

    fun isLatest(batch: Int): Boolean = synchronized(gate) { batch == seq }

    /** Ends batch [batch] if it is still the latest: rows are free to move. */
    fun release(batch: Int): Boolean = synchronized(gate) {
        if (batch != seq) return false
        held.clear()
        true
    }

    /** The two redraws of a widget tap (see the class doc); an older batch stops as soon as a newer tap arrives. */
    suspend fun settle(context: Context, batch: Int, startedAt: Long, render: suspend (Context) -> Unit = WidgetRenderer::renderAll) {
        delay((startedAt + LandMs - clock()).coerceAtLeast(0L))
        if (!isLatest(batch)) return
        render(context)
        delay((startedAt + LingerMs - clock()).coerceAtLeast(0L))
        if (!release(batch)) return
        render(context)
    }

    /** Test hook. */
    internal fun reset() = synchronized(gate) {
        held.clear(); seq = 0; heldAt = Long.MIN_VALUE / 2; quietUntil = 0L
        clock = { SystemClock.elapsedRealtime() }
    }
}
