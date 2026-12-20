package com.basharat.neet.ui.syllabus

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.basharat.neet.AppGraph
import com.basharat.neet.data.ChapterProgress
import com.basharat.neet.data.Subject
import com.basharat.neet.data.SyllabusSnapshot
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

/** One editable progress column of one subject. */
@Immutable
data class ColumnUi(val id: Long, val name: String)

/** One chapter row. Flat and immutable, so ticking one cell recomposes one row. */
@Immutable
data class ChapterRowUi(
    val id: String,
    val subject: Subject,
    val classLevel: Int,
    val number: Int,
    val title: String,
    /** Tick time per column, aligned with [SubjectUi.columns]; null = not ticked. */
    val doneAt: ImmutableList<Long?>,
    /** v0.21.0: a chapter the student added (no NCERT number; can be deleted). */
    val custom: Boolean = false,
    /** v0.21.0: the NCERT name, for an NCERT chapter that was renamed (null = not renamed, or added by the student). */
    val ncertTitle: String? = null,
) {
    val columnCount: Int get() = doneAt.size
    val doneCount: Int get() = doneAt.count { it != null }
    val percent: Int get() = if (columnCount == 0) 0 else doneCount * 100 / columnCount
    val complete: Boolean get() = columnCount > 0 && doneCount == columnCount
    fun isDone(column: Int): Boolean = doneAt.getOrNull(column) != null
}

/** A run of consecutive chapters of one class in the study order. With the default order: Class 11, Class 12. */
@Immutable
data class ChapterGroupUi(val key: String, val classLevel: Int, val rows: ImmutableList<ChapterRowUi>)

@Immutable
data class SubjectUi(
    val subject: Subject,
    /** This subject's own columns, in order. */
    val columns: ImmutableList<ColumnUi>,
    /** Every chapter in the student's study order. */
    val chapters: ImmutableList<ChapterRowUi>,
    val groups: ImmutableList<ChapterGroupUi>,
) {
    val steps: Int get() = chapters.sumOf { it.doneCount }
    val totalSteps: Int get() = chapters.sumOf { it.columnCount }
    val chaptersDone: Int get() = chapters.count { it.complete }
    val progress: Float get() = if (totalSteps == 0) 0f else steps.toFloat() / totalSteps
    /** True when the order is not plain "Class 11 then Class 12 by NCERT number". */
    val customOrder: Boolean get() {
        val default = chapters.sortedWith(compareBy({ it.classLevel }, { if (it.custom) Int.MAX_VALUE else it.number }))
        return default.map { it.id } != chapters.map { it.id }
    }
}

@Immutable
data class SyllabusUiState(
    val loaded: Boolean = false,
    val subjects: ImmutableList<SubjectUi> = persistentListOf(),
) {
    val steps: Int get() = subjects.sumOf { it.steps }
    val totalSteps: Int get() = subjects.sumOf { it.totalSteps }
    val progress: Float get() = if (totalSteps == 0) 0f else steps.toFloat() / totalSteps
    val chapterCount: Int get() = subjects.sumOf { it.chapters.size }
    fun subject(s: Subject): SubjectUi? = subjects.firstOrNull { it.subject == s }
    fun chapter(id: String): ChapterRowUi? = subjects.firstNotNullOfOrNull { s -> s.chapters.firstOrNull { it.id == id } }
}

sealed interface SyllabusEvent {
    data class ChapterComplete(val title: String, val columns: Int) : SyllabusEvent
    data class SubjectComplete(val subject: Subject) : SyllabusEvent
    data class SyllabusComplete(val chapters: Int) : SyllabusEvent
}

/** Builds the syllabus UI models from a repository snapshot. Shared with the Today dashboard. */
internal fun buildSyllabusState(snapshot: SyllabusSnapshot): SyllabusUiState {
    val subjects = snapshot.subjects.map { s ->
        val list = s.chapters.map { it.toUi() }
        SubjectUi(
            subject = s.subject,
            columns = s.columns.map { ColumnUi(it.id, it.name) }.toImmutableList(),
            chapters = list.toImmutableList(),
            groups = groupRuns(s.subject, list),
        )
    }
    return SyllabusUiState(loaded = true, subjects = subjects.toImmutableList())
}

/** Splits the ordered chapters into runs of the same class, so headers follow the student's own order. */
private fun groupRuns(subject: Subject, rows: List<ChapterRowUi>): ImmutableList<ChapterGroupUi> {
    val groups = ArrayList<ChapterGroupUi>()
    var start = 0
    while (start < rows.size) {
        val level = rows[start].classLevel
        var end = start
        while (end + 1 < rows.size && rows[end + 1].classLevel == level) end++
        groups += ChapterGroupUi(
            key = "${subject.name}-$level-${rows[start].id}",
            classLevel = level,
            rows = rows.subList(start, end + 1).toImmutableList(),
        )
        start = end + 1
    }
    return groups.toImmutableList()
}

private fun ChapterProgress.toUi() = ChapterRowUi(
    id = chapter.id,
    subject = chapter.subject,
    classLevel = chapter.classLevel,
    number = chapter.ncertNumber,
    title = chapter.title,
    doneAt = doneAt.toImmutableList(),
    custom = chapter.custom,
    ncertTitle = if (chapter.custom) null else com.basharat.neet.data.seed.NcertSyllabus.titleById[chapter.id]?.takeIf { it != chapter.title },
)

class SyllabusViewModel(private val graph: AppGraph) : ViewModel() {

    private val events = Channel<SyllabusEvent>(Channel.BUFFERED)
    val eventFlow: Flow<SyllabusEvent> = events.receiveAsFlow()

    val state: StateFlow<SyllabusUiState> = graph.syllabus.snapshot()
        .map(::buildSyllabusState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SyllabusUiState())

    fun setCell(chapter: ChapterRowUi, column: Int, done: Boolean) {
        val before = state.value
        val col = before.subject(chapter.subject)?.columns?.getOrNull(column) ?: return
        viewModelScope.launch {
            graph.syllabus.setTick(chapter.id, col.id, done)
            if (!done) return@launch
            // Celebrate only the tick that finishes something, judged from the state before the write.
            val finishesChapter = !chapter.complete && chapter.doneCount + (if (chapter.isDone(column)) 0 else 1) == chapter.columnCount
            if (!finishesChapter) return@launch
            val subject = before.subject(chapter.subject)
            val subjectDoneAfter = subject != null && subject.chapters.all { it.id == chapter.id || it.complete }
            val allDoneAfter = before.subjects.all { s -> s.chapters.all { it.id == chapter.id || it.complete } }
            events.send(
                when {
                    allDoneAfter -> SyllabusEvent.SyllabusComplete(before.chapterCount)
                    subjectDoneAfter -> SyllabusEvent.SubjectComplete(chapter.subject)
                    else -> SyllabusEvent.ChapterComplete(chapter.title, chapter.columnCount)
                },
            )
        }
    }

    // Chapter order (Edit order page).
    fun saveOrder(orderedIds: List<String>) {
        viewModelScope.launch { graph.syllabus.setOrder(orderedIds) }
    }

    fun resetOrder(subject: Subject) {
        viewModelScope.launch { graph.syllabus.resetOrder(subject) }
    }

    // v0.21.0: chapters can be renamed; the student can add chapters and delete the ones they added.
    fun renameChapter(id: String, name: String) {
        viewModelScope.launch { graph.syllabus.renameChapter(id, name) }
    }

    /** [afterId]: null = at the end, SyllabusRepository.AT_START = first. */
    fun addChapter(subject: Subject, name: String, afterId: String?, onAdded: (String) -> Unit = {}) {
        viewModelScope.launch { graph.syllabus.addChapter(subject, name, afterId)?.let(onAdded) }
    }

    /** v0.27.0: move a chapter to another subject (grouping edit). */
    fun moveChapter(id: String, subject: Subject) {
        viewModelScope.launch { graph.syllabus.moveChapter(id, subject) }
    }

    fun deleteChapter(id: String) {
        viewModelScope.launch { graph.syllabus.deleteChapter(id) }
    }

    // Columns (Edit columns sheet), per subject.
    fun addColumn(subject: Subject, name: String) {
        viewModelScope.launch { graph.syllabus.addColumn(subject, name) }
    }

    fun renameColumn(id: Long, name: String) {
        viewModelScope.launch { graph.syllabus.renameColumn(id, name) }
    }

    fun deleteColumn(subject: Subject, id: Long) {
        viewModelScope.launch { graph.syllabus.deleteColumn(subject, id) }
    }

    fun moveColumns(subject: Subject, orderedIds: List<Long>) {
        viewModelScope.launch { graph.syllabus.setColumnOrder(subject, orderedIds) }
    }
}
