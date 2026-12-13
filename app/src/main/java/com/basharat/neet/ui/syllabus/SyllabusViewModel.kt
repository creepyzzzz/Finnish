package com.basharat.neet.ui.syllabus

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.basharat.neet.AppGraph
import com.basharat.neet.data.ChapterProgress
import com.basharat.neet.data.Stage
import com.basharat.neet.data.Subject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One chapter row. Flat and immutable, so ticking one stage recomposes one row. */
@Immutable
data class ChapterRowUi(
    val id: String,
    val subject: Subject,
    val classLevel: Int,
    val number: Int,
    val title: String,
    /** Bit [Stage.bit] set = ticked. */
    val mask: Int,
    /** Tick time per stage (index = [Stage.bit]); null = not ticked. */
    val doneAt: ImmutableList<Long?>,
) {
    val doneCount: Int get() = Integer.bitCount(mask)
    val percent: Int get() = doneCount * 100 / Stage.COUNT
    val complete: Boolean get() = mask == Stage.FULL_MASK
    fun isDone(stage: Stage): Boolean = mask and stage.mask != 0
}

@Immutable
data class SubjectUi(
    val subject: Subject,
    val class11: ImmutableList<ChapterRowUi>,
    val class12: ImmutableList<ChapterRowUi>,
) {
    val steps: Int get() = class11.sumOf { it.doneCount } + class12.sumOf { it.doneCount }
    val totalSteps: Int get() = (class11.size + class12.size) * Stage.COUNT
    val chapters: Int get() = class11.size + class12.size
    val chaptersDone: Int get() = class11.count { it.complete } + class12.count { it.complete }
    val progress: Float get() = if (totalSteps == 0) 0f else steps.toFloat() / totalSteps
}

@Immutable
data class SyllabusUiState(
    val loaded: Boolean = false,
    val subjects: ImmutableList<SubjectUi> = persistentListOf(),
) {
    val steps: Int get() = subjects.sumOf { it.steps }
    val totalSteps: Int get() = subjects.sumOf { it.totalSteps }
    val progress: Float get() = if (totalSteps == 0) 0f else steps.toFloat() / totalSteps
    fun subject(s: Subject): SubjectUi? = subjects.firstOrNull { it.subject == s }
    fun chapter(id: String): ChapterRowUi? =
        subjects.firstNotNullOfOrNull { s -> s.class11.firstOrNull { it.id == id } ?: s.class12.firstOrNull { it.id == id } }
}

sealed interface SyllabusEvent {
    data class ChapterComplete(val title: String) : SyllabusEvent
    data class SubjectComplete(val subject: Subject) : SyllabusEvent
    data object SyllabusComplete : SyllabusEvent
}

class SyllabusViewModel(private val graph: AppGraph) : ViewModel() {

    private val events = Channel<SyllabusEvent>(Channel.BUFFERED)
    val eventFlow: Flow<SyllabusEvent> = events.receiveAsFlow()

    val state: StateFlow<SyllabusUiState> = graph.syllabus.progress()
        .map(::build)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SyllabusUiState())

    private fun build(rows: List<ChapterProgress>): SyllabusUiState {
        val bySubject = rows.groupBy { it.chapter.subject }
        val subjects = Subject.entries.map { s ->
            val list = bySubject[s].orEmpty().map { it.toUi() }
            SubjectUi(
                subject = s,
                class11 = list.filter { it.classLevel == 11 }.sortedBy { it.number }.toImmutableList(),
                class12 = list.filter { it.classLevel == 12 }.sortedBy { it.number }.toImmutableList(),
            )
        }
        return SyllabusUiState(loaded = true, subjects = subjects.toImmutableList())
    }

    private fun ChapterProgress.toUi() = ChapterRowUi(
        id = chapter.id,
        subject = chapter.subject,
        classLevel = chapter.classLevel,
        number = chapter.ncertNumber,
        title = chapter.title,
        mask = mask,
        doneAt = doneAt.toImmutableList(),
    )

    fun setStage(chapter: ChapterRowUi, stage: Stage, done: Boolean) {
        val before = state.value
        viewModelScope.launch {
            graph.syllabus.setTick(chapter.id, stage, done)
            if (!done) return@launch
            // Celebrate only the tick that finishes something, judged from the state before the write.
            val newMask = chapter.mask or stage.mask
            if (chapter.mask != Stage.FULL_MASK && newMask == Stage.FULL_MASK) {
                val subject = before.subject(chapter.subject)
                val subjectDoneAfter = subject != null &&
                    (subject.class11 + subject.class12).all { it.id == chapter.id || it.complete }
                val allDoneAfter = before.subjects.all { s ->
                    (s.class11 + s.class12).all { it.id == chapter.id || it.complete }
                }
                events.send(
                    when {
                        allDoneAfter -> SyllabusEvent.SyllabusComplete
                        subjectDoneAfter -> SyllabusEvent.SubjectComplete(chapter.subject)
                        else -> SyllabusEvent.ChapterComplete(chapter.title)
                    },
                )
            }
        }
    }

    fun addToToday(chapter: ChapterRowUi, onAdded: () -> Unit) {
        viewModelScope.launch {
            graph.tasks.add("Study ${chapter.title}", chapter.subject, chapterId = chapter.id)
            onAdded()
        }
    }
}
