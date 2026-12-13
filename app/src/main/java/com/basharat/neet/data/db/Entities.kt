package com.basharat.neet.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.basharat.neet.data.Stage
import com.basharat.neet.data.Subject

/** One NCERT chapter. Seeded from [com.basharat.neet.data.seed.NcertSyllabus]; ids are stable forever. */
@Entity(tableName = "chapter", indices = [Index("subject", "classLevel", "sortOrder")])
data class ChapterEntity(
    @PrimaryKey val id: String,
    val subject: Subject,
    val classLevel: Int,
    val ncertNumber: Int,
    val title: String,
    val sortOrder: Int,
)

/** A ticked stage. A row exists = ticked; deleting the row un-ticks it. */
@Entity(
    tableName = "stage_tick",
    primaryKeys = ["chapterId", "stage"],
    foreignKeys = [
        ForeignKey(
            entity = ChapterEntity::class,
            parentColumns = ["id"],
            childColumns = ["chapterId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class StageTickEntity(
    val chapterId: String,
    val stage: Stage,
    val doneAt: Long,
)

/** A to-do. [dueEpochDay] is LocalDate.toEpochDay(); [completedAt] null means open. */
@Entity(tableName = "task", indices = [Index("dueEpochDay"), Index("completedAt")])
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val dueEpochDay: Long,
    val completedAt: Long?,
    val createdAt: Long,
    val orderKey: Double,
    val subject: Subject?,
    val chapterId: String?,
)
