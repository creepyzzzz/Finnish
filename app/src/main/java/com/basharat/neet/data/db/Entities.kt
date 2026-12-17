package com.basharat.neet.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.basharat.neet.data.Subject

/**
 * One NCERT chapter. Seeded from [com.basharat.neet.data.seed.NcertSyllabus]; ids are stable forever.
 * [sortOrder] is the chapter's place in its subject's study sequence (the student's batch order). Default:
 * Class 11 by NCERT number, then Class 12, i.e. `(classLevel - 11) * 100 + ncertNumber`.
 */
@Entity(tableName = "chapter", indices = [Index("subject", "classLevel", "sortOrder")])
data class ChapterEntity(
    @PrimaryKey val id: String,
    val subject: Subject,
    val classLevel: Int,
    val ncertNumber: Int,
    val title: String,
    val sortOrder: Int,
    /**
     * v0.21.0 (DB v5): a chapter the student added (a topic the batch teaches on its own, e.g. "Basic Maths").
     * Id `cus_<random>`, ncertNumber 0, classLevel = the class of the chapter it was placed after. Only these can be
     * deleted. NCERT chapters can be renamed (their [title] changes; the NCERT name stays in NcertSyllabus).
     */
    @ColumnInfo(defaultValue = "0") val custom: Boolean = false,
)

/**
 * A progress column (NCERT read, Notes, PYQs...). **Per subject** since v0.3.0: each subject has its own set,
 * ordered by [position], renamed / added / deleted / reordered independently.
 */
@Entity(tableName = "progress_column", indices = [Index("subject", "position")])
data class ColumnEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subject: Subject,
    val name: String,
    val position: Int,
)

/** A ticked cell. A row exists = ticked; deleting the row un-ticks it. Deleting a chapter or column removes it. */
@Entity(
    tableName = "cell_tick",
    primaryKeys = ["chapterId", "columnId"],
    foreignKeys = [
        ForeignKey(entity = ChapterEntity::class, parentColumns = ["id"], childColumns = ["chapterId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = ColumnEntity::class, parentColumns = ["id"], childColumns = ["columnId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("columnId")],
)
data class CellTickEntity(
    val chapterId: String,
    val columnId: Long,
    val doneAt: Long,
)

/**
 * A general daily to-do (never tied to a subject or chapter since v0.3.0). [dueEpochDay] is LocalDate.toEpochDay();
 * [completedAt] null means open. [parentId] != null makes it a subtask of that task (one level only).
 * Deleting a parent deletes its subtasks.
 */
@Entity(
    tableName = "task",
    indices = [Index("dueEpochDay"), Index("completedAt"), Index("parentId")],
    foreignKeys = [
        ForeignKey(entity = TaskEntity::class, parentColumns = ["id"], childColumns = ["parentId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val dueEpochDay: Long,
    val completedAt: Long?,
    val createdAt: Long,
    val orderKey: Double,
    val parentId: Long? = null,
    /**
     * v0.14.0: optional time on [dueEpochDay], minutes after local midnight (0..1439). Null = no time (an all-day
     * task). A task with a time gets a reminder at that moment (Reminders). Subtasks never carry a time.
     */
    val dueMinute: Int? = null,
)

/** A local day on which something was studied (a task, subtask or cell ticked). Feeds the streak. */
@Entity(tableName = "study_day")
data class StudyDayEntity(@PrimaryKey val epochDay: Long)
