package com.basharat.neet.ui.today

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.basharat.neet.ui.components.RoundCheck
import com.basharat.neet.ui.icons.SFIcon
import com.basharat.neet.ui.icons.SFIcons
import kotlinx.coroutines.delay
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiSheet
import ui.feice.mochi.basic.MochiSheetHeader
import ui.feice.mochi.basic.MochiSheetScaffold
import ui.feice.mochi.basic.MochiSheetState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiListSectionFooter
import ui.feice.mochi.theme.MochiTheme

/** One subtask field; [id] keeps its focus and text when an earlier one is removed. */
private data class Draft(val id: Int, val text: String)

private const val MaxTitle = 120
private const val MaxSubtasks = 30

/*
 * New task sheet (iOS medium sheet, Mochi's MochiSheet: grabber, swipe down, predictive back, keyboard lift).
 * Header: Cancel (x) on the left, Add (filled check) on the right. Body: one white card in the Reminders style,
 * the title row with an empty round check, then indented subtask rows and "Add subtask"; 16 dp side margins
 * like every grouped card. Return on the title saves and keeps the sheet open for the next task;
 * Return on a filled subtask starts the next subtask, on an empty one saves the whole list.
 */
@Composable
internal fun AddTaskSheet(
    state: MochiSheetState,
    onAdd: (title: String, subtasks: List<String>) -> Unit,
) {
    val cs = MochiTheme.colorScheme
    var title by remember { mutableStateOf("") }
    val drafts = remember { mutableStateListOf<Draft>() }
    var nextId by remember { mutableIntStateOf(0) }
    var focusDraft by remember { mutableIntStateOf(-1) }
    val titleFocus = remember { FocusRequester() }
    val feedback = MochiTheme.feedback

    fun reset() {
        title = ""
        drafts.clear()
        focusDraft = -1
    }

    fun save(close: Boolean) {
        val clean = title.trim()
        if (clean.isEmpty()) {
            if (close) state.hide()
            return
        }
        onAdd(clean, drafts.map { it.text.trim() }.filter { it.isNotEmpty() })
        feedback.perform(ui.feice.mochi.sound.MochiSoundCue.Settle)
        reset()
        if (close) state.hide() else runCatching { titleFocus.requestFocus() }
    }

    fun addDraft() {
        if (drafts.size >= MaxSubtasks) return
        val id = nextId++
        drafts.add(Draft(id, ""))
        focusDraft = id
    }

    // Focus the title after the sheet's rise starts, so the keyboard doesn't fight the show animation.
    LaunchedEffect(state.isVisible) {
        if (state.isVisible) {
            delay(220)
            runCatching { titleFocus.requestFocus() }
        } else {
            reset()
        }
    }

    MochiSheet(state = state, onDismiss = { reset() }) {
        MochiSheetScaffold(
            header = {
                MochiSheetHeader(
                    title = "New task",
                    navigationIcon = {
                        MochiBarIconButton(
                            onClick = { state.hide() },
                            modifier = Modifier.semantics { contentDescription = "Cancel" },
                        ) { SFIcon(SFIcons.Xmark, size = 20.dp) }
                    },
                    actions = {
                        MochiBarIconButton(
                            onClick = { save(close = true) },
                            enabled = title.isNotBlank(),
                            colors = MochiButtonDefaults.colors(MochiButtonStyle.Filled),
                            modifier = Modifier.semantics { contentDescription = "Add" },
                        ) { SFIcon(SFIcons.Checkmark, size = 20.dp) }
                    },
                )
            },
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        ) {
            Column(Modifier.animateContentSize(spring(dampingRatio = 1f, stiffness = 500f, visibilityThreshold = IntSize(1, 1)))) {
                MochiListCard {
                    SheetField(
                        value = title,
                        onValueChange = { title = it.take(MaxTitle) },
                        placeholder = "New task",
                        indent = false,
                        focusRequester = titleFocus,
                        imeAction = ImeAction.Done,
                        onReturn = { save(close = false) },
                    )
                    drafts.forEachIndexed { i, draft ->
                        key(draft.id) {
                            val focus = remember { FocusRequester() }
                            LaunchedEffect(focusDraft) {
                                if (focusDraft == draft.id) {
                                    runCatching { focus.requestFocus() }
                                    focusDraft = -1
                                }
                            }
                            SheetField(
                                value = draft.text,
                                onValueChange = { v -> drafts[i] = draft.copy(text = v.take(MaxTitle)) },
                                placeholder = "Subtask",
                                indent = true,
                                focusRequester = focus,
                                imeAction = ImeAction.Next,
                                onReturn = { if (draft.text.isBlank()) save(close = false) else addDraft() },
                            )
                        }
                    }
                    if (drafts.size < MaxSubtasks) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = ::addDraft,
                                )
                                .padding(start = MochiListDefaults.RowPadding + 30.dp, end = MochiListDefaults.RowPadding),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SFIcon(SFIcons.PlusCircleFill, tint = cs.primary, size = 20.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                if (drafts.isEmpty()) "Add subtasks" else "Add another subtask",
                                style = MochiTheme.textStyles.body,
                                color = cs.primary,
                                maxLines = 2,
                            )
                        }
                    }
                }
                MochiListSectionFooter("Return saves and starts the next task. Subtasks turn it into a list.")
            }
        }
    }
}

/** A Reminders-style field row: an empty round check (dimmer for subtasks), then a borderless text field. */
@Composable
private fun SheetField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    indent: Boolean,
    focusRequester: FocusRequester,
    imeAction: ImeAction,
    onReturn: () -> Unit,
) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(start = MochiListDefaults.RowPadding + if (indent) 30.dp else 0.dp, end = MochiListDefaults.RowPadding)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundCheck(checked = false, size = if (indent) 20.dp else 22.dp)
        Spacer(Modifier.width(12.dp))
        BasicTextField(
            value = value,
            onValueChange = { v ->
                // Enter on any keyboard (hardware or a keyboard that ignores the IME action) saves instead of a newline.
                if (v.contains('\n')) {
                    onValueChange(v.replace("\n", ""))
                    onReturn()
                } else {
                    onValueChange(v)
                }
            },
            modifier = Modifier.weight(1f).focusRequester(focusRequester),
            textStyle = styles.body.copy(color = cs.onSurface),
            cursorBrush = SolidColor(cs.primary),
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = imeAction),
            keyboardActions = KeyboardActions(onDone = { onReturn() }, onNext = { onReturn() }),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) {
                        Text(placeholder, style = styles.body, color = cs.onSurfaceVariant, maxLines = 1)
                    }
                    inner()
                }
            },
        )
    }
}
