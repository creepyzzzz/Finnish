package com.basharat.neet.ui.today

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.basharat.neet.data.Subject
import com.basharat.neet.ui.common.todayViewModel
import com.basharat.neet.ui.theme.LocalPageVeil
import com.basharat.neet.ui.theme.subjectColor
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import ui.feice.mochi.anim.MochiMotionTokens
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiCheckbox
import ui.feice.mochi.basic.MochiCheckboxDefaults
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiEmptyState
import ui.feice.mochi.basic.MochiKeyboardToolbar
import ui.feice.mochi.basic.MochiProgressBar
import ui.feice.mochi.basic.MochiProgressRing
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.effect.content.MochiBlurText
import ui.feice.mochi.effect.content.MochiCounterText
import ui.feice.mochi.effect.content.MochiDrawIcon
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.haptic.MochiFeedbackKind
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.icons.rememberMochiLucideIcon
import ui.feice.mochi.list.MochiListButton
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiSwipeAction
import ui.feice.mochi.list.MochiSwipeRow
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.list.rows
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.sound.MochiSoundCue
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.emphasized

/** No inline field open. */
private const val NoTarget = -1L

/** The "New task" row at the end of today's list. Any other value = adding a subtask to that task id. */
private const val RootTarget = 0L

/** Subtask rows: a 40 dp leading slot puts their checkbox 16 dp to the right of the list's ring. */
private val SubtaskLeading = 40.dp
private val SubtaskTextInset = MochiListDefaults.RowPadding + SubtaskLeading + MochiListDefaults.LeadingGap

/*
 * Today tab.
 * Main job: see and finish today's tasks. Focal point: the task list, under a quiet type-led dashboard
 * (syllabus %, the four subjects, today's count, study streak).
 * Tasks can be plain, or lists with subtasks (Google Tasks style): the list shows a progress ring and n/m,
 * expands and collapses, takes new subtasks inline, and completes itself when its last subtask is ticked.
 */
@Composable
fun TodayScreen(
    toast: MochiToastState,
    quickAddRequest: Int,
    handledRequest: Int,
    onQuickAddHandled: (Int) -> Unit,
    onOpenSubject: (Subject) -> Unit,
) {
    val vm = todayViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val haptic = MochiTheme.haptic
    val feedback = MochiTheme.feedback
    val focusManager = LocalFocusManager.current

    var addTarget by rememberSaveable { mutableLongStateOf(NoTarget) }
    var draft by rememberSaveable { mutableStateOf("") }
    var draftSubject by rememberSaveable { mutableStateOf<Subject?>(null) }
    val listState = rememberLazyListState()
    val editingRoot = addTarget == RootTarget
    val editing = addTarget != NoTarget

    // Starting quick add from the bar button or the widget: bring the inline row on screen so it can take focus.
    // Index = title header (1) + dashboard (1) + "From earlier" rows and its button + today's open rows.
    LaunchedEffect(editingRoot) {
        if (!editingRoot) return@LaunchedEffect
        val s = vm.state.value
        val index = 2 + (if (s.earlier.isNotEmpty()) s.earlier.size + 1 else 0) + s.open.size
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
            listState.animateScrollToItem(index, scrollOffset = -240)
        }
    }

    // Widget "+" (or any quick-add intent): open the inline row once per request.
    LaunchedEffect(quickAddRequest) {
        if (quickAddRequest > handledRequest) {
            draft = ""
            addTarget = RootTarget
            onQuickAddHandled(quickAddRequest)
        }
    }

    // One-shot events from the ViewModel: completion and delete toasts (tap = undo), the all-done moment.
    val currentToast by rememberUpdatedState(toast)
    LaunchedEffect(vm) {
        vm.eventFlow.collect { e ->
            when (e) {
                is TodayEvent.Completed -> if (e.allDone) {
                    haptic.success()
                    currentToast.show(
                        title = "All done for today",
                        subtitle = "Tap to undo the last one",
                        icon = { tint -> MochiLucideIcon("circle-check", tint = tint) },
                        feedback = MochiFeedbackKind.None,
                        onClick = e.undo,
                    )
                } else {
                    currentToast.show(
                        title = e.title,
                        subtitle = if (e.isList) "List done. Tap to undo" else "Done. Tap to undo",
                        feedback = MochiFeedbackKind.None,
                        onClick = e.undo,
                    )
                }
                is TodayEvent.Deleted -> currentToast.show(
                    title = if (e.task.subtasks.isNotEmpty()) "List deleted" else "Task deleted",
                    subtitle = "Tap to undo",
                    icon = { tint -> MochiLucideIcon("trash-2", tint = tint) },
                    feedback = MochiFeedbackKind.None,
                    onClick = { vm.restore(e.task) },
                )
            }
        }
    }

    fun save(): Boolean {
        val text = draft.trim()
        if (text.isEmpty()) return false
        if (addTarget == RootTarget) vm.add(text, draftSubject) else if (addTarget > 0) vm.addSubtask(addTarget, text)
        feedback.perform(MochiSoundCue.Settle)
        draft = ""
        return true
    }

    fun finishEditing() {
        save()
        addTarget = NoTarget
        draftSubject = null
        focusManager.clearFocus()
    }

    fun startSubtask(task: TaskUi) {
        if (addTarget == RootTarget && draft.isNotBlank()) save()
        draft = ""
        vm.expand(task.id)
        addTarget = task.id
    }

    /** The inline "new subtask" field, handed only to the task being edited so other rows don't recompose. */
    val subtaskEditor: @Composable (TaskUi) -> Unit = { task ->
        QuickAddRow(
            editing = true,
            value = draft,
            subject = task.subject,
            placeholder = "New subtask",
            indent = true,
            onValueChange = { draft = it },
            onStart = {},
            onReturn = { if (!save()) finishEditing() },
            onFocusLost = { if (draft.isBlank()) addTarget = NoTarget },
        )
    }

    @Composable
    fun Item(task: TaskUi, swipeDone: Boolean) {
        val editor: (@Composable () -> Unit)? = if (addTarget == task.id) ({ subtaskEditor(task) }) else null
        if (task.isList || editor != null) {
            TaskGroup(
                task = task,
                editor = editor,
                onToggleExpand = { vm.toggleExpanded(task) },
                onDoneAll = if (swipeDone && !task.done) ({ vm.setDone(task, true, linger = false) }) else null,
                onDelete = { vm.delete(task.id) },
                onStartSubtask = { startSubtask(task) },
                onToggleSub = { sub, done -> vm.setSubtaskDone(task, sub, done) },
                onDeleteSub = { sub -> vm.delete(sub.id) },
            )
        } else {
            TaskRow(
                task = task,
                onToggle = { vm.setDone(task, it) },
                onSwipeDone = if (swipeDone) ({ vm.setDone(task, true, linger = false) }) else null,
                onDelete = { vm.delete(task.id) },
                onAddSubtask = if (!task.done) ({ startSubtask(task) }) else null,
            )
        }
    }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().imePadding()) {
            MochiLazyLargeTitleScaffold(
                title = "Today",
                listState = listState,
                subtitle = state.dateLabel.ifEmpty { null },
                background = LocalPageVeil.current,
                actions = {
                    MochiBarIconButton(
                        onClick = {
                            draft = ""
                            addTarget = RootTarget
                        },
                        modifier = Modifier.semantics { contentDescription = "Add task" },
                        navId = "today.primary",
                        contentKey = "plus",
                    ) { MochiLucideIcon("plus") }
                },
            ) {
                item(key = "stage", contentType = "stage") { Dashboard(state, onOpenSubject) }

                if (state.earlier.isNotEmpty()) {
                    mochiListSection("earlier", header = "From earlier") {
                        rows(state.earlier, key = { it.id }, contentType = { if (it.isList) "list" else "task" }) { task ->
                            Item(task, swipeDone = true)
                        }
                        row(key = "move", contentType = "button") {
                            MochiListButton("Move all to today", onClick = { vm.moveEarlierToToday() })
                        }
                    }
                }

                if (state.loaded && state.open.isEmpty() && state.earlier.isEmpty() && state.done.isEmpty() && !editingRoot) {
                    item(key = "empty", contentType = "empty") {
                        MochiEmptyState(
                            title = "Nothing planned for today",
                            message = "Add what you want to study. Swipe a task left to give it subtasks.",
                            icon = { MochiLucideIcon("list-todo", size = 48.dp) },
                            action = {
                                MochiButton(
                                    onClick = {
                                        draft = ""
                                        addTarget = RootTarget
                                    },
                                    style = MochiButtonStyle.Tonal,
                                ) { Text("Add task") }
                            },
                            modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                        )
                    }
                } else {
                    mochiListSection("today", header = if (state.earlier.isNotEmpty()) "Today" else null) {
                        rows(state.open, key = { it.id }, contentType = { if (it.isList) "list" else "task" }) { task ->
                            Item(task, swipeDone = true)
                        }
                        row(key = "add", contentType = "add") {
                            QuickAddRow(
                                editing = editingRoot,
                                value = if (editingRoot) draft else "",
                                subject = draftSubject,
                                placeholder = "New task",
                                indent = false,
                                onValueChange = { draft = it },
                                onStart = {
                                    if (addTarget > 0 && draft.isNotBlank()) save()
                                    draft = ""
                                    addTarget = RootTarget
                                },
                                onReturn = {
                                    // Return saves and keeps the row focused for the next task.
                                    // Return on an empty row closes quick add.
                                    if (!save()) finishEditing()
                                },
                                onFocusLost = {
                                    if (draft.isBlank() && addTarget == RootTarget) {
                                        addTarget = NoTarget
                                        draftSubject = null
                                    }
                                },
                            )
                        }
                    }
                }

                if (state.done.isNotEmpty()) {
                    mochiListSection("done", header = "Done") {
                        rows(state.done, key = { it.id }, contentType = { if (it.isList) "list" else "task" }) { task ->
                            Item(task, swipeDone = false)
                        }
                    }
                }

                // Room for the keyboard toolbar while typing.
                if (editing) item(key = "kb-space", contentType = "space") { Spacer(Modifier.height(64.dp)) }
            }
        }

        if (editing) {
            MochiKeyboardToolbar(
                onDone = { finishEditing() },
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                if (editingRoot) {
                    SubjectChips(
                        selected = draftSubject,
                        onSelect = { draftSubject = if (draftSubject == it) null else it },
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    val parent = (state.earlier + state.open + state.done).firstOrNull { it.id == addTarget }
                    Text(
                        text = parent?.let { "Subtask of “${it.title}”" } ?: "Subtask",
                        style = MochiTheme.textStyles.footnote,
                        color = MochiTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

/*
 * The dashboard: unboxed and type-led. One big number (the whole syllabus), four compact subject readouts in
 * their colours (tap one to open it in Syllabus), today's count, and the study streak. Values roll; nothing
 * animates in from zero.
 */
@Composable
private fun Dashboard(state: TodayUiState, onOpenSubject: (Subject) -> Unit) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    val pct = (state.syllabusProgress * 100).roundToInt()
    val check = rememberMochiLucideIcon("circle-check")
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            MochiCounterText(
                value = pct.toLong(),
                style = styles.displaySmall.emphasized(),
                color = cs.onSurface,
                format = { "$it%" },
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "of the syllabus",
                style = styles.body,
                color = cs.onSurfaceVariant,
                maxLines = 2,
                modifier = Modifier.weight(1f).padding(bottom = 6.dp),
            )
            Streak(state.streak, Modifier.padding(bottom = 6.dp))
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            state.subjects.forEach { s ->
                SubjectReadout(s, onClick = { onOpenSubject(s.subject) }, modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            MochiBlurText(
                text = when {
                    !state.loaded -> " "
                    state.isEmpty -> "No tasks yet today"
                    state.allDone -> "All ${state.total} done today"
                    else -> "${state.doneCount} of ${state.total} done today"
                },
                style = styles.body.emphasized(),
                maxLines = 2,
                modifier = Modifier.weight(1f),
            )
            if (check != null) {
                MochiDrawIcon(icon = check, drawn = state.allDone, tint = cs.primary, size = 28.dp)
            }
        }
    }
}

@Composable
private fun Streak(days: Int, modifier: Modifier = Modifier) {
    val cs = MochiTheme.colorScheme
    val orange = subjectColor(Subject.CHEMISTRY) // iOS orange
    Row(
        modifier.semantics(mergeDescendants = true) { contentDescription = "Study streak $days days" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MochiLucideIcon("flame", tint = if (days > 0) orange else cs.onSurfaceVariant.copy(alpha = 0.6f), size = 18.dp)
        Spacer(Modifier.width(4.dp))
        MochiCounterText(
            value = days.toLong(),
            style = MochiTheme.textStyles.subhead.emphasized(),
            color = if (days > 0) cs.onSurface else cs.onSurfaceVariant,
            format = { if (it == 1L) "1 day" else "$it days" },
        )
    }
}

@Composable
private fun SubjectReadout(s: SubjectProgressUi, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MochiTheme.colorScheme
    val color = subjectColor(s.subject)
    Column(
        modifier
            .mochiPressDeform()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = "Open ${s.subject.title}",
                onClick = onClick,
            )
            .heightIn(min = 44.dp),
    ) {
        Text(
            text = s.subject.short,
            style = MochiTheme.textStyles.footnote,
            color = cs.onSurfaceVariant,
            maxLines = 1,
            minFontScale = 0.7f,
        )
        MochiCounterText(
            value = (s.progress * 100).roundToInt().toLong(),
            style = MochiTheme.textStyles.subhead.emphasized(),
            color = cs.onSurface,
            format = { "$it%" },
        )
        Spacer(Modifier.height(6.dp))
        MochiProgressBar(progress = s.progress, color = color, height = 4.dp, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun TaskRow(
    task: TaskUi,
    onToggle: (Boolean) -> Unit,
    onSwipeDone: (() -> Unit)?,
    onDelete: () -> Unit,
    onAddSubtask: (() -> Unit)?,
) {
    val cs = MochiTheme.colorScheme
    val feedback = MochiTheme.feedback
    val tint = task.subject?.let { subjectColor(it) } ?: cs.primary
    MochiSwipeRow(
        actions = trailingActions(onDelete, removes = true, onAddSubtask = onAddSubtask),
        leadingActions = if (onSwipeDone != null && !task.done) doneAction(tint, onSwipeDone, "Done") else emptyList(),
    ) {
        MochiListRow(
            title = task.title,
            onClick = {
                val next = !task.done
                feedback.toggle(next)
                onToggle(next)
            },
            value = task.subject?.short,
            leading = {
                MochiCheckbox(
                    checked = task.done,
                    onCheckedChange = null, // the whole row owns the tap
                    colors = MochiCheckboxDefaults.colors(checked = tint),
                )
            },
            colors = if (task.done) MochiListDefaults.colors(content = cs.onSurfaceVariant) else MochiListDefaults.colors(),
        )
    }
}

@Composable
private fun trailingActions(onDelete: () -> Unit, removes: Boolean, onAddSubtask: (() -> Unit)?): List<MochiSwipeAction> {
    val cs = MochiTheme.colorScheme
    val delete = MochiSwipeAction(
        label = "Delete",
        color = cs.error,
        onClick = onDelete,
        removesRow = removes,
        icon = { t -> MochiLucideIcon("trash-2", tint = t) },
    )
    if (onAddSubtask == null) return listOf(delete)
    val sub = MochiSwipeAction(
        label = "Subtask",
        color = cs.primary,
        onClick = onAddSubtask,
        icon = { t -> MochiLucideIcon("list-plus", tint = t) },
    )
    return listOf(delete, sub)
}

private fun doneAction(tint: androidx.compose.ui.graphics.Color, onDone: () -> Unit, label: String) = listOf(
    MochiSwipeAction(
        label = label,
        color = tint,
        onClick = onDone,
        removesRow = true,
        icon = { t -> MochiLucideIcon("check", tint = t) },
    ),
)

/**
 * A task list inside one card segment: the header row (progress ring, title, n/m, chevron), then its subtasks
 * and an "Add subtask" row as sibling rows with normal dividers. Expanding and collapsing animates their height
 * and fade together, so the card grows and shrinks smoothly.
 */
@Composable
private fun TaskGroup(
    task: TaskUi,
    editor: (@Composable () -> Unit)?,
    onToggleExpand: () -> Unit,
    onDoneAll: (() -> Unit)?,
    onDelete: () -> Unit,
    onStartSubtask: () -> Unit,
    onToggleSub: (SubtaskUi, Boolean) -> Unit,
    onDeleteSub: (SubtaskUi) -> Unit,
) {
    val cs = MochiTheme.colorScheme
    val feedback = MochiTheme.feedback
    val tint = task.subject?.let { subjectColor(it) } ?: cs.primary
    val show = task.expanded || editor != null
    val reduce = mochiReduceMotion()
    val reveal = remember(task.id) { Animatable(if (show) 1f else 0f) }
    LaunchedEffect(show, reduce) {
        val goal = if (show) 1f else 0f
        if (reduce) reveal.snapTo(goal) else reveal.animateTo(goal, MochiMotionTokens.Control)
    }
    val mounted by remember(reveal) { derivedStateOf { reveal.value > 0.001f } }
    val total = task.subtasks.size
    val doneSubs = task.subtasksDone

    MochiSwipeRow(
        actions = trailingActions(onDelete, removes = !task.isList, onAddSubtask = if (!task.done) onStartSubtask else null),
        leadingActions = if (onDoneAll != null) doneAction(tint, onDoneAll, "Done all") else emptyList(),
    ) {
        MochiListRow(
            title = task.title,
            onClick = {
                feedback.perform(MochiSoundCue.Selection)
                onToggleExpand()
            },
            value = if (total > 0) "$doneSubs/$total" else null,
            leading = {
                MochiProgressRing(
                    progress = if (total == 0) 0f else doneSubs / total.toFloat(),
                    size = 22.dp,
                    strokeWidth = 2.5.dp,
                    color = tint,
                )
            },
            trailing = {
                MochiLucideIcon(
                    "chevron-right",
                    tint = cs.onSurfaceVariant.copy(alpha = 0.55f),
                    size = 18.dp,
                    modifier = Modifier.graphicsLayer { rotationZ = 90f * reveal.value },
                )
            },
            colors = if (task.done) MochiListDefaults.colors(content = cs.onSurfaceVariant) else MochiListDefaults.colors(),
        )
    }
    if (mounted || show) {
        val revealModifier = Modifier.reveal { reveal.value }
        task.subtasks.forEach { sub ->
            key(sub.id) {
                SubtaskRow(
                    sub = sub,
                    tint = tint,
                    modifier = revealModifier,
                    onToggle = { onToggleSub(sub, it) },
                    onDelete = { onDeleteSub(sub) },
                )
            }
        }
        when {
            editor != null -> Box(revealModifier) { editor() }
            !task.done -> Box(revealModifier) {
                QuickAddRow(
                    editing = false,
                    value = "",
                    subject = task.subject,
                    placeholder = "Add subtask",
                    indent = true,
                    onValueChange = {},
                    onStart = onStartSubtask,
                    onReturn = {},
                    onFocusLost = {},
                )
            }
        }
    }
}

/** Height and alpha follow [fraction] (layout + draw phase only), clipped, so a row can grow out of nothing. */
private fun Modifier.reveal(fraction: () -> Float): Modifier = this
    .clipToBounds()
    .layout { measurable, constraints ->
        val p = measurable.measure(constraints)
        val h = (p.height * fraction().coerceIn(0f, 1f)).roundToInt()
        layout(p.width, h) { p.placeWithLayer(0, 0) { alpha = fraction().coerceIn(0f, 1f) } }
    }

@Composable
private fun SubtaskRow(
    sub: SubtaskUi,
    tint: androidx.compose.ui.graphics.Color,
    modifier: Modifier,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val cs = MochiTheme.colorScheme
    val feedback = MochiTheme.feedback
    MochiSwipeRow(
        actions = listOf(
            MochiSwipeAction(
                label = "Delete",
                color = cs.error,
                onClick = onDelete,
                removesRow = true,
                icon = { t -> MochiLucideIcon("trash-2", tint = t) },
            ),
        ),
        modifier = modifier,
        dividerInset = SubtaskTextInset,
    ) {
        MochiListRow(
            title = sub.title,
            onClick = {
                val next = !sub.done
                feedback.toggle(next)
                onToggle(next)
            },
            leadingStyle = MochiListLeadingStyle.Tile,
            leadingSize = SubtaskLeading,
            leading = {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
                    MochiCheckbox(
                        checked = sub.done,
                        onCheckedChange = null,
                        colors = MochiCheckboxDefaults.colors(checked = tint),
                    )
                }
            },
            colors = if (sub.done) MochiListDefaults.colors(content = cs.onSurfaceVariant) else MochiListDefaults.colors(),
        )
    }
}

/** An inline add row like Reminders: a "+" label until tapped, then a text field. Used for tasks and subtasks. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun QuickAddRow(
    editing: Boolean,
    value: String,
    subject: Subject?,
    placeholder: String,
    indent: Boolean,
    onValueChange: (String) -> Unit,
    onStart: () -> Unit,
    onReturn: () -> Unit,
    onFocusLost: () -> Unit,
) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    val focus = remember { FocusRequester() }
    val bring = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    val imeVisible = WindowInsets.isImeVisible

    LaunchedEffect(editing) { if (editing) focus.requestFocus() }
    // Keep the row above the keyboard as it slides up.
    LaunchedEffect(editing, imeVisible) {
        if (editing) {
            delay(60)
            bring.bringIntoView()
        }
    }

    val tint = subject?.let { subjectColor(it) } ?: cs.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MochiListDefaults.RowMinHeight)
            .bringIntoViewRequester(bring)
            .then(
                if (editing) {
                    Modifier
                } else {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onStart,
                    )
                },
            )
            .padding(start = MochiListDefaults.RowPadding + if (indent) 16.dp else 0.dp, end = MochiListDefaults.RowPadding)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) {
            if (editing) {
                MochiCheckbox(checked = false, onCheckedChange = null, colors = MochiCheckboxDefaults.colors(checked = tint))
            } else {
                MochiLucideIcon("plus", tint = cs.primary)
            }
        }
        Spacer(Modifier.width(if (indent) MochiListDefaults.LeadingGap else 16.dp))
        if (editing) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focus)
                    .onFocusChanged {
                        if (focused && !it.isFocused) onFocusLost()
                        focused = it.isFocused
                    },
                textStyle = styles.body.copy(color = cs.onSurface),
                cursorBrush = SolidColor(cs.primary),
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Next,
                ),
                keyboardActions = KeyboardActions(onNext = { onReturn() }, onDone = { onReturn() }),
                decorationBox = { inner ->
                    Box {
                        if (value.isEmpty()) {
                            Text(placeholder, style = styles.body, color = cs.onSurfaceVariant, maxLines = 1)
                        }
                        inner()
                    }
                },
            )
        } else {
            Text(placeholder, style = styles.body, color = cs.primary, maxLines = 1)
        }
    }
}

@Composable
private fun SubjectChips(selected: Subject?, onSelect: (Subject) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Subject.entries.forEach { s ->
            MochiChip(label = s.short, selected = selected == s, onClick = { onSelect(s) })
        }
    }
}
