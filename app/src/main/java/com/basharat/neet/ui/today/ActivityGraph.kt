package com.basharat.neet.ui.today

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basharat.neet.ui.icons.SFIcon
import com.basharat.neet.ui.icons.SFIcons
import com.basharat.neet.ui.theme.AppType
import com.basharat.neet.ui.theme.LocalAppColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.floor
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.basic.Text
import ui.feice.mochi.effect.content.MochiBlurText
import ui.feice.mochi.effect.content.MochiCounterText
import ui.feice.mochi.ios.LocalIosPalette
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.emphasized
import com.basharat.neet.ui.theme.LocalSettings
import com.basharat.neet.data.settings.WeekStart

private val CellGap = 4.dp
private val TargetCell = 13.dp
private val DayFormat = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault())

/** The graph's first entrance runs once per process; switching tabs or scrolling it back in does not replay it. */
private var entrancePlayed = false

/*
 * Today's progress card: a minimal "3 of 5 done" line over a compact grid of recent days (weeks as columns,
 * Monday on top), inspired by a contribution graph but drawn the Mochi way: squircle cells, one accent in four
 * soft steps, no month labels. Today's cell is an outlined squircle that fills from the bottom as tasks are ticked
 * and pulses once on every tick. Tap a day to read its count. One Canvas, draw-phase animation only.
 */
@Composable
internal fun ProgressCard(state: TodayUiState, planned: Map<Long, Int> = emptyMap(), modifier: Modifier = Modifier) {
    // v0.14.0: a tapped day (past or upcoming) opens the day sheet, grown out of the tapped tile / cell.
    val daySheet = LocalDaySheet.current
    val openDay: (Long, androidx.compose.ui.geometry.Rect, Float, DaySourceLook?) -> Unit = { day, rect, corner, look -> daySheet?.show(day, rect, corner, look) }
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    val app = LocalAppColors.current
    var selected by remember { mutableIntStateOf(-1) }
    val settings = LocalSettings.current
    val shape = com.basharat.neet.ui.components.cardShape()
    val wheel = settings.showGraph && settings.progressUi == com.basharat.neet.data.settings.ProgressUi.Wheel && state.activity.counts.isNotEmpty()
    if (wheel) {
        // v0.12.0: the date wheel sits straight on the page (no card, no summary line, no caption): the tiles' liquid
        // carries the progress. Edge to edge (the list's 16 dp side insets are bled into).
        DayWheel(
            data = remember(state.activity, state.todayEpochDay, state.fraction, state.doneUnits, state.total, planned) {
                DayWheelData(
                    firstDay = state.activity.firstDay,
                    todayIndex = (state.todayEpochDay - state.activity.firstDay).toInt().coerceAtLeast(0),
                    fractions = state.activity.fractions,
                    counts = state.activity.counts,
                    todayFraction = state.fraction,
                    todayUnits = state.doneUnits,
                    todayTotal = state.total,
                    planned = planned,
                )
            },
            modifier = modifier.bleed(16.dp).padding(vertical = 4.dp),
            showCaption = false,
            onOpenDay = openDay,
        )
        return
    }
    Column(
        modifier
            .fillMaxWidth()
            .background(MochiListDefaults.colors().container, shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        // Summary: "3 of 5 done" and the streak.
        Row(verticalAlignment = Alignment.Bottom) {
            if (state.total > 0) {
                // Subtask-weighted (v0.11.0): "1.5 of 3 done". Rolled in tenths so a half step animates too.
                MochiCounterText(
                    value = Math.round(state.doneUnits * 10f).toLong(),
                    style = AppType.numeral(34.sp, FontWeight.Light),
                    color = if (state.allDone) app.accent else cs.onSurface,
                    format = { com.basharat.neet.data.DayProgress.format(it / 10f) },
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "of ${state.total} done",
                    style = styles.body,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    minFontScale = 0.7f,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            } else {
                Text(
                    text = if (state.loaded) "Nothing planned yet" else " ",
                    style = styles.titleLarge.emphasized(),
                    color = cs.onSurface,
                    maxLines = 2,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            if (settings.showStreak) Streak(state.streak, Modifier.padding(bottom = 5.dp))
        }
        if (!settings.showGraph) return@Column
        Spacer(Modifier.height(12.dp))
        if (settings.progressUi == com.basharat.neet.data.settings.ProgressUi.Wheel && state.activity.counts.isNotEmpty()) {
            // v0.11.0 alternative: the 3D date wheel, edge to edge across the card (into its 16 dp side padding).
            DayWheel(
                data = remember(state.activity, state.todayEpochDay, state.fraction, state.doneUnits, state.total, planned) {
                    DayWheelData(
                        firstDay = state.activity.firstDay,
                        todayIndex = (state.todayEpochDay - state.activity.firstDay).toInt().coerceAtLeast(0),
                        fractions = state.activity.fractions,
                        counts = state.activity.counts,
                        todayFraction = state.fraction,
                        todayUnits = state.doneUnits,
                        todayTotal = state.total,
                        planned = planned,
                    )
                },
                modifier = Modifier.bleed(16.dp),
                onOpenDay = openDay,
            )
            return@Column
        }
        ActivityGrid(
            activity = state.activity,
            todayEpochDay = state.todayEpochDay,
            todayFraction = state.fraction,
            todayDone = Math.round(state.doneUnits * 10f),
            selected = selected,
            onSelect = { selected = if (selected == it) -1 else it },
            onOpen = openDay,
            planned = planned,
            fixedWeeks = settings.graphWeeks,
            corner = settings.cellShape.corner,
            sundayFirst = settings.weekStart == WeekStart.Sunday,
        )
        Spacer(Modifier.height(8.dp))
        val caption = activityCaption(state, selected)
        MochiBlurText(
            text = caption,
            style = styles.footnote,
            color = cs.onSurfaceVariant,
            maxLines = 2,
        )
    }
}

private fun activityCaption(state: TodayUiState, selected: Int): String {
    val a = state.activity
    if (selected in a.counts.indices) {
        val day = LocalDate.ofEpochDay(a.firstDay + selected)
        val isToday = a.firstDay + selected == state.todayEpochDay
        val label = if (isToday) "Today" else day.format(DayFormat)
        // Subtask-weighted (v0.11.0): today reads "1.5 of 3 done", other days "2.5 tasks done".
        if (isToday && state.total > 0) {
            return "$label · ${com.basharat.neet.data.DayProgress.format(state.doneUnits)} of ${state.total} done"
        }
        return "$label · ${com.basharat.neet.data.DayProgress.doneLabel(a.counts[selected])}"
    }
    return when {
        !state.loaded -> " "
        state.allDone -> "All done for today. Tap a day to see it."
        a.total <= 0f -> "Each square is a day. Finish a task to fill today."
        else -> "Tasks finished each day. Tap a day to see it."
    }
}

@Composable
private fun Streak(days: Int, modifier: Modifier = Modifier) {
    val cs = MochiTheme.colorScheme
    val orange = LocalIosPalette.current.orange
    Row(
        modifier.semantics(mergeDescendants = true) { contentDescription = "Study streak $days days" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        SFIcon(
            if (days > 0) SFIcons.FlameFill else SFIcons.Flame,
            tint = if (days > 0) orange else cs.onSurfaceVariant.copy(alpha = 0.6f),
            size = 18.dp,
        )
        MochiCounterText(
            value = days.toLong(),
            style = AppType.rounded(15.sp, FontWeight.SemiBold),
            color = if (days > 0) cs.onSurface else cs.onSurfaceVariant,
            format = { if (it == 1L) "1 day" else "$it days" },
        )
    }
}

/**
 * The grid itself. Columns are weeks (oldest left), rows Monday..Sunday; as many weeks as fit at ~15 dp a cell.
 * Days after today in the current week are left out.
 */
@Composable
private fun ActivityGrid(
    activity: ActivityUi,
    todayEpochDay: Long,
    todayFraction: Float,
    todayDone: Int,
    selected: Int,
    onSelect: (Int) -> Unit,
    onOpen: (Long, androidx.compose.ui.geometry.Rect, Float, DaySourceLook?) -> Unit,
    planned: Map<Long, Int>,
    fixedWeeks: Int,
    corner: Float,
    sundayFirst: Boolean,
) {
    val app = LocalAppColors.current
    val ink = MochiTheme.colorScheme.onSurface
    val reduce = mochiReduceMotion()
    val daySheet = LocalDaySheet.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth
        val fit = floor((width + CellGap) / (TargetCell + CellGap)).toInt().coerceIn(8, ActivityDays / 7)
        val weeks = if (fixedWeeks > 0) fixedWeeks.coerceIn(8, ActivityDays / 7) else fit
        val cell: Dp = (width - CellGap * (weeks - 1)) / weeks
        val height = cell * 7 + CellGap * 6

        // Entrance: a soft diagonal wave, once per process.
        val appear = remember { Animatable(if (entrancePlayed || reduce) 1f else 0f) }
        LaunchedEffect(Unit) {
            if (appear.value < 1f) {
                entrancePlayed = true
                appear.animateTo(1f, tween(900, easing = LinearOutSlowInEasing))
            }
        }
        // Today's fill follows the ticks on a spring; a pulse ring goes out on each new tick.
        val fill by animateFloatAsState(
            todayFraction,
            if (reduce) snap() else spring(dampingRatio = 0.8f, stiffness = 260f),
            label = "todayFill",
        )
        val pulse = remember { Animatable(1f) }
        val lastDone = remember { intArrayOf(todayDone) }
        LaunchedEffect(todayDone) {
            if (todayDone > lastDone[0] && !reduce) {
                pulse.snapTo(0f)
                pulse.animateTo(1f, tween(720, easing = FastOutSlowInEasing))
            }
            lastDone[0] = todayDone
        }

        // Index of each drawn cell in activity.counts, laid out week by week.
        val todayIndex = (todayEpochDay - activity.firstDay).toInt()
        val todayDow = if (activity.counts.isEmpty()) 0 else LocalDate.ofEpochDay(todayEpochDay).dayOfWeek.value.let { if (sundayFirst) it % 7 else it - 1 } // first row = 0
        val counts by rememberUpdatedState(activity.counts)
        val sel by rememberUpdatedState(selected)
        val path = remember { Path() }
        val coords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
        val plan by rememberUpdatedState(planned)
        val open by rememberUpdatedState(onOpen)
        val lastIndex = todayIndex + (6 - todayDow) // v0.14.0: the rest of this week is drawn too (upcoming days)

        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height)
                .onGloballyPositioned { coords[0] = it }
                .semantics { contentDescription = "Tasks finished each day, last $weeks weeks. Tap a day to open it." }
                .pointerInput(weeks, todayIndex, todayDow) {
                    detectTapGestures { p ->
                        val step = (cell + CellGap).toPx()
                        val col = (p.x / step).toInt().coerceIn(0, weeks - 1)
                        val row = (p.y / step).toInt().coerceIn(0, 6)
                        val index = indexOf(col, row, weeks, todayIndex, todayDow)
                        if (index in 0..lastIndex) {
                            if (index <= todayIndex) onSelect(index)
                            // v0.14.0: any day but today opens its day sheet, grown out of the cell.
                            val co = coords[0]
                            if (index != todayIndex && co != null && co.isAttached) {
                                val c = cell.toPx()
                                val tl = co.localToWindow(Offset(col * step, row * step))
                                // v0.15.0: the cell's own look, so the sheet starts as this cell (container transform).
                                val look = if (index > todayIndex) {
                                    val has = (plan[activity.firstDay + index] ?: 0) > 0
                                    DaySourceLook(
                                        base = if (has) app.accent.copy(alpha = 0.16f) else Color.Transparent,
                                        rim = ink.copy(alpha = 0.16f),
                                    )
                                } else {
                                    val n = counts.getOrElse(index) { 0f }
                                    DaySourceLook(base = app.cellEmpty, fill = app.accent.copy(alpha = cellLevel(n)), level = 1f)
                                }
                                open(activity.firstDay + index, androidx.compose.ui.geometry.Rect(tl, Size(c, c)), c * corner, look)
                            }
                        }
                    }
                },
        ) {
            val c = cell.toPx()
            val g = CellGap.toPx()
            val r = CornerRadius(c * corner)
            val a = appear.value
            val list = counts
            val hidden = daySheet?.hiddenDay
            for (col in 0 until weeks) {
                for (row in 0 until 7) {
                    val index = indexOf(col, row, weeks, todayIndex, todayDow)
                    if (hidden != null && hidden == activity.firstDay + index) continue
                    if (index in (todayIndex + 1)..lastIndex) {
                        // v0.14.0: upcoming days of this week: a hairline cell, with a quiet fill when tasks are planned.
                        val x0 = col * (c + g)
                        val y0 = row * (c + g)
                        val tf = ((a * 1.6f - (col + row * 0.5f) / (weeks + 3.5f)) / 0.6f).coerceIn(0f, 1f)
                        if (tf > 0f) {
                            val has = (plan[activity.firstDay + index] ?: 0) > 0
                            if (has) drawRoundRect(app.accent, Offset(x0, y0), Size(c, c), r, alpha = 0.16f * tf)
                            drawRoundRect(ink.copy(alpha = 0.16f), Offset(x0 + 0.5f, y0 + 0.5f), Size(c - 1f, c - 1f), r, style = Stroke(1.dp.toPx()), alpha = tf)
                        }
                        continue
                    }
                    if (index < 0 || index > todayIndex || index >= list.size) continue
                    // Entrance wave: left to right with a slight downward lag.
                    val delay = (col + row * 0.5f) / (weeks + 3.5f)
                    val t = ((a * 1.6f - delay) / 0.6f).coerceIn(0f, 1f)
                    if (t <= 0f) continue
                    val s = 0.55f + 0.45f * t
                    val x = col * (c + g)
                    val y = row * (c + g)
                    val inset = c * (1f - s) / 2f
                    val topLeft = Offset(x + inset, y + inset)
                    val size = Size(c * s, c * s)
                    val isToday = index == todayIndex
                    if (isToday) {
                        val p = pulse.value
                        val bump = if (p < 1f) 1f + 0.16f * kotlin.math.sin(p * Math.PI.toFloat()) else 1f
                        val bs = c * s * bump
                        val bi = (c - bs) / 2f
                        val tl = Offset(x + bi, y + bi)
                        val sz = Size(bs, bs)
                        drawRoundRect(app.cellEmpty, tl, sz, r, alpha = t)
                        val f = fill.coerceIn(0f, 1f)
                        if (f > 0f) {
                            path.reset()
                            path.addRoundRect(RoundRect(tl.x, tl.y, tl.x + bs, tl.y + bs, r))
                            clipPath(path) {
                                drawRect(app.accent, Offset(tl.x, tl.y + bs * (1f - f)), Size(bs, bs * f), alpha = t)
                            }
                        }
                        drawRoundRect(app.accent, tl, sz, r, style = Stroke(1.5.dp.toPx()), alpha = t)
                        if (p < 1f) {
                            val grow = c * 0.55f * p
                            drawRoundRect(
                                app.accent,
                                Offset(tl.x - grow / 2f, tl.y - grow / 2f),
                                Size(bs + grow, bs + grow),
                                CornerRadius(r.x + grow / 3f),
                                style = Stroke(1.5.dp.toPx()),
                                alpha = (1f - p) * 0.7f,
                            )
                        }
                    } else {
                        val n = list[index] // subtask-weighted since v0.11.0
                        val level = cellLevel(n)
                        drawRoundRect(app.cellEmpty, topLeft, size, r, alpha = t)
                        if (level > 0f) drawRoundRect(app.accent, topLeft, size, r, alpha = level * t)
                    }
                    if (index == sel) {
                        val o = 2.dp.toPx()
                        drawRoundRect(
                            ink.copy(alpha = 0.55f),
                            Offset(x - o, y - o),
                            Size(c + 2 * o, c + 2 * o),
                            CornerRadius(r.x + o),
                            style = Stroke(1.5.dp.toPx()),
                        )
                    }
                }
            }
        }
    }
}

/** Accent strength of a past day's cell from its (subtask-weighted) count. */
private fun cellLevel(n: Float): Float = when {
    n <= 0.05f -> 0f
    n <= 1.0f -> 0.3f
    n <= 2.0f -> 0.5f
    n <= 4.0f -> 0.72f
    else -> 0.95f
}

/** counts index of the cell at ([col], [row]): the last column is this week, row = weekday (Mon = 0). */
private fun indexOf(col: Int, row: Int, weeks: Int, todayIndex: Int, todayDow: Int): Int {
    val weeksBack = weeks - 1 - col
    return todayIndex - todayDow - weeksBack * 7 + row
}

/** Widens a child by [by] on both sides (into its parent's padding), so the date wheel runs to the card edges. */
private fun Modifier.bleed(by: Dp): Modifier = this.then(
    Modifier.layout { measurable, constraints ->
        val extra = (by * 2).roundToPx()
        val w = if (constraints.hasBoundedWidth) constraints.maxWidth + extra else constraints.maxWidth
        val p = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
        layout(constraints.maxWidth, p.height) { p.place(-by.roundToPx(), 0) }
    },
)
