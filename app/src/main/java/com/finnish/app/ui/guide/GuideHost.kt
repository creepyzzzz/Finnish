package com.finnish.app.ui.guide

import com.finnish.app.ui.components.show
import ui.feice.mochi.theme.haptic
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.finnish.app.ui.components.Burst
import com.finnish.app.ui.components.ConfettiState
import com.finnish.app.ui.components.GooSwipeRow
import com.finnish.app.ui.components.RoundCheck
import com.finnish.app.ui.components.TaskLine
import com.finnish.app.ui.components.cardCorner
import ui.feice.mochi.shape.MochiRoundedRectangle
import com.finnish.app.ui.icons.SFIcon
import com.finnish.app.ui.icons.SFIcons
import com.finnish.app.ui.settings.LocalSettingsController
import com.finnish.app.ui.theme.AppType
import com.finnish.app.ui.theme.LocalAppColors
import com.finnish.app.ui.theme.LocalSettings
import com.finnish.app.ui.today.AddSheetState
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.list.MochiSwipeAction
import ui.feice.mochi.basic.MochiToastState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.effect.content.MochiBlurRevealText
import ui.feice.mochi.effect.content.MochiBlurRevealUnit
import ui.feice.mochi.haptic.MochiFeedbackKind
import ui.feice.mochi.navigation.MochiNavigator
import ui.feice.mochi.navigation.MochiTabScaffoldState
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.emphasized

/** How a step looks: a full-screen page (intro / finale), a practice card, or a spotlight on the real UI. */
private enum class Kind { Intro, Practice, Spot }

/**
 * The first-run guide (v0.9.0): Tickfish shows the app in ten short beats. Practice beats put a real swipe row and a
 * real round check in a card; spotlight beats cut a hole in a soft scrim around the real control (it morphs on a
 * spring from one target to the next) and the user does the real thing there: the overlay never takes touches
 * outside its own card, so the app under it works as usual. Each beat completes when the gesture really happens
 * ([GuideBus]), with a reaction (haptic confirm, Tickfish hops, the words change), then moves on.
 */
private enum class Step(
    val kind: Kind,
    val target: String?,
    val title: String,
    val body: String,
    val done: String,
    val doneBody: String,
) {
    Welcome(Kind.Intro, null, "Hi, I'm Tickfish.", "Half tick, half fish. I'll show you around Finnish in about a minute, and you'll try each thing yourself.", "", ""),
    Tick(Kind.Practice, null, "Tick a task", "Tap the circle when you finish something.", "One down.", "Every tick counts toward your streak."),
    Swipe(Kind.Practice, null, "Swipe for more", "Swipe the row. Right to finish it, left to delete it or add subtasks.", "Smooth.", "Works on every task and list on Today."),
    Add(Kind.Spot, Targets.Add, "Add your own", "Tap + to add a task. Press Return and the sheet stays open for the next one.", "That's the + sheet.", "Close it any time with the x, or drag it down."),
    SyllabusTab(Kind.Spot, "tab1", "Your syllabus", "All 79 NCERT chapters live here. Tap Syllabus.", "Here it is.", "Each subject keeps its own columns."),
    Ticks(Kind.Spot, Targets.Ticks, "Tick a chapter step", "Each circle is one step of a chapter, like NCERT or notes. Tap to tick, tap again to undo.", "Ticked.", "Tap it again any time to undo."),
    Tank(Kind.Spot, Targets.Tank, "The fish tank", "Every tick fills this bar a little. Tap it to stir the fish.", "They like you.", "Fill a subject to 100% for a surprise."),
    Labels(Kind.Spot, Targets.Labels, "Short labels", "Press and hold a column name to see it in full.", "Got it.", "Long names stay tidy up here."),
    Menu(Kind.Spot, Targets.Menu, "One-move menu", "Press ··· and slide onto an option, then let go. Set your batch order or edit columns here.", "Nice move.", "Press, slide, let go. That's it."),
    SettingsTab(Kind.Spot, "tab2", "Make it yours", "App icons, colours, size and more. Tap Settings.", "All yours.", "Pick one of 16 Tickfish icons under App Icon."),
    Finale(Kind.Intro, null, "You're all set.", "Add the Finnish widget to your home screen to tick tasks without opening the app. Replay this guide any time in Settings.", "", ""),
}

/** Number shown as "n of 9" (the beats between the welcome and the finale). */
private val CountedSteps = Step.entries.size - 2

/**
 * Root host for the guide and the contextual tips. Draw order: just under the celebration and the confetti, above the
 * nav host, sheets and toasts. Hidden (and paused) while anything else is up: a sheet, a menu, a dialog, a pushed
 * page, the keyboard or a celebration.
 */
@Composable
fun GuideHost(
    guide: GuideController,
    tabs: MochiTabScaffoldState,
    nav: MochiNavigator,
    addSheet: AddSheetState,
    toast: MochiToastState,
    confetti: ConfettiState?,
) {
    val controller = LocalSettingsController.current ?: return
    val settings = LocalSettings.current
    var step by rememberSaveable { mutableIntStateOf(-1) }
    val running = step >= 0
    val density = LocalDensity.current
    val imeUp = WindowInsets.ime.getBottom(density) > 0
    val blocked = guide.blocked || nav.canPop || addSheet.open || imeUp
    val haptic = MochiTheme.haptic

    fun today(): Int = LocalDate.now().toEpochDay().toInt()

    fun start(replay: Boolean) {
        if (replay) {
            if (nav.canPop) nav.popTo(0)
            addSheet.hide()
        }
        tabs.select(0)
        step = 0
    }

    fun finish(skipped: Boolean) {
        step = -1
        controller.set { it.copy(guideDone = true, guideDay = today()) }
        if (skipped) {
            haptic.lightClick()
            toast.show(title = "Guide skipped", subtitle = "Replay it any time in Settings", feedback = MochiFeedbackKind.None)
        }
    }

    // First run: once the app has settled. Replay: Settings > Replay guide.
    val currentBlocked by rememberUpdatedState(blocked)
    LaunchedEffect(Unit) {
        delay(1100)
        // Never on top of something the user opened first (the widget's + sheet, a page): wait for it to close.
        androidx.compose.runtime.snapshotFlow { currentBlocked }.first { !it }
        if (!controller.current.guideDone && step < 0) start(replay = false)
    }
    val replays = guide.replayRequests
    LaunchedEffect(replays) { if (replays > 0) { delay(250); start(replay = true) } }
    LaunchedEffect(running) { guide.storyRunning = running }

    // Tips retire as soon as their gesture is used, shown or not.
    LaunchedEffect(Unit) {
        GuideBus.signals.collect { s ->
            val tip = Tip.entries.firstOrNull { it.signal == s } ?: return@collect
            if (controller.current.tipsDone and tip.bit == 0) controller.set { it.copy(tipsDone = it.tipsDone or tip.bit) }
        }
    }

    if (running) {
        Story(
            step = Step.entries[step.coerceIn(0, Step.entries.lastIndex)],
            index = step,
            blocked = blocked,
            guide = guide,
            tabs = tabs,
            addSheet = addSheet,
            confetti = confetti,
            onNext = {
                if (step >= Step.entries.lastIndex) finish(false) else step++
            },
            onSkip = { finish(true) },
        )
    } else if (settings.guideDone) {
        TipLayer(guide = guide, tabs = tabs, blocked = blocked)
    }
}

/** The running story: scrim + spotlight + Tickfish in one Canvas, the step card on top. */
@Composable
private fun Story(
    step: Step,
    index: Int,
    blocked: Boolean,
    guide: GuideController,
    tabs: MochiTabScaffoldState,
    addSheet: AddSheetState,
    confetti: ConfettiState?,
    onNext: () -> Unit,
    onSkip: () -> Unit,
) {
    val reduce = mochiReduceMotion()
    val speed = LocalSettings.current.speed.factor
    val haptic = MochiTheme.haptic
    val cs = MochiTheme.colorScheme
    val app = LocalAppColors.current
    val dark = cs.isDark
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var success by remember(step) { mutableStateOf(false) }
    val currentNext by rememberUpdatedState(onNext)
    val sim = remember { StorySim() }

    fun complete() {
        if (success) return
        success = true
        haptic.confirm()
        sim.hop()
        scope.launch {
            delay(if (reduce) 900 else 1250)
            currentNext()
        }
    }

    // Real gestures complete their beat.
    LaunchedEffect(step) {
        GuideBus.signals.collect { s ->
            when {
                s == Signal.Swiped && step == Step.Swipe -> complete()
                s == Signal.CellTicked && step == Step.Ticks -> complete()
                s == Signal.TankTapped && step == Step.Tank -> complete()
                s == Signal.LabelHeld && step == Step.Labels -> complete()
                s == Signal.MenuOpened && step == Step.Menu -> complete()
            }
        }
    }
    // The + beat completes once the sheet has been opened and closed again (the guide waits while it is up).
    var sheetSeen by remember(step) { mutableStateOf(false) }
    LaunchedEffect(step, addSheet.open) {
        if (step != Step.Add) return@LaunchedEffect
        if (addSheet.open) sheetSeen = true
        else if (sheetSeen) { delay(350); complete() }
    }
    LaunchedEffect(step, tabs.selectedIndex) {
        if (step == Step.SyllabusTab && tabs.selectedIndex == 1) complete()
        if (step == Step.SettingsTab && tabs.selectedIndex == 2) complete()
    }
    // Arrival haptic for each new beat (the finale has its own).
    LaunchedEffect(step) {
        if (step == Step.Finale) {
            delay(250)
            haptic.success()
            sim.flip()
            val w = sim.screenW
            val h = sim.screenH
            if (w > 0f) {
                confetti?.burst(Offset(w * 0.25f, h * 0.62f), Burst.Strong)
                delay(140)
                confetti?.burst(Offset(w * 0.75f, h * 0.62f), Burst.Strong)
            }
        } else if (step != Step.Welcome) {
            haptic.selection()
        }
    }

    BackHandler(enabled = !blocked) { onSkip() }

    // Visibility: fades away while something else is on screen.
    val shown = remember { Animatable(0f) }
    LaunchedEffect(blocked, reduce) {
        val goal = if (blocked) 0f else 1f
        if (reduce) shown.snapTo(goal) else shown.animateTo(goal, if (blocked) tween(140) else spring(1f, 300f))
    }

    // One clock for the scrim, the spotlight and Tickfish (draw phase only).
    var frame by remember { mutableLongStateOf(0L) }
    val cardBox = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val rootBox = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val currentStep by rememberUpdatedState(step)
    LaunchedEffect(reduce, speed) {
        var prev = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (prev == 0L) 0f else ((now - prev) / 1e9f).coerceAtMost(1f / 30f)
                prev = now
                val origin = rootBox[0]?.takeIf { it.isAttached }?.positionInRoot() ?: Offset.Zero
                val st = currentStep
                val target = st.target?.let { guide.bounds(it) }?.translate(-origin)
                val card = cardBox[0]?.takeIf { it.isAttached }?.boundsInRoot()?.translate(-origin)
                sim.step(dt * speed, st, target, card, reduce, density.density) { haptic.microTick() }
                frame = now
            }
        }
    }

    val veil = MochiDefaults.groupedBackground()
    // v0.9.0 test pass: dark mode dims harder (0.72) so the spotlight reads on true-black pages.
    val scrimSpot = if (dark) Color.Black.copy(alpha = 0.72f) else Color.Black.copy(alpha = 0.36f)
    val fish = app.accent
    val eye = if (dark) Color(0xFF0B0B1E) else Color(0xFF1C1B4B)
    val ring = Stroke(2f * density.density)
    val renderer = remember { TickfishRenderer() }
    val scrimPath = remember { Path().apply { fillType = PathFillType.EvenOdd } }

    Box(
        Modifier
            .fillMaxSize()
            .onPlaced { rootBox[0] = it }
            .graphicsLayer { alpha = shown.value },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            @Suppress("UNUSED_EXPRESSION") frame
            sim.screenW = size.width
            sim.screenH = size.height
            val intro = sim.intro
            // Welcome and finale are full pages: the veil ends fully opaque (nothing of the app shows through).
            val scrim = lerp(scrimSpot, veil.copy(alpha = 1f), intro)
            scrimPath.reset()
            scrimPath.addRect(Rect(0f, 0f, size.width, size.height))
            val hole = sim.hole
            if (hole.width > 1f && hole.height > 1f && intro < 0.99f) {
                scrimPath.addRoundRect(RoundRect(hole, CornerRadius(sim.holeCorner)))
            }
            drawPath(scrimPath, scrim)
            // An invitation ring that leaves the cut-out every 1.6 s (flat, thin, fades as it grows).
            if (!reduce && hole.width > 1f && intro < 0.5f && !success) {
                val p = (sim.time % 1.6f) / 1.6f
                val grow = 10f * density.density * p
                val r = hole.inflate(grow)
                drawRoundRect(
                    color = Color.White,
                    topLeft = r.topLeft,
                    size = r.size,
                    cornerRadius = CornerRadius(sim.holeCorner + grow),
                    alpha = 0.55f * (1f - p) * (1f - intro),
                    style = ring,
                )
            }
        }

        if (!blocked) {
            // Practice and intro beats keep taps off the app; spotlight beats leave the app fully usable.
            if (step.kind != Kind.Spot) {
                Box(Modifier.fillMaxSize().pointerInput(step) { awaitEachGesture { awaitFirstDown(); } })
            }
            CardLayout(step, guide) {
                androidx.compose.runtime.key(step) {
                    StepCard(
                        step = step,
                        index = index,
                        success = success,
                        reduce = reduce,
                        modifier = Modifier.onPlaced { cardBox[0] = it },
                        onTick = { at -> confetti?.burst(at, Burst.Normal, tickSound = true); complete() },
                        onSwipeAction = { complete() },
                        onNext = { if (!success) { haptic.lightClick(); currentNext() } },
                        onSkip = onSkip,
                        onWidget = {
                            val mgr = AppWidgetManager.getInstance(context)
                            if (mgr.isRequestPinAppWidgetSupported) {
                                mgr.requestPinAppWidget(ComponentName(context, com.finnish.app.widget.TodayWidgetReceiver::class.java), null, null)
                            }
                        },
                        widgetSupported = remember { AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported },
                    )
                }
            }
        }
        // Tickfish is drawn last, above the step card (it perches on the card's top edge). Canvas takes no touches.
        Canvas(Modifier.fillMaxSize()) {
            @Suppress("UNUSED_EXPRESSION") frame
            renderer.draw(this, sim.fishPos, sim.fishSize, fish, eye, sim.pose, rotation = sim.fishRot, flipX = false)
        }
    }
}

/** Places the card: centred for intro / practice, else above or below its target, inside the safe area. */
@Composable
private fun CardLayout(step: Step, guide: GuideController, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val topSafe = WindowInsets.statusBars.getTop(density) + with(density) { 12.dp.roundToPx() }
    val bottomSafe = WindowInsets.navigationBars.getBottom(density) + with(density) { 16.dp.roundToPx() }
    val gap = with(density) { 32.dp.roundToPx() }
    val maxW = with(density) { 400.dp.roundToPx() }
    val side = with(density) { 16.dp.roundToPx() }
    val origin = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Layout(content = content, modifier = Modifier.fillMaxSize().onPlaced { origin[0] = it }) { measurables, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val cw = min(w - side * 2, maxW)
        val p = measurables.firstOrNull()?.measure(Constraints(maxWidth = cw, maxHeight = h - topSafe - bottomSafe))
        layout(w, h) {
            if (p == null) return@layout
            val x = (w - p.width) / 2
            val o = origin[0]?.takeIf { it.isAttached }?.positionInRoot() ?: Offset.Zero
            val t = step.target?.let { guide.bounds(it) }?.translate(-o)
            val y = when {
                step.kind == Kind.Intro -> (h * 0.42f).toInt().coerceAtMost(h - bottomSafe - p.height).coerceAtLeast(topSafe)
                t == null -> (h - p.height) / 2
                else -> {
                    val below = t.bottom.toInt() + gap
                    val above = t.top.toInt() - gap - p.height
                    val roomBelow = h - bottomSafe - (below + p.height)
                    when {
                        roomBelow >= 0 && t.center.y < h * 0.55f -> below
                        above >= topSafe -> above
                        else -> below.coerceAtMost(h - bottomSafe - p.height)
                    }
                }
            }
            p.place(x, y.coerceIn(topSafe, max(topSafe, h - bottomSafe - p.height)))
        }
    }
}

@Composable
private fun StepCard(
    step: Step,
    index: Int,
    success: Boolean,
    reduce: Boolean,
    modifier: Modifier,
    onTick: (Offset) -> Unit,
    onSwipeAction: () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    onWidget: () -> Unit,
    widgetSupported: Boolean,
) {
    val cs = MochiTheme.colorScheme
    val styles = MochiTheme.textStyles
    val intro = step.kind == Kind.Intro
    // Enter: up from 14 dp, scale 0.94 -> 1 on a soft spring (snap under reduce motion).
    val enter = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) { if (!reduce) enter.animateTo(1f, spring(0.78f, 260f)) }
    val container = if (intro) Color.Transparent else MochiDefaults.groupedContainer()
    Column(
        modifier
            .graphicsLayer {
                val e = enter.value
                // Opaque within the first ~third of the spring (no see-through card while it moves in).
                alpha = (e * 3f).coerceIn(0f, 1f)
                val s = 0.94f + 0.06f * e
                scaleX = s
                scaleY = s
                translationY = (1f - e) * 14.dp.toPx()
            }
            .background(container, MochiRoundedRectangle(cardCorner() + 6.dp))
            .then(
                // Dark mode: a hairline so the card's edge holds against the dimmed true-black page.
                if (!intro && cs.isDark) Modifier.border(0.5.dp, Color.White.copy(alpha = 0.16f), MochiRoundedRectangle(cardCorner() + 6.dp)) else Modifier,
            )
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = if (intro) 8.dp else 18.dp, vertical = if (intro) 4.dp else 16.dp),
        horizontalAlignment = if (intro) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        if (!intro) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "$index of $CountedSteps",
                    style = AppType.rounded(styles.footnote.fontSize),
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                QuietButton("Skip tour", onSkip)
            }
            Spacer(Modifier.height(8.dp))
        }
        val title = if (success && step.done.isNotEmpty()) step.done else step.title
        val body = if (success && step.doneBody.isNotEmpty()) step.doneBody else step.body
        MochiBlurRevealText(
            text = title,
            unit = MochiBlurRevealUnit.Word,
            style = (if (intro) styles.largeTitle else styles.titleLarge.emphasized()).copy(textAlign = if (intro) TextAlign.Center else TextAlign.Start),
            color = cs.onSurface,
            maxLines = 3,
            staggerMillis = 60,
            modifier = if (intro) Modifier else Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        MochiBlurRevealText(
            text = body,
            unit = MochiBlurRevealUnit.Line,
            style = styles.subhead.copy(textAlign = if (intro) TextAlign.Center else TextAlign.Start),
            color = cs.onSurfaceVariant,
            maxLines = 8,
            staggerMillis = 90,
            modifier = if (intro) Modifier else Modifier.fillMaxWidth(),
        )
        when (step) {
            Step.Tick -> { Spacer(Modifier.height(14.dp)); PracticeTick(success, onTick) }
            Step.Swipe -> { Spacer(Modifier.height(14.dp)); PracticeSwipe(success, reduce, onSwipeAction) }
            else -> Unit
        }
        Spacer(Modifier.height(if (intro) 28.dp else 12.dp))
        when (step) {
            Step.Welcome -> {
                MochiButton(onClick = onNext, modifier = Modifier.widthIn(min = 220.dp)) {
                    Text("Show me around", style = styles.body.emphasized(), color = Color.White, maxLines = 1)
                }
                Spacer(Modifier.height(6.dp))
                QuietButton("Skip for now", onSkip)
            }
            Step.Finale -> {
                if (widgetSupported) {
                    MochiButton(onClick = onWidget, style = MochiButtonStyle.Tonal, modifier = Modifier.widthIn(min = 220.dp)) {
                        Text("Add the widget", style = styles.body.emphasized(), color = cs.primary, maxLines = 1)
                    }
                    Spacer(Modifier.height(10.dp))
                }
                MochiButton(onClick = onNext, modifier = Modifier.widthIn(min = 220.dp)) {
                    Text("Start studying", style = styles.body.emphasized(), color = Color.White, maxLines = 1)
                }
            }
            else -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (!success) QuietButton("Next", onNext, emphasized = true)
                else Spacer(Modifier.height(44.dp))
            }
        }
    }
}

@Composable
private fun QuietButton(label: String, onClick: () -> Unit, emphasized: Boolean = false) {
    val cs = MochiTheme.colorScheme
    Box(
        Modifier
            .heightIn(min = 44.dp)
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = if (emphasized) MochiTheme.textStyles.body.emphasized() else MochiTheme.textStyles.body,
            color = if (emphasized) cs.primary else cs.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** A real task row: the real round check, the real confetti. */
@Composable
private fun PracticeTick(done: Boolean, onTick: (Offset) -> Unit) {
    val anchor = remember { arrayOfNulls<LayoutCoordinates>(1) }
    PracticeWell {
        TaskLine(
            title = "Learn Finnish",
            done = done,
            onClick = {
                if (!done) {
                    val c = anchor[0]?.takeIf { it.isAttached }
                    val at = c?.let { it.boundsInRoot().center } ?: Offset.Unspecified
                    onTick(at)
                }
            },
            leading = { RoundCheck(checked = done, modifier = Modifier.onPlaced { anchor[0] = it }) },
        )
    }
}

/** A real swipe row with the real gooey actions; a ghost finger shows the move until the user touches it. */
@Composable
private fun PracticeSwipe(done: Boolean, reduce: Boolean, onAction: () -> Unit) {
    val cs = MochiTheme.colorScheme
    val red = ui.feice.mochi.ios.LocalIosPalette.current.red
    val quiet = LocalAppColors.current.quietAction
    var touched by remember { mutableStateOf(false) }
    val actions = listOf(
        MochiSwipeAction(label = "Delete", color = lerp(quiet, red, 0.14f), contentColor = red, onClick = onAction, icon = { t -> SFIcon(SFIcons.TrashFill, tint = t, size = 20.dp) }),
        MochiSwipeAction(label = "Subtask", color = lerp(quiet, cs.primary, 0.12f), contentColor = cs.primary, onClick = onAction, icon = { t -> SFIcon(SFIcons.ListIndent, tint = t, size = 20.dp) }),
    )
    val leading = listOf(
        MochiSwipeAction(label = "Done", color = cs.primary, onClick = onAction, icon = { t -> SFIcon(SFIcons.Checkmark, tint = t, size = 20.dp) }),
    )
    val ghost = remember { Animatable(0f) }
    LaunchedEffect(touched, reduce) {
        if (touched || reduce) { ghost.snapTo(0f); return@LaunchedEffect }
        delay(700)
        repeat(3) {
            ghost.snapTo(0f)
            ghost.animateTo(1f, tween(1100))
            delay(700)
        }
    }
    PracticeWell(
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                touched = true
            }
        },
    ) {
        Box {
            GooSwipeRow(actions = actions, leadingActions = leading, fullSwipe = false) {
                TaskLine(title = if (done) "Swiped" else "Swipe me either way", done = done, onClick = {}, leading = { RoundCheck(checked = done) })
            }
            // Ghost finger: a flat disc that presses, slides left 96 dp and lifts.
            Canvas(Modifier.matchParentSize()) {
                val p = ghost.value
                if (p <= 0f || p >= 1f) return@Canvas
                val press = smooth((p / 0.15f))
                val lift = 1f - smooth((p - 0.8f) / 0.2f)
                val move = smooth((p - 0.15f) / 0.6f)
                val x = size.width * 0.78f - move * 96.dp.toPx()
                val y = size.height / 2f
                val r = 15.dp.toPx() * (1f - press * 0.12f)
                drawCircle(cs.onSurface, radius = r, center = Offset(x, y), alpha = 0.16f * press * lift)
                drawCircle(cs.onSurface, radius = r, center = Offset(x, y), alpha = 0.32f * press * lift, style = Stroke(1.dp.toPx()))
            }
        }
    }
}

@Composable
private fun PracticeWell(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .background(MochiDefaults.groupedBackground(), MochiRoundedRectangle(cardCorner()))
            .padding(8.dp),
    ) {
        val inner = MochiRoundedRectangle((cardCorner() - 8.dp).coerceAtLeast(8.dp))
        Box(Modifier.fillMaxWidth().graphicsLayer { clip = true; shape = inner }.background(MochiDefaults.groupedContainer())) { content() }
    }
}

private fun smooth(x: Float): Float { val t = x.coerceIn(0f, 1f); return t * t * (3f - 2f * t) }

/**
 * Spotlight + Tickfish physics. Springs are integrated by hand so a moving target (a scrolling list, a tab bar that
 * slides) is followed continuously, with momentum, instead of restarting an animation every frame.
 */
private class StorySim {
    var screenW = 0f
    var screenH = 0f
    var time = 0f
        private set
    var intro = 1f
        private set
    var hole = Rect.Zero
        private set
    var holeCorner = 0f
        private set
    var fishPos = Offset.Zero
        private set
    var fishSize = 0f
        private set
    var fishRot = 0f
        private set
    val pose = TickfishRenderer.Pose().apply { draw = 0f; eyePop = 0f }

    private val e = FloatArray(4) // hole l t r b
    private val ev = FloatArray(4)
    private var corner = 0f
    private var fx = Float.NaN
    private var fy = 0f
    private var fvx = 0f
    private var fvy = 0f
    private var fs = 0f
    private var hopY = 0f
    private var hopV = 0f
    private var spin = 0f
    private var baseRot = 0f
    private var spinGoal = 0f
    private var landed = false
    private var lastStep: Step? = null
    private var drawT = 0f
    private var blinkAt = 3f

    private var tickAt = -10f
    fun hop() { hopV = -520f; tickAt = time }
    fun flip() { spinGoal += 360f; hopV = -680f; tickAt = time }

    fun step(dt: Float, step: Step, target: Rect?, card: Rect?, reduce: Boolean, d: Float, onLand: () -> Unit) {
        if (screenW <= 0f) return
        time += dt
        if (step != lastStep) { lastStep = step; landed = false }
        val introGoal = if (step.kind == Kind.Intro) 1f else 0f
        intro = if (reduce) introGoal else intro + (introGoal - intro) * min(1f, dt * 7f)

        // Hole goal: the target padded, or a zero-size point (no hole) at the card / screen centre.
        val goal: Rect = if (step.kind == Kind.Spot && target != null) {
            val pad = 8f * d
            val r = target.inflate(pad)
            val minS = 48f * d
            Rect(
                r.center.x - max(r.width, minS) / 2f, r.center.y - max(r.height, minS) / 2f,
                r.center.x + max(r.width, minS) / 2f, r.center.y + max(r.height, minS) / 2f,
            )
        } else {
            val c = card?.center ?: Offset(screenW / 2f, screenH / 2f)
            Rect(c, c)
        }
        val goalCorner = min(goal.height / 2f, if (step.target?.startsWith("tab") == true || step == Step.Add) goal.height / 2f else 18f * d)
        val g = floatArrayOf(goal.left, goal.top, goal.right, goal.bottom)
        if (reduce || hole == Rect.Zero) {
            for (i in 0..3) { e[i] = g[i]; ev[i] = 0f }
            corner = goalCorner
        } else {
            val k = 260f
            val c = 2f * 0.84f * sqrt(k)
            var left = dt
            while (left > 0f) {
                val h = min(left, 1f / 240f)
                for (i in 0..3) {
                    ev[i] += (-k * (e[i] - g[i]) - c * ev[i]) * h
                    e[i] += ev[i] * h
                }
                left -= h
            }
            corner += (goalCorner - corner) * min(1f, dt * 10f)
        }
        hole = Rect(min(e[0], e[2]), min(e[1], e[3]), max(e[0], e[2]), max(e[1], e[3]))
        holeCorner = corner.coerceAtMost(min(hole.width, hole.height) / 2f).coerceAtLeast(0f)
        if (!landed && step.kind == Kind.Spot && target != null) {
            val dist = abs(e[0] - g[0]) + abs(e[1] - g[1]) + abs(e[2] - g[2]) + abs(e[3] - g[3])
            if (dist < 3f * d) { landed = true; if (!reduce) onLand() }
        }

        // Tickfish: big and centred above the intro text; perched on the card's top-left corner otherwise.
        // v0.12.0: about 1.8x the v0.10.0 perch size (46 -> 82 dp), still left of the card's text.
        val big = step.kind == Kind.Intro
        val sizeGoal = (if (big) min(150f * d, screenW * 0.4f) else min(82f * d, screenW * 0.24f))
        val posGoal = when {
            big -> Offset(screenW / 2f, (card?.top ?: (screenH * 0.42f)) - sizeGoal * 0.62f)
            card != null -> Offset(card.left + sizeGoal * 0.62f, max(card.top - sizeGoal * 0.3f, sizeGoal * 0.55f)) // sits on the card's top edge, clear of its first line
            else -> Offset(screenW / 2f, screenH / 2f)
        }
        val newStep = step != fishStep
        fishStep = step
        if (fx.isNaN() || reduce) {
            fx = posGoal.x; fy = posGoal.y; fvx = 0f; fvy = 0f; fs = sizeGoal
            hd = RestHeading; hw = 0f; sp = 0f; traveling = false
            wanderGx = posGoal.x; wanderGy = posGoal.y; wStarted = false
        } else {
            // A new beat, or the perch itself moved far (scroll, layout) while it patrols: plan a fresh swim there.
            // v0.13.0: while a box is up the fish swims lazy laps near it, so its distance from the perch alone
            // never re-plans a trip; only the perch moving does.
            val off = hypot(posGoal.x - fx, posGoal.y - fy)
            val perchMoved = hypot(posGoal.x - wanderGx, posGoal.y - wanderGy) > 44f * d
            if ((newStep && off > 24f * d) || (!traveling && perchMoved)) planTrip(posGoal.x, posGoal.y, d)
            var left = dt
            while (left > 0f) {
                val h = min(left, 1f / 240f)
                if (traveling) swimStep(h, posGoal.x, posGoal.y, d) else wanderStep(h, posGoal.x, posGoal.y, d, card, big)
                left -= h
            }
            fs += (sizeGoal - fs) * min(1f, dt * 4.5f)
        }
        // Hop (success) and spin (finale).
        hopV += (-160f * hopY - 14f * hopV) * dt
        hopY += hopV * dt
        spin += (spinGoal - spin) * min(1f, dt * 4f)
        if (spinGoal != 0f && abs(spinGoal - spin) < 0.5f) { spin = 0f; spinGoal = 0f }

        // Swimming (v0.12.0): the body wave and tail beat follow the speed; the body bends into turns.
        val v = sp / d // dp per second
        val swimming = (v / 340f).coerceIn(0f, 1f)
        pose.swim = if (reduce) 0f else 0.2f + swimming * 0.8f
        pose.phase += dt * (4.2f + swimming * 15f + min(abs(hw), 4f) * 1.2f)
        if (pose.phase > 6283f) pose.phase -= 6283.1853f
        val seg = fs * 0.92f / KoiSegments
        val bendGoal = if (reduce) 0f else (-hw * seg / max(sp, 90f * d)).coerceIn(-0.16f, 0.16f)
        pose.turn += (bendGoal - pose.turn) * min(1f, dt * 10f)
        pose.wag = if (reduce) 0f else (hw * 0.035f).coerceIn(-0.18f, 0.18f)
        baseRot = hd * 180f / PI.toFloat() - TickfishHeading
        // Draws itself in on the welcome; the eye pops at the end.
        drawT = if (reduce) 1f else min(1f, drawT + dt / 0.9f)
        pose.draw = smooth(drawT)
        val eyeT = ((drawT - 0.9f) / 0.1f).coerceIn(0f, 1f)
        pose.eyePop = if (reduce) 1f else eyeT * (1f + 0.35f * sin(eyeT * PI.toFloat()))
        pose.squash = if (reduce) 0f else (-hopV / 900f).coerceIn(-0.8f, 0.8f)
        // v0.10.0: straight by default; a finished step bends it into the tick for a moment, then it relaxes.
        pose.tick = if (reduce) 0f else tickPulse(time - tickAt)
        if (!reduce && time > blinkAt) {
            val bt = time - blinkAt
            pose.blink = if (bt < 0.16f) sin(bt / 0.16f * PI.toFloat()) else 0f
            if (bt >= 0.16f) blinkAt = time + 3f + (time * 7.3f % 2f)
        }
        fishPos = Offset(fx, fy + hopY * d)
        fishSize = fs
        fishRot = baseRot + spin
    }

    // ---- Tickfish swimming (v0.12.0) -------------------------------------------------------------------------------
    // State: position (fx, fy), heading hd with angular velocity hw (angular inertia, limited turn rate), speed sp.
    // A trip = a cubic curve from where the fish is (leaving the way it faces) to the perch, bulging to a random side
    // and ending in a small hook past the perch, so it overshoots a touch and curls back in. A "carrot" runs along it
    // (eased), wobbled sideways by smooth noise; the fish steers after it. Then it hovers: soft spring to the perch
    // plus a tiny figure-of-eight drift, heading easing back to the icon pose, fins still moving.
    private var fishStep: Step? = null
    private var hd = RestHeading
    private var hw = 0f
    private var sp = 0f
    private var traveling = false
    private var tripT = 1f
    private var tripAge = 0f
    private var p0x = 0f
    private var p0y = 0f
    private var c1x = 0f
    private var c1y = 0f
    private var o2x = 0f // second control point, relative to the (live) perch
    private var o2y = 0f
    private var noiseA = 0f
    private var noiseB = 0f
    private var wanderAmp = 0f
    private val rnd = Random(53)

    private fun planTrip(gx: Float, gy: Float, d: Float) {
        val dx = gx - fx
        val dy = gy - fy
        val l = hypot(dx, dy)
        if (l < 20f * d) { traveling = false; startWander(gx, gy); return }
        val ux = dx / l
        val uy = dy / l
        val nx = -uy
        val ny = ux
        val side = if (rnd.nextBoolean()) 1f else -1f
        val lead = l * (0.28f + rnd.nextFloat() * 0.18f)
        val bulge = l * (0.22f + rnd.nextFloat() * 0.26f) * side
        p0x = fx; p0y = fy
        c1x = fx + cos(hd) * lead + nx * bulge
        c1y = fy + sin(hd) * lead + ny * bulge
        // Arrive swimming the way the icon faces (so it never spins in place at the perch): the last control point
        // sits behind the perch along the rest heading, nudged sideways for a curl.
        val back = l * (0.26f + rnd.nextFloat() * 0.12f)
        val hook = l * (0.06f + rnd.nextFloat() * 0.08f) * side
        val rx = cos(RestHeading)
        val ry = sin(RestHeading)
        o2x = -rx * back - ry * hook
        o2y = -ry * back + rx * hook
        // Arc length of the planned curve (12 chords) sets the duration at a cruising ~430 dp/s.
        var len = 0f
        var lx = p0x
        var ly = p0y
        for (k in 1..12) {
            val u = k / 12f
            val bx = bez(u, p0x, c1x, gx + o2x, gx)
            val by = bez(u, p0y, c1y, gy + o2y, gy)
            len += hypot(bx - lx, by - ly)
            lx = bx; ly = by
        }
        tripT = (0.32f + len / (430f * d)).coerceIn(0.7f, 2.3f)
        tripAge = 0f
        noiseA = rnd.nextFloat() * 6.28f
        noiseB = rnd.nextFloat() * 6.28f
        wanderAmp = min(16f * d, l * 0.07f)
        traveling = true
    }

    private fun swimStep(h: Float, gx: Float, gy: Float, d: Float) {
        tripAge += h
        val tau = (tripAge / tripT).coerceIn(0f, 1f)
        val u = tau * tau * (3f - 2f * tau)
        val du = 6f * tau * (1f - tau) / tripT
        val c2x = gx + o2x
        val c2y = gy + o2y
        var cx = bez(u, p0x, c1x, c2x, gx)
        var cy = bez(u, p0y, c1y, c2y, gy)
        val tx = bezD(u, p0x, c1x, c2x, gx)
        val ty = bezD(u, p0y, c1y, c2y, gy)
        val tl = max(1e-3f, hypot(tx, ty))
        // Wander: smooth sideways noise on the carrot, zero at both ends of the trip.
        val wob = (0.62f * sin(time * 2.3f + noiseA) + 0.38f * sin(time * 3.9f + noiseB)) * wanderAmp * sin(PI.toFloat() * tau)
        cx += -ty / tl * wob
        cy += tx / tl * wob
        val carrotSpeed = tl * du
        val ox = cx - fx
        val oy = cy - fy
        val dist = hypot(ox, oy)
        if (dist > 0.5f) {
            val err = wrapRad(atan2(oy, ox) - hd)
            hw += (40f * err - 9.5f * hw) * h
            hw = hw.coerceIn(-7f, 7f)
            val sDes = (carrotSpeed + dist * 4.2f).coerceAtMost(950f * d) * (1f - 0.35f * min(1f, abs(err) / 1.6f))
            sp += (sDes - sp) * min(1f, h * 9f)
        } else {
            hw *= 1f - min(1f, h * 6f)
            sp *= 1f - min(1f, h * 6f)
        }
        hd = wrapRad(hd + hw * h)
        fvx = cos(hd) * sp
        fvy = sin(hd) * sp
        fx += fvx * h
        fy += fvy * h
        val near = hypot(gx - fx, gy - fy)
        // Hand over to the hover spring right at the perch (the trip already arrives nose-first in the icon heading):
        // it docks with the momentum it has (a soft overshoot) instead of circling the perch.
        if ((tau >= 0.97f && near < 22f * d) || tripAge > tripT + 0.8f) {
            traveling = false
            startWander(gx, gy)
        }
    }

    // ---- Patrol while a box is shown (v0.13.0) ------------------------------------------------------------------
    // The fish keeps really swimming near the box: a "carrot" runs slowly round a flat loop that sits on and above the
    // card's top edge (its lowest point is the perch line, which is clear of the card's first line, so the fish never
    // covers text or buttons), and the fish steers after it with the same heading inertia as a trip: lazy laps with
    // wide turns at each end, body wave and tail beat from its speed. Now and then the carrot stops for a moment and
    // the fish idles round it slowly, then carries on. The loop's speed and size drift a little so laps never repeat.
    private var wanderGx = Float.NaN
    private var wanderGy = Float.NaN
    private var wPhi = 0f
    private var wDir = 1f
    private var wPauseAt = 4f
    private var wPauseLeft = 0f
    private var wStarted = false

    private fun startWander(gx: Float, gy: Float) {
        wanderGx = gx
        wanderGy = gy
        wStarted = false
        wDir = if (cos(hd) >= 0f) 1f else -1f
        wPauseAt = time + 3.5f + rnd.nextFloat() * 3f
        wPauseLeft = 0f
    }

    /** Loop centre and radii for the box (px): x spans the card, y rises from the perch line. */
    private fun loopFor(gx: Float, gy: Float, d: Float, card: Rect?, big: Boolean, out: FloatArray) {
        val margin = fs * 0.55f
        if (big || card == null) {
            out[0] = gx; out[1] = gy - 10f * d; out[2] = 34f * d; out[3] = 10f * d
            return
        }
        val l = card.left + margin
        val r = max(l + 40f * d, card.right - margin)
        val ay = 16f * d
        // Lowest point = the perch line; keep the top of the loop on screen.
        val cy = max(gy - ay, ay + fs * 0.35f)
        out[0] = (l + r) / 2f
        out[1] = cy
        out[2] = (r - l) / 2f
        out[3] = min(ay, max(4f * d, gy - cy))
    }

    private val loop = FloatArray(4)

    private fun wanderStep(h: Float, gx: Float, gy: Float, d: Float, card: Rect?, big: Boolean) {
        if (wanderGx.isNaN()) startWander(gx, gy)
        loopFor(gx, gy, d, card, big, loop)
        val lcx = loop[0]
        val lcy = loop[1]
        val ax = loop[2] * (0.92f + 0.08f * sin(time * 0.31f))
        val ay = loop[3] * (0.85f + 0.15f * sin(time * 0.47f + 1f))
        if (!wStarted) {
            // Join the loop at the point nearest the fish (it arrives at the perch, the loop's lower-left).
            var best = Float.MAX_VALUE
            for (k in 0 until 48) {
                val ph = k / 48f * 2f * PI.toFloat()
                val px = lcx + ax * sin(ph)
                val py = lcy + ay * cos(ph)
                val dd = hypot(px - fx, py - fy)
                if (dd < best) { best = dd; wPhi = ph }
            }
            wStarted = true
        }
        // Pauses: every 6-10 s the carrot rests ~1 s.
        if (wPauseLeft <= 0f && time >= wPauseAt) {
            wPauseLeft = 0.7f + rnd.nextFloat() * 0.7f
            wPauseAt = time + wPauseLeft + 6f + rnd.nextFloat() * 4f
        }
        val pausing = wPauseLeft > 0f
        if (pausing) wPauseLeft -= h
        // Carrot speed along the loop: a lazy ~70-95 dp/s.
        val perim = 2f * PI.toFloat() * sqrt((ax * ax + ay * ay) / 2f).coerceAtLeast(8f * d)
        val cruise = (78f + 16f * sin(time * 0.53f)) * d
        if (!pausing) wPhi += wDir * (cruise / perim) * 2f * PI.toFloat() * h
        // Lead the fish: aim a little ahead on the loop.
        val lead = wDir * 0.45f
        val tx = lcx + ax * sin(wPhi + lead)
        val ty = lcy + ay * cos(wPhi + lead)
        val ox = tx - fx
        val oy = ty - fy
        val dist = hypot(ox, oy)
        val err = wrapRad(atan2(oy, ox) - hd)
        val sDes = if (pausing) {
            14f * d
        } else {
            (cruise + (dist - 18f * d) * 1.4f).coerceIn(30f * d, 240f * d) * (1f - 0.3f * min(1f, abs(err) / 1.6f))
        }
        hw += ((if (pausing) 6f else 16f) * err - 6.5f * hw) * h
        hw = hw.coerceIn(-2.8f, 2.8f)
        sp += (sDes - sp) * min(1f, h * 3.5f)
        hd = wrapRad(hd + hw * h)
        fvx = cos(hd) * sp
        fvy = sin(hd) * sp
        fx += fvx * h
        fy += fvy * h
        // Never sink onto the card: the perch line (plus a hair) is the floor.
        val floor = if (big || card == null) gy + 6f * d else gy + 3f * d
        if (fy > floor) {
            fy = floor
            if (fvy > 0f) fvy = 0f
        }
    }

    private fun bez(u: Float, a: Float, b: Float, c: Float, e: Float): Float {
        val m = 1f - u
        return m * m * m * a + 3f * m * m * u * b + 3f * m * u * u * c + u * u * u * e
    }

    private fun bezD(u: Float, a: Float, b: Float, c: Float, e: Float): Float {
        val m = 1f - u
        return 3f * m * m * (b - a) + 6f * m * u * (c - b) + 3f * u * u * (e - c)
    }

    private fun wrapRad(a: Float): Float {
        var x = a
        val tau = 2f * PI.toFloat()
        while (x > PI.toFloat()) x -= tau
        while (x < -PI.toFloat()) x += tau
        return x
    }

    private companion object {
        val RestHeading = TickfishHeading * PI.toFloat() / 180f
        const val KoiSegments = 11.8f
    }

    private fun wrap(a: Float): Float {
        var x = a
        while (x > 180f) x -= 360f
        while (x < -180f) x += 360f
        return x
    }
}

