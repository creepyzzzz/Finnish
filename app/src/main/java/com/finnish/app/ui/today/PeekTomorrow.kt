package com.finnish.app.ui.today

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.currentComposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.tooling.CompositionData
import androidx.compose.runtime.tooling.CompositionGroup
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.finnish.app.ui.components.AppHaptics
import com.finnish.app.ui.components.cardCorner
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.effect.overscroll.MochiOverscrollEffect
import ui.feice.mochi.navigation.MochiTitleBarDefaults
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.feedback

/*
 * v0.48.0 Peek Tomorrow (round-3 idea #5, "Pull to peek tomorrow"). Settings > Motion & Effects > Effects > Today >
 * "Peek Tomorrow" (AppSettings.peekTomorrow, default on).
 *
 * Pulling Today down past its top already bounces (Mochi's own overscroll: the list slides down on a rubber band,
 * the large title grows a little, it springs back with the finger's speed). This feature keeps all of that exactly and
 * only fills the gap the bounce opens above the title: tomorrow's date and tasks, faint, as if seen through a sheet of
 * tracing paper lying under the page. Pull past [Threshold] (the tag on the paper changes to "Release to open" in the
 * accent colour, one soft threshold tick, the paper lifts a touch) and let go: tomorrow's day sheet grows out of the
 * paper (the day sheet's own container transform, started from the paper's rect and look). Let go before it: the page
 * springs back as before (Mochi's spring, velocity-continuous). A fling into the top shows the paper in the bounce but
 * never opens anything (only a finger on the screen can).
 *
 * How it hooks in: the bounce is Mochi's MochiOverscrollEffect, created inside MochiLazyLargeTitleScaffold and not
 * handed out. [PeekAnchor] remembers a marker right before the scaffold; once composed, [findOverscroll] walks the
 * composition's public tooling data (Composer.compositionData) from that marker to the first MochiOverscrollEffect
 * below it (the scaffold's; it is the first thing the scaffold remembers). Its `offset` is snapshot state, so the paper
 * reads it in the DRAW phase only. Not found (a future Mochi) = the feature simply does nothing.
 *
 * Performance: no recomposition while pulling. The paper (texts under the veil, fibres, edge) is drawn once into a
 * bitmap when tomorrow's tasks / width / theme change (built ahead of time, off the gesture); each frame draws that
 * bitmap clipped to the gap plus two cached tag texts. No RenderEffect, no per-frame blur, no new layers in the list.
 * The release is seen by a non-consuming Initial-pass pointer observer; the threshold by a snapshotFlow on the offset.
 */

/** Gap height (visible pull, px of the bounce) at which a release opens tomorrow. */
private val Threshold = 112.dp
private val MinThreshold = 88.dp
private val Hysteresis = 10.dp
private val SideMargin = 16.dp
private val TopInset = 8.dp

@Stable
internal class PeekState {
    /** The scaffold's bounce, once found. */
    var effect by mutableStateOf<MochiOverscrollEffect?>(null)
    var coords: LayoutCoordinates? = null
    var pressed = false
    var downY = 0f
    var maxDy = 0f
    var armed = false
    val arm = Animatable(0f)
    /** The paper has been handed to the day sheet: hidden until the bounce is back at rest. */
    var handoff by mutableStateOf(false)
    var searched = false
    /** Set by [PeekTomorrowLayer]: opens tomorrow from the paper. */
    var onOpen: () -> Unit = {}
    /** The release point for the current paper (px of gap): shorter for a short paper, at most [Threshold]. */
    var thresholdPx = 0f

    // Last drawn paper geometry (local px), for the hand-off. Plain fields: written in draw, read on release.
    var cardLeft = 0f
    var cardTop = 0f
    var cardW = 0f
    var cardH = 0f
    var clipTop = 0f
    var clipBottom = 0f

    fun pull(): Float = effect?.offset?.y?.coerceAtLeast(0f) ?: 0f
}

private class PeekMarker

/**
 * Wraps the Today scaffold. Always in the tree (so switching Peek Tomorrow on or off never rebuilds the scaffold); it
 * only remembers a marker and, when [enabled], looks up the scaffold's bounce once.
 */
@Composable
internal fun PeekAnchor(state: PeekState, enabled: Boolean, content: @Composable () -> Unit) {
    val marker = remember { PeekMarker() }
    val data = currentComposer.compositionData
    content()
    LaunchedEffect(enabled, state) {
        if (!enabled || state.effect != null || state.searched) return@LaunchedEffect
        // After the first frame (the scaffold is composed and applied), one walk; cheap and once per Today.
        for (i in 0 until 4) {
            delay(48L + i * 200L)
            state.effect = runCatching { findOverscroll(data, marker) }.getOrNull()
            if (state.effect != null) break
        }
        state.searched = true
    }
}

/** First MochiOverscrollEffect remembered under the group holding [marker]. */
private fun findOverscroll(data: CompositionData, marker: Any): MochiOverscrollEffect? {
    fun firstEffect(g: CompositionGroup): MochiOverscrollEffect? {
        for (d in g.data) if (d is MochiOverscrollEffect) return d
        for (c in g.compositionGroups) firstEffect(c)?.let { return it }
        return null
    }
    fun walk(g: CompositionGroup): MochiOverscrollEffect? {
        var holds = false
        for (d in g.data) if (d === marker) { holds = true; break }
        if (holds) {
            for (c in g.compositionGroups) firstEffect(c)?.let { return it }
            return null
        }
        for (c in g.compositionGroups) walk(c)?.let { return it }
        return null
    }
    for (g in data.compositionGroups) walk(g)?.let { return it }
    return null
}

/** The release observer: put on the box holding the scaffold (Initial pass, never consumes). */
internal fun Modifier.peekRelease(state: PeekState, onRelease: () -> Unit): Modifier = pointerInput(state) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        state.pressed = true
        state.downY = down.position.y
        state.maxDy = 0f
        try {
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                val c = e.changes.firstOrNull { it.id == down.id }
                if (c != null) state.maxDy = max(state.maxDy, c.position.y - state.downY)
                if (e.changes.none { it.pressed }) break
            }
        } finally {
            state.pressed = false
        }
        // Only a real downward drag that reached the threshold (a tap during a fling's bounce never opens).
        if (state.armed && state.maxDy > Threshold.toPx() * 0.5f) onRelease()
    }
}

/** The paper's pre-drawn picture and the two live tags. */
private class PaperArt(
    val bitmap: ImageBitmap,
    val base: Color,
    val tagPull: TextLayoutResult,
    val tagRelease: TextLayoutResult,
    val tagRight: Float,
    val tagTop: Float,
)

private class ArtHolder { var art: PaperArt? = null }

private val DateFmt = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.getDefault())
private val TimeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())

/**
 * The paper layer over the Today page (drawn above the scaffold, clipped to the gap the bounce opens under the bar).
 * [day] = tomorrow (epoch day).
 */
@Composable
internal fun PeekTomorrowLayer(state: PeekState, day: Long, vm: TodayViewModel) {
    val tasks by remember(day) { vm.dayTasks(day) }.collectAsState(initial = null)
    val density = LocalDensity.current
    val dir = LocalLayoutDirection.current
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val colors = MochiTheme.colorScheme
    val dark = colors.isDark
    val styles = MochiTheme.textStyles
    val reduce = mochiReduceMotion()
    val statusTop = WindowInsets.statusBars.getTop(density).toFloat()
    val barBottom = statusTop + with(density) { MochiTitleBarDefaults.Height.toPx() }
    val corner = with(density) { cardCorner().toPx() }
    val ink = colors.onSurface
    val quiet = colors.onSurfaceVariant
    val accent = colors.primary
    val page = com.finnish.app.ui.theme.LocalPageVeil.current
    val feedback = MochiTheme.feedback
    val daySheet = LocalDaySheet.current
    val scope = rememberCoroutineScope()
    val dateLabel = remember(day) { LocalDate.ofEpochDay(day).format(DateFmt) }
    var widthPx by remember { mutableStateOf(0) }
    val holder = remember(tasks, widthPx, dark, accent, ink, density, styles, dateLabel, page, corner) { ArtHolder() }
    val currentHolder by rememberUpdatedState(holder)
    val currentReduce by rememberUpdatedState(reduce)

    fun art(): PaperArt? {
        val h = currentHolder
        h.art?.let { return it }
        val t = tasks ?: return null
        if (widthPx <= 0) return null
        val w = widthPx - 2f * with(density) { SideMargin.toPx() }
        if (w < 40f) return null
        val built = buildPaper(measurer, density, dir, w.toInt(), dateLabel, t, styles.subhead, styles.footnote, ink, quiet, accent, page, dark, corner)
        h.art = built
        // Pull far enough to see the whole paper, plus a little: an empty day needs a shorter pull than a full one.
        state.thresholdPx = with(density) { (built.bitmap.height + TopInset.toPx() + 22.dp.toPx()).coerceIn(MinThreshold.toPx(), Threshold.toPx()) }
        return built
    }

    // Build the paper ahead of time, after the frame that changed it (never in the middle of a pull if avoidable).
    LaunchedEffect(holder) {
        delay(120)
        art()
    }

    // The threshold: one soft tick going over (and a lighter one coming back), like the swipe rows.
    LaunchedEffect(state) {
        val hy = with(density) { Hysteresis.toPx() }
        snapshotFlow { state.pull() }.collect { g ->
            val t = state.thresholdPx.takeIf { it > 0f } ?: with(density) { Threshold.toPx() }
            val now = when {
                !state.pressed || state.handoff -> false
                state.armed -> g >= t - hy
                else -> g >= t
            }
            if (g <= 0.5f && state.handoff && !state.pressed) state.handoff = false
            if (now != state.armed) {
                state.armed = now
                if (state.pressed) {
                    if (!AppHaptics.play(AppHaptics.Kind.Click, if (now) 1f else 0.6f)) feedback.threshold(now)
                }
                launch {
                    if (currentReduce) state.arm.snapTo(if (now) 1f else 0f)
                    else state.arm.animateTo(if (now) 1f else 0f, tween(if (now) 160 else 120))
                }
            }
        }
    }

    // Keep the release handler current.
    state.onOpen = {
        val a = art()
        val co = state.coords
        if (a != null && co != null && co.isAttached && daySheet != null && !daySheet.open) {
            val top = max(state.cardTop, state.clipTop)
            val bottom = min(state.cardTop + state.cardH, state.clipBottom)
            if (bottom - top > 4f) {
                val tl = co.localToWindow(Offset(state.cardLeft, top))
                val rect = Rect(tl.x, tl.y, tl.x + state.cardW, tl.y + (bottom - top))
                val shift = state.cardTop - top
                val bmp = a.bitmap
                val look = DaySourceLook(
                    base = a.base,
                    markSize = Size(rect.width, rect.height),
                    marks = {
                        clipRect(0f, 0f, size.width, size.height) { drawImage(bmp, Offset(0f, shift)) }
                    },
                )
                state.handoff = true
                state.armed = false
                scope.launch { state.arm.snapTo(0f) }
                daySheet.show(day, rect, corner, look)
                // The paper is not a wheel tile: nothing on the page should hide for it.
                daySheet.hiddenDay = null
                // Once open, closing tucks the sheet back up under the bar where the paper came from (the paper
                // itself has gone back under the page by then).
                scope.launch {
                    delay(260)
                    var still = 0
                    var last = -1f
                    while (daySheet.open && daySheet.day == day && still < 3) {
                        val p = daySheet.progress
                        still = if (kotlin.math.abs(p - last) < 0.0008f && kotlin.math.abs(p - 1f) < 0.004f) still + 1 else 0
                        last = p
                        delay(16)
                    }
                    if (daySheet.open && daySheet.day == day) {
                        val t = co.takeIf { it.isAttached }?.localToWindow(Offset(state.cardLeft, barBottom)) ?: tl
                        daySheet.show(day, Rect(t.x, t.y, t.x + state.cardW, t.y + with(density) { 6.dp.toPx() }), corner, null)
                    }
                }
            }
        }
    }

    Spacer(
        Modifier
            .fillMaxSize()
            .onPlaced { state.coords = it; if (it.size.width != widthPx) widthPx = it.size.width }
            .drawWithCache {
                val inset = TopInset.toPx()
                val side = SideMargin.toPx()
                val edge = 10.dp.toPx()
                val shade = 18.dp.toPx()
                val shadow = if (dark) 0.3f else 0.045f
                onDrawBehind {
                    val t = state.thresholdPx.takeIf { it > 0f } ?: Threshold.toPx()
                    val g = state.pull()
                    if (g < 0.5f) return@onDrawBehind
                    val a = art() ?: return@onDrawBehind
                    var alpha = smooth(0f, 22.dp.toPx(), g)
                    if (state.handoff) {
                        val p = daySheet?.progress ?: 1f
                        alpha *= 1f - smooth(0f, 0.16f, p)
                    }
                    if (alpha <= 0.002f) return@onDrawBehind
                    val h = a.bitmap.height.toFloat()
                    val lift = state.arm.value
                    val clipTop = barBottom
                    val clipBottom = barBottom + g - 6.dp.toPx()
                    if (clipBottom <= clipTop + 1f) return@onDrawBehind
                    val cardTop = if (currentReduce) {
                        barBottom + inset
                    } else {
                        // Parallax: the paper slides down at ~a third of the page's speed until it is all out, then
                        // drifts a little with an over-pull.
                        val r = (g / (h + inset + edge)).coerceIn(0f, 1f)
                        barBottom + inset - (1f - r) * 0.3f * h + max(0f, g - t) * 0.16f
                    }
                    state.cardLeft = side
                    state.cardTop = cardTop
                    state.cardW = a.bitmap.width.toFloat()
                    state.cardH = h
                    state.clipTop = clipTop
                    state.clipBottom = clipBottom
                    clipRect(0f, clipTop, size.width, clipBottom) {
                        val s = if (currentReduce) 1f else 1f + 0.014f * lift
                        scale(s, s, pivot = Offset(size.width / 2f, cardTop)) {
                            drawImage(a.bitmap, Offset(side, cardTop), alpha = alpha)
                            val tagX = side + a.tagRight
                            val pullA = alpha * (1f - lift)
                            val relA = alpha * lift
                            if (pullA > 0.01f) drawText(a.tagPull, topLeft = Offset(tagX - a.tagPull.size.width, cardTop + a.tagTop), alpha = pullA)
                            if (relA > 0.01f) drawText(a.tagRelease, topLeft = Offset(tagX - a.tagRelease.size.width, cardTop + a.tagTop), alpha = relA)
                        }
                        // The Today page's edge lies over the paper: a soft shadow just above it.
                        // (eased, so it reads as depth, not a line)
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0f),
                                0.55f to Color.Black.copy(alpha = shadow * alpha * 0.22f),
                                0.85f to Color.Black.copy(alpha = shadow * alpha * 0.6f),
                                1f to Color.Black.copy(alpha = shadow * alpha),
                                startY = clipBottom - shade,
                                endY = clipBottom,
                            ),
                            topLeft = Offset(0f, clipBottom - shade),
                            size = Size(size.width, shade),
                        )
                    }
                }
            },
    )
}

private fun smooth(e0: Float, e1: Float, x: Float): Float {
    val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Draws the tracing paper once: tomorrow's tasks (soft, as if under the sheet), the milky veil over them, paper
 * fibres, a lit top edge and a hairline rim; the date sits ON the paper (crisper). The tags are drawn live.
 */
private fun buildPaper(
    measurer: TextMeasurer,
    density: Density,
    dir: LayoutDirection,
    width: Int,
    dateLabel: String,
    tasks: DayTasksUi,
    subhead: TextStyle,
    footnote: TextStyle,
    ink: Color,
    quiet: Color,
    accent: Color,
    page: Color,
    dark: Boolean,
    cornerPx: Float,
): PaperArt = with(density) {
    val padH = 14.dp.toPx()
    val padTop = 11.dp.toPx()
    val rowH = 23.dp.toPx()
    val padBottom = 12.dp.toPx()
    val ringX = padH + 6.dp.toPx()
    val textX = padH + 20.dp.toPx()
    val maxRows = 3

    val dateLayout = measurer.measure(dateLabel, subhead.copy(color = ink, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = (width * 0.62f).toInt()), density = density, layoutDirection = dir)
    val tagStyle = footnote.copy(color = quiet)
    val tagPull = measurer.measure("Pull to open", tagStyle, maxLines = 1, density = density, layoutDirection = dir)
    val tagRelease = measurer.measure("Release to open", tagStyle.copy(color = accent, fontWeight = FontWeight.SemiBold), maxLines = 1, density = density, layoutDirection = dir)

    val all = tasks.open + tasks.done
    val shown = all.take(maxRows)
    val more = all.size - shown.size
    val headerH = dateLayout.size.height.toFloat()
    val gapAfterHeader = 6.dp.toPx()
    val bodyH = when {
        all.isEmpty() -> 22.dp.toPx()
        else -> shown.size * rowH + (if (more > 0) 18.dp.toPx() else 0f)
    }
    val height = (padTop + headerH + gapAfterHeader + bodyH + padBottom).toInt().coerceAtLeast(1)

    val veil = if (dark) Color(0xFF2C2C2E).copy(alpha = 0.64f) else Color.White.copy(alpha = 0.6f)
    val base = veil.compositeOver(page)
    val bmp = ImageBitmap(width, height)
    val corner = cornerPx
    CanvasDrawScope().draw(density, dir, Canvas(bmp), Size(width.toFloat(), height.toFloat())) {
        val w = size.width
        val h = size.height
        val path = androidx.compose.ui.graphics.Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, w, h, androidx.compose.ui.geometry.CornerRadius(corner)))
        }
        clipPath(path) {
            // 1. What is under the paper: tomorrow's rows, soft (a small ring of offset copies stands in for a blur,
            //    drawn once here, never per frame).
            var y = padTop + headerH + gapAfterHeader
            val soft = listOf(0f to 0f) + (0 until 6).map { i ->
                val a = i * (Math.PI / 3.0)
                (kotlin.math.cos(a) * 1.1.dp.toPx()).toFloat() to (kotlin.math.sin(a) * 1.1.dp.toPx()).toFloat()
            }
            fun ghost(layout: TextLayoutResult, at: Offset, strength: Float) {
                drawText(layout, topLeft = at, alpha = 0.5f * strength)
                for (k in 1 until soft.size) drawText(layout, topLeft = at + Offset(soft[k].first, soft[k].second), alpha = 0.12f * strength)
            }
            if (all.isEmpty()) {
                val l = measurer.measure("Nothing planned for tomorrow yet", footnote.copy(color = quiet), maxLines = 1, overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = (w - 2 * padH).toInt().coerceAtLeast(1)), density = density, layoutDirection = dir)
                ghost(l, Offset(padH, y + (22.dp.toPx() - l.size.height) / 2f), 1.45f)
            } else {
                for (t in shown) {
                    val cy = y + rowH / 2f
                    val ringR = 5.5.dp.toPx()
                    val ringCol = if (t.done) accent else quiet
                    drawCircle(ringCol.copy(alpha = 0.55f), ringR, Offset(ringX, cy), style = Stroke(1.3.dp.toPx()))
                    drawCircle(ringCol.copy(alpha = 0.16f), ringR + 0.9.dp.toPx(), Offset(ringX, cy), style = Stroke(1.dp.toPx()))
                    if (t.done) drawCircle(accent.copy(alpha = 0.45f), ringR, Offset(ringX, cy))
                    val right = when {
                        t.isList -> "${t.subtasksDone}/${t.subtasks.size}"
                        t.minute != null -> java.time.LocalTime.of(t.minute / 60, t.minute % 60).format(TimeFmt)
                        else -> null
                    }
                    val rl = right?.let { measurer.measure(it, footnote.copy(color = quiet), maxLines = 1, density = density, layoutDirection = dir) }
                    val rw = rl?.size?.width?.toFloat()?.plus(8.dp.toPx()) ?: 0f
                    val tl = measurer.measure(
                        t.title,
                        subhead.copy(color = if (t.done) quiet else ink),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        constraints = Constraints(maxWidth = (w - textX - padH - rw).toInt().coerceAtLeast(1)),
                        density = density,
                        layoutDirection = dir,
                    )
                    ghost(tl, Offset(textX, cy - tl.size.height / 2f), if (t.done) 0.8f else 1f)
                    if (t.done) {
                        val sy = cy + 0.5.dp.toPx()
                        drawLine(quiet.copy(alpha = 0.35f), Offset(textX, sy), Offset(textX + tl.size.width, sy), 1.2.dp.toPx(), StrokeCap.Round)
                    }
                    if (rl != null) ghost(rl, Offset(w - padH - rl.size.width, cy - rl.size.height / 2f), 0.9f)
                    y += rowH
                }
                if (more > 0) {
                    val ml = measurer.measure("+ $more more", footnote.copy(color = quiet), maxLines = 1, density = density, layoutDirection = dir)
                    ghost(ml, Offset(textX, y + (18.dp.toPx() - ml.size.height) / 2f), 1f)
                }
            }
            // 2. The tracing paper: a milky veil, lit a touch more at the top, with fibres and specks.
            drawRect(veil)
            drawRect(
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = if (dark) 0.05f else 0.22f),
                    0.45f to Color.White.copy(alpha = 0f),
                ),
            )
            val rnd = Random(0x7E1D)
            val fibre = if (dark) Color.White.copy(alpha = 0.045f) else Color.Black.copy(alpha = 0.03f)
            val fibreLight = if (dark) Color.White.copy(alpha = 0.03f) else Color.White.copy(alpha = 0.5f)
            val n = (w * h / (26.dp.toPx() * 26.dp.toPx())).toInt().coerceIn(40, 900)
            repeat(n) {
                val x = rnd.nextFloat() * w
                val yy = rnd.nextFloat() * h
                val len = (3f + rnd.nextFloat() * 9f) * density.density
                val ang = rnd.nextFloat() * Math.PI.toFloat()
                val dx = kotlin.math.cos(ang) * len
                val dy = kotlin.math.sin(ang) * len
                val bend = (rnd.nextFloat() - 0.5f) * len * 0.5f
                val p = androidx.compose.ui.graphics.Path().apply {
                    moveTo(x, yy)
                    quadraticTo(x + dx / 2f - dy / len * bend, yy + dy / 2f + dx / len * bend, x + dx, yy + dy)
                }
                drawPath(p, if (it % 3 == 0) fibreLight else fibre, style = Stroke(0.55f * density.density, cap = StrokeCap.Round))
            }
            repeat(n / 2) {
                drawCircle(fibre, (0.35f + rnd.nextFloat() * 0.5f) * density.density, Offset(rnd.nextFloat() * w, rnd.nextFloat() * h))
            }
            // 3. The date, written on the paper.
            drawText(dateLayout, topLeft = Offset(padH, padTop), alpha = if (dark) 0.82f else 0.78f)
        }
        // 4. Rim: a hairline edge and a lit top line.
        drawPath(path, if (dark) Color.White.copy(alpha = 0.1f) else Color.Black.copy(alpha = 0.07f), style = Stroke(1.dp.toPx()))
        drawLine(Color.White.copy(alpha = if (dark) 0.08f else 0.7f), Offset(corner, 0.75.dp.toPx()), Offset(w - corner, 0.75.dp.toPx()), 0.8.dp.toPx())
    }
    PaperArt(
        bitmap = bmp,
        base = base,
        tagPull = tagPull,
        tagRelease = tagRelease,
        tagRight = width - padH,
        tagTop = padTop + (headerH - tagPull.size.height) / 2f,
    )
}

