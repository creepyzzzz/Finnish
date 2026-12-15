package com.basharat.neet.data

import com.basharat.neet.data.db.TaskEntity
import java.time.Instant
import java.time.ZoneId

/**
 * Subtask-weighted day progress (v0.11.0). A plain task counts 0 or 1; a task with N subtasks counts
 * (done subtasks / N), so a list of 10 with 5 ticked is half a task. A finished list is always 1.
 * Used by Today (header, grid, date wheel) and the widget, so every place reads the same number.
 */
object DayProgress {

    /** Weighted progress of one top-level task given its subtasks. */
    fun of(task: TaskEntity, subtasks: List<TaskEntity>): Float = when {
        task.completedAt != null -> 1f
        subtasks.isEmpty() -> 0f
        else -> subtasks.count { it.completedAt != null }.toFloat() / subtasks.size
    }

    /** Sum of weighted progress over a day's list (top-level tasks and their subtasks, as Room returns them). */
    fun units(tasks: List<TaskEntity>): Float {
        val subs = tasks.filter { it.parentId != null }.groupBy { it.parentId }
        return tasks.filter { it.parentId == null }.sumOf { of(it, subs[it.id].orEmpty()).toDouble() }.toFloat()
    }

    /** "3", "1.5", "0.3": at most one decimal, no trailing ".0". */
    fun format(units: Float): String {
        val tenths = Math.round(units * 10f)
        return if (tenths % 10 == 0) (tenths / 10).toString() else "${tenths / 10}.${tenths % 10}"
    }

    /** "1 task done", "2.5 tasks done", "nothing finished". */
    fun doneLabel(units: Float): String {
        val tenths = Math.round(units * 10f)
        return when {
            tenths <= 0 -> "nothing finished"
            tenths == 10 -> "1 task done"
            else -> "${format(units)} tasks done"
        }
    }

    /**
     * Per-day history for [days] local days starting at epoch day [firstDay].
     * counts[i] = weighted work finished that day (a plain task 1, each subtask 1/N of its list).
     * fractions[i] = how much of that day's list got done: the tasks due that day or finished that day,
     * each weighted by its subtasks ticked by the end of that day.
     */
    fun history(rows: List<TaskEntity>, firstDay: Long, days: Int, zone: ZoneId = ZoneId.systemDefault()): History {
        val counts = FloatArray(days)
        val sum = FloatArray(days)
        val n = IntArray(days)
        fun dayOf(ms: Long): Long = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().toEpochDay()
        val subs = rows.filter { it.parentId != null }.groupBy { it.parentId }
        val tops = rows.filter { it.parentId == null }
        for (t in tops) {
            val children = subs[t.id].orEmpty()
            val doneDay = t.completedAt?.let(::dayOf)
            if (children.isEmpty()) {
                if (doneDay != null) (doneDay - firstDay).toInt().let { if (it in 0 until days) counts[it] += 1f }
            }
            // Which day's list it belongs to: the day it was finished, else the day it was due.
            val listDay = doneDay ?: t.dueEpochDay
            val i = (listDay - firstDay).toInt()
            if (i in 0 until days) {
                val p = when {
                    doneDay != null -> 1f
                    children.isEmpty() -> 0f
                    else -> children.count { c -> c.completedAt?.let { dayOf(it) <= listDay } == true }.toFloat() / children.size
                }
                sum[i] += p
                n[i]++
            }
        }
        // Subtasks: 1/N each on the day they were ticked (N = all subtasks of that list).
        for ((parent, children) in subs) {
            if (parent == null || children.isEmpty()) continue
            val w = 1f / children.size
            for (c in children) {
                val ms = c.completedAt ?: continue
                val i = (dayOf(ms) - firstDay).toInt()
                if (i in 0 until days) counts[i] += w
            }
        }
        val fractions = FloatArray(days) { if (n[it] == 0) 0f else (sum[it] / n[it]).coerceIn(0f, 1f) }
        return History(counts, fractions)
    }

    class History(val counts: FloatArray, val fractions: FloatArray)
}
