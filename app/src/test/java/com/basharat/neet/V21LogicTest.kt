package com.basharat.neet

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.basharat.neet.data.TaskRepository
import com.basharat.neet.data.db.TaskEntity
import com.basharat.neet.data.settings.AppSettings
import com.basharat.neet.data.settings.GridCell
import com.basharat.neet.data.settings.TickMarkerKey
import com.basharat.neet.data.settings.tickSizeOnRead
import com.basharat.neet.data.settings.toSettings
import com.basharat.neet.data.settings.writeTo
import org.junit.Assert.assertEquals
import org.junit.Test

/** v0.21.0: the default tick size (Large) and its one-time switch, and which subtasks a copy takes. */
class V21LogicTest {

    @Test fun newInstallsAndResetGetLargeTicks() {
        assertEquals(GridCell.Wide, AppSettings().gridCell)
        assertEquals(GridCell.Wide, emptyPreferences().toSettings().gridCell)
        // Reset to Defaults keeps only state (icon, guide, tips), so the look (ticks too) goes back to the defaults.
        assertEquals(GridCell.Wide, AppSettings(gridCell = GridCell.Narrow).keepState().gridCell)
        assertEquals("Large", GridCell.Wide.label)
    }

    @Test fun storedOldDefaultFromBeforeV21BecomesLarge() {
        // Before v0.21 the app wrote every key (Regular included) the first time any setting changed.
        val before = mutablePreferencesOf(stringPreferencesKey("gridCell") to "Regular", stringPreferencesKey("theme") to "Dark")
        assertEquals(GridCell.Wide, before.toSettings().gridCell)
        assertEquals(GridCell.Wide, tickSizeOnRead(GridCell.Regular, writtenSinceV21 = false))
    }

    @Test fun aRealChoiceStays() {
        assertEquals(GridCell.Narrow, tickSizeOnRead(GridCell.Narrow, writtenSinceV21 = false))
        assertEquals(GridCell.Wide, tickSizeOnRead(GridCell.Wide, writtenSinceV21 = false))
        assertEquals(GridCell.Narrow, mutablePreferencesOf(stringPreferencesKey("gridCell") to "Narrow").toSettings().gridCell)
        // Picked Regular after v0.21 (the marker is written with every save): it sticks.
        assertEquals(GridCell.Regular, tickSizeOnRead(GridCell.Regular, writtenSinceV21 = true))
        val p = mutablePreferencesOf()
        AppSettings(gridCell = GridCell.Regular).writeTo(p)
        assertEquals(true, p[booleanPreferencesKey(TickMarkerKey)])
        assertEquals(GridCell.Regular, p.toSettings().gridCell)
    }

    @Test fun migratedValueIsSavedOnTheNextWrite() {
        val before = mutablePreferencesOf(stringPreferencesKey("gridCell") to "Regular")
        val read = before.toSettings()
        val after = mutablePreferencesOf()
        read.writeTo(after)
        assertEquals("Wide", after[stringPreferencesKey("gridCell")])
        assertEquals(GridCell.Wide, after.toSettings().gridCell)
    }

    private fun sub(id: Long, done: Boolean) =
        TaskEntity(id = id, title = "s$id", dueEpochDay = 0, completedAt = if (done) 1L else null, createdAt = 0, orderKey = id.toDouble(), parentId = 1)

    @Test fun copyTakesUnfinishedSubtasks() {
        val subs = listOf(sub(2, true), sub(3, false), sub(4, false))
        assertEquals(listOf(3L, 4L), TaskRepository.subtasksToCopy(subs).map { it.id })
    }

    @Test fun aFinishedListComesWhole() {
        val subs = listOf(sub(2, true), sub(3, true))
        assertEquals(listOf(2L, 3L), TaskRepository.subtasksToCopy(subs).map { it.id })
        assertEquals(emptyList<Long>(), TaskRepository.subtasksToCopy(emptyList()).map { it.id })
    }
}
