package com.basharat.neet.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Top-level tasks on Today's list: due today, or overdue and still open, or completed since the start of today. */
private const val TODAY_PARENTS = """
    parentId IS NULL AND (
        dueEpochDay = :today
        OR (dueEpochDay < :today AND completedAt IS NULL)
        OR (completedAt IS NOT NULL AND completedAt >= :startOfToday)
    )
"""

@Dao
interface TaskDao {
    /** Today's top-level tasks plus every subtask of those tasks, in list order. */
    @Query(
        "SELECT * FROM task WHERE ($TODAY_PARENTS) " +
            "OR parentId IN (SELECT id FROM task WHERE $TODAY_PARENTS) ORDER BY orderKey, id",
    )
    fun today(today: Long, startOfToday: Long): Flow<List<TaskEntity>>

    @Query(
        "SELECT * FROM task WHERE ($TODAY_PARENTS) " +
            "OR parentId IN (SELECT id FROM task WHERE $TODAY_PARENTS) ORDER BY orderKey, id",
    )
    suspend fun todayOnce(today: Long, startOfToday: Long): List<TaskEntity>

    /** Completion times of top-level tasks since [sinceMillis] (the contribution graph). */
    @Query("SELECT completedAt FROM task WHERE parentId IS NULL AND completedAt IS NOT NULL AND completedAt >= :sinceMillis")
    fun completionsSince(sinceMillis: Long): Flow<List<Long>>

    /**
     * Rows for the subtask-weighted history (v0.11.0): top-level tasks due on or after [firstDay] or finished since
     * [sinceMillis], every subtask of those, and every list that had a subtask ticked since then (all its subtasks,
     * so each one's weight 1/N is right).
     */
    @Query(
        "SELECT * FROM task WHERE (parentId IS NULL AND (dueEpochDay >= :firstDay OR (completedAt IS NOT NULL AND completedAt >= :sinceMillis))) " +
            "OR parentId IN (SELECT id FROM task WHERE parentId IS NULL AND (dueEpochDay >= :firstDay OR (completedAt IS NOT NULL AND completedAt >= :sinceMillis))) " +
            "OR parentId IN (SELECT parentId FROM task WHERE parentId IS NOT NULL AND completedAt IS NOT NULL AND completedAt >= :sinceMillis)",
    )
    fun progressRowsSince(firstDay: Long, sinceMillis: Long): Flow<List<TaskEntity>>

    @Query("SELECT COALESCE(MAX(orderKey), 0) FROM task")
    suspend fun maxOrderKey(): Double

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: TaskEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tasks: List<TaskEntity>)

    @Query("UPDATE task SET completedAt = :completedAt WHERE id = :id")
    suspend fun setCompleted(id: Long, completedAt: Long?)

    /** Completes every open subtask of [parentId] (ticking a parent ticks its list). */
    @Query("UPDATE task SET completedAt = :completedAt WHERE parentId = :parentId AND completedAt IS NULL")
    suspend fun completeSubtasks(parentId: Long, completedAt: Long)

    @Query("UPDATE task SET dueEpochDay = :today WHERE parentId IS NULL AND dueEpochDay < :today AND completedAt IS NULL")
    suspend fun moveOverdueTo(today: Long)

    @Query("SELECT * FROM task WHERE id = :id")
    suspend fun byId(id: Long): TaskEntity?

    @Query("SELECT * FROM task WHERE parentId = :parentId ORDER BY orderKey, id")
    suspend fun subtasks(parentId: Long): List<TaskEntity>

    @Query("DELETE FROM task WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface SyllabusDao {
    @Query("SELECT * FROM chapter ORDER BY subject, sortOrder")
    fun chapters(): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapter WHERE subject = :subject ORDER BY sortOrder")
    suspend fun chaptersOf(subject: com.basharat.neet.data.Subject): List<ChapterEntity>

    @Query("SELECT * FROM cell_tick")
    fun ticks(): Flow<List<CellTickEntity>>

    @Query("SELECT * FROM progress_column ORDER BY subject, position, id")
    fun columns(): Flow<List<ColumnEntity>>

    @Query("SELECT * FROM progress_column WHERE subject = :subject ORDER BY position, id")
    suspend fun columnsOf(subject: com.basharat.neet.data.Subject): List<ColumnEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun tick(tick: CellTickEntity)

    @Query("DELETE FROM cell_tick WHERE chapterId = :chapterId AND columnId = :columnId")
    suspend fun untick(chapterId: String, columnId: Long)

    @Query("UPDATE chapter SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun setSortOrder(id: String, sortOrder: Int)

    @Insert
    suspend fun insertColumn(column: ColumnEntity): Long

    @Update
    suspend fun updateColumns(columns: List<ColumnEntity>)

    @Query("UPDATE progress_column SET name = :name WHERE id = :id")
    suspend fun renameColumn(id: Long, name: String)

    @Query("DELETE FROM progress_column WHERE id = :id")
    suspend fun deleteColumn(id: Long)
}

@Dao
interface StudyDayDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun mark(day: StudyDayEntity)

    /** Most recent first; the streak only needs the last few hundred days. */
    @Query("SELECT epochDay FROM study_day ORDER BY epochDay DESC LIMIT 400")
    fun recent(): Flow<List<Long>>
}
