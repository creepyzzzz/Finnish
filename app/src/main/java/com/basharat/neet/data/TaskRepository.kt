package com.basharat.neet.data

import androidx.room.withTransaction
import com.basharat.neet.data.db.NeetDatabase
import com.basharat.neet.data.db.TaskEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import java.time.LocalDate

/** What a completion did, so the UI can react (linger, toast, all-done haptic). */
data class DoneResult(
    /** The top-level task whose state changed because of this tick (itself, or the parent it auto-completed). */
    val parentCompleted: Long?,
)

/** A task deleted with its subtasks, kept so an undo can put everything back. */
data class DeletedTask(val task: TaskEntity, val subtasks: List<TaskEntity>)

/**
 * All task reads and writes. Room is the single source of truth: the app screens and the home-screen
 * widget both read from here, and every write asks the widget to refresh ([onChanged]).
 *
 * Subtasks (one level): a task with [TaskEntity.parentId]. A parent completes by itself when its last open
 * subtask is ticked, and reopens when one of its subtasks is unticked. Ticking a parent ticks all its subtasks.
 */
class TaskRepository(
    private val db: NeetDatabase,
    private val clock: DayClock,
    private val studyDays: StudyDayRepository,
    private val onChanged: () -> Unit,
) {
    private val dao = db.tasks()

    /** Today's top-level tasks plus all their subtasks, in list order. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun today(): Flow<List<TaskEntity>> = clock.today.distinctUntilChanged().flatMapLatest { day ->
        dao.today(day.toEpochDay())
    }

    suspend fun todayOnce(): List<TaskEntity> {
        val day = clock.now()
        return dao.todayOnce(day.toEpochDay())
    }

    /** Completion times (millis) of top-level tasks since [sinceMillis], for the contribution graph. */
    fun completionsSince(sinceMillis: Long): Flow<List<Long>> = dao.completionsSince(sinceMillis)

    /** Rows for the subtask-weighted day history (see [DayProgress.history]). */
    fun progressRowsSince(firstDay: LocalDate): Flow<List<TaskEntity>> =
        dao.progressRowsSince(firstDay.toEpochDay(), clock.startOfDayMillis(firstDay))

    /** v0.14.0: one day's top-level tasks and their subtasks (the day sheet). */
    fun onDay(day: Long): Flow<List<TaskEntity>> = dao.onDay(day)

    /** v0.14.0: top-level task counts per day from [fromDay] on (markers for upcoming days). */
    fun plannedFrom(fromDay: Long): Flow<List<com.basharat.neet.data.db.DayCount>> = dao.plannedFrom(fromDay)

    /** v0.14.0: rename a task or subtask. */
    suspend fun setTitle(id: Long, title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        dao.setTitle(id, clean)
        onChanged()
    }

    /** v0.14.0: move a top-level task (with its subtasks) to [day], at [minute] after midnight or no time. */
    suspend fun reschedule(id: Long, day: LocalDate, minute: Int?) {
        dao.reschedule(id, day.toEpochDay(), minute?.coerceIn(0, 1439))
        onChanged()
    }

    /** v0.14.0: move several top-level tasks to [day], keeping each one's time. */
    suspend fun moveTo(ids: List<Long>, day: LocalDate) {
        if (ids.isEmpty()) return
        db.withTransaction {
            dao.byIds(ids).filter { it.parentId == null }.forEach { dao.reschedule(it.id, day.toEpochDay(), it.dueMinute) }
        }
        onChanged()
    }

    /**
     * v0.15.0: COPY top-level tasks (from a past day) to [day]; the originals stay exactly as they were (done state,
     * subtasks and their ticks), so that day's count never changes. Each copy is a fresh open task at the end of
     * [day] with the same title and the subtasks that were still unfinished (the finished ones were already done,
     * so they are not handed out again; all start not done; v0.21.0: a list whose subtasks are all finished brings all
     * of them, see [subtasksToCopy]). The time is kept when it is still ahead on [day],
     * otherwise dropped (no reminder for a moment already past). A task whose title is already on [day] as a
     * top-level task is skipped (no duplicates from a second tap). Returns how many copies were made and skipped.
     */
    suspend fun copyTo(ids: List<Long>, day: LocalDate, nowMinute: Int, today: LocalDate): CopyResult {
        if (ids.isEmpty()) return CopyResult(0, 0)
        val target = day.toEpochDay()
        val result = db.withTransaction {
            val existing = dao.onDayOnce(target).filter { it.parentId == null }.map { it.title.trim().lowercase() }.toMutableSet()
            val byId = dao.byIds(ids).associateBy { it.id }
            var copied = 0
            var skipped = 0
            val now = System.currentTimeMillis()
            var key = dao.maxOrderKey()
            for (id in ids) {
                val src = byId[id] ?: continue
                if (src.parentId != null) continue
                val norm = src.title.trim().lowercase()
                if (norm in existing) {
                    skipped++
                    continue
                }
                val minute = src.dueMinute?.takeIf { day.isAfter(today) || (day == today && it > nowMinute) }
                key += 1.0
                val parent = dao.upsert(
                    TaskEntity(title = src.title, dueEpochDay = target, completedAt = null, createdAt = now, orderKey = key, dueMinute = minute),
                )
                subtasksToCopy(dao.subtasks(src.id)).forEach { sub ->
                    key += 1.0
                    dao.upsert(TaskEntity(title = sub.title, dueEpochDay = target, completedAt = null, createdAt = now, orderKey = key, parentId = parent))
                }
                existing += norm
                copied++
            }
            CopyResult(copied, skipped)
        }
        if (result.copied > 0) onChanged()
        return result
    }

    data class CopyResult(val copied: Int, val skipped: Int)

    companion object {
        /**
         * v0.21.0: which subtasks a copy takes. The unfinished ones (finished work is not handed out again, the
         * v0.15.0 rule); but when every subtask is finished (a finished list chosen on purpose, e.g. to repeat it
         * tomorrow) all of them come along, unticked, so the copy is still that list.
         */
        fun subtasksToCopy(subs: List<TaskEntity>): List<TaskEntity> {
            val open = subs.filter { it.completedAt == null }
            return if (open.isEmpty()) subs else open
        }
    }

    /**
     * v0.14.0: drag-to-reorder. [ids] (siblings: top-level tasks of one day, or subtasks of one list) in their new
     * order get the same set of order keys they already held, sorted, so nothing outside them moves.
     */
    suspend fun reorder(ids: List<Long>) {
        if (ids.size < 2) return
        db.withTransaction {
            val rows = dao.byIds(ids).associateBy { it.id }
            val keys = ids.mapNotNull { rows[it]?.orderKey }.sorted()
            if (keys.size != ids.size) return@withTransaction
            // Equal keys (old rows) would keep their tie order; spread them so the new order is exact.
            var prev = Double.NEGATIVE_INFINITY
            ids.forEachIndexed { i, id ->
                var k = keys[i]
                if (k <= prev) k = prev + 1e-6
                prev = k
                if (rows[id]?.orderKey != k) dao.setOrderKey(id, k)
            }
        }
        onChanged()
    }

    /** Adds a general task for [day] (at [minute], or no time); with [subtasks] it becomes a list. Blank subtask titles are skipped. */
    suspend fun add(title: String, subtasks: List<String> = emptyList(), day: LocalDate = clock.now(), minute: Int? = null): Long {
        val clean = title.trim()
        if (clean.isEmpty()) return -1
        val id = db.withTransaction {
            val now = System.currentTimeMillis()
            var key = dao.maxOrderKey() + 1.0
            val parent = dao.upsert(
                TaskEntity(title = clean, dueEpochDay = day.toEpochDay(), completedAt = null, createdAt = now, orderKey = key, dueMinute = minute?.coerceIn(0, 1439)),
            )
            subtasks.map { it.trim() }.filter { it.isNotEmpty() }.forEach { sub ->
                key += 1.0
                dao.upsert(
                    TaskEntity(
                        title = sub,
                        dueEpochDay = day.toEpochDay(),
                        completedAt = null,
                        createdAt = now,
                        orderKey = key,
                        parentId = parent,
                    ),
                )
            }
            parent
        }
        onChanged()
        return id
    }

    /** Adds a subtask under [parentId]. Adding to a completed parent reopens it (it has new work). */
    suspend fun addSubtask(parentId: Long, title: String): Long {
        val clean = title.trim()
        if (clean.isEmpty()) return -1
        val id = db.withTransaction {
            val parent = dao.byId(parentId) ?: return@withTransaction -1L
            val rootId = parent.parentId ?: parent.id // never nest deeper than one level
            val root = if (rootId == parent.id) parent else dao.byId(rootId) ?: return@withTransaction -1L
            val newId = dao.upsert(
                TaskEntity(
                    title = clean,
                    dueEpochDay = root.dueEpochDay,
                    completedAt = null,
                    createdAt = System.currentTimeMillis(),
                    orderKey = dao.maxOrderKey() + 1.0,
                    parentId = root.id,
                ),
            )
            if (root.completedAt != null) dao.setCompleted(root.id, null)
            newId
        }
        onChanged()
        return id
    }

    /**
     * Ticks or unticks a task or subtask and keeps parent and children consistent.
     * Returns the id of a parent that this tick just completed (auto-complete), if any.
     */
    suspend fun setDone(id: Long, done: Boolean): DoneResult {
        val now = System.currentTimeMillis()
        val result = db.withTransaction {
            val task = dao.byId(id) ?: return@withTransaction DoneResult(null)
            dao.setCompleted(id, if (done) now else null)
            val parentId = task.parentId
            if (parentId == null) {
                if (done) dao.completeSubtasks(id, now)
                DoneResult(null)
            } else {
                val parent = dao.byId(parentId)
                val siblings = dao.subtasks(parentId)
                val allDone = siblings.isNotEmpty() && siblings.all { it.id == id && done || it.id != id && it.completedAt != null }
                when {
                    parent == null -> DoneResult(null)
                    allDone && parent.completedAt == null -> {
                        dao.setCompleted(parentId, now)
                        DoneResult(parentCompleted = parentId)
                    }
                    !done && parent.completedAt != null -> {
                        dao.setCompleted(parentId, null)
                        DoneResult(null)
                    }
                    else -> DoneResult(null)
                }
            }
        }
        if (done) studyDays.mark(now)
        onChanged()
        return result
    }

    /** Deletes a task (and its subtasks) and returns them, so an undo can put them back with [restore]. */
    suspend fun delete(id: Long): DeletedTask? {
        val deleted = db.withTransaction {
            val task = dao.byId(id) ?: return@withTransaction null
            val subs = dao.subtasks(id)
            dao.delete(id) // subtasks go by cascade
            // Deleting the last open subtask of a list finishes the list.
            task.parentId?.let { parentId ->
                val rest = dao.subtasks(parentId)
                val parent = dao.byId(parentId)
                if (parent != null && parent.completedAt == null && rest.isNotEmpty() && rest.all { it.completedAt != null }) {
                    dao.setCompleted(parentId, System.currentTimeMillis())
                }
            }
            DeletedTask(task, subs)
        }
        onChanged()
        return deleted
    }

    suspend fun restore(deleted: DeletedTask) {
        db.withTransaction {
            dao.upsert(deleted.task)
            if (deleted.subtasks.isNotEmpty()) dao.upsertAll(deleted.subtasks)
        }
        onChanged()
    }

    suspend fun moveOverdueToToday() {
        dao.moveOverdueTo(clock.now().toEpochDay())
        onChanged()
    }
}
