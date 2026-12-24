package com.basharat.neet.ui.syllabus

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.basharat.neet.ui.common.syllabusViewModel
import com.basharat.neet.ui.components.RoundCheck
import com.basharat.neet.ui.icons.SFIcon
import com.basharat.neet.ui.theme.AppType
import com.basharat.neet.ui.theme.LocalPageVeil
import com.basharat.neet.ui.theme.NeetPage
import com.basharat.neet.ui.theme.columnIcon
import com.basharat.neet.ui.theme.subjectColor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.effect.content.MochiBlurText
import ui.feice.mochi.effect.content.MochiCounterText
import ui.feice.mochi.list.MochiListRow
import com.basharat.neet.ui.components.neetListSection
import ui.feice.mochi.list.rows
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.mochiNavSharedElement
import androidx.compose.ui.layout.ContentScale
import ui.feice.mochi.navigation.MochiLazyCompactTitleScaffold
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.prominent

private val TickDate = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())

/*
 * Chapter page. It grows out of its grid row (Mochi's container morph: the row's card expands into the page,
 * back or the predictive-back swipe shrinks it into the row again).
 * Main job: tick this chapter's columns and see when each was done. Focal point: the title and "3 of 6".
 */
@Composable
fun ChapterScreen(chapterId: String, toast: MochiToastState, onClosed: () -> Unit = {}) {
    val vm = syllabusViewModel()
    val inkContext = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.remember(inkContext) { InkStore.load(inkContext); 0 }
    val state by vm.state.collectAsStateWithLifecycle()
    val chapter = state.chapter(chapterId)
    val columns = chapter?.let { state.subject(it.subject)?.columns }
    val feedback = MochiTheme.feedback
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    val color = chapter?.let { subjectColor(it.subject) } ?: cs.primary
    val reduce = mochiReduceMotion()
    val progress by animateFloatAsState(
        if (chapter == null || chapter.columnCount == 0) 0f else chapter.doneCount / chapter.columnCount.toFloat(),
        if (reduce) snap() else spring(dampingRatio = 0.9f, stiffness = 260f),
        label = "chapterLine",
    )

    SyllabusCelebrations(vm, toast)
    val inkOn = com.basharat.neet.ui.theme.LocalSettings.current.inkFade
    val rev = InkStore.get(chapterId)

    // v0.23.0 "The badges travel": the row's badges and name fly in (see BadgeTravel). While this page is on top,
    // a tick here changes the grid row's badge quietly, so it flies home ticked without a pop.
    val travel = BadgeTravel.enabled(com.basharat.neet.ui.theme.LocalSettings.current.badgesTravel, reduce)
    androidx.compose.runtime.DisposableEffect(chapterId) {
        BadgeTravel.covered = chapterId
        onDispose { if (BadgeTravel.covered == chapterId) BadgeTravel.covered = null }
    }

    // v0.21.0: ··· = Rename, Add Chapter After, Delete Chapter (only chapters the student added).
    var menu by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    var renaming by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    var deleting by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    var moving by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val addSheet = ui.feice.mochi.basic.rememberMochiSheetState()
    val custom = chapter?.custom == true
    val menuItems = androidx.compose.runtime.remember(custom) {
        kotlinx.collections.immutable.persistentListOf(
            *listOfNotNull(
                ui.feice.mochi.basic.MochiItem("Rename", icon = { t -> SFIcon(com.basharat.neet.ui.icons.SFIcons.Pencil, tint = t, size = 20.dp) }, onClick = { renaming = true }),
                ui.feice.mochi.basic.MochiItem("Add Chapter After", icon = { t -> SFIcon(com.basharat.neet.ui.icons.SFIcons.Plus, tint = t, size = 20.dp) }, onClick = { addSheet.show() }),
                ui.feice.mochi.basic.MochiItem("Move to Subject", icon = { t -> SFIcon(com.basharat.neet.ui.icons.SFIcons.ArrowUpArrowDown, tint = t, size = 20.dp) }, onClick = { moving = true }),
                if (custom) {
                    ui.feice.mochi.basic.MochiItem("Delete Chapter", destructive = true, icon = { t -> SFIcon(com.basharat.neet.ui.icons.SFIcons.Trash, tint = t, size = 20.dp) }, onClick = { deleting = true })
                } else {
                    null
                },
            ).toTypedArray(),
        )
    }

    NeetPage {
        com.basharat.neet.ui.components.ProvideBarBlur {
        MochiLazyCompactTitleScaffold(
            title = chapter?.let { if (it.custom) "Your Chapter" else "Chapter ${it.number}" } ?: "Chapter",
            navigationIcon = { MochiBackButton() },
            actions = {
                if (chapter != null) {
                    com.basharat.neet.ui.components.NeetBarMenu(expanded = menu, onExpandedChange = { menu = it }, items = menuItems, description = "Chapter options")
                }
            },
            background = LocalPageVeil.current,
        ) {
            if (chapter == null || columns == null) return@MochiLazyCompactTitleScaffold

            item(key = "stage", contentType = "stage") {
                Column(Modifier.fillMaxWidth().then(com.basharat.neet.ui.components.BarBlurModifier).padding(top = 4.dp, start = 4.dp, end = 4.dp)) {
                    Text(
                        text = if (chapter.custom) "${chapter.subject.title} · Added by you" else "${chapter.subject.title} · Class ${chapter.classLevel}",
                        style = styles.subhead,
                        color = color,
                        maxLines = 2,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = chapter.title,
                        style = styles.headlineMedium.prominent(),
                        color = cs.onSurface,
                        maxLines = 4,
                        modifier = if (travel) Modifier.mochiNavSharedElement(BadgeTravel.nameKey(chapterId), contentScale = ContentScale.Fit) else Modifier,
                    )
                    Spacer(Modifier.height(18.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        MochiCounterText(
                            value = chapter.doneCount.toLong(),
                            style = AppType.numeral(34.sp, FontWeight.Light),
                            color = if (chapter.complete) color else cs.onSurface,
                        )
                        MochiBlurText(
                            text = if (chapter.complete) "  of ${chapter.columnCount}, all done" else "  of ${chapter.columnCount} done",
                            style = styles.body,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.padding(bottom = 5.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .drawWithContent {
                                drawRect(color.copy(alpha = 0.16f))
                                drawRect(color, size = Size(size.width * progress.coerceIn(0f, 1f), size.height))
                            },
                    )
                }
            }

            neetListSection("stages", header = "Progress") {
                rows(columns.withIndex().toList(), key = { it.value.id }, contentType = { "stage" }) { (index, column) ->
                    val done = chapter.isDone(index)
                    val at = chapter.doneAt.getOrNull(index)
                    MochiListRow(
                        title = column.name,
                        value = at?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(TickDate) },
                        leading = { SFIcon(columnIcon(column.name), tint = color) },
                        trailing = {
                            RoundCheck(
                                checked = done,
                                color = color,
                                size = 24.dp,
                                ringColor = color.copy(alpha = color.alpha * 0.5f),
                                modifier = if (travel) Modifier.mochiNavSharedElement(BadgeTravel.badgeKey(chapterId, column.id), contentScale = ContentScale.Fit) else Modifier,
                            )
                        },
                        onClick = {
                            if (!done) com.basharat.neet.ui.components.TickSound.defer { feedback.toggle(true) } else feedback.toggle(false)
                            // v0.24.0: finishing the chapter here plays the fish leap once its row is back home.
                            val leap = FishLeapMoment.shared
                            if (FishLeapRules.completesRow(chapter, index, !done)) leap.armHome(chapter.id) else if (done) leap.disarmHome(chapter.id)
                            vm.setCell(chapter, index, !done)
                        },
                        modifier = com.basharat.neet.ui.components.BarBlurModifier
                            .heightIn(min = com.basharat.neet.ui.theme.LocalSettings.current.rows.minHeight.dp),
                    )
                }
            }

            // v0.29.0 "Ink that fades": how fresh this chapter is, and Revised Today to re-ink it.
            if (inkOn && (chapter.doneCount > 0 || rev != null)) {
                neetListSection("memory", header = "Memory", footer = "The chapter name fades the longer you leave it. Revising brings the ink back.") {
                    row(key = "revised") {
                        val today = rev != null && InkStore.revisedToday(chapterId)
                        val ink = InkModel.ink(chapter, rev, System.currentTimeMillis())
                        MochiListRow(
                            title = "Revised Today",
                            value = InkModel.word(ink),
                            leading = { SFIcon(com.basharat.neet.ui.icons.SFIcons.Pencil, tint = color) },
                            trailing = {
                                RoundCheck(
                                    checked = today,
                                    color = color,
                                    size = 24.dp,
                                    ringColor = color.copy(alpha = color.alpha * 0.5f),
                                )
                            },
                            onClick = {
                                if (!today) com.basharat.neet.ui.components.TickSound.defer { feedback.toggle(true) } else feedback.toggle(false)
                                InkStore.toggleToday(chapterId)
                            },
                            modifier = com.basharat.neet.ui.components.BarBlurModifier
                                .heightIn(min = com.basharat.neet.ui.theme.LocalSettings.current.rows.minHeight.dp),
                        )
                    }
                }
            }
        }
        }
    }

    ChapterRenameDialog(chapter = chapter?.takeIf { renaming }, vm = vm, onDismiss = { renaming = false })
    ChapterSubjectDialog(chapter = chapter?.takeIf { moving }, vm = vm, toast = toast, onDismiss = { moving = false })
    ChapterDeleteDialog(
        chapter = chapter?.takeIf { deleting },
        vm = vm,
        toast = toast,
        onDismiss = { deleting = false },
        onDeleted = onClosed,
    )
    if (chapter != null) {
        state.subject(chapter.subject)?.let { s ->
            AddChapterSheet(state = addSheet, subject = s.subject, chapters = s.chapters, vm = vm, toast = toast, after = chapter.id)
        }
    }
}
