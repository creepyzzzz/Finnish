package com.finnish.app.ui.settings

import com.finnish.app.ui.components.show
import ui.feice.mochi.theme.feedback
import kotlinx.coroutines.launch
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
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.LaunchedEffect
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
import com.finnish.app.BuildConfig
import com.finnish.app.data.settings.AccentChoices
import com.finnish.app.data.settings.AppSettings
import com.finnish.app.data.settings.CellShape
import com.finnish.app.data.settings.GridCell
import com.finnish.app.data.settings.IconStyle
import com.finnish.app.data.settings.MenuStyle
import com.finnish.app.data.settings.MenuTrigger
import com.finnish.app.data.settings.ProgressUi
import com.finnish.app.data.settings.RowDensity
import com.finnish.app.data.settings.SettingsController
import com.finnish.app.data.settings.Speed
import com.finnish.app.data.settings.PaperPlaneSlowMo
import com.finnish.app.data.settings.TabLabels
import com.finnish.app.data.settings.ThemeMode
import com.finnish.app.data.settings.SurfaceStyle
import com.finnish.app.data.settings.UiSize
import com.finnish.app.data.settings.WeekStart
import com.finnish.app.data.settings.WeightStyle
import com.finnish.app.ui.TabReselect
import com.finnish.app.ui.common.Routes
import com.finnish.app.ui.components.ProvideBarBlur
import com.finnish.app.ui.components.RoundCheck
import com.finnish.app.ui.components.barBlur
import com.finnish.app.ui.icons.SFIcon
import com.finnish.app.ui.icons.SFIcons
import com.finnish.app.ui.theme.AppType
import com.finnish.app.ui.theme.LocalAppColors
import com.finnish.app.ui.theme.LocalPageVeil
import com.finnish.app.ui.theme.LocalSettings
import com.finnish.app.ui.theme.NeetPage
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
import com.finnish.app.ui.components.neetListSection
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiLazyCompactTitleScaffold
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.navigation.MochiNavigator
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.emphasized

/** The settings owner, provided at the root. */
val LocalSettingsController = staticCompositionLocalOf<SettingsController?> { null }

/**
 * Settings sub-pages (pushed with Mochi's side push). Stored nowhere: names only form routes (`Routes.settings`),
 * so they may change between versions. v0.18.0 map: see AGENTS.md "v0.18.0 changes".
 */
enum class SettingsPage(val title: String) {
    Style("Style"), TextSize("Text & Size"), Shapes("Shapes & Icons"), Bars("Bars & Menus"), AppIcon("App Icon"),
    Today("Today Layout"), Motion("Motion"), Effects("Effects"), Account("Google Account"),
    // v0.40.0 category pages (the Settings home rows).
    Appearance("Appearance"), TodayHome("Today"), Syllabus("Syllabus"), MotionEffects("Motion & Effects"),
    SoundHaptics("Sound & Haptics"), Widgets("Widgets"), Backup("Backup"), Updates("Updates"), HelpAbout("Help & About"),
}

/*
 * Settings tab (v0.18.0 information architecture, v0.19.0 iOS text diet). A live preview on top, then the groups in
 * the order people reach for them: Appearance, Today, Syllabus, Motion & Effects, Sound & Vibration, Widget, Updates,
 * Help, then Reset to Defaults and the credits. Rows are short Title Case nouns with the value on the right (iOS
 * "Value1"), every row has an iOS Settings colour tile (whatever the tab bar's Icon style), and there are almost no
 * footers: only where a short line prevents a real mistake (Play on Silent, Reset). Explanations live in a small
 * (i) beside a row (Mochi's popover) or in the live previews. Every change applies on the next frame and is saved
 * on the phone; stored keys and defaults are unchanged from v0.18.0.
 */
@Composable
fun SettingsScreen(nav: MochiNavigator) {
    val c = LocalSettingsController.current ?: return
    val s = LocalSettings.current
    val listState = rememberLazyListState()
    val ios = LocalIosPalette.current
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val updater = remember { com.finnish.app.AppGraph.get(appContext).updater }
    TabReselect { listState.animateScrollToItem(0) }
    ProvideBarBlur {
        MochiLazyLargeTitleScaffold(title = "Settings", listState = listState, background = LocalPageVeil.current) {
            // v0.40.0: iOS-style home. The Google account first, then one row per category, each its own page.
            neetListSection("account") {
                row(key = "account") { AccountRow(nav) }
            }
            neetListSection("look") {
                row(key = "appearance") { PageRow(SettingsPage.Appearance, SFIcons.Appearance, ios.blue, s.theme.label, nav) }
                row(key = "today") { PageRow(SettingsPage.TodayHome, SFIcons.CalendarToday, ios.red, progressLabel(s.progressUi), nav) }
                row(key = "syllabus") { PageRow(SettingsPage.Syllabus, SFIcons.BookFill, ios.orange, null, nav) }
            }
            neetListSection("feel") {
                row(key = "motion") { PageRow(SettingsPage.MotionEffects, SFIcons.Sparkles, ios.purple, if (s.reduceMotion) "Reduced" else effectsSummary(s), nav) }
                row(key = "sound") { PageRow(SettingsPage.SoundHaptics, SFIcons.Speaker, ios.pink, soundValue(s), nav) }
                row(key = "widgets") { PageRow(SettingsPage.Widgets, SFIcons.Widget, ios.teal, null, nav) }
            }
            neetListSection("system") {
                row(key = "backup") {
                    val acct = com.finnish.app.data.backup.CloudBackup.ui
                    PageRow(SettingsPage.Backup, SFIcons.CloudFill, ios.blue, if (acct.email == null) "Off" else "On", nav)
                }
                row(key = "updates") { PageRow(SettingsPage.Updates, SFIcons.ArrowDownCircleFill, ios.gray, updater.currentVersion, nav) }
                row(key = "help") { PageRow(SettingsPage.HelpAbout, SFIcons.QuestionCircle, ios.indigo, null, nav) }
            }
            item(key = "about") { QuietCredits(Modifier.barBlur()) }
        }
    }
}

/** Motion & Effects > Effects value: how many of the four effects are on. */
private fun effectsSummary(s: AppSettings): String {
    val all = listOf(s.tickBadge, s.dayMelody, s.paperPlane, s.inkTheme, s.fishSwitch, s.inkStrike, s.badgesTravel, s.fishLeap, s.widgetBadge, s.dayTurn, s.confetti, s.progressFish, s.koiHatch, s.inkFade, s.examMoon, s.celebrate, s.sleepingFish)
    val on = all.count { it }
    return when (on) { all.size -> "All On"; 0 -> "Off"; else -> "$on On" }
}

/** Sound & Haptics value on the Settings home. */
private fun soundValue(s: AppSettings): String = when {
    s.sounds && s.vibration -> "On"
    s.sounds -> "Sounds Only"
    s.vibration -> "Haptics Only"
    else -> "Off"
}

/** Short value for the Style row ("Liquid Glass" -> "Glass", "Thick glass" -> "Thick"), so the row never truncates. */
private fun styleValue(st: SurfaceStyle): String = when (st) {
    SurfaceStyle.Solid -> "Solid"
    SurfaceStyle.Glass -> "Glass"
    SurfaceStyle.Thick -> "Thick"
    SurfaceStyle.Frosted -> "Frosted"
    SurfaceStyle.Tinted -> "Tinted"
}

/** Settings' short words for the Today progress view (the stored enum and its labels are unchanged). */
private fun progressLabel(p: ProgressUi): String = when (p) {
    ProgressUi.Wheel -> "Wheel"
    ProgressUi.Grid -> "Grid"
}

/** Toasts for Settings actions (Reset tips); provided at the root. */
val LocalSettingsToast = staticCompositionLocalOf<ui.feice.mochi.basic.MochiToastState?> { null }

/** One settings sub-page. */
@Composable
fun SettingsSubPage(page: SettingsPage, nav: MochiNavigator) {
    if (page == SettingsPage.AppIcon) { AppIconPage(); return }
    if (page == SettingsPage.Account || page == SettingsPage.Backup) { AccountPage(page.title); return }
    var confirmReset by remember { mutableStateOf(false) }
    val guide = com.finnish.app.ui.guide.LocalGuide.current
    val toast = LocalSettingsToast.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val updater = remember { com.finnish.app.AppGraph.get(context.applicationContext).updater }
    com.finnish.app.ui.guide.GuideBlocker("resetDialog", confirmReset)
    val c = LocalSettingsController.current ?: return
    val s = LocalSettings.current
    val ios = LocalIosPalette.current
    // v0.25.0: switches the widget reads (Widget Ticks, Reduce Motion) redraw it at once.
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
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
                        // Only older Android gets a line here: it can't draw the full glass the preview shows.
                        neetListSection("style-desc", footer = glassFooter()) {
                            row(key = "adaptive") {
                                SwitchRow(
                                    "Adaptive",
                                    SFIcons.Appearance,
                                    ios.gray,
                                    s.glassAdaptive,
                                    enabled = s.style != SurfaceStyle.Solid,
                                    info = "The glass turns light or dark to suit what\u2019s under it.",
                                ) { v -> c.set { it.copy(glassAdaptive = v) } }
                            }
                        }
                    }
                    SettingsPage.TextSize -> {
                        item(key = "preview", contentType = "preview") { PreviewCard(Modifier.barBlur()) }
                        neetListSection("text", header = "Text") {
                            row(key = "scale") {
                                StepperRow("Text Size", SFIcons.Textformat, ios.blue, "${s.textScale}%", s.textScale, 80..130, 5) { v ->
                                    c.set { it.copy(textScale = v) }
                                }
                            }
                            row(key = "weight") {
                                SegmentRow("Font Weight", SFIcons.Bold, ios.purple, WeightStyle.entries.map { it.label }, s.weight.ordinal) { i ->
                                    c.set { it.copy(weight = WeightStyle.entries[i]) }
                                }
                            }
                            row(key = "system") {
                                SwitchRow(
                                    "Phone Text",
                                    SFIcons.Eye,
                                    ios.gray,
                                    s.fullSystemText,
                                    info = "On: follow your phone\u2019s text size fully. Off: a large phone size is softened so screens stay tidy.",
                                ) { v -> c.set { it.copy(fullSystemText = v) } }
                            }
                        }
                        neetListSection("size", header = "Size") {
                            row(key = "ui") {
                                SegmentRow("Interface", SFIcons.Resize, ios.indigo, UiSize.entries.map { it.label }, s.size.ordinal) { i ->
                                    c.set { it.copy(size = UiSize.entries[i]) }
                                }
                            }
                            row(key = "rows") {
                                SegmentRow("Row Height", SFIcons.ListBullet, ios.teal, RowDensity.entries.map { it.label }, s.rows.ordinal) { i ->
                                    c.set { it.copy(rows = RowDensity.entries[i]) }
                                }
                            }
                        }
                    }
                    SettingsPage.Shapes -> {
                        item(key = "preview", contentType = "preview") { PreviewCard(Modifier.barBlur()) }
                        neetListSection("corners", header = "Corners") {
                            row(key = "card") {
                                SliderRow("Cards", SFIcons.SquareOnCircle, ios.teal, "${s.cardRadius} pt", s.cardRadius.toFloat(), 8f..32f, 11) { v ->
                                    c.set { it.copy(cardRadius = v.toInt()) }
                                }
                            }
                            row(key = "sheet") {
                                SliderRow("New Task Sheet", SFIcons.RectangleDock, ios.blue, "${s.sheetRadius} pt", s.sheetRadius.toFloat(), 12f..44f, 7) { v ->
                                    c.set { it.copy(sheetRadius = v.toInt()) }
                                }
                            }
                        }
                        neetListSection("cells", header = "Day Grid") {
                            row(key = "shape") {
                                SegmentRow("Day Cells", SFIcons.Grid, ios.orange, CellShape.entries.map { it.label }, s.cellShape.ordinal) { i ->
                                    c.set { it.copy(cellShape = CellShape.entries[i]) }
                                }
                            }
                        }
                        neetListSection("icons", header = "Tab Bar") {
                            row(key = "icons") {
                                SegmentRow("Tab Icons", SFIcons.AppIcon, ios.blue, IconStyle.entries.map { it.label }, s.icons.ordinal) { i ->
                                    c.set { it.copy(icons = IconStyle.entries[i]) }
                                }
                            }
                        }
                    }
                    SettingsPage.Bars -> {
                        neetListSection("bar", header = "Tab Bar") {
                            row(key = "labels") {
                                PickerRow("Labels", SFIcons.RectangleDock, ios.gray, TabLabels.entries.map { tabLabelsValue(it) }, s.tabLabels.ordinal) { i ->
                                    c.set { it.copy(tabLabels = TabLabels.entries[i]) }
                                }
                            }
                            row(key = "collapse") {
                                SwitchRow("Auto-Shrink", SFIcons.Resize, ios.blue, s.tabCollapse, info = "Scrolling down tucks the tab bar into a small circle.") { v ->
                                    c.set { it.copy(tabCollapse = v) }
                                }
                            }
                        }
                        neetListSection(
                            "blur",
                            header = "Top Bar",
                            footer = if (android.os.Build.VERSION.SDK_INT < 31) "Blur needs Android 12 or later." else null,
                        ) {
                            row(key = "blur") { SwitchRow("Blur", SFIcons.Drop, ios.cyan, s.blur) { v -> c.set { it.copy(blur = v) } } }
                            row(key = "prog") {
                                SwitchRow(
                                    "Progressive",
                                    SFIcons.Slider,
                                    ios.indigo,
                                    s.progressiveBlur,
                                    enabled = s.blur,
                                    info = "Stronger toward the top of the screen, like iOS. Off: even all the way down.",
                                ) { v -> c.set { it.copy(progressiveBlur = v) } }
                            }
                            row(key = "strength") {
                                SliderRow("Strength", SFIcons.DropFill, ios.teal, "${s.blurStrength}%", s.blurStrength.toFloat(), 10f..100f, 0, enabled = s.blur) { v ->
                                    c.set { it.copy(blurStrength = v.toInt()) }
                                }
                            }
                        }
                        neetListSection("menus", header = "Menus") {
                            row(key = "style") {
                                PickerRow("Opens", SFIcons.EllipsisCircle, ios.purple, MenuStyle.entries.map { menuStyleValue(it) }, s.menuStyle.ordinal) { i ->
                                    c.set { it.copy(menuStyle = MenuStyle.entries[i]) }
                                }
                            }
                            row(key = "trigger") {
                                PickerRow("Open With", SFIcons.HandDraw, ios.orange, MenuTrigger.entries.map { it.label }, s.menuTrigger.ordinal) { i ->
                                    c.set { it.copy(menuTrigger = MenuTrigger.entries[i]) }
                                }
                            }
                        }
                    }
                    SettingsPage.Today -> {
                        item(key = "preview", contentType = "preview") { PreviewCard(Modifier.barBlur()) }
                        neetListSection("show", header = "Show") {
                            row(key = "streak") { SwitchRow("Study Streak", lead = { FlameTile() }, checked = s.showStreak) { v -> c.set { it.copy(showStreak = v) } } }
                            row(key = "graph") { SwitchRow("Progress", SFIcons.Grid, ios.green, s.showGraph) { v -> c.set { it.copy(showGraph = v) } } }
                            row(key = "done") {
                                SwitchRow("Done List", SFIcons.ChecklistFill, ios.indigo, s.showCompleted, info = "Finished tasks stay under Done. Off: they leave the list.") { v ->
                                    c.set { it.copy(showCompleted = v) }
                                }
                            }
                        }
                        // v0.13.0: the date wheel's tile shape, with the real wheel as a live (spinnable) preview.
                        neetListSection("wheel", header = "Date Wheel") {
                            row(key = "tile") {
                                PickerRow("Tiles", SFIcons.Grid, ios.orange, com.finnish.app.data.settings.WheelTile.entries.map { wheelTileValue(it) }, s.wheelTile.ordinal) { i ->
                                    c.set { it.copy(wheelTile = com.finnish.app.data.settings.WheelTile.entries[i]) }
                                }
                            }
                            row(key = "tilePreview") {
                                Box(Modifier.fillMaxWidth().barBlur().padding(vertical = 12.dp)) {
                                    com.finnish.app.ui.today.DayWheelPreview()
                                }
                            }
                        }
                        neetListSection("graph", header = "Day Grid") {
                            row(key = "weeks") {
                                val options = WeekOptions
                                val index = options.indexOf(s.graphWeeks).coerceAtLeast(0)
                                PickerRow("Weeks", SFIcons.Calendar, ios.red, options.map { if (it == 0) "Fit" else "$it" }, index) { i ->
                                    c.set { it.copy(graphWeeks = options[i]) }
                                }
                            }
                            row(key = "start") {
                                SegmentRow("Week Starts", SFIcons.CalendarToday, ios.blue, WeekStart.entries.map { it.label }, s.weekStart.ordinal) { i ->
                                    c.set { it.copy(weekStart = WeekStart.entries[i]) }
                                }
                            }
                        }
                    }
                    SettingsPage.Motion -> {
                        item(key = "motion-preview", contentType = "preview") { MotionPreview(Modifier.barBlur()) }
                        neetListSection("motion", header = "Animation") {
                            row(key = "speed") {
                                SegmentRow("Speed", SFIcons.Hare, ios.pink, Speed.entries.map { it.label }, s.speed.ordinal) { i ->
                                    c.set { it.copy(speed = Speed.entries[i]) }
                                }
                            }
                            row(key = "reduce") {
                                SwitchRow("Reduce Motion", SFIcons.Circle, ios.gray, s.reduceMotion) { v ->
                                    c.set { it.copy(reduceMotion = v) }
                                    com.finnish.app.AppGraph.get(appContext).widgetSync.request()
                                }
                            }
                        }
                    }
                    SettingsPage.Effects -> {
                        item(key = "fx-preview", contentType = "preview") { EffectsPreview(Modifier.barBlur()) }
                        neetListSection("ticks", header = "Ticks") {
                            row(key = "badge") {
                                SwitchRow(
                                    "Tick Badges",
                                    SFIcons.CheckmarkSeal,
                                    ios.green,
                                    s.tickBadge,
                                    info = "Ticks lift, turn and shine. The last task of the day sets the tick free as Tickfish. Off: a quick fill.",
                                    living = LivingKind.TickBadge,
                                ) { v -> c.set { it.copy(tickBadge = v) } }
                            }
                            row(key = "ink-strike") {
                                SwitchRow(
                                    "Ink Strike",
                                    SFIcons.Pencil,
                                    ios.orange,
                                    s.inkStrike,
                                    info = "Ticking a task or subtask strikes it through with a hand-drawn ink line, quick or slow like your tap. Unticking lifts the ink. Off: the title just turns grey.",
                                    living = LivingKind.InkStrike,
                                ) { v -> c.set { it.copy(inkStrike = v) } }
                            }
                            row(key = "melody") {
                                SwitchRow(
                                    "Day Melody",
                                    SFIcons.Speaker,
                                    ios.purple,
                                    s.dayMelody,
                                    enabled = s.sounds,
                                    info = "Each tick on Today plays the next note of the day\u2019s tune, a different one each weekday. The last task of the day finishes it. Needs In-App Sounds.",
                                    living = LivingKind.Melody,
                                ) { v -> c.set { it.copy(dayMelody = v) } }
                            }
                            row(key = "travel") {
                                SwitchRow(
                                    "Badges Travel",
                                    SFIcons.SquareStack,
                                    ios.indigo,
                                    s.badgesTravel,
                                    info = "Opening a chapter, its ticks and name fly from the row into the page, and home again when you go back.",
                                    living = LivingKind.BadgesTravel,
                                ) { v -> c.set { it.copy(badgesTravel = v) } }
                            }
                            row(key = "leap") {
                                SwitchRow(
                                    "Fish Leap",
                                    SFIcons.Waveform,
                                    ios.teal,
                                    s.fishLeap,
                                    info = "Finishing a chapter, a little fish leaps along its ticks and dives into the count.",
                                    living = LivingKind.FishLeap,
                                ) { v -> c.set { it.copy(fishLeap = v) } }
                            }
                            row(key = "leap-try") { FishLeapTryRow() }
                            row(key = "widget-badge") {
                                SwitchRow(
                                    "Widget Ticks",
                                    SFIcons.Widget,
                                    ios.teal,
                                    s.widgetBadge,
                                    info = "On the home screen widget, a circle you tap turns into the badge right away and draws its tick. Off: the plain circle. Needs Android 12 or later.",
                                    living = LivingKind.WidgetTicks,
                                ) { v ->
                                    c.set { it.copy(widgetBadge = v) }
                                    com.finnish.app.AppGraph.get(appContext).widgetSync.request()
                                }
                            }
                        }
                        neetListSection("deleting", header = "Deleting") {
                            row(key = "paper-plane") {
                                SwitchRow(
                                    "Paper Plane",
                                    SFIcons.PaperplaneFill,
                                    ios.blue,
                                    s.paperPlane,
                                    info = "Deleting a task, list or subtask turns it into paper, folds it into a plane and throws it into a glass bin, where it lands crumpled. Tap Undo and it flies back into its place. Off: the row slides away.",
                                    living = LivingKind.PaperPlane,
                                ) { v -> c.set { it.copy(paperPlane = v) } }
                            }
                            if (s.paperPlane) {
                                row(key = "paper-plane-speed") {
                                    SegmentRow(
                                        "Paper Plane speed",
                                        SFIcons.Stopwatch,
                                        ios.blue,
                                        PaperPlaneSlowMo.entries.map { if (it == PaperPlaneSlowMo.Normal) it.label else it.label.removeSuffix(" slower") },
                                        s.paperPlaneSlowMo.ordinal,
                                        subtitle = "Slow it down to check every step",
                                    ) { i -> c.set { it.copy(paperPlaneSlowMo = PaperPlaneSlowMo.entries[i]) } }
                                }
                            }
                        }
                        neetListSection("look", header = "Look") {
                            row(key = "ink-theme") {
                                SwitchRow(
                                    "Ink Theme Change",
                                    SFIcons.PaintbrushFill,
                                    ios.indigo,
                                    s.inkTheme,
                                    info = "Switching Light or Dark, Style or colour spreads the new look out from where you tap, like ink. Off: it changes at once.",
                                    living = LivingKind.InkTheme,
                                ) { v -> c.set { it.copy(inkTheme = v) } }
                            }
                            row(key = "living-icons") {
                                SwitchRow(
                                    "Living Icons",
                                    SFIcons.Sparkles,
                                    ios.purple,
                                    s.livingIcons,
                                    info = "Each icon on this page plays a tiny preview of its effect when you see it or tap it. Effects that are off turn grey. Off: plain icons.",
                                    living = LivingKind.Living,
                                ) { v -> c.set { it.copy(livingIcons = v) } }
                            }
                        }
                        neetListSection("today-fx", header = "Today") {
                            row(key = "sleeping-fish") {
                                SwitchRow(
                                    "Sleeping Tickfish",
                                    SFIcons.Moon,
                                    ios.teal,
                                    s.sleepingFish,
                                    info = "When Today has no tasks, Tickfish naps there. Tap it to wake it and it swims over to nudge the +. Off: just the words.",
                                    living = LivingKind.Nap,
                                ) { v -> c.set { it.copy(sleepingFish = v) } }
                            }
                        }
                        neetListSection("newday", header = "New Day") {
                            row(key = "on") {
                                SwitchRow(
                                    "Day Turns Over",
                                    SFIcons.Sunrise,
                                    ios.orange,
                                    s.dayTurn,
                                    info = "The first time you open Finnish each day, the date wheel turns from your last day to today. Any touch skips it.",
                                    living = LivingKind.DayTurn,
                                ) { v -> c.set { it.copy(dayTurn = v) } }
                            }
                            row(key = "try") { DayTurnTryRow() }
                        }
                        neetListSection("exam", header = "Exam", footer = "The moon in Today's bar is full on your exam day. Tap it to see the days and full moons left.") {
                            row(key = "moon") {
                                SwitchRow("Exam Moon", SFIcons.Moon, ios.yellow, s.examMoon, living = LivingKind.ExamMoon) { v -> c.set { it.copy(examMoon = v) } }
                            }
                            row(key = "day") { val ctx = androidx.compose.ui.platform.LocalContext.current.applicationContext; ExamDayRow(s.examDay) { d -> c.set { it.copy(examDay = d) }; com.finnish.app.AppGraph.get(ctx).widgetSync.request() } }
                        }
                        neetListSection("confetti", header = "Confetti") {
                            row(key = "on") { SwitchRow("Confetti", SFIcons.BurstFill, ios.pink, s.confetti, living = LivingKind.Confetti) { v -> c.set { it.copy(confetti = v) } } }
                            row(key = "amount") {
                                SliderRow("Amount", SFIcons.Burst, ios.orange, "${s.confettiAmount}%", s.confettiAmount.toFloat(), 25f..200f, 0, enabled = s.confetti) { v ->
                                    c.set { it.copy(confettiAmount = v.toInt()) }
                                }
                            }
                        }
                        neetListSection("fish", header = "Syllabus") {
                            row(key = "fish") { SwitchRow("Fish in Bar", SFIcons.DropFill, ios.cyan, s.progressFish, info = "Little fish swim in the Syllabus bar. Tap it to stir them.", living = LivingKind.FishInBar) { v -> c.set { it.copy(progressFish = v) } } }
                            row(key = "koi") {
                                SwitchRow(
                                    "A Koi per Chapter",
                                    SFIcons.Sparkles,
                                    ios.orange,
                                    s.koiHatch,
                                    enabled = s.progressFish,
                                    info = "The pond starts with one koi. Every chapter you finish hatches another, up to ten. Off: the usual six.",
                                    living = LivingKind.Koi,
                                ) { v -> c.set { it.copy(koiHatch = v) } }
                            }
                            row(key = "fish-switch") {
                                SwitchRow(
                                    "Fish Switch",
                                    SFIcons.ArrowRight,
                                    ios.cyan,
                                    s.fishSwitch,
                                    enabled = s.progressFish,
                                    info = "Changing subject, by its pill or by swiping sideways on the numbers above the bar, sends one school of fish swimming out and the next one in, and the water sloshes to its level. Off: the bar just changes.",
                                    living = LivingKind.FishSwitch,
                                ) { v -> c.set { it.copy(fishSwitch = v) } }
                            }
                            row(key = "ink") {
                                SwitchRow(
                                    "Ink Fades",
                                    SFIcons.Pencil,
                                    ios.brown,
                                    s.inkFade,
                                    info = "Chapter names slowly fade the longer you leave them, so you can see what needs revising. A tick, or Revised Today on the chapter page, brings the ink back.",
                                    living = LivingKind.InkFades,
                                ) { v -> c.set { it.copy(inkFade = v) } }
                            }
                        }
                        neetListSection("celebrate", header = "100%") {
                            row(key = "on") {
                                SwitchRow(
                                    "Celebrate",
                                    SFIcons.Sparkles,
                                    ios.indigo,
                                    s.celebrate,
                                    info = "When a subject or the whole syllabus is done. Tap a full bar on Syllabus to see it again.",
                                    living = LivingKind.Celebrate,
                                ) { v -> c.set { it.copy(celebrate = v) } }
                            }
                            row(key = "try") { CelebrationTryRow() }
                        }
                    }
                    SettingsPage.Appearance -> {
                        item(key = "preview", contentType = "preview") { PreviewCard(Modifier.barBlur()) }
            neetListSection("appearance") {
                            row(key = "theme") {
                                PickerRow("Theme", SFIcons.Appearance, ios.indigo, ThemeMode.entries.map { it.label }, s.theme.ordinal) { i ->
                                    c.set { it.copy(theme = ThemeMode.entries[i]) }
                                }
                            }
                            row(key = "accent") { AccentRow(s.accent) { i -> c.set { it.copy(accent = i) } } }
                            row(key = "style") { PageRow(SettingsPage.Style, SFIcons.DropFill, ios.cyan, styleValue(s.style), nav) }
                            row(key = "text") { PageRow(SettingsPage.TextSize, SFIcons.Textformat, ios.blue, "${s.textScale}%", nav) }
                            row(key = "shapes") { PageRow(SettingsPage.Shapes, SFIcons.SquareOnCircle, ios.teal, null, nav) }
                            row(key = "bars") { PageRow(SettingsPage.Bars, SFIcons.RectangleDock, ios.gray, null, nav) }
                            row(key = "appIcon") { AppIconRow(s.appIcon, nav) }
                        }
                                }
                    SettingsPage.TodayHome -> {
            neetListSection("today", header = "Today") {
                            row(key = "view") {
                                PickerRow("Progress", SFIcons.CalendarToday, ios.orange, ProgressUi.entries.map { progressLabel(it) }, s.progressUi.ordinal) { i ->
                                    c.set { it.copy(progressUi = ProgressUi.entries[i]) }
                                }
                            }
                            row(key = "remind") { ReminderRow(s.reminders) }
                            row(key = "more") { PageRow(SettingsPage.Today, SFIcons.ChecklistFill, ios.green, null, nav, titleOverride = "Layout") }
                        }
                                }
                    SettingsPage.Syllabus -> {
            neetListSection("syllabus", header = "Syllabus") {
                            row(key = "cell") {
                                PickerRow("Tick Size", SFIcons.CheckmarkSeal, ios.green, GridCell.entries.map { it.label }, s.gridCell.ordinal) { i ->
                                    c.set { it.copy(gridCell = GridCell.entries[i]) }
                                }
                            }
                            row(key = "percent") { SwitchRow("Percentages", SFIcons.Dial, ios.indigo, s.syllabusPercent) { v -> c.set { it.copy(syllabusPercent = v) } } }
                            row(key = "headers") { SwitchRow("Class Headers", SFIcons.BookFill, ios.orange, s.classHeaders) { v -> c.set { it.copy(classHeaders = v) } } }
                        }
                                }
                    SettingsPage.MotionEffects -> {
            neetListSection("motion", header = null) {
                            row(key = "motion") { PageRow(SettingsPage.Motion, SFIcons.Speedometer, ios.pink, if (s.reduceMotion) "Reduced" else s.speed.label, nav) }
                            row(key = "effects") { PageRow(SettingsPage.Effects, SFIcons.Sparkles, ios.purple, effectsSummary(s), nav) }
                        }
                                }
                    SettingsPage.SoundHaptics -> {
            neetListSection("sound", header = "Sound", footer = "Play on Silent ignores the silent switch.") {
                            row(key = "on") { SwitchRow("Sounds", SFIcons.Speaker, ios.pink, s.sounds) { v -> c.set { it.copy(sounds = v) } } }
                            row(key = "silent") {
                                SwitchRow("Play on Silent", SFIcons.Moon, ios.indigo, s.soundsIgnorePhone && s.sounds, enabled = s.sounds) { v -> c.set { it.copy(soundsIgnorePhone = v) } }
                            }
                        }
                                    neetListSection("vibration", header = "Haptics") {
                            row(key = "on") { SwitchRow("Vibration", SFIcons.Waveform, ios.red, s.vibration) { v -> c.set { it.copy(vibration = v) } } }
                            if (s.vibration) {
                                row(key = "strength") {
                                    SliderRow("Strength", SFIcons.Dial, ios.orange, "${s.hapticStrength}%", s.hapticStrength.toFloat(), 20f..150f, 0) { v ->
                                        c.set { it.copy(hapticStrength = v.toInt()) }
                                    }
                                }
                                row(key = "hapticsIgnore") {
                                    SwitchRow(
                                        "Always On",
                                        SFIcons.Phone,
                                        ios.gray,
                                        s.hapticsIgnorePhone,
                                        info = "Vibrates even when touch vibration is off in your phone\u2019s settings.",
                                    ) { v -> c.set { it.copy(hapticsIgnorePhone = v) } }
                                }
                            }
                        }
                    }
                    SettingsPage.Widgets -> {
            neetListSection("widget", header = "Widgets", footer = "Or touch and hold an empty spot on your home screen, tap Widgets, then find Finnish.") {
                            row(key = "add") {
                                ActionRow("Add Today Widget", SFIcons.ChecklistFill, ios.green) {
                                    val mgr = android.appwidget.AppWidgetManager.getInstance(context)
                                    if (mgr.isRequestPinAppWidgetSupported) {
                                        mgr.requestPinAppWidget(android.content.ComponentName(context, com.finnish.app.widget.TodayWidgetReceiver::class.java), null, null)
                                    } else {
                                        toast?.show(title = "Add it from the home screen", subtitle = "Touch and hold an empty spot, tap Widgets, then find Finnish", feedback = ui.feice.mochi.haptic.MochiFeedbackKind.Subtle)
                                    }
                                }
                            }
                                        row(key = "addDays") {
                                ActionRow("Add Days Widget", SFIcons.Grid, ios.orange) {
                                    val mgr = android.appwidget.AppWidgetManager.getInstance(context)
                                    if (mgr.isRequestPinAppWidgetSupported) {
                                        mgr.requestPinAppWidget(android.content.ComponentName(context, com.finnish.app.widget.DaysWidgetReceiver::class.java), null, null)
                                    } else {
                                        toast?.show(title = "Add it from the home screen", subtitle = "Touch and hold an empty spot, tap Widgets, then find Finnish", feedback = ui.feice.mochi.haptic.MochiFeedbackKind.Subtle)
                                    }
                                }
                            }
                        }
                    }
                    SettingsPage.Updates -> {
            neetListSection("updates", header = "Updates") {
                            row(key = "version") { InfoRow("Version", SFIcons.InfoFill, ios.gray, updater.currentVersion) }
                            row(key = "check") { CheckUpdatesRow(updater) }
                            row(key = "auto") {
                                SwitchRow(
                                    "Auto-Check",
                                    SFIcons.ArrowDownCircleFill,
                                    ios.blue,
                                    s.autoUpdate,
                                    info = "Looks for a new version when you open Finnish. Updates install only if they carry Finnish\u2019s own signature, so your tasks stay.",
                                ) { v -> c.set { it.copy(autoUpdate = v) } }
                            }
                        }
                                }
                    SettingsPage.HelpAbout -> {
            neetListSection("help", header = "Help") {
                            row(key = "replay") { ActionRow("Replay Guide", SFIcons.PlayCircle, ios.indigo) { guide?.replay() } }
                            row(key = "tips") {
                                ActionRow("Reset Tips", SFIcons.Lightbulb, ios.yellow) {
                                    c.set { it.copy(tipsDone = 0, tipDay = 0, guideDay = 0) }
                                    toast?.show(title = "Tips reset", subtitle = "You'll see them again, one a day", feedback = ui.feice.mochi.haptic.MochiFeedbackKind.Subtle)
                                }
                            }
                        }
                        neetListSection("reset", footer = "Tasks, syllabus and app icon stay.") {
                            row(key = "reset") {
                                Box(Modifier.barBlur()) { MochiListButton("Reset to Defaults", onClick = com.finnish.app.ui.components.destructiveClick { confirmReset = true }, destructive = true) }
                            }
                        }
                                    neetListSection("about", header = "About") {
                            row(key = "version") { InfoRow("Version", SFIcons.InfoFill, ios.gray, updater.currentVersion) }
                        }
                    }
                    SettingsPage.AppIcon, SettingsPage.Account, SettingsPage.Backup -> Unit
                }
            }
        }
    }
    MochiConfirmationDialog(
        visible = confirmReset,
        onDismissRequest = { confirmReset = false },
        title = "Reset to defaults?",
        message = "Every setting goes back to how Finnish shipped. Your tasks, syllabus and app icon stay.",
        actions = com.finnish.app.ui.components.feedbackActions(persistentListOf(
            MochiDialogAction("Reset", MochiDialogActionRole.Destructive) { c.reset() },
            MochiDialogAction("Cancel", MochiDialogActionRole.Cancel),
        )),
    )
}

/** Short values for Bars & Menus pickers (the stored enums and their labels are unchanged). */
private fun tabLabelsValue(t: TabLabels): String = when (t) {
    TabLabels.All -> "All"
    TabLabels.Selected -> "Selected"
    TabLabels.None -> "None"
}

private fun menuStyleValue(m: MenuStyle): String = when (m) {
    MenuStyle.Wrap -> "From Button"
    MenuStyle.Detach -> "Below"
}

private fun wheelTileValue(t: com.finnish.app.data.settings.WheelTile): String = when (t) {
    com.finnish.app.data.settings.WheelTile.Rounded -> "Rounded"
    com.finnish.app.data.settings.WheelTile.Pill -> "Pill"
    com.finnish.app.data.settings.WheelTile.Circle -> "Circle"
}

/** Today > Reminders (a notification at a task's time). Re-arms or cancels every reminder at once when flipped. */
@Composable
private fun ReminderRow(on: Boolean) {
    val c = LocalSettingsController.current ?: return
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    SwitchRow("Reminders", SFIcons.BellFill, LocalIosPalette.current.red, on) { v ->
        c.set { it.copy(reminders = v) }
        com.finnish.app.AppGraph.get(appContext).widgetSync.request()
    }
}

/** v0.30.0: Effects > Exam > Exam Day: Mochi's compact date field (a calendar popover). */
@Composable
private fun ExamDayRow(day: Int, onChange: (Int) -> Unit) {
    val (lead, style) = leadingFor(SFIcons.Calendar, LocalIosPalette.current.red)
    val today = java.time.LocalDate.now()
    MochiListRow(
        title = "Exam Day",
        leading = lead,
        leadingStyle = style,
        trailing = {
            ui.feice.mochi.picker.MochiDateField(
                date = ui.feice.mochi.picker.MochiDate.ofEpochDay(day.toLong()),
                onDateChange = com.finnish.app.ui.components.dateChange(ui.feice.mochi.picker.MochiDate.ofEpochDay(day.toLong())) { d -> onChange(d.epochDay.toInt()) },
                min = ui.feice.mochi.picker.MochiDate.ofEpochDay(today.toEpochDay()),
                max = ui.feice.mochi.picker.MochiDate.ofEpochDay(today.plusYears(3).toEpochDay()),
            )
        },
        modifier = Modifier.barBlur(),
    )
}

/** A read-only value row (Updates > Version). */
@Composable
private fun InfoRow(title: String, icon: ImageVector, color: Color, value: String) {
    val (lead, style) = leadingFor(icon, color)
    MochiListRow(title = title, value = value, leading = lead, leadingStyle = style, modifier = Modifier.barBlur())
}

/**
 * Updates > Check Now. Tap = check now. v0.19.0: the title says the step and the value stays short, so the row
 * never truncates at a large text size: "Check Now" + spinner / "Up to Date" / "Failed"; "Get Update" + "0.19.1"
 * (tap reopens the sheet); "Downloading" + "40%"; "Install Update" + version; "Installing" + spinner.
 */
@Composable
private fun CheckUpdatesRow(updater: com.finnish.app.update.Updater) {
    val ios = LocalIosPalette.current
    val (lead, style) = leadingFor(SFIcons.Arrow2Circlepath, ios.green)
    val phase = updater.phase
    val title: String
    val value: String?
    when (phase) {
        com.finnish.app.update.UpdatePhase.UpToDate -> { title = "Check Now"; value = "Up to Date" }
        is com.finnish.app.update.UpdatePhase.CheckFailed -> { title = "Check Now"; value = "Failed" }
        is com.finnish.app.update.UpdatePhase.Offer -> { title = "Get Update"; value = phase.release.version }
        is com.finnish.app.update.UpdatePhase.Failed -> { title = "Get Update"; value = phase.release.version }
        is com.finnish.app.update.UpdatePhase.NeedsPermission -> { title = "Install Update"; value = phase.release.version }
        is com.finnish.app.update.UpdatePhase.Downloading -> {
            title = "Downloading"
            value = if (phase.total > 0) "${(phase.bytes * 100 / phase.total).coerceIn(0, 100)}%" else null
        }
        is com.finnish.app.update.UpdatePhase.Installing -> { title = "Installing"; value = null }
        else -> { title = "Check Now"; value = null }
    }
    val toast = LocalSettingsToast.current
    // A manual check that couldn't reach GitHub says why once, in a toast (no subtitles on Settings rows).
    androidx.compose.runtime.LaunchedEffect(phase) {
        if (phase is com.finnish.app.update.UpdatePhase.CheckFailed) {
            toast?.show(title = "Couldn\u2019t check for updates", subtitle = phase.message, feedback = ui.feice.mochi.haptic.MochiFeedbackKind.Subtle)
        }
    }
    MochiListRow(
        title = title,
        value = value,
        leading = lead,
        leadingStyle = style,
        loading = phase == com.finnish.app.update.UpdatePhase.Checking || phase is com.finnish.app.update.UpdatePhase.Installing,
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

/** Older Android only: why the glass looks simpler than the preview (Android 13+ draws the full Liquid Glass). */
private fun glassFooter(): String? = when {
    android.os.Build.VERSION.SDK_INT >= 33 -> null
    android.os.Build.VERSION.SDK_INT >= 31 -> "This Android version shows a simpler frosted glass."
    else -> "This Android version can’t draw glass."
}

private val WeekOptions = listOf(0, 8, 12, 16, 20, 26)

// ---- rows -------------------------------------------------------------------------------------------------

/**
 * v0.19.0: every Settings row leads with an iOS Settings icon tile, whatever the tab bar's Icon style: a 28 dp
 * continuous-corner square (22.37 % corner, Mochi's MochiListIconTile) in the row's system colour with a white
 * 19 dp glyph (the symbol fills ~64 % of the tile, as in iOS Settings).
 */
@Composable
private fun leadingFor(icon: ImageVector, color: Color): Pair<@Composable () -> Unit, MochiListLeadingStyle> =
    Pair({ SettingsTile(icon, color) }, MochiListLeadingStyle.Tile)

/**
 * v0.23.0: the Study Streak row shows Apple's fire emoji on its own, in the tile's place and size, the way iOS
 * Settings shows a full-colour app icon (an orange tile under an orange flame read as a blob; the emoji is already
 * a complete icon). Same box as the tiles, so the row text lines up with every other row.
 */
@Composable
private fun FlameTile() {
    Box(Modifier.size(MochiListDefaults.LeadingSize), contentAlignment = Alignment.Center) {
        com.finnish.app.ui.components.StreakFlame(size = MochiListDefaults.LeadingSize * 0.9f, lit = true)
    }
}

@Composable
private fun SettingsTile(icon: ImageVector, color: Color) {
    MochiListIconTile(containerColor = color, size = MochiListDefaults.LeadingSize) {
        SFIcon(icon, tint = Color.White, size = 19.dp)
    }
}

/**
 * The small (i) beside a row title: taps open Mochi's popover (it grows out of the button) with one or two short
 * lines. Explanations live here instead of group footers (v0.19.0).
 */
@Composable
private fun InfoButton(text: String, title: String) {
    var open by remember { mutableStateOf(false) }
    val cs = MochiTheme.colorScheme
    ui.feice.mochi.basic.MochiPopoverButton(
        expanded = open,
        onExpandedChange = { open = it },
        popover = {
            Text(title, style = MochiTheme.textStyles.subhead.emphasized(), color = cs.onSurface, maxLines = 2)
            Spacer(Modifier.height(4.dp))
            Text(
                text,
                style = MochiTheme.textStyles.subhead.copy(
                    hyphens = androidx.compose.ui.text.style.Hyphens.None,
                    lineBreak = androidx.compose.ui.text.style.LineBreak.Paragraph,
                ),
                color = cs.onSurfaceVariant,
                maxLines = 6,
            )
        },
        modifier = Modifier.semantics { contentDescription = "About $title" },
        width = 280.dp,
        colors = ui.feice.mochi.basic.MochiDropdownDefaults.dropdownColors(
            buttonColor = Color.Transparent,
            buttonContentColor = cs.primary,
        ),
        buttonPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
        buttonMinHeight = 32.dp,
    ) {
        SFIcon(SFIcons.Info, tint = cs.primary, size = 20.dp)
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
    val icon = com.finnish.app.data.AppIcons.byKey(key)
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
private fun SwitchRow(
    title: String,
    icon: ImageVector,
    color: Color,
    checked: Boolean,
    enabled: Boolean = true,
    info: String? = null,
    living: LivingKind? = null,
    onChange: (Boolean) -> Unit,
) {
    val st = LocalSettings.current
    if (living != null && st.livingIcons) {
        val grey = LocalIosPalette.current.gray
        val lead: @Composable () -> Unit = { LivingTile(living, color, grey, checked, st.reduceMotion, MochiListDefaults.LeadingSize) }
        SwitchRow(title, lead, checked, enabled, info, onChange)
        return
    }
    val (lead, _) = leadingFor(icon, color)
    SwitchRow(title, lead, checked, enabled, info, onChange)
}

/** Same row with its own leading (v0.23.0: the Study Streak row's fire emoji). */
@Composable
private fun SwitchRow(
    title: String,
    lead: @Composable () -> Unit,
    checked: Boolean,
    enabled: Boolean = true,
    info: String? = null,
    onChange: (Boolean) -> Unit,
) {
    val style = MochiListLeadingStyle.Tile
    MochiListRow(
        title = title,
        leading = lead,
        leadingStyle = style,
        enabled = enabled,
        titleTrailing = info?.let { { InfoButton(it, title) } },
        trailing = { com.finnish.app.ui.components.SwitchWithFeedback(checked = checked, onCheckedChange = if (enabled) onChange else null, enabled = enabled) },
        modifier = Modifier.barBlur(),
    )
}

@Composable
private fun PickerRow(title: String, icon: ImageVector, color: Color, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val (lead, style) = leadingFor(icon, color)
    val items = remember(options) { options.toImmutableList() }
    // Mochi's list picker opens Mochi's iOS 26 menu from the value (press and slide works here too).
    // v0.41.0: the menu's old sounds + haptics (hover ticks, long-press Rise, Settle on choose), see MochiOldFeedback.
    com.finnish.app.ui.components.MenuFeedbackScope { menu ->
        MochiListPickerRow(
            title = title,
            options = items,
            selectedIndex = selected,
            onSelect = { i ->
                menu.chosen(null)
                onSelect(i)
            },
            leading = lead,
            leadingStyle = style,
            modifier = Modifier.barBlur(),
        )
    }
}

/** Title + icon on the first line, a full-width segmented control under it (compact iOS 26 style). */
@Composable
private fun SegmentRow(title: String, icon: ImageVector, color: Color, options: List<String>, selected: Int, subtitle: String? = null, onSelect: (Int) -> Unit) {
    val items: ImmutableList<String> = remember(options) { options.toImmutableList() }
    Column(Modifier.fillMaxWidth().barBlur().padding(horizontal = MochiListDefaults.RowPadding, vertical = 10.dp)) {
        RowTitle(title, icon, color, null)
        if (subtitle != null) {
            Text(
                subtitle,
                style = MochiTheme.textStyles.footnote,
                color = MochiTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = MochiListDefaults.LeadingSize + MochiListDefaults.LeadingGap, top = 2.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        com.finnish.app.ui.components.SegmentedWithFeedback(selectedIndex = selected, onSelect = onSelect, items = items, modifier = Modifier.fillMaxWidth())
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
        com.finnish.app.ui.components.SliderWithFeedback(value = current, onValueChange = onChange, valueRange = range, steps = steps, enabled = enabled, modifier = Modifier.fillMaxWidth())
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
        com.finnish.app.ui.components.StepperWithFeedback(value = current, onValueChange = onChange, range = range, step = step, showValue = false)
    }
}

@Composable
private fun RowTitle(title: String, icon: ImageVector, color: Color, value: String?, enabled: Boolean = true) {
    val cs = MochiTheme.colorScheme
    val (lead, _) = leadingFor(icon, color)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(MochiListDefaults.LeadingSize), contentAlignment = Alignment.Center) { lead() }
        Spacer(Modifier.width(MochiListDefaults.LeadingGap))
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
        Spacer(Modifier.height(4.dp))
    }
}

/** Live preview: the Today card in miniature (numeral, day cells, one open and one ticked task) in the current look. */
@Composable
private fun PreviewCard(modifier: Modifier = Modifier) {
    val s = LocalSettings.current
    val cs = MochiTheme.colorScheme
    val app = LocalAppColors.current
    val shape = com.finnish.app.ui.components.cardShape()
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
                com.finnish.app.ui.components.StreakFlame(size = 17.dp, lit = true)
                Spacer(Modifier.width(3.dp))
                Text("6 days", style = AppType.rounded(14.sp, FontWeight.SemiBold), color = cs.onSurface, maxLines = 1, modifier = Modifier.padding(bottom = 2.dp))
            }
        }
        if (s.showGraph && s.progressUi == ProgressUi.Wheel) {
            // v0.11.0: live, spinnable preview of the date wheel with sample days.
            Spacer(Modifier.height(10.dp))
            com.finnish.app.ui.today.DayWheelPreview()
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
    val shape = com.finnish.app.ui.components.cardShape()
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
                        // "Content": subject-coloured cards.
                        val colors = listOf(app.physics, app.inorganic, app.zoology, app.botany)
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
    val shape = com.finnish.app.ui.components.cardShape()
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
    // v0.44.4: read in the Canvas draw only (was read here, which recomposed the whole preview every frame).
    val drift: () -> Float = { if (reduce) 0f else driftAnim.value }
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
            val subjects = listOf(app.physics, app.physical, app.inorganic, app.organic, app.zoology, app.botany)
            val rowH = 46.dp.toPx()
            val gap = 10.dp.toPx()
            val period = (rowH + gap) * subjects.size
            val scroll = drift() * period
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
    val confetti = com.finnish.app.ui.components.LocalConfetti.current
    val shape = com.finnish.app.ui.components.cardShape()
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
        com.finnish.app.ui.components.LiquidProgressBar(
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
                        confetti?.burst(at ?: Offset.Unspecified, com.finnish.app.ui.components.Burst.Normal, tickSound = true)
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
    val shape = com.finnish.app.ui.components.cardShape()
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

/** v0.24.0: "Play it now": goes to Syllabus and plays the fish leap on the first chapter row on screen (no data changes). */
@Composable
private fun FishLeapTryRow() {
    val ios = LocalIosPalette.current
    val s = LocalSettings.current
    val (lead, style) = leadingFor(SFIcons.PlayCircle, ios.teal)
    val on = s.fishLeap && !ui.feice.mochi.anim.mochiReduceMotion()
    MochiListRow(
        title = "Play it now",
        leading = lead,
        leadingStyle = style,
        enabled = on,
        onClick = if (on) ({ com.finnish.app.ui.syllabus.FishLeapMoment.shared.replay() }) else null,
    )
}

/** v0.22.0: "Play it now": pretends Today was last seen yesterday and goes to Today, where the day turns over. */
@Composable
private fun DayTurnTryRow() {
    val turn = com.finnish.app.ui.components.LocalDayTurn.current
    val ios = LocalIosPalette.current
    val s = LocalSettings.current
    val (lead, style) = leadingFor(SFIcons.PlayCircle, ios.orange)
    MochiListRow(
        title = "Play it now",
        leading = lead,
        leadingStyle = style,
        enabled = s.dayTurn,
        onClick = if (s.dayTurn && turn != null) ({ turn.replay() }) else null,
    )
}

/** "Play it now": the 100 % moment as a preview (Physics colours, no real numbers). */
@Composable
private fun CelebrationTryRow() {
    val celebration = com.finnish.app.ui.components.LocalCelebration.current
    val ios = LocalIosPalette.current
    val s = LocalSettings.current
    val (lead, style) = leadingFor(SFIcons.PlayCircle, ios.indigo)
    MochiListRow(
        title = "Play it now",
        leading = lead,
        leadingStyle = style,
        enabled = s.celebrate,
        onClick = if (s.celebrate) ({
            celebration?.play(com.finnish.app.ui.components.Moment(com.finnish.app.data.Subject.PHYSICS, 0, 0, replay = true))
        }) else null,
        modifier = Modifier.barBlur(),
    )
}

/* ---------------------------------------------------------------------------------------------------------------
 * v0.38.0 Google account (cloud backup). Settings opens on an account card like iOS's Apple Account: a big avatar,
 * your name and when Finnish last backed up. Signed out, the card is the Sign in with Google button itself (real
 * Google "G"). Its page: who you are, Back Up Now, Auto Backup, Restore from Cloud, Sign Out.
 * --------------------------------------------------------------------------------------------------------------- */

private fun backupLine(acct: com.finnish.app.data.backup.CloudBackup.Ui): String = when {
    acct.busy == com.finnish.app.data.backup.CloudBackup.Busy.BackingUp -> "Backing up\u2026"
    acct.busy == com.finnish.app.data.backup.CloudBackup.Busy.Restoring -> "Restoring\u2026"
    acct.last > 0 -> "Backed up " + android.text.format.DateUtils.getRelativeTimeSpanString(
        acct.last, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS,
    ).toString().replaceFirstChar { it.lowercase() }
    else -> "Not backed up yet"
}

/** Round avatar: the name's first letter on the accent, with a small Google "G" badge. Signed out: the "G" alone. */
@Composable
private fun AccountAvatar(acct: com.finnish.app.data.backup.CloudBackup.Ui, size: androidx.compose.ui.unit.Dp) {
    val cs = MochiTheme.colorScheme
    Box(Modifier.size(size)) {
        if (acct.email == null) {
            Box(
                Modifier.matchParentSize().clip(CircleShape).background(Color.White)
                    .border(0.5.dp, Color(0x1F000000), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.foundation.Image(
                    androidx.compose.ui.res.painterResource(com.finnish.app.R.drawable.ic_google_g),
                    contentDescription = null,
                    modifier = Modifier.size(size * 0.48f),
                )
            }
        } else {
            val letter = (acct.name ?: acct.email).trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
            Box(Modifier.matchParentSize().clip(CircleShape).background(cs.primary), contentAlignment = Alignment.Center) {
                Text(letter, color = Color.White, style = MochiTheme.textStyles.body.copy(fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.42f).sp), maxLines = 1)
            }
            Box(
                Modifier.align(Alignment.BottomEnd).size(size * 0.36f).clip(CircleShape).background(Color.White)
                    .border(1.5.dp, MochiListDefaults.colors().container, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.foundation.Image(
                    androidx.compose.ui.res.painterResource(com.finnish.app.R.drawable.ic_google_g),
                    contentDescription = null,
                    modifier = Modifier.size(size * 0.2f),
                )
            }
        }
    }
}

/** Shared sign-in: the Google account sheet, then a toast either way. */
private suspend fun signInWithGoogle(
    context: android.content.Context,
    toast: ui.feice.mochi.basic.MochiToastState?,
    onDone: () -> Unit = {},
) {
    val r = runCatching { com.finnish.app.data.backup.CloudBackup.signIn(context) }
    if (r.isSuccess && com.finnish.app.data.backup.CloudBackup.ui.email != null) {
        toast?.show(title = "Signed in", subtitle = "Your first backup is on its way", feedback = ui.feice.mochi.haptic.MochiFeedbackKind.Success)
        runCatching { com.finnish.app.data.backup.CloudBackup.backUp(context.applicationContext) }
        onDone()
    } else {
        val e = r.exceptionOrNull()
        val cancelled = e is androidx.credentials.exceptions.GetCredentialCancellationException
        if (!cancelled) toast?.show(title = "Couldn't sign in", subtitle = e?.message?.take(70) ?: "Try again", feedback = ui.feice.mochi.haptic.MochiFeedbackKind.Subtle)
    }
}

/** The card at the top of Settings. */
@Composable
private fun AccountRow(nav: MochiNavigator) {
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { com.finnish.app.data.backup.CloudBackup.refresh(context.applicationContext) }
    val acct = com.finnish.app.data.backup.CloudBackup.ui
    val cs = MochiTheme.colorScheme
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val toast = LocalSettingsToast.current
    val signingIn = acct.busy == com.finnish.app.data.backup.CloudBackup.Busy.SigningIn
    Row(
        Modifier
            .fillMaxWidth()
            .barBlur()
            .clickable(enabled = !signingIn) {
                if (acct.email == null) scope.launch { signInWithGoogle(context, toast) }
                else nav.push(Routes.settings(SettingsPage.Account))
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccountAvatar(acct, 58.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                when { signingIn -> "Signing in\u2026"; acct.email == null -> "Sign in with Google"; else -> acct.name ?: acct.email },
                style = MochiTheme.textStyles.navTitle.copy(fontSize = 20.sp),
                color = cs.onSurface,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                if (acct.email == null) "Back up your tasks and syllabus, restore on any phone" else backupLine(acct),
                style = MochiTheme.textStyles.footnote,
                color = cs.onSurfaceVariant,
                maxLines = 2,
            )
        }
        if (acct.email != null) {
            Spacer(Modifier.width(8.dp))
            SFIcon(SFIcons.ChevronRight, tint = cs.onSurfaceVariant.copy(alpha = 0.6f), size = 14.dp)
        }
    }
}

/** Settings > Google Account. */
@Composable
private fun AccountPage(title: String = SettingsPage.Account.title) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val app = context.applicationContext
    val acct = com.finnish.app.data.backup.CloudBackup.ui
    val cs = MochiTheme.colorScheme
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val toast = LocalSettingsToast.current
    var auto by remember { mutableStateOf(com.finnish.app.data.backup.CloudBackup.autoEnabled(app)) }
    var cloudAt by remember { mutableStateOf<Long?>(null) }
    var confirmRestore by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    val idle = acct.busy == com.finnish.app.data.backup.CloudBackup.Busy.None
    LaunchedEffect(acct.email, acct.last) {
        com.finnish.app.data.backup.CloudBackup.refresh(app)
        cloudAt = runCatching { com.finnish.app.data.backup.CloudBackup.cloudBackupAt() }.getOrNull()
    }
    NeetPage {
        ProvideBarBlur {
            MochiLazyCompactTitleScaffold(
                title = title,
                navigationIcon = { MochiBackButton() },
                background = LocalPageVeil.current,
            ) {
                item(key = "hero", contentType = "hero") {
                    Column(
                        Modifier.fillMaxWidth().barBlur().padding(top = 8.dp, bottom = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AccountAvatar(acct, 88.dp)
                        Spacer(Modifier.height(12.dp))
                        Text(acct.name ?: acct.email ?: "Not signed in", style = MochiTheme.textStyles.navTitle, color = cs.onSurface, maxLines = 1)
                        if (acct.email != null && acct.name != null) {
                            Spacer(Modifier.height(2.dp))
                            Text(acct.email, style = MochiTheme.textStyles.footnote, color = cs.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
                if (acct.email == null) {
                    neetListSection("signin", footer = "Finnish keeps a private copy of your tasks, syllabus and settings in your Google account.") {
                        row(key = "signin") {
                            Box(Modifier.barBlur()) {
                                MochiListButton("Sign in with Google", onClick = { if (idle) scope.launch { signInWithGoogle(context, toast) } })
                            }
                        }
                    }
                } else {
                    neetListSection(
                        "backup",
                        header = "Backup",
                        footer = if (auto) "Finnish backs up on its own every 12 hours when you open it." else "Backups happen only when you tap Back Up Now.",
                    ) {
                        row(key = "last") {
                            MochiListRow(
                                title = "Last Backup",
                                value = when (acct.busy) {
                                    com.finnish.app.data.backup.CloudBackup.Busy.BackingUp -> "Backing up\u2026"
                                    else -> if (acct.last > 0) android.text.format.DateUtils.getRelativeTimeSpanString(acct.last, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS).toString() else "Never"
                                },
                                modifier = Modifier.barBlur(),
                            )
                        }
                        row(key = "now") {
                            Box(Modifier.barBlur()) {
                                MochiListButton(
                                    if (acct.busy == com.finnish.app.data.backup.CloudBackup.Busy.BackingUp) "Backing Up\u2026" else "Back Up Now",
                                    onClick = {
                                        if (idle) scope.launch {
                                            val ok = runCatching { com.finnish.app.data.backup.CloudBackup.backUp(app) }
                                            if (ok.isSuccess) toast?.show(title = "Backed up", subtitle = "Everything is safe in your Google account", feedback = ui.feice.mochi.haptic.MochiFeedbackKind.Success)
                                            else toast?.show(title = "Backup failed", subtitle = ok.exceptionOrNull()?.message?.take(70) ?: "Check your internet", feedback = ui.feice.mochi.haptic.MochiFeedbackKind.Subtle)
                                        }
                                    },
                                )
                            }
                        }
                        row(key = "auto") {
                            MochiListRow(
                                title = "Auto Backup",
                                trailing = { com.finnish.app.ui.components.SwitchWithFeedback(checked = auto, onCheckedChange = { v -> auto = v; com.finnish.app.data.backup.CloudBackup.setAuto(app, v) }) },
                                modifier = Modifier.barBlur(),
                            )
                        }
                    }
                    neetListSection(
                        "restore",
                        header = "Restore",
                        footer = cloudAt?.let { "Cloud copy from " + android.text.format.DateUtils.formatDateTime(app, it, android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_SHOW_TIME or android.text.format.DateUtils.FORMAT_ABBREV_MONTH) + "." }
                            ?: "No cloud copy yet.",
                    ) {
                        row(key = "restore") {
                            Box(Modifier.barBlur()) {
                                MochiListButton("Restore from Cloud", onClick = { if (idle && cloudAt != null) confirmRestore = true })
                            }
                        }
                    }
                    neetListSection("signout") {
                        row(key = "signout") {
                            Box(Modifier.barBlur()) { MochiListButton("Sign Out", onClick = com.finnish.app.ui.components.destructiveClick { if (idle) confirmSignOut = true }, destructive = true) }
                        }
                    }
                }
            }
        }
    }
    MochiConfirmationDialog(
        visible = confirmRestore,
        onDismissRequest = { confirmRestore = false },
        title = "Restore from the cloud?",
        message = "Tasks, syllabus and settings on this phone are replaced with your cloud copy. Finnish restarts.",
        actions = com.finnish.app.ui.components.feedbackActions(persistentListOf(
            MochiDialogAction("Restore", MochiDialogActionRole.Destructive) {
                confirmRestore = false
                scope.launch {
                    val ok = runCatching { com.finnish.app.data.backup.CloudBackup.restore(app) }.getOrDefault(false)
                    if (ok) com.finnish.app.data.backup.BackupFile.restart(app)
                    else toast?.show(title = "Couldn't restore", subtitle = "Nothing was changed", feedback = ui.feice.mochi.haptic.MochiFeedbackKind.Subtle)
                }
            },
            MochiDialogAction("Cancel", MochiDialogActionRole.Cancel),
        )),
    )
    MochiConfirmationDialog(
        visible = confirmSignOut,
        onDismissRequest = { confirmSignOut = false },
        title = "Sign out?",
        message = "Backups stop on this phone. Your cloud copy stays, and your tasks here stay too.",
        actions = com.finnish.app.ui.components.feedbackActions(persistentListOf(
            MochiDialogAction("Sign Out", MochiDialogActionRole.Destructive) {
                confirmSignOut = false
                scope.launch { com.finnish.app.data.backup.CloudBackup.signOut(app) }
            },
            MochiDialogAction("Cancel", MochiDialogActionRole.Cancel),
        )),
    )
}
