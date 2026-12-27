package com.finnish.app.ui.today

import com.finnish.app.ui.components.show
import ui.feice.mochi.theme.feedback
import com.finnish.app.ui.components.dayTurnArrive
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finnish.app.ui.TabReselect
import com.finnish.app.ui.common.todayViewModel
import com.finnish.app.ui.components.Burst
import com.finnish.app.ui.components.GooSwipeRow
import com.finnish.app.ui.components.KeepKeyboardOnAutoScroll
import com.finnish.app.ui.components.LocalRowLift
import com.finnish.app.ui.components.LocalSegmentDividers
import com.finnish.app.ui.components.RowLift
import com.finnish.app.ui.components.RowReorderState
import com.finnish.app.ui.components.SectionReorder
import com.finnish.app.ui.components.rememberRowReorderState
import com.finnish.app.ui.components.rowReorder
import com.finnish.app.ui.components.LocalConfetti
import com.finnish.app.ui.components.ProvideBarBlur
import com.finnish.app.ui.components.RoundCheck
import com.finnish.app.ui.components.TaskLine
import com.finnish.app.ui.components.barBlur
import com.finnish.app.ui.components.cardCorner
import com.finnish.app.ui.components.cardShape
import com.finnish.app.ui.components.fieldBringer
import com.finnish.app.ui.components.neetListSection
import com.finnish.app.ui.components.rememberFieldBringer
import com.finnish.app.ui.components.sectionKey
import com.finnish.app.ui.components.taskLineDividerInset
import com.finnish.app.ui.guide.guideTarget
import com.finnish.app.ui.icons.SFIcon
import com.finnish.app.ui.icons.SFIcons
import com.finnish.app.ui.theme.LocalAppColors
import com.finnish.app.ui.theme.LocalPageVeil
import com.finnish.app.ui.theme.LocalSettings
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlin.math.roundToInt
import ui.feice.mochi.anim.MochiMotionTokens
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.basic.MochiKeyboardToolbar
import ui.feice.mochi.basic.MochiProgressRing
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.haptic.MochiFeedbackKind
import ui.feice.mochi.ios.LocalIosPalette
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiSwipeAction
import ui.feice.mochi.list.rows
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

/*
 * Today tab. Main job: see and finish today's general tasks. Focal point: the task list, under the progress view
 * (date wheel or day grid). v0.14.0: only today's tasks (earlier days and scheduled days open from the wheel / grid
 * in the day sheet). Tasks can be plain, or lists with subtasks.
 * Gestures: tap = tick; swipe right = Complete + Edit (full swipe completes; finished rows: Not done + Edit); swipe
 * left = Delete + Subtask; long press = lift and drag to reorder (v0.15.0: the only long-press action, no context
 * menu). Subtasks: the same swipes, long press = lift and drag within the list, the same lift as a task.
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
    val dayDone = com.finnish.app.ui.components.LocalDayDone.current
    val sheet = LocalAddSheet.current
    val settings = LocalSettings.current
    val appContext = androidx.compose.ui.platform.LocalContext.current
    remember(appContext) { com.finnish.app.ui.components.DayMelody.preload(appContext); 0 }
    // v0.28.0: the tick's ring of water (Effects > Ticks > Ripple; Reduce Motion = none).

    var addTarget by rememberSaveable { mutableLongStateOf(NoTarget) }
    val draft = rememberTextFieldState()
    // v0.42.0 Words Land: where the inline field's glyphs are drawn (read at Return).
    val words = com.finnish.app.ui.components.LocalWordsLand.current
    val wordsSource = com.finnish.app.ui.components.rememberWordsSource()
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
    val dropM = com.finnish.app.ui.components.LocalDrop.current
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
                    // v0.19.0: undoing the day's last tick sends Tickfish back to its badge first.
                    onClick = if (e.allDone) ({ dayDone?.undo(); e.undo() }) else e.undo,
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
                is TodayEvent.Scheduled -> {
                    // v0.25.0: when a drop is flying into that day's tile on screen, the toast waits for it to land
                    // (one thing moving at a time); off-screen days still get it at once.
                    val wait = dropM?.landDelayMs(e.day) ?: 0L
                    if (wait > 0L) kotlinx.coroutines.delay(wait.coerceAtMost(700L))
                    currentToast.show(
                    title = e.title,
                    subtitle = "Planned for ${e.whenLabel}",
                    icon = { tint -> SFIcon(SFIcons.Calendar, tint = tint) },
                    feedback = MochiFeedbackKind.None,
                    )
                }
                is TodayEvent.Copied -> currentToast.show(
                    title = when {
                        e.count == 0 -> "Already on ${e.whenLabel}"
                        e.count == 1 -> "Copied to ${e.whenLabel}"
                        else -> "${e.count} tasks copied to ${e.whenLabel}"
                    },
                    subtitle = if (e.count > 0 && e.skipped > 0) "${e.skipped} already there" else null,
                    icon = { tint -> SFIcon(SFIcons.DocOnDoc, tint = tint) },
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
    /** v0.28.0 Day Melody: ticks already done today (a list counts its subtasks, a plain task counts 1). */
    fun ticksDone(): Int {
        val s = vm.state.value
        return (s.open + s.done).sumOf { t -> if (t.isList) t.subtasksDone else if (t.done) 1 else 0 }
    }

    fun melodyNote(finishesDay: Boolean): Int =
        com.finnish.app.ui.components.DayMelody.noteFor(ticksDone(), finishesDay)

    fun burstFor(id: Long): Burst {
        val s = vm.state.value
        val all = s.open + s.done
        return if (all.isNotEmpty() && all.all { it.id == id || it.done }) Burst.Strong else Burst.Normal
    }

    /**
     * v0.19.0: the tick that finishes the day. Full motion: "the tick swims free" replaces the Strong burst (the tick
     * keeps its own sound; the row stays a little longer so the fish leaves it before it moves to Done). Calm:
     * the Strong burst as before, and the empty state fades in. Returns the linger to use.
     */
    fun finishDay(sourceId: Long, at: Offset): Long {
        val m = dayDone
        val note = melodyNote(finishesDay = true)
        return if (m != null && m.full) {
            confetti?.burst(at, Burst.Normal, tickSound = true, withParticles = false, note = note)
            m.start(sourceId, at)
            (com.finnish.app.ui.components.DayDoneBeats.LingerMs / settings.speed.factor).toLong()
        } else {
            confetti?.burst(at, Burst.Strong, tickSound = true, note = note)
            m?.startCalm()
            900L
        }
    }

    fun tickTask(task: TaskUi, at: Offset, linger: Boolean = true) {
        if (burstFor(task.id) == Burst.Strong) {
            val ms = finishDay(task.id, at)
            vm.setDone(task, true, linger = linger, lingerMs = ms)
            return
        }
        confetti?.burst(at, Burst.Normal, tickSound = true, note = melodyNote(finishesDay = false))
        vm.setDone(task, true, linger = linger)
    }

    fun tickSub(task: TaskUi, sub: SubtaskUi, at: Offset) {
        val completesList = !task.done && task.subtasks.all { it.id == sub.id || it.done }
        if (completesList && burstFor(task.id) == Burst.Strong) {
            val ms = finishDay(sub.id, at)
            vm.setSubtaskDone(task, sub, true, lingerMs = ms)
            return
        }
        confetti?.burst(at, if (completesList) Burst.Normal else Burst.Small, tickSound = true, note = melodyNote(finishesDay = false))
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
        val raw = draft.text.toString()
        val text = raw.trim()
        if (text.isEmpty()) return false
        val parent = addTarget
        if (parent > 0) {
            // v0.42.0: the typed glyphs fly into the new row (Words Land); the field clears in this same frame.
            val s = vm.state.value
            val known = (s.open + s.done).firstOrNull { it.id == parent }?.subtasks?.map { it.id }?.toLongArray() ?: LongArray(0)
            val flight = words?.launch(wordsSource, raw, parent, known)
            vm.addSubtask(parent, text, onAdded = if (flight != null) ({ id -> flight.bind(id) }) else null)
        }
        feedback.perform(MochiSoundCue.Settle)
        draft.clearText()
        return true
    }

    fun finishEditing() {
        save()
        addTarget = NoTarget
        focusManager.clearFocus()
    }

    fun startSubtask(task: TaskUi) {
        draft.clearText()
        vm.expand(task.id)
        addTarget = task.id
    }

    /** The inline "new subtask" field, handed only to the task being edited so other rows don't recompose. */
    val subtaskEditor: @Composable (TaskUi) -> Unit = { _ ->
        QuickAddRow(
            state = draft,
            onReturn = { if (!save()) finishEditing() },
            onFocusLost = { if (draft.text.isBlank()) addTarget = NoTarget },
            source = wordsSource,
        )
    }

    // ---- v0.16.0 drag-to-reorder of today's tasks: the same RowReorder model as subtasks (lift 1.03, card colour,
    // shadow, the others glide aside, sounds), one state per group (open tasks; finished tasks among themselves).
    // While a drop is being saved the list shows the local order; it is cleared once Room shows the same order.
    var order by remember { mutableStateOf<List<Long>?>(null) }
    var doneOrder by remember { mutableStateOf<List<Long>?>(null) }
    fun ordered(list: ImmutableList<TaskUi>, o: List<Long>?): ImmutableList<TaskUi> {
        if (o == null) return list
        val byId = list.associateBy { it.id }
        return (o.mapNotNull { byId[it] } + list.filter { it.id !in o }).toImmutableList()
    }
    val open: ImmutableList<TaskUi> = remember(state.open, order) { ordered(state.open, order) }
    val done: ImmutableList<TaskUi> = remember(state.done, doneOrder) { ordered(state.done, doneOrder) }
    LaunchedEffect(state.open) { if (order != null && state.open.map { it.id } == order) order = null }
    // v0.19.0: the day's last task reopened some other way (a tap in Done, a swipe) while Tickfish is out: it swims
    // back too, as with Undo. The toast's Undo already started it, so a second call does nothing.
    LaunchedEffect(state.open) {
        val m = dayDone ?: return@LaunchedEffect
        if (m.stage != com.finnish.app.ui.components.DayDoneStage.Running) return@LaunchedEffect
        val back = state.open.any { t -> !t.done && (t.id == m.sourceId || t.subtasks.any { it.id == m.sourceId && !it.done }) }
        if (back) m.undo()
    }
    LaunchedEffect(state.done) { if (doneOrder != null && state.done.map { it.id } == doneOrder) doneOrder = null }
    val openReorder = rememberRowReorderState { from, to ->
        if (from == to) return@rememberRowReorderState
        val ids = open.map { it.id }.toMutableList()
        if (from !in ids.indices || to !in ids.indices) return@rememberRowReorderState
        ids.add(to, ids.removeAt(from))
        order = ids
        vm.reorder(ids)
    }
    val doneReorder = rememberRowReorderState { from, to ->
        if (from == to) return@rememberRowReorderState
        val ids = done.map { it.id }.toMutableList()
        if (from !in ids.indices || to !in ids.indices) return@rememberRowReorderState
        ids.add(to, ids.removeAt(from))
        doneOrder = ids
        vm.reorder(ids)
    }
    val corner = cardCorner()
    val liftShape = remember(corner) { MochiRoundedRectangle(corner) }
    val liftColor = MochiListDefaults.colors().container
    val openSection = SectionReorder(openReorder, enabled = addTarget == NoTarget, color = liftColor, liftShape = liftShape, corner = corner)
    val doneSection = SectionReorder(doneReorder, enabled = addTarget == NoTarget, color = liftColor, liftShape = liftShape, corner = corner)

    val guide = com.finnish.app.ui.guide.LocalGuide.current
    val firstTaskId = open.firstOrNull()?.id

    // v0.21.0: ··· = Copy Tasks (pick some or all, any day) and the one-tap "Carry Over" (unfinished -> tomorrow, a copy).
    val copySheet = LocalCopySheet.current
    var menu by rememberSaveable { mutableStateOf(false) }
    com.finnish.app.ui.guide.GuideBlocker("todayMenu", menu)
    val menuItems = remember(copySheet) {
        kotlinx.collections.immutable.persistentListOf(
            ui.feice.mochi.basic.MochiItem(
                "Copy Tasks…",
                icon = { t -> SFIcon(SFIcons.DocOnDoc, tint = t, size = 20.dp) },
                onClick = { copySheet?.show(vm.state.value.todayEpochDay.takeIf { it != 0L } ?: vm.today().toEpochDay()) },
            ),
            ui.feice.mochi.basic.MochiItem(
                "Carry Over", // short: the icon menu is narrow; copies today's unfinished tasks to tomorrow
                icon = { t -> SFIcon(SFIcons.Sunrise, tint = t, size = 20.dp) },
                onClick = {
                    val ids = vm.state.value.open.filter { !it.done }.map { it.id }
                    if (ids.isEmpty()) {
                        currentToast.show(title = "Nothing unfinished", subtitle = "Every task today is done", feedback = MochiFeedbackKind.None)
                    } else {
                        vm.copyTo(ids, vm.today().plusDays(1))
                    }
                },
            ),
        )
    }

    @Composable
    fun Item(task: TaskUi, swipeDone: Boolean, rows: RowReorderState) = CompositionLocalProvider(
        // A lifted task never keeps its grey press highlight.
        LocalRowLift provides remember(rows, task.id) { RowLift { rows.isActive(task.id) } },
    ) { Column(
        Modifier.barBlur().then(
            if (task.id == firstTaskId) Modifier.guideTarget(guide, com.finnish.app.ui.guide.Targets.FirstTask) else Modifier,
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
    } }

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
                actions = {
                    // v0.30.0 "The exam moon" (ExamMoon.kt).
                    if (settings.examMoon) {
                        com.finnish.app.ui.components.ExamMoon(
                            exam = settings.examDay.toLong(),
                            onTap = { t, sub -> toast.show(title = t, subtitle = sub, durationMillis = 3200) },
                        )
                    }
                    com.finnish.app.ui.components.NeetBarMenu(expanded = menu, onExpandedChange = { menu = it }, items = menuItems, description = "Today options")
                },
            ) {
                item(key = "progress", contentType = "progress") { ProgressCard(state, planned, Modifier.barBlur()) }

                if (open.isNotEmpty()) {
                    neetListSection("today", reorder = openSection, arrive = { Modifier.dayTurnArrive(state.todayEpochDay, 0, blur = 0.dp) }) {
                        rows(open, key = { it.id }, contentType = { if (it.isList) "list" else "task" }) { task ->
                            Item(task, swipeDone = true, rows = openReorder)
                        }
                    }
                } else {
                    // No "New task" row since v0.5.0: the tab bar + (and the widget +) is the only way to add.
                    item(key = "empty", contentType = "empty") {
                        if (state.done.isNotEmpty()) {
                            // v0.19.0: the Tickfish mark the last tick swims to, and the words.
                            com.finnish.app.ui.components.AllDoneBlock("today", priority = 0, modifier = Modifier.barBlur())
                        } else {
                            // v0.22.0: "A clean slate" blurs in as the day turns over.
                            TodayEmpty(allDone = false, modifier = Modifier.dayTurnArrive(state.todayEpochDay, 0).barBlur())
                        }
                    }
                }

                if (done.isNotEmpty() && settings.showCompleted) {
                    neetListSection("done", header = "Done", reorder = doneSection, arrive = { Modifier.dayTurnArrive(state.todayEpochDay, 1, blur = 0.dp) }) {
                        rows(done, key = { it.id }, contentType = { if (it.isList) "list" else "task" }) { task ->
                            Item(task, swipeDone = false, rows = doneReorder)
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
internal fun trailingActions(onDelete: () -> Unit, removes: Boolean, onAddSubtask: (() -> Unit)?): List<MochiSwipeAction> {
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
internal fun leadingActions(primary: MochiSwipeAction, onEdit: () -> Unit): List<MochiSwipeAction> = listOf(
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
internal fun doneAction(onDone: () -> Unit, label: String, removes: Boolean = true) = MochiSwipeAction(
    label = label,
    color = MochiTheme.colorScheme.primary,
    onClick = onDone,
    removesRow = removes,
    icon = { t -> SFIcon(SFIcons.Checkmark, tint = t, size = 20.dp) },
)

/** Swipe right on something finished: a quiet grey capsule with an accent undo arrow (v0.11.0). */
@Composable
internal fun undoAction(onUndo: () -> Unit, removes: Boolean) = MochiSwipeAction(
    label = "Not done",
    color = androidx.compose.ui.graphics.lerp(LocalAppColors.current.quietAction, MochiTheme.colorScheme.primary, 0.12f),
    contentColor = MochiTheme.colorScheme.primary,
    onClick = onUndo,
    removesRow = removes,
    icon = { t -> SFIcon(SFIcons.ArrowCounterclockwise, tint = t, size = 20.dp) },
)

@Composable
internal fun TaskRow(
    task: TaskUi,
    onTick: (Offset) -> Unit,
    onUntick: () -> Unit,
    onSwipeDone: ((Offset) -> Unit)?,
    onReopen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onAddSubtask: (() -> Unit)?,
    /** v0.21.0: an extra control at the end of the row (the day sheet's Move / Copy menu). */
    accessory: (@Composable () -> Unit)? = null,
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
    ) {
        TaskLine(
            title = task.title,
            done = task.done,
            onClick = { if (task.done) onUntick() else onTick(anchor.center()) },
            value = task.minute?.let { timeLabel(it) },
            leading = { RoundCheck(checked = task.done, press = true, handoffId = task.id, modifier = Modifier.onPlaced { anchor.place(it) }) },
            trailing = accessory,
        )
    }
}

/**
 * A task list inside one card segment: the header row (ring, title, n/m, chevron), then its subtasks and an
 * "Add subtask" row as sibling rows. Expanding and collapsing animates their height and fade together.
 * v0.14.0: subtasks reorder within the list with Mochi's long-press reorder (lift, the others glide aside).
 */
@Composable
internal fun TaskGroup(
    task: TaskUi,
    editor: (@Composable () -> Unit)?,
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
    /** v0.21.0: an extra control before the chevron (the day sheet's Move / Copy menu). */
    accessory: (@Composable () -> Unit)? = null,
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
    // v0.15.0: the subtask lift is the task lift (RowReorder: solid card-coloured body, card corners, 1.03, 14 dp).
    val reorder = rememberRowReorderState { from, to ->
        if (from == to) return@rememberRowReorderState
        val ids = subs.map { it.id }.toMutableList()
        if (from !in ids.indices || to !in ids.indices) return@rememberRowReorderState
        ids.add(to, ids.removeAt(from))
        subOrder = ids
        onReorderSubs(ids)
    }
    val liftColor = MochiListDefaults.colors().container
    val liftShape = MochiRoundedRectangle(cardCorner())
    // No hairline across the lifted row: this card's dividers fade out while a subtask is lifted.
    val dividers = LocalSegmentDividers.current
    val subDragging = reorder.isDragging
    LaunchedEffect(subDragging, dividers) { dividers?.hidden = subDragging }

    GooSwipeRow(
        actions = trailingActions(onDelete, removes = !task.isList, onAddSubtask = if (!task.done) onStartSubtask else null),
        leadingActions = when {
            onReopen != null -> leadingActions(undoAction(onReopen, removes = true), onEdit)
            onDoneAll != null -> leadingActions(doneAction({ onDoneAll(anchor.center()) }, "Complete all"), onEdit)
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
            value = if (total > 0) "$doneSubs/$total" else task.minute?.let { timeLabel(it) },
            leading = {
                Box(Modifier.onPlaced { anchor.place(it) }) {
                    if (task.done) {
                        RoundCheck(checked = true, color = tint, handoffId = task.id)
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (accessory != null) {
                        accessory()
                        Spacer(Modifier.width(4.dp))
                    }
                    SFIcon(
                        SFIcons.ChevronRight,
                        tint = cs.onSurfaceVariant.copy(alpha = 0.55f),
                        size = 16.dp,
                        modifier = Modifier.graphicsLayer { rotationZ = 90f * reveal.value },
                    )
                }
            },
        )
    }
    if (mounted || show) {
        val revealModifier = Modifier.reveal { reveal.value }
        subs.forEachIndexed { index, sub ->
            key(sub.id) {
                val rowLift = remember(reorder, sub.id) { RowLift { reorder.isActive(sub.id) } }
                SubtaskRow(
                    sub = sub,
                    parentId = task.id,
                    tint = tint,
                    lift = rowLift,
                    // Reorder FIRST: its translation layer sits outside the expand / collapse clip.
                    modifier = Modifier.rowReorder(reorder, sub.id, index, liftColor, liftShape).then(revealModifier),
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
internal fun SubtaskRow(
    sub: SubtaskUi,
    /** v0.42.0: the list it belongs to (Words Land pairs a new subtask's row with its field). */
    parentId: Long,
    tint: Color,
    lift: RowLift,
    modifier: Modifier,
    onTick: (Offset) -> Unit,
    onUntick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val app = LocalAppColors.current
    val red = LocalIosPalette.current.red
    val anchor = remember { CheckAnchor() }
    val wordsSlot = com.finnish.app.ui.components.rememberWordsSlot(sub.id, parentId)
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
        CompositionLocalProvider(LocalRowLift provides lift) {
        TaskLine(
            title = sub.title,
            done = sub.done,
            onClick = { if (sub.done) onUntick() else onTick(anchor.center()) },
            leadingSize = SubtaskLeading,
            titleSlot = wordsSlot,
            leading = {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
                    RoundCheck(
                        checked = sub.done,
                        color = tint,
                        size = 20.dp,
                        press = true,
                        handoffId = sub.id,
                        modifier = Modifier.onPlaced { anchor.place(it) },
                    )
                }
            },
        )
        }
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
internal fun AddSubtaskRow(onClick: () -> Unit, label: String = "Add subtask", inset: androidx.compose.ui.unit.Dp = 16.dp) {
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
            .padding(start = MochiListDefaults.RowPadding + inset, end = MochiListDefaults.RowPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) { SFIcon(SFIcons.Plus, tint = cs.primary, size = 20.dp) }
        Spacer(Modifier.width(MochiListDefaults.LeadingGap))
        Text(label, style = MochiTheme.textStyles.body, color = cs.primary, maxLines = 1)
    }
}

/**
 * The inline subtask field. Return saves and keeps the field focused for the next one; Return on empty closes it.
 * v0.14.0: lifted above the keyboard and its toolbar on the keyboard's own clock (rememberFieldBringer), inside
 * KeepKeyboardOnAutoScroll so that lift no longer makes Mochi's scaffold hide the keyboard.
 * v0.42.0: a [TextFieldState] field (same look and keys) so Words Land can read where each glyph is drawn: its text
 * layout, its own scroll and its window position ([source]). The placeholder waits until the glyphs have left.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun QuickAddRow(
    state: TextFieldState,
    onReturn: () -> Unit,
    onFocusLost: () -> Unit,
    source: com.finnish.app.ui.components.WordsSource? = null,
) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    // Field + the keyboard toolbar (about 56 dp) + air.
    val bringer = rememberFieldBringer(focused, margin = 72.dp)
    val scroll = rememberScrollState()
    val words = com.finnish.app.ui.components.LocalWordsLand.current
    val wordsScope = com.finnish.app.ui.components.LocalWordsScope.current
    val textColor = cs.onSurface
    if (source != null) {
        source.scroll = scroll
        source.color = textColor
        source.scope = wordsScope
    }
    // A typed or pasted '\n' is treated as Return (as before): it is dropped from the text, then Return runs.
    val currentReturn by rememberUpdatedState(onReturn)
    val uiScope = rememberCoroutineScope()
    val newline = remember(uiScope) {
        InputTransformation {
            var found = false
            var i = length - 1
            while (i >= 0) {
                if (asCharSequence()[i] == '\n') {
                    replace(i, i + 1, "")
                    found = true
                }
                i--
            }
            if (found) uiScope.launch { currentReturn() }
        }
    }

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
            state = state,
            modifier = Modifier
                .weight(1f)
                .focusRequester(focus)
                .onFocusChanged {
                    if (focused && !it.isFocused) onFocusLost()
                    focused = it.isFocused
                },
            inputTransformation = newline,
            textStyle = styles.body.copy(color = textColor),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
            onKeyboardAction = { currentReturn() },
            lineLimits = TextFieldLineLimits.SingleLine,
            onTextLayout = if (source != null) ({ getResult -> source.layout = getResult }) else null,
            cursorBrush = SolidColor(cs.primary),
            scrollState = scroll,
            decorator = TextFieldDecorator { inner ->
                Box {
                    if (state.text.isEmpty()) {
                        Text(
                            "New subtask",
                            style = styles.body,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            modifier = if (words != null && source != null) {
                                Modifier.graphicsLayer { alpha = words.placeholderAlpha(source) }
                            } else {
                                Modifier
                            },
                        )
                    }
                    // Full width, so this box IS the field's scrolling core (Words Land reads its window position).
                    Box(
                        Modifier.fillMaxWidth().onPlaced { source?.coords = it },
                        propagateMinConstraints = true,
                    ) { inner() }
                }
            },
        )
    }
}
