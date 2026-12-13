package com.basharat.neet.ui.today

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
import androidx.compose.foundation.layout.ime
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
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
import com.basharat.neet.ui.theme.subjectColor
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiCheckbox
import ui.feice.mochi.basic.MochiCheckboxDefaults
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiEmptyState
import ui.feice.mochi.basic.MochiKeyboardToolbar
import ui.feice.mochi.basic.MochiProgressRing
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.effect.content.MochiBlurText
import ui.feice.mochi.effect.content.MochiCounterText
import ui.feice.mochi.effect.content.MochiDrawIcon
import ui.feice.mochi.haptic.MochiFeedbackKind
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.icons.rememberMochiLucideIcon
import ui.feice.mochi.list.MochiListButton
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiSwipeAction
import ui.feice.mochi.list.MochiSwipeRow
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.list.rows
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.sound.MochiSoundCue
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.emphasized

/*
 * Today tab.
 * Main job: see and finish today's tasks. Focal point: the task list.
 * Left out: stats, streaks, priorities. One quiet readout (syllabus ring + today count) sits above the list.
 */
@Composable
fun TodayScreen(
    toast: MochiToastState,
    quickAddRequest: Int,
    handledRequest: Int,
    onQuickAddHandled: (Int) -> Unit,
) {
    val vm = todayViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val haptic = MochiTheme.haptic
    val feedback = MochiTheme.feedback
    val focusManager = LocalFocusManager.current

    var editing by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    var draftSubject by rememberSaveable { mutableStateOf<Subject?>(null) }
    val listState = rememberLazyListState()

    // Starting quick add from the bar button or the widget: bring the inline row on screen so it can take focus.
    // Index = title header (1) + stage (1) + "From earlier" rows and its button + today's open rows.
    LaunchedEffect(editing) {
        if (!editing) return@LaunchedEffect
        val s = vm.state.value
        val index = 2 + (if (s.earlier.isNotEmpty()) s.earlier.size + 1 else 0) + s.open.size
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
            listState.animateScrollToItem(index, scrollOffset = -240)
        }
    }

    // Widget "+" (or any quick-add intent): open the inline row once per request.
    LaunchedEffect(quickAddRequest) {
        if (quickAddRequest > handledRequest) {
            editing = true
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
                        onClick = { vm.setDone(e.task, false) },
                    )
                } else {
                    currentToast.show(
                        title = e.task.title,
                        subtitle = "Done. Tap to undo",
                        feedback = MochiFeedbackKind.None,
                        onClick = { vm.setDone(e.task, false) },
                    )
                }
                is TodayEvent.Deleted -> currentToast.show(
                    title = "Task deleted",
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
        vm.add(text, draftSubject)
        feedback.perform(MochiSoundCue.Settle)
        draft = ""
        return true
    }

    fun finishEditing() {
        save()
        editing = false
        draftSubject = null
        focusManager.clearFocus()
    }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().imePadding()) {
            MochiLazyLargeTitleScaffold(
                title = "Today",
                listState = listState,
                subtitle = state.dateLabel.ifEmpty { null },
                actions = {
                    MochiBarIconButton(
                        onClick = { editing = true },
                        modifier = Modifier.semantics { contentDescription = "Add task" },
                        navId = "today.primary",
                        contentKey = "plus",
                    ) { MochiLucideIcon("plus") }
                },
            ) {
                item(key = "stage", contentType = "stage") { TodayStage(state) }

                if (state.earlier.isNotEmpty()) {
                    mochiListSection("earlier", header = "From earlier") {
                        rows(state.earlier, key = { it.id }, contentType = { "task" }) { task ->
                            TaskRow(
                                task = task,
                                onToggle = { vm.setDone(task, it) },
                                onSwipeDone = { vm.setDone(task, true, linger = false) },
                                onDelete = { vm.delete(task) },
                            )
                        }
                        row(key = "move", contentType = "button") {
                            MochiListButton("Move all to today", onClick = { vm.moveEarlierToToday() })
                        }
                    }
                }

                if (state.loaded && state.open.isEmpty() && state.earlier.isEmpty() && state.done.isEmpty() && !editing) {
                    item(key = "empty", contentType = "empty") {
                        MochiEmptyState(
                            title = "Nothing planned for today",
                            message = "Add what you want to study, one task per line.",
                            icon = { MochiLucideIcon("list-todo", size = 48.dp) },
                            action = {
                                MochiButton(onClick = { editing = true }, style = MochiButtonStyle.Tonal) {
                                    Text("Add task")
                                }
                            },
                            modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                        )
                    }
                } else {
                    mochiListSection("today", header = if (state.earlier.isNotEmpty()) "Today" else null) {
                        rows(state.open, key = { it.id }, contentType = { "task" }) { task ->
                            TaskRow(
                                task = task,
                                onToggle = { vm.setDone(task, it) },
                                onSwipeDone = { vm.setDone(task, true, linger = false) },
                                onDelete = { vm.delete(task) },
                            )
                        }
                        row(key = "add", contentType = "add") {
                            QuickAddRow(
                                editing = editing,
                                value = draft,
                                subject = draftSubject,
                                onValueChange = { draft = it },
                                onStart = { editing = true },
                                onReturn = {
                                    // Return saves and keeps the row focused for the next task.
                                    // Return on an empty row closes quick add.
                                    if (!save()) finishEditing()
                                },
                                onFocusLost = { if (draft.isBlank()) { editing = false; draftSubject = null } },
                            )
                        }
                    }
                }

                if (state.done.isNotEmpty()) {
                    mochiListSection("done", header = "Done") {
                        rows(state.done, key = { it.id }, contentType = { "task" }) { task ->
                            TaskRow(
                                task = task,
                                onToggle = { vm.setDone(task, it) },
                                onSwipeDone = null,
                                onDelete = { vm.delete(task) },
                            )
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
                SubjectChips(
                    selected = draftSubject,
                    onSelect = { draftSubject = if (draftSubject == it) null else it },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** Unboxed readout: overall syllabus ring and today's count. Rolls, never animates in from zero. */
@Composable
private fun TodayStage(state: TodayUiState) {
    val pct = (state.syllabusProgress * 100).roundToInt()
    val check = rememberMochiLucideIcon("circle-check")
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MochiProgressRing(progress = state.syllabusProgress, size = 64.dp, strokeWidth = 6.dp) {
            MochiCounterText(
                value = pct.toLong(),
                style = MochiTheme.textStyles.footnote.emphasized(),
                format = { "$it%" },
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = "Syllabus ${state.syllabusSteps} of ${state.syllabusTotal} steps",
                style = MochiTheme.textStyles.subhead,
                color = MochiTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            MochiBlurText(
                text = when {
                    !state.loaded -> " "
                    state.isEmpty -> "No tasks yet"
                    state.allDone -> "All ${state.total} done today"
                    else -> "${state.doneCount} of ${state.total} done today"
                },
                style = MochiTheme.textStyles.body.emphasized(),
                maxLines = 2,
            )
        }
        if (check != null) {
            MochiDrawIcon(
                icon = check,
                drawn = state.allDone,
                tint = MochiTheme.colorScheme.primary,
                size = 32.dp,
            )
        }
    }
}

@Composable
private fun TaskRow(
    task: TaskUi,
    onToggle: (Boolean) -> Unit,
    onSwipeDone: (() -> Unit)?,
    onDelete: () -> Unit,
) {
    val cs = MochiTheme.colorScheme
    val feedback = MochiTheme.feedback
    val tint = task.subject?.let { subjectColor(it) } ?: cs.primary
    val leading = if (onSwipeDone != null && !task.done) {
        listOf(
            MochiSwipeAction(
                label = "Done",
                color = tint,
                onClick = onSwipeDone,
                removesRow = true,
                icon = { t -> MochiLucideIcon("check", tint = t) },
            ),
        )
    } else {
        emptyList()
    }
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
        leadingActions = leading,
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

/** The last row of the list: "New task" until tapped, then an inline field like Reminders. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun QuickAddRow(
    editing: Boolean,
    value: String,
    subject: Subject?,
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
            .padding(horizontal = MochiListDefaults.RowPadding, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) {
            if (editing) {
                MochiCheckbox(checked = false, onCheckedChange = null, colors = MochiCheckboxDefaults.colors(checked = tint))
            } else {
                MochiLucideIcon("plus", tint = cs.primary)
            }
        }
        Spacer(Modifier.width(16.dp))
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
                            Text("New task", style = styles.body, color = cs.onSurfaceVariant, maxLines = 1)
                        }
                        inner()
                    }
                },
            )
        } else {
            Text("New task", style = styles.body, color = cs.primary, maxLines = 1)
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
