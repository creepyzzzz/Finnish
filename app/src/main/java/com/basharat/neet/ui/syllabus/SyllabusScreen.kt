package com.basharat.neet.ui.syllabus

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.basharat.neet.data.Stage
import com.basharat.neet.data.Subject
import com.basharat.neet.ui.common.Routes
import com.basharat.neet.ui.common.syllabusViewModel
import com.basharat.neet.ui.theme.subjectColor
import kotlin.math.roundToInt
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import ui.feice.mochi.basic.MochiCheckbox
import ui.feice.mochi.basic.MochiCheckboxDefaults
import ui.feice.mochi.basic.MochiProgressBar
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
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
import ui.feice.mochi.navigation.mochiNavSource
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.emphasized

/** Horizontal inset of the six-circle strip inside the card. The legend uses the same inset so columns line up. */
internal val StageStripInset = 8.dp

private val SubjectNames = Subject.entries.map { it.title }.toImmutableList()

/*
 * Syllabus tab.
 * Main job: tick stages fast and see where you stand. Focal point: the subject percentage, then the chapter rows.
 * Left out: charts and per-stage breakdowns.
 */
@Composable
fun SyllabusScreen(nav: MochiNavigator, toast: MochiToastState) {
    val vm = syllabusViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val subject = Subject.entries[selected]
    val ui = state.subject(subject)

    SyllabusCelebrations(vm, toast)

    MochiLazyLargeTitleScaffold(title = "Syllabus") {
        item(key = "picker", contentType = "picker") {
            MochiSegmentedControl(
                selectedIndex = selected,
                onSelect = { selected = it },
                items = SubjectNames,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item(key = "summary", contentType = "summary") {
            SubjectSummary(
                subject = subject,
                ui = ui,
                overallPercent = (state.progress * 100).roundToInt(),
            )
        }
        if (ui != null) {
            item(key = "legend", contentType = "legend") { StageLegend() }
            chapterSection(key = "c11-${subject.name}", header = "Class 11", rows = ui.class11, nav = nav, vm = vm)
            chapterSection(key = "c12-${subject.name}", header = "Class 12", rows = ui.class12, nav = nav, vm = vm)
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.chapterSection(
    key: String,
    header: String,
    rows: ImmutableList<ChapterRowUi>,
    nav: MochiNavigator,
    vm: SyllabusViewModel,
) {
    if (rows.isEmpty()) return
    val last = rows.lastIndex
    mochiListSection(key, header = header) {
        rows(rows.withIndex().toList(), key = { it.value.id }, contentType = { "chapter" }) { (index, row) ->
            ChapterRow(
                row = row,
                edge = index == 0 || index == last,
                onOpen = { nav.push(Routes.chapter(row.id), from = Routes.chapterSource(row.id)) },
                onToggle = { stage, done -> vm.setStage(row, stage, done) },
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
                is SyllabusEvent.ChapterComplete -> e.title to "All 6 stages done"
                is SyllabusEvent.SubjectComplete -> "${e.subject.title} complete" to "Every chapter, all 6 stages"
                SyllabusEvent.SyllabusComplete -> "Syllabus complete" to "All 79 chapters, all 6 stages"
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
private fun SubjectSummary(subject: Subject, ui: SubjectUi?, overallPercent: Int) {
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
            text = if (ui == null) " " else "${ui.steps} of ${ui.totalSteps} steps, ${ui.chaptersDone} of ${ui.chapters} chapters done",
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

/** Six columns, same widths and inset as the circle strip in each chapter row. */
@Composable
internal fun StageLegend(modifier: Modifier = Modifier) {
    val cs = MochiTheme.colorScheme
    Row(modifier.fillMaxWidth().padding(horizontal = StageStripInset)) {
        Stage.entries.forEach { stage ->
            Column(
                modifier = Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = stage.label },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                MochiLucideIcon(stage.icon, tint = cs.onSurfaceVariant, size = 18.dp)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stage.short,
                    style = MochiTheme.textStyles.labelSmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    minFontScale = 0.6f,
                )
            }
        }
    }
}

@Composable
private fun ChapterRow(
    row: ChapterRowUi,
    edge: Boolean,
    onOpen: () -> Unit,
    onToggle: (Stage, Boolean) -> Unit,
) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    val color = subjectColor(row.subject)
    Column(
        Modifier
            .fillMaxWidth()
            .mochiNavSource(
                key = Routes.chapterSource(row.id),
                cornerRadius = if (edge) MochiListDefaults.SectionCorner else 0.dp,
                color = MochiDefaults.groupedContainer(),
            ),
    ) {
        // Line 1: number, title, percentage. Tap opens the chapter page (it morphs out of this row).
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "Open chapter",
                    onClick = onOpen,
                )
                .padding(start = MochiListDefaults.RowPadding, end = 12.dp, top = 12.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = row.number.toString(),
                style = styles.footnote,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.widthIn(min = 22.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = row.title,
                style = styles.body,
                color = cs.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).mochiBounce(trigger = if (row.complete) row.id else null),
            )
            Spacer(Modifier.width(8.dp))
            MochiCounterText(
                value = row.percent.toLong(),
                style = styles.footnote,
                color = if (row.complete) color else cs.onSurfaceVariant,
                format = { "$it%" },
            )
            MochiLucideIcon("chevron-right", tint = cs.onSurfaceVariant.copy(alpha = 0.5f), size = 18.dp)
        }
        // Line 2: the six stage circles, aligned to the legend columns.
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = StageStripInset, end = StageStripInset, bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Stage.entries.forEach { stage ->
                StageCircle(
                    checked = row.isDone(stage),
                    color = color,
                    label = "${stage.label}, ${row.title}",
                    onToggle = { onToggle(stage, it) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** A 44 dp touch target around a 24 dp Mochi check circle. Haptic on tap, squash on change. */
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
        MochiCheckbox(
            checked = checked,
            onCheckedChange = null,
            colors = MochiCheckboxDefaults.colors(checked = color),
            modifier = Modifier.mochiBounce(trigger = checked, depth = 0.12f),
        )
    }
}
