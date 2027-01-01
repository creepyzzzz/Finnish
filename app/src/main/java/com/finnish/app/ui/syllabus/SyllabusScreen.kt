package com.finnish.app.ui.syllabus

import com.finnish.app.ui.components.show
import ui.feice.mochi.theme.haptic
import ui.feice.mochi.theme.feedback
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import com.finnish.app.ui.components.LiquidProgressBar
import com.finnish.app.ui.components.FishSwitchCue
import ui.feice.mochi.sound.MochiSoundCue.Selection as SwitchCue
import com.finnish.app.ui.components.onScreen
import com.finnish.app.ui.components.stillWhileCalm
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
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finnish.app.data.Subject
import com.finnish.app.ui.common.Routes
import com.finnish.app.ui.common.syllabusViewModel
import com.finnish.app.ui.components.RoundCheck
import com.finnish.app.ui.components.RowHighlight
import com.finnish.app.ui.icons.SFIcon
import com.finnish.app.ui.icons.SFIcons
import com.finnish.app.ui.theme.AppType
import com.finnish.app.ui.theme.LocalPageVeil
import com.finnish.app.ui.theme.ownProgressiveBlur
import com.finnish.app.ui.theme.subjectColor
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
import com.finnish.app.data.settings.MenuStyle
import com.finnish.app.data.settings.MenuTrigger
import com.finnish.app.ui.TabReselect
import com.finnish.app.ui.components.ProvideBarBlur
import com.finnish.app.ui.components.barBlur
import com.finnish.app.ui.theme.LocalSettings
import com.finnish.app.ui.guide.guideTarget
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiChipDefaults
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
import ui.feice.mochi.effect.scroll.mochiScrollIndicator
import ui.feice.mochi.navigation.LocalMochiBottomBarInset
import com.finnish.app.ui.components.neetListSection
import ui.feice.mochi.list.rows
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.navigation.MochiNavigator
import ui.feice.mochi.navigation.MochiTitleBarDefaults
import ui.feice.mochi.navigation.mochiNavSource
import ui.feice.mochi.navigation.mochiNavSharedElement
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.effect.glass.mochiBackdropSource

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
    val inkContext = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.remember(inkContext) { InkStore.load(inkContext); 0 }
    val state by vm.state.collectAsStateWithLifecycle()
    val subject = Subject.entries[selected]
    val ui = state.subject(subject)
    val columns = ui?.columns ?: persistentListOf()
    val listState = rememberLazyListState()
    val hScroll = remember(subject) { ScrollState(0) }
    var menu by remember { mutableStateOf(false) }
    val columnsSheet = rememberMochiSheetState()
    // v0.21.0: chapters can be added (and renamed / deleted on Edit Chapters or the chapter page).
    val chapterSheet = rememberMochiSheetState()
    val menuItems = remember(subject) {
        persistentListOf(
            MochiItem("Add Chapter", icon = { tint -> SFIcon(SFIcons.Plus, tint = tint, size = 20.dp) }, onClick = { chapterSheet.show() }),
            MochiItem("Edit Chapters", icon = { tint -> SFIcon(SFIcons.ArrowUpArrowDown, tint = tint, size = 20.dp) }, onClick = { nav.push(Routes.order(subject)) }),
            MochiItem("Edit Columns", icon = { tint -> SFIcon(SFIcons.Columns, tint = tint, size = 20.dp) }, onClick = { columnsSheet.show() }),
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
    val explain: (String) -> Unit = remember(toast) {
        { name ->
            com.finnish.app.ui.guide.GuideBus.fire(com.finnish.app.ui.guide.Signal.LabelHeld)
            toast.show(title = name, feedback = MochiFeedbackKind.None)
        }
    }
    val guide = com.finnish.app.ui.guide.LocalGuide.current
    // The guide and tips wait while the ··· menu or the Edit columns sheet is up (v0.9.0).
    com.finnish.app.ui.guide.GuideBlocker("syllabusMenu", menu)
    com.finnish.app.ui.guide.GuideBlocker("columnsSheet", columnsSheet.isVisible)
    com.finnish.app.ui.guide.GuideBlocker("chapterSheet", chapterSheet.isVisible)
    // v0.44.4: the pond holds still while the ··· menu or a sheet is over the page (see PageCalm).
    com.finnish.app.ui.components.CalmWhile(menu || columnsSheet.onScreen() || chapterSheet.onScreen())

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

    // The pinned labels' show animation and measured height feed the top-bar blur, so the blur reaches under them
    // only while they are shown (v0.7.0; v0.6.0 always extended it by a fixed 40 dp).
    val reduce = mochiReduceMotion()
    val pinShown = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(pinned, reduce) {
        if (reduce) pinShown.snapTo(if (pinned) 1f else 0f) else pinShown.animateTo(if (pinned) 1f else 0f, spring(dampingRatio = 1f, stiffness = 700f))
    }
    val pinHeight = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val blurExtra = remember(pinShown, pinHeight) {
        com.finnish.app.ui.components.BarBlurExtra(
            progress = { pinShown.value },
            heightPx = { pinHeight.floatValue },
            tail = PinnedBlurTail,
            ramp = PinnedBlurRamp,
        )
    }

    TabReselect { listState.animateScrollToItem(0) }
    // v0.9.0 test pass: the guide's Syllabus beats point at the first chapter's ticks, the fish tank and the in-list
    // column labels, so the list starts at the top while the guide runs (a list left scrolled hid every target).
    val storyOn = guide?.storyRunning == true
    LaunchedEffect(storyOn) { if (storyOn && listState.firstVisibleItemIndex + listState.firstVisibleItemScrollOffset > 0) listState.scrollToItem(0) }
    // v0.9.0: Mochi's grabbable scroll bar for the 79-row list (press and hold it, then drag), kept clear of the
    // top bar and the tab bar.
    val bottomBar = LocalMochiBottomBarInset.current
    // v0.41.0: the scroll bar's grab plays Mochi's old Rise cue (0.7.1 sends a LongPress haptic at that moment);
    // the list inside gets the normal haptics back.
    val baseHaptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val riseHaptic = com.finnish.app.ui.components.rememberRiseOnLongPress(baseHaptic)
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalHapticFeedback provides riseHaptic) {
    Box(
        Modifier
            .fillMaxSize()
            .onPlaced {
                // v0.24.0: the list's window rect, for the fish leap's clip and its preview row pick.
                val leapM = FishLeapMoment.shared
                leapM.listTop = it.positionInWindow().y
                leapM.listBottom = leapM.listTop + it.size.height
            }
            .mochiScrollIndicator(listState, insets = androidx.compose.foundation.layout.PaddingValues(top = pinTop + 4.dp, bottom = bottomBar + 4.dp)),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalHapticFeedback provides baseHaptic) {
        ProvideBarBlur(extra = blurExtra) {
        MochiLazyLargeTitleScaffold(
            title = "Syllabus",
            listState = listState,
            background = LocalPageVeil.current,
            actions = {
                // Mochi's own iOS 26 menu (its "Select list" demo): the ··· morphs into the menu on a spring, and
                // pressing it and sliding onto an option selects it on release.
                com.finnish.app.ui.components.NeetBarIconDropdown(
                    expanded = menu,
                    onExpandedChange = {
                        if (it && !menu) com.finnish.app.ui.guide.GuideBus.fire(com.finnish.app.ui.guide.Signal.MenuOpened)
                        menu = it
                    },
                    items = menuItems,
                    onItemClick = {},
                    modifier = Modifier
                        .semantics { contentDescription = "Edit chapters or columns" }
                        .guideTarget(guide, com.finnish.app.ui.guide.Targets.Menu),
                    behavior = MochiDropdownDefaults.behavior(
                        openMode = if (settings.menuStyle == MenuStyle.Wrap) MochiOpenMode.Cover else MochiOpenMode.Detach,
                        trigger = if (settings.menuTrigger == MenuTrigger.Press) MochiTrigger.Press else MochiTrigger.LongPress,
                        pressStyle = MochiPressStyle.Grow,
                        itemLayout = MochiItemLayout.Ios,
                        align = MochiAlign.End,
                    ),
                ) { SFIcon(SFIcons.Ellipsis) }
            },
        ) {
            item(key = "picker", contentType = "picker") {
                SubjectPicker(selected = selected, onSelect = onSelect, modifier = Modifier.fillMaxWidth().barBlur())
            }
            item(key = "summary", contentType = "summary") { Box(Modifier.barBlur()) { SubjectSummary(subject = subject, ui = ui, all = state, percent = settings.syllabusPercent, fish = settings.progressFish, switchFish = settings.fishSwitch, onSwipe = onSelect) } }
            if (ui != null && columns.isNotEmpty()) {
                // The first class heading ("Class 11") comes first, then the column labels right above the ticks they
                // name (v0.5.0 put the labels above the heading, which read as labels for the heading).
                val firstHeading = ui.groups.firstOrNull()?.takeIf { settings.classHeaders }?.let { "Class ${it.classLevel}" }
                item(key = GridHeaderKey, contentType = "grid-header") {
                    // Sit the labels right on top of the card: drawn one list gap lower than laid out.
                    val gap = LocalMochiListItemSpacing.current
                    Column(Modifier.barBlur().graphicsLayer { translationY = (gap - 2.dp).toPx().coerceAtLeast(0f) }) {
                        if (firstHeading != null) MochiListSectionHeader(firstHeading)
                        GridHeader(
                            columns = columns,
                            strip = strip,
                            onStripWidth = { if (it != stripPx) stripPx = it },
                            onExplain = explain,
                            modifier = Modifier.guideTarget(guide, com.finnish.app.ui.guide.Targets.Labels),
                        )
                    }
                }
                ui.groups.forEachIndexed { gi, group ->
                    chapterSection(group = group, columns = columns, strip = strip, tick = tick, nav = nav, vm = vm, headers = settings.classHeaders && gi > 0, guide = if (gi == 0) guide else null)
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

        // v0.24.0 "The fish leaps the row": the leap's overlay (over the list, under the pinned labels and the tab bar).
        val leap = FishLeapMoment.shared
        if (leap.active) {
            FishLeapOverlay(
                m = leap,
                clipTop = { leap.listTop + pinTopPx + pinShown.value * pinHeight.floatValue },
                clipBottomInset = with(density) { bottomBar.toPx() },
                dark = MochiTheme.colorScheme.isDark,
            )
        }
        LaunchedEffect(leap.homeRow) { leap.awaitHome { BadgeTravel.covered } }
        LaunchedEffect(leap.demoWanted) {
            if (!leap.demoWanted) return@LaunchedEffect
            // Wait for Syllabus to be on top (Settings pops, the tab turns), then pick the first row fully on screen.
            while (!leap.shown()) {
                if (leap.demoExpired()) { leap.startDemo(null); return@LaunchedEffect }
                kotlinx.coroutines.delay(60L)
            }
            kotlinx.coroutines.delay(420L)
            val top = leap.listTop + pinTopPx + pinShown.value * pinHeight.floatValue
            leap.startDemo(LeapDemo.pick(top, leap.listBottom - with(density) { bottomBar.toPx() }))
            LeapDemo.clear()
        }

        if (ui != null && columns.isNotEmpty()) {
            PinnedHeader(
                visible = pinned,
                shown = { pinShown.value },
                onHeight = { pinHeight.floatValue = it.toFloat() },
                barTop = pinTop,
                columns = columns,
                strip = strip,
                onExplain = explain,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = pinTop),
            )
        }
        }
    }
    }

    ColumnsSheet(state = columnsSheet, subject = subject, columns = columns, vm = vm, toast = toast)
    ui?.let { AddChapterSheet(state = chapterSheet, subject = subject, chapters = it.chapters, vm = vm, toast = toast) }
}

/**
 * v0.27.0 six subjects: full labels in one scrollable pill row (a segmented control cannot fit
 * Physics / Physical / Inorganic / Organic / Zoology / Botany at the owner's large font).
 * The selected pill is kept centred; targets are 44 dp; TalkBack hears the selected state.
 */
@Composable
private fun SubjectPicker(selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val scroll = rememberScrollState()
    val reduce = mochiReduceMotion()
    val positions = remember { FloatArray(Subject.entries.size) }
    val widths = remember { IntArray(Subject.entries.size) }
    var viewportPx by remember { mutableIntStateOf(0) }
    LaunchedEffect(selected, viewportPx, reduce) {
        if (viewportPx <= 0 || widths[selected] <= 0) return@LaunchedEffect
        val target = (positions[selected] + widths[selected] / 2f - viewportPx / 2f)
            .toInt()
            .coerceIn(0, scroll.maxValue.coerceAtLeast(0))
        if (reduce) scroll.scrollTo(target) else scroll.animateScrollTo(target, spring(dampingRatio = 1f, stiffness = 500f))
    }
    // v0.39.0: Liquid Glass style = the pills are Mochi glass (the same lens as the ••• button and tab bar), sampling
    // the page colour recorded by an empty source behind the row. Solid style keeps Mochi's flat chips.
    val glassOn = MochiTheme.materials.controlGlass != null
    val pickerBackdrop = if (glassOn) ui.feice.mochi.effect.glass.rememberMochiBackdrop() else null
    Box(
        modifier
            // v0.44.4: a still picture of the glass pills while a menu / sheet is up (see stillWhileCalm).
            .stillWhileCalm(glassOn)
            .onSizeChanged { viewportPx = it.width }
            .mochiScrollFadeMask(scroll, FadeExtent, vertical = false),
    ) {
        if (pickerBackdrop != null) Box(Modifier.matchParentSize().mochiBackdropSource(pickerBackdrop))
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(scroll)
                .selectableGroup()
                .padding(horizontal = 2.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(MochiChipDefaults.Spacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Subject.entries.forEachIndexed { index, subject ->
                Box(
                    Modifier
                        .heightIn(min = 44.dp)
                        .onPlaced {
                            positions[index] = it.positionInParent().x
                            widths[index] = it.size.width
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val subjectCol = subjectColor(subject)
                    if (glassOn) {
                        GlassSubjectPill(
                            label = subject.title,
                            selected = index == selected,
                            tint = subjectCol,
                            backdrop = pickerBackdrop,
                            onClick = { onSelect(index) },
                            modifier = Modifier.semantics(mergeDescendants = true) {
                                role = Role.Tab
                                this.selected = index == selected
                            },
                        )
                    } else MochiChip(
                        label = subject.title,
                        selected = index == selected,
                        onClick = com.finnish.app.ui.components.chipClick { onSelect(index) },
                        colors = MochiChipDefaults.colors().copy(
                            selectedContainer = subjectCol,
                            selectedContent = Color.Black,
                        ),
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .semantics(mergeDescendants = true) {
                                role = Role.Tab
                                this.selected = index == selected
                            },
                    )
                }
            }
        }
    }
}

private fun LazyListScope.chapterSection(
    group: ChapterGroupUi,
    columns: ImmutableList<ColumnUi>,
    strip: Strip,
    tick: Dp,
    nav: MochiNavigator,
    vm: SyllabusViewModel,
    headers: Boolean,
    guide: com.finnish.app.ui.guide.GuideController?,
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
                onToggle = { column, done ->
                    com.finnish.app.ui.guide.GuideBus.fire(com.finnish.app.ui.guide.Signal.CellTicked)
                    vm.setCell(row, column, done)
                },
                ticksModifier = if (index == 0 && guide != null) Modifier.guideTarget(guide, com.finnish.app.ui.guide.Targets.Ticks) else Modifier,
            ) }
        }
    }
}

/** Toasts and one success haptic when a tick finishes a chapter, a subject, or the whole syllabus. */
@Composable
internal fun SyllabusCelebrations(vm: SyllabusViewModel, toast: MochiToastState) {
    val haptic = MochiTheme.haptic
    val currentToast by rememberUpdatedState(toast)
    val currentCelebrate by rememberUpdatedState(LocalSettings.current.celebrate)
    LaunchedEffect(vm) {
        val scope = this
        vm.eventFlow.collect { e ->
            // v0.9.0: a finished subject or syllabus gets the full 100 % moment (CelebrationWatcher) instead of a toast.
            if (e !is SyllabusEvent.ChapterComplete && currentCelebrate) return@collect
            // v0.24.0: while the fish leaps the row, the landings are the feel (no heavy haptic) and the toast waits
            // for the dive (it still carries the TalkBack announcement).
            val leap = FishLeapMoment.shared
            val leaping = leap.busy()
            val wait = if (leaping) leap.toastDelayMs() else 0L
            if (!leaping && !com.finnish.app.ui.components.AppHaptics.play(com.finnish.app.ui.components.AppHaptics.Kind.Heavy)) haptic.success()
            val (title, subtitle) = when (e) {
                is SyllabusEvent.ChapterComplete -> e.title to "All ${e.columns} columns done"
                is SyllabusEvent.SubjectComplete -> "${e.subject.title} complete" to "Every chapter, every column"
                is SyllabusEvent.SyllabusComplete -> "Syllabus complete" to "All ${e.chapters} chapters, every column"
            }
            val show = {
                currentToast.show(
                    title = title,
                    subtitle = subtitle,
                    icon = { tint -> SFIcon(SFIcons.CheckmarkSeal, tint = tint) },
                    feedback = MochiFeedbackKind.None,
                )
            }
            if (wait <= 0L) show() else scope.launch { kotlinx.coroutines.delay(wait); show() }
        }
    }
}

/**
 * Readout for the selected subject: "12 / 168" in light Display figures, "4 of 28 chapters", and the liquid
 * progress bar (subject colour, fish) underneath. No card, no ring.
 */
@Composable
private fun SubjectSummary(subject: Subject, ui: SubjectUi?, all: SyllabusUiState, percent: Boolean, fish: Boolean, switchFish: Boolean = false, onSwipe: (Int) -> Unit = {}) {
    val color = subjectColor(subject)
    // v0.46.0 Fish Switch: a sideways swipe on the readout goes to the next / previous subject; the pond takes the
    // finger's velocity (FishSwitchCue) so the schools swim the same way, as fast as the flick. The bar's own drag
    // (stirring) consumes its events first, so this never fights it; vertical drags stay with the list.
    val swipeOn = switchFish && fish
    val feedback = MochiTheme.feedback
    val currentSubject by androidx.compose.runtime.rememberUpdatedState(subject)
    val currentSwipe by androidx.compose.runtime.rememberUpdatedState(onSwipe)
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val swipe = if (!swipeOn) Modifier else Modifier.pointerInput(rtl) {
        val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            tracker.resetTracking()
            tracker.addPosition(down.uptimeMillis, down.position)
            val slop = viewConfiguration.touchSlop
            var dragging = false
            var gaveUp = false
            var dx = 0f
            while (true) {
                val e = awaitPointerEvent()
                val c = e.changes.firstOrNull { it.id == down.id } ?: break
                if (!dragging && c.isConsumed) gaveUp = true
                tracker.addPosition(c.uptimeMillis, c.position)
                // Judged before the lift too: a quick flick can arrive as a down and an up with next to no moves.
                dx = c.position.x - down.position.x
                val dy = c.position.y - down.position.y
                if (!dragging && !gaveUp) {
                    if (kotlin.math.abs(dy) > slop && kotlin.math.abs(dy) > kotlin.math.abs(dx)) gaveUp = true
                    else if (kotlin.math.abs(dx) > slop) dragging = true
                }
                if (gaveUp) break
                if (dragging) c.consume()
                if (!c.pressed) break
            }
            if (!dragging) return@awaitEachGesture
            val vx = tracker.calculateVelocity().x
            val flick = kotlin.math.abs(vx) > 650.dp.toPx() && kotlin.math.abs(dx) > 20.dp.toPx() && vx * dx > 0f
            val far = kotlin.math.abs(dx) > 64.dp.toPx()
            if (!flick && !far) return@awaitEachGesture
            val towardLeft = (if (flick) vx else dx) < 0f
            val step = (if (towardLeft) 1 else -1) * (if (rtl) -1 else 1)
            val next = currentSubject.ordinal + step
            if (next !in Subject.entries.indices) return@awaitEachGesture
            FishSwitchCue.swipe(if (kotlin.math.abs(vx) > 200.dp.toPx()) vx else (if (towardLeft) -1f else 1f) * 900.dp.toPx())
            feedback.perform(SwitchCue, scale = 0.6f)
            currentSwipe(next)
        }
    }
    val guide = com.finnish.app.ui.guide.LocalGuide.current
    val celebration = com.finnish.app.ui.components.LocalCelebration.current
    val celebrate = LocalSettings.current.celebrate
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    Column(Modifier.fillMaxWidth().then(swipe).padding(top = 2.dp, start = 4.dp, end = 4.dp)) {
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
            koi = ui?.chaptersDone,
            glass = true,
            switchFish = switchFish,
            modifier = Modifier.stillWhileCalm(MochiTheme.materials.controlGlass != null).guideTarget(guide, com.finnish.app.ui.guide.Targets.Tank),
            onTap = { full ->
                com.finnish.app.ui.guide.GuideBus.fire(com.finnish.app.ui.guide.Signal.TankTapped)
                // A full bar replays its 100 % moment (the whole syllabus one when everything is done).
                if (full && ui != null && celebrate && celebration != null) {
                    val everything = all.totalSteps > 0 && all.steps == all.totalSteps
                    celebration.play(
                        if (everything) com.finnish.app.ui.components.Moment(null, all.chapterCount, all.totalSteps, replay = true)
                        else com.finnish.app.ui.components.Moment(subject, ui.chapters.size, ui.totalSteps, replay = true),
                    )
                }
            },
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
private fun GridHeader(columns: ImmutableList<ColumnUi>, strip: Strip, onStripWidth: (Int) -> Unit, onExplain: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(Modifier.fillMaxWidth().padding(top = 2.dp, start = tickInset(), end = StripEnd).then(modifier)) {
        Box(Modifier.weight(1f).onSizeChanged { onStripWidth(it.width) }) {
            ColumnLabels(columns, strip, onExplain)
        }
    }
}

@Composable
private fun ColumnLabels(columns: ImmutableList<ColumnUi>, strip: Strip, onExplain: (String) -> Unit, vibrant: Boolean = false) {
    val cs = MochiTheme.colorScheme
    val footnote = MochiTheme.textStyles.footnote
    // Pinned on the blur (v0.7.0): iOS-vibrancy-like labels, the primary label colour at high opacity and two weight
    // steps above the footnote weight (so the Font weight setting still applies). In the list: secondary, Medium.
    val weight = if (vibrant) FontWeight(((footnote.fontWeight ?: FontWeight.Normal).weight + 200).coerceAtMost(900)) else FontWeight.Medium
    val labelColor = if (vibrant) cs.onSurface.copy(alpha = if (cs.isDark) 0.92f else 0.84f) else cs.onSurfaceVariant
    val style = footnote.copy(
        textAlign = TextAlign.Center,
        fontWeight = weight,
        hyphens = Hyphens.None,
        fontFeatureSettings = Tabular,
    )
    @Composable
    fun Label(c: ColumnUi, m: Modifier) {
        Text(
            text = shortColumnLabel(c.name),
            style = style,
            color = labelColor,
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
 * The column labels pinned under the top bar while the chapters scroll: no card, no dot. v0.7.0: they are part of the
 * top bar's progressive blur. The Syllabus blur band follows this strip's show animation and measured height
 * ([BarBlurExtra]), so the same blur continues from the bar under the labels at full strength and fades out in the
 * strip's lower padding (no solid band, no seam, nothing sharp ghosting through). The veil here only continues the
 * bar's own translucent veil (the value it has at the bar's lower edge, thinning to nothing), and the labels are drawn
 * with vibrant (high-contrast, heavier) colour to stay legible on the blur. With the blur off (or Android 11 and below)
 * the bar is a solid fade, so the strip continues it with a solid page-colour veil instead.
 * Labels sit at exactly the x of the tick columns (same start inset, same end padding, same equal cells or the same
 * shared scroll). It fades and drops in on a spring and leaves composition when hidden.
 */
@Composable
private fun PinnedHeader(
    visible: Boolean,
    shown: () -> Float,
    onHeight: (Int) -> Unit,
    barTop: Dp,
    columns: ImmutableList<ColumnUi>,
    strip: Strip,
    onExplain: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (shown() <= 0.001f && !visible) return
    val veil = LocalPageVeil.current
    // Same condition as ProvideBarBlur (this strip is drawn outside it, so LocalBarBlur is not visible here).
    val blurred = LocalSettings.current.ownProgressiveBlur() && com.finnish.app.ui.theme.DebugEdgeStyle.value == null
    val dark = MochiTheme.colorScheme.isDark
    val density = LocalDensity.current
    // Alpha of Mochi's TranslucentFade veil (AppTheme: fill 0.5 light / 0.45 dark, 10 dp extent) at the bar's lower edge.
    val barEdgeVeil = remember(barTop, dark, density) {
        with(density) {
            val e = 10.dp.toPx()
            (if (dark) 0.45f else 0.5f) * e / (barTop.toPx() + e)
        }
    }
    Box(
        modifier
            .fillMaxWidth()
            .onSizeChanged { onHeight(it.height) }
            .graphicsLayer {
                val k = shown()
                alpha = k
                translationY = (1f - k) * -6.dp.toPx()
            }
            .drawBehind {
                val brush = if (blurred) {
                    Brush.verticalGradient(0f to veil.copy(alpha = barEdgeVeil), 1f to veil.copy(alpha = 0f))
                } else {
                    Brush.verticalGradient(
                        0f to veil,
                        0.62f to veil.copy(alpha = 0.92f),
                        1f to veil.copy(alpha = 0f),
                    )
                }
                drawRect(brush)
            }
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 14.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = tickInset(), end = StripEnd)) {
            Box(Modifier.weight(1f)) { ColumnLabels(columns, strip, onExplain, vibrant = true) }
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
    ticksModifier: Modifier = Modifier,
) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    val color = subjectColor(row.subject)
    val card = MochiListDefaults.colors().container
    val highlight = MochiListDefaults.colors().highlight
    val press = remember { MutableInteractionSource() }
    // v0.23.0 "The badges travel": only the row being opened (armed on touch down) registers shared elements.
    val travelOn = BadgeTravel.enabled(LocalSettings.current.badgesTravel, ui.feice.mochi.anim.mochiReduceMotion())
    val travel by remember(row.id) { androidx.compose.runtime.derivedStateOf { BadgeTravel.armed == row.id } }
    val shared = travelOn && travel
    val quiet = remember(row.id) { { BadgeTravel.quietInRow(row.id) } }
    // v0.24.0 "The fish leaps the row" (FishLeap.kt): the tap that completes the row arms the leap; it starts when
    // the row shows complete (once), and only the leap row reads the leap clock (badge pings, the rolling counter).
    val leap = FishLeapMoment.shared
    val leapHere by remember(row.id) { derivedStateOf { leap.rowId == row.id } }
    val geo = remember(row.id) { RowGeo() }
    LaunchedEffect(row.id, row.complete) { leap.rowComplete(row.id, row.complete) }
    DisposableEffect(row.id) { onDispose { leap.rowGone(row.id) } }
    val homeHere by remember(row.id) { derivedStateOf { leap.homeRow == row.id && leap.homeReady } }
    LaunchedEffect(homeHere) { if (homeHere) leap.homeArrived(row.id, row.complete) }
    val demoOn by remember { derivedStateOf { leap.demoWanted } }
    if (demoOn) DisposableEffect(row.id) { LeapDemo.offer(row.id, geo); onDispose { LeapDemo.withdraw(row.id) } }
    if (leapHere) {
        val badgePx = with(LocalDensity.current) { tick.toPx() }
        val dens = LocalDensity.current.density
        SideEffect { leap.bind(row.id, geo, columns.size, color, badgePx, dens) }
    }
    val tap: (Int, Boolean) -> Unit = { i, next ->
        leap.onGridTap(row.id, FishLeapRules.completesRow(row, i, next), next, row.doneCount)
        onToggle(i, next)
    }
    Column(
        Modifier
            .fillMaxWidth()
            .then(
                if (travelOn) {
                    Modifier.pointerInput(row.id) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                            if (BadgeTravel.armed != row.id) BadgeTravel.armed = row.id
                        }
                    }
                } else {
                    Modifier
                },
            )
            .mochiNavSource(
                key = Routes.chapterSource(row.id),
                cornerRadius = if (first || last) com.finnish.app.ui.components.cardCorner() else 0.dp,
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
                    onClick = {
                        if (travelOn) BadgeTravel.armed = row.id
                        onOpen()
                    },
                )
                .padding(start = MochiListDefaults.RowPadding, end = MochiListDefaults.RowPadding, top = (LocalSettings.current.rows.vPad + 2).dp),
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                // v0.21.0: a chapter the student added has no NCERT number; a dot marks it as theirs.
                text = if (row.custom) "•" else row.number.toString(),
                style = AppType.rounded(13.sp).copy(fontFeatureSettings = Tabular),
                color = cs.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.width(numberWidth()).padding(top = 2.dp),
            )
            // v0.29.0 "Ink that fades" (InkFade.kt).
            val inkOn = LocalSettings.current.inkFade
            val ink = if (inkOn) InkModel.ink(row, InkStore.get(row.id), System.currentTimeMillis()) else 1f
            Text(
                text = row.title,
                style = styles.body.copy(hyphens = Hyphens.None, lineBreak = LineBreak.Heading),
                color = cs.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).then(
                    if (shared) Modifier.mochiNavSharedElement(BadgeTravel.nameKey(row.id), contentScale = ContentScale.Fit) else Modifier,
                ).then(if (inkOn) Modifier.inkFade(ink, row.id.hashCode(), animate = !ui.feice.mochi.anim.mochiReduceMotion()) else Modifier),
            )
            Spacer(Modifier.width(10.dp))
            val counterModifier = Modifier.padding(top = 2.dp).onPlaced { geo.counter = it }
            if (leapHere) {
                LeapCounter(row, color, cs.onSurfaceVariant, leap, counterModifier)
            } else {
                Text(
                    text = "${row.doneCount}/${row.columnCount}",
                    style = AppType.rounded(13.sp).copy(fontFeatureSettings = Tabular),
                    color = if (row.complete) color else cs.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = counterModifier,
                )
            }
        }
        Box(Modifier.fillMaxWidth().padding(start = tickInset(), end = StripEnd, bottom = (LocalSettings.current.rows.vPad / 2).dp).then(ticksModifier)) {
            if (strip.scrolls) {
                Box(Modifier.fillMaxWidth().onPlaced { geo.strip = it }.mochiScrollFadeMask(strip.scroll, FadeExtent, vertical = false)) {
                    Row(Modifier.horizontalScroll(strip.scroll), verticalAlignment = Alignment.CenterVertically) {
                        columns.forEachIndexed { i, c ->
                            StageCircle(row.isDone(i), color, "${c.name}, ${row.title}", { tap(i, it) }, Modifier.width(ScrollCell), tick, if (shared) BadgeTravel.badgeKey(row.id, c.id) else null, quiet, geo, i, leapHere)
                        }
                    }
                }
            } else {
                SideEffect { geo.strip = null }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    columns.forEachIndexed { i, c ->
                        StageCircle(row.isDone(i), color, "${c.name}, ${row.title}", { tap(i, it) }, Modifier.weight(1f), tick, if (shared) BadgeTravel.badgeKey(row.id, c.id) else null, quiet, geo, i, leapHere)
                    }
                }
            }
        }
    }
}

/**
 * Mochi's scroll fade mask on the tick strips and labels (a real alpha mask, so it works on cards, the page and the
 * blur). 14 dp since v0.7.0 (20 dp before: the owner found the side fades a little wide).
 */
private val FadeExtent = 14.dp

/** The Syllabus blur band reaches this far past the pinned labels' bottom edge (v0.7.0). */
private val PinnedBlurTail = 6.dp

/** Length of the blur's fade-out while the labels are pinned (shorter than the bar's 44 dp so the labels sit on full blur). */
private val PinnedBlurRamp = 30.dp

/** A 44 dp touch target around a small (24-28 dp, "Tick size" setting) Reminders-style round check. */
@Composable
internal fun StageCircle(
    checked: Boolean,
    color: Color,
    label: String,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
    /** v0.23.0: the badge's shared-element key while its row is being opened (null = plain). */
    sharedKey: String? = null,
    quiet: (() -> Boolean)? = null,
    /** v0.24.0: the row's layout for the fish leap (null = not a grid row), this badge's column, leap row or not. */
    geo: RowGeo? = null,
    column: Int = 0,
    leap: Boolean = false,
) {
    val feedback = MochiTheme.feedback
    val ping: ((com.finnish.app.ui.components.Pose) -> Unit)? =
        if (leap) remember(column) { { p -> FishLeapMoment.shared.badgePose(p, column) } } else null
    Box(
        modifier = modifier
            .then(if (geo != null && column < FishLeapRules.MaxColumns) Modifier.onPlaced { geo.badges[column] = it } else Modifier)
            .height(44.dp)
            .mochiPressDeform(scale = 0.9f)
            .toggleable(
                value = checked,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Checkbox,
                onValueChange = { next ->
                    if (!com.finnish.app.ui.components.AppHaptics.play(com.finnish.app.ui.components.AppHaptics.Kind.Click, if (next) 1f else 0.6f)) {
                        // v0.17.0: the tick sound lands when the badge draws its tick.
                        if (next) com.finnish.app.ui.components.TickSound.defer { feedback.toggle(true) } else feedback.toggle(false)
                    }
                    onToggle(next)
                },
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        RoundCheck(
            checked = checked,
            color = color,
            size = size,
            ringColor = color.copy(alpha = color.alpha * 0.5f),
            quiet = quiet,
            ping = ping,
            modifier = if (sharedKey != null) Modifier.mochiNavSharedElement(sharedKey, contentScale = ContentScale.Fit) else Modifier,
        )
    }
}

/**
 * v0.39.0 a subject pill in Mochi liquid glass: clear glass, or glass tinted the subject's colour when selected
 * (iOS's tinted glass button). Press: Mochi's glass glow under the finger and a small spring squeeze.
 */
@Composable
private fun GlassSubjectPill(
    label: String,
    selected: Boolean,
    tint: Color,
    backdrop: ui.feice.mochi.effect.glass.MochiBackdrop?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val base = MochiTheme.materials.controlGlass
    val material = remember(base, selected, tint) { if (selected) (base ?: ui.feice.mochi.theme.MochiGlass()).copy(tint = tint) else base }
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduce = mochiReduceMotion()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        if (pressed && !reduce) 0.94f else 1f,
        spring(dampingRatio = 0.6f, stiffness = 500f),
        label = "pillPress",
    )
    val cs = MochiTheme.colorScheme
    val feedback = MochiTheme.feedback
    ui.feice.mochi.effect.glass.MochiGlassSurface(
        modifier = modifier
            .heightIn(min = 44.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interactionSource = interaction, indication = null) {
                feedback.perform(ui.feice.mochi.sound.MochiSoundCue.Selection, scale = 0.6f)
                onClick()
            },
        material = material,
        backdrop = backdrop,
        interactionSource = interaction,
    ) {
        Text(
            label,
            style = MochiTheme.textStyles.subhead.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
            color = if (selected) Color.Black else cs.onSurface,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
        )
    }
}
