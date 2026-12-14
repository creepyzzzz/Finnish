package com.basharat.neet.ui.syllabus

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.size
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import ui.feice.mochi.shape.MochiCapsule
import com.basharat.neet.ui.components.LiquidProgressBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.basharat.neet.data.Subject
import com.basharat.neet.ui.common.Routes
import com.basharat.neet.ui.common.syllabusViewModel
import com.basharat.neet.ui.components.RoundCheck
import com.basharat.neet.ui.components.RowHighlight
import com.basharat.neet.ui.icons.SFIcon
import com.basharat.neet.ui.icons.SFIcons
import com.basharat.neet.ui.theme.AppType
import com.basharat.neet.ui.theme.LocalPageVeil
import com.basharat.neet.ui.theme.subjectColor
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiIconDropdown
import ui.feice.mochi.basic.MochiDropdownDefaults
import ui.feice.mochi.basic.MochiItem
import ui.feice.mochi.basic.MochiOpenMode
import ui.feice.mochi.basic.MochiTrigger
import ui.feice.mochi.basic.MochiPressStyle
import ui.feice.mochi.basic.MochiItemLayout
import ui.feice.mochi.basic.MochiAlign
import androidx.compose.runtime.ReadOnlyComposable
import com.basharat.neet.data.settings.MenuStyle
import com.basharat.neet.data.settings.MenuTrigger
import com.basharat.neet.ui.TabReselect
import com.basharat.neet.ui.components.ProvideBarBlur
import com.basharat.neet.ui.components.barBlur
import com.basharat.neet.ui.theme.LocalSettings
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.basic.rememberMochiSheetState
import ui.feice.mochi.effect.content.MochiBlurText
import ui.feice.mochi.effect.content.MochiCounterText
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.haptic.MochiFeedbackKind
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiListSectionHeader
import ui.feice.mochi.list.LocalMochiListItemSpacing
import ui.feice.mochi.effect.mask.mochiScrollFadeMask
import com.basharat.neet.ui.components.neetListSection
import ui.feice.mochi.list.rows
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.navigation.MochiNavigator
import ui.feice.mochi.navigation.MochiTitleBarDefaults
import ui.feice.mochi.navigation.mochiNavSource
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiTheme

private val SubjectNames = Subject.entries.map { it.title }.toImmutableList()

private const val GridHeaderKey = "grid-header"

/*
 * Syllabus tab: a real grid per subject. Rows = chapters in the student's study order, columns = that
 * subject's own progress columns. The chapter-name column stays put; all tick columns scroll sideways together
 * (one ScrollState per subject for the header, every row and the pinned header).
 * Main job: tick cells fast and see where you stand. Focal point: the grid, under a minimal "12 / 168" readout.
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
    val columns = ui?.columns ?: persistentListOf()
    val listState = rememberLazyListState()
    val hScroll = remember(subject) { ScrollState(0) }
    var menu by remember { mutableStateOf(false) }
    val columnsSheet = rememberMochiSheetState()
    val menuItems = remember(subject) {
        persistentListOf(
            MochiItem("Reorder chapters", icon = { tint -> SFIcon(SFIcons.ArrowUpArrowDown, tint = tint, size = 20.dp) }, onClick = { nav.push(Routes.order(subject)) }),
            MochiItem("Edit columns", icon = { tint -> SFIcon(SFIcons.Columns, tint = tint, size = 20.dp) }, onClick = { columnsSheet.show() }),
        )
    }
    val settings = LocalSettings.current
    // Width of the tick strip, measured once on the in-list header (changes only with the screen width / font).
    var stripPx by remember { mutableIntStateOf(0) }
    val minCellPx = with(LocalDensity.current) { MinCell.toPx() }
    val strip = remember(hScroll, columns.size, stripPx, minCellPx) {
        Strip(hScroll, scrolls = stripPx > 0 && columns.size * minCellPx > stripPx)
    }
    val tick = settings.gridCell.tick.dp
    val explain: (String) -> Unit = remember(toast) { { name -> toast.show(title = name, feedback = MochiFeedbackKind.None) } }

    SyllabusCelebrations(vm, toast)

    // Pin the column header under the top bar once the in-list header scrolls up to it. Read from the list's
    // layout info in a derivedStateOf: scrolling only recomposes when the answer flips.
    val density = LocalDensity.current
    val pinTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + MochiTitleBarDefaults.Height
    val pinTopPx = with(density) { pinTop.toPx() }
    val pinned by remember(listState, pinTopPx) {
        derivedStateOf {
            val info = listState.layoutInfo
            val visible = info.visibleItemsInfo
            val header = visible.firstOrNull { it.key == GridHeaderKey }
            when {
                header != null -> header.offset + header.size / 2 < pinTopPx + info.viewportStartOffset
                visible.isEmpty() -> false
                // Header gone and nothing above it on screen (picker, summary): we are below it.
                else -> visible.none { it.key == "picker" || it.key == "summary" }
            }
        }
    }

    TabReselect { listState.animateScrollToItem(0) }
    Box(Modifier.fillMaxSize()) {
        ProvideBarBlur(extraBand = PinnedHeight) {
        MochiLazyLargeTitleScaffold(
            title = "Syllabus",
            listState = listState,
            background = LocalPageVeil.current,
            actions = {
                // Mochi's own iOS 26 menu (its "Select list" demo): the ··· morphs into the menu on a spring, and
                // pressing it and sliding onto an option selects it on release.
                MochiIconDropdown(
                    expanded = menu,
                    onExpandedChange = { menu = it },
                    items = menuItems,
                    onItemClick = {},
                    modifier = Modifier.semantics { contentDescription = "Edit order or columns" },
                    behavior = MochiDropdownDefaults.behavior(
                        openMode = if (settings.menuStyle == MenuStyle.Wrap) MochiOpenMode.Cover else MochiOpenMode.Detach,
                        trigger = if (settings.menuTrigger == MenuTrigger.Press) MochiTrigger.Press else MochiTrigger.LongPress,
                        pressStyle = MochiPressStyle.Grow,
                        itemLayout = MochiItemLayout.Ios,
                        align = MochiAlign.End,
                    ),
                    size = 44.dp,
                ) { SFIcon(SFIcons.Ellipsis) }
            },
        ) {
            item(key = "picker", contentType = "picker") {
                MochiSegmentedControl(
                    selectedIndex = selected,
                    onSelect = onSelect,
                    items = SubjectNames,
                    modifier = Modifier.fillMaxWidth().barBlur(),
                )
            }
            item(key = "summary", contentType = "summary") { Box(Modifier.barBlur()) { SubjectSummary(subject = subject, ui = ui, percent = settings.syllabusPercent, fish = settings.progressFish) } }
            if (ui != null && columns.isNotEmpty()) {
                // The first class heading ("Class 11") comes first, then the column labels right above the ticks they
                // name (v0.5.0 put the labels above the heading, which read as labels for the heading).
                val firstHeading = ui.groups.firstOrNull()?.takeIf { settings.classHeaders }?.let { "Class ${it.classLevel}" }
                item(key = GridHeaderKey, contentType = "grid-header") {
                    // Sit the labels right on top of the card: drawn one list gap lower than laid out.
                    val gap = LocalMochiListItemSpacing.current
                    Column(Modifier.barBlur().graphicsLayer { translationY = (gap - 2.dp).toPx().coerceAtLeast(0f) }) {
                        if (firstHeading != null) MochiListSectionHeader(firstHeading)
                        GridHeader(columns = columns, strip = strip, onStripWidth = { if (it != stripPx) stripPx = it }, onExplain = explain)
                    }
                }
                ui.groups.forEachIndexed { gi, group ->
                    chapterSection(group = group, columns = columns, strip = strip, tick = tick, nav = nav, vm = vm, headers = settings.classHeaders && gi > 0)
                }
                item(key = "grid-footer", contentType = "footer") {
                    Text(
                        text = if (ui.customOrder) "In your batch order. Change it from ··· at the top." else "NCERT order. Set your batch order from ··· at the top.",
                        style = MochiTheme.textStyles.footnote,
                        color = MochiTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        modifier = Modifier.padding(horizontal = MochiListDefaults.TextRowPadding).barBlur(),
                    )
                }
            }
        }
        }

        if (ui != null && columns.isNotEmpty()) {
            PinnedHeader(
                visible = pinned,
                columns = columns,
                strip = strip,
                onExplain = explain,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = pinTop),
            )
        }
    }

    ColumnsSheet(state = columnsSheet, subject = subject, columns = columns, vm = vm, toast = toast)
}

private fun LazyListScope.chapterSection(
    group: ChapterGroupUi,
    columns: ImmutableList<ColumnUi>,
    strip: Strip,
    tick: Dp,
    nav: MochiNavigator,
    vm: SyllabusViewModel,
    headers: Boolean,
) {
    val last = group.rows.lastIndex
    neetListSection(group.key, header = if (headers) "Class ${group.classLevel}" else null) {
        rows(group.rows.withIndex().toList(), key = { it.value.id }, contentType = { "chapter" }) { (index, row) ->
            Box(Modifier.barBlur()) { GridRow(
                row = row,
                columns = columns,
                strip = strip,
                tick = tick,
                first = index == 0,
                last = index == last,
                onOpen = { nav.push(Routes.chapter(row.id), from = Routes.chapterSource(row.id)) },
                onToggle = { column, done -> vm.setCell(row, column, done) },
            ) }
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
                icon = { tint -> SFIcon(SFIcons.CheckmarkSeal, tint = tint) },
                feedback = MochiFeedbackKind.None,
            )
        }
    }
}

/**
 * Readout for the selected subject: "12 / 168" in light Display figures, "4 of 28 chapters", and the liquid
 * progress bar (subject colour, fish) underneath. No card, no ring.
 */
@Composable
private fun SubjectSummary(subject: Subject, ui: SubjectUi?, percent: Boolean, fish: Boolean) {
    val color = subjectColor(subject)
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    Column(Modifier.fillMaxWidth().padding(top = 2.dp, start = 4.dp, end = 4.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            MochiCounterText(
                value = (ui?.steps ?: 0).toLong(),
                style = AppType.numeral(30.sp, FontWeight.Light),
                color = cs.onSurface,
            )
            Text(
                text = " / ${ui?.totalSteps ?: 0}",
                style = AppType.numeral(22.sp, FontWeight.Light),
                color = cs.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(bottom = 3.dp),
            )
            Spacer(Modifier.width(12.dp))
            Spacer(Modifier.weight(1f))
            MochiBlurText(
                text = if (ui == null) " " else "${ui.chaptersDone} of ${ui.chapters.size} chapters" + if (percent) " · ${(ui.progress * 100).toInt()}%" else "",
                style = styles.subhead,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                minFontScale = 0.8f,
                modifier = Modifier.padding(bottom = 5.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        LiquidProgressBar(
            progress = ui?.progress,
            color = color,
            key = subject,
            label = "${subject.title} progress",
            fish = fish,
        )
    }
}

/**
 * The syllabus row layout (v0.5.0): the chapter name runs the full card width on top (number, name up to two
 * balanced lines, never hyphenated, "3/6" on the right) and the subject's ticks sit in one row underneath, under
 * the name. At the owner's large display size a phone is ~350 dp wide, so a name column plus six 44 dp cells side by
 * side cannot fit (v0.4.0 squeezed names into 3 hyphenated lines and cut the 4th circle). Stacked, all six ticks
 * fit with no sideways scrolling; only a subject with many custom columns (cells would get under [MinCell]) falls
 * back to one shared horizontal scroll with edge fades and whole cells.
 */
private val MinCell = 40.dp
private val ScrollCell = 44.dp
private val StripEnd = 8.dp

/** Space before the ticks = the row's start padding + the chapter number, so ticks line up under the name. */
@Composable
@ReadOnlyComposable
private fun tickInset(): Dp = MochiListDefaults.RowPadding + numberWidth()

@Composable
@ReadOnlyComposable
private fun numberWidth(): Dp = with(LocalDensity.current) { (13.sp * 2.2f).toDp() }

private val Tabular = "tnum"

/** Short single-line column label ("NCERT read" -> "NCERT", "Revision 1" -> "Rev 1"); the full name is a long-press away. */
internal fun shortColumnLabel(name: String): String {
    val n = name.trim()
    val lower = n.lowercase()
    Regex("^(revision|rev\\.?|revise)\\s*(\\d+)$").find(lower)?.let { return "Rev ${it.groupValues[2]}" }
    return when (lower) {
        "ncert read", "ncert", "read", "ncert reading" -> "NCERT"
        "pyqs", "pyq", "past papers" -> "PYQ"
        "mock test", "mock tests", "mock" -> "Mock"
        else -> when {
            n.length <= 6 -> n
            n.substringBefore(' ').length in 2..6 -> n.substringBefore(' ')
            else -> n.take(5) + "…"
        }
    }
}

/** Header strip geometry shared by the in-list header, the pinned header and every row. */
@Immutable
private class Strip(val scroll: ScrollState, val scrolls: Boolean)

/** Column labels above the ticks (unboxed). Long-press a label for its full name. */
@Composable
private fun GridHeader(columns: ImmutableList<ColumnUi>, strip: Strip, onStripWidth: (Int) -> Unit, onExplain: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 2.dp, start = tickInset(), end = StripEnd)) {
        Box(Modifier.weight(1f).onSizeChanged { onStripWidth(it.width) }) {
            ColumnLabels(columns, strip, onExplain)
        }
    }
}

@Composable
private fun ColumnLabels(columns: ImmutableList<ColumnUi>, strip: Strip, onExplain: (String) -> Unit) {
    val cs = MochiTheme.colorScheme
    val style = MochiTheme.textStyles.footnote.copy(
        textAlign = TextAlign.Center,
        fontWeight = FontWeight.Medium,
        hyphens = Hyphens.None,
        fontFeatureSettings = Tabular,
    )
    @Composable
    fun Label(c: ColumnUi, m: Modifier) {
        Text(
            text = shortColumnLabel(c.name),
            style = style,
            color = cs.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            minFontScale = 0.72f,
            overflow = TextOverflow.Clip,
            modifier = m
                .pointerInput(c.name) { detectTapGestures(onLongPress = { onExplain(c.name) }, onTap = { onExplain(c.name) }) }
                .semantics { contentDescription = c.name }
                .padding(horizontal = 1.dp, vertical = 4.dp),
        )
    }
    if (strip.scrolls) {
        Box(Modifier.fillMaxWidth().mochiScrollFadeMask(strip.scroll, FadeExtent, vertical = false)) {
            Row(Modifier.horizontalScroll(strip.scroll)) { columns.forEach { Label(it, Modifier.width(ScrollCell)) } }
        }
    } else {
        Row(Modifier.fillMaxWidth()) { columns.forEach { Label(it, Modifier.weight(1f)) } }
    }
}

/**
 * The column labels pinned under the top bar while the chapters scroll (v0.6.0 redesign): no card, no dot. They sit
 * on the progressive blur (the band is extended by [PinnedHeight] on this page) under a light veil that fades out, with the labels at
 * exactly the x of the tick columns (same start inset, same end padding, same equal cells or the same shared scroll).
 * It fades and drops in on a spring and leaves composition when hidden.
 */
@Composable
private fun PinnedHeader(
    visible: Boolean,
    columns: ImmutableList<ColumnUi>,
    strip: Strip,
    onExplain: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduce = mochiReduceMotion()
    val shown by animateFloatAsState(
        if (visible) 1f else 0f,
        if (reduce) snap() else spring(dampingRatio = 1f, stiffness = 700f),
        label = "pinned",
    )
    if (shown <= 0.001f && !visible) return
    val veil = LocalPageVeil.current
    Box(
        modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = shown
                translationY = (1f - shown) * -6.dp.toPx()
            }
            .drawBehind {
                // The rows under it are already blurred (the Syllabus blur band reaches this far); a light veil of the
                // page colour that thins out downward keeps the labels legible and ends without an edge.
                drawRect(
                    Brush.verticalGradient(
                        0f to veil.copy(alpha = 0.3f),
                        0.3f to veil.copy(alpha = 0.86f),
                        0.72f to veil.copy(alpha = 0.86f),
                        1f to veil.copy(alpha = 0f),
                    ),
                )
            }
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = tickInset(), end = StripEnd)) {
            Box(Modifier.weight(1f)) { ColumnLabels(columns, strip, onExplain) }
        }
    }
}

/**
 * One chapter: number, name (two lines max, balanced, never hyphenated) and "3/6" on top, the ticks underneath.
 * Tapping the name opens the chapter page, which grows out of this row; pressing lights the WHOLE row.
 */
@Composable
private fun GridRow(
    row: ChapterRowUi,
    columns: ImmutableList<ColumnUi>,
    strip: Strip,
    tick: Dp,
    first: Boolean,
    last: Boolean,
    onOpen: () -> Unit,
    onToggle: (Int, Boolean) -> Unit,
) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    val color = subjectColor(row.subject)
    val card = MochiListDefaults.colors().container
    val highlight = MochiListDefaults.colors().highlight
    val press = remember { MutableInteractionSource() }
    Column(
        Modifier
            .fillMaxWidth()
            .mochiNavSource(
                key = Routes.chapterSource(row.id),
                cornerRadius = if (first || last) com.basharat.neet.ui.components.cardCorner() else 0.dp,
                color = MochiDefaults.groupedContainer(),
            )
            .indication(press, remember(highlight) { RowHighlight(highlight) }),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 36.dp)
                .clickable(
                    interactionSource = press,
                    indication = null,
                    onClickLabel = "Open chapter",
                    onClick = onOpen,
                )
                .padding(start = MochiListDefaults.RowPadding, end = MochiListDefaults.RowPadding, top = (LocalSettings.current.rows.vPad + 2).dp),
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                text = row.number.toString(),
                style = AppType.rounded(13.sp).copy(fontFeatureSettings = Tabular),
                color = cs.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.width(numberWidth()).padding(top = 2.dp),
            )
            Text(
                text = row.title,
                style = styles.body.copy(hyphens = Hyphens.None, lineBreak = LineBreak.Heading),
                color = cs.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "${row.doneCount}/${row.columnCount}",
                style = AppType.rounded(13.sp).copy(fontFeatureSettings = Tabular),
                color = if (row.complete) color else cs.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Box(Modifier.fillMaxWidth().padding(start = tickInset(), end = StripEnd, bottom = (LocalSettings.current.rows.vPad / 2).dp)) {
            if (strip.scrolls) {
                Box(Modifier.fillMaxWidth().mochiScrollFadeMask(strip.scroll, FadeExtent, vertical = false)) {
                    Row(Modifier.horizontalScroll(strip.scroll), verticalAlignment = Alignment.CenterVertically) {
                        columns.forEachIndexed { i, c ->
                            StageCircle(row.isDone(i), color, "${c.name}, ${row.title}", { onToggle(i, it) }, Modifier.width(ScrollCell), tick)
                        }
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    columns.forEachIndexed { i, c ->
                        StageCircle(row.isDone(i), color, "${c.name}, ${row.title}", { onToggle(i, it) }, Modifier.weight(1f), tick)
                    }
                }
            }
        }
    }
}

/** Mochi's scroll fade mask on the tick strips (a real alpha mask, so it works on cards, the page and the blur). */
private val FadeExtent = 20.dp

/** How far the pinned labels reach below the top bar (the Syllabus blur band is extended by this). */
private val PinnedHeight = 40.dp

/** A 44 dp touch target around a small (24-28 dp, "Tick size" setting) Reminders-style round check. */
@Composable
internal fun StageCircle(
    checked: Boolean,
    color: Color,
    label: String,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
) {
    val feedback = MochiTheme.feedback
    Box(
        modifier = modifier
            .height(44.dp)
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
        RoundCheck(checked = checked, color = color, size = size)
    }
}
