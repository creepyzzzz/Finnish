package com.finnish.app.ui.guide

import ui.feice.mochi.theme.haptic
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.finnish.app.ui.icons.SFIcon
import com.finnish.app.ui.icons.SFIcons
import com.finnish.app.ui.settings.LocalSettingsController
import com.finnish.app.ui.theme.LocalAppColors
import java.time.LocalDate
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.basic.Text
import ui.feice.mochi.navigation.MochiTabScaffoldState
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiTheme

/**
 * Contextual tips (v0.9.0, TipKit rules): each is shown at most once, at most one a day, never on the day the guide
 * ended, never while anything else is up (sheet, menu, dialog, pushed page, keyboard, celebration, the guide), only
 * when its target is really on screen, and it retires for good as soon as its gesture is used (even unseen).
 */
enum class Tip(val bit: Int, val target: String, val tab: Int?, val text: String, val signal: Signal) {
    Swipe(1, Targets.FirstTask, 0, "Swipe a task: right to finish it, left to delete it or add subtasks.", Signal.Swiped),
    Add(2, Targets.Add, 0, "Tap + to add. Press Return and the sheet stays open for the next task.", Signal.AddOpened),
    Tank(16, Targets.Tank, 1, "Tap the bar to stir the fish. Fill a subject to 100% for a surprise.", Signal.TankTapped),
    Labels(8, Targets.Labels, 1, "Column names are short. Press and hold one to see it in full.", Signal.LabelHeld),
    Menu(4, Targets.Menu, 1, "Press ··· and slide onto an option, then let go: one move.", Signal.MenuOpened),
}

@Composable
internal fun TipLayer(guide: GuideController, tabs: MochiTabScaffoldState, blocked: Boolean) {
    val controller = LocalSettingsController.current ?: return
    val density = LocalDensity.current
    val topSafe = WindowInsets.statusBars.getTop(density) + with(density) { 56.dp.toPx() }
    val bottomSafe = WindowInsets.navigationBars.getBottom(density) + with(density) { 96.dp.toPx() }
    var showing by remember { mutableStateOf<Tip?>(null) }
    val origin = remember { arrayOfNulls<LayoutCoordinates>(1) }

    fun today(): Int = LocalDate.now().toEpochDay().toInt()

    // List targets must sit clear of the top bar and the tab bar; tab-bar targets (the +) only need to be on screen
    // (v0.9.0 test pass: the + sits inside the bottom margin, so the Add tip could never show).
    fun onScreen(tip: Tip, r: Rect?, h: Float): Boolean = r != null && r.top >= topSafe &&
        r.bottom <= (if (tip.target == Targets.Add) h else h - bottomSafe + 60f * density.density)

    // Pick at most one tip: conditions must hold for 1.6 s in a row (the screen has settled, the user is idle-ish).
    LaunchedEffect(blocked, tabs.selectedIndex, showing) {
        if (blocked || showing != null) return@LaunchedEffect
        val s = controller.current
        val day = today()
        if (!s.guideDone || day <= s.guideDay || s.tipDay == day) return@LaunchedEffect
        var stable = 0
        var candidate: Tip? = null
        while (stable < 16) {
            delay(100)
            if (guide.blocked || guide.storyRunning) return@LaunchedEffect
            val h = origin[0]?.takeIf { it.isAttached }?.size?.height?.toFloat() ?: return@LaunchedEffect
            val done = controller.current.tipsDone
            val next = Tip.entries.firstOrNull { tip ->
                done and tip.bit == 0 && (tip.tab == null || tip.tab == tabs.selectedIndex) && onScreen(tip, guide.bounds(tip.target), h)
            }
            if (next == null) { stable = 0; candidate = null; continue }
            if (next != candidate) { candidate = next; stable = 0 } else stable++
        }
        val tip = candidate ?: return@LaunchedEffect
        controller.set { it.copy(tipsDone = it.tipsDone or tip.bit, tipDay = day) }
        showing = tip
    }

    Box(Modifier.fillMaxSize().onPlaced { origin[0] = it }) {
        val tip = showing
        if (tip != null) {
            androidx.compose.runtime.key(tip) {
                TipBubble(tip, guide, tabs, blocked, origin) { showing = null }
            }
        }
    }
}

@Composable
private fun TipBubble(
    tip: Tip,
    guide: GuideController,
    tabs: MochiTabScaffoldState,
    blocked: Boolean,
    origin: Array<LayoutCoordinates?>,
    onGone: () -> Unit,
) {
    val reduce = mochiReduceMotion()
    val haptic = MochiTheme.haptic
    val cs = MochiTheme.colorScheme
    val app = LocalAppColors.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val enter = remember { Animatable(0f) }
    var used by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val startTab = remember { tabs.selectedIndex }

    fun leave() {
        if (leaving) return
        leaving = true
        scope.launch {
            if (reduce) enter.snapTo(0f) else enter.animateTo(0f, tween(180))
            onGone()
        }
    }

    LaunchedEffect(Unit) {
        haptic.microTick()
        if (reduce) enter.snapTo(1f) else enter.animateTo(1f, spring(0.62f, 520f))
    }
    // Used while showing: a short "got it" beat, then away. Unused: away after 9 s.
    LaunchedEffect(Unit) {
        GuideBus.signals.first { it == tip.signal }
        used = true
        haptic.confirm()
        delay(1000)
        leave()
    }
    LaunchedEffect(Unit) { delay(9000); leave() }
    // Anything else on screen, a tab change, or the target gone: away (it is retired either way).
    LaunchedEffect(blocked, tabs.selectedIndex) { if (blocked || tabs.selectedIndex != startTab) leave() }

    // Follow the target in the frame loop (lists scroll); hide if it leaves the screen.
    var frame by remember { mutableLongStateOf(0L) }
    val target = remember { arrayOfNulls<Rect>(1) }
    LaunchedEffect(Unit) {
        var missing = 0
        while (true) {
            withFrameNanos { now ->
                val o = origin[0]?.takeIf { it.isAttached }?.positionInRoot() ?: Offset.Zero
                val r = guide.bounds(tip.target)?.translate(-o)
                if (r == null) missing++ else { missing = 0; target[0] = r }
                frame = now
            }
            if (missing > 20) leave()
        }
    }

    val gap = with(density) { 10.dp.toPx() }
    val nub = with(density) { 8.dp.toPx() }
    val side = with(density) { 16.dp.roundToPx() }
    val maxW = with(density) { 340.dp.roundToPx() }
    val placement = remember { FloatArray(3) } // nub x within bubble, 1 = bubble below target, bubble width
    val renderer = remember { TickfishRenderer() }
    val pose = remember { TickfishRenderer.Pose() }
    val usedAt = remember { floatArrayOf(-1f) }
    val fill = MochiDefaults.groupedContainer()

    Layout(
        content = {
            val shape = MochiRoundedRectangle(18.dp)
            Box(
                Modifier
                    .graphicsLayer {
                        @Suppress("UNUSED_EXPRESSION") frame
                        val e = enter.value
                        alpha = e.coerceIn(0f, 1f)
                        val s = 0.6f + 0.4f * e
                        scaleX = s
                        scaleY = s
                        val below = placement[1] > 0.5f
                        transformOrigin = TransformOrigin(
                            (placement[0] / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f),
                            if (below) 0f else 1f,
                        )
                    }
                    .semantics { liveRegion = LiveRegionMode.Polite; contentDescription = "Tip. ${tip.text}" },
            ) {
                // The nub: a small triangle on the side facing the target.
                Canvas(Modifier.matchParentSize()) {
                    val below = placement[1] > 0.5f
                    val x = placement[0].coerceIn(22.dp.toPx(), size.width - 22.dp.toPx())
                    val p = Path()
                    if (below) {
                        p.moveTo(x - nub, 0.5f); p.lineTo(x, -nub + 1f); p.lineTo(x + nub, 0.5f)
                    } else {
                        p.moveTo(x - nub, size.height - 0.5f); p.lineTo(x, size.height + nub - 1f); p.lineTo(x + nub, size.height - 0.5f)
                    }
                    p.close()
                    drawPath(p, fill)
                }
                Row(
                    Modifier
                        .background(MochiDefaults.groupedContainer(), shape)
                        .border(0.5.dp, cs.onSurface.copy(alpha = if (cs.isDark) 0.16f else 0.08f), shape)
                        .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Canvas(Modifier.size(30.dp)) {
                        @Suppress("UNUSED_EXPRESSION") frame
                        val t = (frame / 1e9f)
                        pose.swim = if (reduce) 0f else 0.2f
                        // v0.10.0: the tip's Tickfish bends into a tick once when the gesture is used.
                        if (used && usedAt[0] < 0f) usedAt[0] = t
                        pose.tick = if (reduce || usedAt[0] < 0f) 0f else tickPulse(t - usedAt[0])
                        pose.phase = if (reduce) 0f else t * 5f
                        val c = Offset(size.width / 2f, size.height / 2f + if (used && !reduce) -sin(((t * 1000) % 600) / 600f * 3.14f) * 3.dp.toPx() else 0f)
                        renderer.draw(this, c, size.width, app.accent, if (cs.isDark) androidx.compose.ui.graphics.Color(0xFF0B0B1E) else androidx.compose.ui.graphics.Color(0xFF1C1B4B), pose)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (used) "Nice, you've got it." else tip.text,
                        style = MochiTheme.textStyles.subhead,
                        color = cs.onSurface,
                        maxLines = 5,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Box(
                        Modifier
                            .size(40.dp)
                            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClickLabel = "Close tip") { haptic.lightClick(); leave() }
                            .semantics { contentDescription = "Close tip" },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (used) SFIcon(SFIcons.Checkmark, tint = cs.primary, size = 16.dp)
                        else SFIcon(SFIcons.Xmark, tint = cs.onSurfaceVariant, size = 13.dp)
                    }
                }
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val p = measurables[0].measure(Constraints(maxWidth = min(w - side * 2, maxW)))
        layout(w, h) {
            @Suppress("UNUSED_EXPRESSION") frame
            val t = target[0]
            if (t == null) return@layout
            val below = t.center.y < h * 0.5f
            val y = if (below) t.bottom + gap + nub else t.top - gap - nub - p.height
            val x = (t.center.x - p.width / 2f).coerceIn(side.toFloat(), (w - side - p.width).toFloat())
            placement[0] = t.center.x - x
            placement[1] = if (below) 1f else 0f
            placement[2] = p.width.toFloat()
            p.place(x.toInt(), y.toInt())
        }
    }
}
