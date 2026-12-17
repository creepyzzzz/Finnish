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
 * v0.26.0: the row-order generation, and the drop always flies (v0.25's landVisible gate removed). Widget rows and
 * ticks: V261WidgetListTest.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class V26WidgetTickTest {
    private val ctx: android.content.Context get() = ApplicationProvider.getApplicationContext()

    private fun task(id: Long, done: Boolean = false, parent: Long? = null, title: String = "t$id") =
        TaskEntity(id = id, title = title, dueEpochDay = 0L, completedAt = if (done) 1L else null, createdAt = 0L, orderKey = id.toDouble(), parentId = parent)

    // v0.26.1: the widget tick / row tests moved to V261WidgetListTest (the list is a real ListView again).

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
