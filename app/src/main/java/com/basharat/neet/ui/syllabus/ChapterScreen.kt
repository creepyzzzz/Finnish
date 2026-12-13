package com.basharat.neet.ui.syllabus

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.basharat.neet.ui.common.syllabusViewModel
import com.basharat.neet.ui.theme.LocalPageVeil
import com.basharat.neet.ui.theme.NeetPage
import com.basharat.neet.ui.theme.subjectColor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import ui.feice.mochi.basic.MochiCheckbox
import ui.feice.mochi.basic.MochiCheckboxDefaults
import ui.feice.mochi.basic.MochiProgressRing
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.effect.content.MochiBlurText
import ui.feice.mochi.effect.content.MochiCounterText
import ui.feice.mochi.effect.content.mochiBounce
import ui.feice.mochi.haptic.MochiFeedbackKind
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListButton
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.list.rows
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiLazyCompactTitleScaffold
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.emphasized
import ui.feice.mochi.theme.prominent

private val TickDate = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())

/*
 * Chapter page, opened by a card morph from its row.
 * Main job: tick this chapter's columns and see when each was done. Focal point: the progress ring.
 * Left out: notes and per-stage timers.
 */
@Composable
fun ChapterScreen(chapterId: String, toast: MochiToastState) {
    val vm = syllabusViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val chapter = state.chapter(chapterId)
    val feedback = MochiTheme.feedback
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    val color = chapter?.let { subjectColor(it.subject) } ?: cs.primary

    val columns = state.columns

    SyllabusCelebrations(vm, toast)

    NeetPage {
        MochiLazyCompactTitleScaffold(
            title = chapter?.let { "Chapter ${it.number}" } ?: "Chapter",
            navigationIcon = { MochiBackButton() },
            background = LocalPageVeil.current,
        ) {
            if (chapter == null) return@MochiLazyCompactTitleScaffold

            item(key = "stage", contentType = "stage") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    MochiProgressRing(
                        progress = if (chapter.columnCount == 0) 0f else chapter.doneCount / chapter.columnCount.toFloat(),
                        size = 120.dp,
                        strokeWidth = 10.dp,
                        color = color,
                        modifier = Modifier.mochiBounce(trigger = if (chapter.complete) chapter.id else null, depth = 0.1f),
                    ) {
                        MochiCounterText(
                            value = chapter.percent.toLong(),
                            style = styles.headlineSmall.emphasized(),
                            color = cs.onSurface,
                            format = { "$it%" },
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = chapter.title,
                        style = styles.titleLarge.prominent().copy(textAlign = TextAlign.Center),
                        color = cs.onSurface,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${chapter.subject.title} · Class ${chapter.classLevel} · Chapter ${chapter.number}",
                        style = styles.subhead.copy(textAlign = TextAlign.Center),
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    MochiBlurText(
                        text = if (chapter.complete) "All ${chapter.columnCount} done" else "${chapter.doneCount} of ${chapter.columnCount} done",
                        style = styles.subhead,
                        color = if (chapter.complete) color else cs.onSurfaceVariant,
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            mochiListSection("stages", header = "Progress") {
                rows(columns.withIndex().toList(), key = { it.value.id }, contentType = { "stage" }) { (index, column) ->
                    val done = chapter.isDone(index)
                    val at = chapter.doneAt.getOrNull(index)
                    MochiListRow(
                        title = column.name,
                        value = at?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(TickDate) },
                        leading = { MochiLucideIcon(column.icon ?: "circle-dashed", tint = color) },
                        trailing = {
                            MochiCheckbox(
                                checked = done,
                                onCheckedChange = null, // the whole row is the toggle
                                colors = MochiCheckboxDefaults.colors(checked = color),
                                modifier = Modifier.mochiBounce(trigger = done, depth = 0.12f),
                            )
                        },
                        onClick = {
                            feedback.toggle(!done)
                            vm.setCell(chapter, index, !done)
                        },
                    )
                }
            }

            mochiListSection("plan") {
                row(key = "add-today", contentType = "button") {
                    MochiListButton(
                        text = "Add to Today",
                        onClick = {
                            vm.addToToday(chapter) {
                                toast.show(
                                    title = "Added to Today",
                                    subtitle = "Study ${chapter.title}",
                                    icon = { tint -> MochiLucideIcon("list-checks", tint = tint) },
                                    feedback = MochiFeedbackKind.Subtle,
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}
