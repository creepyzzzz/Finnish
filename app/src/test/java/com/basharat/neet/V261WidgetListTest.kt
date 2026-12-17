package com.basharat.neet

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.appwidget.runComposition
import androidx.test.core.app.ApplicationProvider
import com.basharat.neet.data.db.TaskEntity
import com.basharat.neet.data.settings.ThemeMode
import com.basharat.neet.widget.TodayWidget
import com.basharat.neet.widget.TodayWidgetReceiver
import com.basharat.neet.widget.WidgetInk
import com.basharat.neet.widget.WidgetList
import com.basharat.neet.widget.WidgetLook
import com.basharat.neet.widget.WidgetModel
import com.basharat.neet.widget.WidgetRow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * v0.26.1: the widget list is a real launcher ListView again (scrolls, no row cap, no "+ N more"), every task and
 * subtask row shows its circle, and ticks are broadcasts to TodayWidgetReceiver (no activity, so no app flash).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class V261WidgetListTest {
    private val ctx: android.content.Context get() = ApplicationProvider.getApplicationContext()

    private fun task(id: Long, done: Boolean = false, parent: Long? = null, title: String = "t$id") =
        TaskEntity(id = id, title = title, dueEpochDay = 0L, completedAt = if (done) 1L else null, createdAt = 0L, orderKey = id.toDouble(), parentId = parent)

    private fun look(badge: Boolean) = WidgetLook(ThemeMode.System, Color(0xFF5856D6), Color(0xFF5E5CE6), badge = badge)

    /** 30 tasks, a "Study" list with 6 subtasks, 3 finished tasks: 41 rows, far more than fit. */
    private val longDay: List<TaskEntity> =
        (1L..30L).map { task(it) } +
            task(100, title = "Study") + (101L..106L).map { task(it, parent = 100, title = "Subtask $it with a long title that wraps onto two lines") } +
            (200L..202L).map { task(it, done = true) }

    @OptIn(ExperimentalGlanceApi::class)
    private fun render(tasks: List<TaskEntity>, badge: Boolean): RemoteViews = runBlocking {
        // v0.26.2: the list's adapter and template are put on the root by WidgetRenderer, so render through it.
        com.basharat.neet.widget.WidgetRenderer.composeViews(
            context = ctx,
            glanceId = Class.forName("androidx.glance.appwidget.AppWidgetId").getConstructor(Int::class.javaPrimitiveType).newInstance(7) as androidx.glance.GlanceId,
            options = Bundle(),
            sizes = listOf(DpSize(300.dp, 320.dp)),
            tasks = tasks,
            look = look(badge),
            held = emptyMap(),
            gen = 0,
            appWidgetId = 7,
            provider = ComponentName(ctx, TodayWidgetReceiver::class.java),
        )
    }

    /** Every object reachable inside [rv] through RemoteViews / RemoteResponse fields (reflection). */
    private fun reach(rv: RemoteViews): List<Any> {
        val out = ArrayList<Any>()
        val seen = java.util.IdentityHashMap<Any, Boolean>()
        fun go(o: Any?, depth: Int) {
            if (o == null || depth > 80 || seen.put(o, true) != null) return
            when (o) {
                is PendingIntent, is Intent -> { out += o; return }
                is Collection<*> -> { o.forEach { go(it, depth + 1) }; return }
                is Map<*, *> -> { o.values.forEach { go(it, depth + 1) }; return }
                is Array<*> -> { o.forEach { go(it, depth + 1) }; return }
                is android.util.SparseArray<*> -> { for (i in 0 until o.size()) go(o.valueAt(i), depth + 1); return }
            }
            val cls = o.javaClass
            if (!cls.name.startsWith("android.widget.RemoteViews") && !cls.name.startsWith("android.widget.RemoteResponse")) return
            out += o
            var c: Class<*>? = cls
            while (c != null && c != Any::class.java) {
                for (f in c.declaredFields) {
                    if (java.lang.reflect.Modifier.isStatic(f.modifiers) || f.type.isPrimitive) continue
                    runCatching { f.isAccessible = true; go(f.get(o), depth + 1) }
                }
                c = c.superclass
            }
        }
        go(rv, 0)
        return out
    }

    private fun items(rv: RemoteViews): RemoteViews.RemoteCollectionItems {
        // The list's adapter items (API 35 also keeps the same items in its collection cache, so they may appear twice).
        val all = reach(rv).filterIsInstance<RemoteViews.RemoteCollectionItems>()
        assertTrue("a list", all.isNotEmpty())
        assertEquals("one set of rows", 1, all.map { it.itemCount }.distinct().size)
        return all.first()
    }

    // ---- all rows reachable ---------------------------------------------------------------------------------------

    private fun allRowsReachable(badge: Boolean) {
        val rows = WidgetModel.from(longDay).rows
        val list = items(render(longDay, badge))
        assertEquals("every row is in the scrolling list (no cap)", rows.size, list.itemCount)
        for (i in rows.indices) assertEquals(WidgetList.stableId(rows[i]), list.getItemId(i))
        assertTrue(list.hasStableIds())
        // The last finished task and the last subtask are there too.
        assertTrue(rows.any { it.id == 202L } && rows.any { it.id == 106L })
        // No "+ N more" row: the string is gone, and nothing in the widget says "more".
        assertEquals(0, ctx.resources.getIdentifier("widget_more", "string", ctx.packageName))
    }

    @Test fun badgeListHasEveryRow() = allRowsReachable(badge = true)

    @Test fun imageCircleListHasEveryRow() = allRowsReachable(badge = false)

    // ---- every row has a circle -----------------------------------------------------------------------------------

    private fun everyRowHasACircle(badge: Boolean) {
        val tasks = listOf(task(1), task(2, done = true)) +
            task(10, title = "Study") + listOf(
                task(11, parent = 10, title = "Revise Rotational Motion and Complete it"),
                task(12, parent = 10, title = "Solve Rotational Special Questions and it's PYQ."),
                task(13, parent = 10, title = "Revise Moleconcept and Solutions and solve it's Mastery"),
                task(14, parent = 10, done = true),
            )
        val rows = WidgetModel.from(tasks).rows
        val list = items(render(tasks, badge))
        var circles = 0
        for (i in rows.indices) {
            val row = rows[i]
            val v = list.getItemView(i).apply(ctx, FrameLayout(ctx))
            val t = when (row) {
                is WidgetRow.Plain -> row.task
                is WidgetRow.Sub -> row.task
                is WidgetRow.Header -> { assertTrue(v.findViewById<View>(R.id.widget_row_box) == null); continue }
            }
            val done = t.completedAt != null
            if (badge) {
                val cb = v.findViewById<CheckBox>(R.id.widget_row_box)
                assertNotNull("row ${t.id} has its CheckBox", cb)
                assertEquals(View.VISIBLE, cb.visibility)
                assertEquals(done, cb.isChecked)
                // Untinted, the ring is white on white (the v0.26 bug): every row carries its own tint.
                assertNotNull("row ${t.id} circle is tinted", cb.buttonTintList)
                assertNotNull(cb.buttonDrawable)
            } else {
                val img = v.findViewById<ImageView>(R.id.widget_row_circle)
                assertNotNull("row ${t.id} has its circle", img)
                assertEquals(View.VISIBLE, img.visibility)
                assertNotNull(img.drawable)
                assertNotNull("row ${t.id} circle is tinted", img.colorFilter)
                assertEquals(if (done) View.VISIBLE else View.GONE, v.findViewById<View>(R.id.widget_row_tick).visibility)
            }
            circles++
        }
        assertEquals("one circle per task and subtask", tasks.count { it.id != 10L }, circles)
    }

    @Test fun everyBadgeRowHasItsCircle() = everyRowHasACircle(badge = true)

    @Test fun everyImageRowHasItsCircleToo() = everyRowHasACircle(badge = false)

    // ---- tick intents are broadcasts, not activities ---------------------------------------------------------------

    private fun ticksAreBroadcasts(badge: Boolean) {
        val tasks = listOf(task(1), task(2, done = true), task(3), task(4, parent = 3), task(5, parent = 3, done = true))
        val found = reach(render(tasks, badge))
        val pis = found.filterIsInstance<PendingIntent>()
        // The list's click template: a mutable broadcast straight to the widget receiver.
        val templates = pis.filter { shadowOf(it).savedIntent.action == WidgetList.ACTION_ROW }
        assertTrue(templates.isNotEmpty())
        templates.forEach {
            assertTrue("template must be a broadcast", shadowOf(it).isBroadcast)
            assertFalse(shadowOf(it).isActivity)
            assertEquals(TodayWidgetReceiver::class.java.name, shadowOf(it).savedIntent.component?.className)
            assertTrue("template must be mutable", shadowOf(it).flags and PendingIntent.FLAG_MUTABLE != 0)
        }
        // One tick fill-in per tickable row: tasks 1, 2 and list 3's two subtasks, each carrying its task id.
        val ticks = found.filterIsInstance<Intent>().filter { it.getIntExtra(WidgetList.EXTRA_KIND, 0) == WidgetList.KIND_TICK }
        assertEquals(setOf(1L, 2L, 4L, 5L), ticks.map { it.getLongExtra(WidgetList.EXTRA_TASK, -1) }.toSet())
        if (!badge) {
            assertEquals(false, ticks.first { it.getLongExtra(WidgetList.EXTRA_TASK, -1) == 2L }.getBooleanExtra(WidgetList.EXTRA_SET, true))
        } else {
            // Badge CheckBoxes: the launcher adds EXTRA_CHECKED; no fixed state rides along.
            assertTrue(ticks.none { it.hasExtra(WidgetList.EXTRA_SET) })
        }
        // No trampoline and no Glance callback activity anywhere.
        pis.forEach { assertFalse(shadowOf(it).savedIntent.component?.className.orEmpty().contains("Trampoline")) }
        // The header and + still open the app directly.
        val opens = pis.filter { shadowOf(it).isActivity }.mapNotNull { shadowOf(it).savedIntent.component?.className }
        assertTrue(opens.any { it.endsWith("MainActivity") })
        assertTrue(opens.any { it.endsWith("QuickAddActivity") })
        // Row text taps carry "open" and the task id (the receiver opens the app on Today).
        val rowOpens = found.filterIsInstance<Intent>().filter { it.getIntExtra(WidgetList.EXTRA_KIND, 0) == WidgetList.KIND_OPEN }
        assertTrue(rowOpens.map { it.getLongExtra(WidgetList.EXTRA_TASK, -1) }.containsAll(listOf(1L, 2L, 3L, 4L, 5L)))
    }

    @Test fun badgeTicksAreBroadcasts() = ticksAreBroadcasts(badge = true)

    @Test fun imageCircleTicksAreBroadcasts() = ticksAreBroadcasts(badge = false)

    @Test fun aRowTextTapOpensTheAppOnToday() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        TodayWidgetReceiver().onReceive(app, Intent(app, TodayWidgetReceiver::class.java).setAction(WidgetList.ACTION_ROW).putExtras(WidgetList.openFill(5L)))
        val started = shadowOf(app).nextStartedActivity
        assertEquals(MainActivity::class.java.name, started.component?.className)
        assertEquals(5L, started.getLongExtra(MainActivity.EXTRA_OPEN_TASK, -1))
    }

    @Test fun anOrderChangeSwapsTheList() {
        val model = WidgetModel.from(listOf(task(1)))
        val ink = WidgetInk.of(look(true))
        val a = WidgetList.views(ctx, 7, model, ink, small = false, gen = 0)
        val b = WidgetList.views(ctx, 7, model, ink, small = false, gen = 1)
        assertTrue(a.layoutId != b.layoutId)
    }
}
