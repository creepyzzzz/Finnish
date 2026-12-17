package com.basharat.neet

import android.graphics.drawable.AnimatedStateListDrawable
import android.view.LayoutInflater
import android.widget.CheckBox
import android.widget.FrameLayout
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.test.core.app.ApplicationProvider
import com.basharat.neet.data.db.TaskEntity
import com.basharat.neet.data.settings.AppSettings
import com.basharat.neet.data.settings.toSettings
import com.basharat.neet.data.settings.writeTo
import com.basharat.neet.ui.components.Drop
import com.basharat.neet.ui.components.DropBeats
import com.basharat.neet.ui.components.DropMoment
import com.basharat.neet.ui.components.DropSpot
import com.basharat.neet.widget.WidgetLook
import com.basharat.neet.widget.WidgetModel
import com.basharat.neet.widget.WidgetRow
import com.basharat.neet.widget.WidgetTicks
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * v0.25.0: "The badge on your home screen" (widget ticks that play in the launcher, rows held in place while they
 * play, the redraw beats, every way a batch ends) and the refined drop (visibility, pasted lists, Reduce Motion).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class V25WidgetBadgeTest {

    @Before fun fresh() = WidgetTicks.reset()
    @After fun clean() = WidgetTicks.reset()

    private fun task(id: Long, done: Boolean = false, parent: Long? = null, order: Double = id.toDouble(), minute: Int? = null) =
        TaskEntity(id = id, title = "t$id", dueEpochDay = 0L, completedAt = if (done) 1L else null, createdAt = 0L, orderKey = order, parentId = parent, dueMinute = minute)

    private fun ids(m: WidgetModel) = m.rows.map { it.id }

    // ---- rows held in place ------------------------------------------------------------------------------------

    @Test fun aFinishedTaskMovesToTheEndOnlyOnceReleased() {
        val tasks = listOf(task(1, done = true), task(2), task(3))
        assertEquals(listOf(2L, 3L, 1L), ids(WidgetModel.from(tasks)))
        // Ticked on the widget a moment ago: stays first (its badge is still playing there).
        assertEquals(listOf(1L, 2L, 3L), ids(WidgetModel.from(tasks, mapOf(1L to false))))
    }

    @Test fun anUntickedTaskStaysInDoneUntilReleased() {
        // Shown as [2, 3, 1] with 1 finished; 1 is unticked on the widget.
        assertEquals(listOf(2L, 3L, 1L), ids(WidgetModel.from(listOf(task(1, done = true), task(2), task(3)))))
        val now = listOf(task(1), task(2), task(3))
        assertEquals(listOf(2L, 3L, 1L), ids(WidgetModel.from(now, mapOf(1L to true))))
        assertEquals(listOf(1L, 2L, 3L), ids(WidgetModel.from(now)))
    }

    @Test fun aListFinishedByItsLastSubtaskKeepsItsSubtasksWhileHeld() {
        val tasks = listOf(task(10, done = true), task(11, done = true, parent = 10), task(12, done = true, parent = 10), task(20))
        // Released: the finished list folds to the end.
        assertEquals(listOf(20L, 10L), ids(WidgetModel.from(tasks)))
        // Held open: header + both subtasks stay where the finger was.
        val held = WidgetModel.from(tasks, mapOf(10L to false))
        assertEquals(listOf(10L, 11L, 12L, 20L), ids(held))
        val header = held.rows.first() as WidgetRow.Header
        assertEquals(2, header.done)
        assertEquals(2, header.total)
        // The counts are always the truth (held is only about where rows sit).
        assertEquals(1, held.openCount) // only task 20 is open
    }

    @Test fun everyTaskDoneAndAnEmptyList() {
        val all = WidgetModel.from(listOf(task(1, done = true), task(2, done = true)))
        assertEquals(0, all.openCount)
        assertEquals(2, all.total)
        val empty = WidgetModel.from(emptyList())
        assertTrue(empty.rows.isEmpty())
        assertEquals(0, empty.total)
    }

    // ---- the batch: hold, beats, release -----------------------------------------------------------------------

    @Test fun holdsExpireAndNeverStick() {
        var now = 1_000L
        WidgetTicks.clock = { now }
        WidgetTicks.begin(5L, topWasDone = false)
        assertEquals(mapOf(5L to false), WidgetTicks.holds())
        assertEquals(1_000L + WidgetTicks.LandMs, WidgetTicks.quietUntil)
        now += WidgetTicks.HoldMaxMs + 1
        assertTrue(WidgetTicks.holds().isEmpty())
        // A later tap starts fresh: the stale hold is dropped.
        WidgetTicks.begin(6L, topWasDone = true)
        assertEquals(mapOf(6L to true), WidgetTicks.holds())
    }

    @Test fun aDoubleTapKeepsTheRowsFirstPlaceAndOnlyTheLastTapRedraws() = runTest {
        WidgetTicks.clock = { testScheduler.currentTime }
        val renders = ArrayList<Pair<Long, Map<Long, Boolean>>>()
        val render: suspend (android.content.Context) -> Unit = { renders += testScheduler.currentTime to WidgetTicks.holds() }
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val a = WidgetTicks.begin(1L, topWasDone = false)
        val first = async { WidgetTicks.settle(ctx, a, 0L, render) }
        testScheduler.advanceTimeBy(80)
        // Second tap on the same row (it was ticked by the first tap): its first state is kept.
        val b = WidgetTicks.begin(1L, topWasDone = true)
        val second = async { WidgetTicks.settle(ctx, b, 80L, render) }
        awaitAll(first, second)
        // The first batch never redrew; the second redrew once on the beat (row held) and once to release it.
        assertEquals(2, renders.size)
        assertEquals(80L + WidgetTicks.LandMs, renders[0].first)
        assertEquals(mapOf(1L to false), renders[0].second)
        assertEquals(80L + WidgetTicks.LingerMs, renders[1].first)
        assertTrue(renders[1].second.isEmpty())
    }

    @Test fun ticksOnSeveralRowsShareOneBatch() = runTest {
        WidgetTicks.clock = { testScheduler.currentTime }
        var count = 0
        val render: suspend (android.content.Context) -> Unit = { count++ }
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val jobs = (1L..3L).map { id ->
            val start = testScheduler.currentTime
            val batch = WidgetTicks.begin(id, topWasDone = false)
            val j = async { WidgetTicks.settle(ctx, batch, start, render) }
            testScheduler.advanceTimeBy(200)
            j
        }
        assertEquals(mapOf(1L to false, 2L to false, 3L to false), WidgetTicks.holds())
        awaitAll(*jobs.toTypedArray())
        // Earlier batches stop at their first beat check once a newer tap arrived; only the last one redraws twice
        // (the first one already passed its beat when the second tap came: 1 + 2 = 3 at most).
        assertTrue("renders = $count", count in 2..3)
        assertTrue(WidgetTicks.holds().isEmpty())
    }

    // ---- when the badge is used ----------------------------------------------------------------------------------

    @Test fun badgeModeNeedsAndroid12TheSwitchAndNoReduceMotion() {
        assertTrue(WidgetLook.badgeMode(AppSettings(), 31))
        assertTrue(WidgetLook.badgeMode(AppSettings(), 35))
        assertFalse(WidgetLook.badgeMode(AppSettings(), 30))
        assertFalse(WidgetLook.badgeMode(AppSettings(widgetBadge = false), 35))
        assertFalse(WidgetLook.badgeMode(AppSettings(reduceMotion = true), 35))
    }

    @Test fun widgetTicksSettingIsStoredAndDefaultsOn() {
        assertTrue(AppSettings().widgetBadge)
        assertTrue(emptyPreferences().toSettings().widgetBadge)
        val p = mutablePreferencesOf()
        AppSettings(widgetBadge = false).writeTo(p)
        assertFalse(p.toSettings().widgetBadge)
        assertTrue(AppSettings(widgetBadge = false).keepState().widgetBadge)
    }

    // ---- the launcher's views ------------------------------------------------------------------------------------

    @Test fun rowCheckIsA48dpCheckBoxWithTheAnimatedBadge() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val v = LayoutInflater.from(ctx).inflate(R.layout.glance_check_box_view, FrameLayout(ctx), false)
        assertTrue(v is CheckBox)
        val cb = v as CheckBox
        assertEquals("glanceCompoundButton", cb.tag)
        assertTrue(cb.buttonDrawable is AnimatedStateListDrawable)
        assertTrue(cb.foreground is AnimatedStateListDrawable)
        val px = (48 * ctx.resources.displayMetrics.density).toInt()
        assertEquals(px, cb.buttonDrawable!!.intrinsicWidth)
        assertEquals(px, cb.foreground!!.intrinsicWidth)
        cb.isChecked = true
        cb.isChecked = false
        cb.isChecked = true
        assertTrue(cb.isChecked)
    }

    @Test fun doneMedalIsNotTouchable() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val cb = LayoutInflater.from(ctx).inflate(R.layout.widget_done_badge, FrameLayout(ctx), false) as CheckBox
        assertFalse(cb.isClickable)
        assertFalse(cb.isFocusable)
        assertTrue(cb.buttonDrawable is AnimatedStateListDrawable)
        assertNotNull(cb.foreground)
    }

    @Test fun everyBadgeDrawableInflates() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        listOf(
            R.drawable.widget_badge_tick_in, R.drawable.widget_badge_tick_out, R.drawable.widget_badge_tick_in_mark,
            R.drawable.widget_badge_tick_out_mark, R.drawable.widget_done_in, R.drawable.widget_done_out,
            R.drawable.widget_done_in_mark, R.drawable.widget_done_out_mark,
        ).forEach { assertNotNull(ctx.getDrawable(it)) }
    }

    // ---- the drop (v0.25.0 refinements) --------------------------------------------------------------------------

    private fun spot(landY: Float, side: Int = 0) = DropSpot().apply {
        rect = Rect(400f, landY - 60f, 520f, landY + 60f); land = Offset(460f, landY); this.side = side; valid = true
    }

    @Test fun dropNeverLandsUnderTheBarOrBehindTheSheet() {
        val m = DropMoment().apply { density = 3f; topLimit = 300f }
        val sheet = Rect(0f, 1400f, 1080f, 2200f)
        assertTrue(m.landVisible(spot(600f), sheet))
        assertFalse(m.landVisible(spot(250f), sheet)) // under the top bar
        assertFalse(m.landVisible(spot(1450f), sheet)) // behind the + sheet
        assertTrue(m.landVisible(spot(1450f), Rect.Zero)) // sheet closed
        assertTrue(m.landVisible(spot(100f, side = 1), sheet)) // off-screen day: leaves past the wheel's edge
    }

    @Test fun reduceMotionMeansNoDrop() {
        val m = DropMoment().apply { density = 3f; reduce = true }
        assertEquals(com.basharat.neet.ui.components.DropKind.None, m.launch(1L, null, null))
    }

    @Test fun aDropCarryingSeveralTasksHoldsThePlannedMarkForAllOfThem() {
        val m = DropMoment().apply { density = 3f }
        val d = Drop(day = 7L, text = null, pill0 = Rect(60f, 1500f, 660f, 1590f), sheetTop = 1400f, sheetLeft = 30f, sheetRight = 1050f, rate = 1f, calm = false)
        d.spot.copyFrom(spot(600f))
        d.count = 3
        m.drops += d
        assertEquals(3, m.pending(7L))
        d.landed = true
        assertEquals(0, m.pending(7L))
        assertTrue(DropBeats.JoinMs < DropBeats.Pinch)
    }
}
