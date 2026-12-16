package com.basharat.neet.ui.today

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.basharat.neet.ui.components.NeetListCard
import com.basharat.neet.ui.components.RoundCheck
import com.basharat.neet.ui.icons.SFIcon
import com.basharat.neet.ui.icons.SFIcons
import com.basharat.neet.ui.theme.LocalSettings
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiIconDropdown
import ui.feice.mochi.basic.MochiItem
import ui.feice.mochi.basic.Text
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiListSectionHeader
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.emphasized
import kotlin.math.max
import kotlin.math.min

/**
 * v0.14.0: which day the day sheet shows, and where it grows from (the tapped wheel tile or grid cell, window px).
 * [progress] drives the morph and the page blur behind it (NeetApp reads it in the draw phase only).
 */
@Stable
class DaySheetState {
    var day by mutableStateOf<Long?>(null)
        private set
    var open by mutableStateOf(false)
        private set
    var source: Rect = Rect.Zero
        private set
    var sourceCorner = 0f
        private set
    /** 0 = closed .. 1 = open (the morph); also the blur behind it. */
    var progress by mutableFloatStateOf(0f)
        internal set

    fun show(day: Long, from: Rect, corner: Float) {
        this.day = day
        source = from
        sourceCorner = corner
        open = true
    }

    fun hide() {
        open = false
    }
}

val LocalDaySheet = staticCompositionLocalOf<DaySheetState?> { null }

private val LongDate = DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault())
private val Weekday = DateTimeFormatter.ofPattern("EEEE", Locale.getDefault())

/*
 * The day sheet (v0.14.0). Tapping a past or upcoming day in the date wheel or the day grid grows this sheet out of
 * the tapped tile: the tile's rounded rect springs (position, size and corner on three springs, like the gooey +
 * sheet) into a bottom sheet that floats 8 dp off the screen edges with the Settings > Shapes sheet corner, while the
 * page behind it blurs (Android 12+, RenderEffect on the nav host) and dims. The day's tasks are listed with their
 * subtasks, Not done first, then Done; each can be ticked. Unfinished ones move to Today or Tomorrow, one at a time
 * (a Mochi menu on the row) or all at once (two buttons). Upcoming days show what is planned. Close = x, scrim tap,
 * back, or drag down; everything runs backwards into the tile. Reduce motion = no morph (snap), no blur animation.
 */
@Composable
fun DaySheet(state: DaySheetState, vm: TodayViewModel) {
    val reduce = mochiReduceMotion()
    val settings = LocalSettings.current
    val speed = settings.speed.factor
    val density = LocalDensity.current
    val grow = remember { Animatable(0f) }
    val corner = remember { Animatable(0f) }
    val drag = remember { Animatable(0f) }
    var composed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    if (state.open) composed = true
    val feedback = MochiTheme.feedback

    LaunchedEffect(state.open) {
        if (state.open) {
            drag.snapTo(0f)
            feedback.perform(ui.feice.mochi.sound.MochiSoundCue.Rise, scale = 0.7f)
        } else if (composed) {
            feedback.perform(ui.feice.mochi.sound.MochiSoundCue.Settle, scale = 0.6f)
        }
        val target = if (state.open) 1f else 0f
        coroutineScope {
            launch {
                if (reduce) grow.snapTo(target) else grow.animateTo(
                    target,
                    if (state.open) spring(0.8f, 300f * speed * speed, 0.001f) else spring(1f, 420f * speed * speed, 0.001f),
                )
            }
            launch {
                if (reduce) corner.snapTo(target) else corner.animateTo(target, spring(0.9f, 240f * speed * speed, 0.001f))
            }
            if (!state.open) launch { drag.animateTo(0f, spring(1f, 500f)) }
        }
        if (!state.open) composed = false
    }
    // The page blur follows the morph (draw phase only in NeetApp).
    LaunchedEffect(grow) {
        androidx.compose.runtime.snapshotFlow { grow.value }.collect { state.progress = it.coerceIn(0f, 1f) }
    }
    BackHandler(enabled = state.open) { state.hide() }
    if (!composed) return

    val day = state.day ?: return
    val tasks by remember(day) { vm.day(day) }.collectAsState(initial = persistentListOf())
    val dark = MochiTheme.colorScheme.isDark
    val sheetColor = MochiDefaults.groupedBackground()
    val margin = with(density) { 8.dp.toPx() }
    val radius = with(density) { settings.sheetRadius.dp.toPx() }
    val status = WindowInsets.statusBars
    val nav = WindowInsets.navigationBars
    val geo = remember { DayGeo() }
    val clip = remember { Path() }

    fun rect(): Rect {
        val a = state.source
        val t = geo.target
        if (t == Rect.Zero) return t
        if (a == Rect.Zero) return t
        val p = grow.value
        val d = drag.value
        return Rect(
            androidx.compose.ui.util.lerp(a.left, t.left, p),
            androidx.compose.ui.util.lerp(a.top, t.top, p) + d,
            androidx.compose.ui.util.lerp(a.right, t.right, p),
            androidx.compose.ui.util.lerp(a.bottom, t.bottom, p) + d,
        )
    }

    fun rectRadius(r: Rect): Float = min(androidx.compose.ui.util.lerp(state.sourceCorner, radius, corner.value.coerceIn(0f, 1f)), min(r.width, r.height) / 2f)

    Box(Modifier.fillMaxSize()) {
        // Scrim: dims with the morph (the blur itself is on the page, see NeetApp); a tap closes.
        Canvas(
            Modifier
                .fillMaxSize()
                .clickable(remember { MutableInteractionSource() }, indication = null, enabled = state.open) { state.hide() },
        ) {
            val p = grow.value.coerceIn(0f, 1f)
            if (p > 0f) drawRect(Color.Black, alpha = (if (dark) 0.38f else 0.16f) * p)
        }
        val dragState = rememberDraggableState { delta -> scope.launch { drag.snapTo(max(0f, drag.value + delta)) } }
        Layout(
            content = {
                Box(
                    Modifier
                        .drawWithContent {
                            val b = rect()
                            val t = geo.target
                            if (t == Rect.Zero) return@drawWithContent
                            val local = b.translate(-t.left, -t.top)
                            clip.reset()
                            clip.addRoundRect(RoundRect(local, CornerRadius(rectRadius(b))))
                            val alpha = smoothStep(0.3f, 0.85f, grow.value)
                            clipPath(clip) {
                                drawRect(sheetColor)
                                if (alpha > 0.001f) {
                                    // The content keeps its final layout and slides with the sheet's top edge.
                                    translate(local.left, local.top) { this@drawWithContent.drawContent() }
                                    if (alpha < 0.999f) drawRect(sheetColor, alpha = 1f - alpha)
                                }
                            }
                        }
                        .draggable(
                            dragState,
                            Orientation.Vertical,
                            enabled = state.open,
                            onDragStopped = { v ->
                                val far = drag.value > with(density) { 120.dp.toPx() }
                                if (far || v > 1400f) state.hide() else drag.animateTo(0f, spring(0.8f, 500f))
                            },
                        ),
                ) {
                    DayContent(day, tasks, vm, onClose = { state.hide() })
                }
            },
        ) { m, c ->
            val w = c.maxWidth
            val h = c.maxHeight
            val top = status.getTop(this) + with(density) { 44.dp.toPx() }
            val bottom = h - max(nav.getBottom(this).toFloat(), margin) - margin
            val sheetW = (w - margin * 2f).toInt().coerceAtLeast(0)
            val maxH = (bottom - top).toInt().coerceAtLeast(0)
            val p = m.first().measure(Constraints(minWidth = sheetW, maxWidth = sheetW, minHeight = 0, maxHeight = maxH))
            val topY = bottom - p.height
            geo.target = Rect(margin, topY, margin + p.width, bottom)
            layout(w, h) { p.place(margin.toInt(), topY.toInt()) }
        }
    }
}

private class DayGeo {
    var target by mutableStateOf(Rect.Zero)
}

private fun smoothStep(e0: Float, e1: Float, x: Float): Float {
    val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

@Composable
private fun DayContent(day: Long, tasks: ImmutableList<TaskUi>, vm: TodayViewModel, onClose: () -> Unit) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    val today = remember(day) { vm.today() }
    val date = remember(day) { LocalDate.ofEpochDay(day) }
    val future = date.isAfter(today)
    val open = tasks.filter { !it.done }
    val done = tasks.filter { it.done }
    val units = tasks.sumOf { t -> (if (t.done) 1.0 else if (t.isList) t.subtasksDone.toDouble() / t.subtasks.size else 0.0) }.toFloat()
    val subtitle = when {
        tasks.isEmpty() -> if (future) "Nothing planned yet" else "No tasks on this day"
        future -> if (tasks.size == 1) "1 task planned" else "${tasks.size} tasks planned"
        else -> "${com.basharat.neet.data.DayProgress.format(units)} of ${tasks.size} done"
    }
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 14.dp),
    ) {
        // Grabber, then the date as the title.
        Box(Modifier.fillMaxWidth().padding(bottom = 6.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(width = 36.dp, height = 5.dp)) {
                drawRoundRect(cs.onSurfaceVariant.copy(alpha = 0.3f), cornerRadius = CornerRadius(size.height / 2f))
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    dayLabel(date, today).let { if (it == "Yesterday" || it == "Tomorrow") it else date.format(Weekday) },
                    style = styles.titleLarge.emphasized(),
                    color = cs.onSurface,
                    maxLines = 1,
                )
                Text("${date.format(LongDate)} · $subtitle", style = styles.subhead, color = cs.onSurfaceVariant, maxLines = 2)
            }
            MochiBarIconButton(onClick = onClose, modifier = Modifier.semantics { contentDescription = "Close" }) {
                SFIcon(SFIcons.Xmark, size = 18.dp)
            }
        }
        if (tasks.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                Text(
                    if (future) "Plan something with + and pick this day." else "Nothing was planned.",
                    style = styles.subhead,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                )
            }
        }
        if (open.isNotEmpty()) {
            MochiListSectionHeader(if (future) "Planned" else "Not done")
            NeetListCard {
                open.forEach { t -> DayTaskRows(t, day, today, vm) }
            }
        }
        if (done.isNotEmpty()) {
            MochiListSectionHeader("Done")
            NeetListCard {
                done.forEach { t -> DayTaskRows(t, day, today, vm) }
            }
        }
        // Move every unfinished task at once (past days; an upcoming day can pull its plan forward one by one).
        if (open.isNotEmpty() && !future) {
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MochiButton(
                    onClick = { vm.moveTo(open.map { it.id }, today) },
                    modifier = Modifier.weight(1f),
                    style = MochiButtonStyle.Filled,
                ) {
                    SFIcon(SFIcons.ArrowTurnDownRight, size = 17.dp, tint = cs.onPrimary)
                    Spacer(Modifier.width(6.dp))
                    Text(if (open.size == 1) "Move to Today" else "Move all to Today", style = styles.body.emphasized(), color = cs.onPrimary, maxLines = 1)
                }
                MochiButton(
                    onClick = { vm.moveTo(open.map { it.id }, today.plusDays(1)) },
                    style = MochiButtonStyle.Tonal,
                ) {
                    Text("Tomorrow", style = styles.body.emphasized(), color = cs.primary, maxLines = 1)
                }
            }
        }
    }
}

/** One task in the day sheet (tap the circle or the row = tick), its time, a move menu, then its subtasks. */
@Composable
private fun DayTaskRows(task: TaskUi, day: Long, today: LocalDate, vm: TodayViewModel) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    var menu by remember { mutableStateOf(false) }
    val feedback = MochiTheme.feedback
    val tomorrow = today.plusDays(1)
    val targets = buildList {
        if (day != today.toEpochDay()) add("Today" to today)
        if (day != tomorrow.toEpochDay()) add("Tomorrow" to tomorrow)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(remember { MutableInteractionSource() }, indication = null) {
                feedback.toggle(!task.done)
                vm.setDoneQuiet(task.id, !task.done)
            }
            .padding(start = MochiListDefaults.RowPadding, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundCheck(checked = task.done, size = 22.dp)
        Spacer(Modifier.width(MochiListDefaults.LeadingGap))
        Column(Modifier.weight(1f)) {
            Text(task.title, style = styles.body, color = if (task.done) cs.onSurfaceVariant else cs.onSurface, maxLines = 3)
            val meta = buildString {
                task.minute?.let { append(timeLabel(it)) }
                if (task.isList) {
                    if (isNotEmpty()) append(" · ")
                    append("${task.subtasksDone}/${task.subtasks.size}")
                }
            }
            if (meta.isNotEmpty()) Text(meta, style = styles.footnote, color = cs.onSurfaceVariant, maxLines = 1)
        }
        if (!task.done && targets.isNotEmpty()) {
            // Mochi's menu: move this one to Today or Tomorrow.
            MochiIconDropdown(
                expanded = menu,
                onExpandedChange = { menu = it },
                items = kotlinx.collections.immutable.persistentListOf(
                    *targets.map { (label, d) ->
                        MochiItem(
                            "Move to $label",
                            icon = { t -> SFIcon(if (label == "Today") SFIcons.ArrowTurnDownRight else SFIcons.Sunrise, tint = t, size = 18.dp) },
                            onClick = { vm.moveTo(listOf(task.id), d) },
                        )
                    }.toTypedArray(),
                ),
                onItemClick = { menu = false },
                modifier = Modifier.semantics { contentDescription = "Move ${task.title}" },
            ) {
                SFIcon(SFIcons.ArrowTurnDownRight, tint = cs.primary, size = 18.dp)
            }
        }
    }
    task.subtasks.forEach { sub ->
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clickable(remember { MutableInteractionSource() }, indication = null) {
                    feedback.toggle(!sub.done)
                    vm.setDoneQuiet(sub.id, !sub.done)
                }
                .padding(start = MochiListDefaults.RowPadding + 34.dp, end = MochiListDefaults.RowPadding, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundCheck(checked = sub.done, size = 18.dp, color = cs.primary)
            Spacer(Modifier.width(10.dp))
            Text(sub.title, style = styles.subhead, color = if (sub.done) cs.onSurfaceVariant else cs.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
