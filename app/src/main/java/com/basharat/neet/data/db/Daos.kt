package com.basharat.neet.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.basharat.neet.data.Stage
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    /** Today's list: due today, overdue and still open, or completed since the start of today. */
    @Query(
        """
        SELECT * FROM task
        WHERE dueEpochDay = :today
           OR (dueEpochDay < :today AND completedAt IS NULL)
           OR (completedAt IS NOT NULL AND completedAt >= :startOfToday)
        ORDER BY orderKey, id
        """,
    )
    fun today(today: Long, startOfToday: Long): Flow<List<TaskEntity>>

    @Query(
        """
        SELECT * FROM task
        WHERE dueEpochDay = :today
           OR (dueEpochDay < :today AND completedAt IS NULL)
           OR (completedAt IS NOT NULL AND completedAt >= :startOfToday)
        ORDER BY orderKey, id
        """,
    )
    suspend fun todayOnce(today: Long, startOfToday: Long): List<TaskEntity>

    @Query("SELECT COALESCE(MAX(orderKey), 0) FROM task")
    suspend fun maxOrderKey(): Double

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: TaskEntity): Long

    @Query("UPDATE task SET completedAt = :completedAt WHERE id = :id")
    suspend fun setCompleted(id: Long, completedAt: Long?)

    @Query("UPDATE task SET dueEpochDay = :today WHERE dueEpochDay < :today AND completedAt IS NULL")
    suspend fun moveOverdueTo(today: Long)

    @Query("SELECT * FROM task WHERE id = :id")
    suspend fun byId(id: Long): TaskEntity?

    @Query("DELETE FROM task WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface SyllabusDao {
    @Query("SELECT * FROM chapter ORDER BY subject, classLevel, sortOrder")
    fun chapters(): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM stage_tick")
    fun ticks(): Flow<List<StageTickEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertChapters(chapters: List<ChapterEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun tick(tick: StageTickEntity)

    @Query("DELETE FROM stage_tick WHERE chapterId = :chapterId AND stage = :stage")
    suspend fun untick(chapterId: String, stage: Stage)
}
