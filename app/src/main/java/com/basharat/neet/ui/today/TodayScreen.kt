package com.basharat.neet.ui.today

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.basharat.neet.ui.TabReselect
import com.basharat.neet.ui.common.todayViewModel
import com.basharat.neet.ui.components.Burst
import com.basharat.neet.ui.components.GooSwipeRow
import com.basharat.neet.ui.components.KeepKeyboardOnAutoScroll
import com.basharat.neet.ui.components.LocalConfetti
import com.basharat.neet.ui.components.ProvideBarBlur
import com.basharat.neet.ui.components.RoundCheck
import com.basharat.neet.ui.components.TaskLine
import com.basharat.neet.ui.components.barBlur
import com.basharat.neet.ui.components.cardCorner
import com.basharat.neet.ui.components.cardShape
import com.basharat.neet.ui.components.fieldBringer
import com.basharat.neet.ui.components.neetListSection
import com.basharat.neet.ui.components.rememberFieldBringer
import com.basharat.neet.ui.components.sectionKey
import com.basharat.neet.ui.components.taskLineDividerInset
import com.basharat.neet.ui.guide.guideTarget
import com.basharat.neet.ui.icons.SFIcon
import com.basharat.neet.ui.icons.SFIcons
import com.basharat.neet.ui.theme.LocalAppColors
import com.basharat.neet.ui.theme.LocalPageVeil
import com.basharat.neet.ui.theme.LocalSettings
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlin.math.roundToInt
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import ui.feice.mochi.anim.MochiMotionTokens
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.basic.MochiContextMenu
import ui.feice.mochi.basic.MochiItem
import ui.feice.mochi.basic.MochiKeyboardToolbar
import ui.feice.mochi.basic.MochiProgressRing
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.haptic.MochiFeedbackKind
import ui.feice.mochi.ios.LocalIosPalette
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiSwipeAction
import ui.feice.mochi.list.mochiReorderable
import ui.feice.mochi.list.rows
import ui.feice.mochi.list.rememberMochiReorderState
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.sound.MochiSoundCue
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.emphasized

/** No inline subtask field open. Any other value = adding a subtask to that task id. */
private const val NoTarget = -1L

/** Subtask rows: a 40 dp leading slot puts their check 16 dp to the right of the list's ring. */
private val SubtaskLeading = 40.dp
private val SubtaskTextInset = MochiListDefaults.RowPadding + SubtaskLeading + MochiListDefaults.LeadingGap

/** Where a row's round check sits, so a tick's confetti starts from it. Plain holder: no recomposition. */
@Stable
internal class CheckAnchor {
    var coords: LayoutCoordinates? = null

    /**
     * v0.14.0: the long-press menu composes a row twice (in place and lifted in the overlay); keep the in-place
     * copy's coordinates while they are attached so the confetti never starts from a closed overlay.
     */
    fun place(c: LayoutCoordinates) {
        if (coords?.isAttached != true || coords === c) coords = c
    }

    fun center(): Offset {
        val c = coords ?: return Offset.Unspecified
        if (!c.isAttached) return Offset.Unspecified
        return c.localToRoot(Offset(c.size.width / 2f, c.size.height / 2f))
    }
}

/** v0.14.0: the drag handle of the lazy item a task row lives in (drag-to-reorder), or null outside one. */
@Stable
private class RowDrag(val scope: ReorderableCollectionItemScope, val onStart: () -> Unit, val onStop: () -> Unit)

private val LocalRowDrag = staticCompositionLocalOf<RowDrag?> { null }

/** Long press lifts the row for reordering (calvin's handle), on the task's header row only. */
@Composable
private fun Modifier.rowDrag(): Modifier {
    val d = LocalRowDrag.current ?: return this
    return with(d.scope) { this@rowDrag.longPressDraggableHandle(onDragStarted = { d.onStart() }, onDragStopped = { d.onStop() }) }
}

/** The long-press menu opens a beat after the row lifts for a drag (hold still = menu, move = reorder; as on iOS). */
private class LongerPress(private val base: ViewConfiguration) : ViewConfiguration by base {
    override val longPressTimeoutMillis: Long get() = base.longPressTimeoutMillis + 320L
}

/*
 * Today tab. Main job: see and finish today's general tasks. Focal point: the task list, under the progress view
 * (date wheel or day grid). v0.14.0: only today's tasks (earlier days and scheduled days open from the wheel / grid
 * in the day sheet). Tasks can be plain, or lists with subtasks.
 * Gestures (v0.14.0): tap = tick; swipe right = Complete + Edit (full swipe completes; finished rows: Not done +
 * Edit); swipe left = Delete + Subtask; long press = lift and drag to reorder; long press and hold still = Mochi's
 * context menu (blurred backdrop, a preview of the task, actions). Subtasks: the same swipes, long press = reorder
 * within the list.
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
    val planned by vm.planned.collectAsStateWithLifecycle()
    val feedback = MochiTheme.feedback
    val focusManager = LocalFocusManager.current
    val confetti = LocalConfetti.current
    val sheet = LocalAddSheet.current
    val settings = LocalSettings.current

    var addTarget by rememberSaveable { mutableLongStateOf(NoTarget) }
    var draft by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val editing = addTarget != NoTarget

    // Widget "+" (or any quick-add intent): open the sheet once per request.
    LaunchedEffect(quickAddRequest) {
        if (quickAddRequest > handledRequest) {
            sheet?.show()
            onQuickAddHandled(quickAddRequest)
        }
    }

    // One-shot events from the ViewModel: completion and delete toasts (tap = undo).
    val currentToast by rememberUpdatedState(toast)
    LaunchedEffect(vm) {
        vm.eventFlow.collect { e ->
            when (e) {
                is TodayEvent.Completed -> currentToast.show(
                    title = if (e.allDone) "All done for today" else e.title,
                    subtitle = when {
                        e.allDone -> "Tap to undo the last one"
                        e.isList -> "List done. Tap to undo"
                        else -> "Done. Tap to undo"
                    },
                    icon = if (e.allDone) ({ tint -> SFIcon(SFIcons.ChecklistFill, tint = tint) }) else null,
                    feedback = MochiFeedbackKind.None, // the tick already played its sound
                    onClick = e.undo,
                )
                is TodayEvent.Deleted -> currentToast.show(
                    title = if (e.task.subtasks.isNotEmpty()) "List deleted" else "Task deleted",
                    subtitle = "Tap to undo",
                    icon = { tint -> SFIcon(SFIcons.Trash, tint = tint) },
                    feedback = MochiFeedbackKind.None,
                    onClick = { vm.restore(e.task) },
                )
                is TodayEvent.Reopened -> currentToast.show(
                    title = e.title,
                    subtitle = "List reopened. Tap to undo",
                    icon = { tint -> SFIcon(SFIcons.ArrowCounterclockwise, tint = tint) },
                    feedback = MochiFeedbackKind.None,
                    onClick = e.undo,
                )
                is TodayEvent.Scheduled -> currentToast.show(
                    title = e.title,
                    subtitle = "Planned for ${e.whenLabel}",
                    icon = { tint -> SFIcon(SFIcons.Calendar, tint = tint) },
                    feedback = MochiFeedbackKind.None,
                )
                is TodayEvent.Moved -> currentToast.show(
                    title = if (e.count == 1) "Moved to ${e.whenLabel}" else "${e.count} tasks moved to ${e.whenLabel}",
                    icon = { tint -> SFIcon(SFIcons.ArrowTurnDownRight, tint = tint) },
                    feedback = MochiFeedbackKind.None,
                )
            }
        }
    }

    /** Confetti size for completing top-level task [id]: the last one of the day is the big one. */
    fun burstFor(id: Long): Burst {
        val s = vm.state.value
        val all = s.open + s.done
        return if (all.isNotEmpty() && all.all { it.id == id || it.done }) Burst.Strong else Burst.Normal
    }

    fun tickTask(task: TaskUi, at: Offset, linger: Boolean = true) {
        confetti?.burst(at, burstFor(task.id))
        vm.setDone(task, true, linger = linger)
    }

    fun tickSub(task: TaskUi, sub: SubtaskUi, at: Offset) {
        val completesList = !task.done && task.subtasks.all { it.id == sub.id || it.done }
        confetti?.burst(at, if (completesList) burstFor(task.id) else Burst.Small)
        vm.setSubtaskDone(task, sub, true)
    }

    /** Swipe right on a finished task or list (v0.11.0): mark it not done, with the untick sound. */
    fun reopen(task: TaskUi) {
        feedback.toggle(false)
        vm.reopen(task)
    }

    fun editTask(task: TaskUi) {
        sheet?.edit(EditTarget(task.id, task.title, task.day.takeIf { it != 0L } ?: state.todayEpochDay, task.minute, isSub = false))
    }

    fun editSub(sub: SubtaskUi) {
        sheet?.edit(EditTarget(sub.id, sub.title, state.todayEpochDay, null, isSub = true))
    }

    fun save(): Boolean {
        val text = draft.trim()
        if (text.isEmpty()) return false
        if (addTarget > 0) vm.addSubtask(addTarget, text)
        feedback.perform(MochiSoundCue.Settle)
        draft = ""
        return true
    }

    fun finishEditing() {
        save()
        addTarget = NoTarget
        focusManager.clearFocus()
    }

    fun startSubtask(task: TaskUi) {
        draft = ""
        vm.expand(task.id)
        addTarget = task.id
    }

    /** The inline "new subtask" field, handed only to the task being edited so other rows don't recompose. */
    val subtaskEditor: @Composable (TaskUi) -> Unit = { _ ->
        QuickAddRow(
            value = draft,
            onValueChange = { draft = it },
            onReturn = { if (!save()) finishEditing() },
            onFocusLost = { if (draft.isBlank()) addTarget = NoTarget },
        )
    }

    // ---- v0.14.0 drag-to-reorder of today's open tasks (sh.calvin.reorderable on the lazy list).
    // While a drag runs the list shows [order]; on drop it is saved, then cleared once Room shows the same order.
    var order by remember { mutableStateOf<List<Long>?>(null) }
    var dragging by remember { mutableStateOf(false) }
    val open: ImmutableList<TaskUi> = remember(state.open, order) {
        val o = order ?: return@remember state.open
        val byId = state.open.associateBy { it.id }
        (o.mapNotNull { byId[it] } + state.open.filter { it.id !in o }).toImmutableList()
    }
    LaunchedEffect(state.open, dragging) {
        if (!dragging && order != null && state.open.map { it.id } == order) order = null
    }
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val todayPrefix = sectionKey("today", "")
    val reorder = rememberReorderableLazyListState(
        lazyListState = listState,
        scrollThresholdPadding = PaddingValues(top = status + 56.dp, bottom = navBottom + 80.dp),
    ) { from, to ->
        val a = (from.key as? String)?.takeIf { it.startsWith(todayPrefix) }?.removePrefix(todayPrefix)?.toLongOrNull() ?: return@rememberReorderableLazyListState
        val b = (to.key as? String)?.takeIf { it.startsWith(todayPrefix) }?.removePrefix(todayPrefix)?.toLongOrNull() ?: return@rememberReorderableLazyListState
        val ids = (order ?: open.map { it.id }).toMutableList()
        val i = ids.indexOf(a)
        val j = ids.indexOf(b)
        if (i < 0 || j < 0) return@rememberReorderableLazyListState
        ids.add(j, ids.removeAt(i))
        order = ids
        feedback.perform(MochiSoundCue.SoftTick, scale = 0.7f)
    }
    fun dragStarted() {
        dragging = true
        feedback.perform(MochiSoundCue.Pickup)
    }
    fun dragStopped() {
        if (!dragging) return
        dragging = false
        feedback.perform(MochiSoundCue.Settle, scale = 0.8f)
        order?.let { if (it != state.open.map { t -> t.id }) vm.reorder(it) }
    }
    val corner = cardCorner()
    val lifted = remember(corner) { MochiRoundedRectangle(corner) }
    val wrapOpen: @Composable androidx.compose.foundation.lazy.LazyItemScope.(Any, @Composable () -> Unit) -> Unit = { k, content ->
        ReorderableItem(reorder, key = k, enabled = addTarget == NoTarget) { isDragging ->
            val lift by animateFloatAsState(if (isDragging) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 500f), label = "lift")
            val drag = remember(this) { RowDrag(this, ::dragStarted, ::dragStopped) }
            CompositionLocalProvider(LocalRowDrag provides drag) {
                Box(
                    Modifier.graphicsLayer {
                        val s = 1f + 0.03f * lift
                        scaleX = s
                        scaleY = s
                        shadowElevation = 14.dp.toPx() * lift
                        shape = lifted
                        clip = lift > 0.01f
                    },
                ) { content() }
            }
        }
    }

    val guide = com.basharat.neet.ui.guide.LocalGuide.current
    val firstTaskId = open.firstOrNull()?.id
    val tomorrow = remember(state.todayEpochDay) { java.time.LocalDate.ofEpochDay(state.todayEpochDay).plusDays(1) }

    /** Mochi context-menu items for a task (long press and hold). */
    fun menuFor(task: TaskUi, at: () -> Offset): List<MochiItem> = buildList {
        if (task.done) {
            add(MochiItem("Mark not done", icon = { t -> SFIcon(SFIcons.ArrowUturnLeft, tint = t, size = 18.dp) }, onClick = { reopen(task) }))
        } else {
            add(MochiItem(if (task.isList) "Complete all" else "Complete", icon = { t -> SFIcon(SFIcons.Checkmark, tint = t, size = 18.dp) }, onClick = { tickTask(task, at(), linger = false) }))
        }
        add(MochiItem("Edit", icon = { t -> SFIcon(SFIcons.Pencil, tint = t, size = 18.dp) }, onClick = { editTask(task) }))
        if (!task.done) {
            add(MochiItem("Add subtask", icon = { t -> SFIcon(SFIcons.ListIndent, tint = t, size = 18.dp) }, onClick = { startSubtask(task) }))
            add(MochiItem("Move to Tomorrow", icon = { t -> SFIcon(SFIcons.Sunrise, tint = t, size = 18.dp) }, onClick = { vm.moveTo(listOf(task.id), tomorrow) }))
        }
        add(MochiItem("Delete", destructive = true, divider = true, icon = { t -> SFIcon(SFIcons.Trash, tint = t, size = 18.dp) }, onClick = { vm.delete(task.id) }))
    }

    @Composable
    fun Item(task: TaskUi, swipeDone: Boolean) = Column(
        Modifier.barBlur().then(
            if (task.id == firstTaskId) Modifier.guideTarget(guide, com.basharat.neet.ui.guide.Targets.FirstTask) else Modifier,
        ),
    ) {
        val editor: (@Composable () -> Unit)? = if (addTarget == task.id) ({ subtaskEditor(task) }) else null
        if (task.isList || editor != null) {
            TaskGroup(
                task = task,
                editor = editor,
                menu = { at -> menuFor(task, at) },
                onToggleExpand = { vm.toggleExpanded(task) },
                onDoneAll = if (swipeDone && !task.done) ({ at -> tickTask(task, at, linger = false) }) else null,
                onReopen = if (task.done) ({ reopen(task) }) else null,
                onEdit = { editTask(task) },
                onDelete = { vm.delete(task.id) },
                onStartSubtask = { startSubtask(task) },
                onTickSub = { sub, at -> tickSub(task, sub, at) },
                onUntickSub = { sub ->
                    feedback.toggle(false)
                    vm.setSubtaskDone(task, sub, false)
                },
                onEditSub = { sub -> editSub(sub) },
                onDeleteSub = { sub -> vm.delete(sub.id) },
                onReorderSubs = { ids -> vm.reorder(ids) },
            )
        } else {
            TaskRow(
                task = task,
                menu = { at -> menuFor(task, at) },
                onTick = { at -> tickTask(task, at) },
                onUntick = {
                    feedback.toggle(false)
                    vm.setDone(task, false)
                },
                onSwipeDone = if (swipeDone) ({ at -> tickTask(task, at, linger = false) }) else null,
                onReopen = { reopen(task) },
                onEdit = { editTask(task) },
                onDelete = { vm.delete(task.id) },
                onAddSubtask = if (!task.done) ({ startSubtask(task) }) else null,
            )
        }
    }

    Box(Modifier.fillMaxSize()) {
        TabReselect { listState.animateScrollToItem(0) }
        // v0.14.0 keyboard fix: see KeepKeyboardOnAutoScroll (programmatic lifts no longer hide the keyboard).
        KeepKeyboardOnAutoScroll {
        Box(Modifier.fillMaxSize().imePadding()) {
            ProvideBarBlur {
            MochiLazyLargeTitleScaffold(
                title = "Today",
                listState = listState,
                subtitle = state.dateLabel.ifEmpty { null },
                background = LocalPageVeil.current,
            ) {
                item(key = "progress", contentType = "progress") { ProgressCard(state, planned, Modifier.barBlur()) }

                if (open.isNotEmpty()) {
                    neetListSection("today", wrap = wrapOpen) {
                        rows(open, key = { it.id }, contentType = { if (it.isList) "list" else "task" }) { task ->
                            Item(task, swipeDone = true)
                        }
                    }
                } else {
                    // No "New task" row since v0.5.0: the tab bar + (and the widget +) is the only way to add.
                    item(key = "empty", contentType = "empty") {
                        TodayEmpty(allDone = state.done.isNotEmpty(), modifier = Modifier.barBlur())
                    }
                }

                if (state.done.isNotEmpty() && settings.showCompleted) {
                    neetListSection("done", header = "Done") {
                        rows(state.done, key = { it.id }, contentType = { if (it.isList) "list" else "task" }) { task ->
                            Item(task, swipeDone = false)
                        }
                    }
                }

                // Room for the keyboard toolbar while typing a subtask.
                if (editing) item(key = "kb-space", contentType = "space") { Spacer(Modifier.height(64.dp)) }
            }
            }
        }
        }

        if (editing) {
            MochiKeyboardToolbar(
                onDone = { finishEditing() },
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                val parent = (state.open + state.done).firstOrNull { it.id == addTarget }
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

/** Quiet swipe actions: grey capsules faintly tinted with their glyph colour (red Delete, accent Subtask), so Delete never shouts. */
@Composable
private fun trailingActions(onDelete: () -> Unit, removes: Boolean, onAddSubtask: (() -> Unit)?): List<MochiSwipeAction> {
    val app = LocalAppColors.current
    val red = LocalIosPalette.current.red
    val delete = MochiSwipeAction(
        label = "Delete",
        color = androidx.compose.ui.graphics.lerp(app.quietAction, red, 0.14f),
        contentColor = red,
        onClick = onDelete,
        removesRow = removes,
        icon = { t -> SFIcon(SFIcons.TrashFill, tint = t, size = 20.dp) },
    )
    if (onAddSubtask == null) return listOf(delete)
    val sub = MochiSwipeAction(
        label = "Subtask",
        color = androidx.compose.ui.graphics.lerp(app.quietAction, MochiTheme.colorScheme.primary, 0.12f),
        contentColor = MochiTheme.colorScheme.primary,
        onClick = onAddSubtask,
        icon = { t -> SFIcon(SFIcons.ListIndent, tint = t, size = 20.dp) },
    )
    return listOf(delete, sub)
}

/**
 * v0.14.0 swipe right, mirroring swipe left: the first capsule (nearest the edge; a full swipe runs it) is Complete
 * (filled accent) or, on a finished row, Not done (quiet); the second is Edit (quiet, accent pencil).
 */
@Composable
private fun leadingActions(primary: MochiSwipeAction, onEdit: () -> Unit): List<MochiSwipeAction> = listOf(
    primary,
    MochiSwipeAction(
        label = "Edit",
        color = androidx.compose.ui.graphics.lerp(LocalAppColors.current.quietAction, MochiTheme.colorScheme.primary, 0.12f),
        contentColor = MochiTheme.colorScheme.primary,
        onClick = onEdit,
        icon = { t -> SFIcon(SFIcons.Pencil, tint = t, size = 20.dp) },
    ),
)

@Composable
private fun doneAction(onDone: () -> Unit, label: String, removes: Boolean = true) = MochiSwipeAction(
    label = label,
    color = MochiTheme.colorScheme.primary,
    onClick = onDone,
    removesRow = removes,
    icon = { t -> SFIcon(SFIcons.Checkmark, tint = t, size = 20.dp) },
)

/** Swipe right on something finished: a quiet grey capsule with an accent undo arrow (v0.11.0). */
@Composable
private fun undoAction(onUndo: () -> Unit, removes: Boolean) = MochiSwipeAction(
    label = "Not done",
    color = androidx.compose.ui.graphics.lerp(LocalAppColors.current.quietAction, MochiTheme.colorScheme.primary, 0.12f),
    contentColor = MochiTheme.colorScheme.primary,
    onClick = onUndo,
    removesRow = removes,
    icon = { t -> SFIcon(SFIcons.ArrowCounterclockwise, tint = t, size = 20.dp) },
)

/**
 * v0.14.0: Mochi's context menu around a task's line (long press and hold still): the backdrop blurs, the row lifts
 * into a preview of the task (title, day and time, subtasks) and the actions grow beside it, slide to select.
 * It opens 320 ms after the reorder lift, so moving the finger first reorders instead (LongerPress).
 */
@Composable
private fun TaskMenu(task: TaskUi, items: List<MochiItem>, content: @Composable () -> Unit) {
    val base = LocalViewConfiguration.current
    val longer = remember(base) { LongerPress(base) }
    val corner = cardCorner()
    CompositionLocalProvider(LocalViewConfiguration provides longer) {
        MochiContextMenu(
            items = items,
            shape = MochiRoundedRectangle(corner),
            cornerRadius = corner,
            previewCornerRadius = corner,
            preview = { TaskPreview(task) },
        ) {
            CompositionLocalProvider(LocalViewConfiguration provides base, content = content)
        }
    }
}

/** The lifted preview in the context menu: the task as a small card. */
@Composable
private fun TaskPreview(task: TaskUi) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    val today = java.time.LocalDate.now()
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundCheck(checked = task.done, size = 22.dp)
            Spacer(Modifier.width(12.dp))
            Text(task.title, style = styles.body.emphasized(), color = cs.onSurface, maxLines = 3, modifier = Modifier.weight(1f))
        }
        val whenText = buildString {
            if (task.day != 0L) append(dayLabel(java.time.LocalDate.ofEpochDay(task.day), today))
            task.minute?.let { append(" · ").append(timeLabel(it)) }
            if (task.isList) append(" · ${task.subtasksDone} of ${task.subtasks.size} done")
        }
        if (whenText.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(whenText, style = styles.footnote, color = cs.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(start = 34.dp))
        }
        task.subtasks.take(8).forEach { sub ->
            Row(Modifier.padding(start = 34.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundCheck(checked = sub.done, size = 16.dp)
                Spacer(Modifier.width(8.dp))
                Text(sub.title, style = styles.subhead, color = if (sub.done) cs.onSurfaceVariant else cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (task.subtasks.size > 8) {
            Text("+${task.subtasks.size - 8} more", style = styles.footnote, color = cs.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(start = 34.dp, top = 6.dp))
        }
    }
}

@Composable
private fun TaskRow(
    task: TaskUi,
    menu: (() -> Offset) -> List<MochiItem>,
    onTick: (Offset) -> Unit,
    onUntick: () -> Unit,
    onSwipeDone: ((Offset) -> Unit)?,
    onReopen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onAddSubtask: (() -> Unit)?,
) {
    val anchor = remember { CheckAnchor() }
    GooSwipeRow(
        actions = trailingActions(onDelete, removes = true, onAddSubtask = onAddSubtask),
        leadingActions = when {
            task.done -> leadingActions(undoAction(onReopen, removes = true), onEdit)
            onSwipeDone != null -> leadingActions(doneAction({ onSwipeDone(anchor.center()) }, "Complete"), onEdit)
            else -> leadingActions(doneAction({ onTick(anchor.center()) }, "Complete"), onEdit)
        },
        dividerInset = taskLineDividerInset(),
        modifier = Modifier.rowDrag(),
    ) {
        TaskMenu(task, menu { anchor.center() }) {
            TaskLine(
                title = task.title,
                done = task.done,
                onClick = { if (task.done) onUntick() else onTick(anchor.center()) },
                value = task.minute?.let { timeLabel(it) },
                leading = { RoundCheck(checked = task.done, modifier = Modifier.onPlaced { anchor.place(it) }) },
            )
        }
    }
}

/**
 * A task list inside one card segment: the header row (ring, title, n/m, chevron), then its subtasks and an
 * "Add subtask" row as sibling rows. Expanding and collapsing animates their height and fade together.
 * v0.14.0: subtasks reorder within the list with Mochi's long-press reorder (lift, the others glide aside).
 */
@Composable
private fun TaskGroup(
    task: TaskUi,
    editor: (@Composable () -> Unit)?,
    menu: (() -> Offset) -> List<MochiItem>,
    onToggleExpand: () -> Unit,
    onDoneAll: ((Offset) -> Unit)?,
    onReopen: (() -> Unit)?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onStartSubtask: () -> Unit,
    onTickSub: (SubtaskUi, Offset) -> Unit,
    onUntickSub: (SubtaskUi) -> Unit,
    onEditSub: (SubtaskUi) -> Unit,
    onDeleteSub: (SubtaskUi) -> Unit,
    onReorderSubs: (List<Long>) -> Unit,
) {
    val cs = MochiTheme.colorScheme
    val feedback = MochiTheme.feedback
    val tint = cs.primary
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
    val anchor = remember { CheckAnchor() }

    // Subtask order while a drop is being saved (cleared once Room shows the same order).
    var subOrder by remember(task.id) { mutableStateOf<List<Long>?>(null) }
    val subs = remember(task.subtasks, subOrder) {
        val o = subOrder ?: return@remember task.subtasks
        val byId = task.subtasks.associateBy { it.id }
        (o.mapNotNull { byId[it] } + task.subtasks.filter { it.id !in o }).toImmutableList()
    }
    LaunchedEffect(task.subtasks) { if (subOrder != null && task.subtasks.map { it.id } == subOrder) subOrder = null }
    val reorder = rememberMochiReorderState { from, to ->
        if (from == to) return@rememberMochiReorderState
        val ids = subs.map { it.id }.toMutableList()
        if (from !in ids.indices || to !in ids.indices) return@rememberMochiReorderState
        ids.add(to, ids.removeAt(from))
        subOrder = ids
        onReorderSubs(ids)
    }
    val liftColor = MochiListDefaults.colors().container

    GooSwipeRow(
        actions = trailingActions(onDelete, removes = !task.isList, onAddSubtask = if (!task.done) onStartSubtask else null),
        leadingActions = when {
            onReopen != null -> leadingActions(undoAction(onReopen, removes = true), onEdit)
            onDoneAll != null -> leadingActions(doneAction({ onDoneAll(anchor.center()) }, "Complete all"), onEdit)
            else -> emptyList()
        },
        dividerInset = taskLineDividerInset(),
        modifier = Modifier.rowDrag(),
    ) {
        TaskMenu(task, menu { anchor.center() }) {
            TaskLine(
                title = task.title,
                done = task.done,
                onClick = {
                    feedback.perform(MochiSoundCue.Selection)
                    onToggleExpand()
                },
                value = if (total > 0) "$doneSubs/$total" else task.minute?.let { timeLabel(it) },
                leading = {
                    Box(Modifier.onPlaced { anchor.place(it) }) {
                        if (task.done) {
                            RoundCheck(checked = true, color = tint)
                        } else {
                            MochiProgressRing(
                                progress = if (total == 0) 0f else doneSubs / total.toFloat(),
                                size = 22.dp,
                                strokeWidth = 2.5.dp,
                                color = tint,
                            )
                        }
                    }
                },
                trailing = {
                    SFIcon(
                        SFIcons.ChevronRight,
                        tint = cs.onSurfaceVariant.copy(alpha = 0.55f),
                        size = 16.dp,
                        modifier = Modifier.graphicsLayer { rotationZ = 90f * reveal.value },
                    )
                },
            )
        }
    }
    if (mounted || show) {
        val revealModifier = Modifier.reveal { reveal.value }
        subs.forEachIndexed { index, sub ->
            key(sub.id) {
                SubtaskRow(
                    sub = sub,
                    tint = tint,
                    modifier = revealModifier.mochiReorderable(reorder, sub.id, index, liftColor),
                    onTick = { at -> onTickSub(sub, at) },
                    onUntick = { onUntickSub(sub) },
                    onEdit = { onEditSub(sub) },
                    onDelete = { onDeleteSub(sub) },
                )
            }
        }
        when {
            editor != null -> Box(revealModifier) { editor() }
            !task.done -> Box(revealModifier) { AddSubtaskRow(onClick = onStartSubtask) }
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
    tint: Color,
    modifier: Modifier,
    onTick: (Offset) -> Unit,
    onUntick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val app = LocalAppColors.current
    val red = LocalIosPalette.current.red
    val anchor = remember { CheckAnchor() }
    GooSwipeRow(
        // v0.14.0: subtasks swipe right too (Complete / Not done + Edit); the row stays (a list keeps its subtasks).
        leadingActions = leadingActions(
            if (sub.done) undoAction(onUntick, removes = false) else doneAction({ onTick(anchor.center()) }, "Complete", removes = false),
            onEdit,
        ),
        actions = listOf(
            MochiSwipeAction(
                label = "Delete",
                color = androidx.compose.ui.graphics.lerp(app.quietAction, red, 0.14f),
                contentColor = red,
                onClick = onDelete,
                removesRow = true,
                icon = { t -> SFIcon(SFIcons.TrashFill, tint = t, size = 20.dp) },
            ),
        ),
        modifier = modifier,
        dividerInset = SubtaskTextInset,
    ) {
        TaskLine(
            title = sub.title,
            done = sub.done,
            onClick = { if (sub.done) onUntick() else onTick(anchor.center()) },
            leadingSize = SubtaskLeading,
            leading = {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
                    RoundCheck(
                        checked = sub.done,
                        color = tint,
                        size = 20.dp,
                        modifier = Modifier.onPlaced { anchor.place(it) },
                    )
                }
            },
        )
    }
}

/** Today with nothing open: a calm line, no button (the tab bar + adds). */
@Composable
private fun TodayEmpty(allDone: Boolean, modifier: Modifier = Modifier) {
    val cs = MochiTheme.colorScheme
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            if (allDone) "All done for today" else "A clean slate",
            style = MochiTheme.textStyles.body.emphasized().copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
            color = cs.onSurface,
            maxLines = 2,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            if (allDone) "Enjoy the break." else "Tap + below to plan your day.",
            style = MochiTheme.textStyles.subhead.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
            color = cs.onSurfaceVariant,
            maxLines = 2,
        )
    }
}

/** "Add subtask" under an open list; starts the inline subtask field. */
@Composable
private fun AddSubtaskRow(onClick: () -> Unit) {
    val cs = MochiTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(start = MochiListDefaults.RowPadding + 16.dp, end = MochiListDefaults.RowPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) { SFIcon(SFIcons.Plus, tint = cs.primary, size = 20.dp) }
        Spacer(Modifier.width(MochiListDefaults.LeadingGap))
        Text("Add subtask", style = MochiTheme.textStyles.body, color = cs.primary, maxLines = 1)
    }
}

/**
 * The inline subtask field. Return saves and keeps the field focused for the next one; Return on empty closes it.
 * v0.14.0: lifted above the keyboard and its toolbar on the keyboard's own clock (rememberFieldBringer), inside
 * KeepKeyboardOnAutoScroll so that lift no longer makes Mochi's scaffold hide the keyboard.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun QuickAddRow(
    value: String,
    onValueChange: (String) -> Unit,
    onReturn: () -> Unit,
    onFocusLost: () -> Unit,
) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    // Field + the keyboard toolbar (about 56 dp) + air.
    val bringer = rememberFieldBringer(focused, margin = 72.dp)

    LaunchedEffect(Unit) { focus.requestFocus() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MochiListDefaults.RowMinHeight)
            .fieldBringer(bringer)
            .padding(start = MochiListDefaults.RowPadding + 16.dp, end = MochiListDefaults.RowPadding)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) { RoundCheck(checked = false, size = 20.dp) }
        Spacer(Modifier.width(MochiListDefaults.LeadingGap))
        BasicTextField(
            value = value,
            onValueChange = { v ->
                if (v.contains('\n')) {
                    onValueChange(v.replace("\n", ""))
                    onReturn()
                } else {
                    onValueChange(v)
                }
            },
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
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { onReturn() }, onDone = { onReturn() }),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) Text("New subtask", style = styles.body, color = cs.onSurfaceVariant, maxLines = 1)
                    inner()
                }
            },
        )
    }
}
