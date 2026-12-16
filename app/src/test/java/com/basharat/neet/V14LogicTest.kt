package com.basharat.neet

import com.basharat.neet.data.db.TaskEntity
import com.basharat.neet.data.settings.AccentBlue
import com.basharat.neet.data.settings.AccentChoices
import com.basharat.neet.data.settings.AppSettings
import com.basharat.neet.data.settings.ProgressUi
import com.basharat.neet.data.settings.SurfaceStyle
import com.basharat.neet.data.settings.WeightStyle
import com.basharat.neet.notify.Reminders
import com.basharat.neet.ui.components.sectionKey
import com.basharat.neet.ui.today.QuickDay
import com.basharat.neet.ui.today.dayLabel
import com.basharat.neet.ui.today.defaultMinute
import com.basharat.neet.widget.WidgetModel
import com.basharat.neet.widget.WidgetRow
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.14.0: the pure logic behind scheduling, first-install defaults, the widget list and reorder keys. */
class V14LogicTest {
    private val wed = LocalDate.of(2026, 12, 16) // a Wednesday

    @Test fun quickDays() {
        assertEquals(wed, QuickDay.Today.day(wed))
        assertEquals(wed.plusDays(1), QuickDay.Tomorrow.day(wed))
        assertEquals(LocalDate.of(2026, 12, 19), QuickDay.Weekend.day(wed)) // Saturday
        assertEquals(LocalDate.of(2026, 12, 21), QuickDay.NextWeek.day(wed)) // Monday
        val sat = LocalDate.of(2026, 12, 19)
        assertNull(QuickDay.Weekend.day(sat))
        assertEquals(LocalDate.of(2026, 12, 21), QuickDay.NextWeek.day(sat))
        val mon = LocalDate.of(2026, 12, 21)
        assertEquals(LocalDate.of(2026, 12, 28), QuickDay.NextWeek.day(mon))
    }

    @Test fun defaultTimeIsNextWholeHourAtLeastHalfAnHourAway() {
        assertEquals(10 * 60, defaultMinute(LocalTime.of(9, 10)))
        assertEquals(11 * 60, defaultMinute(LocalTime.of(9, 45)))
        assertEquals(23 * 60 + 30, defaultMinute(LocalTime.of(23, 50)))
    }

    @Test fun dayLabels() {
        assertEquals("Today", dayLabel(wed, wed))
        assertEquals("Tomorrow", dayLabel(wed.plusDays(1), wed))
        assertEquals("Yesterday", dayLabel(wed.minusDays(1), wed))
    }

    @Test fun reminderTime() {
        val zone = ZoneId.of("Asia/Kolkata")
        val at = Reminders.atMillis(wed.toEpochDay(), 18 * 60 + 30, zone)
        assertEquals(wed.atTime(18, 30).atZone(zone).toInstant().toEpochMilli(), at)
    }

    @Test fun firstInstallDefaults() {
        val d = AppSettings()
        assertEquals(SurfaceStyle.Glass, d.style)
        assertEquals(ProgressUi.Wheel, d.progressUi)
        assertEquals("Blue", AccentChoices[d.accent].first)
        assertEquals(AccentBlue, d.accent)
        assertTrue(d.tabCollapse)
        assertEquals(WeightStyle.Medium, d.weight)
        assertEquals(32, d.cardRadius)
        assertEquals(32, d.sheetRadius)
        assertTrue(d.sounds)
        assertTrue(d.soundsIgnorePhone)
        assertFalse(d.vibration)
    }

    private fun task(id: Long, done: Boolean = false, parent: Long? = null) =
        TaskEntity(id = id, title = "t$id", dueEpochDay = wed.toEpochDay(), completedAt = if (done) 1L else null, createdAt = 0L, orderKey = id.toDouble(), parentId = parent)

    @Test fun widgetListsOpenFirstThenFinished() {
        val m = WidgetModel.from(listOf(task(1, done = true), task(2), task(3), task(4, parent = 3), task(5, parent = 3, done = true)))
        val ids = m.rows.map { it.id }
        assertEquals(listOf(2L, 3L, 4L, 5L, 1L), ids)
        assertTrue(m.rows[1] is WidgetRow.Header)
        assertEquals(2, m.openCount)
        assertEquals(3, m.total)
    }

    @Test fun reorderKeysMatchTheSectionKeys() {
        assertEquals("mochi-section:today:42", sectionKey("today", "42"))
    }
}
