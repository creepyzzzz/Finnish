package com.finnish.app.ui.syllabus

import com.finnish.app.ui.components.show
import ui.feice.mochi.theme.feedback
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.finnish.app.ui.components.NeetListCard
import com.finnish.app.ui.icons.SFIcon
import com.finnish.app.ui.icons.SFIcons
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
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSectionHeader
import ui.feice.mochi.theme.MochiTheme

/*
 * v0.21.0: chapter editing, shared by the Edit Chapters page, the chapter page and the Syllabus ··· menu.
 * Rename (any chapter; an empty name puts an NCERT chapter back to its NCERT name), Add (a name and a place in the
 * subject's order), Delete (only chapters the student added; their ticks go with them).
 */

/** Rename dialog for [chapter] (null = closed). */
@Composable
fun ChapterRenameDialog(chapter: ChapterRowUi?, vm: SyllabusViewModel, onDismiss: () -> Unit) {
    var draft by rememberSaveable(chapter?.id) { mutableStateOf(chapter?.title.orEmpty()) }
    val focus = remember { FocusRequester() }
    val ncert = chapter?.let { if (it.custom) null else it.ncertTitle ?: it.title }
    fun commit() {
        val c = chapter ?: return
        if (draft.isBlank() && c.custom) return
        vm.renameChapter(c.id, draft)
    }
    MochiDialog(
        visible = chapter != null,
        onDismissRequest = onDismiss,
        title = "Rename Chapter",
        message = if (ncert != null) "Leave empty for the NCERT name." else null,
        actions = com.finnish.app.ui.components.feedbackActions(persistentListOf(
            MochiDialogAction("Cancel", MochiDialogActionRole.Cancel),
            MochiDialogAction("Save", MochiDialogActionRole.Primary, enabled = draft.isNotBlank() || ncert != null) { commit() },
        )),
    ) {
        val clearFb = com.finnish.app.ui.components.rememberClearButtonFeedback()
        MochiTextField(
            value = draft,
            onValueChange = clearFb.wrap(draft) { draft = it.replace("\n", " ").take(SyllabusRepository.MAX_CHAPTER_NAME) },
            placeholder = ncert ?: "Chapter name",
            maxLength = SyllabusRepository.MAX_CHAPTER_NAME,
            selectAllOnFocus = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                if (draft.isNotBlank() || ncert != null) {
                    commit()
                    onDismiss()
                }
            }),
            modifier = Modifier.focusRequester(focus).then(clearFb.modifier),
        )
    }
    LaunchedEffect(chapter?.id) {
        if (chapter != null) {
            delay(120) // after the dialog's scale-in starts, so the keyboard doesn't fight the animation
            runCatching { focus.requestFocus() }
        }
    }
}

/** Delete confirmation for a chapter the student added (null = closed). */
@Composable
fun ChapterDeleteDialog(chapter: ChapterRowUi?, vm: SyllabusViewModel, toast: MochiToastState?, onDismiss: () -> Unit, onDeleted: () -> Unit = {}) {
    MochiDialog(
        visible = chapter != null,
        onDismissRequest = onDismiss,
        title = "Delete “${chapter?.title.orEmpty()}”?",
        message = "Its ticks go too. This can’t be undone.",
        actions = com.finnish.app.ui.components.feedbackActions(persistentListOf(
            MochiDialogAction("Cancel", MochiDialogActionRole.Cancel),
            MochiDialogAction("Delete", MochiDialogActionRole.Destructive) {
                val c = chapter ?: return@MochiDialogAction
                vm.deleteChapter(c.id)
                toast?.show(
                    title = "Chapter deleted",
                    subtitle = c.title,
                    icon = { tint -> SFIcon(SFIcons.Trash, tint = tint) },
                    feedback = MochiFeedbackKind.None,
                )
                onDeleted()
            },
        )),
    )
}

/** The place a new chapter goes: null = at the end, [SyllabusRepository.AT_START], or after that chapter id. */
private const val AtEnd = "<end>"

/**
 * Add Chapter sheet: the name, then where it goes in [subject]'s order (At the Start, After each chapter, At the End).
 * [after] = the place picked when it opens (null = At the End). The new chapter takes the class of the chapter it
 * follows, so the grid's Class 11 / 12 headers stay right. Ticks of every other chapter are untouched.
 */
@Composable
fun AddChapterSheet(
    state: MochiSheetState,
    subject: Subject,
    chapters: ImmutableList<ChapterRowUi>,
    vm: SyllabusViewModel,
    toast: MochiToastState?,
    after: String? = null,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var place by rememberSaveable { mutableStateOf(after ?: AtEnd) }
    val focus = remember { FocusRequester() }
    val feedback = MochiTheme.feedback
    val visible = state.isVisible
    LaunchedEffect(visible) {
        if (visible) {
            name = ""
            place = after ?: AtEnd
            delay(260) // the sheet is up: the keyboard rises after it, not against it
            runCatching { focus.requestFocus() }
        }
    }
    fun add() {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val target = when (place) {
            AtEnd -> null
            else -> place
        }
        vm.addChapter(subject, clean, target)
        feedback.perform(ui.feice.mochi.sound.MochiSoundCue.Settle)
        toast?.show(
            title = "Chapter added",
            subtitle = clean,
            icon = { tint -> SFIcon(SFIcons.Plus, tint = tint) },
            feedback = MochiFeedbackKind.None,
        )
        state.hide()
    }

    com.finnish.app.ui.components.SheetSnapFeedback(state)
    MochiSheet(state = state) {
        MochiSheetScaffold(
            header = {
                MochiSheetHeader(
                    title = "New Chapter",
                    navigationIcon = {
                        MochiBarIconButton(onClick = { state.hide() }, modifier = Modifier.semantics { contentDescription = "Cancel" }) {
                            SFIcon(SFIcons.Xmark, size = 18.dp)
                        }
                    },
                    actions = {
                        MochiBarIconButton(
                            onClick = { add() },
                            enabled = name.isNotBlank(),
                            colors = MochiButtonDefaults.colors(MochiButtonStyle.Filled),
                            modifier = Modifier.semantics { contentDescription = "Add" },
                        ) { SFIcon(SFIcons.Checkmark, size = 20.dp) }
                    },
                )
            },
        ) {
            Column {
                MochiListSectionHeader(subject.title)
                val clearFb = com.finnish.app.ui.components.rememberClearButtonFeedback()
                MochiTextField(
                        value = name,
                        onValueChange = clearFb.wrap(name) { name = it.replace("\n", " ").take(SyllabusRepository.MAX_CHAPTER_NAME) },
                        placeholder = "e.g. Basic Maths",
                        maxLength = SyllabusRepository.MAX_CHAPTER_NAME,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { add() }),
                        modifier = Modifier.focusRequester(focus).then(clearFb.modifier),
                    )
            }
            Column {
                MochiListSectionHeader("Place")
                NeetListCard {
                    fun pick(p: String) {
                        if (place != p) feedback.perform(ui.feice.mochi.sound.MochiSoundCue.Selection)
                        place = p
                    }
                    MochiListRow(title = "At the Start", checked = place == SyllabusRepository.AT_START, onClick = { pick(SyllabusRepository.AT_START) })
                    chapters.forEachIndexed { i, c ->
                        MochiListRow(
                            title = "After ${i + 1} · ${c.title}",
                            checked = place == c.id,
                            onClick = { pick(c.id) },
                        )
                    }
                    MochiListRow(title = "At the End", checked = place == AtEnd, onClick = { pick(AtEnd) })
                }
            }
        }
    }
}

/** v0.27.0: move a chapter to another subject, so Physical / Inorganic / Organic grouping stays editable. */
@Composable
fun ChapterSubjectDialog(
    chapter: ChapterRowUi?,
    vm: SyllabusViewModel,
    toast: MochiToastState?,
    onDismiss: () -> Unit,
) {
    MochiDialog(
        visible = chapter != null,
        onDismissRequest = onDismiss,
        title = "Move to Subject",
        message = chapter?.title,
        actions = persistentListOf(MochiDialogAction("Cancel", MochiDialogActionRole.Cancel)),
    ) {
        NeetListCard {
            Subject.entries.forEach { subject ->
                MochiListRow(
                    title = subject.title,
                    checked = chapter?.subject == subject,
                    onClick = {
                        val c = chapter ?: return@MochiListRow
                        if (c.subject != subject) {
                            vm.moveChapter(c.id, subject)
                            toast?.show(
                                title = "Moved to ${subject.title}",
                                subtitle = c.title,
                                icon = { tint -> SFIcon(SFIcons.Checkmark, tint = tint) },
                                feedback = MochiFeedbackKind.None,
                            )
                        }
                        onDismiss()
                    },
                )
            }
        }
    }
}
