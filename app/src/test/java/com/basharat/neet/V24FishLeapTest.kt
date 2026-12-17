package com.basharat.neet

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.basharat.neet.data.settings.AppSettings
import com.basharat.neet.data.settings.toSettings
import com.basharat.neet.data.settings.writeTo
import com.basharat.neet.ui.syllabus.FishLeapMoment
import com.basharat.neet.ui.syllabus.FishLeapRules
import com.basharat.neet.ui.syllabus.LeapPlan
import com.basharat.neet.ui.syllabus.LeapStage
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** v0.24.0: "The fish leaps the row": when it plays, once, at what speed, and every way it is cancelled or skipped. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class V24FishLeapTest {

    private var now = 100_000L
    private lateinit var m: FishLeapMoment

    @Before fun fresh() {
        now = 100_000L
        m = FishLeapMoment().apply { clock = { now } }
    }

    /** The tap that completes "a" (5 of 6 done). */
    private fun completeTap(id: String = "a", done: Int = 5, count: Int = 6) =
        m.onGridTap(id, FishLeapRules.completesRow(done, count, wasDone = false, next = true), next = true, doneBefore = done)

    // ---- the trigger -----------------------------------------------------------------------------------------------

    @Test fun onlyTheTapThatCompletesTheRowCounts_anyColumnCount() {
        assertTrue(FishLeapRules.completesRow(5, 6, wasDone = false, next = true))
        assertFalse(FishLeapRules.completesRow(4, 6, wasDone = false, next = true))
        assertFalse(FishLeapRules.completesRow(5, 6, wasDone = true, next = true))
        assertFalse(FishLeapRules.completesRow(5, 6, wasDone = false, next = false))
        assertFalse(FishLeapRules.completesRow(6, 6, wasDone = false, next = true))
        // Custom columns: fewer, more, one, none.
        assertTrue(FishLeapRules.completesRow(2, 3, wasDone = false, next = true))
        assertTrue(FishLeapRules.completesRow(9, 10, wasDone = false, next = true))
        assertTrue(FishLeapRules.completesRow(0, 1, wasDone = false, next = true))
        assertFalse(FishLeapRules.completesRow(0, 0, wasDone = false, next = true))
    }

    @Test fun reduceMotionOrSwitchOffMeansNothing() {
        assertTrue(FishLeapRules.enabled(setting = true, reduceMotion = false))
        assertFalse(FishLeapRules.enabled(setting = true, reduceMotion = true))
        assertFalse(FishLeapRules.enabled(setting = false, reduceMotion = false))
        m.setting = false
        completeTap()
        assertEquals(LeapStage.Idle, m.stage)
        m.setting = true; m.reduce = true
        completeTap()
        assertEquals(LeapStage.Idle, m.stage)
        m.replay()
        assertFalse(m.demoWanted)
        m.armHome("a")
        assertNull(m.homeRow)
    }

    @Test fun startsOnceWhenTheRowShowsComplete_neverOnRecompositionOrRestore() {
        completeTap()
        assertEquals(LeapStage.Armed, m.stage)
        assertEquals("a", m.rowId)
        assertEquals(5, m.holdFrom)
        m.rowComplete("a", complete = false) // the old state composes once more before Room's write lands
        assertEquals(LeapStage.Armed, m.stage)
        m.rowComplete("a", complete = true)
        assertEquals(LeapStage.Running, m.stage)
        assertTrue(m.active)
        val gen = m.generation
        // The list recomposes / the row scrolls back with the same data: no restart, no replay.
        m.rowComplete("a", complete = true)
        assertEquals(gen, m.generation)
        m.reset()
        m.rowComplete("a", complete = true)
        assertEquals(LeapStage.Idle, m.stage)
        // A fresh process (nothing armed) with an already complete row plays nothing.
        val restored = FishLeapMoment().apply { clock = { now } }
        restored.rowComplete("a", complete = true)
        assertEquals(LeapStage.Idle, restored.stage)
        assertFalse(restored.active)
    }

    @Test fun anArmThatNeverLandsExpires() {
        completeTap()
        now += FishLeapRules.ArmTimeoutMs + 1
        m.rowComplete("a", complete = true)
        assertEquals(LeapStage.Idle, m.stage)
        assertNull(m.rowId)
    }

    @Test fun rapidTickingPlaysOnceAt1_3x() {
        m.speed = 1f
        m.onGridTap("a", completes = false, next = true, doneBefore = 4)
        now += 300
        completeTap()
        assertEquals(1.3f, m.rate, 1e-4f)
        m.rowComplete("a", true)
        // More fast taps: a second row finishing gets no second leap, the running one is not restarted.
        val gen = m.generation
        now += 200
        completeTap(id = "b")
        assertEquals("a", m.rowId)
        assertEquals(gen, m.generation)
        assertEquals(LeapStage.Running, m.stage)
    }

    @Test fun calmTappingPlaysAtTheMotionSpeed() {
        m.speed = 0.8f
        m.onGridTap("a", completes = false, next = true, doneBefore = 4)
        now += 2000
        completeTap()
        assertEquals(0.8f, m.rate, 1e-4f)
        assertFalse(FishLeapRules.rapid(now, 0L))
        assertTrue(FishLeapRules.rapid(1000L, 600L))
        assertFalse(FishLeapRules.rapid(1000L, 300L))
    }

    @Test fun untickCancels_armedGoesQuietRunningFadesOut() {
        completeTap()
        m.onGridTap("a", completes = false, next = false)
        assertEquals(LeapStage.Idle, m.stage)
        completeTap()
        m.rowComplete("a", true)
        m.onGridTap("a", completes = false, next = false)
        assertEquals(LeapStage.Cancel, m.stage)
        // The counter shows the true count at once (no hold while fading).
        assertEquals(1f, m.counterRoll(), 0f)
        // An untick of another row leaves it alone.
        val n = FishLeapMoment().apply { clock = { now } }
        n.onGridTap("a", FishLeapRules.completesRow(5, 6, false, true), true, 5)
        n.rowComplete("a", true)
        n.onGridTap("b", completes = false, next = false)
        assertEquals(LeapStage.Running, n.stage)
    }

    @Test fun theRowShowingIncompleteAgainCancels() {
        completeTap()
        m.rowComplete("a", true)
        m.rowComplete("a", false) // e.g. a column added, or the tick undone elsewhere
        assertEquals(LeapStage.Cancel, m.stage)
    }

    @Test fun rowRecycledOrGoneEndsAtOnce() {
        completeTap()
        m.rowComplete("a", true)
        m.rowGone("b")
        assertEquals(LeapStage.Running, m.stage)
        m.rowGone("a")
        assertEquals(LeapStage.Idle, m.stage)
        assertFalse(m.active)
        assertNull(m.rowId)
    }

    @Test fun theHundredPercentMomentWins() {
        completeTap()
        m.rowComplete("a", true)
        m.armHome("c")
        m.onCelebration()
        assertEquals(LeapStage.Idle, m.stage)
        assertNull(m.homeRow)
    }

    @Test fun toastWaitsForTheDiveWhileLeaping() {
        assertFalse(m.busy())
        assertEquals(0L, m.toastDelayMs())
        completeTap()
        assertTrue(m.busy())
        val expect = ((FishLeapRules.FishIn + FishLeapRules.HopSpan + FishLeapRules.Dive) / m.rate).toLong()
        assertEquals(expect, m.toastDelayMs())
        assertTrue(m.toastDelayMs() <= 1600L)
    }

    // ---- the chapter page (v0.23 travel) ---------------------------------------------------------------------------

    @Test fun tickedOnThePage_playsOnceTheRowIsHome() = runBlocking {
        var covered: String? = "a"
        m.armHome("a")
        assertEquals("a", m.homeRow)
        val job = launch { m.awaitHome { covered } }
        kotlinx.coroutines.delay(250)
        assertFalse(m.homeReady) // still on the page
        covered = null
        kotlinx.coroutines.delay(FishLeapRules.HomeSettleMs + 300)
        assertTrue(m.homeReady)
        m.homeArrived("a", complete = true)
        assertNull(m.homeRow)
        assertEquals(LeapStage.Running, m.stage)
        assertFalse(m.roll) // the counter already read 6/6 on the page: it pops, it does not roll back
        job.join()
    }

    @Test fun pageTickUndoneOrRowNotCompleteOrTimedOutPlaysNothing() = runBlocking {
        m.armHome("a")
        m.disarmHome("a")
        assertNull(m.homeRow)
        m.armHome("a")
        now += FishLeapRules.HomeTimeoutMs + 1
        m.awaitHome { "a" }
        assertNull(m.homeRow)
        // Ready but the row is no longer complete.
        now = 100_000L
        m.armHome("a")
        val job = launch { m.awaitHome { null } }
        kotlinx.coroutines.delay(FishLeapRules.HomeSettleMs + 300)
        m.homeArrived("a", complete = false)
        assertEquals(LeapStage.Idle, m.stage)
        job.join()
    }

    // ---- preview (Settings > Play it now, test hook) ---------------------------------------------------------------

    @Test fun previewPlaysOnTheChosenRowAndIgnoresItsData() {
        m.replay()
        assertTrue(m.demoWanted)
        m.startDemo("p11-3")
        assertFalse(m.demoWanted)
        assertEquals(LeapStage.Running, m.stage)
        assertTrue(m.preview)
        m.rowComplete("p11-3", complete = false) // the preview row is not complete: it keeps playing
        assertEquals(LeapStage.Running, m.stage)
        m.reset()
        m.replay()
        m.startDemo(null) // no row on screen
        assertEquals(LeapStage.Idle, m.stage)
        assertFalse(m.demoWanted)
    }

    // ---- timings ---------------------------------------------------------------------------------------------------

    @Test fun sixBadgesFollowTheSpec() {
        val p = LeapPlan()
        FishLeapRules.plan(6, p)
        assertEquals(6, p.n)
        assertEquals(600f, p.land[0], 0f)
        assertEquals(1150f, p.land[5], 0.5f)
        for (k in 0 until 4) assertTrue("hops get shorter, like a skipping stone", p.dur[k + 1] < p.dur[k])
        assertEquals(1150f + FishLeapRules.Dive, p.impact, 0.5f)
        for (i in 0 until 5) assertTrue(p.shineStart(i + 1) > p.shineStart(i))
        assertTrue(p.end > p.impact + FishLeapRules.Roll - 1f)
        assertTrue(p.end < 1800f)
    }

    @Test fun anyColumnCountStaysBrisk() {
        val p = LeapPlan()
        FishLeapRules.plan(1, p)
        assertEquals(600f + FishLeapRules.Dive, p.impact, 0f)
        FishLeapRules.plan(0, p)
        assertEquals(0, p.n)
        assertTrue(p.end > p.impact)
        FishLeapRules.plan(3, p)
        assertEquals(600f + 2 * FishLeapRules.HopMax, p.land[2], 0.5f)
        FishLeapRules.plan(12, p)
        assertEquals(600f + 11 * FishLeapRules.HopMin, p.land[11], 0.5f)
        FishLeapRules.plan(40, p)
        assertEquals(FishLeapRules.MaxBadges, p.n)
    }

    @Test fun notesRiseEvenlyInsideMochisPitchRange() {
        var last = 0f
        for (k in 1 until 6) {
            val r = FishLeapRules.noteRate(k, 6)
            assertTrue(r > last)
            assertTrue(r in 0.88f..1.14f)
            last = r
        }
        assertEquals(FishLeapRules.NoteLow, FishLeapRules.noteRate(1, 6), 1e-4f)
        assertEquals(FishLeapRules.NoteHigh, FishLeapRules.noteRate(5, 6), 1e-4f)
        assertTrue(FishLeapRules.NoteDive in 0.88f..1.14f)
    }

    @Test fun counterIsAtRestWhenNothingPlays() {
        assertEquals(1f, m.counterRoll(), 0f)
        assertEquals(0f, m.counterPop(), 0f)
    }

    // ---- setting ---------------------------------------------------------------------------------------------------

    @Test fun settingDefaultsOnAndRoundTrips() {
        assertTrue(AppSettings().fishLeap)
        assertTrue(emptyPreferences().toSettings().fishLeap)
        val p = mutablePreferencesOf()
        AppSettings(fishLeap = false).writeTo(p)
        assertFalse(p.toSettings().fishLeap)
        assertTrue(AppSettings(fishLeap = false).keepState().fishLeap) // Reset to Defaults turns it back on
    }
}
