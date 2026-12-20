package com.basharat.neet.data

import androidx.room.withTransaction
import com.basharat.neet.data.db.CellTickEntity
import com.basharat.neet.data.db.ChapterEntity
import com.basharat.neet.data.db.ColumnEntity
import com.basharat.neet.data.db.NeetDatabase
import com.basharat.neet.data.seed.NcertSyllabus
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

    /**
     * Back to NCERT order: Class 11 by chapter number, then Class 12. v0.21.0: chapters the student added go to the
     * end of their class, in the order they had.
     */
    suspend fun resetOrder(subject: Subject) {
        db.withTransaction {
            val all = dao.chaptersOf(subject)
            all.filter { !it.custom }.forEach { c -> dao.setSortOrder(c.id, (c.classLevel - 11) * 1000 + c.ncertNumber) }
            all.filter { it.custom }.groupBy { it.classLevel }.forEach { (level, list) ->
                list.forEachIndexed { i, c -> dao.setSortOrder(c.id, (level - 11) * 1000 + CUSTOM_RESET_BASE + i) }
            }
        }
    }

    // ---- v0.21.0: rename, add and delete chapters.

    /**
     * Renames chapter [id]. A blank name puts an NCERT chapter back to its NCERT name (a chapter the student added
     * keeps its name). Ticks are untouched.
     */
    suspend fun renameChapter(id: String, name: String) {
        val clean = name.trim().take(MAX_CHAPTER_NAME)
        db.withTransaction {
            val c = dao.chapter(id) ?: return@withTransaction
            val title = clean.ifEmpty { if (c.custom) "" else NcertSyllabus.titleById[id].orEmpty() }
            if (title.isNotEmpty() && title != c.title) dao.setChapterTitle(id, title)
        }
    }

    /**
     * Adds a chapter the student names to [subject], placed right after [afterId] (null = at the end;
     * [AT_START] = first). It takes the class of the chapter before it (the first chapter's class at the start), so
     * the grid's class headers stay right. The subject's order is rewritten 1..n. Returns the new id, or null.
     */
    suspend fun addChapter(subject: Subject, name: String, afterId: String?): String? {
        val clean = name.trim().take(MAX_CHAPTER_NAME)
        if (clean.isEmpty()) return null
        return db.withTransaction {
            val list = dao.chaptersOf(subject).toMutableList()
            if (list.count { it.custom } >= MAX_CUSTOM_CHAPTERS) return@withTransaction null
            val at = when (afterId) {
                null -> list.size
                AT_START -> 0
                else -> list.indexOfFirst { it.id == afterId }.let { if (it < 0) list.size else it + 1 }
            }
            val level = (if (at > 0) list.getOrNull(at - 1) else list.firstOrNull())?.classLevel ?: 11
            val id = newChapterId()
            val chapter = ChapterEntity(id = id, subject = subject, classLevel = level, ncertNumber = 0, title = clean, sortOrder = 0, custom = true)
            dao.insertChapter(chapter)
            list.add(at, chapter)
            list.forEachIndexed { i, c -> dao.setSortOrder(c.id, i + 1) }
            id
        }
    }

    /**
     * v0.27.0: moves a chapter to another subject (so Physical / Inorganic / Organic grouping stays editable),
     * placed at the end of that subject. Ticks move to the target subject's columns by matching name first, then
     * position. A tick with no matching target column stays stored against its old column (hidden, never deleted),
     * so moving the chapter back brings it back. Returns false when nothing changed.
     */
    suspend fun moveChapter(id: String, subject: Subject): Boolean = db.withTransaction {
        val chapter = dao.chapter(id) ?: return@withTransaction false
        if (chapter.subject == subject) return@withTransaction false
        val fromColumns = dao.columnsOf(chapter.subject)
        val toColumns = dao.columnsOf(subject)
        val ticks = dao.ticksOf(id)
        val fromById = fromColumns.associateBy { it.id }
        ticks.forEach { tick ->
            val from = fromById[tick.columnId] ?: return@forEach
            val target = toColumns.firstOrNull { it.name.equals(from.name, ignoreCase = true) }
                ?: toColumns.getOrNull(fromColumns.indexOf(from))
                ?: return@forEach
            dao.tick(CellTickEntity(id, target.id, tick.doneAt))
            dao.untick(id, tick.columnId)
        }
        dao.setChapterSubject(id, subject, dao.maxSortOrder(subject) + 1)
        true
    }

    /** Deletes a chapter the student added, with its ticks. NCERT chapters are never deleted. */
    suspend fun deleteChapter(id: String): Boolean = dao.deleteCustomChapter(id) > 0

    private fun newChapterId(): String = "cus_" + java.util.UUID.randomUUID().toString().replace("-", "").take(12)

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
        /** [addChapter]'s afterId for "At the start". */
        const val AT_START = "<start>"
        const val MAX_CHAPTER_NAME = 60
        const val MAX_CUSTOM_CHAPTERS = 40
        private const val CUSTOM_RESET_BASE = 500
        const val MAX_COLUMN_NAME = 16
        const val MAX_COLUMNS = 12
    }
}
