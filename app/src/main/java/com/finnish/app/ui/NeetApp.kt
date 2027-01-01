package com.finnish.app.ui

import ui.feice.mochi.theme.haptic
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.finnish.app.AppGraph
import com.finnish.app.data.Subject
import com.finnish.app.data.settings.IconStyle
import com.finnish.app.data.settings.TabLabels
import com.finnish.app.data.settings.ThemeMode
import com.finnish.app.ui.common.Routes
import com.finnish.app.ui.components.ConfettiOverlay
import com.finnish.app.ui.components.AnimatedTabIcon
import com.finnish.app.ui.components.DriveTabIconMotion
import com.finnish.app.ui.components.TabIconKind
import com.finnish.app.ui.components.TabIconMotion
import com.finnish.app.ui.components.ConfettiState
import com.finnish.app.ui.components.LocalConfetti
import com.finnish.app.ui.icons.SFIcon
import com.finnish.app.ui.icons.SFIconProvider
import com.finnish.app.ui.icons.SFIcons
import com.finnish.app.ui.settings.LocalSettingsController
import com.finnish.app.ui.settings.SettingsPage
import com.finnish.app.ui.settings.SettingsScreen
import com.finnish.app.ui.settings.SettingsSubPage
import com.finnish.app.ui.syllabus.ChapterScreen
import com.finnish.app.ui.syllabus.EditOrderScreen
import com.finnish.app.ui.syllabus.SyllabusScreen
import com.finnish.app.ui.theme.AppTheme
import com.finnish.app.ui.theme.LocalAppColors
import com.finnish.app.ui.theme.LocalPageVeil
import com.finnish.app.ui.theme.LocalSettings
import com.finnish.app.ui.theme.NeetPage
import com.finnish.app.ui.theme.ProvideBackdrop
import com.finnish.app.ui.today.AddSheetState
import com.finnish.app.ui.today.GooeyAddSheet
import com.finnish.app.ui.today.LocalAddSheet
import com.finnish.app.ui.today.TodayScreen
import com.finnish.app.ui.common.todayViewModel
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiTabBarDefaults
import ui.feice.mochi.basic.MochiTabItem
import ui.feice.mochi.basic.MochiToastHost
import ui.feice.mochi.basic.rememberMochiToastState
import ui.feice.mochi.effect.overscroll.ProvideMochiOverscroll
import ui.feice.mochi.ios.LocalIosPalette
import ui.feice.mochi.navigation.MochiNavHost
import ui.feice.mochi.navigation.rememberMochiNavigator
import ui.feice.mochi.navigation.rememberMochiTabScaffoldState
import ui.feice.mochi.sound.LocalMochiSoundSpec
import ui.feice.mochi.sound.MochiSoundSpec
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.ProvideMochiIcons

/**
 * Tabs: the selected tab shows the filled symbol, like iOS ("Filled" icon style fills them all), and plays its
 * micro-animation when it becomes selected (tick writes in, book swings open, gear turns; see TabIconMotion).
 */
private fun appTabs(filled: Boolean, motion: TabIconMotion) = persistentListOf(
    MochiTabItem(
        label = "Today",
        selectedIcon = { tint -> AnimatedTabIcon(TabIconKind.Today, SFIcons.ChecklistFill, tint, motion, 0) },
    ) { tint -> SFIcon(if (filled) SFIcons.ChecklistFill else SFIcons.Checklist, tint = tint, size = 24.dp) },
    MochiTabItem(
        label = "Syllabus",
        selectedIcon = { tint -> AnimatedTabIcon(TabIconKind.Syllabus, SFIcons.BookFill, tint, motion, 1) },
    ) { tint -> SFIcon(if (filled) SFIcons.BookFill else SFIcons.Book, tint = tint, size = 24.dp) },
    MochiTabItem(
        label = "Settings",
        selectedIcon = { tint -> AnimatedTabIcon(TabIconKind.Settings, SFIcons.GearFill, tint, motion, 2) },
    ) { tint -> SFIcon(if (filled) SFIcons.GearFill else SFIcons.Gear, tint = tint, size = 24.dp) },
)

/**
 * App root. Settings first: they set the in-app density (interface size + softened text size), the theme, accent,
 * type, top-bar blur, motion speed and haptics for everything below. Then SF icons for Mochi's own glyphs, overscroll,
 * one MochiNavHost (root = the tab scaffold with the + in the bar; chapter, edit-order and settings pages pushed on
 * top), the gooey add-task sheet, one toast host outside the nav host, and the confetti overlay drawn last.
 */
@Composable
fun NeetApp(quickAddRequests: Int, openTodayRequests: Int = 0) {
    val context = LocalContext.current
    val graph = remember { AppGraph.get(context) }
    val controller = graph.settingsController
    val settings = controller.current
    val base = LocalDensity.current
    val density = remember(base, settings.size, settings.textScale, settings.fullSystemText) {
        Density(base.density * settings.size.factor, settings.fontScale(base.fontScale))
    }
    val dark = when (settings.theme) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    // v0.14.0: in-app sounds = Mochi's interface sounds (the cues its controls and our feedback calls play), on by
    // default; "ignore phone settings" plays them even on silent / with Touch sounds off (Mochi's media-stream path).
    val soundSpec = remember(settings.sounds, settings.soundsIgnorePhone) {
        if (settings.sounds) MochiSoundSpec(enabled = true, volumeScale = 0.85f, respectSystemSettings = !settings.soundsIgnorePhone) else MochiSoundSpec.Off
    }
    // v0.14.0: with Vibration off nothing in the window may vibrate: Compose's own haptics (text selection, long
    // press) get a no-op, and the window's views stop system haptic feedback.
    val view = androidx.compose.ui.platform.LocalView.current
    // v0.41.0: every view's haptic flag is now off for good (SystemHapticMute, MainActivity), which mutes Mochi 0.7.1's
    // own built-in system haptics; Compose's haptics get the flag lifted per call (UnmutedHapticFeedback).
    SideEffect { view.rootView.isHapticFeedbackEnabled = false }
    val hostHaptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val haptic = remember(settings.vibration, hostHaptic, view) {
        if (settings.vibration) com.finnish.app.ui.components.UnmutedHapticFeedback(view, hostHaptic) else NoHaptics
    }
    CompositionLocalProvider(
        LocalDensity provides density,
        LocalMochiSoundSpec provides soundSpec,
        androidx.compose.ui.platform.LocalHapticFeedback provides haptic,
        LocalSettings provides settings,
        LocalSettingsController provides controller,
    ) {
        // v0.45.0: Ink Theme Change (InkReveal.kt). Outside the theme: it only copies pixels and draws the old ones on top.
        val systemDark = isSystemInDarkTheme()
        SideEffect { controller.lookChangeHook = com.finnish.app.ui.components.InkReveal::onSettingsChange }
        com.finnish.app.ui.components.InkRevealHost(enabled = settings.inkTheme, reduce = settings.reduceMotion, systemDark = systemDark) {
        AppTheme(isDark = dark, settings = settings) {
            ProvideMochiIcons(SFIconProvider) {
            ProvideBackdrop {
                val nav = rememberMochiNavigator(Routes.ROOT)
                val tabs = rememberMochiTabScaffoldState()
                val toast = rememberMochiToastState()
                val confetti = remember { ConfettiState() }
                // v0.19.0: the last task of the day sets the tick free (DayDone.kt).
                val dayDone = remember { com.finnish.app.ui.components.DayDoneMoment() }
                val dayDoneReduce = ui.feice.mochi.anim.mochiReduceMotion()
                SideEffect {
                    dayDone.full = settings.tickBadge && !dayDoneReduce
                    dayDone.speed = settings.speed.factor
                    dayDone.hapticsOn = settings.vibration
                }
                // v0.20.0: adding a task sends a drop into its day's tile (Drop.kt). Same switches as the badge tick.
                val drop = remember { com.finnish.app.ui.components.DropMoment() }
                SideEffect {
                    drop.full = settings.tickBadge && !dayDoneReduce
                    drop.reduce = dayDoneReduce
                    drop.speed = settings.speed.factor
                    drop.density = density.density
                    drop.hapticsOn = settings.vibration
                }
                // v0.44.0: deleting a task, list or subtask turns it into a paper plane that crumples into a glass bin
                // (paperplane/PaperPlane.kt). Only the app's own switches gate it: Settings > Paper Plane and Reduce
                // Motion (NOT the system animator scale, which silently disabled v0.43.0's Fold Away on some phones).
                val paperPlane = remember { com.finnish.app.ui.components.paperplane.PaperPlaneMoment() }
                SideEffect {
                    paperPlane.enabled = settings.paperPlane && !settings.reduceMotion
                    // v0.44.1: Paper Plane speed slows the whole effect (motion clock = real dt x Motion Speed / slow).
                    // v0.44.2: Normal itself is slower (NormalStretch 1.3 on the sim clock, ~1.35x longer overall); 2x / 4x / 10x stay relative to it.
                    val slow = settings.paperPlaneSlowMo.slow
                    paperPlane.slow = slow
                    paperPlane.speed = settings.speed.factor / paperPlane.stretch
                }
                SideEffect {
                    confetti.enabled = settings.confetti && !settings.reduceMotion
                    confetti.amount = settings.confettiAmount / 100f
                    confetti.hapticsOn = settings.vibration
                }
                // v0.17.0: with the badge award on, tick sounds wait for the tick to draw (RoundCheck TickSound).
                val badgeReduce = ui.feice.mochi.anim.mochiReduceMotion()
                SideEffect {
                    com.finnish.app.ui.components.TickSound.deferMs =
                        if (settings.tickBadge && !badgeReduce) (200f / settings.speed.factor).toLong() else 0L
                }
                val appSound = ui.feice.mochi.sound.rememberMochiSound()
                SideEffect {
                    com.finnish.app.ui.components.AppHaptics.sound = { k ->
                        appSound.play(
                            when (k) {
                                com.finnish.app.ui.components.AppHaptics.Kind.Tick -> ui.feice.mochi.sound.MochiSoundCue.Tick
                                com.finnish.app.ui.components.AppHaptics.Kind.Click -> ui.feice.mochi.sound.MochiSoundCue.Snap
                                com.finnish.app.ui.components.AppHaptics.Kind.Heavy -> ui.feice.mochi.sound.MochiSoundCue.ThresholdActivate
                            },
                        )
                    }
                }
                val addSheet = remember { AddSheetState() }
                val daySheet = remember { com.finnish.app.ui.today.DaySheetState() }
                val copySheet = remember { com.finnish.app.ui.today.CopySheetState() }
                // v0.21.0: no drop flight while a day sheet covers the wheel (the + sheet can open over it now).
                SideEffect { drop.todayShown = { tabs.selectedIndex == 0 && !nav.canPop && !daySheet.open } }
                // v0.22.0: the first open of a new day turns the day over (DayTurn.kt). Effects > New Day; Reduce
                // motion = the calm version. Any touch skips it (root pointer filter below, never consumes).
                val dayTurn = remember { com.finnish.app.ui.components.DayTurnMoment() }
                // Plain fields, set in composition (Today reads them while it composes, before any SideEffect).
                run {
                    dayTurn.enabled = settings.dayTurn
                    dayTurn.reduce = dayDoneReduce
                    dayTurn.speed = settings.speed.factor
                    dayTurn.hapticsOn = settings.vibration
                    dayTurn.lastSeen = { controller.current.lastSeenDay }
                    dayTurn.markSeen = { day -> if (controller.current.lastSeenDay.toLong() != day) controller.set { it.copy(lastSeenDay = day.toInt()) } }
                    dayTurn.todayShown = { tabs.selectedIndex == 0 && !nav.canPop && !daySheet.open }
                    dayTurn.playSettle = { appSound.play(ui.feice.mochi.sound.MochiSoundCue.Settle) }
                    dayTurn.replay = {
                        val today = java.time.LocalDate.now().toEpochDay().toInt()
                        controller.set { it.copy(lastSeenDay = today - 1) }
                        com.finnish.app.ui.components.DayTurnSession.forget()
                        if (nav.canPop) nav.popTo(0)
                        tabs.select(0)
                    }
                }
                val guide = remember { com.finnish.app.ui.guide.GuideController() }
                val celebration = remember { com.finnish.app.ui.components.CelebrationState() }
                // v0.24.0: "The fish leaps the row" (ui/syllabus/FishLeap.kt). Plain fields, set in composition.
                val leap = com.finnish.app.ui.syllabus.FishLeapMoment.shared
                val mochiHaptic = MochiTheme.haptic
                run {
                    leap.setting = settings.fishLeap
                    leap.reduce = dayDoneReduce
                    leap.speed = settings.speed.factor
                    leap.shown = { tabs.selectedIndex == 1 && !nav.canPop }
                    leap.playNote = { rate, scale, dive ->
                        // The tick's own click (Snap when ticks go through AppHaptics), quiet, a little higher each time.
                        val routed = com.finnish.app.ui.components.AppHaptics.on
                        appSound.play(if (routed) ui.feice.mochi.sound.MochiSoundCue.Snap else ui.feice.mochi.sound.MochiSoundCue.ToggleOn, dynamicScale = scale, rate = rate)
                        if (settings.vibration) {
                            val kind = if (dive) com.finnish.app.ui.components.AppHaptics.Kind.Click else com.finnish.app.ui.components.AppHaptics.Kind.Tick
                            if (!com.finnish.app.ui.components.AppHaptics.play(kind, if (dive) 0.55f else 0.3f + 0.2f * (rate - 0.9f) / 0.22f, withSound = false)) {
                                if (dive) mochiHaptic.lightClick() else mochiHaptic.microTick()
                            }
                        }
                    }
                }
                // The 100 % moment owns the stage: no leap under it, none after it.
                LaunchedEffect(celebration.playing) { if (celebration.playing != null) leap.onCelebration() }
                // Settings > Play it now / the test hook: go to Syllabus, where the leap picks a row.
                LaunchedEffect(leap.demoWanted) {
                    if (leap.demoWanted) {
                        if (nav.canPop) nav.popTo(0)
                        tabs.select(1)
                    }
                }
                CelebrationWatcher(graph, controller, celebration)
                val anchor = remember { AddButtonAnchor() }
                var subjectName by rememberSaveable(key = "syllabus-subject-v27") { androidx.compose.runtime.mutableStateOf(Subject.PHYSICS.name) }
                val subject = Subject.entries.firstOrNull { it.name == subjectName }?.ordinal ?: 0
                // Quick-add requests from the widget: back to Today, then open the sheet.
                val handled = rememberSaveable { mutableIntStateOf(0) }
                LaunchedEffect(quickAddRequests) {
                    if (quickAddRequests > handled.intValue) {
                        if (nav.canPop) nav.popTo(0)
                        tabs.select(0)
                    }
                }
                // v0.14.0: a widget row or a reminder opens the app on Today.
                LaunchedEffect(openTodayRequests) {
                    if (openTodayRequests > 0) {
                        if (nav.canPop) nav.popTo(0)
                        tabs.select(0)
                    }
                }
                val filled = settings.icons == IconStyle.Filled
                val iconMotion = remember { TabIconMotion(3) }
                DriveTabIconMotion(iconMotion, tabs.selectedIndex, settings.speed.factor)
                val items = remember(filled) { appTabs(filled, iconMotion) }
                val behavior = remember(settings.tabLabels) {
                    MochiTabBarDefaults.behavior(
                        height = if (settings.tabLabels == TabLabels.All) 60.dp else 54.dp,
                        showLabels = settings.tabLabels == TabLabels.All,
                        selectedLabelOnly = settings.tabLabels == TabLabels.Selected,
                    )
                }
                val accent = LocalAppColors.current.accent
                val tabColors = MochiTabBarDefaults.colors(selectedContent = accent)
                val todayVm = todayViewModel()
                CompositionLocalProvider(
                    LocalConfetti provides confetti,
                    com.finnish.app.ui.components.LocalDayDone provides dayDone,
                    com.finnish.app.ui.components.LocalDrop provides drop,
                    com.finnish.app.ui.components.paperplane.LocalPaperPlane provides paperPlane,
                    com.finnish.app.ui.components.LocalDayTurn provides dayTurn,
                    LocalAddSheet provides addSheet,
                    com.finnish.app.ui.today.LocalDaySheet provides daySheet,
                    com.finnish.app.ui.today.LocalCopySheet provides copySheet,
                    com.finnish.app.ui.guide.LocalGuide provides guide,
                    com.finnish.app.ui.components.LocalCelebration provides celebration,
                    com.finnish.app.ui.settings.LocalSettingsToast provides toast,
                ) {
                ProvideMochiOverscroll {
                    // v0.14.0: the page blurs behind the day sheet (Android 12+, Effects > Blur on), following its morph.
                    val blurOn = settings.blur && android.os.Build.VERSION.SDK_INT >= 31
                    val blurMax = with(density) { 22.dp.toPx() }
                    // v0.44.0: the page and both sheets are what the paper plane's glass bin refracts (recorded only while
                    // a bin is up).
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().then(com.finnish.app.ui.components.paperplane.PaperBackdrop(paperPlane))) {
                    MochiNavHost(
                        nav,
                        Modifier.fillMaxSize().pointerInput(dayTurn) {
                            // v0.22.0: any touch down ends the day-turn moment (observed on the Initial pass, not consumed).
                            awaitPointerEventScope {
                                while (true) {
                                    val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                    if (e.changes.any { it.pressed && !it.previousPressed }) dayTurn.skip()
                                }
                            }
                        }.graphicsLayer {
                            val p = daySheet.progress
                            if (blurOn) {
                                renderEffect = if (p > 0.01f) {
                                    androidx.compose.ui.graphics.BlurEffect(blurMax * p, blurMax * p, androidx.compose.ui.graphics.TileMode.Clamp)
                                } else {
                                    null
                                }
                            }
                            // v0.48.1: Peek Tomorrow's sheet pushes the page back a little (iOS sheet).
                            val s = if (daySheet.pushBack && p > 0.001f) 1f - 0.035f * p else 1f
                            scaleX = s
                            scaleY = s
                        },
                    ) { route ->
                        when {
                            route == Routes.ROOT -> NeetPage {
                                NeetTabScaffold(
                                    items = items,
                                    state = tabs,
                                    colors = tabColors,
                                    behavior = behavior,
                                    background = LocalPageVeil.current,
                                    collapseOnScroll = settings.tabCollapse,
                                    anchor = anchor,
                                    addLabel = "New task",
                                    addIcon = { _ -> SFIcon(SFIcons.Plus, tint = MochiTheme.colorScheme.onSurface, size = 24.dp) },
                                    onAdd = {
                                        com.finnish.app.ui.guide.GuideBus.fire(com.finnish.app.ui.guide.Signal.AddOpened)
                                        addSheet.show()
                                    },
                                ) { index ->
                                    when (index) {
                                        0 -> TodayScreen(
                                            toast = toast,
                                            quickAddRequest = quickAddRequests,
                                            onQuickAddHandled = { handled.intValue = it },
                                            handledRequest = handled.intValue,
                                        )
                                        1 -> SyllabusScreen(
                                            nav = nav,
                                            toast = toast,
                                            selected = subject,
                                            onSelect = { subjectName = Subject.entries[it].name },
                                        )
                                        else -> SettingsScreen(nav = nav)
                                    }
                                }
                            }
                            route.startsWith(Routes.CHAPTER) ->
                                ChapterScreen(chapterId = route.removePrefix(Routes.CHAPTER), toast = toast, onClosed = { nav.pop() })
                            route.startsWith(Routes.ORDER) ->
                                EditOrderScreen(subject = Subject.entries.firstOrNull { it.name == route.removePrefix(Routes.ORDER) } ?: Subject.PHYSICS, toast = toast)
                            route.startsWith(Routes.SETTINGS) ->
                                SettingsSubPage(SettingsPage.valueOf(route.removePrefix(Routes.SETTINGS)), nav)
                        }
                    }
                    // v0.21.0: the day sheet sits UNDER the + sheet, so Edit / New Task from a day opens above it.
                    com.finnish.app.ui.today.DaySheet(daySheet, todayVm)
                    GooeyAddSheet(
                        state = addSheet,
                        anchor = anchor,
                        onAdd = { title, subs, day, minute -> todayVm.add(title, subs, day, minute) },
                        onEdit = { target, title, day, minute -> todayVm.edit(target, title, day, minute) },
                    )
                    }
                    // v0.20.0: the drop flies above the sheet and its scrim (below the toasts, no touches).
                    com.finnish.app.ui.components.DropOverlay(drop, LocalAppColors.current.accent)
                    // v0.44.0: the paper plane and the glass bin (above both sheets, below the toast window whose ring the
                    // bin shrinks into).
                    com.finnish.app.ui.components.paperplane.PaperPlaneOverlay(paperPlane, toast)
                    // v0.21.0: Copy Tasks (a Mochi sheet: window overlay, above the day sheet).
                    com.finnish.app.ui.today.CopySheetHost(copySheet, todayVm)
                    // v0.18.0: the update sheet (GitHub Releases) and the once-per-launch check.
                    com.finnish.app.update.UpdateHost()
                    MochiToastHost(toast)
                    com.finnish.app.ui.components.ToastArrivalFeedback(toast)
                    // v0.9.0: the guide and tips (above sheets and toasts), then the 100 % moment, then confetti.
                    com.finnish.app.ui.guide.GuideHost(guide, tabs, nav, addSheet, toast, confetti)
                    com.finnish.app.ui.components.CelebrationOverlay(celebration, confetti)
                    val app = LocalAppColors.current
                    val ios = LocalIosPalette.current
                    val palette = remember(app, ios) {
                        listOf(app.accent, app.physics, app.inorganic, app.zoology, app.botany, ios.yellow, ios.teal)
                    }
                    // v0.19.0: the tick that swims free (above the sheets and toasts; shares touches, never takes them).
                    com.finnish.app.ui.components.DayDoneOverlay(dayDone, app.accent)
                    // Last: above the bar and toasts, takes no touches.
                    ConfettiOverlay(confetti, palette)
                }
                }
            }
            }
        }
        }
    }
}

/**
 * Watches the syllabus for 100 % moments (v0.9.0) on every path (a tick in the grid or on a chapter page, a column
 * deleted, an edit): a subject (or the whole syllabus) that becomes complete is celebrated once; one that drops
 * below 100 % can be celebrated again later. What was celebrated is stored (`celebrated`), so opening the app never
 * replays it. The first run of v0.9.0 records what is already complete without celebrating.
 */
@Composable
private fun CelebrationWatcher(
    graph: AppGraph,
    controller: com.finnish.app.data.settings.SettingsController,
    celebration: com.finnish.app.ui.components.CelebrationState,
) {
    LaunchedEffect(graph) {
        graph.syllabus.snapshot().collect { snap ->
            if (snap.totalSteps == 0) return@collect
            var mask = 0
            snap.subjects.forEach { s -> if (s.totalSteps > 0 && s.steps == s.totalSteps) mask = mask or (1 shl s.subject.ordinal) }
            if (snap.subjects.all { it.totalSteps > 0 && it.steps == it.totalSteps }) mask = mask or SyllabusBit
            val stored = controller.current.celebrated
            if (stored < 0) {
                controller.set { it.copy(celebrated = mask) }
                return@collect
            }
            val newly = mask and stored.inv()
            if (newly != 0 && controller.current.celebrate) {
                val moment = if (newly and SyllabusBit != 0) {
                    com.finnish.app.ui.components.Moment(null, snap.subjects.sumOf { it.chapters.size }, snap.totalSteps, replay = false)
                } else {
                    val s = snap.subjects.first { newly and (1 shl it.subject.ordinal) != 0 }
                    com.finnish.app.ui.components.Moment(s.subject, s.chapters.size, s.totalSteps, replay = false)
                }
                celebration.play(moment)
            }
            if (mask != stored) controller.set { it.copy(celebrated = mask) }
        }
    }
}

private const val SyllabusBit = 1 shl 6

/** v0.14.0: Compose haptics with Vibration off. */
private object NoHaptics : androidx.compose.ui.hapticfeedback.HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: androidx.compose.ui.hapticfeedback.HapticFeedbackType) = Unit
}
