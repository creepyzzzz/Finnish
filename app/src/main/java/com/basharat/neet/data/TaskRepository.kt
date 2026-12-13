package com.basharat.neet.data

import com.basharat.neet.data.db.TaskDao
import com.basharat.neet.data.db.TaskEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.time.LocalDate

/**
 * All task reads and writes. Room is the single source of truth: the app screens and the home-screen
 * widget both read from here, and every write asks the widget to refresh ([onChanged]).
 */
class TaskRepository(
    private val dao: TaskDao,
    private val clock: DayClock,
    private val onChanged: () -> Unit,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun today(): Flow<List<TaskEntity>> = clock.today.distinctUntilChanged().flatMapLatest { day ->
        dao.today(day.toEpochDay(), clock.startOfDayMillis(day))
    }

    suspend fun todayOnce(): List<TaskEntity> {
        val day = clock.now()
        return dao.todayOnce(day.toEpochDay(), clock.startOfDayMillis(day))
    }

    suspend fun add(title: String, subject: Subject?, chapterId: String? = null, day: LocalDate = clock.now()): Long {
        val clean = title.trim()
        if (clean.isEmpty()) return -1
        val id = dao.upsert(
            TaskEntity(
                title = clean,
                dueEpochDay = day.toEpochDay(),
                completedAt = null,
                createdAt = System.currentTimeMillis(),
                orderKey = dao.maxOrderKey() + 1.0,
                subject = subject,
                chapterId = chapterId,
            ),
        )
        onChanged()
        return id
    }

    suspend fun setDone(id: Long, done: Boolean) {
        dao.setCompleted(id, if (done) System.currentTimeMillis() else null)
        onChanged()
    }

    /** Deletes and returns the task, so an undo can put it back with [restore]. */
    suspend fun delete(id: Long): TaskEntity? {
        val task = dao.byId(id) ?: return null
        dao.delete(id)
        onChanged()
        return task
    }

    suspend fun restore(task: TaskEntity) {
        dao.upsert(task)
        onChanged()
    }

    suspend fun moveOverdueToToday() {
        dao.moveOverdueTo(clock.now().toEpochDay())
        onChanged()
    }
}
