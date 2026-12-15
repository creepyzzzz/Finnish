package com.basharat.neet.ui.today

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.basharat.neet.AppGraph
import com.basharat.neet.data.DeletedTask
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Immutable
data class SubtaskUi(val id: Long, val title: String, val done: Boolean)

/** A general daily task, or a task list (a title with subtasks under it, like Google Tasks). */
@Immutable
data class TaskUi(
    val id: Long,
    val title: String,
    val done: Boolean,
    val subtasks: ImmutableList<SubtaskUi> = persistentListOf(),
    /** Subtasks showing. Open lists start expanded, done lists start collapsed. */
    val expanded: Boolean = true,
) {
    val isList: Boolean get() = subtasks.isNotEmpty()
    val subtasksDone: Int get() = subtasks.count { it.done }
}

/**
 * Work finished per local day for the contribution graph and the date wheel: [counts] holds [ActivityDays] days,
 * oldest first, the last one is today. [firstDay] is the epoch day of counts[0]. Since v0.11.0 counts are
 * subtask-weighted (a subtask of a list of N counts 1/N) and [fractions] holds how much of each day's list got
 * done (0..1), see [com.basharat.neet.data.DayProgress.history].
 */
@Immutable
data class ActivityUi(
    val firstDay: Long = 0L,
    val counts: ImmutableList<Float> = persistentListOf(),
    val fractions: ImmutableList<Float> = persistentListOf(),
) {
    val total: Float get() = counts.sum()
}

/** 26 weeks of history; the graph shows as many recent weeks as fit the card. */
const val ActivityDays = 26 * 7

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
    /** Subtask-weighted done (v0.11.0): a list of 10 with 5 ticked adds 0.5. Equals [doneCount] without lists. */
    val doneUnits: Float = 0f,
    val streak: Int = 0,
    val activity: ActivityUi = ActivityUi(),
    val todayEpochDay: Long = 0L,
) {
    val fraction: Float get() = if (total == 0) 0f else (doneUnits / total).coerceIn(0f, 1f)
    val allDone: Boolean get() = total > 0 && doneCount == total
    val isEmpty: Boolean get() = total == 0
}

sealed interface TodayEvent {
    /** A task or a whole list was completed (directly, or by its last subtask). [undo] reverses that tick. */
    data class Completed(val title: String, val isList: Boolean, val allDone: Boolean, val undo: () -> Unit) : TodayEvent
    data class Deleted(val task: DeletedTask) : TodayEvent
    /** A finished list was reopened by a swipe (all its subtasks unticked). [undo] ticks them again. */
    data class Reopened(val title: String, val undo: () -> Unit) : TodayEvent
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

    /** Completions per day for the graph, re-anchored after each midnight. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val activity: Flow<ActivityUi> = graph.clock.today.distinctUntilChanged().flatMapLatest { day ->
        val first = day.minusDays((ActivityDays - 1).toLong())
        graph.tasks.progressRowsSince(first).map { rows ->
            val base = first.toEpochDay()
            val h = com.basharat.neet.data.DayProgress.history(rows, base, ActivityDays, ZoneId.systemDefault())
            ActivityUi(base, h.counts.toList().toImmutableList(), h.fractions.toList().toImmutableList())
        }
    }.distinctUntilChanged()

    val state: StateFlow<TodayUiState> = combine(
        combine(graph.tasks.today(), graph.clock.today, lingering, expansion) { t, d, l, e -> Quad(t, d, l, e) },
        graph.studyDays.streak(),
        activity,
    ) { (tasks, day, linger, exp), streak, act ->
        build(tasks, day, linger, exp, streak, act)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUiState())

    private data class Quad(val tasks: List<TaskEntity>, val day: LocalDate, val linger: Set<Long>, val exp: Expansion)

    private fun build(
        tasks: List<TaskEntity>,
        day: LocalDate,
        linger: Set<Long>,
        exp: Expansion,
        streak: Int,
        act: ActivityUi,
    ): TodayUiState {
        val today = day.toEpochDay()
        val subsByParent = tasks.filter { it.parentId != null }.groupBy { it.parentId }
        val earlier = ArrayList<TaskUi>()
        val open = ArrayList<TaskUi>()
        val done = ArrayList<TaskUi>()
        var total = 0
        var doneCount = 0
        var doneUnits = 0f
        for (t in tasks) {
            if (t.parentId != null) continue
            total++
            val isDone = t.completedAt != null
            if (isDone) doneCount++
            doneUnits += com.basharat.neet.data.DayProgress.of(t, subsByParent[t.id].orEmpty())
            val subs = subsByParent[t.id].orEmpty().map { SubtaskUi(it.id, it.title, it.completedAt != null) }.toImmutableList()
            val lingers = isDone && t.id in linger
            val expanded = if (isDone && !lingers) t.id in exp.expandedDone else t.id !in exp.collapsedOpen
            val ui = TaskUi(t.id, t.title, isDone, subs, expanded)
            when {
                lingers -> if (t.dueEpochDay < today) earlier += ui else open += ui
                isDone -> done += ui
                t.dueEpochDay < today -> earlier += ui
                else -> open += ui
            }
        }
        return TodayUiState(
            loaded = true,
            dateLabel = day.format(dateFormat),
            earlier = earlier.toImmutableList(),
            open = open.toImmutableList(),
            done = done.toImmutableList(),
            total = total,
            doneCount = doneCount,
            doneUnits = doneUnits,
            streak = streak,
            activity = act,
            todayEpochDay = today,
        )
    }

    /** A general task for today; with [subtasks] it becomes a list. */
    fun add(title: String, subtasks: List<String> = emptyList()) {
        if (title.isBlank()) return
        viewModelScope.launch { graph.tasks.add(title, subtasks) }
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

    /**
     * Swipe right on a finished task (v0.11.0): mark it not done. A finished list reopens every subtask (there is
     * no other way to make it "not done"), with a toast to undo that.
     */
    fun reopen(task: TaskUi) {
        viewModelScope.launch {
            lingering.update { it - task.id }
            if (!task.isList) {
                graph.tasks.setDone(task.id, false)
                return@launch
            }
            val ticked = task.subtasks.filter { it.done }.map { it.id }
            graph.tasks.setDone(task.id, false)
            ticked.forEach { graph.tasks.setDone(it, false) }
            collapsedOpen.update { it - task.id }
            events.send(
                TodayEvent.Reopened(task.title) {
                    viewModelScope.launch { graph.tasks.setDone(task.id, true) } // ticking the list ticks its subtasks
                },
            )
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
