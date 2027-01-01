package com.finnish.app.ui.today

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.currentComposer
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalWindowInfo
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.finnish.app.ui.components.AppHaptics
import com.finnish.app.ui.components.cardCorner
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.effect.overscroll.MochiOverscrollEffect
import ui.feice.mochi.navigation.MochiTitleBarDefaults
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.feedback

/*
 * Peek Tomorrow. v0.48.0 first version; v0.48.1 redesign ("iOS-grade" card + one fluid open / close).
 * Settings > Motion & Effects > Effects > Today > "Peek Tomorrow" (AppSettings.peekTomorrow, default on).
 *
 * Pulling Today down past its top bounces (Mochi's own overscroll, unchanged). Peek Tomorrow fills the gap above the
 * title with a card: tomorrow's date (crisp) and up to 3 tasks seen through tracing paper, on a continuous-corner (G2
 * squircle, Mochi's MochiRoundedRectangle) card with a hairline rim, a lit top edge and a soft baked shadow.
 *  - Focus pull: at the start of the pull the tasks are heavily blurred under a milky veil; as the pull nears the
 *    threshold they come into focus (the blurred copy crossfades into a PROGRESSIVELY blurred copy: sharp at the
 *    bottom, softening toward the top edge where the card tucks under the title bar) and the veil thins.
 *  - Cue: a small ring at the end of the header fills with the pull; at the threshold it fills with the accent, the
 *    chevron flips with a little spring pop, "Pull to open" slides into "Release to open", one crisp haptic tick
 *    (a lighter one backing out). Past the threshold the card drifts on an iOS rubber band (c*d*x / (d + c*x)).
 *  - Release decision (iOS velocity projection): open when armed, or on a quick downward flick from at least 45 % of
 *    the threshold whose projected end passes it; an upward flick always cancels.
 *  - Open: the card hands its exact rect and look to the day sheet, which grows out of it (container transform) starting
 *    with the finger's speed; the sheet's source follows the card live, so the morph is continuous. Close (drag down,
 *    back incl. predictive back scrubbing, scrim tap, x): the sheet shrinks back into the card and tucks up under the
 *    title (the morph is clipped at the bar's edge near the end). See DaySheet for motion blur / catch / back.
 *
 * How it hooks in: the bounce is Mochi's MochiOverscrollEffect, created inside MochiLazyLargeTitleScaffold and not
 * handed out. [PeekAnchor] remembers a marker right before the scaffold; once composed, [findOverscroll] walks the
 * composition's public tooling data from that marker to the first MochiOverscrollEffect below it. Its `offset` is
 * snapshot state, read in the DRAW phase only. Not found (a future Mochi) = the feature does nothing.
 *
 * Performance: the card is baked once per (tomorrow's tasks, width, theme, font) on a background dispatcher: blurs are
 * software box blurs (x3 ~ gaussian) on a few hundred thousand pixels, masked to the squircle. Per frame: 3-4 bitmap
 * draws + 2 texts + a ring, in the card's own layer. The layer is COMPOSED only while the gap is open (v0.48.0 kept a
 * full-screen draw node over the list at all times); at rest and while scrolling mid-list nothing is added.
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
    /** The gesture may open tomorrow: list at top at the finger's down, one finger, nothing else open. */
    var eligible by mutableStateOf(false)
    var multi = false
    var downY = 0f
    var maxDy = 0f
    var gen = 0
    var armed = false
    val arm = Animatable(0f)
    /** The paper has been handed to the day sheet: hidden until the bounce is back at rest. */
    var handoff by mutableStateOf(false)
    var searched = false
    /** Set by [PeekTomorrowLayer]: release with the finger's vertical speed (px/s, down > 0). */
    var onRelease: (Float) -> Unit = {}
    /** The release point for the current card (px of gap): shorter for a short card, at most [Threshold]. */
    var thresholdPx = 0f
    var barBottom = 0f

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

/**
 * The gesture observer: put on the box holding the scaffold (Initial pass, never consumes). [atTop] = the list shows
 * its first row at its very top; [blocked] = something else owns the screen (menu, keyboard, a sheet).
 */
internal fun Modifier.peekRelease(state: PeekState, atTop: () -> Boolean, blocked: () -> Boolean): Modifier =
    onPlaced { state.coords = it }.pointerInput(state) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val gen = state.gen
            state.pressed = true
            state.multi = false
            state.eligible = atTop() && !blocked()
            state.downY = down.position.y
            state.maxDy = 0f
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            var lifted = false
            try {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    if (e.changes.count { it.pressed } > 1) {
                        state.multi = true
                        state.eligible = false
                    }
                    val c = e.changes.firstOrNull { it.id == down.id }
                    if (c != null) {
                        tracker.addPosition(c.uptimeMillis, c.position)
                        state.maxDy = max(state.maxDy, c.position.y - state.downY)
                        if (!c.pressed) lifted = true
                    }
                    if (e.changes.none { it.pressed }) break
                }
            } finally {
                state.pressed = false
            }
            val v = runCatching { tracker.calculateVelocity().y }.getOrDefault(0f)
            // A real one-finger drag from the top, not cancelled by the app going away (a cancel also ends here).
            if (lifted && state.eligible && !state.multi && gen == state.gen && state.maxDy > 24.dp.toPx()) state.onRelease(v)
            state.eligible = false
        }
    }

/** The card: pre-baked bitmaps (card-local px) + live texts. */
private class PaperArt(
    val w: Float,
    val h: Float,
    val pad: Float,
    val shadow: ImageBitmap,
    val soft: ImageBitmap,
    val sharp: ImageBitmap,
    val veil: ImageBitmap,
    val base: Color,
    val outline: Path,
    val date: TextLayoutResult,
    val dateAt: Offset,
    val tagPull: TextLayoutResult,
    val tagRelease: TextLayoutResult,
    val ringAt: Offset,
    val tagEnd: Float,
    val tagY: Float,
    val rtl: Boolean,
    val cornerPx: Float,
    val rim: Color,
    val lit: Color,
    val accent: Color,
    val quiet: Color,
    val dark: Boolean,
)

private val DateFmt = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.getDefault())
private val TimeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())

/** iOS UIScrollView rubber band: c*d*x / (d + c*x). */
private fun rubber(x: Float, d: Float, c: Float = 0.55f): Float = if (x <= 0f) 0f else c * d * x / (d + c * x)

/**
 * The card over the Today page (clipped to the gap the bounce opens under the bar). [day] = tomorrow (epoch day).
 * Always composed while the switch is on, but its drawing node only while the gap is open.
 */
@Composable
internal fun PeekTomorrowLayer(state: PeekState, day: Long, vm: TodayViewModel) {
    val tasks by remember(day) { vm.dayTasks(day) }.collectAsState(initial = null)
    val density = LocalDensity.current
    val dir = LocalLayoutDirection.current
    val measurer = rememberTextMeasurer(cacheSize = 24)
    val colors = MochiTheme.colorScheme
    val dark = colors.isDark
    val styles = MochiTheme.textStyles
    val reduce = mochiReduceMotion()
    val statusTop = WindowInsets.statusBars.getTop(density).toFloat()
    val barBottom = statusTop + with(density) { MochiTitleBarDefaults.Height.toPx() }
    state.barBottom = barBottom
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
    var art by remember { mutableStateOf<PaperArt?>(null) }
    val currentArt by rememberUpdatedState(art)
    val currentReduce by rememberUpdatedState(reduce)
    val currentDay by rememberUpdatedState(day)
    val window = LocalWindowInfo.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    // Going to the background (or the window losing focus) ends any pull: no open from a cancelled gesture.
    DisposableEffect(lifecycle, state) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_PAUSE) {
                state.gen++
                state.eligible = false
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    // Bake the card after the frame that changed it (kept until the new one is ready: never built mid-pull).
    LaunchedEffect(tasks, widthPx, dark, accent, ink, quiet, density, styles, dateLabel, page, corner, dir) {
        val t = tasks ?: return@LaunchedEffect
        if (widthPx <= 0) return@LaunchedEffect
        delay(90)
        val w = widthPx - 2f * with(density) { SideMargin.toPx() }
        if (w < 80f) return@LaunchedEffect
        val built = runCatching {
            buildPaper(measurer, density, dir, w.toInt(), dateLabel, t, styles.subhead, styles.footnote, ink, quiet, accent, page, dark, corner)
        }.getOrNull() ?: return@LaunchedEffect
        art = built
        state.thresholdPx = with(density) { (built.h + TopInset.toPx() + 22.dp.toPx()).coerceIn(MinThreshold.toPx(), Threshold.toPx()) }
    }

    // The threshold: one crisp tick going over (and a lighter one backing out), like the swipe rows.
    LaunchedEffect(state) {
        val hy = with(density) { Hysteresis.toPx() }
        snapshotFlow { state.pull() to state.eligible }.collect { (g, ok) ->
            val t = state.thresholdPx.takeIf { it > 0f } ?: with(density) { Threshold.toPx() }
            val now = when {
                !state.pressed || state.handoff || !ok -> false
                state.armed -> g >= t - hy
                else -> g >= t
            }
            if (g <= 0.5f && state.handoff && !state.pressed) state.handoff = false
            // Lifting the finger ends the arming but keeps the cue as it was (no flash of "Pull to open" on release);
            // it resets once the card is gone.
            if (g <= 0.5f && !state.pressed && state.arm.value != 0f && !state.arm.isRunning) launch { state.arm.snapTo(0f) }
            if (now != state.armed) {
                state.armed = now
                if (state.pressed && ok) {
                    if (!AppHaptics.play(AppHaptics.Kind.Click, if (now) 1f else 0.6f)) feedback.threshold(now)
                }
                if (!now && !state.pressed) return@collect
                launch {
                    if (currentReduce) state.arm.snapTo(if (now) 1f else 0f)
                    else state.arm.animateTo(if (now) 1f else 0f, if (now) spring(0.52f, 900f) else spring(1f, 1100f))
                }
            }
        }
    }

    fun cardTopAt(g: Float, a: PaperArt): Float {
        val t = state.thresholdPx.takeIf { it > 0f } ?: with(density) { Threshold.toPx() }
        val inset = with(density) { TopInset.toPx() }
        if (currentReduce) return barBottom + inset
        // Parallax: the card slides down at ~a third of the page's speed until it is all out, then follows an
        // over-pull on a rubber band.
        val r = (g / (a.h + inset + with(density) { 10.dp.toPx() })).coerceIn(0f, 1f)
        return barBottom + inset - (1f - r) * 0.3f * a.h + rubber(max(0f, g - t), with(density) { 160.dp.toPx() }, 0.35f)
    }

    // Release: iOS-style projection of where the pull was going.
    state.onRelease = release@{ vy ->
        val a = currentArt ?: return@release
        val co = state.coords ?: return@release
        val sheet = daySheet ?: return@release
        // A hand-off whose sheet has long closed never blocks the next pull.
        if (state.handoff && !sheet.open && sheet.progress < 0.01f) state.handoff = false
        if (!co.isAttached || sheet.open || state.handoff || !window.isWindowFocused) return@release
        val g = state.pull()
        val t = state.thresholdPx.takeIf { it > 0f } ?: with(density) { Threshold.toPx() }
        val flickDown = vy > 900f && g >= 0.45f * t && g + vy * 0.1f * 0.5f >= t
        val open = when {
            vy < -350f -> false
            state.armed -> true
            flickDown -> true
            else -> false
        }
        if (!open) {
            scope.launch { state.arm.animateTo(0f, spring(1f, 1100f)) }
            return@release
        }
        if (!state.armed) {
            if (!AppHaptics.play(AppHaptics.Kind.Click, 1f)) feedback.threshold(true)
        }
        val side = with(density) { SideMargin.toPx() }
        val openDay = currentDay
        // The card's rect (window px) now and as it follows the bounce home; tucked under the bar at rest.
        fun source(): Rect {
            val c = state.coords?.takeIf { it.isAttached } ?: return Rect.Zero
            val art2 = currentArt ?: a
            val gg = state.pull()
            val tt = state.thresholdPx.takeIf { it > 0f } ?: t
            val liveTop = cardTopAt(gg, art2)
            val tuckTop = barBottom - art2.h
            val k = smooth(0f, tt * 0.6f, gg)
            val top = tuckTop + (liveTop - tuckTop) * k
            val tl = c.localToWindow(Offset(side, top))
            return Rect(tl.x, tl.y, tl.x + art2.w, tl.y + art2.h)
        }
        fun clip(): Rect {
            val c = state.coords?.takeIf { it.isAttached } ?: return Rect.Zero
            val gg = state.pull()
            val top = c.localToWindow(Offset(0f, barBottom)).y
            val bottom = c.localToWindow(Offset(0f, barBottom + max(0f, gg - with(density) { 6.dp.toPx() }))).y
            return Rect(-1e5f, top, 1e5f, bottom)
        }
        val from = source()
        if (from.width < 4f) return@release
        val look = DaySourceLook(
            base = a.base,
            markSize = Size(a.w, a.h),
            marks = {
                // The card as the page drew it (in focus), without its shadow; the current card when it changed.
                val art2 = currentArt ?: a
                if (currentDay == openDay) drawCardFace(art2, 1f, 1f)
            },
        )
        state.handoff = true
        state.armed = false
        scope.launch { state.arm.snapTo(0f) }
        sheet.show(openDay, from, corner, look)
        sheet.hiddenDay = null
        sheet.sourceFn = ::source
        sheet.sourceClip = ::clip
        sheet.pushBack = true
        // Start the morph with the finger: the sheet's bottom edge travels with the finger's speed.
        val travel = max(1f, (sheet.targetBottom().takeIf { it > 0f } ?: (from.bottom + 600f)) - from.bottom)
        sheet.launchVelocity = if (currentReduce) 0f else (max(0f, vy) / travel).coerceIn(0f, 6f)
    }

    // Composed only while the gap is open and the card has not been handed to the sheet (derived: flips, not frames).
    val visible by remember(state, daySheet) {
        derivedStateOf { state.pull() > 0.5f && !(state.handoff && (daySheet?.progress ?: 0f) > 0.2f) }
    }
    Spacer(
        Modifier
            .fillMaxSize()
            .onPlaced { if (it.size.width != widthPx) widthPx = it.size.width },
    )
    if (visible) {
        Spacer(
            Modifier
                .fillMaxSize()
                .graphicsLayer()
                .drawBehind {
                    val a = currentArt ?: return@drawBehind
                    val t = state.thresholdPx.takeIf { it > 0f } ?: Threshold.toPx()
                    val g = state.pull()
                    if (g < 0.5f) return@drawBehind
                    var alpha = smooth(0f, 22.dp.toPx(), g)
                    if (state.handoff) alpha *= 1f - smooth(0f, 0.16f, daySheet?.progress ?: 1f)
                    if (alpha <= 0.002f) return@drawBehind
                    val clipTop = barBottom
                    val clipBottom = barBottom + g - 6.dp.toPx()
                    if (clipBottom <= clipTop + 1f) return@drawBehind
                    val focus = if (currentReduce) 1f else smooth(0.2f * t, 0.95f * t, g)
                    val lift = state.arm.value
                    val cardTop = cardTopAt(g, a)
                    val left = SideMargin.toPx()
                    val cue = state.eligible || state.armed
                    clipRect(0f, clipTop, size.width, clipBottom) {
                        val s = if (currentReduce) 1f else 1f + 0.012f * lift.coerceIn(0f, 1.3f)
                        scale(s, s, pivot = Offset(size.width / 2f, cardTop)) {
                            translate(left, cardTop) {
                                if (alpha < 0.999f) {
                                    drawIntoCanvas { it.saveLayer(Rect(-a.pad, -a.pad, a.w + a.pad, a.h + a.pad), Paint().apply { this.alpha = alpha }) }
                                }
                                // Shadow deepens a touch when armed (the card lifts).
                                drawImage(a.shadow, Offset(-a.pad, -a.pad + 1.5.dp.toPx() * lift.coerceIn(0f, 1f)), alpha = 0.75f + 0.25f * lift.coerceIn(0f, 1f))
                                drawCardFace(a, focus, if (cue) progressOf(g, t) else -1f, lift)
                                if (alpha < 0.999f) drawIntoCanvas { it.restore() }
                            }
                        }
                        // The Today page's edge lies over the card: a soft shadow just above it.
                        val shade = 18.dp.toPx()
                        val sh = if (a.dark) 0.3f else 0.045f
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0f),
                                0.55f to Color.Black.copy(alpha = sh * alpha * 0.22f),
                                0.85f to Color.Black.copy(alpha = sh * alpha * 0.6f),
                                1f to Color.Black.copy(alpha = sh * alpha),
                                startY = clipBottom - shade,
                                endY = clipBottom,
                            ),
                            topLeft = Offset(0f, clipBottom - shade),
                            size = Size(size.width, shade),
                        )
                    }
                },
        )
    }
}

private fun progressOf(g: Float, t: Float): Float = (g / t).coerceIn(0f, 1f)

/**
 * The card's face in card-local px: tasks (blurred -> in focus), the paper veil, the date, the rim, and the cue
 * (ring + tag) when [progress] >= 0. [lift] = the armed spring (may overshoot 1).
 */
private fun DrawScope.drawCardFace(a: PaperArt, focus: Float, progress: Float, lift: Float = 0f) {
    if (focus < 0.999f) drawImage(a.soft)
    if (focus > 0.001f) drawImage(a.sharp, alpha = focus)
    drawImage(a.veil, alpha = 1f - 0.42f * focus)
    drawText(a.date, topLeft = a.dateAt, alpha = if (a.dark) 0.9f else 0.86f)
    // Rim: hairline + lit top edge.
    drawPath(a.outline, a.rim, style = Stroke(0.5.dp.toPx().coerceAtLeast(1f)))
    val c = a.cornerPx * 0.9f
    drawLine(a.lit, Offset(c, 0.6.dp.toPx()), Offset(a.w - c, 0.6.dp.toPx()), 0.7.dp.toPx())
    if (progress < 0f) return
    val arm = lift
    val armC = arm.coerceIn(0f, 1f)
    // The ring: fills with the pull, becomes an accent disc at the threshold; the chevron flips with a pop.
    val r = 8.dp.toPx()
    val ctr = a.ringAt
    val sw = 1.5.dp.toPx()
    drawCircle(a.quiet.copy(alpha = 0.22f * (1f - armC)), r, ctr, style = Stroke(sw))
    if (progress > 0.001f && armC < 0.999f) {
        drawArc(
            a.accent.copy(alpha = 0.9f * (1f - armC)),
            startAngle = -90f,
            sweepAngle = 360f * progress * (if (a.rtl) -1f else 1f),
            useCenter = false,
            topLeft = ctr - Offset(r, r),
            size = Size(2 * r, 2 * r),
            style = Stroke(sw, cap = StrokeCap.Round),
        )
    }
    val pop = 0.86f + 0.14f * arm
    if (armC > 0.001f) drawCircle(a.accent.copy(alpha = armC), (r + sw / 2f) * pop, ctr)
    val chev = lerp(a.quiet, Color.White, armC)
    rotate(180f * armC, pivot = ctr) {
        val cw = 3.6.dp.toPx() * pop
        val ch = 2.dp.toPx() * pop
        val p = Path().apply {
            moveTo(ctr.x - cw, ctr.y - ch / 1.2f)
            lineTo(ctr.x, ctr.y + ch)
            lineTo(ctr.x + cw, ctr.y - ch / 1.2f)
        }
        drawPath(p, chev.copy(alpha = 0.55f + 0.45f * max(armC, progress)), style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
    // The tag: "Pull to open" slides up and out as "Release to open" slides in.
    val slide = 4.dp.toPx()
    val pullA = (1f - armC) * smooth(0.1f, 0.5f, progress)
    fun tagX(l: TextLayoutResult) = if (a.rtl) a.tagEnd else a.tagEnd - l.size.width
    if (pullA > 0.01f) drawText(a.tagPull, topLeft = Offset(tagX(a.tagPull), a.tagY - slide * armC), alpha = pullA)
    if (armC > 0.01f) drawText(a.tagRelease, topLeft = Offset(tagX(a.tagRelease), a.tagY + slide * (1f - armC)), alpha = armC)
}

private fun smooth(e0: Float, e1: Float, x: Float): Float {
    val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** A continuous-corner (G2) rounded rect path, Mochi's own shape. */
internal fun squirclePath(w: Float, h: Float, radiusPx: Float, density: Density): Path {
    val o = MochiRoundedRectangle(with(density) { min(radiusPx, min(w, h) / 2f).toDp() }).createOutline(Size(w, h), LayoutDirection.Ltr, density)
    return when (o) {
        is Outline.Generic -> Path().apply { addPath(o.path) }
        is Outline.Rounded -> Path().apply { addRoundRect(o.roundRect) }
        is Outline.Rectangle -> Path().apply { addRect(o.rect) }
    }
}

/**
 * Bakes the card. Text layouts and vector drawing on the caller's thread (small); blurs, the progressive mix and the
 * squircle masks on [Dispatchers.Default].
 */
private suspend fun buildPaper(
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
    val rtl = dir == LayoutDirection.Rtl
    val padH = 14.dp.toPx()
    val padTop = 12.dp.toPx()
    val padBottom = 12.dp.toPx()
    val ringR = 8.dp.toPx()
    val maxRows = 3
    val w = width.toFloat()
    fun sx(x: Float, iw: Float) = if (rtl) w - x - iw else x

    val dateLayout = measurer.measure(dateLabel, subhead.copy(color = ink, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = (w * 0.56f).toInt()), density = density, layoutDirection = dir)
    val tagStyle = footnote.copy(color = quiet)
    val tagPull = measurer.measure("Pull to open", tagStyle, maxLines = 1, density = density, layoutDirection = dir)
    val tagRelease = measurer.measure("Release to open", tagStyle.copy(color = accent, fontWeight = FontWeight.SemiBold), maxLines = 1, density = density, layoutDirection = dir)

    val all = tasks.open + tasks.done
    val shown = all.take(maxRows)
    val more = all.size - shown.size
    val headerH = max(dateLayout.size.height.toFloat(), 2 * ringR + 2.dp.toPx())
    val gapAfterHeader = 6.dp.toPx()
    val probe = measurer.measure("Ag", subhead, maxLines = 1, density = density, layoutDirection = dir)
    val rowH = max(24.dp.toPx(), probe.size.height + 7.dp.toPx())
    val moreH = max(18.dp.toPx(), probe.size.height * 0.85f + 4.dp.toPx())
    val bodyH = if (all.isEmpty()) max(24.dp.toPx(), probe.size.height + 6.dp.toPx()) else shown.size * rowH + (if (more > 0) moreH else 0f)
    val hF = padTop + headerH + gapAfterHeader + bodyH + padBottom
    val hI = hF.toInt().coerceAtLeast(8)
    val wI = width
    val pad = 14.dp.toPx().toInt()

    val veilCol = if (dark) Color(0xFF2C2C2E).copy(alpha = 0.6f) else Color.White.copy(alpha = 0.58f)
    val base = veilCol.compositeOver(page)
    val outline = squirclePath(w, hI.toFloat(), cornerPx, density)

    // 1. Tomorrow's rows, sharp, on the page colour (opaque: clean blurs, no dark halos).
    val rows = ImageBitmap(wI, hI)
    CanvasDrawScope().draw(density, dir, Canvas(rows), Size(w, hI.toFloat())) {
        drawRect(page)
        var y = padTop + headerH + gapAfterHeader
        if (all.isEmpty()) {
            val l = measurer.measure("Nothing planned for tomorrow yet", footnote.copy(color = quiet), maxLines = 1, overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = (w - 2 * padH).toInt().coerceAtLeast(1)), density = density, layoutDirection = dir)
            drawText(l, topLeft = Offset(sx(padH, l.size.width.toFloat()), y + (bodyH - l.size.height) / 2f), alpha = 0.9f)
        } else {
            val ringX = padH + 6.dp.toPx()
            val textX = padH + 20.dp.toPx()
            for (t in shown) {
                val cy = y + rowH / 2f
                val rr = 5.5.dp.toPx()
                val ringCol = if (t.done) accent else quiet
                val cx = if (rtl) w - ringX else ringX
                drawCircle(ringCol.copy(alpha = 0.7f), rr, Offset(cx, cy), style = Stroke(1.3.dp.toPx()))
                if (t.done) drawCircle(accent.copy(alpha = 0.6f), rr, Offset(cx, cy))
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
                val tx = sx(textX, tl.size.width.toFloat())
                drawText(tl, topLeft = Offset(tx, cy - tl.size.height / 2f), alpha = if (t.done) 0.7f else 0.92f)
                if (t.done) {
                    val sy = cy + 0.5.dp.toPx()
                    drawLine(quiet.copy(alpha = 0.45f), Offset(tx, sy), Offset(tx + tl.size.width, sy), 1.2.dp.toPx(), StrokeCap.Round)
                }
                if (rl != null) drawText(rl, topLeft = Offset(sx(w - padH - rl.size.width, rl.size.width.toFloat()), cy - rl.size.height / 2f), alpha = 0.85f)
                y += rowH
            }
            if (more > 0) {
                val ml = measurer.measure("+ $more more", footnote.copy(color = quiet), maxLines = 1, density = density, layoutDirection = dir)
                drawText(ml, topLeft = Offset(sx(textX, ml.size.width.toFloat()), y + (moreH - ml.size.height) / 2f), alpha = 0.9f)
            }
        }
    }

    // 2. The tracing paper: a milky veil, lit a touch at the top, fibres and specks.
    val veil = ImageBitmap(wI, hI)
    CanvasDrawScope().draw(density, dir, Canvas(veil), Size(w, hI.toFloat())) {
        drawRect(veilCol)
        drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = if (dark) 0.05f else 0.2f), 0.45f to Color.White.copy(alpha = 0f)))
        val rnd = Random(0x7E1D)
        val fibre = if (dark) Color.White.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.026f)
        val fibreLight = if (dark) Color.White.copy(alpha = 0.028f) else Color.White.copy(alpha = 0.45f)
        val n = (w * hI / (28.dp.toPx() * 28.dp.toPx())).toInt().coerceIn(30, 700)
        repeat(n) {
            val x = rnd.nextFloat() * w
            val yy = rnd.nextFloat() * hI
            val len = (3f + rnd.nextFloat() * 9f) * density.density
            val ang = rnd.nextFloat() * Math.PI.toFloat()
            val dx = kotlin.math.cos(ang) * len
            val dy = kotlin.math.sin(ang) * len
            val bend = (rnd.nextFloat() - 0.5f) * len * 0.5f
            val p = Path().apply {
                moveTo(x, yy)
                quadraticTo(x + dx / 2f - dy / len * bend, yy + dy / 2f + dx / len * bend, x + dx, yy + dy)
            }
            drawPath(p, if (it % 3 == 0) fibreLight else fibre, style = Stroke(0.55f * density.density, cap = StrokeCap.Round))
        }
    }

    // 3. Masks: the squircle (card) and its shadow shape (padded).
    val mask = ImageBitmap(wI, hI)
    CanvasDrawScope().draw(density, dir, Canvas(mask), Size(w, hI.toFloat())) { drawPath(outline, Color.Black) }
    val sw = wI + 2 * pad
    val shH = hI + 2 * pad
    val shadowShape = ImageBitmap(sw, shH)
    CanvasDrawScope().draw(density, dir, Canvas(shadowShape), Size(sw.toFloat(), shH.toFloat())) {
        translate(pad.toFloat(), pad + 2.dp.toPx()) { drawPath(outline, Color.Black) }
    }

    val r1 = 1.4.dp.toPx()
    val r2 = 3.6.dp.toPx()
    val rSoft = 5.5.dp.toPx()
    val rShadow = 6.dp.toPx()
    val shadowA = if (dark) 0.42f else 0.1f

    withContext(Dispatchers.Default) {
        val n = wI * hI
        val sharpPx = IntArray(n).also { rows.asAndroidBitmap().getPixels(it, 0, wI, 0, 0, wI, hI) }
        val b1 = blurRgb(sharpPx, wI, hI, r1)
        val b2 = blurRgb(sharpPx, wI, hI, r2)
        val softPx = blurRgb(b2, wI, hI, rSoft)
        val maskPx = IntArray(n).also { mask.asAndroidBitmap().getPixels(it, 0, wI, 0, 0, wI, hI) }
        // Progressive: top (where the card tucks under the bar) most blurred, bottom sharp.
        val prog = IntArray(n)
        for (y in 0 until hI) {
            val f = y / hI.toFloat()
            val amt = 1f - smooth(0f, 0.5f, f)
            val (lo, hi, k) = if (amt <= 0.5f) Triple(sharpPx, b1, amt * 2f) else Triple(b1, b2, (amt - 0.5f) * 2f)
            val ki = (k * 256).toInt()
            val row = y * wI
            for (x in 0 until wI) {
                val i = row + x
                prog[i] = mix(lo[i], hi[i], ki)
            }
        }
        applyMask(prog, maskPx)
        applyMask(softPx, maskPx)
        val veilPx = IntArray(n).also { veil.asAndroidBitmap().getPixels(it, 0, wI, 0, 0, wI, hI) }
        applyMask(veilPx, maskPx)
        val shPx = IntArray(sw * shH).also { shadowShape.asAndroidBitmap().getPixels(it, 0, sw, 0, 0, sw, shH) }
        val shBlur = blurAlpha(shPx, sw, shH, rShadow, shadowA)
        rows.asAndroidBitmap().setPixels(prog, 0, wI, 0, 0, wI, hI)
        mask.asAndroidBitmap().setPixels(softPx, 0, wI, 0, 0, wI, hI)
        veil.asAndroidBitmap().setPixels(veilPx, 0, wI, 0, 0, wI, hI)
        shadowShape.asAndroidBitmap().setPixels(shBlur, 0, sw, 0, 0, sw, shH)
    }
    rows.prepareToDraw()
    mask.prepareToDraw()
    veil.prepareToDraw()
    shadowShape.prepareToDraw()

    val ringCx = if (rtl) padH + ringR else w - padH - ringR
    val ringCy = padTop + headerH / 2f
    val tagGap = 7.dp.toPx()
    PaperArt(
        w = w,
        h = hI.toFloat(),
        pad = pad.toFloat(),
        shadow = shadowShape,
        soft = mask,
        sharp = rows,
        veil = veil,
        base = base,
        outline = outline,
        date = dateLayout,
        dateAt = Offset(sx(padH, dateLayout.size.width.toFloat()), padTop + (headerH - dateLayout.size.height) / 2f),
        tagPull = tagPull,
        tagRelease = tagRelease,
        ringAt = Offset(ringCx, ringCy),
        tagEnd = if (rtl) ringCx + ringR + tagGap else ringCx - ringR - tagGap,
        tagY = ringCy - tagPull.size.height / 2f,
        rtl = rtl,
        cornerPx = cornerPx,
        rim = if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f),
        lit = Color.White.copy(alpha = if (dark) 0.1f else 0.75f),
        accent = accent,
        quiet = quiet,
        dark = dark,
    )
}

private fun mix(a: Int, b: Int, k: Int): Int {
    val ik = 256 - k
    val r = (((a shr 16) and 0xFF) * ik + ((b shr 16) and 0xFF) * k) shr 8
    val g = (((a shr 8) and 0xFF) * ik + ((b shr 8) and 0xFF) * k) shr 8
    val bl = ((a and 0xFF) * ik + (b and 0xFF) * k) shr 8
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
}

/** Keeps colour, takes alpha from the mask (multiplied with the pixel's own alpha). */
private fun applyMask(px: IntArray, mask: IntArray) {
    for (i in px.indices) {
        val ma = (mask[i] ushr 24) and 0xFF
        val pa = (px[i] ushr 24) and 0xFF
        val a = (ma * pa + 127) / 255
        px[i] = (a shl 24) or (px[i] and 0xFFFFFF)
    }
}

/** Three box passes per axis (~ gaussian with sigma ~ [radius] / 2), RGB of an opaque image. */
private fun blurRgb(src: IntArray, w: Int, h: Int, radius: Float): IntArray {
    val n = w * h
    val r = IntArray(n); val g = IntArray(n); val b = IntArray(n)
    for (i in 0 until n) { val c = src[i]; r[i] = (c shr 16) and 0xFF; g[i] = (c shr 8) and 0xFF; b[i] = c and 0xFF }
    val rad = (radius / 1.6f).toInt().coerceAtLeast(1)
    val tmp = IntArray(n)
    for (ch in arrayOf(r, g, b)) repeat(3) { boxH(ch, tmp, w, h, rad); boxV(tmp, ch, w, h, rad) }
    val out = IntArray(n)
    for (i in 0 until n) out[i] = (0xFF shl 24) or (r[i] shl 16) or (g[i] shl 8) or b[i]
    return out
}

/** Blurs the alpha of [src] into a black shadow of max [strength] alpha. */
private fun blurAlpha(src: IntArray, w: Int, h: Int, radius: Float, strength: Float): IntArray {
    val n = w * h
    val a = IntArray(n) { (src[it] ushr 24) and 0xFF }
    val tmp = IntArray(n)
    val rad = (radius / 1.6f).toInt().coerceAtLeast(1)
    repeat(3) { boxH(a, tmp, w, h, rad); boxV(tmp, a, w, h, rad) }
    return IntArray(n) { ((a[it] * strength).toInt().coerceIn(0, 255)) shl 24 }
}

private fun boxH(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
    val d = 2 * r + 1
    for (y in 0 until h) {
        val row = y * w
        var sum = 0
        for (k in -r..r) sum += src[row + k.coerceIn(0, w - 1)]
        for (x in 0 until w) {
            dst[row + x] = sum / d
            sum += src[row + (x + r + 1).coerceAtMost(w - 1)] - src[row + (x - r).coerceAtLeast(0)]
        }
    }
}

private fun boxV(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
    val d = 2 * r + 1
    for (x in 0 until w) {
        var sum = 0
        for (k in -r..r) sum += src[k.coerceIn(0, h - 1) * w + x]
        for (y in 0 until h) {
            dst[y * w + x] = sum / d
            sum += src[(y + r + 1).coerceAtMost(h - 1) * w + x] - src[(y - r).coerceAtLeast(0) * w + x]
        }
    }
}
