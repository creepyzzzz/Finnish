package com.basharat.neet

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.basharat.neet.data.settings.AppSettings
import com.basharat.neet.data.settings.toSettings
import com.basharat.neet.data.settings.writeTo
import com.basharat.neet.ui.components.DayTurnMoment
import com.basharat.neet.ui.components.DayTurnRules
import com.basharat.neet.ui.components.DayTurnSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** v0.22.0: "The day turns over" plays once per new day, never on first install, and spins at most a week. */
class V22DayTurnTest {

    private val today = 20_440L

    @Before fun fresh() = DayTurnSession.forget()

    @Test fun firstInstallPlaysNothingAndStoresToday() {
        val d = DayTurnRules.decide(0, today)
        assertFalse(d.play)
        assertEquals(today, d.write)
    }

    @Test fun sameDayPlaysNothingAndWritesNothing() {
        val d = DayTurnRules.decide(today, today)
        assertFalse(d.play)
        assertNull(d.write)
    }

    @Test fun clockWentBackFollowsTheClockQuietly() {
        val d = DayTurnRules.decide(today + 2, today)
        assertFalse(d.play)
        assertEquals(today, d.write)
    }

    @Test fun nextDayTurnsFromYesterdayAndSealsIt() {
        val d = DayTurnRules.decide(today - 1, today)
        assertTrue(d.play)
        assertEquals(today - 1, d.fromDay)
        assertTrue(d.sealed)
        assertEquals(1, d.gap)
        assertEquals(today, d.write)
    }

    @Test fun skippedDaysTurnOnceFromTheLastDaySeen() {
        val d = DayTurnRules.decide(today - 4, today)
        assertTrue(d.play)
        assertEquals(today - 4, d.fromDay)
        assertTrue(d.sealed)
        assertEquals(4, d.gap)
    }

    @Test fun longGapSpinsAtMostAWeekAndSealsNothing() {
        val d = DayTurnRules.decide(today - 40, today)
        assertTrue(d.play)
        assertEquals(today - DayTurnRules.MaxSpin, d.fromDay)
        assertFalse(d.sealed)
        assertEquals(40, d.gap)
    }

    @Test fun streakRollsByOneOnlyAfterYesterdayAndNeverThroughZero() {
        assertEquals(11, DayTurnRules.streakFrom(12, 1))
        assertEquals(1, DayTurnRules.streakFrom(1, 1)) // no "0 days"
        assertEquals(3, DayTurnRules.streakFrom(3, 4)) // several days away: shown as is
    }

    @Test fun lastSeenDayIsSavedAndSurvivesReset() {
        assertEquals(0, emptyPreferences().toSettings().lastSeenDay)
        assertTrue(AppSettings().dayTurn)
        val p = mutablePreferencesOf()
        AppSettings(lastSeenDay = 20_439, dayTurn = false).writeTo(p)
        val back = p.toSettings()
        assertEquals(20_439, back.lastSeenDay)
        assertFalse(back.dayTurn)
        val reset = back.keepState()
        assertEquals(20_439, reset.lastSeenDay) // Reset to Defaults must not replay it
        assertTrue(reset.dayTurn)
    }

    private fun moment(lastSeen: Int, seen: MutableList<Long>) = DayTurnMoment().apply {
        this.lastSeen = { lastSeen }
        markSeen = { seen += it }
        todayShown = { true }
    }

    @Test fun playsOncePerDayAndStoresTheDayWhenSkipped() {
        val seen = mutableListOf<Long>()
        val m = moment((today - 1).toInt(), seen)
        val p = m.begin(today)
        assertNotNull(p)
        // Recomposition on the same day returns the same plan (idempotent), nothing stored yet.
        assertSame(p, m.begin(today))
        assertTrue(seen.isEmpty())
        m.skip()
        assertTrue(p!!.finished)
        assertEquals(p.end, p.t())
        assertEquals(listOf(today), seen)
        // Same day again (Today scrolled back in, tab switch): nothing.
        assertNull(m.begin(today))
        m.skip()
        assertEquals(listOf(today), seen)
    }

    @Test fun firstInstallMomentStoresTodayWithoutPlaying() {
        val seen = mutableListOf<Long>()
        val m = moment(0, seen)
        assertNull(m.begin(today))
        m.flushWrite()
        assertEquals(listOf(today), seen)
    }

    @Test fun waitsUntilTodayIsOnScreen() {
        val seen = mutableListOf<Long>()
        var shown = false
        val m = moment((today - 1).toInt(), seen).apply { todayShown = { shown } }
        assertNull(m.begin(today))
        shown = true
        assertNotNull(m.begin(today))
    }

    @Test fun switchedOffOrCalm() {
        val seen = mutableListOf<Long>()
        val off = moment((today - 1).toInt(), seen).apply { enabled = false }
        assertNull(off.begin(today))
        off.flushWrite()
        assertEquals(listOf(today), seen)
        DayTurnSession.forget()
        val calm = moment((today - 1).toInt(), seen).apply { reduce = true }
        val p = calm.begin(today)
        assertNotNull(p)
        assertTrue(p!!.calm)
        assertEquals(1f, p.arrive(0)) // calm: the list never hides
    }

    @Test fun beatsAreOrdered() {
        val b = com.basharat.neet.ui.components.DayTurnBeats
        assertTrue(b.SealEnd <= b.TurnStart)
        assertTrue(b.TurnStart < b.LineIn && b.LineIn < b.Roll && b.Roll < b.LineOut && b.LineOut + b.LineOutFor <= b.End)
        assertTrue(b.CalmOut < b.CalmEnd)
    }
}
