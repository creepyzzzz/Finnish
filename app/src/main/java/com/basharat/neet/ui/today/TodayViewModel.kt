package com.basharat.neet.ui.today

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.basharat.neet.AppGraph
import com.basharat.neet.data.DeletedTask
import com.basharat.neet.data.Subject
import com.basharat.neet.data.SyllabusSnapshot
import com.basharat.neet.data.db.TaskEntity
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Immutable
data class SubtaskUi(val id: Long, val title: String, val done: Boolean)

/** A task, or a task list (a title with subtasks under it, like Google Tasks). */
@Immutable
data class TaskUi(
    val id: Long,
    val title: String,
    val subject: Subject?,
    val done: Boolean,
    val subtasks: ImmutableList<SubtaskUi> = persistentListOf(),
    /** Subtasks showing. Open lists start expanded, done lists start collapsed. */
    val expanded: Boolean = true,
) {
    val isList: Boolean get() = subtasks.isNotEmpty()
    val subtasksDone: Int get() = subtasks.count { it.done }
}

/** One subject's share of its steps done, for the dashboard. */
@Immutable
data class SubjectProgressUi(val subject: Subject, val progress: Float)

@Immutable
data class TodayUiState(
    val loaded: Boolean = false,
    val dateLabel: String = "",
    /** From an earlier day and still open. */
    val earlier: ImmutableList<TaskUi> = persistentListOf(),
    /** Due today and open, plus tasks ticked less than 0.9 s ago (they linger, checked, before moving). */
    val open: ImmutableList<TaskUi> = persistentListOf(),
    /** Completed today. */
    val done: ImmutableList<TaskUi> = persistentListOf(),
    /** Top-level tasks and lists only (a list counts once). */
    val total: Int = 0,
    val doneCount: Int = 0,
    val syllabusSteps: Int = 0,
    val syllabusTotal: Int = 0,
    val subjects: ImmutableList<SubjectProgressUi> = persistentListOf(),
    val streak: Int = 0,
) {
    val syllabusProgress: Float get() = if (syllabusTotal == 0) 0f else syllabusSteps.toFloat() / syllabusTotal
    val allDone: Boolean get() = total > 0 && doneCount == total
    val isEmpty: Boolean get() = total == 0
}

sealed interface TodayEvent {
    /** A task or a whole list was completed (directly, or by its last subtask). [undo] reverses that tick. */
    data class Completed(val title: String, val isList: Boolean, val allDone: Boolean, val undo: () -> Unit) : TodayEvent
    data class Deleted(val task: DeletedTask) : TodayEvent
}

private data class Expansion(val collapsedOpen: Set<Long>, val expandedDone: Set<Long>)

class TodayViewModel(private val graph: AppGraph) : ViewModel() {

    private val lingering = MutableStateFlow<Set<Long>>(emptySet())
    private val collapsedOpen = MutableStateFlow<Set<Long>>(emptySet())
    private val expandedDone = MutableStateFlow<Set<Long>>(emptySet())
    private val events = Channel<TodayEvent>(Channel.BUFFERED)
    val eventFlow: Flow<TodayEvent> = events.receiveAsFlow()

    private val dateFormat = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault())

    private val expansion = combine(collapsedOpen, expandedDone, ::Expansion)

    val state: StateFlow<TodayUiState> = combine(
        combine(graph.tasks.today(), graph.clock.today, lingering, expansion) { t, d, l, e -> Quad(t, d, l, e) },
        graph.syllabus.snapshot(),
        graph.studyDays.streak(),
    ) { (tasks, day, linger, exp), syllabus, streak ->
        build(tasks, day, linger, exp, syllabus, streak)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUiState())

    private data class Quad(val tasks: List<TaskEntity>, val day: LocalDate, val linger: Set<Long>, val exp: Expansion)

    private fun build(
        tasks: List<TaskEntity>,
        day: LocalDate,
        linger: Set<Long>,
        exp: Expansion,
        syllabus: SyllabusSnapshot,
        streak: Int,
    ): TodayUiState {
        val today = day.toEpochDay()
        val subsByParent = tasks.filter { it.parentId != null }.groupBy { it.parentId }
        val earlier = ArrayList<TaskUi>()
        val open = ArrayList<TaskUi>()
        val done = ArrayList<TaskUi>()
        var total = 0
        var doneCount = 0
        for (t in tasks) {
            if (t.parentId != null) continue
            total++
            val isDone = t.completedAt != null
            if (isDone) doneCount++
            val subs = subsByParent[t.id].orEmpty().map { SubtaskUi(it.id, it.title, it.completedAt != null) }.toImmutableList()
            val lingers = isDone && t.id in linger
            val expanded = if (isDone && !lingers) t.id in exp.expandedDone else t.id !in exp.collapsedOpen
            val ui = TaskUi(t.id, t.title, t.subject, isDone, subs, expanded)
            when {
                lingers -> if (t.dueEpochDay < today) earlier += ui else open += ui
                isDone -> done += ui
                t.dueEpochDay < today -> earlier += ui
                else -> open += ui
            }
        }
        val bySubject = syllabus.chapters.groupBy { it.chapter.subject }
        val cols = syllabus.columns.size
        val subjects = Subject.entries.map { s ->
            val list = bySubject[s].orEmpty()
            val totalSteps = list.size * cols
            SubjectProgressUi(s, if (totalSteps == 0) 0f else list.sumOf { it.doneCount }.toFloat() / totalSteps)
        }
        return TodayUiState(
            loaded = true,
            dateLabel = day.format(dateFormat),
            earlier = earlier.toImmutableList(),
            open = open.toImmutableList(),
            done = done.toImmutableList(),
            total = total,
            doneCount = doneCount,
            syllabusSteps = syllabus.steps,
            syllabusTotal = syllabus.totalSteps,
            subjects = subjects.toImmutableList(),
            streak = streak,
        )
    }

    fun add(title: String, subject: Subject?) {
        if (title.isBlank()) return
        viewModelScope.launch { graph.tasks.add(title, subject) }
    }

    fun addSubtask(parentId: Long, title: String) {
        if (title.isBlank()) return
        collapsedOpen.update { it - parentId }
        viewModelScope.launch { graph.tasks.addSubtask(parentId, title) }
    }

    /** Checkbox tap on a task (or swipe "Done" on a list). A completed task stays in place, checked, for 900 ms. */
    fun setDone(task: TaskUi, done: Boolean, linger: Boolean = true) {
        viewModelScope.launch {
            if (done && linger) lingering.update { it + task.id }
            if (!done) lingering.update { it - task.id }
            val before = state.value
            // Ticking a list ticks its open subtasks; undo must reopen exactly those.
            val reopen = task.subtasks.filter { !it.done }.map { it.id }
            graph.tasks.setDone(task.id, done)
            if (done) {
                events.send(
                    TodayEvent.Completed(
                        title = task.title,
                        isList = task.isList,
                        allDone = finishesDay(before, task.id),
                        undo = { undoList(task, reopen) },
                    ),
                )
                if (linger) {
                    delay(LingerMillis)
                    lingering.update { it - task.id }
                }
            }
        }
    }

    private fun undoList(task: TaskUi, reopenSubtasks: List<Long>) {
        viewModelScope.launch {
            lingering.update { it - task.id }
            if (reopenSubtasks.isEmpty()) {
                graph.tasks.setDone(task.id, false)
            } else {
                reopenSubtasks.forEach { graph.tasks.setDone(it, false) } // each also reopens the list
            }
        }
    }

    /** Subtask tick. Ticking the last open one completes the list (it lingers, then moves to Done). */
    fun setSubtaskDone(parent: TaskUi, sub: SubtaskUi, done: Boolean) {
        viewModelScope.launch {
            val before = state.value
            val willComplete = done && !parent.done && parent.subtasks.all { it.id == sub.id || it.done }
            if (willComplete) lingering.update { it + parent.id }
            val result = graph.tasks.setDone(sub.id, done)
            if (result.parentCompleted == parent.id) {
                events.send(
                    TodayEvent.Completed(
                        title = parent.title,
                        isList = true,
                        allDone = finishesDay(before, parent.id),
                        undo = { setSubtaskDone(parent, sub, false) },
                    ),
                )
                delay(LingerMillis)
            }
            if (willComplete) lingering.update { it - parent.id }
        }
    }

    /** Would completing [id] make every top-level task of today done? Judged from the state before the write. */
    private fun finishesDay(before: TodayUiState, id: Long): Boolean {
        val all = before.earlier + before.open + before.done
        if (all.isEmpty()) return false
        return all.all { it.id == id || it.done }
    }

    fun toggleExpanded(task: TaskUi) {
        if (task.done) {
            expandedDone.update { if (task.id in it) it - task.id else it + task.id }
        } else {
            collapsedOpen.update { if (task.id in it) it - task.id else it + task.id }
        }
    }

    fun expand(id: Long) {
        collapsedOpen.update { it - id }
        expandedDone.update { it + id }
    }

    fun delete(id: Long) {
        viewModelScope.launch {
            graph.tasks.delete(id)?.let { events.send(TodayEvent.Deleted(it)) }
        }
    }

    fun restore(task: DeletedTask) {
        viewModelScope.launch { graph.tasks.restore(task) }
    }

    fun moveEarlierToToday() {
        viewModelScope.launch { graph.tasks.moveOverdueToToday() }
    }

    private companion object {
        const val LingerMillis = 900L
    }
}
