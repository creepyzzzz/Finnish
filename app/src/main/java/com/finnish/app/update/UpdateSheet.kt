package com.finnish.app.update

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.finnish.app.AppGraph
import com.finnish.app.data.AppIcons
import com.finnish.app.ui.icons.SFIcon
import com.finnish.app.ui.icons.SFIcons
import com.finnish.app.ui.settings.AppIconImage
import com.finnish.app.ui.theme.LocalSettings
import ui.feice.mochi.basic.MochiActivityIndicator
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiProgressBar
import ui.feice.mochi.basic.MochiSheet
import ui.feice.mochi.basic.MochiSheetDetent
import ui.feice.mochi.basic.MochiSheetHeader
import ui.feice.mochi.basic.MochiSheetScaffold
import ui.feice.mochi.basic.Text
import ui.feice.mochi.basic.rememberMochiSheetState
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.emphasized

/**
 * v0.18.0: owns the update flow on screen. Runs the automatic check once per launch (after the guide), shows the
 * Mochi sheet whenever the [Updater] wants it, and continues an install when the app comes back from the
 * "Install unknown apps" page. Placed once at the root of NeetApp, above the pages.
 */
@Composable
fun UpdateHost() {
    val context = LocalContext.current
    val updater = remember { AppGraph.get(context).updater }
    val settings = LocalSettings.current
    val sheet = rememberMochiSheetState(detents = listOf(MochiSheetDetent.Medium, MochiSheetDetent.Large))

    // Once per launch, and only after the first-run guide (never a sheet on top of the tour).
    LaunchedEffect(settings.guideDone) {
        if (settings.guideDone) updater.checkOnStart(settings.autoUpdate)
    }
    LaunchedEffect(updater.sheetWanted) { if (updater.sheetWanted) sheet.show() else sheet.hide() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) updater.onResume() }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    // onDismiss: dragged away, scrim or back = Later.
    com.finnish.app.ui.components.SheetSnapFeedback(sheet)
    MochiSheet(state = sheet, onDismiss = { updater.dismiss() }) {
        MochiSheetScaffold(
            header = {
                MochiSheetHeader(
                    title = "Update",
                    actions = {
                        MochiBarIconButton(
                            onClick = { updater.dismiss() },
                            modifier = Modifier.semantics { contentDescription = "Close" },
                        ) { SFIcon(SFIcons.Xmark, size = 18.dp) }
                    },
                )
            },
        ) {
            val phase = updater.phase
            val release = phase.releaseOrNull()
            if (release != null) UpdateBody(updater, phase, release)
        }
    }
}

private fun UpdatePhase.releaseOrNull(): Release? = when (this) {
    is UpdatePhase.Offer -> release
    is UpdatePhase.Downloading -> release
    is UpdatePhase.NeedsPermission -> release
    is UpdatePhase.Installing -> release
    is UpdatePhase.Failed -> release
    else -> null
}

@Composable
private fun UpdateBody(updater: Updater, phase: UpdatePhase, release: Release) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    val icon = AppIcons.byKey(LocalSettings.current.appIcon)
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        // Who and what: the app's own icon, the new version, from -> to and the size (App Store rhythm).
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIconImage(icon, 60.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Finnish ${release.version}", style = styles.titleLarge.emphasized(), color = cs.onSurface, maxLines = 2)
                Spacer(Modifier.height(2.dp))
                val size = if (release.size > 0) " \u00b7 ${formatSize(release.size)}" else ""
                Text("You have ${updater.currentVersion}$size", style = styles.subhead, color = cs.onSurfaceVariant, maxLines = 2)
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("What\u2019s new", style = styles.footnote, color = cs.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .background(MochiListDefaults.colors().container, com.finnish.app.ui.components.cardShape())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ReleaseNotes(release.notes)
        }
        Spacer(Modifier.height(18.dp))
        AnimatedContent(
            targetState = phase.stepKey(),
            transitionSpec = { fadeIn(spring(1f, 500f)) togetherWith fadeOut(spring(1f, 700f)) },
            label = "updateStep",
        ) { step ->
            Column(Modifier.fillMaxWidth()) {
                when (step) {
                    Step.Offer -> Buttons(
                        secondary = "Later" to { updater.dismiss() },
                        primary = "Update" to { updater.start(release) },
                    )
                    Step.Downloading -> {
                        val d = phase as? UpdatePhase.Downloading
                        val total = d?.total ?: -1L
                        val got = d?.bytes ?: 0L
                        MochiProgressBar(progress = if (total > 0) got.toFloat() / total else 0f, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (total > 0) "Downloading ${formatSize(got)} of ${formatSize(total)}" else "Downloading ${formatSize(got)}",
                            style = styles.footnote,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                        )
                        Spacer(Modifier.height(14.dp))
                        Buttons(secondary = "Cancel" to { updater.cancelDownload() }, primary = null)
                    }
                    Step.Installing -> {
                        val verifying = (phase as? UpdatePhase.Installing)?.verifying == true
                        Row(Modifier.fillMaxWidth().heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                            MochiActivityIndicator(size = 18.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                if (verifying) "Checking it\u2019s really Finnish\u2026" else "Android will ask you to confirm the update.",
                                style = styles.subhead,
                                color = cs.onSurfaceVariant,
                                maxLines = 2,
                            )
                        }
                    }
                    Step.Permission -> {
                        Message(
                            SFIcons.Phone,
                            "One-time permission",
                            "Android needs your OK before Finnish can install its own updates. Tap Allow, turn on \u201cAllow from this source\u201d, then come back. The update continues by itself.",
                        )
                        Spacer(Modifier.height(14.dp))
                        Buttons(secondary = "Later" to { updater.dismiss() }, primary = "Allow" to { updater.openInstallPermission() })
                    }
                    Step.Failed -> {
                        Message(SFIcons.Info, "Not updated", (phase as? UpdatePhase.Failed)?.message.orEmpty())
                        Spacer(Modifier.height(14.dp))
                        Buttons(secondary = "Close" to { updater.dismiss() }, primary = "Try again" to { updater.start(release) })
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

private enum class Step { Offer, Downloading, Installing, Permission, Failed }

private fun UpdatePhase.stepKey(): Step = when (this) {
    is UpdatePhase.Downloading -> Step.Downloading
    is UpdatePhase.Installing -> Step.Installing
    is UpdatePhase.NeedsPermission -> Step.Permission
    is UpdatePhase.Failed -> Step.Failed
    else -> Step.Offer
}

@Composable
private fun Buttons(secondary: Pair<String, () -> Unit>?, primary: Pair<String, () -> Unit>?) {
    val cs = MochiTheme.colorScheme
    val body = MochiTheme.textStyles.body.emphasized()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (secondary != null) {
            MochiButton(onClick = secondary.second, style = MochiButtonStyle.Tonal, modifier = Modifier.weight(1f)) {
                Text(secondary.first, style = body, color = cs.primary, maxLines = 1)
            }
        }
        if (primary != null) {
            MochiButton(onClick = primary.second, style = MochiButtonStyle.Filled, modifier = Modifier.weight(1f)) {
                Text(primary.first, style = body, color = cs.onPrimary, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Message(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, text: String) {
    val cs = MochiTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { SFIcon(icon, tint = cs.primary, size = 20.dp) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MochiTheme.textStyles.body.emphasized(), color = cs.onSurface, maxLines = 2)
            Spacer(Modifier.height(2.dp))
            Text(text, style = MochiTheme.textStyles.subhead, color = cs.onSurfaceVariant, maxLines = 6)
        }
    }
}

/**
 * GitHub release notes, rendered simply: # headings, - / * / 1. list items, **bold**, `code`, [links](url) as their
 * text, blank lines as gaps. Everything else is plain text. Empty notes say so.
 */
@Composable
private fun ReleaseNotes(markdown: String) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    val blocks = remember(markdown) { parseNotes(markdown) }
    if (blocks.isEmpty()) {
        Text("Small fixes and improvements.", style = styles.body, color = cs.onSurface, maxLines = 3)
        return
    }
    blocks.forEach { b ->
        when (b) {
            is NoteBlock.Heading -> NoteText(b.text, styles.body.emphasized().copy(color = cs.onSurface), 3, Modifier.padding(top = 4.dp))
            is NoteBlock.Item -> Row(Modifier.fillMaxWidth().padding(start = (b.depth * 14).dp)) {
                Text(b.marker, style = styles.body, color = cs.onSurfaceVariant, maxLines = 1, modifier = Modifier.width(18.dp))
                NoteText(b.text, styles.body.copy(color = cs.onSurface), 12, Modifier.weight(1f))
            }
            is NoteBlock.Para -> NoteText(b.text, styles.body.copy(color = cs.onSurface), 20)
            NoteBlock.Gap -> Spacer(Modifier.height(2.dp))
        }
    }
}

/** Mochi's Text takes plain strings; notes carry bold spans, so they use BasicText with the same Mochi style. */
@Composable
private fun NoteText(text: AnnotatedString, style: androidx.compose.ui.text.TextStyle, maxLines: Int, modifier: Modifier = Modifier) {
    androidx.compose.foundation.text.BasicText(text, modifier = modifier, style = style, maxLines = maxLines, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
}

private sealed interface NoteBlock {
    data class Heading(val text: AnnotatedString) : NoteBlock
    data class Item(val marker: String, val text: AnnotatedString, val depth: Int) : NoteBlock
    data class Para(val text: AnnotatedString) : NoteBlock
    data object Gap : NoteBlock
}

private val Numbered = Regex("^(\\d+)[.)]\\s+(.*)$")

private fun parseNotes(md: String): List<NoteBlock> {
    val out = mutableListOf<NoteBlock>()
    md.replace("\r\n", "\n").lines().forEach { raw ->
        val indent = raw.takeWhile { it == ' ' || it == '\t' }.length
        val line = raw.trim()
        when {
            line.isEmpty() -> if (out.isNotEmpty() && out.last() != NoteBlock.Gap) out += NoteBlock.Gap
            line.startsWith("```") || line.all { it == '-' || it == '*' || it == '_' } && line.length >= 3 -> Unit
            line.startsWith("#") -> out += NoteBlock.Heading(inline(line.trimStart('#').trim()))
            line.startsWith("- ") || line.startsWith("* ") || line.startsWith("+ ") ->
                out += NoteBlock.Item("\u2022", inline(line.substring(2).trim().removePrefix("[ ] ").removePrefix("[x] ")), (indent / 2).coerceAtMost(2))
            Numbered.matches(line) -> Numbered.find(line)!!.let { m -> out += NoteBlock.Item("${m.groupValues[1]}.", inline(m.groupValues[2]), (indent / 2).coerceAtMost(2)) }
            line.startsWith(">") -> out += NoteBlock.Para(inline(line.trimStart('>').trim()))
            else -> out += NoteBlock.Para(inline(line))
        }
    }
    while (out.lastOrNull() == NoteBlock.Gap) out.removeAt(out.lastIndex)
    return out
}

/** **bold** / __bold__, *em* / _em_ (dropped to plain), `code`, [text](url) -> text, ![img](url) -> nothing. */
private fun inline(s: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    val text = s.replace(Regex("!\\[[^\\]]*\\]\\([^)]*\\)"), "").replace(Regex("\\[([^\\]]+)\\]\\([^)]*\\)"), "$1")
    while (i < text.length) {
        when {
            text.startsWith("**", i) || text.startsWith("__", i) -> {
                val mark = text.substring(i, i + 2)
                val end = text.indexOf(mark, i + 2)
                if (end > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(text.substring(i + 2, end)) }
                    i = end + 2
                } else { append(mark); i += 2 }
            }
            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i) { append(text.substring(i + 1, end)); i = end + 1 } else { i++ }
            }
            (text[i] == '*' || text[i] == '_') && i + 1 < text.length && text[i + 1] != ' ' -> {
                val end = text.indexOf(text[i], i + 1)
                if (end > i + 1 && (text[i] == '*' || end + 1 >= text.length || !text[end + 1].isLetterOrDigit())) {
                    append(text.substring(i + 1, end)); i = end + 1
                } else { append(text[i]); i++ }
            }
            else -> { append(text[i]); i++ }
        }
    }
}

internal fun formatSize(bytes: Long): String = when {
    bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1_000_000.0)
    bytes >= 1_000 -> "${bytes / 1_000} KB"
    else -> "$bytes bytes"
}
