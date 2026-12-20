package com.basharat.neet

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.basharat.neet.data.DayClock
import com.basharat.neet.data.StudyDayRepository
import com.basharat.neet.data.Subject
import com.basharat.neet.data.SyllabusRepository
import com.basharat.neet.data.TaskRepository
import com.basharat.neet.data.db.Migrations
import com.basharat.neet.data.db.NeetDatabase
import com.basharat.neet.data.seed.NcertSyllabus
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * v0.21.0 (DB v5): a real version-4 database file (built from the exported schemas/.../4.json, the shape every phone
 * on v0.14 - v0.20 has) with chapters, renamed order, columns, ticks and tasks, then opened by Room with every
 * migration. Room checks the migrated schema against the v5 entities on open, so a wrong migration fails here.
 * Then the new chapter actions (rename, add, delete, reset order) and copy run on that same data.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MigrationV5Test {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val name = "migration-v5-test.db"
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

    /** Creates [name] exactly as Room v4 left it, with sample data. */
    private fun createV4() {
        val file = context.getDatabasePath(name)
        file.parentFile?.mkdirs()
        val s = schema(4)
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
        // The 79 NCERT chapters as the old app stored them (every che* chapter under CHEMISTRY),
        // one renamed order in Physics (Laws of Motion first).
        NcertSyllabus.chapters.forEach { c ->
            val order = if (c.id == "phy11_05") 0 else c.sortOrder
            val oldSubject = if (c.id.startsWith("che")) "CHEMISTRY" else c.subject.name
            sql.execSQL(
                "INSERT INTO chapter (id, subject, classLevel, ncertNumber, title, sortOrder) VALUES (?, ?, ?, ?, ?, ?)",
                arrayOf<Any>(c.id, oldSubject, c.classLevel, c.ncertNumber, c.title, order),
            )
        }
        var colId = 1L
        // Old enum order: Physics 1..3, Chemistry 4..6, Botany 7..9, Zoology 10..12.
        listOf("PHYSICS", "CHEMISTRY", "BOTANY", "ZOOLOGY").forEach { subj ->
            listOf("NCERT read", "Notes", "PYQs").forEachIndexed { i, n ->
                sql.execSQL("INSERT INTO progress_column (id, subject, name, position) VALUES (?, ?, ?, ?)", arrayOf<Any>(colId++, subj, n, i))
            }
        }
        // Ticks: phy11_01 x3 (Physics columns 1..3), che12_10 col 4, bio11_09 (Zoology) col 10.
        listOf("phy11_01" to 1L, "phy11_01" to 2L, "phy11_01" to 3L, "che12_10" to 4L, "bio11_09" to 10L).forEachIndexed { i, (ch, col) ->
            sql.execSQL("INSERT INTO cell_tick (chapterId, columnId, doneAt) VALUES (?, ?, ?)", arrayOf<Any>(ch, col, 1_000L + i))
        }
        val today = LocalDate.now().toEpochDay()
        sql.execSQL("INSERT INTO task (id, title, dueEpochDay, completedAt, createdAt, orderKey, parentId, dueMinute) VALUES (1, 'Revise optics', ?, NULL, 0, 1.0, NULL, 1080)", arrayOf<Any>(today))
        sql.execSQL("INSERT INTO task (id, title, dueEpochDay, completedAt, createdAt, orderKey, parentId, dueMinute) VALUES (2, 'PYQs', ?, NULL, 0, 2.0, NULL, NULL)", arrayOf<Any>(today))
        sql.execSQL("INSERT INTO task (id, title, dueEpochDay, completedAt, createdAt, orderKey, parentId, dueMinute) VALUES (3, '2019 paper', ?, 5, 0, 3.0, 2, NULL)", arrayOf<Any>(today))
        sql.execSQL("INSERT INTO task (id, title, dueEpochDay, completedAt, createdAt, orderKey, parentId, dueMinute) VALUES (4, '2020 paper', ?, NULL, 0, 4.0, 2, NULL)", arrayOf<Any>(today))
        sql.execSQL("INSERT INTO study_day (epochDay) VALUES (?)", arrayOf<Any>(today))
        sql.version = 4
        sql.close()
    }

    private fun open(): NeetDatabase = Room.databaseBuilder(context, NeetDatabase::class.java, name)
        .addMigrations(*Migrations.ALL)
        .allowMainThreadQueries()
        .build()
        .also { db = it }

    @Test fun v4ToV5KeepsEverything() = runBlocking {
        createV4()
        val d = open()
        val chapters = d.syllabus().chapters().first()
        assertEquals(79, chapters.size)
        assertTrue(chapters.none { it.custom })
        assertEquals(0, chapters.first { it.id == "phy11_05" }.sortOrder) // the student's order is kept
        assertEquals("Laws of Motion", chapters.first { it.id == "phy11_04" }.title)
        // v0.27.0 (DB v6) also ran: che12_10 is Organic now, its tick moved to Organic's copy of column 4 (id 16).
        val ticks = d.syllabus().ticks().first().map { it.chapterId to it.columnId }.toSet()
        assertEquals(setOf("phy11_01" to 1L, "phy11_01" to 2L, "phy11_01" to 3L, "che12_10" to 16L, "bio11_09" to 10L), ticks)
        assertEquals(18, d.syllabus().columns().first().size)
        val tasks = d.tasks().byIds(listOf(1, 2, 3, 4))
        assertEquals(4, tasks.size)
        assertEquals(1080, tasks.first { it.id == 1L }.dueMinute)
        assertEquals(2L, tasks.first { it.id == 4L }.parentId)
        assertEquals(6, d.openHelper.readableDatabase.version)
    }

    @Test fun chapterActionsAfterTheMigration() = runBlocking {
        createV4()
        val d = open()
        val clock = DayClock()
        val repo = SyllabusRepository(d, StudyDayRepository(d.studyDays(), clock))

        // Rename an NCERT chapter; an empty name puts the NCERT name back. Its ticks never move.
        repo.renameChapter("phy11_01", "  Units & Measures ")
        assertEquals("Units & Measures", d.syllabus().chapter("phy11_01")?.title)
        repo.renameChapter("phy11_01", "")
        assertEquals("Units and Measurements", d.syllabus().chapter("phy11_01")?.title)
        assertEquals(3, d.syllabus().ticks().first().count { it.chapterId == "phy11_01" })

        // Add "Basic Maths" after Units and Measurements (Physics order: phy11_05 first, then phy11_01, ...).
        val id = repo.addChapter(Subject.PHYSICS, "Basic Maths", afterId = "phy11_01")
        assertNotNull(id)
        val physics = d.syllabus().chaptersOf(Subject.PHYSICS)
        assertEquals(29, physics.size)
        assertEquals(listOf("phy11_05", "phy11_01", id), physics.take(3).map { it.id })
        val added = physics[2]
        assertTrue(added.custom)
        assertEquals(11, added.classLevel)
        assertEquals(0, added.ncertNumber)
        assertEquals((1..29).toList(), physics.map { it.sortOrder })
        // At the start and at the end.
        val first = repo.addChapter(Subject.PHYSICS, "Vectors", afterId = SyllabusRepository.AT_START)
        val last = repo.addChapter(Subject.PHYSICS, "Revision week", afterId = null)
        val p2 = d.syllabus().chaptersOf(Subject.PHYSICS)
        assertEquals(first, p2.first().id)
        assertEquals(last, p2.last().id)
        assertEquals(12, p2.last().classLevel) // takes the class of the chapter before it
        // Blank names are refused.
        assertNull(repo.addChapter(Subject.PHYSICS, "   ", afterId = null))

        // Tick the new chapter, then delete it: its ticks go, nothing else changes.
        repo.setTick(id!!, 1L, true)
        assertEquals(6, d.syllabus().ticks().first().size)
        assertTrue(repo.deleteChapter(id))
        assertNull(d.syllabus().chapter(id))
        assertEquals(5, d.syllabus().ticks().first().size)
        // NCERT chapters can never be deleted.
        assertFalse(repo.deleteChapter("phy11_01"))
        assertNotNull(d.syllabus().chapter("phy11_01"))

        // Reset order: NCERT order, chapters the student added at the end of their class.
        repo.resetOrder(Subject.PHYSICS)
        val reset = d.syllabus().chaptersOf(Subject.PHYSICS)
        assertEquals("phy11_01", reset.first().id)
        val class11 = reset.filter { it.classLevel == 11 }
        assertEquals(first, class11.last().id)
        assertEquals(last, reset.last().id)
        assertEquals("phy12_14", reset[reset.size - 2].id)
    }

    @Test fun copyKeepsOriginals() = runBlocking {
        createV4()
        val d = open()
        val clock = DayClock()
        val tasks = TaskRepository(d, clock, StudyDayRepository(d.studyDays(), clock)) {}
        val today = clock.now()
        val tomorrow = today.plusDays(1)
        val r = tasks.copyTo(listOf(1L, 2L), tomorrow, nowMinute = 0, today = today)
        assertEquals(2, r.copied)
        val onTomorrow = d.tasks().onDayOnce(tomorrow.toEpochDay())
        assertEquals(setOf("Revise optics", "PYQs"), onTomorrow.map { it.title }.toSet())
        assertTrue(onTomorrow.all { it.completedAt == null })
        assertEquals(1080, onTomorrow.first { it.title == "Revise optics" }.dueMinute) // still ahead tomorrow
        val list = onTomorrow.first { it.title == "PYQs" }
        assertEquals(listOf("2020 paper"), d.tasks().subtasks(list.id).map { it.title }) // unfinished subtasks only
        // Originals untouched.
        assertEquals(today.toEpochDay(), d.tasks().byId(1)?.dueEpochDay)
        assertEquals(5L, d.tasks().byId(3)?.completedAt)
        // A second copy skips what is already there.
        val again = tasks.copyTo(listOf(1L), tomorrow, nowMinute = 0, today = today)
        assertEquals(0, again.copied)
        assertEquals(1, again.skipped)
        // A finished list copied on purpose comes whole (all subtasks, unticked).
        tasks.setDone(2L, true)
        val later = today.plusDays(3)
        tasks.copyTo(listOf(2L), later, nowMinute = 0, today = today)
        val copy = d.tasks().onDayOnce(later.toEpochDay()).single()
        val subs = d.tasks().subtasks(copy.id)
        assertEquals(listOf("2019 paper", "2020 paper"), subs.map { it.title })
        assertTrue(subs.all { it.completedAt == null })
        assertNull(copy.completedAt)
    }
}
