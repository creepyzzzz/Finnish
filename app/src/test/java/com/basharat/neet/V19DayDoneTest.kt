package com.basharat.neet

import com.basharat.neet.ui.components.DayDoneBeats
import com.basharat.neet.ui.components.TickFit
import com.basharat.neet.ui.guide.TickfishRenderer
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.19.0 "the tick swims free": the tick -> fish fit and the beat order. Plain JVM, no device. */
class V19DayDoneTest {

    @Test
    fun fitStartsOnTheBadgeTickAndLandsCloseToIt() {
        val fit = TickFit(TickfishRenderer())
        // b = 0 of the morph is exactly the badge's tick: head end (0.72, 0.36) first, tail end (0.29, 0.52) last.
        assertEquals(0.72f, fit.bx[0], 1e-4f)
        assertEquals(0.36f, fit.by[0], 1e-4f)
        assertEquals(0.29f, fit.bx[fit.n - 1], 1e-4f)
        assertEquals(0.52f, fit.by[fit.n - 1], 1e-4f)
        // The fitted fish spine lies on the tick (mean distance well under the badge's stroke width, 9 %).
        var sum = 0f
        for (i in 0 until fit.n) sum += hypot(fit.fx[i] - fit.bx[i], fit.fy[i] - fit.by[i])
        assertTrue("mean distance ${sum / fit.n}", sum / fit.n < 0.09f)
        assertTrue(fit.k > 0f)
        // Upright, like the badge's tick (no flip or big turn at the handoff).
        assertTrue("theta ${fit.thetaDeg}", kotlin.math.abs(fit.thetaDeg) < 30f)
    }

    @Test
    fun beatsAreInOrder() {
        val b = listOf(
            DayDoneBeats.Lift, DayDoneBeats.Free, DayDoneBeats.Leave, DayDoneBeats.Arrive, DayDoneBeats.LoopEnd,
            DayDoneBeats.End, DayDoneBeats.Finish,
        )
        assertEquals(b.sorted(), b)
        assertTrue(DayDoneBeats.Settle in DayDoneBeats.BendStart..DayDoneBeats.End)
        assertTrue(DayDoneBeats.Land > DayDoneBeats.LandSwim)
    }
}
