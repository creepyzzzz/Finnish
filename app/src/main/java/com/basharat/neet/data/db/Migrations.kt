package com.basharat.neet.data.db

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.basharat.neet.data.DefaultColumns
import com.basharat.neet.data.Stage
import com.basharat.neet.data.Subject
import java.time.Instant
import java.time.ZoneId

/**
 * Schema history. Never use destructive fallback: this is the student's real progress.
 * Every CREATE statement below is copied from the exported schema JSON (app/schemas/.../2.json and 3.json) so
 * Room's validation matches exactly. Room runs migrations with foreign keys off (it turns them on in onOpen and
 * runs a foreign_key_check after), so tables can be rebuilt without cascading deletes.
 */
object Migrations {

    val ALL: Array<Migration> get() = arrayOf(V1_TO_V2, V2_TO_V3, V3_TO_V4, V4_TO_V5)

    /**
     * v0.2.0 -> v0.3.0:
     * 1. Columns become per subject. Every subject gets its own copy of the shared set (same names and order).
     *    Physics keeps the original ids, so its ticks need no change; the other subjects' ticks move to their new
     *    copy. Old short default names that were never renamed get the new full names (Read -> NCERT read, ...).
     *    The unused `icon` column goes (icons now follow the column name).
     * 2. Tasks become general: `subject` and `chapterId` are dropped (titles, dates, order, subtasks kept).
     */
    /**
     * v0.14.0: tasks can be scheduled at a time of day. One nullable column added in place (ALTER TABLE keeps every
     * row, id, tick and order exactly as it was); existing tasks get NULL = no time. Matches schemas/.../4.json.
     */
    val V3_TO_V4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `task` ADD COLUMN `dueMinute` INTEGER")
        }
    }

    /**
     * v0.21.0: chapters the student adds. One column added in place with a default (ALTER TABLE keeps every chapter,
     * id, title, order and every tick exactly as it was); existing chapters are NCERT chapters (custom = 0).
     * Matches schemas/.../5.json. Verified by MigrationV5Test (a real v4 file, opened by Room with every migration).
     */
    val V4_TO_V5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `chapter` ADD COLUMN `custom` INTEGER NOT NULL DEFAULT 0")
        }
    }

    val V2_TO_V3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            data class OldColumn(val id: Long, val name: String, val position: Int)
            val old = ArrayList<OldColumn>()
            db.query("SELECT id, name, position FROM progress_column ORDER BY position, id").use { c ->
                while (c.moveToNext()) old += OldColumn(c.getLong(0), c.getString(1), c.getInt(2))
            }
            val rename = mapOf("Read" to DefaultColumns[0], "Rev 1" to DefaultColumns[3], "Rev 2" to DefaultColumns[4], "Mock" to DefaultColumns[5])

            db.execSQL(CREATE_COLUMN_V3.replace("`progress_column`", "`progress_column_new`"))
            if (old.isEmpty()) {
                Subject.entries.forEach { s -> insertColumnsV3(db, "progress_column_new", s, DefaultColumns) }
            } else {
                Subject.entries.forEach { s ->
                    old.forEachIndexed { i, col ->
                        val values = ContentValues().apply {
                            if (s == Subject.PHYSICS) put("id", col.id)
                            put("subject", s.name)
                            put("name", rename[col.name] ?: col.name)
                            put("position", i)
                        }
                        val newId = db.insert("progress_column_new", SQLiteDatabase.CONFLICT_ABORT, values)
                        if (s != Subject.PHYSICS) {
                            db.execSQL(
                                "UPDATE cell_tick SET columnId = ? WHERE columnId = ? AND chapterId IN (SELECT id FROM chapter WHERE subject = ?)",
                                arrayOf<Any>(newId, col.id, s.name),
                            )
                        }
                    }
                }
            }
            db.execSQL("DROP TABLE progress_column")
            db.execSQL("ALTER TABLE progress_column_new RENAME TO progress_column")
            db.execSQL(CREATE_COLUMN_V3_INDEX)

            db.execSQL(CREATE_TASK_V3.replace("`task`", "`task_new`").replace("REFERENCES `task_new`", "REFERENCES `task`"))
            db.execSQL(
                "INSERT INTO task_new (id, title, dueEpochDay, completedAt, createdAt, orderKey, parentId) " +
                    "SELECT id, title, dueEpochDay, completedAt, createdAt, orderKey, parentId FROM task",
            )
            db.execSQL("DROP TABLE task")
            db.execSQL("ALTER TABLE task_new RENAME TO task")
            TASK_INDICES.forEach(db::execSQL)
        }
    }

    /** Fresh install (v3 schema): each subject's default columns. */
    fun insertDefaultColumnsV3(db: SupportSQLiteDatabase) {
        Subject.entries.forEach { s -> insertColumnsV3(db, "progress_column", s, DefaultColumns) }
    }

    private fun insertColumnsV3(db: SupportSQLiteDatabase, table: String, subject: Subject, names: List<String>) {
        names.forEachIndexed { i, name ->
            val values = ContentValues().apply {
                put("subject", subject.name)
                put("name", name)
                put("position", i)
            }
            db.insert(table, SQLiteDatabase.CONFLICT_ABORT, values)
        }
    }

    /** v0.1.0 -> v0.2.0: editable columns, subject-wide chapter order, subtasks, study days. */
    val V1_TO_V2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // 1. Columns: one shared, editable set. The six old stages become rows 1..6.
            db.execSQL(CREATE_COLUMN)
            insertDefaultColumnsV2(db)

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

    /** The v2 shared column set (v1 -> v2 migration only). Ids match [Stage.columnId]. */
    private fun insertDefaultColumnsV2(db: SupportSQLiteDatabase) {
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
    // Copied from schemas/com.basharat.neet.data.db.NeetDatabase/3.json.
    private const val CREATE_COLUMN_V3 =
        "CREATE TABLE IF NOT EXISTS `progress_column` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subject` TEXT NOT NULL, `name` TEXT NOT NULL, `position` INTEGER NOT NULL)"
    private const val CREATE_COLUMN_V3_INDEX =
        "CREATE INDEX IF NOT EXISTS `index_progress_column_subject_position` ON `progress_column` (`subject`, `position`)"
    private const val CREATE_TASK_V3 =
        "CREATE TABLE IF NOT EXISTS `task` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `dueEpochDay` INTEGER NOT NULL, `completedAt` INTEGER, `createdAt` INTEGER NOT NULL, `orderKey` REAL NOT NULL, `parentId` INTEGER, FOREIGN KEY(`parentId`) REFERENCES `task`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
    private const val CREATE_STUDY_DAY =
        "CREATE TABLE IF NOT EXISTS `study_day` (`epochDay` INTEGER NOT NULL, PRIMARY KEY(`epochDay`))"
}
