package com.finnish.app.data

import androidx.room.withTransaction
import com.finnish.app.AppGraph
import com.finnish.app.data.db.CellTickEntity
import com.finnish.app.data.db.StudyDayEntity
import com.finnish.app.data.db.TaskEntity
import java.time.ZoneId
import kotlin.random.Random

/**
 * FAKE demo data for emulator screenshots. Only reachable in the `-Ptest=true` build (BuildConfig.DEMO_SEED);
 * the phone build never calls it. Adds ~10 weeks of finished tasks (for the contribution graph), a few
 * open tasks and a list for today, and some syllabus ticks.
 */
object DemoSeed {
    suspend fun run(graph: AppGraph) {
        val db = graph.db
        val dao = db.tasks()
        val zone = ZoneId.systemDefault()
        val today = graph.clock.now()
        val rnd = Random(7)
        db.withTransaction {
            var key = dao.maxOrderKey() + 1.0
            for (back in 70 downTo 1) {
                val day = today.minusDays(back.toLong())
                val n = when (rnd.nextInt(10)) { 0, 1 -> 0; 2, 3 -> 1; 4, 5 -> 2; 6, 7 -> 3; 8 -> 5; else -> 7 }
                repeat(n) { i ->
                    val at = day.atTime(9 + i, 15).atZone(zone).toInstant().toEpochMilli()
                    dao.upsert(TaskEntity(title = "Past task $i", dueEpochDay = day.toEpochDay(), completedAt = at, createdAt = at, orderKey = key++))
                }
                if (n > 0) db.studyDays().mark(StudyDayEntity(day.toEpochDay()))
            }
            val now = System.currentTimeMillis()
            val d = today.toEpochDay()
            listOf("Revise Laws of Motion notes", "Solve 30 PYQs: Chemical Bonding", "Read NCERT Biology ch 5").forEach {
                dao.upsert(TaskEntity(title = it, dueEpochDay = d, completedAt = null, createdAt = now, orderKey = key++))
            }
            dao.upsert(TaskEntity(title = "Mock test review", dueEpochDay = d, completedAt = now - 3_600_000, createdAt = now, orderKey = key++))
            val list = dao.upsert(TaskEntity(title = "Organic chemistry revision", dueEpochDay = d, completedAt = null, createdAt = now, orderKey = key++))
            listOf("Hydrocarbons", "Haloalkanes", "Alcohols and phenols").forEachIndexed { i, t ->
                dao.upsert(TaskEntity(title = t, dueEpochDay = d, completedAt = if (i == 0) now else null, createdAt = now, orderKey = key++, parentId = list))
            }
            val syl = db.syllabus()
            val cols = syl.columnsOf(Subject.PHYSICS)
            syl.chaptersOf(Subject.PHYSICS).take(6).forEachIndexed { ci, ch ->
                cols.take(6 - ci).forEach { c -> syl.tick(CellTickEntity(ch.id, c.id, now - ci * 86_400_000L)) }
            }
            // Other subjects at different levels so the fish bar can be checked (about 55 %, 100 %, 30 %).
            listOf(Subject.PHYSICAL to 0.55f, Subject.INORGANIC to 0.35f, Subject.ORGANIC to 0.7f, Subject.ZOOLOGY to 0.3f, Subject.BOTANY to 1f).forEach { (subject, share) ->
                val sc = syl.columnsOf(subject)
                val chapters = syl.chaptersOf(subject)
                val cells = chapters.flatMap { ch -> sc.map { c -> ch.id to c.id } }
                cells.take((cells.size * share).toInt()).forEach { (ch, c) -> syl.tick(CellTickEntity(ch, c, now)) }
            }
        }
        graph.widgetSync.request()
    }

    /**
     * FAKE, test build only (v0.9.0): ticks every cell of [which] (a Subject name, or ALL) except the first one (first
     * chapter, first column: at the top of the grid), so one more tick reaches 100 % and the celebration can be checked.
     * ALL leaves just that one cell of Physics open in the whole syllabus.
     */
    suspend fun almost(graph: AppGraph, which: String) {
        val db = graph.db
        val syl = db.syllabus()
        val now = System.currentTimeMillis()
        val subjects = if (which.equals("ALL", true)) Subject.entries.toList() else listOfNotNull(Subject.entries.firstOrNull { it.name.equals(which, true) })
        db.withTransaction {
            subjects.forEachIndexed { si, subject ->
                val cols = syl.columnsOf(subject)
                val cells = syl.chaptersOf(subject).flatMap { ch -> cols.map { c -> ch.id to c.id } }
                val keepOpen = if (which.equals("ALL", true)) si == 0 else true
                cells.drop(if (keepOpen) 1 else 0).forEach { (ch, c) -> syl.tick(CellTickEntity(ch, c, now)) }
            }
        }
    }
    /**
     * FAKE, test build only (v0.47.0, Ink Strike checks): a long Today list: 36 tasks (about two thirds finished), some
     * with long titles that wrap to two or three lines, and a list with long subtasks.
     */
    suspend fun many(graph: AppGraph) {
        val db = graph.db
        val dao = db.tasks()
        val d = graph.clock.now().toEpochDay()
        val now = System.currentTimeMillis()
        val long = listOf(
            "Revise the whole of Electrostatic Potential and Capacitance and redo every solved example from NCERT",
            "Make flash cards for the Human Physiology diagrams",
            "Solve 45 previous year questions on Thermodynamics and write down each mistake in the error log",
            "Read Biotechnology Principles and Processes",
            "Organic named reactions: Reimer-Tiemann, Cannizzaro, Kolbe, Wurtz, Friedel-Crafts, Hell-Volhard-Zelinsky",
        )
        db.withTransaction {
            var key = dao.maxOrderKey() + 1.0
            for (i in 0 until 36) {
                val title = if (i % 4 == 1) long[(i / 4) % long.size] else "Practice set ${i + 1}: mixed questions"
                val done = i % 3 != 0
                dao.upsert(TaskEntity(title = title, dueEpochDay = d, completedAt = if (done) now - i * 60_000L else null, createdAt = now, orderKey = key++))
            }
            val list = dao.upsert(TaskEntity(title = "Plant Kingdom and Animal Kingdom, one careful read with notes", dueEpochDay = d, completedAt = null, createdAt = now, orderKey = key++))
            listOf(
                "Algae, bryophytes and pteridophytes with their life cycles and examples",
                "Gymnosperms",
                "Non-chordates up to phylum level with two examples each and their key features",
                "Chordates",
            ).forEachIndexed { i, t ->
                dao.upsert(TaskEntity(title = t, dueEpochDay = d, completedAt = if (i == 1) now else null, createdAt = now, orderKey = key++, parentId = list))
            }
        }
        graph.widgetSync.request()
    }

    /**
     * FAKE, test build only (v0.48.0, Peek Tomorrow checks): five tasks for tomorrow (one timed, one list, one done),
     * or none when [clear] (removes tomorrow's tasks).
     */
    suspend fun tomorrow(graph: AppGraph, clear: Boolean) {
        val db = graph.db
        val dao = db.tasks()
        val d = graph.clock.now().toEpochDay() + 1
        val now = System.currentTimeMillis()
        db.withTransaction {
            if (clear) {
                dao.onDayOnce(d).forEach { dao.delete(it.id) }
                return@withTransaction
            }
            var key = dao.maxOrderKey() + 1.0
            dao.upsert(TaskEntity(title = "Mock test 14: full syllabus", dueEpochDay = d, completedAt = null, createdAt = now, orderKey = key++, dueMinute = 9 * 60 + 30))
            val list = dao.upsert(TaskEntity(title = "Human Physiology revision", dueEpochDay = d, completedAt = null, createdAt = now, orderKey = key++))
            listOf("Breathing", "Body fluids", "Excretion").forEach { t ->
                dao.upsert(TaskEntity(title = t, dueEpochDay = d, completedAt = null, createdAt = now, orderKey = key++, parentId = list))
            }
            dao.upsert(TaskEntity(title = "Solve 40 PYQs on Electrostatics", dueEpochDay = d, completedAt = null, createdAt = now, orderKey = key++))
            dao.upsert(TaskEntity(title = "Redo Chemical Kinetics mistakes", dueEpochDay = d, completedAt = null, createdAt = now, orderKey = key++))
            dao.upsert(TaskEntity(title = "Pack the admit card copy", dueEpochDay = d, completedAt = now, createdAt = now, orderKey = key++))
        }
        graph.widgetSync.request()
    }
}
