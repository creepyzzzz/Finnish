package com.finnish.app.ui.syllabus

import com.finnish.app.ui.components.show
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.finnish.app.data.Subject
import com.finnish.app.data.SyllabusRepository
import com.finnish.app.ui.icons.SFIcon
import com.finnish.app.ui.icons.SFIcons
import com.finnish.app.ui.theme.LocalAppColors
import com.finnish.app.ui.theme.columnIcon
import com.finnish.app.ui.theme.subjectColor
import ui.feice.mochi.ios.LocalIosPalette
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.delay
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiSheet
import ui.feice.mochi.basic.MochiSheetHeader
import ui.feice.mochi.basic.MochiSheetScaffold
import ui.feice.mochi.basic.MochiSheetState
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.haptic.MochiFeedbackKind
import ui.feice.mochi.list.MochiListButton
import com.finnish.app.ui.components.NeetListCard
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiListRow
import com.finnish.app.ui.components.NeetListSection
import ui.feice.mochi.list.MochiListSectionFooter
import ui.feice.mochi.list.MochiListSectionHeader
import ui.feice.mochi.list.MochiSwipeAction
import com.finnish.app.ui.components.GooSwipeRow
import ui.feice.mochi.list.mochiReorderable
import ui.feice.mochi.list.rememberMochiReorderState
import ui.feice.mochi.theme.MochiTheme

/** What the name dialog is doing: adding a column, or renaming the column with [id]. */
private const val NewColumn = -1L
private const val NoDialog = 0L

/*
 * Edit columns sheet for ONE subject (each subject has its own columns since v0.3.0).
 * Tap a column to rename it, hold and drag to reorder (Mochi's native reorder), swipe left to delete
 * (asks first: its ticks go too). "Add column" adds one at the end.
 */
@Composable
fun ColumnsSheet(
    state: MochiSheetState,
    subject: Subject,
    columns: ImmutableList<ColumnUi>,
    vm: SyllabusViewModel,
    toast: MochiToastState,
) {
    // Local copy so a drag settles instantly; resynced from Room whenever the saved set changes.
    val items = remember(columns) { columns.toMutableStateList() }
    var dialog by rememberSaveable { mutableLongStateOf(NoDialog) }
    var draft by rememberSaveable { mutableStateOf("") }
    var deleting by rememberSaveable { mutableLongStateOf(NoDialog) }
    val reorder = rememberMochiReorderState { from, to ->
        items.add(to, items.removeAt(from))
        vm.moveColumns(subject, items.map { it.id })
    }
    val canAdd = columns.size < SyllabusRepository.MAX_COLUMNS

    com.finnish.app.ui.components.SheetSnapFeedback(state)
    com.finnish.app.ui.components.ReorderFeedback(reorder)
    MochiSheet(state = state) {
        MochiSheetScaffold(
            header = {
                MochiSheetHeader(
                    title = "${subject.title} columns",
                    actions = {
                        MochiBarIconButton(
                            onClick = { state.hide() },
                            colors = MochiButtonDefaults.colors(MochiButtonStyle.Filled),
                            modifier = Modifier.semantics { contentDescription = "Done" },
                        ) { SFIcon(SFIcons.Checkmark, size = 20.dp) }
                    },
                )
            },
        ) {
            Column {
                MochiListSectionHeader("Only for ${subject.title}")
                NeetListCard(showDividers = !reorder.isDragging) {
                    items.forEachIndexed { index, c ->
                        key(c.id) {
                            val actions = if (items.size > 1) {
                                listOf(
                                    MochiSwipeAction(
                                        label = "Delete",
                                        color = LocalAppColors.current.quietAction,
                                        contentColor = LocalIosPalette.current.red,
                                        onClick = { deleting = c.id },
                                        icon = { t -> SFIcon(SFIcons.TrashFill, tint = t, size = 20.dp) },
                                    ),
                                )
                            } else {
                                emptyList()
                            }
                            GooSwipeRow(
                                actions = actions,
                                modifier = Modifier.mochiReorderable(
                                    state = reorder,
                                    key = c.id,
                                    index = index,
                                    liftedColor = MochiListDefaults.colors().container,
                                ),
                            ) {
                                MochiListRow(
                                    title = c.name,
                                    onClick = {
                                        draft = c.name
                                        dialog = c.id
                                    },
                                    leading = { SFIcon(columnIcon(c.name), tint = subjectColor(subject)) },
                                    trailing = {
                                        SFIcon(
                                            SFIcons.LineHorizontal3,
                                            tint = MochiTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                            size = 20.dp,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
                MochiListSectionFooter("Tap to rename. Hold and drag to reorder. Swipe left to delete.")
            }
            if (canAdd) {
                NeetListSection {
                    MochiListButton(
                        text = "Add column",
                        onClick = {
                            draft = ""
                            dialog = NewColumn
                        },
                    )
                }
            }
        }
    }

    // Name dialog (add or rename).
    val focus = remember { FocusRequester() }
    val adding = dialog == NewColumn
    fun commit() {
        val name = draft.trim()
        if (name.isEmpty()) return
        if (adding) vm.addColumn(subject, name) else vm.renameColumn(dialog, name)
    }
    MochiDialog(
        visible = dialog != NoDialog,
        onDismissRequest = { dialog = NoDialog },
        title = if (adding) "New column" else "Rename column",
        message = if (adding) "Added to ${subject.title}, at the end." else null,
        actions = com.finnish.app.ui.components.feedbackActions(persistentListOf(
            MochiDialogAction("Cancel", MochiDialogActionRole.Cancel),
            MochiDialogAction(
                if (adding) "Add" else "Save",
                MochiDialogActionRole.Primary,
                enabled = draft.isNotBlank(),
            ) { commit() },
        )),
    ) {
        val clearFb = com.finnish.app.ui.components.rememberClearButtonFeedback()
        MochiTextField(
            value = draft,
            onValueChange = clearFb.wrap(draft) { draft = it.take(SyllabusRepository.MAX_COLUMN_NAME) },
            placeholder = "e.g. Revision 3",
            maxLength = SyllabusRepository.MAX_COLUMN_NAME,
            selectAllOnFocus = !adding,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                commit()
                dialog = NoDialog
            }),
            modifier = Modifier.focusRequester(focus).then(clearFb.modifier),
        )
    }
    LaunchedEffect(dialog) {
        if (dialog != NoDialog) {
            delay(120) // after the dialog's scale-in starts, so the keyboard doesn't fight the animation
            runCatching { focus.requestFocus() }
        }
    }

    // Delete confirmation.
    val victim = columns.firstOrNull { it.id == deleting }
    MochiDialog(
        visible = deleting != NoDialog && victim != null,
        onDismissRequest = { deleting = NoDialog },
        title = "Delete “${victim?.name.orEmpty()}”?",
        message = "Its ticks on every ${subject.title} chapter will be removed too. This can’t be undone.",
        actions = com.finnish.app.ui.components.feedbackActions(persistentListOf(
            MochiDialogAction("Cancel", MochiDialogActionRole.Cancel),
            MochiDialogAction("Delete", MochiDialogActionRole.Destructive) {
                val name = victim?.name
                vm.deleteColumn(subject, deleting)
                toast.show(
                    title = "Column deleted",
                    subtitle = name,
                    icon = { tint -> SFIcon(SFIcons.Trash, tint = tint) },
                    feedback = MochiFeedbackKind.None,
                )
            },
        )),
    )
}
