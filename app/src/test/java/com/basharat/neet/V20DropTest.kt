package com.basharat.neet

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.basharat.neet.ui.components.Drop
import com.basharat.neet.ui.components.DropBeats
import com.basharat.neet.ui.components.DropMoment
import com.basharat.neet.ui.components.pressImpulse
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.20.0 "the drop": the beat order, the velocity-matched path and the landing press. Plain JVM, no device. */
class V20DropTest {

    private val density = 3f

    private fun drop(land: Offset, tile: Rect, side: Int = 0): Pair<DropMoment, Drop> {
        val m = DropMoment().apply { this.density = this@V20DropTest.density }
        val d = Drop(
            day = 1L, text = null, pill0 = Rect(60f, 1500f, 660f, 1590f), sheetTop = 1400f,
            sheetLeft = 30f, sheetRight = 1050f, rate = 1f, calm = false,
        )
        d.spot.rect = tile
        d.spot.land = land
        d.spot.side = side
        d.spot.valid = true
        d.size = 30f
        return m to d
    }

    @Test
    fun beatsAreInOrderAndShort() {
        assertTrue(DropBeats.Pinch < DropBeats.WordsOut)
        assertTrue(DropBeats.WordsOut < DropBeats.Round)
        assertTrue(DropBeats.Round < DropBeats.Land)
        assertTrue(DropBeats.Peek < DropBeats.Land)
        // Everything is over by ~0.7 s of base time; the flight itself by 460 ms.
        assertTrue(DropBeats.End <= 720f)
        assertEquals(3, DropBeats.MaxInAir)
    }

    @Test
    fun pathIsContinuousAndVelocityMatchedAtThePinchAndTheApex() {
        val tile = Rect(400f, 300f, 680f, 680f)
        val (m, d) = drop(Offset(540f, 450f), tile)
        val g = DropMoment.Geo()
        fun at(t: Float): DropMoment.Geo = DropMoment.Geo().also { m.geometry(d, t, it) }
        // Starts where the words were.
        m.geometry(d, 0f, g)
        assertEquals(d.pill0.center.x, g.c.x, 0.5f)
        assertEquals(d.pill0.center.y, g.c.y, 0.5f)
        // Continuous position and velocity across the pinch (the rise hands its speed to the flight) and the apex.
        for (t in listOf(DropBeats.Pinch, DropBeats.Pinch + (DropBeats.Land - DropBeats.Pinch) * 0.64f)) {
            val a = at(t - 0.01f)
            val b = at(t + 0.01f)
            assertTrue("position jump at $t", hypot(a.c.x - b.c.x, a.c.y - b.c.y) < 1f)
            assertTrue("velocity jump at $t: ${a.vx},${a.vy} vs ${b.vx},${b.vy}", abs(a.vx - b.vx) < 0.05f && abs(a.vy - b.vy) < 0.05f)
        }
        // Lands exactly on the target, falling (moving down the screen).
        val end = at(DropBeats.Land)
        assertEquals(540f, end.c.x, 0.5f)
        assertEquals(450f, end.c.y, 0.5f)
        assertTrue(end.vy > 0f)
        // Goes over the rim: somewhere before landing it is above the tile's top edge, beside the tile's centre.
        var over = false
        var t = DropBeats.Pinch
        while (t < DropBeats.Land) {
            val p = at(t)
            if (p.c.y < tile.top) over = true
            t += 5f
        }
        assertTrue(over)
        // It has become a round drop by then.
        assertEquals(1f, end.m, 1e-3f)
    }

    @Test
    fun offScreenDayLeavesSideways() {
        val (m, d) = drop(Offset(1200f, 300f), Rect(1200f, 300f, 1400f, 600f), side = 1)
        val end = DropMoment.Geo().also { m.geometry(d, DropBeats.Land, it) }
        assertEquals(1200f, end.c.x, 0.5f)
        assertTrue(end.vx > 0f)
    }

    @Test
    fun pressIsAQuickSpringThatSettles() {
        // Peak (normalised to 1) early, gone by ~0.3 s: Mochi's PressDown token as an impulse response.
        var peakT = 0f
        var peak = 0f
        var t = 0f
        while (t < 320f) {
            val v = pressImpulse(t)
            if (v > peak) { peak = v; peakT = t }
            t += 1f
        }
        assertEquals(1f, peak, 0.01f)
        assertTrue("peak at $peakT", peakT in 25f..60f)
        assertTrue(abs(pressImpulse(200f)) < 0.08f)
        assertEquals(0f, pressImpulse(400f), 0f)
    }
}
