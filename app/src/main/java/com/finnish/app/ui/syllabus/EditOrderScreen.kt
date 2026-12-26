package com.finnish.app.ui.syllabus

import ui.feice.mochi.theme.haptic
import ui.feice.mochi.theme.feedback
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finnish.app.data.Subject
import com.finnish.app.ui.common.syllabusViewModel
import com.finnish.app.ui.theme.LocalPageVeil
import com.finnish.app.ui.theme.NeetPage
import com.finnish.app.ui.theme.subjectColor
import kotlinx.collections.immutable.persistentListOf
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.rememberMochiSheetState
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.Text
import com.finnish.app.ui.icons.SFIcon
import com.finnish.app.ui.icons.SFIcons
import ui.feice.mochi.list.MochiListButton
import ui.feice.mochi.list.MochiListDefaults
import com.finnish.app.ui.components.NeetListSection
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiTitleBar
import ui.feice.mochi.navigation.MochiTitleBarDefaults
import ui.feice.mochi.shape.MochiContinuity
import ui.feice.mochi.shape.MochiRoundedRectangle
import com.kyant.capsule.ContinuousRoundedRectangle
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Color
import ui.feice.mochi.theme.MochiTheme

private val ShapeLifted = MochiRoundedRectangle(16.dp)

/*
 * Edit Chapters page (v0.21.0; "Edit order" before): put a subject's chapters in the sequence the coaching batch
 * teaches them, rename any chapter (tap it), add chapters (the batch teaches a topic on its own, e.g. "Basic Maths")
 * and delete the ones you added (trash button).
 * One list per subject; Class 11 and 12 chapters can be mixed freely (the grid then groups each run by class).
 * Drag with the handle right away, or hold anywhere on a row. The list scrolls by itself near the edges.
 * Saved to Room when a drag ends.
 */
@Composable
fun EditOrderScreen(subject: Subject, toast: ui.feice.mochi.basic.MochiToastState? = null) {
    val vm = syllabusViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val ui = state.subject(subject)
    val items = remember { mutableStateListOf<ChapterRowUi>() }
    var dragging by remember { mutableStateOf(false) }
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val addSheet = rememberMochiSheetState()
    val haptic = MochiTheme.haptic
    val feedback = MochiTheme.feedback
    val cs = MochiTheme.colorScheme
    val color = subjectColor(subject)

    // Follow Room, except mid-drag (the local list leads until the drop is saved).
    LaunchedEffect(ui?.chapters) {
        val fresh = ui?.chapters ?: return@LaunchedEffect
        if (!dragging) {
            items.clear()
            items.addAll(fresh)
        }
    }

    val listState = rememberLazyListState()
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val barBottom = status + MochiTitleBarDefaults.Height
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val reorder = rememberReorderableLazyListState(
        lazyListState = listState,
        scrollThresholdPadding = PaddingValues(top = barBottom, bottom = navBottom),
    ) { from, to ->
        val a = items.indexOfFirst { it.id == from.key }
        val b = items.indexOfFirst { it.id == to.key }
        if (a >= 0 && b >= 0) {
            items.add(b, items.removeAt(a))
            feedback.tick()
        }
    }
    fun started() {
        dragging = true
        haptic.dragPickup()
    }
    fun stopped() {
        dragging = false
        haptic.dragDrop()
        vm.saveOrder(items.map { it.id })
    }

    NeetPage {
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = barBottom + 12.dp, bottom = navBottom + 32.dp),
            ) {
                item(key = "intro", contentType = "intro") {
                    Text(
                        text = "Put chapters in the order your batch teaches them: drag the handle, or hold a row and drag. " +
                            "Tap a chapter to rename it.",
                        style = MochiTheme.textStyles.subhead,
                        color = cs.onSurfaceVariant,
                        maxLines = 6,
                        modifier = Modifier.padding(horizontal = MochiListDefaults.TextRowPadding).padding(bottom = 14.dp),
                    )
                }
                itemsIndexed(items, key = { _, r -> r.id }, contentType = { _, _ -> "chapter" }) { index, row ->
                    ReorderableItem(reorder, key = row.id) { isDragging ->
                        OrderRow(
                            position = index + 1,
                            row = row,
                            first = index == 0,
                            last = index == items.lastIndex,
                            lifted = isDragging,
                            accent = color,
                            rowDrag = Modifier.longPressDraggableHandle(onDragStarted = { started() }, onDragStopped = { stopped() }),
                            handleDrag = Modifier.draggableHandle(onDragStarted = { started() }, onDragStopped = { stopped() }),
                            onTap = { renaming = row.id },
                            onDelete = if (row.custom) ({ deleting = row.id }) else null,
                        )
                    }
                }
                item(key = "add", contentType = "add") {
                    Column(Modifier.padding(top = 28.dp)) {
                        NeetListSection {
                            MochiListButton(text = "Add Chapter", onClick = { addSheet.show() })
                        }
                    }
                }
                item(key = "reset", contentType = "reset") {
                    Column(Modifier.padding(top = 28.dp)) {
                        NeetListSection(footer = "Class 11 by NCERT chapter number, then Class 12.") {
                            MochiListButton(text = "Reset to NCERT order", onClick = { confirmReset = true })
                        }
                    }
                }
            }
            MochiTitleBar(
                title = "${subject.title} Chapters",
                navigationIcon = { MochiBackButton() },
                background = LocalPageVeil.current,
                backgroundProgress = {
                    if (listState.firstVisibleItemIndex > 0) 1f else (listState.firstVisibleItemScrollOffset / 60f).coerceIn(0f, 1f)
                },
            )
        }
    }

    MochiDialog(
        visible = confirmReset,
        onDismissRequest = { confirmReset = false },
        title = "Reset ${subject.title} order?",
        message = "Chapters go back to NCERT order; ones you added go to the end of their class. Your ticks stay as they are.",
        actions = com.finnish.app.ui.components.feedbackActions(persistentListOf(
            MochiDialogAction("Cancel", MochiDialogActionRole.Cancel),
            MochiDialogAction("Reset", MochiDialogActionRole.Destructive) { vm.resetOrder(subject) },
        )),
    )
    ChapterRenameDialog(chapter = renaming?.let { id -> ui?.chapters?.firstOrNull { it.id == id } }, vm = vm, onDismiss = { renaming = null })
    ChapterDeleteDialog(chapter = deleting?.let { id -> ui?.chapters?.firstOrNull { it.id == id } }, vm = vm, toast = toast, onDismiss = { deleting = null })
    ui?.let { AddChapterSheet(state = addSheet, subject = subject, chapters = it.chapters, vm = vm, toast = toast) }
}

/** One draggable chapter row, drawn as a segment of a grouped card (rounded at the ends, hairline between). */
@Composable
private fun OrderRow(
    position: Int,
    row: ChapterRowUi,
    first: Boolean,
    last: Boolean,
    lifted: Boolean,
    accent: Color,
    rowDrag: Modifier,
    handleDrag: Modifier,
    onTap: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    val colors = MochiListDefaults.colors()
    val corner = com.finnish.app.ui.components.cardCorner()
    val shape = when {
        lifted -> ShapeLifted
        first && last -> MochiRoundedRectangle(corner)
        first -> ContinuousRoundedRectangle(corner, corner, 0.dp, 0.dp, MochiContinuity)
        last -> ContinuousRoundedRectangle(0.dp, 0.dp, corner, corner, MochiContinuity)
        else -> RectangleShape
    }
    val divider = colors.divider
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val s = if (lifted) 1.03f else 1f
                scaleX = s
                scaleY = s
                shadowElevation = if (lifted) 12.dp.toPx() else 0f
                this.shape = shape
                clip = lifted
            }
            .background(colors.container, shape)
            .drawBehind {
                if (!last && !lifted) {
                    val x = (MochiListDefaults.RowPadding + 36.dp).toPx()
                    drawLine(divider, Offset(x, size.height), Offset(size.width, size.height), strokeWidth = 1f)
                }
            }
            .then(rowDrag)
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = remember(colors.highlight) { com.finnish.app.ui.components.RowHighlight(colors.highlight) },
                onClickLabel = "Rename",
                onClick = onTap,
            )
            .heightIn(min = 56.dp)
            .padding(start = MochiListDefaults.RowPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = position.toString(),
            style = styles.footnote,
            color = if (lifted) accent else cs.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.width(36.dp),
        )
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(
                text = row.title,
                style = styles.body,
                color = cs.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = when {
                    row.custom -> "Class ${row.classLevel} · Added by you"
                    row.ncertTitle != null -> "Class ${row.classLevel} · NCERT ch. ${row.number} · ${row.ncertTitle}"
                    else -> "Class ${row.classLevel} · NCERT ch. ${row.number}"
                },
                style = styles.footnote,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onDelete != null) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                        onClickLabel = "Delete",
                        onClick = onDelete,
                    )
                    .semantics { contentDescription = "Delete ${row.title}" },
                contentAlignment = Alignment.Center,
            ) {
                SFIcon(SFIcons.TrashFill, tint = ui.feice.mochi.ios.LocalIosPalette.current.red, size = 19.dp)
            }
        }
        Box(
            modifier = Modifier
                .size(52.dp)
                .then(handleDrag)
                .semantics { contentDescription = "Drag to move ${row.title}" },
            contentAlignment = Alignment.Center,
        ) {
            SFIcon(SFIcons.LineHorizontal3, tint = cs.onSurfaceVariant.copy(alpha = 0.7f), size = 20.dp)
        }
    }
}
