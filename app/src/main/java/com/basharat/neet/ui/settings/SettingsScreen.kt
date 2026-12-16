package com.basharat.neet.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basharat.neet.BuildConfig
import com.basharat.neet.data.settings.AccentChoices
import com.basharat.neet.data.settings.AppSettings
import com.basharat.neet.data.settings.CellShape
import com.basharat.neet.data.settings.GridCell
import com.basharat.neet.data.settings.IconStyle
import com.basharat.neet.data.settings.MenuStyle
import com.basharat.neet.data.settings.MenuTrigger
import com.basharat.neet.data.settings.ProgressUi
import com.basharat.neet.data.settings.RowDensity
import com.basharat.neet.data.settings.SettingsController
import com.basharat.neet.data.settings.Speed
import com.basharat.neet.data.settings.TabLabels
import com.basharat.neet.data.settings.ThemeMode
import com.basharat.neet.data.settings.SurfaceStyle
import com.basharat.neet.data.settings.UiSize
import com.basharat.neet.data.settings.WeekStart
import com.basharat.neet.data.settings.WeightStyle
import com.basharat.neet.ui.TabReselect
import com.basharat.neet.ui.common.Routes
import com.basharat.neet.ui.components.ProvideBarBlur
import com.basharat.neet.ui.components.RoundCheck
import com.basharat.neet.ui.components.barBlur
import com.basharat.neet.ui.icons.SFIcon
import com.basharat.neet.ui.icons.SFIcons
import com.basharat.neet.ui.theme.AppType
import com.basharat.neet.ui.theme.LocalAppColors
import com.basharat.neet.ui.theme.LocalPageVeil
import com.basharat.neet.ui.theme.LocalSettings
import com.basharat.neet.ui.theme.NeetPage
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import ui.feice.mochi.basic.MochiConfirmationDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSlider
import ui.feice.mochi.basic.MochiStepper
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.Text
import ui.feice.mochi.ios.LocalIosPalette
import ui.feice.mochi.list.MochiListButton
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiListIconTile
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListPickerRow
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSectionScope
import com.basharat.neet.ui.components.neetListSection
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiLazyCompactTitleScaffold
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.navigation.MochiNavigator
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiTheme

/** The settings owner, provided at the root. */
val LocalSettingsController = staticCompositionLocalOf<SettingsController?> { null }

/**
 * Settings sub-pages (pushed with Mochi's side push). Stored nowhere: names only form routes (`Routes.settings`),
 * so they may change between versions. v0.18.0 map: see AGENTS.md "v0.18.0 changes".
 */
enum class SettingsPage(val title: String) {
    Style("Style"), TextSize("Text & Size"), Shapes("Shapes & Icons"), Bars("Bars & Menus"), AppIcon("App Icon"),
    Today("Today Screen"), Motion("Motion"), Effects("Effects"), Vibration("Vibration"),
}

/*
 * Settings tab (v0.18.0 information architecture, iOS Settings style). A live preview on top, then a few plainly
 * named groups in the order people reach for them: Appearance, Today, Syllabus, Motion & Effects, Sound & Vibration,
 * Widget, Updates, Help, then Reset to defaults and the credits. Only toggle, value (picker) and disclosure rows at
 * this level, one height; detail lives in pushed sub-pages, each with its live preview. Every group ends with a
 * short footer in plain words. Every change applies on the next frame and is saved on the phone; stored keys and
 * defaults are unchanged from v0.17.0 (new in v0.18.0: `autoUpdate`).
 */
@Composable
fun SettingsScreen(nav: MochiNavigator) {
    val c = LocalSettingsController.current ?: return
    val s = LocalSettings.current
    val listState = rememberLazyListState()
    var confirmReset by remember { mutableStateOf(false) }
    val ios = LocalIosPalette.current
    val guide = com.basharat.neet.ui.guide.LocalGuide.current
    val toast = LocalSettingsToast.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val appContext = context.applicationContext
    val updater = remember { com.basharat.neet.AppGraph.get(appContext).updater }
    com.basharat.neet.ui.guide.GuideBlocker("resetDialog", confirmReset)
    TabReselect { listState.animateScrollToItem(0) }
    ProvideBarBlur {
        MochiLazyLargeTitleScaffold(title = "Settings", listState = listState, background = LocalPageVeil.current) {
            item(key = "preview", contentType = "preview") { PreviewCard(Modifier.barBlur()) }
            neetListSection("appearance", header = "Appearance", footer = "How Finnish looks. The preview above changes as you go.") {
                row(key = "theme") {
                    PickerRow("Theme", SFIcons.Appearance, ios.indigo, ThemeMode.entries.map { it.label }, s.theme.ordinal) { i ->
                        c.set { it.copy(theme = ThemeMode.entries[i]) }
                    }
                }
                row(key = "accent") { AccentRow(s.accent) { i -> c.set { it.copy(accent = i) } } }
                row(key = "style") { PageRow(SettingsPage.Style, SFIcons.Drop, ios.cyan, s.style.label, nav) }
                row(key = "text") { PageRow(SettingsPage.TextSize, SFIcons.Textformat, ios.blue, "${s.textScale}%", nav) }
                row(key = "shapes") { PageRow(SettingsPage.Shapes, SFIcons.SquareOnCircle, ios.teal, null, nav) }
                row(key = "bars") { PageRow(SettingsPage.Bars, SFIcons.RectangleDock, ios.gray, null, nav) }
                row(key = "appIcon") { AppIconRow(s.appIcon, nav) }
            }
            neetListSection(
                "today",
                header = "Today",
                footer = "Date wheel: spin through your days. Day grid: recent weeks at a glance. Reminders notify you at a task\u2019s time.",
            ) {
                row(key = "view") {
                    PickerRow("Progress view", SFIcons.CalendarToday, ios.orange, ProgressUi.entries.map { it.label }, s.progressUi.ordinal) { i ->
                        c.set { it.copy(progressUi = ProgressUi.entries[i]) }
                    }
                }
                row(key = "remind") { ReminderRow(s.reminders) }
                row(key = "more") { PageRow(SettingsPage.Today, SFIcons.ChecklistFill, ios.green, null, nav, titleOverride = "More for Today") }
            }
            neetListSection("syllabus", header = "Syllabus", footer = "Tick size changes the circles in each chapter row. Headers split chapters into Class 11 and Class 12.") {
                row(key = "cell") {
                    PickerRow("Tick size", SFIcons.Circle, ios.green, GridCell.entries.map { it.label }, s.gridCell.ordinal) { i ->
                        c.set { it.copy(gridCell = GridCell.entries[i]) }
                    }
                }
                row(key = "percent") { SwitchRow("Show percentage", SFIcons.CheckmarkSeal, ios.indigo, s.syllabusPercent) { v -> c.set { it.copy(syllabusPercent = v) } } }
                row(key = "headers") { SwitchRow("Class 11 and 12 headers", SFIcons.BookFill, ios.orange, s.classHeaders) { v -> c.set { it.copy(classHeaders = v) } } }
            }
            neetListSection("motion", header = "Motion & Effects", footer = "How fast things move, and the little rewards when you tick something off.") {
                row(key = "motion") { PageRow(SettingsPage.Motion, SFIcons.Speedometer, ios.pink, if (s.reduceMotion) "Reduced" else s.speed.label, nav) }
                row(key = "effects") { PageRow(SettingsPage.Effects, SFIcons.Sparkles, ios.purple, effectsSummary(s), nav) }
            }
            neetListSection(
                "sound",
                header = "Sound & Vibration",
                footer = "Soft sounds on ticks, swipes, switches and the date wheel. Play on silent keeps them on when the phone is on silent.",
            ) {
                row(key = "on") { SwitchRow("In-app sounds", SFIcons.Speaker, ios.pink, s.sounds) { v -> c.set { it.copy(sounds = v) } } }
                row(key = "silent") {
                    SwitchRow("Play on silent", SFIcons.Moon, ios.indigo, s.soundsIgnorePhone && s.sounds, enabled = s.sounds) { v -> c.set { it.copy(soundsIgnorePhone = v) } }
                }
                row(key = "vibration") { PageRow(SettingsPage.Vibration, SFIcons.Waveform, ios.red, if (s.vibration) "On" else "Off", nav) }
            }
            neetListSection("widget", header = "Widget", footer = "Today\u2019s tasks on your home screen. Tick them, or tap + to add one, without opening the app.") {
                row(key = "add") {
                    ActionRow("Add widget to Home Screen", SFIcons.Widget, ios.teal) {
                        val mgr = android.appwidget.AppWidgetManager.getInstance(context)
                        if (mgr.isRequestPinAppWidgetSupported) {
                            mgr.requestPinAppWidget(android.content.ComponentName(context, com.basharat.neet.widget.TodayWidgetReceiver::class.java), null, null)
                        } else {
                            toast?.show(title = "Add it from the home screen", subtitle = "Touch and hold an empty spot, tap Widgets, then find Finnish", feedback = ui.feice.mochi.haptic.MochiFeedbackKind.Subtle)
                        }
                    }
                }
            }
            neetListSection(
                "updates",
                header = "Updates",
                footer = "New versions come from Finnish\u2019s page on GitHub. Before installing, Finnish checks the update is signed with the same key, so your tasks and syllabus stay.",
            ) {
                row(key = "version") { InfoRow("Version", SFIcons.InfoFill, ios.gray, updater.currentVersion) }
                row(key = "check") { CheckUpdatesRow(updater) }
                row(key = "auto") { SwitchRow("Check automatically", SFIcons.ArrowDownCircleFill, ios.blue, s.autoUpdate) { v -> c.set { it.copy(autoUpdate = v) } } }
            }
            neetListSection("help", header = "Help", footer = "Tips show once each, at most one a day.") {
                row(key = "replay") { ActionRow("Replay the guide", SFIcons.PlayCircle, ios.indigo) { guide?.replay() } }
                row(key = "tips") {
                    ActionRow("Reset tips", SFIcons.Lightbulb, ios.yellow) {
                        c.set { it.copy(tipsDone = 0, tipDay = 0, guideDay = 0) }
                        toast?.show(title = "Tips reset", subtitle = "You'll see them again, one a day", feedback = ui.feice.mochi.haptic.MochiFeedbackKind.Subtle)
                    }
                }
            }
            neetListSection("reset", footer = "Every setting goes back to how Finnish shipped. Your tasks, syllabus and app icon stay.") {
                row(key = "reset") {
                    Box(Modifier.barBlur()) { MochiListButton("Reset to defaults", onClick = { confirmReset = true }, destructive = true) }
                }
            }
            item(key = "about") { QuietCredits(Modifier.barBlur()) }
        }
    }
    MochiConfirmationDialog(
        visible = confirmReset,
        onDismissRequest = { confirmReset = false },
        title = "Reset to defaults?",
        message = "Every setting goes back to how Finnish shipped. Your tasks, syllabus and app icon stay.",
        actions = persistentListOf(
            MochiDialogAction("Reset", MochiDialogActionRole.Destructive) { c.reset() },
            MochiDialogAction("Cancel", MochiDialogActionRole.Cancel),
        ),
    )
}

/** Motion & Effects > Effects value: how many of the four effects are on. */
private fun effectsSummary(s: AppSettings): String {
    val on = listOf(s.tickBadge, s.confetti, s.progressFish, s.celebrate).count { it }
    return when (on) { 4 -> "All on"; 0 -> "Off"; else -> "$on of 4 on" }
}

/** Toasts for Settings actions (Reset tips); provided at the root. */
val LocalSettingsToast = staticCompositionLocalOf<ui.feice.mochi.basic.MochiToastState?> { null }

/** One settings sub-page. */
@Composable
fun SettingsSubPage(page: SettingsPage) {
    if (page == SettingsPage.AppIcon) { AppIconPage(); return }
    val c = LocalSettingsController.current ?: return
    val s = LocalSettings.current
    val ios = LocalIosPalette.current
    NeetPage {
        ProvideBarBlur {
            MochiLazyCompactTitleScaffold(
                title = page.title,
                navigationIcon = { MochiBackButton() },
                background = LocalPageVeil.current,
            ) {
                when (page) {
                    SettingsPage.Style -> {
                        item(key = "style-preview", contentType = "preview") { StylePreview(s.style, Modifier.barBlur()) }
                        item(key = "style-tiles", contentType = "preview") {
                            StylePicker(s.style, Modifier.barBlur()) { st -> c.set { it.copy(style = st) } }
                        }
                        neetListSection(
                            "style-desc",
                            footer = if (s.style == SurfaceStyle.Solid) "Solid: the tab bar, buttons, menus and sheets are plain iOS surfaces. Fastest and calmest." else glassFooter(),
                        ) {
                            row(key = "adaptive") {
                                SwitchRow("Adaptive glass", SFIcons.Appearance, ios.gray, s.glassAdaptive, enabled = s.style != SurfaceStyle.Solid) { v -> c.set { it.copy(glassAdaptive = v) } }
                            }
                        }
                    }
                    SettingsPage.TextSize -> {
                        item(key = "preview", contentType = "preview") { PreviewCard(Modifier.barBlur()) }
                        neetListSection("text", header = "Text", footer = "Follow system text size off: a large phone text size is softened so screens stay tidy. On: follow it fully.") {
                            row(key = "scale") {
                                StepperRow("Text size", SFIcons.Textformat, ios.blue, "${s.textScale}%", s.textScale, 80..130, 5) { v ->
                                    c.set { it.copy(textScale = v) }
                                }
                            }
                            row(key = "weight") {
                                SegmentRow("Font weight", SFIcons.Bold, ios.purple, WeightStyle.entries.map { it.label }, s.weight.ordinal) { i ->
                                    c.set { it.copy(weight = WeightStyle.entries[i]) }
                                }
                            }
                            row(key = "system") {
                                SwitchRow("Follow system text size", SFIcons.Eye, ios.gray, s.fullSystemText) { v -> c.set { it.copy(fullSystemText = v) } }
                            }
                        }
                        neetListSection("size", header = "Size", footer = "Regular is the compact iOS size. Large uses your phone\u2019s display size as is. Row height spaces out tasks.") {
                            row(key = "ui") {
                                SegmentRow("Interface size", SFIcons.Resize, ios.indigo, UiSize.entries.map { it.label }, s.size.ordinal) { i ->
                                    c.set { it.copy(size = UiSize.entries[i]) }
                                }
                            }
                            row(key = "rows") {
                                SegmentRow("Row height", SFIcons.ListBullet, ios.teal, RowDensity.entries.map { it.label }, s.rows.ordinal) { i ->
                                    c.set { it.copy(rows = RowDensity.entries[i]) }
                                }
                            }
                        }
                    }
                    SettingsPage.Shapes -> {
                        item(key = "preview", contentType = "preview") { PreviewCard(Modifier.barBlur()) }
                        neetListSection("corners", header = "Corners", footer = "How round the cards and the new task sheet are.") {
                            row(key = "card") {
                                SliderRow("Cards", SFIcons.SquareOnCircle, ios.teal, "${s.cardRadius} pt", s.cardRadius.toFloat(), 8f..32f, 11) { v ->
                                    c.set { it.copy(cardRadius = v.toInt()) }
                                }
                            }
                            row(key = "sheet") {
                                SliderRow("New task sheet", SFIcons.RectangleDock, ios.blue, "${s.sheetRadius} pt", s.sheetRadius.toFloat(), 12f..44f, 7) { v ->
                                    c.set { it.copy(sheetRadius = v.toInt()) }
                                }
                            }
                        }
                        neetListSection("cells", header = "Day grid", footer = "The shape of each day in Today\u2019s day grid.") {
                            row(key = "shape") {
                                SegmentRow("Day cells", SFIcons.Grid, ios.orange, CellShape.entries.map { it.label }, s.cellShape.ordinal) { i ->
                                    c.set { it.copy(cellShape = CellShape.entries[i]) }
                                }
                            }
                        }
                        neetListSection("icons", header = "Icons", footer = "Outline: plain symbols. Filled: coloured tiles, like iOS Settings. Changes the tab bar and these rows.") {
                            row(key = "icons") {
                                SegmentRow("Icon style", SFIcons.AppIcon, ios.blue, IconStyle.entries.map { it.label }, s.icons.ordinal) { i ->
                                    c.set { it.copy(icons = IconStyle.entries[i]) }
                                }
                            }
                        }
                    }
                    SettingsPage.Bars -> {
                        neetListSection("bar", header = "Tab bar", footer = "Labels under the icons, or icons only. Shrinking tucks the bar into a small circle while you scroll down.") {
                            row(key = "labels") {
                                PickerRow("Labels", SFIcons.RectangleDock, ios.gray, TabLabels.entries.map { it.label }, s.tabLabels.ordinal) { i ->
                                    c.set { it.copy(tabLabels = TabLabels.entries[i]) }
                                }
                            }
                            row(key = "collapse") { SwitchRow("Shrink while scrolling", SFIcons.Resize, ios.blue, s.tabCollapse) { v -> c.set { it.copy(tabCollapse = v) } } }
                        }
                        neetListSection(
                            "blur",
                            header = "Top bar",
                            footer = "What shows through the bar at the top as you scroll. Progressive gets stronger toward the top, like iOS; off, it\u2019s even. Needs Android 12 or later.",
                        ) {
                            row(key = "blur") { SwitchRow("Blur under the top bar", SFIcons.Drop, ios.cyan, s.blur) { v -> c.set { it.copy(blur = v) } } }
                            row(key = "prog") {
                                SwitchRow("Progressive blur", SFIcons.Slider, ios.indigo, s.progressiveBlur, enabled = s.blur) { v ->
                                    c.set { it.copy(progressiveBlur = v) }
                                }
                            }
                            row(key = "strength") {
                                SliderRow("Blur strength", SFIcons.DropFill, ios.teal, "${s.blurStrength}%", s.blurStrength.toFloat(), 10f..100f, 0, enabled = s.blur) { v ->
                                    c.set { it.copy(blurStrength = v.toInt()) }
                                }
                            }
                        }
                        neetListSection("menus", header = "Menus", footer = "How the \u00b7\u00b7\u00b7 menu on Syllabus opens. Press and slide onto an option; let go to pick it.") {
                            row(key = "style") {
                                PickerRow("Menus open", SFIcons.EllipsisCircle, ios.purple, MenuStyle.entries.map { it.label }, s.menuStyle.ordinal) { i ->
                                    c.set { it.copy(menuStyle = MenuStyle.entries[i]) }
                                }
                            }
                            row(key = "trigger") {
                                PickerRow("Open with", SFIcons.HandDraw, ios.orange, MenuTrigger.entries.map { it.label }, s.menuTrigger.ordinal) { i ->
                                    c.set { it.copy(menuTrigger = MenuTrigger.entries[i]) }
                                }
                            }
                        }
                    }
                    SettingsPage.Today -> {
                        item(key = "preview", contentType = "preview") { PreviewCard(Modifier.barBlur()) }
                        neetListSection("show", header = "Show", footer = "What the card at the top of Today shows, and whether finished tasks stay in a Done list.") {
                            row(key = "streak") { SwitchRow("Study streak", SFIcons.FlameFill, ios.orange, s.showStreak) { v -> c.set { it.copy(showStreak = v) } } }
                            row(key = "graph") { SwitchRow("Progress view", SFIcons.Grid, ios.green, s.showGraph) { v -> c.set { it.copy(showGraph = v) } } }
                            row(key = "done") { SwitchRow("Completed tasks", SFIcons.ChecklistFill, ios.indigo, s.showCompleted) { v -> c.set { it.copy(showCompleted = v) } } }
                        }
                        // v0.13.0: the date wheel's tile shape, with the real wheel as a live (spinnable) preview.
                        neetListSection("wheel", header = "Date wheel", footer = "Each day fills as far as you got. Tap a day to see its tasks.") {
                            row(key = "tile") {
                                PickerRow("Tiles", SFIcons.Grid, ios.orange, com.basharat.neet.data.settings.WheelTile.entries.map { it.label }, s.wheelTile.ordinal) { i ->
                                    c.set { it.copy(wheelTile = com.basharat.neet.data.settings.WheelTile.entries[i]) }
                                }
                            }
                            row(key = "tilePreview") {
                                Box(Modifier.fillMaxWidth().barBlur().padding(vertical = 12.dp)) {
                                    com.basharat.neet.ui.today.DayWheelPreview()
                                }
                            }
                        }
                        neetListSection("graph", header = "Day grid", footer = "Each square is a day; darker means more tasks done.") {
                            row(key = "weeks") {
                                val options = WeekOptions
                                val index = options.indexOf(s.graphWeeks).coerceAtLeast(0)
                                PickerRow("Weeks shown", SFIcons.Calendar, ios.red, options.map { if (it == 0) "Fit width" else "$it weeks" }, index) { i ->
                                    c.set { it.copy(graphWeeks = options[i]) }
                                }
                            }
                            row(key = "start") {
                                SegmentRow("Week starts on", SFIcons.CalendarToday, ios.blue, WeekStart.entries.map { it.label }, s.weekStart.ordinal) { i ->
                                    c.set { it.copy(weekStart = WeekStart.entries[i]) }
                                }
                            }
                        }
                    }
                    SettingsPage.Motion -> {
                        item(key = "motion-preview", contentType = "preview") { MotionPreview(Modifier.barBlur()) }
                        neetListSection("motion", header = "Animation", footer = "Speed changes every animation in the app. Reduce motion swaps movement for quick fades.") {
                            row(key = "speed") {
                                SegmentRow("Speed", SFIcons.Hare, ios.pink, Speed.entries.map { it.label }, s.speed.ordinal) { i ->
                                    c.set { it.copy(speed = Speed.entries[i]) }
                                }
                            }
                            row(key = "reduce") { SwitchRow("Reduce motion", SFIcons.Circle, ios.gray, s.reduceMotion) { v -> c.set { it.copy(reduceMotion = v) } } }
                        }
                    }
                    SettingsPage.Effects -> {
                        item(key = "fx-preview", contentType = "preview") { EffectsPreview(Modifier.barBlur()) }
                        neetListSection("ticks", header = "Ticks", footer = "Each tick lifts off the card, turns while the tick draws, presses back in and shines. Off: a quick fill.") {
                            row(key = "badge") { SwitchRow("Badge animation", SFIcons.CheckmarkSeal, ios.green, s.tickBadge) { v -> c.set { it.copy(tickBadge = v) } } }
                        }
                        neetListSection("confetti", header = "Confetti", footer = "A small burst each time you tick a task. A bigger one for the last task of the day.") {
                            row(key = "on") { SwitchRow("Confetti on ticks", SFIcons.BurstFill, ios.pink, s.confetti) { v -> c.set { it.copy(confetti = v) } } }
                            row(key = "amount") {
                                SliderRow("Amount", SFIcons.Burst, ios.orange, "${s.confettiAmount}%", s.confettiAmount.toFloat(), 25f..200f, 0, enabled = s.confetti) { v ->
                                    c.set { it.copy(confettiAmount = v.toInt()) }
                                }
                            }
                        }
                        neetListSection("fish", header = "Syllabus progress", footer = "Little fish swim in the liquid bar on Syllabus (tap it to stir them). With Reduce motion the liquid stays still and the fish hide.") {
                            row(key = "fish") { SwitchRow("Fish in progress bar", SFIcons.DropFill, ios.cyan, s.progressFish) { v -> c.set { it.copy(progressFish = v) } } }
                        }
                        neetListSection(
                            "celebrate",
                            header = "100% celebration",
                            footer = "When a subject, or the whole syllabus, is complete: the tank fills the screen and the fish form a tick. Tap a full bar on Syllabus to see it again.",
                        ) {
                            row(key = "on") { SwitchRow("Celebrate 100%", SFIcons.Sparkles, ios.indigo, s.celebrate) { v -> c.set { it.copy(celebrate = v) } } }
                            row(key = "try") { CelebrationTryRow() }
                        }
                    }
                    SettingsPage.Vibration -> {
                        neetListSection(
                            "vibration",
                            footer = if (s.vibration) {
                                "The phone also vibrates on ticks, swipes, menus and the date wheel. Ignore phone settings vibrates even with touch vibration off."
                            } else {
                                "Off: the app never vibrates. Sounds still play."
                            },
                        ) {
                            row(key = "on") { SwitchRow("Vibration", SFIcons.Waveform, ios.red, s.vibration) { v -> c.set { it.copy(vibration = v) } } }
                            if (s.vibration) {
                                row(key = "strength") {
                                    SliderRow("Strength", SFIcons.Dial, ios.orange, "${s.hapticStrength}%", s.hapticStrength.toFloat(), 20f..150f, 0) { v ->
                                        c.set { it.copy(hapticStrength = v.toInt()) }
                                    }
                                }
                                row(key = "hapticsIgnore") {
                                    SwitchRow("Ignore phone settings", SFIcons.Phone, ios.gray, s.hapticsIgnorePhone) { v -> c.set { it.copy(hapticsIgnorePhone = v) } }
                                }
                            }
                        }
                    }
                    SettingsPage.AppIcon -> Unit
                }
            }
        }
    }
}

/** Today > Remind at task time. Re-arms or cancels every reminder at once when flipped. */
@Composable
private fun ReminderRow(on: Boolean) {
    val c = LocalSettingsController.current ?: return
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    SwitchRow("Remind at task time", SFIcons.BellFill, LocalIosPalette.current.red, on) { v ->
        c.set { it.copy(reminders = v) }
        com.basharat.neet.AppGraph.get(appContext).widgetSync.request()
    }
}

/** A read-only value row (Updates > Version). */
@Composable
private fun InfoRow(title: String, icon: ImageVector, color: Color, value: String) {
    val (lead, style) = leadingFor(icon, color)
    MochiListRow(title = title, value = value, leading = lead, leadingStyle = style, modifier = Modifier.barBlur())
}

/**
 * Updates > Check for updates. Tap = check now. The value says what happened: a spinner while checking, "Up to
 * date", "0.19.0 available" (tap reopens the sheet), "Downloading 40%", or a short reason it couldn't check.
 */
@Composable
private fun CheckUpdatesRow(updater: com.basharat.neet.update.Updater) {
    val ios = LocalIosPalette.current
    val (lead, style) = leadingFor(SFIcons.Arrow2Circlepath, ios.green)
    val phase = updater.phase
    val value: String? = when (phase) {
        com.basharat.neet.update.UpdatePhase.UpToDate -> "Up to date"
        is com.basharat.neet.update.UpdatePhase.CheckFailed -> "Couldn\u2019t check"
        is com.basharat.neet.update.UpdatePhase.Offer -> "${phase.release.version} available"
        is com.basharat.neet.update.UpdatePhase.Failed -> "${phase.release.version} available"
        is com.basharat.neet.update.UpdatePhase.NeedsPermission -> "${phase.release.version} ready"
        is com.basharat.neet.update.UpdatePhase.Downloading ->
            if (phase.total > 0) "Downloading ${(phase.bytes * 100 / phase.total).coerceIn(0, 100)}%" else "Downloading"
        is com.basharat.neet.update.UpdatePhase.Installing -> "Installing"
        else -> null
    }
    val toast = LocalSettingsToast.current
    // A manual check that couldn't reach GitHub says why once, in a toast (no subtitles on Settings rows).
    androidx.compose.runtime.LaunchedEffect(phase) {
        if (phase is com.basharat.neet.update.UpdatePhase.CheckFailed) {
            toast?.show(title = "Couldn\u2019t check for updates", subtitle = phase.message, feedback = ui.feice.mochi.haptic.MochiFeedbackKind.Subtle)
        }
    }
    MochiListRow(
        title = "Check for updates",
        value = value,
        leading = lead,
        leadingStyle = style,
        loading = phase == com.basharat.neet.update.UpdatePhase.Checking,
        onClick = { updater.check(manual = true) },
        modifier = Modifier.barBlur(),
    )
}

/** The quiet line at the very bottom: version, saved-on-phone note, licences. */
@Composable
private fun QuietCredits(modifier: Modifier = Modifier) {
    Text(
        "Finnish ${BuildConfig.VERSION_NAME}. Settings stay on this phone.\nKoi from Android AGSL Shader Playground by Mejdi Hafiene (MIT). Icons: Framework7 Icons (MIT).",
        style = MochiTheme.textStyles.footnote.copy(fontSize = 11.sp, lineHeight = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
        color = MochiTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        maxLines = 5,
        modifier = modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 4.dp, bottom = 24.dp),
    )
}

/** What the chosen glass does on this phone (Mochi's Liquid Glass needs Android 13 for the full effect). */
private fun glassFooter(): String = when {
    android.os.Build.VERSION.SDK_INT >= 33 ->
        "Tab bar, + button, top-bar buttons, menus, sheets and alerts float as Liquid Glass. Adapting flips the glass light or dark to suit what is under it."
    android.os.Build.VERSION.SDK_INT >= 31 -> "This Android version shows a simpler frosted glass (no refraction)."
    else -> "This Android version can't draw glass, so floating surfaces stay solid."
}

private val WeekOptions = listOf(0, 8, 12, 16, 20, 26)

// ---- rows -------------------------------------------------------------------------------------------------

/** Small leading icon: a coloured rounded tile (Filled icon style, iOS Settings) or a plain accent symbol (Outline). */
@Composable
private fun leadingFor(icon: ImageVector, color: Color): Pair<@Composable () -> Unit, MochiListLeadingStyle> {
    val filled = LocalSettings.current.icons == IconStyle.Filled
    return if (filled) {
        Pair({ MochiListIconTile(containerColor = color, size = 28.dp) { SFIcon(icon, tint = Color.White, size = 17.dp) } }, MochiListLeadingStyle.Tile)
    } else {
        Pair({ SFIcon(icon, tint = color, size = 20.dp) }, MochiListLeadingStyle.Symbol)
    }
}

@Composable
private fun PageRow(
    page: SettingsPage,
    icon: ImageVector,
    color: Color,
    value: String?,
    nav: MochiNavigator,
    subtitle: String? = null,
    titleOverride: String? = null,
) {
    val (lead, style) = leadingFor(icon, color)
    MochiListRow(
        title = titleOverride ?: page.title,
        subtitle = subtitle,
        value = value,
        leading = lead,
        leadingStyle = style,
        chevron = true,
        onClick = { nav.push(Routes.settings(page)) },
        modifier = Modifier.barBlur(),
    )
}

/** A plain action row (no chevron): icon, title, tap. */
@Composable
private fun ActionRow(title: String, icon: ImageVector, color: Color, onClick: () -> Unit) {
    val (lead, style) = leadingFor(icon, color)
    MochiListRow(
        title = title,
        leading = lead,
        leadingStyle = style,
        onClick = onClick,
        modifier = Modifier.barBlur(),
    )
}

/** Appearance > App Icon: the current launcher icon as the row's tile, its name as the value. */
@Composable
private fun AppIconRow(key: String, nav: MochiNavigator) {
    val icon = com.basharat.neet.data.AppIcons.byKey(key)
    MochiListRow(
        title = SettingsPage.AppIcon.title,
        value = icon.name,
        leading = { AppIconImage(icon, 28.dp) },
        leadingStyle = MochiListLeadingStyle.Tile,
        chevron = true,
        onClick = { nav.push(Routes.settings(SettingsPage.AppIcon)) },
        modifier = Modifier.barBlur(),
    )
}

@Composable
private fun SwitchRow(title: String, icon: ImageVector, color: Color, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val (lead, style) = leadingFor(icon, color)
    MochiListRow(
        title = title,
        leading = lead,
        leadingStyle = style,
        enabled = enabled,
        trailing = { MochiSwitch(checked = checked, onCheckedChange = if (enabled) onChange else null, enabled = enabled) },
        modifier = Modifier.barBlur(),
    )
}

@Composable
private fun PickerRow(title: String, icon: ImageVector, color: Color, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val (lead, style) = leadingFor(icon, color)
    val items = remember(options) { options.toImmutableList() }
    // Mochi's list picker opens Mochi's iOS 26 menu from the value (press and slide works here too).
    MochiListPickerRow(
        title = title,
        options = items,
        selectedIndex = selected,
        onSelect = onSelect,
        leading = lead,
        leadingStyle = style,
        modifier = Modifier.barBlur(),
    )
}

/** Title + icon on the first line, a full-width segmented control under it (compact iOS 26 style). */
@Composable
private fun SegmentRow(title: String, icon: ImageVector, color: Color, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val items: ImmutableList<String> = remember(options) { options.toImmutableList() }
    Column(Modifier.fillMaxWidth().barBlur().padding(horizontal = MochiListDefaults.RowPadding, vertical = 10.dp)) {
        RowTitle(title, icon, color, null)
        Spacer(Modifier.height(8.dp))
        MochiSegmentedControl(selectedIndex = selected, onSelect = onSelect, items = items, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun SliderRow(
    title: String,
    icon: ImageVector,
    color: Color,
    value: String,
    current: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    enabled: Boolean = true,
    onChange: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth().barBlur().padding(horizontal = MochiListDefaults.RowPadding, vertical = 10.dp)) {
        RowTitle(title, icon, color, value, enabled)
        Spacer(Modifier.height(4.dp))
        MochiSlider(value = current, onValueChange = onChange, valueRange = range, steps = steps, enabled = enabled, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun StepperRow(title: String, icon: ImageVector, color: Color, value: String, current: Int, range: IntRange, step: Int, onChange: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).barBlur().padding(horizontal = MochiListDefaults.RowPadding, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) { RowTitle(title, icon, color, value) }
        Spacer(Modifier.width(12.dp))
        MochiStepper(value = current, onValueChange = onChange, range = range, step = step, showValue = false)
    }
}

@Composable
private fun RowTitle(title: String, icon: ImageVector, color: Color, value: String?, enabled: Boolean = true) {
    val cs = MochiTheme.colorScheme
    val (lead, _) = leadingFor(icon, color)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(30.dp), contentAlignment = Alignment.CenterStart) { lead() }
        Spacer(Modifier.width(8.dp))
        Text(title, style = MochiTheme.textStyles.body, color = if (enabled) cs.onSurface else cs.onSurfaceVariant, maxLines = 2, modifier = Modifier.weight(1f))
        if (value != null) {
            Spacer(Modifier.width(8.dp))
            Text(value, style = AppType.rounded(15.sp), color = cs.onSurfaceVariant, maxLines = 1)
        }
    }
}

/** Accent swatches: tap one; the ring springs over to it. */
@Composable
private fun AccentRow(selected: Int, onSelect: (Int) -> Unit) {
    val dark = MochiTheme.colorScheme.isDark
    val cs = MochiTheme.colorScheme
    Column(Modifier.fillMaxWidth().barBlur().padding(horizontal = MochiListDefaults.RowPadding, vertical = 10.dp)) {
        RowTitle("Accent", SFIcons.PaintbrushFill, Color(if (dark) AccentChoices[selected].third else AccentChoices[selected].second), AccentChoices[selected].first)
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AccentChoices.forEachIndexed { i, (name, light, darkHex) ->
                val color = Color(if (dark) darkHex else light)
                val ring by animateDpAsState(if (i == selected) 2.dp else 0.dp, spring(0.6f, 600f), label = "ring")
                val ringColor by animateColorAsState(if (i == selected) color else Color.Transparent, label = "ringColor")
                Box(
                    Modifier
                        .size(32.dp)
                        .border(ring, ringColor, CircleShape)
                        .padding(4.dp)
                        .background(color, CircleShape)
                        .semantics {
                            contentDescription = name
                            this.selected = i == selected
                        }
                        .clickable(remember { MutableInteractionSource() }, indication = null) { onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (i == selected) SFIcon(SFIcons.Checkmark, tint = Color.White, size = 14.dp)
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(" ", style = MochiTheme.textStyles.footnote, color = cs.onSurfaceVariant, maxLines = 1)
    }
}

/** Live preview: the Today card in miniature (numeral, day cells, one open and one ticked task) in the current look. */
@Composable
private fun PreviewCard(modifier: Modifier = Modifier) {
    val s = LocalSettings.current
    val cs = MochiTheme.colorScheme
    val app = LocalAppColors.current
    val shape = com.basharat.neet.ui.components.cardShape()
    Column(
        modifier
            .fillMaxWidth()
            .background(MochiListDefaults.colors().container, shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("3", style = AppType.numeral(30.sp, FontWeight.Light), color = cs.onSurface, maxLines = 1)
            Spacer(Modifier.width(6.dp))
            Text("of 5 done", style = MochiTheme.textStyles.body, color = cs.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(bottom = 3.dp))
            Spacer(Modifier.weight(1f))
            if (s.showStreak) {
                SFIcon(SFIcons.FlameFill, tint = LocalIosPalette.current.orange, size = 16.dp)
                Spacer(Modifier.width(3.dp))
                Text("6 days", style = AppType.rounded(14.sp, FontWeight.SemiBold), color = cs.onSurface, maxLines = 1, modifier = Modifier.padding(bottom = 2.dp))
            }
        }
        if (s.showGraph && s.progressUi == ProgressUi.Wheel) {
            // v0.11.0: live, spinnable preview of the date wheel with sample days.
            Spacer(Modifier.height(10.dp))
            com.basharat.neet.ui.today.DayWheelPreview()
        } else if (s.showGraph) {
            Spacer(Modifier.height(10.dp))
            val levels = remember { listOf(0f, 0.3f, 0.95f, 0.5f, 0f, 0.72f, 0.3f, 0.5f, 0.95f, 0f, 0.3f, 0.72f, 0.5f, 0.95f) }
            Canvas(Modifier.fillMaxWidth().height(24.dp)) {
                val n = levels.size
                val gap = 4.dp.toPx()
                val cell = ((size.width - gap * (n - 1)) / n).coerceAtMost(size.height)
                val r = CornerRadius(cell * s.cellShape.corner)
                levels.forEachIndexed { i, l ->
                    val x = i * (cell + gap)
                    drawRoundRect(app.cellEmpty, Offset(x, 0f), Size(cell, cell), r)
                    if (l > 0f) drawRoundRect(app.accent, Offset(x, 0f), Size(cell, cell), r, alpha = l)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        PreviewTask("Revise Laws of Motion", false)
        PreviewTask("Solve 30 PYQs", true)
    }
}

@Composable
private fun PreviewTask(title: String, done: Boolean) {
    val cs = MochiTheme.colorScheme
    val rows = LocalSettings.current.rows
    Row(Modifier.fillMaxWidth().heightIn(min = rows.minHeight.dp).padding(vertical = rows.vPad.dp / 2), verticalAlignment = Alignment.CenterVertically) {
        RoundCheck(checked = done, size = 22.dp)
        Spacer(Modifier.width(12.dp))
        Text(title, style = MochiTheme.textStyles.body, color = if (done) cs.onSurfaceVariant else cs.onSurface, maxLines = 2)
    }
}

// ---- live previews (v0.9.0) --------------------------------------------------------------------------------

/**
 * Style picker: five tiles, each a tiny scene (a page of colour with a tab-bar pill floating on it) drawn in that
 * style, so the choice is seen, not read. Tap one; the ring springs over and the real bars change at once.
 */
@Composable
private fun StylePicker(selected: SurfaceStyle, modifier: Modifier = Modifier, onSelect: (SurfaceStyle) -> Unit) {
    val cs = MochiTheme.colorScheme
    val app = LocalAppColors.current
    val feedback = MochiTheme.feedback
    val shape = com.basharat.neet.ui.components.cardShape()
    Row(
        modifier
            .fillMaxWidth()
            .background(MochiListDefaults.colors().container, shape)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SurfaceStyle.entries.forEach { st ->
            val on = st == selected
            val ring by animateDpAsState(if (on) 2.dp else 0.dp, spring(0.6f, 600f), label = "styleRing")
            Column(
                Modifier
                    .weight(1f)
                    .semantics {
                        contentDescription = st.label
                        this.selected = on
                    }
                    .clickable(remember { MutableInteractionSource() }, indication = null) {
                        feedback.toggle(true)
                        onSelect(st)
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val tile = MochiRoundedRectangle(12.dp)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(74.dp)
                        .border(ring, if (on) cs.primary else Color.Transparent, MochiRoundedRectangle(14.dp))
                        .padding(3.dp)
                        .background(MochiDefaultsBg(), tile),
                ) {
                    Canvas(Modifier.matchParentSize()) {
                        val w = size.width
                        val h = size.height
                        val r = CornerRadius(10.dp.toPx())
                        // "Content": four subject-coloured cards.
                        val colors = listOf(app.physics, app.chemistry, app.botany, app.zoology)
                        colors.forEachIndexed { i, col ->
                            val y = h * (0.1f + i * 0.2f)
                            drawRoundRect(col, Offset(w * 0.12f, y), Size(w * (0.76f - i * 0.1f), h * 0.13f), CornerRadius(3.dp.toPx()), alpha = 0.9f)
                        }
                        // The floating pill, in this style.
                        val pill = Size(w * 0.82f, h * 0.24f)
                        val at = Offset((w - pill.width) / 2f, h - pill.height - 5.dp.toPx())
                        val pr = CornerRadius(pill.height / 2f)
                        val dark = cs.isDark
                        when (st) {
                            SurfaceStyle.Solid -> drawRoundRect(if (dark) Color(0xFF2C2C2E) else Color.White, at, pill, pr)
                            SurfaceStyle.Glass, SurfaceStyle.Thick, SurfaceStyle.Tinted -> {
                                // Lens: the content under the pill, a little magnified, then a thin rim.
                                val a = when (st) { SurfaceStyle.Thick -> 0.55f; SurfaceStyle.Tinted -> 0.2f; else -> 0.22f }
                                drawRoundRect((if (dark) Color.Black else Color.White), at, pill, pr, alpha = a)
                                if (st == SurfaceStyle.Tinted) drawRoundRect(cs.primary, at, pill, pr, alpha = 0.3f)
                                drawRoundRect(Color.White, at, pill, pr, alpha = if (dark) 0.35f else 0.85f, style = Stroke(1.dp.toPx()))
                            }
                            SurfaceStyle.Frosted -> drawRoundRect(if (dark) Color(0xFF3A3A3C) else Color(0xFFF7F7F9), at, pill, pr, alpha = 0.82f)
                        }
                        // Three tab dots on the pill.
                        for (i in 0 until 3) {
                            val cx = at.x + pill.width * (0.22f + i * 0.28f)
                            drawCircle(if (i == 0) cs.primary else cs.onSurface.copy(alpha = 0.35f), radius = pill.height * 0.16f, center = Offset(cx, at.y + pill.height / 2f))
                        }
                        drawRoundRect(cs.onSurface, Offset.Zero, size, r, alpha = 0.06f, style = Stroke(0.5.dp.toPx()))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    st.label.replace(" glass", "").replace("Liquid Glass", "Glass"),
                    style = MochiTheme.textStyles.footnote,
                    color = if (on) cs.primary else cs.onSurfaceVariant,
                    maxLines = 1,
                    minFontScale = 0.8f,
                )
            }
        }
    }
}

/**
 * Style page (v0.9.0 test pass): one large live preview. A miniature page of subject cards drifts slowly upward under
 * a floating tab bar and round +, drawn in the chosen style: glass magnifies what is under it (a lens) with a thin
 * rim, Thick is heavier, Tinted takes the accent, Frosted is a soft milky sheet, Solid is a plain surface. Switching
 * styles cross-fades on a spring. Still under Reduce motion.
 */
@Composable
private fun StylePreview(selected: SurfaceStyle, modifier: Modifier = Modifier) {
    val cs = MochiTheme.colorScheme
    val app = LocalAppColors.current
    val reduce = ui.feice.mochi.anim.mochiReduceMotion()
    val shape = com.basharat.neet.ui.components.cardShape()
    val bg = MochiDefaultsBg()
    val card = MochiListDefaults.colors().container
    val weights = SurfaceStyle.entries.map { st ->
        androidx.compose.animation.core.animateFloatAsState(if (st == selected) 1f else 0f, spring(1f, 380f), label = "styleW").value
    }
    val inf = androidx.compose.animation.core.rememberInfiniteTransition(label = "styleDrift")
    val driftAnim = inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween<Float>(9000, easing = androidx.compose.animation.core.LinearEasing)),
        label = "drift",
    )
    val drift = if (reduce) 0f else driftAnim.value
    Box(
        modifier
            .fillMaxWidth()
            .background(card, shape)
            .padding(10.dp)
            .semantics { contentDescription = "Preview of the ${selected.label} style" },
    ) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(200.dp)
                .graphicsLayer { clip = true; this.shape = MochiRoundedRectangle(14.dp) }
                .background(bg),
        ) {
            val w = size.width
            val h = size.height
            val subjects = listOf(app.physics, app.chemistry, app.botany, app.zoology)
            val rowH = 46.dp.toPx()
            val gap = 10.dp.toPx()
            val period = (rowH + gap) * subjects.size
            val scroll = drift * period
            val side = 14.dp.toPx()
            fun androidx.compose.ui.graphics.drawscope.DrawScope.content() {
                var i = 0
                var y = side - scroll
                while (y < h + period) {
                    if (y + rowH > -rowH) {
                        val col = subjects[i % subjects.size]
                        // Colourful content (a tinted card per subject), so the glass has something to show.
                        drawRoundRect(card, Offset(side, y), Size(w - side * 2, rowH), CornerRadius(12.dp.toPx()))
                        drawRoundRect(col, Offset(side, y), Size(w - side * 2, rowH), CornerRadius(12.dp.toPx()), alpha = 0.22f)
                        drawRoundRect(col, Offset(side + 12.dp.toPx(), y + rowH * 0.3f), Size(rowH * 0.4f, rowH * 0.4f), CornerRadius(rowH * 0.2f))
                        drawRoundRect(cs.onSurface.copy(alpha = 0.18f), Offset(side + 12.dp.toPx() + rowH * 0.6f, y + rowH * 0.36f), Size((w - side * 2) * (0.62f - (i % 3) * 0.12f), rowH * 0.12f), CornerRadius(4f))
                        drawRoundRect(col.copy(alpha = 0.9f), Offset(side + 12.dp.toPx() + rowH * 0.6f, y + rowH * 0.58f), Size((w - side * 2) * (0.3f + (i % 2) * 0.18f), rowH * 0.1f), CornerRadius(4f))
                    }
                    y += rowH + gap
                    i++
                }
            }
            content()
            // Floating bar: a pill with three tabs and a round + beside it, as on the real screen.
            val barH = 52.dp.toPx()
            val plusD = barH
            val barGap = 10.dp.toPx()
            val pill = Size(w - side * 2 - plusD - barGap, barH)
            val pillAt = Offset(side, h - barH - 12.dp.toPx())
            val plusAt = Offset(side + pill.width + barGap, pillAt.y)
            val shapes = listOf(
                androidx.compose.ui.geometry.RoundRect(pillAt.x, pillAt.y, pillAt.x + pill.width, pillAt.y + barH, CornerRadius(barH / 2f)),
                androidx.compose.ui.geometry.RoundRect(plusAt.x, plusAt.y, plusAt.x + plusD, plusAt.y + plusD, CornerRadius(plusD / 2f)),
            )
            val dark = cs.isDark
            SurfaceStyle.entries.forEachIndexed { si, st ->
                val a = weights[si]
                if (a <= 0.01f) return@forEachIndexed
                shapes.forEach { rr ->
                    val path = androidx.compose.ui.graphics.Path().apply { addRoundRect(rr) }
                    val c = Offset(rr.left + rr.width / 2f, rr.top + rr.height / 2f)
                    when (st) {
                        SurfaceStyle.Solid -> {
                            drawPath(path, if (dark) Color(0xFF2C2C2E) else Color.White, alpha = a)
                            drawPath(path, cs.onSurface, alpha = 0.08f * a, style = Stroke(0.5.dp.toPx()))
                        }
                        SurfaceStyle.Frosted -> {
                            drawPath(path, if (dark) Color(0xFF3A3A3C) else Color(0xFFF7F7F9), alpha = 0.9f * a)
                            drawPath(path, cs.onSurface, alpha = 0.06f * a, style = Stroke(0.5.dp.toPx()))
                        }
                        else -> {
                            // Lens: the content under it, magnified 1.12x about its centre, then the material and a rim.
                            val veil = when (st) { SurfaceStyle.Thick -> 0.62f; SurfaceStyle.Tinted -> 0.2f; else -> 0.3f }
                            drawContext.canvas.saveLayer(androidx.compose.ui.geometry.Rect(rr.left, rr.top, rr.right, rr.bottom), androidx.compose.ui.graphics.Paint().apply { alpha = a })
                            clipPath(path) {
                                drawRect(bg)
                                scale(1.12f, 1.12f, pivot = c) { content() }
                                drawPath(path, if (dark) Color.Black else Color.White, alpha = veil)
                                if (st == SurfaceStyle.Tinted) drawPath(path, cs.primary, alpha = 0.26f)
                            }
                            // Rim: a faint dark edge outside, a bright specular edge inside (reads on light and dark).
                            drawPath(path, Color.Black, alpha = if (dark) 0.5f else 0.12f, style = Stroke(1.dp.toPx()))
                            clipPath(path) { drawPath(path, Color.White, alpha = if (dark) 0.28f else 0.95f, style = Stroke(2.5.dp.toPx())) }
                            drawContext.canvas.restore()
                        }
                    }
                }
            }
            // Tabs and the + on top.
            for (i in 0 until 3) {
                val cx = pillAt.x + pill.width * (0.18f + i * 0.32f)
                val cy = pillAt.y + barH / 2f
                if (i == 0) drawRoundRect(cs.primary.copy(alpha = 0.14f), Offset(cx - pill.width * 0.14f, pillAt.y + 5.dp.toPx()), Size(pill.width * 0.28f, barH - 10.dp.toPx()), CornerRadius((barH - 10.dp.toPx()) / 2f))
                drawCircle(if (i == 0) cs.primary else cs.onSurface.copy(alpha = 0.4f), radius = 5.dp.toPx(), center = Offset(cx, cy))
            }
            val pc = Offset(plusAt.x + plusD / 2f, plusAt.y + plusD / 2f)
            val arm = 9.dp.toPx()
            val st = Stroke(2.2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(cs.primary, Offset(pc.x - arm, pc.y), Offset(pc.x + arm, pc.y), strokeWidth = st.width, cap = st.cap)
            drawLine(cs.primary, Offset(pc.x, pc.y - arm), Offset(pc.x, pc.y + arm), strokeWidth = st.width, cap = st.cap)
        }
    }
}

@Composable
private fun MochiDefaultsBg(): Color = ui.feice.mochi.theme.MochiDefaults.groupedBackground()

/** Effects preview: the real fish tank (tap to stir) and a real tick that throws the real confetti. */
@Composable
private fun EffectsPreview(modifier: Modifier = Modifier) {
    val s = LocalSettings.current
    val cs = MochiTheme.colorScheme
    val confetti = com.basharat.neet.ui.components.LocalConfetti.current
    val shape = com.basharat.neet.ui.components.cardShape()
    var ticked by remember { mutableStateOf(false) }
    val anchor = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    androidx.compose.runtime.LaunchedEffect(ticked) {
        if (ticked) { kotlinx.coroutines.delay(1400); ticked = false }
    }
    Column(
        modifier
            .fillMaxWidth()
            .background(MochiListDefaults.colors().container, shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text("Preview", style = MochiTheme.textStyles.footnote, color = cs.onSurfaceVariant, maxLines = 1)
        Spacer(Modifier.height(8.dp))
        com.basharat.neet.ui.components.LiquidProgressBar(
            progress = 0.62f,
            color = LocalAppColors.current.physics,
            key = "preview",
            label = "Preview",
            fish = s.progressFish,
            onTap = {},
        )
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clickable(remember { MutableInteractionSource() }, indication = null) {
                    if (!ticked) {
                        ticked = true
                        val at = anchor[0]?.takeIf { it.isAttached }?.let { c -> c.localToRoot(Offset(c.size.width / 2f, c.size.height / 2f)) }
                        confetti?.burst(at ?: Offset.Unspecified, com.basharat.neet.ui.components.Burst.Normal, tickSound = true)
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundCheck(checked = ticked, size = 22.dp, modifier = Modifier.onPlaced { anchor[0] = it })
            Spacer(Modifier.width(12.dp))
            Text(if (s.confetti) "Tap to try confetti" else "Confetti is off", style = MochiTheme.textStyles.body, color = cs.onSurface, maxLines = 2)
        }
    }
}

/** Motion preview: a knob that springs across its track with the current speed (or snaps under Reduce motion), with the current haptic. */
@Composable
private fun MotionPreview(modifier: Modifier = Modifier) {
    val s = LocalSettings.current
    val cs = MochiTheme.colorScheme
    val feedback = MochiTheme.feedback
    val reduce = ui.feice.mochi.anim.mochiReduceMotion()
    val shape = com.basharat.neet.ui.components.cardShape()
    var right by remember { mutableStateOf(false) }
    val pos = remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(right, reduce, s.speed) {
        val goal = if (right) 1f else 0f
        if (reduce) pos.snapTo(goal) else pos.animateTo(goal, spring(0.62f, 380f * s.speed.factor * s.speed.factor))
    }
    Column(
        modifier
            .fillMaxWidth()
            .background(MochiListDefaults.colors().container, shape)
            .clickable(remember { MutableInteractionSource() }, indication = null) {
                right = !right
                feedback.toggle(right)
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text("Tap to try", style = MochiTheme.textStyles.footnote, color = cs.onSurfaceVariant, maxLines = 1)
        Spacer(Modifier.height(10.dp))
        val accent = cs.primary
        val track = LocalAppColors.current.cellEmpty
        Canvas(Modifier.fillMaxWidth().height(32.dp)) {
            val h = size.height
            drawRoundRect(track, Offset.Zero, size, CornerRadius(h / 2f))
            val knob = h - 6.dp.toPx()
            val x = 3.dp.toPx() + (size.width - knob - 6.dp.toPx()) * pos.value
            drawRoundRect(accent, Offset(3.dp.toPx(), 3.dp.toPx()), Size(x + knob - 3.dp.toPx(), knob), CornerRadius(knob / 2f), alpha = 0.22f)
            drawCircle(accent, radius = knob / 2f, center = Offset(x + knob / 2f, h / 2f))
        }
    }
}

/** "Play it now": the 100 % moment as a preview (Physics colours, no real numbers). */
@Composable
private fun CelebrationTryRow() {
    val celebration = com.basharat.neet.ui.components.LocalCelebration.current
    val ios = LocalIosPalette.current
    val s = LocalSettings.current
    val (lead, style) = leadingFor(SFIcons.PlayCircle, ios.indigo)
    MochiListRow(
        title = "Play it now",
        leading = lead,
        leadingStyle = style,
        enabled = s.celebrate,
        onClick = if (s.celebrate) ({
            celebration?.play(com.basharat.neet.ui.components.Moment(com.basharat.neet.data.Subject.PHYSICS, 0, 0, replay = true))
        }) else null,
        modifier = Modifier.barBlur(),
    )
}
