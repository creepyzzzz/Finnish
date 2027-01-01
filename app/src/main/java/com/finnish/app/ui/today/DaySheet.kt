package com.finnish.app.ui.today

import ui.feice.mochi.theme.feedback
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.finnish.app.ui.components.paperplane.paperSource
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.finnish.app.ui.components.NeetListCard
import com.finnish.app.ui.components.rowReorder
import com.finnish.app.ui.icons.SFIcon
import com.finnish.app.ui.icons.SFIcons
import com.finnish.app.ui.theme.LocalSettings
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiIconDropdown
import ui.feice.mochi.basic.MochiItem
import ui.feice.mochi.basic.Text
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiListSectionHeader
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.emphasized
import kotlin.math.max
import kotlin.math.min

/**
 * v0.15.0: how the tapped tile / cell looks, so the sheet can start AS that tile (container transform): its body
 * colour, its fill ([fill] covering the bottom [level] of it; level 1 = the whole tile) and its marks (weekday, date,
 * dot), drawn in the tile's own [markSize] and scaled up as they fade out.
 */
@Stable
class DaySourceLook(
    val base: Color,
    val rim: Color = Color.Transparent,
    val fill: Color = Color.Transparent,
    val level: Float = 0f,
    val markSize: androidx.compose.ui.geometry.Size = androidx.compose.ui.geometry.Size.Zero,
    val marks: (androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit)? = null,
)

/**
 * v0.14.0: which day the day sheet shows, and where it grows from (the tapped wheel tile or grid cell, window px).
 * [progress] drives the morph and the page blur behind it (NeetApp reads it in the draw phase only).
 * v0.15.0: [hiddenDay] = the source tile the sheet has taken over (the wheel / grid skip drawing it, in the draw
 * phase) from the tap until the sheet has shrunk back into it.
 */
@Stable
class DaySheetState {
    var day by mutableStateOf<Long?>(null)
        private set
    var open by mutableStateOf(false)
        private set
    var source: Rect = Rect.Zero
        private set
    var sourceCorner = 0f
        private set
    var look: DaySourceLook? = null
        private set
    var hiddenDay by mutableStateOf<Long?>(null)
        internal set
    /** 0 = closed .. 1 = open (the morph); also the blur behind it. */
    var progress by mutableFloatStateOf(0f)
        internal set

    /**
     * v0.48.1: a live source (window px), read every frame of the morph instead of [source] (Peek Tomorrow's card
     * follows the bounce home, then rests tucked under the title bar).
     */
    var sourceFn: (() -> Rect)? = null
    /** v0.48.1: the region (window px) the source is seen through; the morph is clipped to it near progress 0. */
    var sourceClip: (() -> Rect)? = null
    /** v0.48.1: starting speed (progress / s) for the next open or close (a finger's speed); consumed once. */
    var launchVelocity = 0f
    /** v0.48.1: the page behind scales back a little while open (iOS sheet), Peek Tomorrow only. */
    var pushBack by mutableStateOf(false)
    internal var targetBottomPx = 0f

    fun targetBottom(): Float = targetBottomPx

    fun show(day: Long, from: Rect, corner: Float, look: DaySourceLook? = null) {
        this.day = day
        source = from
        sourceCorner = corner
        this.look = look
        sourceFn = null
        sourceClip = null
        pushBack = false
        launchVelocity = 0f
        hiddenDay = if (look != null && from.width > 2f) day else null
        open = true
    }

    fun hide() {
        open = false
    }

    /** v0.48.1: a closing sheet caught by the finger opens again from where it is (velocity-continuous). */
    fun reopen() {
        if (day != null) open = true
    }
}

val LocalDaySheet = staticCompositionLocalOf<DaySheetState?> { null }

private val LongDate = DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault())
private val Weekday = DateTimeFormatter.ofPattern("EEEE", Locale.getDefault())

/*
 * The day sheet. Tapping a past or upcoming day in the date wheel or the day grid opens it.
 * v0.15.0 container transform (Mochi's lightbox model, `mochiLightboxSource` + its open morph: the source registers
 * its window bounds and corner, it is hidden while the overlay owns it, and one shape grows from it): the sheet
 * STARTS as the tapped tile - same rect, corner, body colour, fill and marks - and that one rounded rect grows into
 * the floating sheet (8 dp margins, Settings > Shapes sheet corner) on Mochi's "Present" spring (response 0.42,
 * damping 0.86), its corner on a slower critically damped spring. Inside it, the tile's look gives way to the
 * sheet colour over the first 40 %, the tile's marks scale up and fade out by 28 %, and the sheet's content (its
 * final layout, scaled with the width, in its own cached layer) fades in from 40 % to 90 %. Closing runs the same
 * functions backwards on a critically damped spring (no undershoot past the tile), then the real tile reappears.
 * The page behind blurs and dims with the progress (NeetApp, draw phase). Every frame is draw-phase only: no
 * recomposition, no relayout. Reduce motion = snap. Close = x, scrim tap, back, or drag down.
 */
@Composable
fun DaySheet(state: DaySheetState, vm: TodayViewModel) {
    val reduce = mochiReduceMotion()
    val settings = LocalSettings.current
    val speed = settings.speed.factor
    val density = LocalDensity.current
    val grow = remember { Animatable(0f) }
    val corner = remember { Animatable(0f) }
    val drag = remember { Animatable(0f) }
    var composed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    if (state.open) composed = true
    val feedback = MochiTheme.feedback

    // A spring from Mochi's (response, damping) pair, scaled by Settings > Motion speed.
    fun token(response: Float, damping: Float) = spring<Float>(
        dampingRatio = damping,
        stiffness = (2f * Math.PI.toFloat() * speed / response).let { it * it },
        visibilityThreshold = 0.0005f,
    )

    // v0.48.1 Reduce Motion: a short crossfade instead of a snap.
    val fade = remember { Animatable(if (reduce) 0f else 1f) }
    LaunchedEffect(state.open) {
        val fresh = grow.value < 0.01f
        if (state.open) {
            if (fresh) drag.snapTo(0f)
            feedback.perform(ui.feice.mochi.sound.MochiSoundCue.Rise, scale = 0.7f)
        } else if (composed) {
            feedback.perform(ui.feice.mochi.sound.MochiSoundCue.Settle, scale = 0.6f)
        }
        val target = if (state.open) 1f else 0f
        // v0.48.1: a finger's speed (Peek Tomorrow's release, a drag-down's fling) starts the spring; otherwise the
        // current velocity, so a reversal mid-flight (catch, back cancel) never jumps.
        val v0 = state.launchVelocity
        state.launchVelocity = 0f
        coroutineScope {
            launch {
                if (reduce) {
                    if (state.open) { grow.snapTo(1f); fade.animateTo(1f, androidx.compose.animation.core.tween(180)) }
                    else { fade.animateTo(0f, androidx.compose.animation.core.tween(150)); grow.snapTo(0f) }
                } else {
                    fade.snapTo(1f)
                    grow.animateTo(target, if (state.open) token(0.42f, 0.86f) else token(0.36f, 1f), initialVelocity = if (v0 != 0f) v0 else grow.velocity)
                }
            }
            launch {
                if (reduce) corner.snapTo(target) else corner.animateTo(target, if (state.open) token(0.5f, 1f) else token(0.3f, 1f))
            }
            if (!state.open || !fresh) launch { drag.animateTo(0f, token(0.36f, 1f)) }
        }
        if (!state.open) {
            composed = false
            state.hiddenDay = null
            state.sourceFn = null
            state.sourceClip = null
            state.pushBack = false
        }
    }
    // The page blur follows the morph (draw phase only in NeetApp).
    LaunchedEffect(grow) {
        androidx.compose.runtime.snapshotFlow { grow.value * fade.value }.collect { state.progress = it.coerceIn(0f, 1f) }
    }
    // v0.48.1: predictive back (Android 14+) scrubs the close: the sheet shrinks toward its source with the gesture;
    // letting go finishes the close from there, cancelling springs it back open. Older Android: a plain back.
    androidx.activity.compose.PredictiveBackHandler(enabled = state.open) { events ->
        try {
            events.collect { e ->
                if (!reduce) grow.snapTo(1f - 0.32f * androidx.compose.animation.core.FastOutSlowInEasing.transform(e.progress))
            }
            state.hide()
        } catch (c: kotlinx.coroutines.CancellationException) {
            if (!reduce) scope.launch { grow.animateTo(1f, token(0.42f, 0.86f)) }
            throw c
        }
    }
    if (!composed) return

    val day = state.day ?: return
    val tasks by remember(day) { vm.dayTasks(day) }.collectAsState(initial = DayTasksUi())
    val dark = MochiTheme.colorScheme.isDark
    val sheetColor = MochiDefaults.groupedBackground()
    val margin = with(density) { 8.dp.toPx() }
    val radius = with(density) { settings.sheetRadius.dp.toPx() }
    val status = WindowInsets.statusBars
    val nav = WindowInsets.navigationBars
    val ime = WindowInsets.ime
    val geo = remember { DayGeo() }
    val clip = remember { Path() }

    fun rect(): Rect {
        val a = state.sourceFn?.invoke()?.takeIf { it.width > 0f } ?: state.source
        val t = geo.target
        if (t == Rect.Zero) return t
        if (a == Rect.Zero) return t
        val p = grow.value
        val d = drag.value
        return Rect(
            androidx.compose.ui.util.lerp(a.left, t.left, p),
            androidx.compose.ui.util.lerp(a.top, t.top, p) + d,
            androidx.compose.ui.util.lerp(a.right, t.right, p),
            androidx.compose.ui.util.lerp(a.bottom, t.bottom, p) + d,
        )
    }

    fun rectRadius(r: Rect): Float = min(androidx.compose.ui.util.lerp(state.sourceCorner, radius, corner.value.coerceIn(0f, 1f)), min(r.width, r.height) / 2f)

    val motionBlur = !reduce && android.os.Build.VERSION.SDK_INT >= 31
    val blurCap = with(density) { 10.dp.toPx() }
    Box(
        Modifier
            .fillMaxSize()
            .then(if (reduce) Modifier.graphicsLayer { alpha = fade.value } else Modifier)
            .pointerInput(state) {
                // v0.48.1: catch a closing sheet (finger down on it while it shrinks): it opens again from there.
                awaitEachGesture {
                    val d = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    if (!state.open && grow.value in 0.15f..0.97f && rect().contains(d.position)) {
                        d.consume()
                        state.reopen()
                    }
                }
            },
    ) {
        // Scrim: dims with the morph (the blur itself is on the page, see NeetApp); a tap closes.
        Canvas(
            Modifier
                .fillMaxSize()
                .clickable(remember { MutableInteractionSource() }, indication = null, enabled = state.open) { state.hide() },
        ) {
            val p = grow.value.coerceIn(0f, 1f)
            if (p > 0f) drawRect(Color.Black, alpha = (if (dark) 0.38f else 0.16f) * p)
        }
        val dragState = rememberDraggableState { delta -> scope.launch { drag.snapTo(max(0f, drag.value + delta)) } }
        // v0.48.1 motion blur: while the spring moves the sheet fast, a vertical blur scaled by its speed (px/s x
        // 1/450 s, at most 10 dp); none under the finger, at rest, in Reduce Motion or before Android 12.
        Box(
            Modifier
                .fillMaxSize()
                .then(
                    if (motionBlur) {
                        Modifier.graphicsLayer {
                            val running = grow.isRunning
                            val p = grow.value
                            renderEffect = if (running && p > 0.02f && p < 0.995f) {
                                val t = geo.target
                                val src = state.sourceFn?.invoke()?.takeIf { it.width > 0f } ?: state.source
                                val travel = abs(t.center.y - src.center.y) + abs(t.height - src.height) * 0.5f
                                val r = min(blurCap, abs(grow.velocity) * travel / 450f)
                                if (r > 0.75f) androidx.compose.ui.graphics.BlurEffect(0.01f, r, androidx.compose.ui.graphics.TileMode.Decal) else null
                            } else {
                                null
                            }
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
        Layout(
            content = {
                Box(
                    Modifier
                        .drawWithContent {
                            val b = rect()
                            val t = geo.target
                            if (t == Rect.Zero || b.width <= 0f || b.height <= 0f) return@drawWithContent
                            val p = grow.value.coerceIn(0f, 1f)
                            val local = b.translate(-t.left, -t.top)
                            clip.reset()
                            // v0.48.1: continuous (G2) corners, Mochi's shape, at every size of the morph.
                            clip.addPath(squirclePath(local.width, local.height, rectRadius(b), this), local.topLeft)
                            // v0.48.1: near progress 0 the shape is seen only where its source is (Peek Tomorrow: the gap
                            // under the title bar, so it tucks under the bar's edge).
                            val sc = state.sourceClip?.invoke()
                            val k = smoothStep(0.04f, 0.55f, p)
                            if (sc != null && k < 0.999f && sc.height >= 0f) {
                                // Opens from the source region to the whole window (window px -> local).
                                val ct = androidx.compose.ui.util.lerp(sc.top, 0f, k) - t.top
                                val cb = androidx.compose.ui.util.lerp(sc.bottom, geo.windowH + 1f, k) - t.top
                                if (cb - ct < 0.5f) return@drawWithContent
                                drawContext.canvas.save()
                                drawContext.canvas.clipRect(Rect(-1e5f, ct, 1e5f, cb))
                            }
                            val look = state.look
                            // The container: the tile's own look first, giving way to the sheet colour.
                            val toSheet = if (look == null) 1f else smoothStep(0f, 0.4f, p)
                            val marksAlpha = if (look?.marks == null) 0f else 1f - smoothStep(0f, 0.28f, p)
                            val contentAlpha = smoothStep(0.4f, 0.9f, p)
                            clipPath(clip) {
                                if (look != null && toSheet < 0.999f) {
                                    drawRect(look.base, local.topLeft, local.size)
                                    if (look.level > 0.001f) {
                                        val h = local.height * look.level.coerceIn(0f, 1f)
                                        drawRect(look.fill, androidx.compose.ui.geometry.Offset(local.left, local.bottom - h), androidx.compose.ui.geometry.Size(local.width, h))
                                    }
                                }
                                if (look != null && toSheet < 0.999f && look.rim.alpha > 0f) {
                                    drawPath(clip, look.rim, alpha = 1f - toSheet, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                                }
                                if (toSheet > 0.001f) drawRect(sheetColor, local.topLeft, local.size, alpha = toSheet)
                                if (marksAlpha > 0.001f && look != null && look.markSize.width > 0f) {
                                    // The tile's marks, scaled up with the shape as they fade (a separate layer for the fade).
                                    val ms = look.markSize
                                    val k = min(local.width / ms.width, local.height / ms.height)
                                    val left = local.left + (local.width - ms.width * k) / 2f
                                    val top = local.top + (local.height - ms.height * k) / 2f
                                    drawContext.canvas.saveLayer(local, androidx.compose.ui.graphics.Paint().apply { alpha = marksAlpha })
                                    translate(left, top) { scale(k, k, androidx.compose.ui.geometry.Offset.Zero) { look.marks?.invoke(this) } }
                                    drawContext.canvas.restore()
                                }
                                if (contentAlpha > 0.001f) {
                                    // The sheet's own content keeps its final layout (a cached layer), scaled with the width.
                                    val k = (local.width / t.width).coerceIn(0.01f, 1.2f)
                                    translate(local.left, local.top) {
                                        scale(k, k, androidx.compose.ui.geometry.Offset.Zero) { this@drawWithContent.drawContent() }
                                    }
                                    if (contentAlpha < 0.999f) drawRect(sheetColor, local.topLeft, local.size, alpha = 1f - contentAlpha)
                                }
                            }
                            if (sc != null && k < 0.999f && sc.height >= 0f) drawContext.canvas.restore()
                        }
                        .draggable(
                            dragState,
                            Orientation.Vertical,
                            enabled = state.open,
                            onDragStopped = { v ->
                                val far = drag.value > with(density) { 120.dp.toPx() }
                                if (far || v > 1400f) {
                                    // v0.48.1: the close starts with the finger's speed (toward the source).
                                    val t = geo.target
                                    val src = state.sourceFn?.invoke()?.takeIf { it.width > 0f } ?: state.source
                                    val travel = max(1f, t.bottom - src.bottom)
                                    state.launchVelocity = if (reduce) 0f else -(max(0f, v) / travel).coerceIn(0f, 6f)
                                    state.hide()
                                } else {
                                    drag.animateTo(0f, spring(0.8f, 500f))
                                }
                            },
                        ),
                ) {
                    // Own layer: the morph redraws a cached display list each frame, never the content itself.
                    Box(Modifier.graphicsLayer()) {
                        DayContent(day, tasks, vm, onClose = { state.hide() })
                    }
                }
            },
        ) { m, c ->
            val w = c.maxWidth
            val h = c.maxHeight
            val top = status.getTop(this) + with(density) { 44.dp.toPx() }
            // v0.21.0: rides above the keyboard while the inline subtask field is open.
            val bottom = h - max(max(nav.getBottom(this).toFloat(), ime.getBottom(this).toFloat()), margin) - margin
            val sheetW = (w - margin * 2f).toInt().coerceAtLeast(0)
            val maxH = (bottom - top).toInt().coerceAtLeast(0)
            val p = m.first().measure(Constraints(minWidth = sheetW, maxWidth = sheetW, minHeight = 0, maxHeight = maxH))
            val topY = bottom - p.height
            geo.target = Rect(margin, topY, margin + p.width, bottom)
            state.targetBottomPx = bottom
            geo.windowH = h.toFloat()
            layout(w, h) { p.place(margin.toInt(), topY.toInt()) }
        }
        }
    }
}

private class DayGeo {
    var target by mutableStateOf(Rect.Zero)
    var windowH = 0f
}

private fun smoothStep(e0: Float, e1: Float, x: Float): Float {
    val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** No inline subtask field open in the day sheet. */
private const val NoSub = -1L

/*
 * v0.21.0: the day's list is Today's list. Same rows (TaskRow / TaskGroup / SubtaskRow from TodayScreen), same
 * gestures: tap = tick (badge award, confetti, toast with Undo; a ticked task lingers before it moves to Done), swipe
 * right = Complete / Not done + Edit, swipe left = Delete (toast with Undo) + Subtask, long press = lift and reorder
 * (open and done separately; a list drags with its subtasks), list headers expand / collapse, the inline "Add
 * subtask" field. Edit opens the + sheet (drawn above this sheet since v0.21.0). Unfinished rows keep the Move / Copy
 * menu; today and upcoming days end with "New Task" (the + sheet set to this day); the header's copy button opens Copy
 * Tasks for this day.
 */
@Composable
private fun DayContent(day: Long, data: DayTasksUi, vm: TodayViewModel, onClose: () -> Unit) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    val feedback = MochiTheme.feedback
    val settings = LocalSettings.current
    val addSheet = LocalAddSheet.current
    val copySheet = LocalCopySheet.current
    val confetti = com.finnish.app.ui.components.LocalConfetti.current
    val dayDone = com.finnish.app.ui.components.LocalDayDone.current
    val today = remember(day) { vm.today() }
    val date = remember(day) { LocalDate.ofEpochDay(day) }
    val future = date.isAfter(today)
    val past = date.isBefore(today)
    val isToday = day == today.toEpochDay()
    val tasks = data.all
    val units = tasks.sumOf { t -> (if (t.done) 1.0 else if (t.isList) t.subtasksDone.toDouble() / t.subtasks.size else 0.0) }.toFloat()
    val subtitle = when {
        tasks.isEmpty() -> if (past) "No tasks on this day" else "Nothing planned yet"
        future -> if (tasks.size == 1) "1 task planned" else "${tasks.size} tasks planned"
        else -> "${com.finnish.app.data.DayProgress.format(units)} of ${tasks.size} done"
    }

    // ---- Inline "Add subtask" (Return saves and keeps the field; Return on empty closes it).
    var addTarget by remember(day) { mutableLongStateOf(NoSub) }
    var draft by remember(day) { mutableStateOf("") }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    fun saveSub(): Boolean {
        val text = draft.trim()
        if (text.isEmpty()) return false
        if (addTarget > 0) vm.addSubtask(addTarget, text)
        feedback.perform(ui.feice.mochi.sound.MochiSoundCue.Settle)
        draft = ""
        return true
    }
    fun finishSub() {
        saveSub()
        addTarget = NoSub
        focusManager.clearFocus()
    }
    fun startSubtask(task: TaskUi) {
        draft = ""
        vm.expand(task.id)
        addTarget = task.id
    }

    // ---- Ticks: Today's rules (the day's last tick sets the tick free when the sheet shows today).
    fun finishesWith(id: Long, sub: Long?): Boolean = isToday && tasks.all { t ->
        if (t.id == id) sub == null || t.subtasks.all { it.id == sub || it.done } else t.done
    }
    fun finishDay(sourceId: Long, at: androidx.compose.ui.geometry.Offset): Long {
        val m = dayDone
        return if (m != null && m.full) {
            confetti?.burst(at, com.finnish.app.ui.components.Burst.Normal, tickSound = true, withParticles = false)
            m.start(sourceId, at)
            (com.finnish.app.ui.components.DayDoneBeats.LingerMs / settings.speed.factor).toLong()
        } else {
            confetti?.burst(at, com.finnish.app.ui.components.Burst.Strong, tickSound = true)
            m?.startCalm()
            900L
        }
    }
    fun tickTask(task: TaskUi, at: androidx.compose.ui.geometry.Offset, linger: Boolean = true) {
        if (finishesWith(task.id, null)) {
            vm.setDone(task, true, linger = linger, lingerMs = finishDay(task.id, at))
            return
        }
        confetti?.burst(at, com.finnish.app.ui.components.Burst.Normal, tickSound = true)
        vm.setDone(task, true, linger = linger)
    }
    fun tickSub(task: TaskUi, sub: SubtaskUi, at: androidx.compose.ui.geometry.Offset) {
        val completesList = !task.done && task.subtasks.all { it.id == sub.id || it.done }
        if (completesList && finishesWith(task.id, sub.id)) {
            vm.setSubtaskDone(task, sub, true, lingerMs = finishDay(sub.id, at))
            return
        }
        confetti?.burst(at, if (completesList) com.finnish.app.ui.components.Burst.Normal else com.finnish.app.ui.components.Burst.Small, tickSound = true)
        vm.setSubtaskDone(task, sub, true)
    }
    fun editTask(task: TaskUi) {
        addSheet?.edit(EditTarget(task.id, task.title, task.day.takeIf { it != 0L } ?: day, task.minute, isSub = false))
    }
    fun editSub(task: TaskUi, sub: SubtaskUi) {
        addSheet?.edit(EditTarget(sub.id, sub.title, task.day.takeIf { it != 0L } ?: day, null, isSub = true))
    }

    // ---- Reorder (the RowReorder lift, like Today): open and done each among themselves.
    var order by remember(day) { mutableStateOf<List<Long>?>(null) }
    var doneOrder by remember(day) { mutableStateOf<List<Long>?>(null) }
    fun ordered(list: ImmutableList<TaskUi>, o: List<Long>?): List<TaskUi> {
        if (o == null) return list
        val byId = list.associateBy { it.id }
        return o.mapNotNull { byId[it] } + list.filter { it.id !in o }
    }
    val open = remember(data.open, order) { ordered(data.open, order) }
    val done = remember(data.done, doneOrder) { ordered(data.done, doneOrder) }
    LaunchedEffect(data.open) { if (order != null && data.open.map { it.id } == order) order = null }
    LaunchedEffect(data.done) { if (doneOrder != null && data.done.map { it.id } == doneOrder) doneOrder = null }
    val openReorder = com.finnish.app.ui.components.rememberRowReorderState { from, to ->
        if (from == to) return@rememberRowReorderState
        val ids = open.map { it.id }.toMutableList()
        if (from !in ids.indices || to !in ids.indices) return@rememberRowReorderState
        ids.add(to, ids.removeAt(from))
        order = ids
        vm.reorder(ids)
    }
    val doneReorder = com.finnish.app.ui.components.rememberRowReorderState { from, to ->
        if (from == to) return@rememberRowReorderState
        val ids = done.map { it.id }.toMutableList()
        if (from !in ids.indices || to !in ids.indices) return@rememberRowReorderState
        ids.add(to, ids.removeAt(from))
        doneOrder = ids
        vm.reorder(ids)
    }
    val liftColor = MochiListDefaults.colors().container
    val liftShape = ui.feice.mochi.shape.MochiRoundedRectangle(com.finnish.app.ui.components.cardCorner())

    @Composable
    fun Item(task: TaskUi, index: Int, rows: com.finnish.app.ui.components.RowReorderState, swipeDone: Boolean) {
        CompositionLocalProvider(
            com.finnish.app.ui.components.LocalRowLift provides remember(rows, task.id) { com.finnish.app.ui.components.RowLift { rows.isActive(task.id) } },
            // v0.44.0 Paper Plane: blocks here are the day sheet's own (Undo returns to a row of this surface).
            com.finnish.app.ui.components.paperplane.LocalPaperSurface provides 1,
        ) {
            Column(
                Modifier
                    .rowReorder(rows, task.id, index, liftColor, liftShape, enabled = addTarget == NoSub)
                    .paperSource(task.id, task.title),
            ) {
                val accessory: (@Composable () -> Unit)? = if (!task.done) ({ MoveMenu(task, day, today, vm) }) else null
                val editor: (@Composable () -> Unit)? = if (addTarget == task.id) ({
                    QuickAddRow(
                        value = draft,
                        onValueChange = { draft = it },
                        onReturn = { if (!saveSub()) finishSub() },
                        onFocusLost = { if (draft.isBlank()) addTarget = NoSub },
                    )
                }) else null
                if (task.isList || editor != null) {
                    TaskGroup(
                        task = task,
                        editor = editor,
                        onToggleExpand = { vm.toggleExpanded(task) },
                        onDoneAll = if (swipeDone && !task.done) ({ at -> tickTask(task, at, linger = false) }) else null,
                        onReopen = if (task.done) ({ feedback.toggle(false); vm.reopen(task) }) else null,
                        onEdit = { editTask(task) },
                        onDelete = { vm.delete(task.id) },
                        onStartSubtask = { startSubtask(task) },
                        onTickSub = { sub, at -> tickSub(task, sub, at) },
                        onUntickSub = { sub ->
                            feedback.toggle(false)
                            vm.setSubtaskDone(task, sub, false)
                        },
                        onEditSub = { sub -> editSub(task, sub) },
                        onDeleteSub = { sub -> vm.delete(sub.id) },
                        onReorderSubs = { ids -> vm.reorder(ids) },
                        accessory = accessory,
                    )
                } else {
                    TaskRow(
                        task = task,
                        onTick = { at -> tickTask(task, at) },
                        onUntick = {
                            feedback.toggle(false)
                            vm.setDone(task, false)
                        },
                        onSwipeDone = if (swipeDone) ({ at -> tickTask(task, at, linger = false) }) else null,
                        onReopen = { feedback.toggle(false); vm.reopen(task) },
                        onEdit = { editTask(task) },
                        onDelete = { vm.delete(task.id) },
                        onAddSubtask = if (!task.done) ({ startSubtask(task) }) else null,
                        accessory = accessory,
                    )
                }
            }
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 14.dp),
    ) {
        // Grabber, then the date as the title.
        Box(Modifier.fillMaxWidth().padding(bottom = 6.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(width = 36.dp, height = 5.dp)) {
                drawRoundRect(cs.onSurfaceVariant.copy(alpha = 0.3f), cornerRadius = CornerRadius(size.height / 2f))
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    dayLabel(date, today).let { if (it == "Yesterday" || it == "Tomorrow") it else date.format(Weekday) },
                    style = styles.titleLarge.emphasized(),
                    color = cs.onSurface,
                    maxLines = 1,
                )
                Text("${date.format(LongDate)} · $subtitle", style = styles.subhead, color = cs.onSurfaceVariant, maxLines = 2)
            }
            if (tasks.isNotEmpty() && copySheet != null) {
                // v0.21.0: copy some or all of this day's tasks to another day.
                MochiBarIconButton(onClick = { copySheet.show(day) }, modifier = Modifier.semantics { contentDescription = "Copy tasks" }) {
                    SFIcon(SFIcons.DocOnDoc, size = 18.dp)
                }
                Spacer(Modifier.width(8.dp))
            }
            MochiBarIconButton(onClick = onClose, modifier = Modifier.semantics { contentDescription = "Close" }) {
                SFIcon(SFIcons.Xmark, size = 18.dp)
            }
        }
        if (tasks.isEmpty() && past) {
            Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                Text("Nothing was planned.", style = styles.subhead, color = cs.onSurfaceVariant, maxLines = 2)
            }
        }
        if (isToday && open.isEmpty() && done.isNotEmpty()) {
            com.finnish.app.ui.components.AllDoneBlock("sheet", priority = 1, compact = true)
        }
        // Today and upcoming days: "New Task" at the end of the list (the + sheet, already set to this day).
        val newTask: (@Composable () -> Unit)? = if (!past && addSheet != null) ({
            AddSubtaskRow(
                onClick = { addSheet.show(day) },
                label = "New Task",
                inset = ((MochiListDefaults.LeadingSize - 24.dp) / 2).coerceAtLeast(0.dp),
            )
        }) else null
        if (open.isNotEmpty() || newTask != null) {
            if (open.isNotEmpty()) MochiListSectionHeader(if (future) "Planned" else "Not done")
            val dividers = remember { com.finnish.app.ui.components.SegmentDividers() }
            CompositionLocalProvider(com.finnish.app.ui.components.LocalSegmentDividers provides dividers) {
                NeetListCard(showDividers = !openReorder.isDragging && !dividers.hidden) {
                    open.forEachIndexed { i, t -> key(t.id) { Item(t, i, openReorder, swipeDone = true) } }
                    newTask?.invoke()
                }
            }
        }
        if (done.isNotEmpty() && settings.showCompleted) {
            MochiListSectionHeader("Done")
            val dividers = remember { com.finnish.app.ui.components.SegmentDividers() }
            CompositionLocalProvider(com.finnish.app.ui.components.LocalSegmentDividers provides dividers) {
                NeetListCard(showDividers = !doneReorder.isDragging && !dividers.hidden) {
                    done.forEachIndexed { i, t -> key(t.id) { Item(t, i, doneReorder, swipeDone = false) } }
                }
            }
        }
        // v0.15.0: past days COPY every unfinished task at once (the past day keeps its originals and its count).
        if (open.isNotEmpty() && past) {
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MochiButton(
                    onClick = { vm.copyTo(open.map { it.id }, today) },
                    modifier = Modifier.weight(1f),
                    style = MochiButtonStyle.Filled,
                ) {
                    SFIcon(SFIcons.DocOnDoc, size = 17.dp, tint = cs.onPrimary)
                    Spacer(Modifier.width(6.dp))
                    Text(if (open.size == 1) "Copy to Today" else "Copy all to Today", style = styles.body.emphasized(), color = cs.onPrimary, maxLines = 1)
                }
                MochiButton(
                    onClick = { vm.copyTo(open.map { it.id }, today.plusDays(1)) },
                    style = MochiButtonStyle.Tonal,
                ) {
                    Text("Tomorrow", style = styles.body.emphasized(), color = cs.primary, maxLines = 1)
                }
            }
        }
    }
}

/**
 * The Move / Copy menu on an unfinished row (v0.14.0 / v0.15.0): from a past day it COPIES to Today / Tomorrow (the
 * past day stays as it was); from today or an upcoming day it moves.
 */
@Composable
private fun MoveMenu(task: TaskUi, day: Long, today: LocalDate, vm: TodayViewModel) {
    val cs = MochiTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    val tomorrow = today.plusDays(1)
    val past = day < today.toEpochDay()
    val verb = if (past) "Copy" else "Move"
    val targets = buildList {
        if (day != today.toEpochDay()) add("Today" to today)
        if (day != tomorrow.toEpochDay()) add("Tomorrow" to tomorrow)
    }
    if (targets.isEmpty()) return
    // v0.41.0: Mochi's old menu sounds + haptics (MochiOldFeedback.kt).
    com.finnish.app.ui.components.MenuFeedbackScope { fb ->
    MochiIconDropdown(
        expanded = menu,
        onExpandedChange = { menu = it },
        items = kotlinx.collections.immutable.persistentListOf(
            *targets.map { (label, d) ->
                MochiItem(
                    "$verb to $label",
                    icon = { t -> SFIcon(if (past) SFIcons.DocOnDoc else if (label == "Today") SFIcons.ArrowTurnDownRight else SFIcons.Sunrise, tint = t, size = 18.dp) },
                    onClick = { if (past) vm.copyTo(listOf(task.id), d) else vm.moveTo(listOf(task.id), d) },
                )
            }.toTypedArray(),
        ),
        onItemClick = { _ ->
            fb.chosen(null)
            menu = false
        },
        modifier = Modifier.semantics { contentDescription = "$verb ${task.title}" },
    ) {
        SFIcon(if (past) SFIcons.DocOnDoc else SFIcons.ArrowTurnDownRight, tint = cs.primary, size = 18.dp)
    }
    }
}
