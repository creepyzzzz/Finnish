package com.basharat.neet.data

import androidx.room.withTransaction
import com.basharat.neet.data.db.CellTickEntity
import com.basharat.neet.data.db.ChapterEntity
import com.basharat.neet.data.db.ColumnEntity
import com.basharat.neet.data.db.NeetDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** A chapter joined with its ticks. [doneAt] is aligned with its subject's columns; null = not ticked. */
data class ChapterProgress(val chapter: ChapterEntity, val doneAt: List<Long?>) {
    val doneCount: Int = doneAt.count { it != null }
}

/** One subject: its own columns and its chapters in study (batch) order. */
data class SubjectSnapshot(val subject: Subject, val columns: List<ColumnEntity>, val chapters: List<ChapterProgress>) {
    val steps: Int get() = chapters.sumOf { it.doneCount }
    val totalSteps: Int get() = chapters.size * columns.size
}

/** Everything the syllabus screens and the dashboard need, in one consistent read. */
data class SyllabusSnapshot(val subjects: List<SubjectSnapshot>) {
    val steps: Int get() = subjects.sumOf { it.steps }
    val totalSteps: Int get() = subjects.sumOf { it.totalSteps }
}

class SyllabusRepository(
    private val db: NeetDatabase,
    private val studyDays: StudyDayRepository,
) {
    private val dao = db.syllabus()

    fun snapshot(): Flow<SyllabusSnapshot> = combine(dao.columns(), dao.chapters(), dao.ticks()) { columns, chapters, ticks ->
        val colsBySubject = columns.groupBy { it.subject }
        val chaptersBySubject = chapters.groupBy { it.subject }
        val ticksByChapter = ticks.groupBy { it.chapterId }
        SyllabusSnapshot(
            Subject.entries.map { s ->
                val cols = colsBySubject[s].orEmpty()
                val index = HashMap<Long, Int>(cols.size * 2)
                cols.forEachIndexed { i, c -> index[c.id] = i }
                SubjectSnapshot(
                    subject = s,
                    columns = cols,
                    chapters = chaptersBySubject[s].orEmpty().map { c ->
                        val slots = arrayOfNulls<Long>(cols.size)
                        ticksByChapter[c.id]?.forEach { t -> index[t.columnId]?.let { slots[it] = t.doneAt } }
                        ChapterProgress(c, slots.toList())
                    },
                )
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

    /** Back to NCERT order: Class 11 by chapter number, then Class 12. */
    suspend fun resetOrder(subject: Subject) {
        db.withTransaction {
            dao.chaptersOf(subject).forEach { c -> dao.setSortOrder(c.id, (c.classLevel - 11) * 100 + c.ncertNumber) }
        }
    }

    // Columns are per subject.

    suspend fun addColumn(subject: Subject, name: String): Long {
        val clean = name.trim().take(MAX_COLUMN_NAME)
        if (clean.isEmpty()) return -1
        return db.withTransaction {
            val existing = dao.columnsOf(subject)
            if (existing.size >= MAX_COLUMNS) return@withTransaction -1L
            val position = (existing.maxOfOrNull { it.position } ?: -1) + 1
            dao.insertColumn(ColumnEntity(subject = subject, name = clean, position = position))
        }
    }

    suspend fun renameColumn(id: Long, name: String) {
        val clean = name.trim().take(MAX_COLUMN_NAME)
        if (clean.isNotEmpty()) dao.renameColumn(id, clean)
    }

    /** Deletes a column and (by cascade) its ticks on every chapter of that subject. The last column stays. */
    suspend fun deleteColumn(subject: Subject, id: Long) {
        db.withTransaction {
            if (dao.columnsOf(subject).size > 1) dao.deleteColumn(id)
        }
    }

    suspend fun setColumnOrder(subject: Subject, orderedIds: List<Long>) {
        db.withTransaction {
            val byId = dao.columnsOf(subject).associateBy { it.id }
            dao.updateColumns(orderedIds.mapIndexedNotNull { i, id -> byId[id]?.copy(position = i) })
        }
    }

    companion object {
        const val MAX_COLUMN_NAME = 16
        const val MAX_COLUMNS = 12
    }
}
