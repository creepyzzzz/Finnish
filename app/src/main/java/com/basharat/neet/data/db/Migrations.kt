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

    val ALL: Array<Migration> get() = arrayOf(V1_TO_V2, V2_TO_V3, V3_TO_V4, V4_TO_V5, V5_TO_V6)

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

    /**
     * v0.27.0: Chemistry stops being a subject. Its chapters move permanently to Physical, Inorganic or Organic
     * (the same way Biology is Zoology and Botany). Chapter ids, titles, class, order and ticks are kept:
     * Physical keeps the old Chemistry column ids, Inorganic and Organic get copies of those columns (same names
     * and order) and their ticks are re-pointed to the copies. A chapter the student added under Chemistry is
     * placed by obvious title words, otherwise Physical, so nothing is hidden or lost. Schema shape is unchanged;
     * the version bump exists only to run this data move once. Matches schemas/.../6.json.
     */
    val V5_TO_V6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            data class OldColumn(val id: Long, val name: String, val position: Int)
            data class OldChapter(val id: String, val title: String, val custom: Boolean)

            val oldColumns = ArrayList<OldColumn>()
            db.query("SELECT id, name, position FROM progress_column WHERE subject = 'CHEMISTRY' ORDER BY position, id").use { c ->
                while (c.moveToNext()) oldColumns += OldColumn(c.getLong(0), c.getString(1), c.getInt(2))
            }
            val oldChapters = ArrayList<OldChapter>()
            db.query("SELECT id, title, custom FROM chapter WHERE subject = 'CHEMISTRY' ORDER BY sortOrder, classLevel, ncertNumber, id").use { c ->
                while (c.moveToNext()) oldChapters += OldChapter(c.getString(0), c.getString(1), c.getInt(2) != 0)
            }
            if (oldColumns.isEmpty() && oldChapters.isEmpty()) {
                // Already split (defensive; a real v5 database always has Chemistry rows).
                listOf(Subject.PHYSICAL, Subject.INORGANIC, Subject.ORGANIC).forEach { subject ->
                    var count = 0
                    db.query("SELECT COUNT(*) FROM progress_column WHERE subject = ?", arrayOf(subject.name)).use { c ->
                        if (c.moveToFirst()) count = c.getInt(0)
                    }
                    if (count == 0) insertColumnsV3(db, "progress_column", subject.name, DefaultColumns)
                }
                return
            }

            // Columns: Physical keeps the old ids; Inorganic/Organic get exact copies.
            val copies = HashMap<Subject, Map<Long, Long>>()
            if (oldColumns.isEmpty()) {
                listOf(Subject.PHYSICAL, Subject.INORGANIC, Subject.ORGANIC).forEach { subject ->
                    insertColumnsV3(db, "progress_column", subject.name, DefaultColumns)
                }
            } else {
                db.execSQL("UPDATE progress_column SET subject = ? WHERE subject = 'CHEMISTRY'", arrayOf<Any>(Subject.PHYSICAL.name))
                listOf(Subject.INORGANIC, Subject.ORGANIC).forEach { subject ->
                    val map = HashMap<Long, Long>()
                    oldColumns.forEach { col ->
                        val values = ContentValues().apply {
                            put("subject", subject.name)
                            put("name", col.name)
                            put("position", col.position)
                        }
                        map[col.id] = db.insert("progress_column", SQLiteDatabase.CONFLICT_ABORT, values)
                    }
                    copies[subject] = map
                }
            }

            // Chapters: NCERT ids by the fixed classification; added chapters by title words, else Physical.
            val bySubject = HashMap<Subject, MutableList<String>>()
            oldChapters.forEach { chapter ->
                val subject = ChemistryChapterSubject[chapter.id] ?: customChemistrySubject(chapter.title)
                bySubject.getOrPut(subject) { ArrayList() } += chapter.id
                db.execSQL("UPDATE chapter SET subject = ? WHERE id = ?", arrayOf<Any>(subject.name, chapter.id))
            }

            // Ticks: Physical chapters keep pointing at the old column ids. Inorganic/Organic ticks move to copies.
            listOf(Subject.INORGANIC, Subject.ORGANIC).forEach { subject ->
                val map = copies[subject].orEmpty()
                bySubject[subject].orEmpty().forEach { chapterId ->
                    map.forEach { (oldId, newId) ->
                        db.execSQL(
                            "UPDATE cell_tick SET columnId = ? WHERE chapterId = ? AND columnId = ?",
                            arrayOf<Any>(newId, chapterId, oldId),
                        )
                    }
                }
            }

            // One clean 1..n study sequence per new subject, preserving the old relative order.
            listOf(Subject.PHYSICAL, Subject.INORGANIC, Subject.ORGANIC).forEach { subject ->
                val ids = ArrayList<String>()
                db.query(
                    "SELECT id FROM chapter WHERE subject = ? ORDER BY sortOrder, classLevel, ncertNumber, id",
                    arrayOf(subject.name),
                ).use { c -> while (c.moveToNext()) ids += c.getString(0) }
                ids.forEachIndexed { i, id ->
                    db.execSQL("UPDATE chapter SET sortOrder = ? WHERE id = ?", arrayOf<Any>(i + 1, id))
                }
            }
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
                OldSubjects.forEach { s -> insertColumnsV3(db, "progress_column_new", s, DefaultColumns) }
            } else {
                OldSubjects.forEach { s ->
                    old.forEachIndexed { i, col ->
                        val values = ContentValues().apply {
                            if (s == "PHYSICS") put("id", col.id)
                            put("subject", s)
                            put("name", rename[col.name] ?: col.name)
                            put("position", i)
                        }
                        val newId = db.insert("progress_column_new", SQLiteDatabase.CONFLICT_ABORT, values)
                        if (s != "PHYSICS") {
                            db.execSQL(
                                "UPDATE cell_tick SET columnId = ? WHERE columnId = ? AND chapterId IN (SELECT id FROM chapter WHERE subject = ?)",
                                arrayOf<Any>(newId, col.id, s),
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

    /** Fresh install: each subject's default columns. */
    fun insertDefaultColumnsV3(db: SupportSQLiteDatabase) {
        Subject.entries.forEach { s -> insertColumnsV3(db, "progress_column", s.name, DefaultColumns) }
    }

    private fun insertColumnsV3(db: SupportSQLiteDatabase, table: String, subject: String, names: List<String>) {
        names.forEachIndexed { i, name ->
            val values = ContentValues().apply {
                put("subject", subject)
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

    /** Subject names as stored before v0.27.0, in the old enum order. Old migrations must never follow the new enum. */
    private val OldSubjects = listOf("PHYSICS", "CHEMISTRY", "BOTANY", "ZOOLOGY")

    /** v0.27.0 fixed classification of the 19 NCERT Chemistry chapters, by permanent chapter id. */
    private val ChemistryChapterSubject: Map<String, Subject> = mapOf(
        "che11_01" to Subject.PHYSICAL, // Some Basic Concepts of Chemistry
        "che11_02" to Subject.PHYSICAL, // Structure of Atom
        "che11_03" to Subject.INORGANIC, // Classification of Elements and Periodicity in Properties
        "che11_04" to Subject.INORGANIC, // Chemical Bonding and Molecular Structure
        "che11_05" to Subject.PHYSICAL, // Thermodynamics
        "che11_06" to Subject.PHYSICAL, // Equilibrium
        "che11_07" to Subject.PHYSICAL, // Redox Reactions
        "che11_08" to Subject.ORGANIC, // Organic Chemistry: Some Basic Principles and Techniques
        "che11_09" to Subject.ORGANIC, // Hydrocarbons
        "che12_01" to Subject.PHYSICAL, // Solutions
        "che12_02" to Subject.PHYSICAL, // Electrochemistry
        "che12_03" to Subject.PHYSICAL, // Chemical Kinetics
        "che12_04" to Subject.INORGANIC, // The d- and f-Block Elements
        "che12_05" to Subject.INORGANIC, // Coordination Compounds
        "che12_06" to Subject.ORGANIC, // Haloalkanes and Haloarenes
        "che12_07" to Subject.ORGANIC, // Alcohols, Phenols and Ethers
        "che12_08" to Subject.ORGANIC, // Aldehydes, Ketones and Carboxylic Acids
        "che12_09" to Subject.ORGANIC, // Amines
        "che12_10" to Subject.ORGANIC, // Biomolecules
    )

    /** A chapter added under old Chemistry: obvious title words decide; anything else lands in Physical, visible. */
    private fun customChemistrySubject(title: String): Subject {
        val t = title.lowercase()
        val organic = listOf(
            "organic", "hydrocarbon", "haloalkane", "haloarene", "alcohol", "phenol", "ether",
            "aldehyde", "ketone", "carboxylic", "amine", "biomolecule", "goc", "isomer",
        )
        val inorganic = listOf(
            "inorganic", "coordination", "periodic", "d-block", "f-block", "d and f", "salt analysis",
            "chemical bonding", "block elements",
        )
        return when {
            organic.any { it in t } -> Subject.ORGANIC
            inorganic.any { it in t } -> Subject.INORGANIC
            else -> Subject.PHYSICAL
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
