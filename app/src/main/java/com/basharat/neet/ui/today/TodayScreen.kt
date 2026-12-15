package com.basharat.neet.ui.today

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.basharat.neet.ui.common.todayViewModel
import com.basharat.neet.ui.components.Burst
import com.basharat.neet.ui.components.LocalConfetti
import com.basharat.neet.ui.components.RoundCheck
import com.basharat.neet.ui.components.TaskLine
import com.basharat.neet.ui.components.taskLineDividerInset
import com.basharat.neet.ui.icons.SFIcon
import com.basharat.neet.ui.icons.SFIcons
import com.basharat.neet.ui.theme.LocalAppColors
import com.basharat.neet.ui.theme.LocalPageVeil
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import ui.feice.mochi.anim.MochiMotionTokens
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiKeyboardToolbar
import ui.feice.mochi.basic.MochiProgressRing
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.theme.emphasized
import ui.feice.mochi.haptic.MochiFeedbackKind
import ui.feice.mochi.ios.LocalIosPalette
import ui.feice.mochi.list.MochiListButton
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiSwipeAction
import com.basharat.neet.ui.components.GooSwipeRow
import com.basharat.neet.ui.components.neetListSection
import ui.feice.mochi.list.rows
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import com.basharat.neet.ui.TabReselect
import com.basharat.neet.ui.components.ProvideBarBlur
import com.basharat.neet.ui.components.barBlur
import com.basharat.neet.ui.theme.LocalSettings
import com.basharat.neet.ui.guide.guideTarget
import ui.feice.mochi.sound.MochiSoundCue
import ui.feice.mochi.theme.MochiTheme

/** No inline subtask field open. Any other value = adding a subtask to that task id. */
private const val NoTarget = -1L

/** Subtask rows: a 40 dp leading slot puts their check 16 dp to the right of the list's ring. */
private val SubtaskLeading = 40.dp
private val SubtaskTextInset = MochiListDefaults.RowPadding + SubtaskLeading + MochiListDefaults.LeadingGap

/** Where a row's round check sits, so a tick's confetti starts from it. Plain holder: no recomposition. */
@Stable
internal class CheckAnchor {
    var coords: LayoutCoordinates? = null
    fun center(): Offset {
        val c = coords ?: return Offset.Unspecified
        if (!c.isAttached) return Offset.Unspecified
        return c.localToRoot(Offset(c.size.width / 2f, c.size.height / 2f))
    }
}

/*
 * Today tab. Main job: see and finish today's general tasks. Focal point: the task list, under one quiet card
 * (today's "3 of 5 done" and the recent-days graph). No syllabus here.
 * Tasks can be plain, or lists with subtasks: the list shows a ring and n/m, expands and collapses, takes new
 * subtasks inline, and completes itself when its last subtask is ticked. Ticks throw tiered confetti.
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
                    feedback = MochiFeedbackKind.None, // the tick already played its haptic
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
            }
        }
    }

    /** Confetti size for completing top-level task [id]: the last one of the day is the big one. */
    fun burstFor(id: Long): Burst {
        val s = vm.state.value
        val all = s.earlier + s.open + s.done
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

    /** Swipe right on a finished task or list (v0.11.0): mark it not done, with the untick haptic. */
    fun reopen(task: TaskUi) {
        feedback.toggle(false)
        vm.reopen(task)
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

    val guide = com.basharat.neet.ui.guide.LocalGuide.current
    val firstTaskId = (state.earlier.firstOrNull() ?: state.open.firstOrNull())?.id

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
                onToggleExpand = { vm.toggleExpanded(task) },
                onDoneAll = if (swipeDone && !task.done) ({ at -> tickTask(task, at, linger = false) }) else null,
                onReopen = if (task.done) ({ reopen(task) }) else null,
                onDelete = { vm.delete(task.id) },
                onStartSubtask = { startSubtask(task) },
                onTickSub = { sub, at -> tickSub(task, sub, at) },
                onUntickSub = { sub ->
                    feedback.toggle(false)
                    vm.setSubtaskDone(task, sub, false)
                },
                onDeleteSub = { sub -> vm.delete(sub.id) },
            )
        } else {
            TaskRow(
                task = task,
                onTick = { at -> tickTask(task, at) },
                onUntick = {
                    feedback.toggle(false)
                    vm.setDone(task, false)
                },
                onSwipeDone = if (swipeDone) ({ at -> tickTask(task, at, linger = false) }) else null,
                onReopen = { reopen(task) },
                onDelete = { vm.delete(task.id) },
                onAddSubtask = if (!task.done) ({ startSubtask(task) }) else null,
            )
        }
    }

    Box(Modifier.fillMaxSize()) {
        TabReselect { listState.animateScrollToItem(0) }
        Box(Modifier.fillMaxSize().imePadding()) {
            ProvideBarBlur {
            MochiLazyLargeTitleScaffold(
                title = "Today",
                listState = listState,
                subtitle = state.dateLabel.ifEmpty { null },
                background = LocalPageVeil.current,
            ) {
                item(key = "progress", contentType = "progress") { ProgressCard(state, Modifier.barBlur()) }

                if (state.earlier.isNotEmpty()) {
                    neetListSection("earlier", header = "From earlier") {
                        rows(state.earlier, key = { it.id }, contentType = { if (it.isList) "list" else "task" }) { task ->
                            Item(task, swipeDone = true)
                        }
                        row(key = "move", contentType = "button") {
                            Box(Modifier.barBlur()) { MochiListButton("Move all to today", onClick = { vm.moveEarlierToToday() }) }
                        }
                    }
                }

                if (state.open.isNotEmpty()) {
                    neetListSection("today", header = if (state.earlier.isNotEmpty()) "Today" else null) {
                        rows(state.open, key = { it.id }, contentType = { if (it.isList) "list" else "task" }) { task ->
                            Item(task, swipeDone = true)
                        }
                    }
                } else if (state.earlier.isEmpty()) {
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

        if (editing) {
            MochiKeyboardToolbar(
                onDone = { finishEditing() },
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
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

@Composable
private fun doneAction(onDone: () -> Unit, label: String) = listOf(
    MochiSwipeAction(
        label = label,
        color = MochiTheme.colorScheme.primary,
        onClick = onDone,
        removesRow = true,
        icon = { t -> SFIcon(SFIcons.Checkmark, tint = t, size = 20.dp) },
    ),
)

/** Swipe right on something finished: a quiet grey capsule with an accent undo arrow (v0.11.0). */
@Composable
private fun undoAction(onUndo: () -> Unit, removes: Boolean) = listOf(
    MochiSwipeAction(
        label = "Not done",
        color = androidx.compose.ui.graphics.lerp(LocalAppColors.current.quietAction, MochiTheme.colorScheme.primary, 0.12f),
        contentColor = MochiTheme.colorScheme.primary,
        onClick = onUndo,
        removesRow = removes,
        icon = { t -> SFIcon(SFIcons.ArrowCounterclockwise, tint = t, size = 20.dp) },
    ),
)

@Composable
private fun TaskRow(
    task: TaskUi,
    onTick: (Offset) -> Unit,
    onUntick: () -> Unit,
    onSwipeDone: ((Offset) -> Unit)?,
    onReopen: () -> Unit,
    onDelete: () -> Unit,
    onAddSubtask: (() -> Unit)?,
) {
    val cs = MochiTheme.colorScheme
    val anchor = remember { CheckAnchor() }
    GooSwipeRow(
        actions = trailingActions(onDelete, removes = true, onAddSubtask = onAddSubtask),
        leadingActions = when {
            task.done -> undoAction(onReopen, removes = true)
            onSwipeDone != null -> doneAction({ onSwipeDone(anchor.center()) }, "Done")
            else -> emptyList()
        },
        dividerInset = taskLineDividerInset(),
    ) {
        TaskLine(
            title = task.title,
            done = task.done,
            onClick = { if (task.done) onUntick() else onTick(anchor.center()) },
            leading = { RoundCheck(checked = task.done, modifier = Modifier.onPlaced { anchor.coords = it }) },
        )
    }
}

/**
 * A task list inside one card segment: the header row (ring, title, n/m, chevron), then its subtasks and an
 * "Add subtask" row as sibling rows. Expanding and collapsing animates their height and fade together.
 */
@Composable
private fun TaskGroup(
    task: TaskUi,
    editor: (@Composable () -> Unit)?,
    onToggleExpand: () -> Unit,
    onDoneAll: ((Offset) -> Unit)?,
    onReopen: (() -> Unit)?,
    onDelete: () -> Unit,
    onStartSubtask: () -> Unit,
    onTickSub: (SubtaskUi, Offset) -> Unit,
    onUntickSub: (SubtaskUi) -> Unit,
    onDeleteSub: (SubtaskUi) -> Unit,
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

    GooSwipeRow(
        actions = trailingActions(onDelete, removes = !task.isList, onAddSubtask = if (!task.done) onStartSubtask else null),
        leadingActions = when {
            onReopen != null -> undoAction(onReopen, removes = true)
            onDoneAll != null -> doneAction({ onDoneAll(anchor.center()) }, "Done all")
            else -> emptyList()
        },
        dividerInset = taskLineDividerInset(),
    ) {
        TaskLine(
            title = task.title,
            done = task.done,
            onClick = {
                feedback.perform(MochiSoundCue.Selection)
                onToggleExpand()
            },
            value = if (total > 0) "$doneSubs/$total" else null,
            leading = {
                Box(Modifier.onPlaced { anchor.coords = it }) {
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
    if (mounted || show) {
        val revealModifier = Modifier.reveal { reveal.value }
        task.subtasks.forEach { sub ->
            key(sub.id) {
                SubtaskRow(
                    sub = sub,
                    tint = tint,
                    modifier = revealModifier,
                    onTick = { at -> onTickSub(sub, at) },
                    onUntick = { onUntickSub(sub) },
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
    onDelete: () -> Unit,
) {
    val cs = MochiTheme.colorScheme
    val app = LocalAppColors.current
    val red = LocalIosPalette.current.red
    val anchor = remember { CheckAnchor() }
    GooSwipeRow(
        leadingActions = if (sub.done) undoAction(onUntick, removes = false) else emptyList(),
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
                        modifier = Modifier.onPlaced { anchor.coords = it },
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

/** The inline subtask field. Return saves and keeps the field focused for the next one; Return on empty closes it. */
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
    val bring = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    val imeVisible = WindowInsets.isImeVisible

    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(imeVisible) {
        delay(60)
        bring.bringIntoView()
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MochiListDefaults.RowMinHeight)
            .bringIntoViewRequester(bring)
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
