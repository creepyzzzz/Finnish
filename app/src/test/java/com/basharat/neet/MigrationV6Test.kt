package com.basharat.neet

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.basharat.neet.data.DayClock
import com.basharat.neet.data.StudyDayRepository
import com.basharat.neet.data.Subject
import com.basharat.neet.data.SyllabusRepository
import com.basharat.neet.data.db.Migrations
import com.basharat.neet.data.db.NeetDatabase
import com.basharat.neet.data.seed.NcertSyllabus
import com.basharat.neet.data.settings.celebratedOnRead
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * v0.27.0 (DB v6): a real v5 database with Chemistry chapters, custom Chemistry columns, ticks in every
 * future branch, custom Chemistry chapters and tasks, opened by Room. Chemistry must disappear as a subject,
 * Physical / Inorganic / Organic must inherit its columns, and every tick must land on the right chapter/column.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MigrationV6Test {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val name = "migration-v6-test.db"
    private var db: NeetDatabase? = null

    @Before fun clean() {
        context.deleteDatabase(name)
    }

    @After fun close() {
        db?.close()
        context.deleteDatabase(name)
    }

    private fun schema(version: Int): JSONObject {
        val f = listOf("schemas", "app/schemas").map { File(it, "com.basharat.neet.data.db.NeetDatabase/$version.json") }.first { it.isFile }
        return JSONObject(f.readText()).getJSONObject("database")
    }

    private fun createV5() {
        val file = context.getDatabasePath(name)
        file.parentFile?.mkdirs()
        val s = schema(5)
        val sql = SQLiteDatabase.openOrCreateDatabase(file, null)
        val entities = s.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val e = entities.getJSONObject(i)
            val table = e.getString("tableName")
            sql.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", table))
            val idx = e.optJSONArray("indices") ?: continue
            for (j in 0 until idx.length()) sql.execSQL(idx.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
        }
        val setup = s.getJSONArray("setupQueries")
        for (i in 0 until setup.length()) sql.execSQL(setup.getString(i))

        // All 79 NCERT chapters as v0.26.2 stored them: every che* chapter under CHEMISTRY.
        NcertSyllabus.chapters.forEach { c ->
            val oldSubject = if (c.id.startsWith("che")) "CHEMISTRY" else c.subject.name
            sql.execSQL(
                "INSERT INTO chapter (id, subject, classLevel, ncertNumber, title, sortOrder, custom) VALUES (?, ?, ?, ?, ?, ?, 0)",
                arrayOf<Any>(c.id, oldSubject, c.classLevel, c.ncertNumber, c.title, c.sortOrder),
            )
        }
        // Custom chapters added under old Chemistry: obvious Organic/Inorganic titles and one unknown.
        listOf(
            Triple("cus_organic01", "Organic revision", 11),
            Triple("cus_salt000001", "Salt analysis", 12),
            Triple("cus_mystery001", "Mystery topic", 11),
        ).forEachIndexed { i, (id, title, level) ->
            sql.execSQL(
                "INSERT INTO chapter (id, subject, classLevel, ncertNumber, title, sortOrder, custom) VALUES (?, 'CHEMISTRY', ?, 0, ?, ?, 1)",
                arrayOf<Any>(id, level, title, 900 + i),
            )
        }

        // Two columns per old subject. Chemistry columns are custom-named and out of position order on purpose.
        var colId = 1L
        listOf("PHYSICS", "BOTANY", "ZOOLOGY").forEach { subject ->
            listOf("NCERT read", "PYQs").forEachIndexed { i, n ->
                sql.execSQL("INSERT INTO progress_column (id, subject, name, position) VALUES (?, ?, ?, ?)", arrayOf<Any>(colId++, subject, n, i))
            }
        }
        // Chemistry: id 7 = "PYQ set" (position 1), id 8 = "Read first" (position 0).
        sql.execSQL("INSERT INTO progress_column (id, subject, name, position) VALUES (7, 'CHEMISTRY', 'PYQ set', 1)")
        sql.execSQL("INSERT INTO progress_column (id, subject, name, position) VALUES (8, 'CHEMISTRY', 'Read first', 0)")

        // Ticks: Physical chapter, Inorganic chapter, Organic chapter, custom Organic chapter, Physics chapter.
        listOf(
            Triple("che11_01", 8L, 101L),
            Triple("che11_03", 7L, 102L),
            Triple("che11_08", 8L, 103L),
            Triple("cus_organic01", 7L, 104L),
            Triple("phy11_01", 1L, 105L),
        ).forEach { (ch, col, at) ->
            sql.execSQL("INSERT INTO cell_tick (chapterId, columnId, doneAt) VALUES (?, ?, ?)", arrayOf<Any>(ch, col, at))
        }
        sql.execSQL(
            "INSERT INTO task (id, title, dueEpochDay, completedAt, createdAt, orderKey, parentId, dueMinute) VALUES (1, 'Keep me', 20000, NULL, 0, 1.0, NULL, NULL)",
        )
        sql.version = 5
        sql.close()
    }

    private fun open(): NeetDatabase = Room.databaseBuilder(context, NeetDatabase::class.java, name)
        .addMigrations(*Migrations.ALL)
        .allowMainThreadQueries()
        .build()
        .also { db = it }

    @Test fun v5ToV6SplitsChemistryAndKeepsEverything() = runBlocking {
        createV5()
        val d = open()
        assertEquals(6, d.openHelper.readableDatabase.version)

        val chapters = d.syllabus().chapters().first()
        assertEquals(82, chapters.size)
        assertTrue(chapters.none { it.subject.name == "CHEMISTRY" })
        val counts = chapters.groupingBy { it.subject }.eachCount()
        assertEquals(28, counts[Subject.PHYSICS])
        assertEquals(9, counts[Subject.PHYSICAL]) // 8 NCERT + Mystery topic
        assertEquals(5, counts[Subject.INORGANIC]) // 4 NCERT + Salt analysis
        assertEquals(8, counts[Subject.ORGANIC]) // 7 NCERT + Organic revision
        assertEquals(15, counts[Subject.ZOOLOGY])
        assertEquals(17, counts[Subject.BOTANY])
        assertEquals(Subject.ORGANIC, chapters.first { it.id == "cus_organic01" }.subject)
        assertEquals(Subject.INORGANIC, chapters.first { it.id == "cus_salt000001" }.subject)
        assertEquals(Subject.PHYSICAL, chapters.first { it.id == "cus_mystery001" }.subject)

        // Each new subject copied Chemistry's columns, in Chemistry's position order.
        listOf(Subject.PHYSICAL, Subject.INORGANIC, Subject.ORGANIC).forEach { subject ->
            assertEquals(listOf("Read first", "PYQ set"), d.syllabus().columnsOf(subject).map { it.name })
        }
        // Physical kept the old column ids.
        assertEquals(listOf(8L, 7L), d.syllabus().columnsOf(Subject.PHYSICAL).map { it.id })

        // Every tick survived, on the right chapter and the matching copied column, doneAt intact.
        val repo = SyllabusRepository(d, StudyDayRepository(d.studyDays(), DayClock()))
        val snap = repo.snapshot().first()
        fun doneAt(subject: Subject, chapterId: String): List<Long?> =
            snap.subjects.first { it.subject == subject }.chapters.first { it.chapter.id == chapterId }.doneAt
        assertEquals(listOf(101L, null), doneAt(Subject.PHYSICAL, "che11_01"))
        assertEquals(listOf(null, 102L), doneAt(Subject.INORGANIC, "che11_03"))
        assertEquals(listOf(103L, null), doneAt(Subject.ORGANIC, "che11_08"))
        assertEquals(listOf(null, 104L), doneAt(Subject.ORGANIC, "cus_organic01"))
        assertEquals(5, snap.steps)
        // 82 chapters x 2 columns each: Chemistry is counted once, never three times.
        assertEquals(164, snap.totalSteps)
        assertEquals("Keep me", d.tasks().byId(1)?.title)

        // Grouping stays editable: move a Physical chapter to Organic; its tick follows by column name.
        assertTrue(repo.moveChapter("che11_01", Subject.ORGANIC))
        val moved = repo.snapshot().first()
        val organic = moved.subjects.first { it.subject == Subject.ORGANIC }
        assertEquals(listOf(101L, null), organic.chapters.first { it.chapter.id == "che11_01" }.doneAt)
        assertEquals(5, moved.steps)
        assertEquals(164, moved.totalSteps)
    }

    @Test fun celebratedMaskBaselines() {
        // Any pre-v0.27 mask reads as never-set, so the watcher baselines the current mask silently:
        // no celebration replays after the update, even for a branch that was already 100 %.
        assertEquals(-1, celebratedOnRead(-1, migrated = false))
        assertEquals(-1, celebratedOnRead(0, migrated = false))
        assertEquals(-1, celebratedOnRead(0b0011111, migrated = false))
        // Masks written from v0.27.0 on pass through untouched.
        assertEquals(0b1010101, celebratedOnRead(0b1010101, migrated = true))
        assertEquals(-1, celebratedOnRead(-1, migrated = true))
    }
}
