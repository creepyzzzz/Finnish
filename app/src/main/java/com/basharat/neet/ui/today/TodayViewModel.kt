package com.basharat.neet.ui.today

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.basharat.neet.AppGraph
import com.basharat.neet.data.Stage
import com.basharat.neet.data.Subject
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
data class TaskUi(
    val id: Long,
    val title: String,
    val subject: Subject?,
    val done: Boolean,
)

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
    val total: Int = 0,
    val doneCount: Int = 0,
    val syllabusSteps: Int = 0,
    val syllabusTotal: Int = 0,
) {
    val syllabusProgress: Float get() = if (syllabusTotal == 0) 0f else syllabusSteps.toFloat() / syllabusTotal
    val allDone: Boolean get() = total > 0 && doneCount == total
    val isEmpty: Boolean get() = total == 0
}

sealed interface TodayEvent {
    data class Completed(val task: TaskUi, val allDone: Boolean) : TodayEvent
    data class Deleted(val task: TaskEntity) : TodayEvent
}

class TodayViewModel(private val graph: AppGraph) : ViewModel() {

    private val lingering = MutableStateFlow<Set<Long>>(emptySet())
    private val events = Channel<TodayEvent>(Channel.BUFFERED)
    val eventFlow: Flow<TodayEvent> = events.receiveAsFlow()

    private val dateFormat = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault())

    val state: StateFlow<TodayUiState> = combine(
        graph.tasks.today(),
        graph.clock.today,
        lingering,
        graph.syllabus.progress(),
    ) { tasks, day, linger, chapters ->
        build(tasks, day, linger, chapters.sumOf { it.doneCount }, chapters.size * Stage.COUNT)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUiState())

    private fun build(tasks: List<TaskEntity>, day: LocalDate, linger: Set<Long>, steps: Int, stepsTotal: Int): TodayUiState {
        val today = day.toEpochDay()
        val earlier = ArrayList<TaskUi>()
        val open = ArrayList<TaskUi>()
        val done = ArrayList<TaskUi>()
        for (t in tasks) {
            val isDone = t.completedAt != null
            val ui = TaskUi(t.id, t.title, t.subject, isDone)
            when {
                isDone && t.id in linger -> if (t.dueEpochDay < today) earlier += ui else open += ui
                isDone -> done += ui
                t.dueEpochDay < today -> earlier += ui
                else -> open += ui
            }
        }
        val doneToday = tasks.count { it.completedAt != null }
        return TodayUiState(
            loaded = true,
            dateLabel = day.format(dateFormat),
            earlier = earlier.toImmutableList(),
            open = open.toImmutableList(),
            done = done.toImmutableList(),
            total = tasks.size,
            doneCount = doneToday,
            syllabusSteps = steps,
            syllabusTotal = stepsTotal,
        )
    }

    fun add(title: String, subject: Subject?) {
        if (title.isBlank()) return
        viewModelScope.launch { graph.tasks.add(title, subject) }
    }

    /** Checkbox tap. A completed task stays in place, checked, for 900 ms, then moves to Done. */
    fun setDone(task: TaskUi, done: Boolean, linger: Boolean = true) {
        viewModelScope.launch {
            if (done && linger) lingering.update { it + task.id }
            if (!done) lingering.update { it - task.id }
            graph.tasks.setDone(task.id, done)
            if (done) {
                val s = state.value
                // The state may not include this write yet; count it ourselves.
                val alreadyCounted = s.open.any { it.id == task.id && it.done } || s.done.any { it.id == task.id }
                val doneNow = s.doneCount + if (alreadyCounted) 0 else 1
                events.send(TodayEvent.Completed(task, allDone = s.total > 0 && doneNow >= s.total))
                if (linger) {
                    delay(900)
                    lingering.update { it - task.id }
                }
            }
        }
    }

    fun delete(task: TaskUi) {
        viewModelScope.launch {
            graph.tasks.delete(task.id)?.let { events.send(TodayEvent.Deleted(it)) }
        }
    }

    fun restore(task: TaskEntity) {
        viewModelScope.launch { graph.tasks.restore(task) }
    }

    fun moveEarlierToToday() {
        viewModelScope.launch { graph.tasks.moveOverdueToToday() }
    }
}
