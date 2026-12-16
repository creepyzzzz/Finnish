package com.basharat.neet.ui.today

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.basharat.neet.ui.components.NeetListCard
import com.basharat.neet.ui.components.RoundCheck
import com.basharat.neet.ui.icons.SFIcon
import com.basharat.neet.ui.icons.SFIcons
import com.basharat.neet.ui.theme.LocalSettings
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiChipDefaults
import ui.feice.mochi.basic.MochiIconButton
import ui.feice.mochi.basic.Text
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiListSectionFooter
import ui.feice.mochi.picker.MochiDate
import ui.feice.mochi.picker.MochiDateField
import ui.feice.mochi.picker.MochiDateFieldDefaults
import ui.feice.mochi.picker.MochiTime
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.emphasized

/** One subtask field; [id] keeps its focus and text when an earlier one is removed. */
private data class Draft(val id: Int, val text: String)

private const val MaxTitle = 120
private const val MaxSubtasks = 30

/** v0.14.0: the quick day choices under the form. [day] null = not offered today (e.g. "This weekend" on a weekend). */
internal enum class QuickDay(val label: String) {
    Today("Today"), Tomorrow("Tomorrow"), Weekend("This weekend"), NextWeek("Next week");

    fun day(today: LocalDate): LocalDate? = when (this) {
        Today -> today
        Tomorrow -> today.plusDays(1)
        // The coming Saturday; not offered on Saturday or Sunday (it would mean today or next week).
        Weekend -> if (today.dayOfWeek == DayOfWeek.SATURDAY || today.dayOfWeek == DayOfWeek.SUNDAY) null
        else today.plusDays((DayOfWeek.SATURDAY.value - today.dayOfWeek.value).toLong())
        // Next Monday.
        NextWeek -> today.plusDays((8 - today.dayOfWeek.value).toLong())
    }
}

/** A sensible first time when the user taps "Time": the next whole hour, at least 30 minutes away. */
internal fun defaultMinute(now: LocalTime = LocalTime.now()): Int {
    val m = now.hour * 60 + now.minute + 30
    return ((m + 59) / 60 * 60).coerceAtMost(23 * 60 + 30) % (24 * 60)
}

/*
 * New task / edit form, shown inside the gooey sheet that grows out of the tab bar's + (GooeyAddSheet).
 * Header: Cancel (x) on the left, "New task" / "Edit task", Add / Save (filled check) on the right. Body: one card in
 * the Reminders style, the title row with an empty round check, then indented subtask rows and "Add subtask".
 * v0.14.0: under the card, the day (Today, Tomorrow, This weekend, Next week, or any date from Mochi's compact date
 * field with its month calendar) and an optional time (Mochi's compact time field with its wheels). Minimal: one
 * quiet row of chips, the time hidden behind one "Time" chip until wanted. The first time a time is set, Android 13+
 * asks for the notification permission (the reminder), never before.
 * Return on the title saves and keeps the sheet open for the next task (edit: saves and closes); Return on a filled
 * subtask starts the next subtask, on an empty one saves the whole list.
 */
@Composable
internal fun AddTaskContent(
    open: Boolean,
    target: EditTarget?,
    onClose: () -> Unit,
    onAdd: (title: String, subtasks: List<String>, day: LocalDate, minute: Int?) -> Unit,
    onEdit: (target: EditTarget, title: String, day: LocalDate, minute: Int?) -> Unit,
) {
    val cs = MochiTheme.colorScheme
    val context = LocalContext.current
    val settings = LocalSettings.current
    var title by remember { mutableStateOf("") }
    val drafts = remember { mutableStateListOf<Draft>() }
    var nextId by remember { mutableIntStateOf(0) }
    var focusDraft by remember { mutableIntStateOf(-1) }
    val today = remember(open) { LocalDate.now() }
    var day by remember { mutableStateOf(today) }
    var minute by remember { mutableStateOf<Int?>(null) }
    val titleFocus = remember { FocusRequester() }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val feedback = MochiTheme.feedback
    val editing = target != null
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun reset() {
        title = ""
        drafts.clear()
        focusDraft = -1
        day = LocalDate.now()
        minute = null
    }

    fun setTime(m: Int?) {
        val first = minute == null && m != null
        minute = m
        // The reminder needs the notification permission (Android 13+): ask at the moment a time is first set.
        if (first && settings.reminders && Build.VERSION.SDK_INT >= 33 &&
            !com.basharat.neet.notify.Reminders.notificationsAllowed(context)
        ) {
            runCatching { askNotify.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    fun save(close: Boolean) {
        val clean = title.trim()
        if (clean.isEmpty()) {
            if (close) onClose()
            return
        }
        if (target != null) {
            onEdit(target, clean, day, minute)
            feedback.perform(ui.feice.mochi.sound.MochiSoundCue.Settle)
            onClose()
            return
        }
        onAdd(clean, drafts.map { it.text.trim() }.filter { it.isNotEmpty() }, day, minute)
        feedback.perform(ui.feice.mochi.sound.MochiSoundCue.Settle)
        // Keep the chosen day and time for the next task (adding several for tomorrow is common); clear the text.
        title = ""
        drafts.clear()
        focusDraft = -1
        if (close) onClose() else runCatching { titleFocus.requestFocus() }
    }

    fun addDraft() {
        if (drafts.size >= MaxSubtasks) return
        val id = nextId++
        drafts.add(Draft(id, ""))
        focusDraft = id
    }

    // Focus the title once the blob has mostly grown, so the keyboard rises with the sheet, not against it.
    LaunchedEffect(open, target) {
        if (open) {
            if (target != null) {
                title = target.title
                drafts.clear()
                day = LocalDate.ofEpochDay(target.day)
                minute = target.minute
            }
            delay(200)
            runCatching { titleFocus.requestFocus() }
        } else {
            focusManager.clearFocus()
            delay(400)
            reset()
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 14.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            MochiBarIconButton(
                onClick = onClose,
                modifier = Modifier.semantics { contentDescription = "Cancel" },
            ) { SFIcon(SFIcons.Xmark, size = 18.dp) }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    when {
                        target == null -> "New task"
                        target.isSub -> "Edit subtask"
                        else -> "Edit task"
                    },
                    style = MochiTheme.textStyles.navTitle,
                    color = cs.onSurface,
                    maxLines = 1,
                )
            }
            MochiBarIconButton(
                onClick = { save(close = true) },
                enabled = title.isNotBlank(),
                colors = MochiButtonDefaults.colors(MochiButtonStyle.Filled),
                modifier = Modifier.semantics { contentDescription = if (editing) "Save" else "Add" },
            ) { SFIcon(SFIcons.Checkmark, size = 18.dp) }
        }
        Column(Modifier.animateContentSize(spring(dampingRatio = 1f, stiffness = 500f, visibilityThreshold = IntSize(1, 1)))) {
            NeetListCard {
                SheetField(
                    value = title,
                    onValueChange = { title = it.take(MaxTitle) },
                    placeholder = if (target?.isSub == true) "Subtask" else "New task",
                    indent = false,
                    focusRequester = titleFocus,
                    imeAction = ImeAction.Done,
                    onReturn = { save(close = editing) },
                )
                if (!editing) {
                    drafts.forEachIndexed { i, draft ->
                        key(draft.id) {
                            val focus = remember { FocusRequester() }
                            LaunchedEffect(focusDraft) {
                                if (focusDraft == draft.id) {
                                    runCatching { focus.requestFocus() }
                                    focusDraft = -1
                                }
                            }
                            SheetField(
                                value = draft.text,
                                onValueChange = { v -> drafts[i] = draft.copy(text = v.take(MaxTitle)) },
                                placeholder = "Subtask",
                                indent = true,
                                focusRequester = focus,
                                imeAction = ImeAction.Next,
                                onReturn = { if (draft.text.isBlank()) save(close = false) else addDraft() },
                            )
                        }
                    }
                    if (drafts.size < MaxSubtasks) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = ::addDraft,
                                )
                                .padding(start = MochiListDefaults.RowPadding + 30.dp, end = MochiListDefaults.RowPadding),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SFIcon(SFIcons.PlusCircleFill, tint = cs.primary, size = 20.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                if (drafts.isEmpty()) "Add subtasks" else "Add another subtask",
                                style = MochiTheme.textStyles.body,
                                color = cs.primary,
                                maxLines = 2,
                            )
                        }
                    }
                }
            }
            if (target?.isSub != true) {
                Spacer(Modifier.padding(top = 10.dp))
                ScheduleRow(
                    today = today,
                    day = day,
                    minute = minute,
                    onDay = { day = it },
                    onMinute = ::setTime,
                )
            }
            MochiListSectionFooter(
                when {
                    editing -> "Return saves."
                    day != today -> "Shows on ${dayLabel(day, today)}, not on Today. Return saves and starts the next task."
                    else -> "Return saves and starts the next task. Subtasks turn it into a list."
                },
            )
        }
    }
}

private val ChipDate = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault())

/**
 * v0.14.0: day chips + Mochi's compact date field (month calendar popover) and an optional time (Mochi's compact time
 * field, hour / minute wheels). One quiet horizontal row; a second row only once a time is set.
 */
@Composable
private fun ScheduleRow(
    today: LocalDate,
    day: LocalDate,
    minute: Int?,
    onDay: (LocalDate) -> Unit,
    onMinute: (Int?) -> Unit,
) {
    val cs = MochiTheme.colorScheme
    val quick = remember(today) { QuickDay.entries.mapNotNull { q -> q.day(today)?.let { q to it } } }
    val custom = quick.none { it.second == day }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(MochiChipDefaults.Spacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            quick.forEach { (q, d) ->
                MochiChip(label = q.label, selected = d == day, onClick = { onDay(d) })
            }
            // Any other date: Mochi's compact date field (iOS .compact) opens its month calendar.
            MochiDateField(
                date = MochiDate.ofEpochDay(day.toEpochDay()),
                onDateChange = { onDay(LocalDate.ofEpochDay(it.epochDay)) },
                min = MochiDate.ofEpochDay(today.toEpochDay()),
                max = MochiDate.ofEpochDay(today.plusYears(2).toEpochDay()),
                format = { d -> if (custom) LocalDate.ofEpochDay(d.epochDay).format(ChipDate) else "Date" },
                colors = if (custom) {
                    MochiDateFieldDefaults.colors(container = cs.primary, content = cs.onPrimary, activeContent = cs.onPrimary)
                } else {
                    MochiDateFieldDefaults.colors()
                },
                modifier = Modifier.semantics { contentDescription = "Pick a date" },
            )
            // v0.15.0: "Time" opens Mochi's time wheels straight away; nothing is set until Set is tapped.
            TimeChip(minute = minute, onMinute = onMinute)
            if (minute != null) {
                MochiIconButton(
                    onClick = { onMinute(null) },
                    size = 30.dp,
                    modifier = Modifier.semantics { contentDescription = "Remove time" },
                ) { SFIcon(SFIcons.Xmark, size = 13.dp, tint = cs.onSurfaceVariant) }
            }
        }
    }
}

/**
 * v0.15.0: the time chip. A Mochi popover button (the same pill and grow-into-panel motion as the Date field) whose
 * panel holds Mochi's time wheels on a DRAFT time: the next round hour when no time is set yet (see [defaultMinute]),
 * else the current time. Set = keep it; Cancel or a tap outside = nothing changes (an unset task stays without a
 * time). With a time set the chip shows it in the accent (bell + "6:00 PM"); tapping it reopens the wheels, and both
 * the panel's Remove and the x beside the chip clear it.
 */
@Composable
private fun TimeChip(minute: Int?, onMinute: (Int?) -> Unit) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    var open by remember { mutableStateOf(false) }
    var draft by remember { mutableIntStateOf(minute ?: defaultMinute()) }
    val set = minute != null
    val format = MochiDateFieldDefaults.timeFormatter()
    val label = if (minute != null) format(MochiTime(minute / 60, minute % 60)) else "Time"
    val container = if (set) cs.primary else ui.feice.mochi.theme.MochiDefaults.fill().compositeOver(ui.feice.mochi.theme.MochiDefaults.groupedContainer().copy(alpha = 1f))
    val content = if (set) cs.onPrimary else cs.onSurface
    ui.feice.mochi.basic.MochiPopoverButton(
        expanded = open,
        onExpandedChange = {
            // Each opening starts from the saved time, or a fresh suggestion.
            if (it && !open) draft = minute ?: defaultMinute()
            open = it
        },
        width = 280.dp,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
        colors = ui.feice.mochi.basic.MochiDropdownDefaults.dropdownColors(buttonColor = container, buttonContentColor = content),
        behavior = ui.feice.mochi.basic.MochiDropdownDefaults.behavior(align = ui.feice.mochi.basic.MochiAlign.End),
        buttonPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        buttonMinHeight = 34.dp,
        modifier = Modifier.semantics { contentDescription = if (set) "Time $label, change" else "Add a time" },
        popover = {
            ui.feice.mochi.picker.MochiTimePicker(
                time = MochiTime(draft / 60, draft % 60),
                onTimeChange = { t -> draft = t.hour * 60 + t.minute },
                modifier = Modifier.fillMaxWidth(),
                minuteInterval = 5,
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ui.feice.mochi.basic.MochiButton(
                    onClick = {
                        if (set) onMinute(null)
                        open = false
                    },
                    modifier = Modifier.weight(1f),
                    style = MochiButtonStyle.Tonal,
                ) {
                    Text(
                        if (set) "Remove" else "Cancel",
                        style = styles.body.emphasized(),
                        color = if (set) ui.feice.mochi.ios.LocalIosPalette.current.red else cs.primary,
                        maxLines = 1,
                    )
                }
                ui.feice.mochi.basic.MochiButton(
                    onClick = {
                        onMinute(draft)
                        open = false
                    },
                    modifier = Modifier.weight(1f),
                    style = MochiButtonStyle.Filled,
                ) {
                    Text("Set", style = styles.body.emphasized(), color = cs.onPrimary, maxLines = 1)
                }
            }
        },
    ) {
        SFIcon(if (set) SFIcons.BellFill else SFIcons.Clock, tint = content, size = 16.dp)
        Spacer(Modifier.width(6.dp))
        Text(label, style = styles.body, color = content, maxLines = 1)
    }
}

/** A Reminders-style field row: an empty round check (dimmer for subtasks), then a borderless text field. */
@Composable
private fun SheetField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    indent: Boolean,
    focusRequester: FocusRequester,
    imeAction: ImeAction,
    onReturn: () -> Unit,
) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(start = MochiListDefaults.RowPadding + if (indent) 30.dp else 0.dp, end = MochiListDefaults.RowPadding)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundCheck(checked = false, size = if (indent) 20.dp else 22.dp)
        Spacer(Modifier.width(12.dp))
        BasicTextField(
            value = value,
            onValueChange = { v ->
                // Enter on any keyboard (hardware or a keyboard that ignores the IME action) saves instead of a newline.
                if (v.contains('\n')) {
                    onValueChange(v.replace("\n", ""))
                    onReturn()
                } else {
                    onValueChange(v)
                }
            },
            modifier = Modifier.weight(1f).focusRequester(focusRequester),
            textStyle = styles.body.copy(color = cs.onSurface),
            cursorBrush = SolidColor(cs.primary),
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = imeAction),
            keyboardActions = KeyboardActions(onDone = { onReturn() }, onNext = { onReturn() }),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) {
                        Text(placeholder, style = styles.body, color = cs.onSurfaceVariant, maxLines = 1)
                    }
                    inner()
                }
            },
        )
    }
}
