package com.finnish.app.ui.today

import ui.feice.mochi.theme.feedback
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.finnish.app.ui.components.NeetListCard
import com.finnish.app.ui.components.RoundCheck
import com.finnish.app.ui.icons.SFIcon
import com.finnish.app.ui.icons.SFIcons
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiChipDefaults
import ui.feice.mochi.basic.MochiSheet
import ui.feice.mochi.basic.MochiSheetHeader
import ui.feice.mochi.basic.MochiSheetScaffold
import ui.feice.mochi.basic.Text
import ui.feice.mochi.basic.rememberMochiSheetState
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSectionHeader
import ui.feice.mochi.picker.MochiDate
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.emphasized

/**
 * v0.21.0: "Copy Tasks" requests (Today's ··· menu, the copy button in a day sheet's header). The sheet itself is
 * [CopySheetHost], drawn once in NeetApp; Mochi sheets live in the window overlay, so it opens above the day sheet.
 */
@Stable
class CopySheetState {
    var fromDay by mutableStateOf<Long?>(null)
        private set
    internal var requests by mutableIntStateOf(0)
        private set

    fun show(day: Long) {
        fromDay = day
        requests++
    }
}

val LocalCopySheet = staticCompositionLocalOf<CopySheetState?> { null }

/** Which tasks are picked: every one, the unfinished ones (the default), or none. */
private enum class Pick { All, Unfinished, None }

private val ChipDate = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault())

/**
 * Copy some or all of one day's tasks to another day (v0.21.0; research/v21-ux.md section 3). Copies keep the
 * originals exactly as they are (the v0.15.0 rule for past days): each copy is a fresh open task at the end of the
 * target day with its unfinished subtasks (all of them when the list was finished), its time only if still ahead,
 * and nothing is copied twice onto a day that already has that title (TaskRepository.copyTo).
 * Layout: the source day, quick picks (All / Unfinished / None), the tasks with round selection checks (unfinished
 * pre-selected), "To" (Today / Tomorrow / Next Week / a date from Mochi's calendar inline), one button that says
 * exactly what will happen ("Copy 3 Tasks to Tomorrow").
 */
@Composable
fun CopySheetHost(state: CopySheetState, vm: TodayViewModel) {
    val sheet = rememberMochiSheetState()
    LaunchedEffect(state.requests) { if (state.requests > 0) sheet.show() }
    val from = state.fromDay ?: return
    com.finnish.app.ui.components.SheetSnapFeedback(sheet)
    MochiSheet(state = sheet) {
        CopyContent(from = from, request = state.requests, vm = vm, onClose = { sheet.hide() })
    }
}

@Composable
private fun CopyContent(from: Long, request: Int, vm: TodayViewModel, onClose: () -> Unit) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    val feedback = MochiTheme.feedback
    val reduce = mochiReduceMotion()
    val tasks by remember(from) { vm.dayTasks(from) }.collectAsState(initial = null)
    val today = remember(request) { vm.today() }
    val fromDate = remember(from) { LocalDate.ofEpochDay(from) }
    val all = remember(tasks) { tasks?.all.orEmpty() }
    // The selection, in list order. Starts with the unfinished tasks once the day has loaded (once per opening).
    val picked = remember(from, request) { mutableStateListOf<Long>() }
    var started by remember(from, request) { mutableStateOf(false) }
    LaunchedEffect(tasks, from, request) {
        val t = tasks ?: return@LaunchedEffect
        if (!started) {
            picked.clear()
            picked.addAll(t.all.filter { !it.done }.map { it.id })
            started = true
        } else {
            picked.retainAll(t.all.map { it.id }.toSet())
        }
    }
    // Where to: Tomorrow from today, the next day from an upcoming day, Today from a past day.
    val defaultTarget = remember(from, today) {
        when {
            fromDate.isBefore(today) -> today
            else -> fromDate.plusDays(1)
        }
    }
    var target by remember(from, request) { mutableStateOf(defaultTarget) }
    var calendar by remember(from, request) { mutableStateOf(false) }

    val pick = when {
        all.isNotEmpty() && picked.size == all.size -> Pick.All
        picked.isEmpty() -> Pick.None
        picked.toSet() == all.filter { !it.done }.map { it.id }.toSet() -> Pick.Unfinished
        else -> null
    }
    fun choose(p: Pick) {
        feedback.perform(ui.feice.mochi.sound.MochiSoundCue.Selection)
        picked.clear()
        when (p) {
            Pick.All -> picked.addAll(all.map { it.id })
            Pick.Unfinished -> picked.addAll(all.filter { !it.done }.map { it.id })
            Pick.None -> Unit
        }
    }
    fun toggle(id: Long) {
        val on = id !in picked
        feedback.toggle(on)
        if (on) {
            // Keep list order, so the copies land in the same order.
            val order = all.map { it.id }
            picked.add(id)
            val sorted = picked.sortedBy { order.indexOf(it) }
            picked.clear()
            picked.addAll(sorted)
        } else {
            picked.remove(id)
        }
    }
    val targetLabel = dayLabel(target, today)
    val count = picked.size
    val canCopy = count > 0 && target.toEpochDay() != from
    fun copy() {
        if (!canCopy) return
        vm.copyTo(picked.toList(), target)
        onClose()
    }

    MochiSheetScaffold(
        header = {
            MochiSheetHeader(
                title = "Copy Tasks",
                navigationIcon = {
                    MochiBarIconButton(onClick = onClose, modifier = Modifier.semantics { contentDescription = "Close" }) {
                        SFIcon(SFIcons.Xmark, size = 18.dp)
                    }
                },
                // The same action as the button below, where the thumb is (like the + sheet's check).
                actions = {
                    MochiBarIconButton(
                        onClick = { copy() },
                        enabled = canCopy,
                        colors = ui.feice.mochi.basic.MochiButtonDefaults.colors(MochiButtonStyle.Filled),
                        modifier = Modifier.semantics { contentDescription = "Copy" },
                    ) { SFIcon(SFIcons.Checkmark, size = 20.dp) }
                },
            )
        },
    ) {
        // From which day, then the quick picks.
        Column {
            MochiListSectionHeader("From ${dayLabel(fromDate, today)}")
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(MochiChipDefaults.Spacing),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MochiChip(label = "Unfinished", selected = pick == Pick.Unfinished, onClick = { choose(Pick.Unfinished) })
                MochiChip(label = "All", selected = pick == Pick.All, onClick = { choose(Pick.All) })
                MochiChip(label = "None", selected = pick == Pick.None, onClick = { choose(Pick.None) })
            }
            Spacer(Modifier.padding(top = 10.dp))
            if (tasks != null && all.isEmpty()) {
                Text(
                    "No tasks on this day.",
                    style = styles.subhead,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
            if (all.isNotEmpty()) {
                NeetListCard {
                    all.forEach { t ->
                        val on = t.id in picked
                        MochiListRow(
                            title = t.title,
                            subtitle = when {
                                t.done -> "Done"
                                t.isList -> "${t.subtasksDone} of ${t.subtasks.size} subtasks done"
                                else -> null
                            },
                            value = t.minute?.let { timeLabel(it) },
                            leading = { RoundCheck(checked = on, size = 22.dp, badge = false) },
                            onClick = { toggle(t.id) },
                            modifier = Modifier.semantics { contentDescription = (if (on) "Selected, " else "") + t.title },
                        )
                    }
                }
            }
        }
        // Where to.
        Column {
            MochiListSectionHeader("To")
            val quick = remember(today, from) {
                buildList {
                    add(today)
                    add(today.plusDays(1))
                    add(today.plusDays((8 - today.dayOfWeek.value).toLong())) // next Monday
                }.distinct().filter { it.toEpochDay() != from }
            }
            val custom = quick.none { it == target }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(MochiChipDefaults.Spacing),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                quick.forEach { d ->
                    val label = when (d) {
                        today -> "Today"
                        today.plusDays(1) -> "Tomorrow"
                        else -> "Next Week"
                    }
                    MochiChip(label = label, selected = d == target, onClick = com.finnish.app.ui.components.chipClick {
                        target = d
                        calendar = false
                    })
                }
                MochiChip(
                    label = if (custom) target.format(ChipDate) else "Date",
                    selected = custom || calendar,
                    onClick = com.finnish.app.ui.components.chipClick { calendar = !calendar },
                    leadingIcon = { SFIcon(SFIcons.Calendar, size = 16.dp) },
                    modifier = Modifier.semantics { contentDescription = if (custom) "Date ${target.format(ChipDate)}, change" else "Pick a date" },
                )
            }
            AnimatedVisibility(
                visible = calendar,
                enter = if (reduce) fadeIn() else expandVertically(spring(dampingRatio = 1f, stiffness = 500f)) + fadeIn(),
                exit = if (reduce) fadeOut() else shrinkVertically(spring(dampingRatio = 1f, stiffness = 600f)) + fadeOut(),
            ) {
                com.finnish.app.ui.components.CalendarWithFeedback(
                    selection = ui.feice.mochi.picker.MochiDateSelection.Single(MochiDate.ofEpochDay(target.toEpochDay())),
                    onSelectionChange = { sel ->
                        val d = (sel as? ui.feice.mochi.picker.MochiDateSelection.Single)?.date ?: return@CalendarWithFeedback
                        if (d.epochDay != from) target = LocalDate.ofEpochDay(d.epochDay)
                    },
                    min = MochiDate.ofEpochDay(today.toEpochDay()),
                    max = MochiDate.ofEpochDay(today.plusYears(2).toEpochDay()),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                )
            }
        }
        // One button that says what will happen.
        MochiButton(
            onClick = { copy() },
            enabled = canCopy,
            style = MochiButtonStyle.Filled,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        ) {
            SFIcon(SFIcons.DocOnDoc, size = 17.dp, tint = cs.onPrimary)
            Spacer(Modifier.width(6.dp))
            Text(
                when (count) {
                    0 -> "Pick Tasks to Copy"
                    1 -> "Copy 1 Task to $targetLabel"
                    else -> "Copy $count Tasks to $targetLabel"
                },
                style = styles.body.emphasized(),
                color = cs.onPrimary,
                maxLines = 1,
            )
        }
        Text(
            "Originals stay where they are.",
            style = styles.footnote,
            color = cs.onSurfaceVariant,
            maxLines = 2,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}
