package com.basharat.neet.ui.syllabus

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.basharat.neet.data.Subject
import com.basharat.neet.ui.common.Routes
import com.basharat.neet.ui.common.syllabusViewModel
import com.basharat.neet.ui.theme.LocalPageVeil
import com.basharat.neet.ui.theme.subjectColor
import kotlin.math.roundToInt
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiCheckbox
import ui.feice.mochi.basic.MochiCheckboxDefaults
import ui.feice.mochi.basic.MochiConfirmationDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiProgressBar
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.basic.rememberMochiSheetState
import ui.feice.mochi.effect.content.MochiBlurText
import ui.feice.mochi.effect.content.MochiCounterText
import ui.feice.mochi.effect.content.mochiBounce
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.haptic.MochiFeedbackKind
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.list.rows
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.navigation.MochiNavigator
import ui.feice.mochi.navigation.MochiTitleBarDefaults
import ui.feice.mochi.navigation.mochiNavSource
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.emphasized

/** Share of the row width the pinned chapter-name column takes. Header, rows and pinned header use the same. */
internal const val NameColumnFraction = 0.42f

/** Width of one tick column. 52 dp keeps a 44 dp touch target with breathing room at large display size. */
internal val CellWidth = 52.dp

/** End padding inside the scrolling cell strip, so the last column isn't flush with the card edge. */
private val StripEndPadding = 6.dp

private val SubjectNames = Subject.entries.map { it.title }.toImmutableList()

private const val GridHeaderKey = "grid-header"

/*
 * Syllabus tab: a real grid per subject. Rows = chapters in the student's study order, columns = his own
 * progress columns. The chapter-name column stays put; all tick columns scroll sideways together
 * (one shared ScrollState for the header, every row and the pinned header).
 * Main job: tick cells fast and see where you stand. Focal point: the subject percentage, then the grid.
 */
@Composable
fun SyllabusScreen(
    nav: MochiNavigator,
    toast: MochiToastState,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val vm = syllabusViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val subject = Subject.entries[selected]
    val ui = state.subject(subject)
    val columns = state.columns
    val listState = rememberLazyListState()
    val hScroll = rememberScrollState()
    var menu by rememberSaveable { mutableStateOf(false) }
    val columnsSheet = rememberMochiSheetState()

    SyllabusCelebrations(vm, toast)

    // Pin the column header under the top bar once the in-list header scrolls up to it.
    val density = LocalDensity.current
    val pinTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + MochiTitleBarDefaults.Height
    val pinTopPx = with(density) { pinTop.toPx() }
    var headerTop by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    val pinned = headerTop < pinTopPx

    Box(Modifier.fillMaxSize()) {
        MochiLazyLargeTitleScaffold(
            title = "Syllabus",
            listState = listState,
            background = LocalPageVeil.current,
            actions = {
                MochiBarIconButton(
                    onClick = { menu = true },
                    modifier = Modifier.semantics { contentDescription = "Edit order or columns" },
                    navId = "syllabus.more",
                    contentKey = "ellipsis",
                ) { MochiLucideIcon("ellipsis") }
            },
        ) {
            item(key = "picker", contentType = "picker") {
                MochiSegmentedControl(
                    selectedIndex = selected,
                    onSelect = onSelect,
                    items = SubjectNames,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item(key = "summary", contentType = "summary") {
                SubjectSummary(
                    subject = subject,
                    ui = ui,
                    columns = columns.size,
                    overallPercent = (state.progress * 100).roundToInt(),
                )
            }
            if (ui != null && columns.isNotEmpty()) {
                item(key = GridHeaderKey, contentType = "grid-header") {
                    GridHeader(
                        columns = columns,
                        scroll = hScroll,
                        modifier = Modifier.onGloballyPositioned { headerTop = it.positionInRoot().y },
                    )
                }
                ui.groups.forEach { group ->
                    chapterSection(group = group, columns = columns, scroll = hScroll, nav = nav, vm = vm)
                }
                item(key = "grid-footer", contentType = "footer") {
                    Text(
                        text = if (ui.customOrder) "In your batch order. Change it from ··· at the top." else "NCERT order. Set your batch order from ··· at the top.",
                        style = MochiTheme.textStyles.footnote,
                        color = MochiTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        modifier = Modifier.padding(horizontal = MochiListDefaults.TextRowPadding),
                    )
                }
            }
        }

        if (pinned && ui != null && columns.isNotEmpty()) {
            PinnedHeader(
                subject = subject,
                percent = (ui.progress * 100).roundToInt(),
                columns = columns,
                scroll = hScroll,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = pinTop + 4.dp, start = 16.dp, end = 16.dp),
            )
        }
    }

    MochiConfirmationDialog(
        visible = menu,
        onDismissRequest = { menu = false },
        title = "Syllabus",
        actions = persistentListOf(
            MochiDialogAction("Reorder ${subject.title} chapters") { nav.push(Routes.order(subject)) },
            MochiDialogAction("Edit columns") { columnsSheet.show() },
            MochiDialogAction("Cancel", MochiDialogActionRole.Cancel),
        ),
    )

    ColumnsSheet(state = columnsSheet, columns = columns, vm = vm, toast = toast)
}

private fun LazyListScope.chapterSection(
    group: ChapterGroupUi,
    columns: ImmutableList<ColumnUi>,
    scroll: ScrollState,
    nav: MochiNavigator,
    vm: SyllabusViewModel,
) {
    val last = group.rows.lastIndex
    mochiListSection(group.key, header = "Class ${group.classLevel}") {
        rows(group.rows.withIndex().toList(), key = { it.value.id }, contentType = { "chapter" }) { (index, row) ->
            GridRow(
                row = row,
                columns = columns,
                scroll = scroll,
                first = index == 0,
                last = index == last,
                onOpen = { nav.push(Routes.chapter(row.id), from = Routes.chapterSource(row.id)) },
                onToggle = { column, done -> vm.setCell(row, column, done) },
            )
        }
    }
}

/** Toasts and one success haptic when a tick finishes a chapter, a subject, or the whole syllabus. */
@Composable
internal fun SyllabusCelebrations(vm: SyllabusViewModel, toast: MochiToastState) {
    val haptic = MochiTheme.haptic
    val currentToast by rememberUpdatedState(toast)
    LaunchedEffect(vm) {
        vm.eventFlow.collect { e ->
            haptic.success()
            val (title, subtitle) = when (e) {
                is SyllabusEvent.ChapterComplete -> e.title to "All ${e.columns} columns done"
                is SyllabusEvent.SubjectComplete -> "${e.subject.title} complete" to "Every chapter, every column"
                is SyllabusEvent.SyllabusComplete -> "Syllabus complete" to "All ${e.chapters} chapters, every column"
            }
            currentToast.show(
                title = title,
                subtitle = subtitle,
                icon = { tint -> MochiLucideIcon("circle-check", tint = tint) },
                feedback = MochiFeedbackKind.None,
            )
        }
    }
}

/** Unboxed readout for the selected subject: big rolling percentage, bar, and counts. */
@Composable
private fun SubjectSummary(subject: Subject, ui: SubjectUi?, columns: Int, overallPercent: Int) {
    val color = subjectColor(subject)
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    val pct = ((ui?.progress ?: 0f) * 100).roundToInt()
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            MochiCounterText(
                value = pct.toLong(),
                style = styles.displaySmall.emphasized(),
                color = cs.onSurface,
                format = { "$it%" },
            )
            Spacer(Modifier.width(10.dp))
            MochiBlurText(
                text = subject.title,
                style = styles.body,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        MochiProgressBar(progress = ui?.progress ?: 0f, color = color, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        MochiBlurText(
            text = if (ui == null) " " else "${ui.chaptersDone} of ${ui.chapters.size} chapters done · $columns columns each",
            style = styles.footnote,
            color = cs.onSurfaceVariant,
            maxLines = 2,
        )
        Text(
            text = "Whole syllabus $overallPercent%",
            style = styles.footnote,
            color = cs.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Column names above the grid (unboxed). Same geometry as a row: name column, then the shared scroll strip. */
@Composable
private fun GridHeader(columns: ImmutableList<ColumnUi>, scroll: ScrollState, modifier: Modifier = Modifier) {
    val cs = MochiTheme.colorScheme
    Row(modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.Bottom) {
        Text(
            text = "Chapter",
            style = MochiTheme.textStyles.footnote,
            color = cs.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.fillMaxWidth(NameColumnFraction).padding(start = MochiListDefaults.RowPadding, bottom = 2.dp),
        )
        ColumnLabels(columns, scroll, Modifier.weight(1f))
    }
}

/** The column names in the shared horizontal scroll strip. */
@Composable
private fun ColumnLabels(columns: ImmutableList<ColumnUi>, scroll: ScrollState, modifier: Modifier = Modifier) {
    val cs = MochiTheme.colorScheme
    Row(modifier.horizontalScroll(scroll).padding(end = StripEndPadding), verticalAlignment = Alignment.Bottom) {
        columns.forEach { c ->
            Text(
                text = c.name,
                style = MochiTheme.textStyles.labelSmall.copy(textAlign = TextAlign.Center),
                color = cs.onSurfaceVariant,
                maxLines = 2,
                minFontScale = 0.7f,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(CellWidth).padding(horizontal = 2.dp, vertical = 2.dp),
            )
        }
    }
}

/**
 * The header pinned under the top bar while the grid scrolls: a small floating card with the subject and its
 * percentage on the left (where the chapter names are) and the column names on the right, scrolling with the grid.
 */
@Composable
private fun PinnedHeader(
    subject: Subject,
    percent: Int,
    columns: ImmutableList<ColumnUi>,
    scroll: ScrollState,
    modifier: Modifier = Modifier,
) {
    val cs = MochiTheme.colorScheme
    val card = MochiListDefaults.colors().container
    Row(
        modifier
            .fillMaxWidth()
            .graphicsLayer {
                shape = PinnedShape
                clip = true
                shadowElevation = 6.dp.toPx()
            }
            .background(card)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.fillMaxWidth(NameColumnFraction).padding(start = MochiListDefaults.RowPadding, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = subject.short,
                style = MochiTheme.textStyles.subhead.emphasized(),
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(6.dp))
            MochiCounterText(
                value = percent.toLong(),
                style = MochiTheme.textStyles.footnote,
                color = subjectColor(subject),
                format = { "$it%" },
            )
        }
        ColumnLabels(columns, scroll, Modifier.weight(1f))
    }
}

private val PinnedShape = MochiRoundedRectangle(16.dp)

/**
 * One chapter row of the grid. Left: number, title and the row percentage (tap opens the chapter page, which
 * grows out of this row). Right: one tick cell per column in the shared horizontal scroll strip.
 */
@Composable
private fun GridRow(
    row: ChapterRowUi,
    columns: ImmutableList<ColumnUi>,
    scroll: ScrollState,
    first: Boolean,
    last: Boolean,
    onOpen: () -> Unit,
    onToggle: (Int, Boolean) -> Unit,
) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    val color = subjectColor(row.subject)
    val card = MochiListDefaults.colors().container
    Row(
        Modifier
            .fillMaxWidth()
            .mochiNavSource(
                key = Routes.chapterSource(row.id),
                cornerRadius = if (first || last) MochiListDefaults.SectionCorner else 0.dp,
                color = MochiDefaults.groupedContainer(),
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(NameColumnFraction)
                .heightIn(min = 60.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "Open chapter",
                    onClick = onOpen,
                )
                .padding(start = MochiListDefaults.RowPadding, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Row {
                Text(
                    text = row.number.toString(),
                    style = styles.footnote,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.widthIn(min = 18.dp).padding(top = 1.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = row.title,
                    style = styles.subhead,
                    color = cs.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.mochiBounce(trigger = if (row.complete) row.id else null),
                )
            }
            Spacer(Modifier.height(2.dp))
            MochiCounterText(
                value = row.percent.toLong(),
                style = styles.labelSmall,
                color = if (row.complete) color else cs.onSurfaceVariant,
                format = { "$it%" },
                modifier = Modifier.padding(start = 22.dp),
            )
        }
        Box(
            Modifier
                .weight(1f)
                .edgeFades(scroll, card),
        ) {
            Row(
                Modifier.horizontalScroll(scroll).padding(end = StripEndPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                columns.forEachIndexed { i, c ->
                    StageCircle(
                        checked = row.isDone(i),
                        color = color,
                        label = "${c.name}, ${row.title}",
                        onToggle = { onToggle(i, it) },
                        modifier = Modifier.width(CellWidth),
                    )
                }
            }
        }
    }
}

/**
 * Soft fades in the card colour at the strip's edges while there is more to scroll that way, plus a hairline
 * between the pinned names and the strip once it has scrolled. Draw-only; reads the scroll in the draw phase.
 */
private fun Modifier.edgeFades(scroll: ScrollState, card: Color, width: Dp = 18.dp): Modifier = drawWithContent {
    drawContent()
    val w = width.toPx()
    if (scroll.value < scroll.maxValue) {
        drawRect(
            brush = Brush.horizontalGradient(listOf(card.copy(alpha = 0f), card), startX = size.width - w, endX = size.width),
            topLeft = Offset(size.width - w, 0f),
            size = Size(w, size.height),
        )
    }
    if (scroll.value > 0) {
        drawRect(
            brush = Brush.horizontalGradient(listOf(card, card.copy(alpha = 0f)), startX = 0f, endX = w),
            size = Size(w, size.height),
        )
    }
}

/** A 44 dp touch target around a 24 dp Mochi check circle. Haptic on tap, squash on press, bounce on change. */
@Composable
internal fun StageCircle(
    checked: Boolean,
    color: Color,
    label: String,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val feedback = MochiTheme.feedback
    Box(
        modifier = modifier
            .height(48.dp)
            .mochiPressDeform()
            .toggleable(
                value = checked,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Checkbox,
                onValueChange = { next ->
                    feedback.toggle(next)
                    onToggle(next)
                },
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        MochiCheckbox(
            checked = checked,
            onCheckedChange = null,
            colors = MochiCheckboxDefaults.colors(checked = color),
            modifier = Modifier.mochiBounce(trigger = checked, depth = 0.12f),
        )
    }
}
