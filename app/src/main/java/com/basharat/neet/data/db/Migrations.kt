package com.basharat.neet.data.db

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.basharat.neet.data.Stage
import java.time.Instant
import java.time.ZoneId

/**
 * Schema history. Never use destructive fallback: this is the student's real progress.
 * Every CREATE statement below is copied from the exported schema JSON (app/schemas/.../2.json) so Room's
 * validation matches exactly.
 */
object Migrations {

    /** v0.1.0 -> v0.2.0: editable columns, subject-wide chapter order, subtasks, study days. */
    val V1_TO_V2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // 1. Columns: one shared, editable set. The six old stages become rows 1..6.
            db.execSQL(CREATE_COLUMN)
            insertDefaultColumns(db)

            // 2. Ticks: stage_tick(chapterId, stage name) -> cell_tick(chapterId, columnId). Keeps doneAt.
            db.execSQL(CREATE_CELL_TICK)
            db.execSQL(CREATE_CELL_TICK_INDEX)
            val mapping = Stage.entries.joinToString(" ") { "WHEN '${it.name}' THEN ${it.columnId}" }
            val names = Stage.entries.joinToString(",") { "'${it.name}'" }
            db.execSQL(
                "INSERT OR IGNORE INTO cell_tick (chapterId, columnId, doneAt) " +
                    "SELECT chapterId, CASE stage $mapping END, doneAt FROM stage_tick WHERE stage IN ($names)",
            )
            db.execSQL("DROP TABLE stage_tick")

            // 3. Chapter order is now one sequence per subject: Class 11 by NCERT number, then Class 12.
            db.execSQL("UPDATE chapter SET sortOrder = (classLevel - 11) * 100 + ncertNumber")

            // 4. Tasks gain parentId (subtasks). SQLite can't add a foreign key in place, so rebuild the table.
            db.execSQL(CREATE_TASK.replace("`task`", "`task_new`").replace("REFERENCES `task_new`", "REFERENCES `task`"))
            db.execSQL(
                "INSERT INTO task_new (id, title, dueEpochDay, completedAt, createdAt, orderKey, subject, chapterId, parentId) " +
                    "SELECT id, title, dueEpochDay, completedAt, createdAt, orderKey, subject, chapterId, NULL FROM task",
            )
            db.execSQL("DROP TABLE task")
            db.execSQL("ALTER TABLE task_new RENAME TO task")
            TASK_INDICES.forEach(db::execSQL)

            // 5. Study days for the streak, back-filled from completed tasks and ticks (in the device time zone).
            db.execSQL(CREATE_STUDY_DAY)
            val zone = ZoneId.systemDefault()
            val days = HashSet<Long>()
            fun collect(sql: String) {
                db.query(sql).use { c ->
                    while (c.moveToNext()) {
                        if (!c.isNull(0)) days += Instant.ofEpochMilli(c.getLong(0)).atZone(zone).toLocalDate().toEpochDay()
                    }
                }
            }
            collect("SELECT completedAt FROM task WHERE completedAt IS NOT NULL")
            collect("SELECT doneAt FROM cell_tick")
            days.forEach { d ->
                db.insert("study_day", SQLiteDatabase.CONFLICT_IGNORE, ContentValues().apply { put("epochDay", d) })
            }
        }
    }

    /** The default column set (fresh install and migration). Ids match [Stage.columnId]. */
    fun insertDefaultColumns(db: SupportSQLiteDatabase) {
        Stage.entries.forEachIndexed { i, s ->
            val values = ContentValues().apply {
                put("id", s.columnId)
                put("name", s.label)
                put("position", i)
                put("icon", s.icon)
            }
            db.insert("progress_column", SQLiteDatabase.CONFLICT_IGNORE, values)
        }
    }

    // Copied from schemas/com.basharat.neet.data.db.NeetDatabase/2.json (with ${TABLE_NAME} filled in).
    private const val CREATE_COLUMN =
        "CREATE TABLE IF NOT EXISTS `progress_column` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `position` INTEGER NOT NULL, `icon` TEXT)"
    private const val CREATE_CELL_TICK =
        "CREATE TABLE IF NOT EXISTS `cell_tick` (`chapterId` TEXT NOT NULL, `columnId` INTEGER NOT NULL, `doneAt` INTEGER NOT NULL, PRIMARY KEY(`chapterId`, `columnId`), FOREIGN KEY(`chapterId`) REFERENCES `chapter`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`columnId`) REFERENCES `progress_column`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
    private const val CREATE_CELL_TICK_INDEX =
        "CREATE INDEX IF NOT EXISTS `index_cell_tick_columnId` ON `cell_tick` (`columnId`)"
    private const val CREATE_TASK =
        "CREATE TABLE IF NOT EXISTS `task` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `dueEpochDay` INTEGER NOT NULL, `completedAt` INTEGER, `createdAt` INTEGER NOT NULL, `orderKey` REAL NOT NULL, `subject` TEXT, `chapterId` TEXT, `parentId` INTEGER, FOREIGN KEY(`parentId`) REFERENCES `task`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
    private val TASK_INDICES = listOf(
        "CREATE INDEX IF NOT EXISTS `index_task_dueEpochDay` ON `task` (`dueEpochDay`)",
        "CREATE INDEX IF NOT EXISTS `index_task_completedAt` ON `task` (`completedAt`)",
        "CREATE INDEX IF NOT EXISTS `index_task_parentId` ON `task` (`parentId`)",
    )
    private const val CREATE_STUDY_DAY =
        "CREATE TABLE IF NOT EXISTS `study_day` (`epochDay` INTEGER NOT NULL, PRIMARY KEY(`epochDay`))"
}
