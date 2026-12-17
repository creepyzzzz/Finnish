package com.basharat.neet

import android.app.PendingIntent
import android.content.ComponentName
import android.os.Bundle
import android.widget.RemoteViews
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.appwidget.runComposition
import androidx.test.core.app.ApplicationProvider
import com.basharat.neet.data.db.TaskEntity
import com.basharat.neet.data.settings.ThemeMode
import com.basharat.neet.ui.components.DropKind
import com.basharat.neet.ui.components.DropMoment
import com.basharat.neet.ui.components.DropSpot
import com.basharat.neet.ui.components.DropTarget
import com.basharat.neet.widget.TodayWidget
import com.basharat.neet.widget.TodayWidgetReceiver
import com.basharat.neet.widget.WidgetFit
import com.basharat.neet.widget.WidgetLook
import com.basharat.neet.widget.WidgetModel
import com.basharat.neet.widget.WidgetRowsGen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * v0.26.0: widget ticks run with no activity (no Glance collection, so no ActionTrampolineActivity), the rows that fit
 * plus "+ N more", the row-order generation; and the drop always flies (v0.25's landVisible gate removed).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class V26WidgetTickTest {
    private val ctx: android.content.Context get() = ApplicationProvider.getApplicationContext()

    private fun task(id: Long, done: Boolean = false, parent: Long? = null, title: String = "t$id") =
        TaskEntity(id = id, title = title, dueEpochDay = 0L, completedAt = if (done) 1L else null, createdAt = 0L, orderKey = id.toDouble(), parentId = parent)

    // ---- widget: ticks are broadcasts ----------------------------------------------------------------------------

    @OptIn(ExperimentalGlanceApi::class)
    private fun render(tasks: List<TaskEntity>, badge: Boolean, size: DpSize = DpSize(300.dp, 320.dp)): RemoteViews = runBlocking {
        val look = WidgetLook(ThemeMode.System, Color(0xFF5856D6), Color(0xFF5E5CE6), badge = badge)
        TodayWidget(tasks, look, emptyMap(), 0).runComposition(
            context = ctx,
            // Glance's own AppWidgetId (internal): getGlanceIdBy needs a bound widget, which Robolectric has not.
            id = Class.forName("androidx.glance.appwidget.AppWidgetId").getConstructor(Int::class.javaPrimitiveType).newInstance(7) as androidx.glance.GlanceId,
            options = Bundle(),
            sizes = listOf(size),
            state = null,
            lambdaReceiver = ComponentName(ctx, TodayWidgetReceiver::class.java),
        ).first()
    }

    /** Every PendingIntent and RemoteViews action class inside [rv], nested views included (reflection). */
    private fun walk(rv: RemoteViews): Pair<List<PendingIntent>, Set<String>> {
        val pis = ArrayList<PendingIntent>()
        val names = HashSet<String>()
        val seen = java.util.IdentityHashMap<Any, Boolean>()
        fun go(o: Any?, depth: Int) {
            if (o == null || depth > 60 || seen.put(o, true) != null) return
            when (o) {
                is PendingIntent -> { pis += o; return }
                is Collection<*> -> { o.forEach { go(it, depth + 1) }; return }
                is Map<*, *> -> { o.values.forEach { go(it, depth + 1) }; return }
                is Array<*> -> { o.forEach { go(it, depth + 1) }; return }
                is android.util.SparseArray<*> -> { for (i in 0 until o.size()) go(o.valueAt(i), depth + 1); return }
            }
            val cls = o.javaClass
            if (!cls.name.startsWith("android.widget.RemoteViews") && !cls.name.startsWith("android.widget.RemoteResponse")) return
            names += cls.name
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
        return pis to names
    }

    private fun assertTicksAreBroadcasts(badge: Boolean) {
        val tasks = listOf(task(1), task(2, done = true), task(3), task(4, parent = 3), task(5, parent = 3, done = true))
        val (pis, names) = walk(render(tasks, badge))
        val ticks = pis.filter { shadowOf(it).savedIntent.component?.className?.endsWith("ActionCallbackBroadcastReceiver") == true }
        // 4 tickable rows: task 1, list 3's two subtasks, finished task 2.
        assertTrue("tick intents: ${ticks.size}", ticks.size >= 4)
        ticks.forEach { assertTrue("a tick must be a broadcast", shadowOf(it).isBroadcast); assertFalse(shadowOf(it).isActivity) }
        // No trampoline activity anywhere, and no collection (its template would be an activity).
        pis.forEach { assertFalse(shadowOf(it).savedIntent.component?.className.orEmpty().contains("Trampoline")) }
        val collectionActions = listOf("SetPendingIntentTemplate", "SetRemoteCollectionItemListAdapterAction", "SetRemoteViewsAdapterIntent", "SetRemoteViewsAdapterList")
        assertFalse(names.toString(), names.any { n -> collectionActions.any { n.endsWith("$" + it) } })
        // Taps that open the app still start activities directly.
        val opens = pis.filter { shadowOf(it).isActivity }.mapNotNull { shadowOf(it).savedIntent.component?.className }
        assertTrue(opens.any { it.endsWith("MainActivity") })
        assertTrue(opens.any { it.endsWith("QuickAddActivity") })
    }

    @Test fun badgeTickIsABroadcastNotAnActivity() = assertTicksAreBroadcasts(badge = true)

    @Test fun imageCircleTickIsABroadcastToo() = assertTicksAreBroadcasts(badge = false)

    @Test fun longListShowsWhatFitsAndAMoreRow() {
        val tasks = (1L..14L).map { task(it) }
        val rows = WidgetModel.from(tasks).rows
        val shown = WidgetFit.visible(rows, 300f, 320f, 1f, small = false)
        assertTrue(shown in 1 until rows.size)
        assertEquals(rows.size - shown, WidgetFit.hiddenCount(rows, shown))
        // Larger font = fewer rows; a tall widget never shows more than Glance's 10 children.
        assertTrue(WidgetFit.visible(rows, 300f, 320f, 1.4f, small = false) <= shown)
        assertTrue(WidgetFit.visible(rows, 300f, 2000f, 1f, small = false) <= WidgetFit.MaxRows)
        // A short list fits whole: no "more" row.
        val few = WidgetModel.from(tasks.take(2)).rows
        assertEquals(2, WidgetFit.visible(few, 300f, 320f, 1f, small = false))
        // Every size class shows at least one row, and the rendered widget has a "+ N more" row.
        assertTrue(WidgetFit.visible(rows, 180f, 140f, 1f, small = true) >= 1)
        val (pis, _) = walk(render(tasks, badge = true))
        assertTrue(pis.count { shadowOf(it).isBroadcast } in 1..WidgetFit.MaxRows)
    }

    @Test fun moreCountSkipsAListTitleWhoseSubtasksAreCounted() {
        val tasks = listOf(task(1), task(2), task(3, parent = 2), task(4, parent = 2))
        val rows = WidgetModel.from(tasks).rows // 1, header 2, 3, 4
        assertEquals(2, WidgetFit.hiddenCount(rows, 2))
        assertEquals(2, WidgetFit.hiddenCount(rows, 1)) // header 2 is not a task of its own here
    }

    @Test fun rowGenerationChangesOnlyWithTheOrder() {
        val a = WidgetRowsGen.signature(WidgetModel.from(listOf(task(1), task(2))).rows)
        val g0 = WidgetRowsGen.next(ctx, 11, a)
        assertEquals(g0, WidgetRowsGen.next(ctx, 11, a)) // same order: same structure (the badge keeps playing)
        val b = WidgetRowsGen.signature(WidgetModel.from(listOf(task(1, done = true), task(2))).rows)
        assertNotEquals(a, b)
        assertEquals(g0 + 1, WidgetRowsGen.next(ctx, 11, b)) // reordered: the other structure
        assertEquals(0 + 1, WidgetRowsGen.next(ctx, 12, b)) // per widget instance
        WidgetRowsGen.forget(ctx, intArrayOf(11, 12))
        assertEquals(1, WidgetRowsGen.next(ctx, 11, b))
    }

    // ---- the drop always flies -------------------------------------------------------------------------------------

    /** A one-line title field at window (60, 1500), 600 x 60 px. */
    private object Field : LayoutCoordinates {
        override val size = IntSize(600, 60)
        override val providedAlignmentLines: Set<AlignmentLine> = emptySet()
        override val parentLayoutCoordinates: LayoutCoordinates? = null
        override val parentCoordinates: LayoutCoordinates? = null
        override val isAttached = true
        override fun windowToLocal(relativeToWindow: Offset) = relativeToWindow - Offset(60f, 1500f)
        override fun localToWindow(relativeToLocal: Offset) = relativeToLocal + Offset(60f, 1500f)
        override fun localToRoot(relativeToLocal: Offset) = relativeToLocal + Offset(60f, 1500f)
        override fun localPositionOf(sourceCoordinates: LayoutCoordinates, relativeToSource: Offset) = relativeToSource
        override fun localBoundingBoxOf(sourceCoordinates: LayoutCoordinates, clipBounds: Boolean) = Rect(0f, 0f, 600f, 60f)
        override fun get(alignmentLine: AlignmentLine) = AlignmentLine.Unspecified
    }

    /** Today's tile with its landing point at [landY] (window px). */
    private class Tile(val landY: Float) : DropTarget {
        override fun locate(day: Long, out: DropSpot): Boolean {
            out.rect = Rect(400f, landY - 60f, 520f, landY + 60f); out.land = Offset(460f, landY); out.side = 0; out.valid = true
            return true
        }
    }

    @Test fun dropFliesWhenTheSheetCoversTheLandingPoint() {
        val m = DropMoment().apply { density = 3f }
        m.register(Tile(landY = 1450f))
        m.sheet = Rect(0f, 1300f, 1080f, 2200f) // the open + sheet's top is ABOVE the tile (large font / display size)
        assertEquals(DropKind.Flight, m.launch(1L, null, Field))
        assertTrue(m.running)
    }

    @Test fun dropFliesWhenTheTileIsUnderTheTopBar() {
        val m = DropMoment().apply { density = 3f }
        m.register(Tile(landY = 200f))
        m.sheet = Rect(0f, 1300f, 1080f, 2200f)
        assertEquals(DropKind.Flight, m.launch(1L, null, Field))
    }

    @Test fun calmDropAlsoPlaysBehindTheSheet() {
        val m = DropMoment().apply { density = 3f; full = false }
        m.register(Tile(landY = 1450f))
        m.sheet = Rect(0f, 1300f, 1080f, 2200f)
        assertEquals(DropKind.Calm, m.launch(1L, null, Field))
    }

    @Test fun reduceMotionStillMeansNoDrop() {
        val m = DropMoment().apply { density = 3f; reduce = true }
        m.register(Tile(landY = 1450f))
        assertEquals(DropKind.None, m.launch(1L, null, Field))
    }

    @Test fun android11KeepsTheImageCirclesAnd12PlusTheBadge() {
        val on = com.basharat.neet.data.settings.AppSettings().copy(widgetBadge = true, reduceMotion = false)
        assertFalse(WidgetLook.badgeMode(on, 30)) // Android 11: v0.14 image circles (tested above: broadcasts too)
        assertTrue(WidgetLook.badgeMode(on, 31))
        assertFalse(WidgetLook.badgeMode(on.copy(widgetBadge = false), 35))
        assertFalse(WidgetLook.badgeMode(on.copy(reduceMotion = true), 35))
    }
}
