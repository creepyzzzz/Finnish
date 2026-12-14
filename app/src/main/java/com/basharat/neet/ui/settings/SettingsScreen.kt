package com.basharat.neet.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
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

/** Settings sub-pages (pushed with Mochi's side push). */
enum class SettingsPage(val title: String) {
    Text("Text & Size"), Shapes("Shapes"), Effects("Effects"), Motion("Motion & Haptics"),
    Today("Today"), Syllabus("Syllabus"), TabBar("Tab Bar"),
    AppIcon("App Icon"),
}

/*
 * Settings tab, iOS Settings style: a live preview card, then grouped inset lists with small icons. Quick knobs
 * (theme, accent, icon style) sit on the first page; everything else is one push away on a sub-page. Every change
 * applies on the next frame across the app and is saved on the phone (DataStore).
 */
@Composable
fun SettingsScreen(nav: MochiNavigator) {
    val c = LocalSettingsController.current ?: return
    val s = LocalSettings.current
    val listState = rememberLazyListState()
    var confirmReset by remember { mutableStateOf(false) }
    val ios = LocalIosPalette.current
    TabReselect { listState.animateScrollToItem(0) }
    ProvideBarBlur {
        MochiLazyLargeTitleScaffold(title = "Settings", listState = listState, background = LocalPageVeil.current) {
            item(key = "preview", contentType = "preview") { PreviewCard(Modifier.barBlur()) }
            neetListSection(
                "look",
                header = "Appearance",
                footer = if (s.style == SurfaceStyle.Solid) null else glassFooter(),
            ) {
                row(key = "style") {
                    PickerRow("Style", SFIcons.Drop, ios.cyan, SurfaceStyle.entries.map { it.label }, s.style.ordinal) { i ->
                        c.set { it.copy(style = SurfaceStyle.entries[i]) }
                    }
                }
                if (s.style != SurfaceStyle.Solid) {
                    row(key = "adaptive") {
                        SwitchRow("Glass adapts to what's behind", SFIcons.Appearance, ios.gray, s.glassAdaptive) { v -> c.set { it.copy(glassAdaptive = v) } }
                    }
                }
                row(key = "theme") {
                    SegmentRow("Theme", SFIcons.Appearance, ios.indigo, ThemeMode.entries.map { it.label }, s.theme.ordinal) { i ->
                        c.set { it.copy(theme = ThemeMode.entries[i]) }
                    }
                }
                row(key = "accent") { AccentRow(s.accent) { i -> c.set { it.copy(accent = i) } } }
                row(key = "appIcon") { AppIconRow(s.appIcon, nav) }
                row(key = "icons") {
                    SegmentRow("Icons", SFIcons.SquareOnCircle, ios.blue, IconStyle.entries.map { it.label }, s.icons.ordinal) { i ->
                        c.set { it.copy(icons = IconStyle.entries[i]) }
                    }
                }
            }
            neetListSection("pages") {
                row(key = "text") { PageRow(SettingsPage.Text, SFIcons.Textformat, ios.blue, s.size.label, nav) }
                row(key = "shapes") { PageRow(SettingsPage.Shapes, SFIcons.SquareOnCircle, ios.teal, "${s.cardRadius} pt", nav) }
                row(key = "effects") {
                    PageRow(SettingsPage.Effects, SFIcons.Wand, ios.purple, if (!s.blur) "Off" else if (s.progressiveBlur) "Progressive" else "Frosted", nav)
                }
                row(key = "motion") { PageRow(SettingsPage.Motion, SFIcons.Waveform, ios.pink, s.speed.label, nav) }
            }
            neetListSection("screens", header = "Screens") {
                row(key = "today") { PageRow(SettingsPage.Today, SFIcons.ChecklistFill, ios.orange, null, nav) }
                row(key = "syllabus") { PageRow(SettingsPage.Syllabus, SFIcons.BookFill, ios.green, null, nav) }
                row(key = "tabbar") { PageRow(SettingsPage.TabBar, SFIcons.RectangleDock, ios.gray, null, nav) }
            }
            neetListSection(
                "reset",
                footer = "Finnish ${BuildConfig.VERSION_NAME}. Settings are saved on this phone and never touch your tasks or syllabus.",
            ) {
                row(key = "reset") {
                    Box(Modifier.barBlur()) { MochiListButton("Reset all settings", onClick = { confirmReset = true }, destructive = true) }
                }
            }
        }
    }
    MochiConfirmationDialog(
        visible = confirmReset,
        onDismissRequest = { confirmReset = false },
        title = "Reset all settings?",
        actions = persistentListOf(
            MochiDialogAction("Reset", MochiDialogActionRole.Destructive) { c.reset() },
            MochiDialogAction("Cancel", MochiDialogActionRole.Cancel),
        ),
    )
}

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
                    SettingsPage.Text -> {
                        item(key = "preview", contentType = "preview") { PreviewCard(Modifier.barBlur()) }
                        neetListSection("size", header = "Size", footer = "Regular is the compact iOS size. Large uses your phone's display size as is.") {
                            row(key = "ui") {
                                SegmentRow("Interface size", SFIcons.Resize, ios.blue, UiSize.entries.map { it.label }, s.size.ordinal) { i ->
                                    c.set { it.copy(size = UiSize.entries[i]) }
                                }
                            }
                            row(key = "rows") {
                                SegmentRow("Row height", SFIcons.ListBullet, ios.teal, RowDensity.entries.map { it.label }, s.rows.ordinal) { i ->
                                    c.set { it.copy(rows = RowDensity.entries[i]) }
                                }
                            }
                        }
                        neetListSection("text", header = "Text", footer = "Off: a large system text size is softened so screens stay tidy. On: follow it fully.") {
                            row(key = "scale") {
                                StepperRow("Text size", SFIcons.Textformat, ios.indigo, "${s.textScale}%", s.textScale, 80..130, 5) { v ->
                                    c.set { it.copy(textScale = v) }
                                }
                            }
                            row(key = "weight") {
                                SegmentRow("Font weight", SFIcons.Textformat, ios.purple, WeightStyle.entries.map { it.label }, s.weight.ordinal) { i ->
                                    c.set { it.copy(weight = WeightStyle.entries[i]) }
                                }
                            }
                            row(key = "system") {
                                SwitchRow("Follow system text size", SFIcons.Eye, ios.gray, s.fullSystemText) { v -> c.set { it.copy(fullSystemText = v) } }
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
                                SliderRow("New task sheet", SFIcons.RectangleDock, ios.blue, "${s.sheetRadius} pt", s.sheetRadius.toFloat(), 12f..44f, 7) { v ->
                                    c.set { it.copy(sheetRadius = v.toInt()) }
                                }
                            }
                        }
                        neetListSection("cells", header = "Day cells") {
                            row(key = "shape") {
                                SegmentRow("Cell shape", SFIcons.Grid, ios.orange, CellShape.entries.map { it.label }, s.cellShape.ordinal) { i ->
                                    c.set { it.copy(cellShape = CellShape.entries[i]) }
                                }
                            }
                        }
                    }
                    SettingsPage.Effects -> {
                        neetListSection(
                            "blur",
                            header = "Top bar",
                            footer = "Progressive blur gets stronger toward the top of the screen, like iOS. Frosted blurs the whole bar evenly. Needs Android 12 or later.",
                        ) {
                            row(key = "blur") { SwitchRow("Blur under the top bar", SFIcons.Drop, ios.blue, s.blur) { v -> c.set { it.copy(blur = v) } } }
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
                        neetListSection("menus", header = "Menus", footer = "Press the ··· and slide onto an option; let go to pick it.") {
                            row(key = "style") {
                                PickerRow("Menus open", SFIcons.EllipsisCircle, ios.gray, MenuStyle.entries.map { it.label }, s.menuStyle.ordinal) { i ->
                                    c.set { it.copy(menuStyle = MenuStyle.entries[i]) }
                                }
                            }
                            row(key = "trigger") {
                                PickerRow("Open with", SFIcons.EllipsisCircle, ios.gray, MenuTrigger.entries.map { it.label }, s.menuTrigger.ordinal) { i ->
                                    c.set { it.copy(menuTrigger = MenuTrigger.entries[i]) }
                                }
                            }
                        }
                        neetListSection("fish", header = "Syllabus progress", footer = "Little fish swim in the liquid progress bar on Syllabus. With Reduce motion on the liquid stays still and the fish hide.") {
                            row(key = "fish") { SwitchRow("Fish in progress bar", SFIcons.DropFill, ios.cyan, s.progressFish) { v -> c.set { it.copy(progressFish = v) } } }
                        }
                        neetListSection("confetti", header = "Confetti") {
                            row(key = "on") { SwitchRow("Confetti on ticks", SFIcons.BurstFill, ios.pink, s.confetti) { v -> c.set { it.copy(confetti = v) } } }
                            row(key = "amount") {
                                SliderRow("Amount", SFIcons.Burst, ios.orange, "${s.confettiAmount}%", s.confettiAmount.toFloat(), 25f..200f, 0, enabled = s.confetti) { v ->
                                    c.set { it.copy(confettiAmount = v.toInt()) }
                                }
                            }
                        }
                    }
                    SettingsPage.Motion -> {
                        neetListSection("motion", header = "Animation", footer = "Reduce motion makes every transition a quick fade or an instant change.") {
                            row(key = "speed") {
                                SegmentRow("Speed", SFIcons.Speedometer, ios.pink, Speed.entries.map { it.label }, s.speed.ordinal) { i ->
                                    c.set { it.copy(speed = Speed.entries[i]) }
                                }
                            }
                            row(key = "reduce") { SwitchRow("Reduce motion", SFIcons.Circle, ios.gray, s.reduceMotion) { v -> c.set { it.copy(reduceMotion = v) } } }
                        }
                        neetListSection("haptics", header = "Haptics") {
                            row(key = "on") { SwitchRow("Haptics", SFIcons.Waveform, ios.red, s.haptics) { v -> c.set { it.copy(haptics = v) } } }
                            row(key = "strength") {
                                SliderRow("Strength", SFIcons.Waveform, ios.orange, "${s.hapticStrength}%", s.hapticStrength.toFloat(), 20f..150f, 0, enabled = s.haptics) { v ->
                                    c.set { it.copy(hapticStrength = v.toInt()) }
                                }
                            }
                        }
                    }
                    SettingsPage.Today -> {
                        item(key = "preview", contentType = "preview") { PreviewCard(Modifier.barBlur()) }
                        neetListSection("show", header = "Show") {
                            row(key = "streak") { SwitchRow("Study streak", SFIcons.FlameFill, ios.orange, s.showStreak) { v -> c.set { it.copy(showStreak = v) } } }
                            row(key = "graph") { SwitchRow("Activity graph", SFIcons.Grid, ios.green, s.showGraph) { v -> c.set { it.copy(showGraph = v) } } }
                            row(key = "done") { SwitchRow("Completed tasks", SFIcons.ChecklistFill, ios.indigo, s.showCompleted) { v -> c.set { it.copy(showCompleted = v) } } }
                        }
                        neetListSection("graph", header = "Activity graph") {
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
                    SettingsPage.Syllabus -> {
                        neetListSection("grid", header = "Grid") {
                            row(key = "cell") {
                                SegmentRow("Tick size", SFIcons.Circle, ios.green, GridCell.entries.map { it.label }, s.gridCell.ordinal) { i ->
                                    c.set { it.copy(gridCell = GridCell.entries[i]) }
                                }
                            }
                            row(key = "headers") { SwitchRow("Class 11 and 12 headers", SFIcons.Book, ios.orange, s.classHeaders) { v -> c.set { it.copy(classHeaders = v) } } }
                            row(key = "percent") { SwitchRow("Show percentage", SFIcons.CheckmarkSeal, ios.indigo, s.syllabusPercent) { v -> c.set { it.copy(syllabusPercent = v) } } }
                        }
                    }
                    SettingsPage.AppIcon -> Unit
                    SettingsPage.TabBar -> {
                        neetListSection("bar", header = "Tab bar", footer = "Shrinking tucks the bar into a small circle while you scroll down.") {
                            row(key = "labels") {
                                PickerRow("Labels", SFIcons.RectangleDock, ios.gray, TabLabels.entries.map { it.label }, s.tabLabels.ordinal) { i ->
                                    c.set { it.copy(tabLabels = TabLabels.entries[i]) }
                                }
                            }
                            row(key = "collapse") { SwitchRow("Shrink while scrolling", SFIcons.Resize, ios.blue, s.tabCollapse) { v -> c.set { it.copy(tabCollapse = v) } } }
                        }
                    }
                }
            }
        }
    }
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
private fun PageRow(page: SettingsPage, icon: ImageVector, color: Color, value: String?, nav: MochiNavigator) {
    val (lead, style) = leadingFor(icon, color)
    MochiListRow(
        title = page.title,
        value = value,
        leading = lead,
        leadingStyle = style,
        chevron = true,
        onClick = { nav.push(Routes.settings(page)) },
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
        if (s.showGraph) {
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
