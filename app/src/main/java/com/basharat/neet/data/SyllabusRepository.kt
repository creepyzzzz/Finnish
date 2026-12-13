package com.basharat.neet.data

import androidx.room.withTransaction
import com.basharat.neet.data.db.CellTickEntity
import com.basharat.neet.data.db.ChapterEntity
import com.basharat.neet.data.db.ColumnEntity
import com.basharat.neet.data.db.NeetDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** A chapter joined with its ticks. [doneAt] is aligned with [SyllabusSnapshot.columns]; null = not ticked. */
data class ChapterProgress(val chapter: ChapterEntity, val doneAt: List<Long?>) {
    val doneCount: Int = doneAt.count { it != null }
}

/** Everything the syllabus screens need, in one consistent read. Chapters are in study order per subject. */
data class SyllabusSnapshot(val columns: List<ColumnEntity>, val chapters: List<ChapterProgress>) {
    val steps: Int get() = chapters.sumOf { it.doneCount }
    val totalSteps: Int get() = chapters.size * columns.size
}

class SyllabusRepository(
    private val db: NeetDatabase,
    private val studyDays: StudyDayRepository,
) {
    private val dao = db.syllabus()

    fun snapshot(): Flow<SyllabusSnapshot> = combine(dao.columns(), dao.chapters(), dao.ticks()) { columns, chapters, ticks ->
        val index = HashMap<Long, Int>(columns.size * 2)
        columns.forEachIndexed { i, c -> index[c.id] = i }
        val byChapter = ticks.groupBy { it.chapterId }
        SyllabusSnapshot(
            columns = columns,
            chapters = chapters.map { c ->
                val slots = arrayOfNulls<Long>(columns.size)
                byChapter[c.id]?.forEach { t -> index[t.columnId]?.let { slots[it] = t.doneAt } }
                ChapterProgress(c, slots.toList())
            },
        )
    }

    suspend fun setTick(chapterId: String, columnId: Long, done: Boolean) {
        if (done) {
            val now = System.currentTimeMillis()
            dao.tick(CellTickEntity(chapterId, columnId, now))
            studyDays.mark(now)
        } else {
            dao.untick(chapterId, columnId)
        }
    }

    /** Saves a subject's chapter sequence (the batch order). [orderedIds] = every chapter of the subject. */
    suspend fun setOrder(orderedIds: List<String>) {
        db.withTransaction { orderedIds.forEachIndexed { i, id -> dao.setSortOrder(id, i + 1) } }
    }

    /** Back to Class 11 by NCERT number, then Class 12. */
    suspend fun resetOrder(subject: Subject) {
        db.withTransaction {
            dao.chaptersOf(subject).forEach { c -> dao.setSortOrder(c.id, (c.classLevel - 11) * 100 + c.ncertNumber) }
        }
    }

    suspend fun addColumn(name: String): Long {
        val clean = name.trim().take(MAX_COLUMN_NAME)
        if (clean.isEmpty()) return -1
        val position = (dao.columnsOnce().maxOfOrNull { it.position } ?: -1) + 1
        return dao.insertColumn(ColumnEntity(name = clean, position = position, icon = null))
    }

    suspend fun renameColumn(id: Long, name: String) {
        val clean = name.trim().take(MAX_COLUMN_NAME)
        if (clean.isNotEmpty()) dao.renameColumn(id, clean)
    }

    /** Deletes a column and (by cascade) its ticks on every chapter. The last column can't be deleted. */
    suspend fun deleteColumn(id: Long) {
        db.withTransaction {
            if (dao.columnsOnce().size > 1) dao.deleteColumn(id)
        }
    }

    suspend fun setColumnOrder(orderedIds: List<Long>) {
        db.withTransaction {
            val byId = dao.columnsOnce().associateBy { it.id }
            dao.updateColumns(orderedIds.mapIndexedNotNull { i, id -> byId[id]?.copy(position = i) })
        }
    }

    companion object {
        const val MAX_COLUMN_NAME = 16
        const val MAX_COLUMNS = 12
    }
}
