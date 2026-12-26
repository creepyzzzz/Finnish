package com.finnish.app.ui.today

import ui.feice.mochi.theme.feedback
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.finnish.app.ui.components.NeetListCard
import com.finnish.app.ui.components.RoundCheck
import com.finnish.app.ui.icons.SFIcon
import com.finnish.app.ui.icons.SFIcons
import com.finnish.app.ui.theme.LocalSettings
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.min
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
    space: SheetSpace? = null,
    /** v0.21.0: a new task starts on this day (the day sheet's "New Task"); null = today. */
    presetDay: Long? = null,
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
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // v0.16.0: the inline picker that takes the keyboard's place (None = the keyboard's turn).
    var picker by remember { mutableStateOf(SheetPicker.None) }
    var timeDraft by remember { mutableIntStateOf(defaultMinute()) }
    // v0.20.0: the drop (Drop.kt): the title field's place and the typed words, measured once at Return.
    val drop = com.finnish.app.ui.components.LocalDrop.current
    val titleCoords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 4)
    val bodyStyle = MochiTheme.textStyles.body

    /** Picker out; [refocus] = the keyboard comes back on the title so typing carries on. */
    fun closePicker(refocus: Boolean) {
        picker = SheetPicker.None
        if (refocus) {
            runCatching { titleFocus.requestFocus() }
            keyboard?.show()
        }
    }

    /** Picker in, keyboard out: the picker opens in the space the keyboard leaves (see [PickerDock]). */
    fun openPicker(p: SheetPicker) {
        if (picker == p) {
            closePicker(refocus = true)
            return
        }
        if (picker == SheetPicker.None) space?.captureKeyboard()
        if (p == SheetPicker.Time) timeDraft = minute ?: defaultMinute()
        picker = p
        focusManager.clearFocus()
        keyboard?.hide()
    }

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
            !com.finnish.app.notify.Reminders.notificationsAllowed(context)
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
        // v0.20.0: the typed words drop into their day's tile; the field is cleared below in the same frame.
        val kind = drop?.launch(
            day.toEpochDay(),
            runCatching { measurer.measure(title.trimEnd(), bodyStyle.copy(color = cs.onSurface), maxLines = 1, softWrap = false) }.getOrNull(),
            titleCoords[0],
        ) ?: com.finnish.app.ui.components.DropKind.None
        onAdd(clean, drafts.map { it.text.trim() }.filter { it.isNotEmpty() }, day, minute)
        // The flight brings its own sounds (pinch-off, then the landing); otherwise the save sound as before.
        if (kind != com.finnish.app.ui.components.DropKind.Flight) feedback.perform(ui.feice.mochi.sound.MochiSoundCue.Settle)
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
            } else if (presetDay != null) {
                day = LocalDate.ofEpochDay(presetDay)
                minute = null
            }
            delay(200)
            runCatching { titleFocus.requestFocus() }
        } else {
            picker = SheetPicker.None
            focusManager.clearFocus()
            delay(400)
            reset()
        }
    }
    // Back closes an open picker first (and brings the keyboard back), then the sheet.
    BackHandler(enabled = open && picker != SheetPicker.None) { closePicker(refocus = true) }

    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 14.dp)) {
    Column(
        Modifier
            .fillMaxWidth()
            .weight(1f, fill = false)
            .verticalScroll(rememberScrollState()),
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
                    onPlaced = { titleCoords[0] = it },
                    // Tapping the title while a picker is open: picker away, keyboard up (focus brings it).
                    onFocused = { if (picker != SheetPicker.None) closePicker(refocus = false) },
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
                                onFocused = { if (picker != SheetPicker.None) closePicker(refocus = false) },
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
                    picker = picker,
                    // Quick chips only set the day: the keyboard (or an open picker) stays as it is.
                    onDay = { day = it },
                    onMinute = ::setTime,
                    onOpenPicker = ::openPicker,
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
        // v0.16.0: the date / time picker, inline at the bottom of the sheet where the keyboard was.
        PickerDock(picker = picker, space = space) { p ->
            when (p) {
                SheetPicker.Date -> com.finnish.app.ui.components.CalendarWithFeedback(
                    selection = ui.feice.mochi.picker.MochiDateSelection.Single(MochiDate.ofEpochDay(day.toEpochDay())),
                    onSelectionChange = { sel ->
                        val d = (sel as? ui.feice.mochi.picker.MochiDateSelection.Single)?.date ?: return@CalendarWithFeedback
                        day = LocalDate.ofEpochDay(d.epochDay)
                        // Let the selection circle land, then hand back to the keyboard.
                        scope.launch {
                            delay(220)
                            if (picker == SheetPicker.Date) closePicker(refocus = true)
                        }
                    },
                    min = MochiDate.ofEpochDay(today.toEpochDay()),
                    max = MochiDate.ofEpochDay(today.plusYears(2).toEpochDay()),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                )
                SheetPicker.Time -> TimeWheels(
                    draft = timeDraft,
                    set = minute != null,
                    onDraft = { timeDraft = it },
                    onCancel = {
                        if (minute != null) setTime(null)
                        closePicker(refocus = true)
                    },
                    onSet = {
                        setTime(timeDraft)
                        closePicker(refocus = true)
                    },
                )
                SheetPicker.None -> Unit
            }
        }
    }
}

/** v0.16.0: which inline picker holds the keyboard's place. */
internal enum class SheetPicker { None, Date, Time }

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
    picker: SheetPicker,
    onDay: (LocalDate) -> Unit,
    onMinute: (Int?) -> Unit,
    onOpenPicker: (SheetPicker) -> Unit,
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
                MochiChip(label = q.label, selected = d == day, onClick = com.finnish.app.ui.components.chipClick { onDay(d) })
            }
            // v0.16.0: any other date = the month calendar, inline where the keyboard was (no popover under the IME).
            MochiChip(
                label = if (custom) day.format(ChipDate) else "Date",
                selected = custom,
                onClick = com.finnish.app.ui.components.chipClick { onOpenPicker(SheetPicker.Date) },
                leadingIcon = { SFIcon(SFIcons.Calendar, size = 16.dp) },
                modifier = Modifier.semantics { contentDescription = if (custom) "Date ${day.format(ChipDate)}, change" else "Pick a date" },
            )
            // "Time" opens the wheels inline the same way; nothing is set until Set is tapped.
            val timeLabel = MochiDateFieldDefaults.timeFormatter()
            val label = minute?.let { timeLabel(MochiTime(it / 60, it % 60)) } ?: "Time"
            MochiChip(
                label = label,
                selected = minute != null,
                onClick = com.finnish.app.ui.components.chipClick { onOpenPicker(SheetPicker.Time) },
                leadingIcon = { SFIcon(if (minute != null) SFIcons.BellFill else SFIcons.Clock, size = 16.dp) },
                modifier = Modifier.semantics { contentDescription = if (minute != null) "Time $label, change" else "Add a time" },
            )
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

/** v0.16.0: the time wheels in the dock (5-minute steps) on a draft, with Cancel / Remove and Set. */
@Composable
private fun TimeWheels(draft: Int, set: Boolean, onDraft: (Int) -> Unit, onCancel: () -> Unit, onSet: () -> Unit) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp)) {
        com.finnish.app.ui.components.TimePickerWithFeedback(
            time = MochiTime(draft / 60, draft % 60),
            onTimeChange = { t -> onDraft(t.hour * 60 + t.minute) },
            modifier = Modifier.fillMaxWidth(),
            minuteInterval = 5,
        )
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ui.feice.mochi.basic.MochiButton(onClick = onCancel, modifier = Modifier.weight(1f), style = MochiButtonStyle.Tonal) {
                Text(
                    if (set) "Remove" else "Cancel",
                    style = styles.body.emphasized(),
                    color = if (set) ui.feice.mochi.ios.LocalIosPalette.current.red else cs.primary,
                    maxLines = 1,
                )
            }
            ui.feice.mochi.basic.MochiButton(onClick = onSet, modifier = Modifier.weight(1f), style = MochiButtonStyle.Filled) {
                Text("Set", style = styles.body.emphasized(), color = cs.onPrimary, maxLines = 1)
            }
        }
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
    onFocused: () -> Unit = {},
    onPlaced: ((androidx.compose.ui.layout.LayoutCoordinates) -> Unit)? = null,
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
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusRequester)
                .onFocusChanged { if (it.isFocused) onFocused() }
                .then(if (onPlaced != null) Modifier.onGloballyPositioned(onPlaced) else Modifier),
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

/**
 * v0.16.0: how much of the screen the keyboard takes below the sheet's resting place (window px), written by
 * GooeyAddSheet's layout every frame the IME inset moves, read by [PickerDock] in layout only.
 */
@androidx.compose.runtime.Stable
internal class SheetSpace {
    /** The keyboard's share right now: 0 with the keyboard down, its full share with it up. */
    var gap by androidx.compose.runtime.mutableFloatStateOf(0f)

    /** [gap] at the moment a picker took over from the keyboard (0 when the keyboard was already down). */
    var captured = 0f
        private set

    fun captureKeyboard() {
        captured = gap
    }
}

/**
 * v0.16.0: the inline date / time picker at the bottom of the sheet, sharing one space with the keyboard the way
 * iOS swaps a keyboard for an input view. Its height is driven by two things at once:
 * - the keyboard's own animation: as the keyboard goes down by d, the dock grows by d (and the reverse when the
 *   keyboard comes back), so the sheet's top edge does not move while they trade places;
 * - a spring ([open]) for whatever the picker needs beyond the keyboard's share (the sheet grows up by that) and for
 *   the case with no keyboard to trade with.
 * Visible height = (P - K) * open + (K - gap), clamped to 0..P, where P = the picker's height and K = the keyboard's
 * share when the picker opened. Layout phase only; the content is clipped and revealed from the top, fading in.
 * Switching Date <-> Time keeps the dock open and springs between the two heights (AnimatedContent size).
 */
@Composable
internal fun PickerDock(
    picker: SheetPicker,
    space: SheetSpace?,
    content: @Composable (SheetPicker) -> Unit,
) {
    val reduce = ui.feice.mochi.anim.mochiReduceMotion()
    val speed = LocalSettings.current.speed.factor
    val open = remember { androidx.compose.animation.core.Animatable(0f) }
    val last = remember { arrayOf(SheetPicker.None) }
    if (picker != SheetPicker.None) last[0] = picker
    val showing = if (picker != SheetPicker.None) picker else last[0]
    val wanted = picker != SheetPicker.None
    LaunchedEffect(wanted, reduce) {
        val goal = if (wanted) 1f else 0f
        if (reduce) {
            open.snapTo(goal)
        } else {
            // Close a touch quicker than open; both critically damped so the sheet edge never bounces.
            open.animateTo(
                goal,
                spring(dampingRatio = 1f, stiffness = (if (wanted) 420f else 520f) * speed * speed, visibilityThreshold = 0.001f),
            )
        }
    }
    val mounted by remember { androidx.compose.runtime.derivedStateOf { open.value > 0f } }
    if (!wanted && !mounted) return
    androidx.compose.ui.layout.Layout(
        content = {
            Box(
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val o = open.value
                        alpha = ((o - 0.1f) / 0.6f).coerceIn(0f, 1f)
                    },
            ) {
                androidx.compose.animation.AnimatedContent(
                    targetState = showing,
                    transitionSpec = {
                        (
                            androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180, delayMillis = 60)) togetherWith
                                androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120))
                            ) using androidx.compose.animation.SizeTransform(clip = false) { _, _ ->
                            spring(dampingRatio = 1f, stiffness = 420f * speed * speed, visibilityThreshold = IntSize(1, 1))
                        }
                    },
                    label = "picker",
                ) { p -> content(p) }
            }
        },
        modifier = Modifier.fillMaxWidth().clipToBounds(),
    ) { ms, c ->
        val p = ms.first().measure(c.copy(minHeight = 0))
        val full = p.height.toFloat()
        val k = space?.captured ?: 0f
        val gap = space?.gap ?: 0f
        val o = open.value
        val traded = (full - k) * o + (k - gap)
        val visible = when {
            !wanted && o <= 0.001f -> 0f
            // Closing: never taller than the spring allows, so it also shrinks if the keyboard does not come back.
            !wanted -> min(traded, full * o)
            else -> traded
        }.coerceIn(0f, full)
        layout(p.width, visible.toInt()) { p.place(0, 0) }
    }
}
