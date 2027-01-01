package com.finnish.app.data.settings

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

enum class ThemeMode(val label: String) { System("System"), Light("Light"), Dark("Dark") }

/** Overall interface scale (iOS proportions at Regular). Multiplies the screen density inside the app. */
enum class UiSize(val label: String, val factor: Float) { Compact("Compact", 0.88f), Regular("Regular", 0.94f), Large("Large", 1.0f) }

enum class RowDensity(val label: String, val minHeight: Int, val vPad: Int) {
    Tight("Tight", 40, 6), Regular("Regular", 44, 8), Roomy("Roomy", 52, 12)
}

enum class WeightStyle(val label: String, val shift: Int) { Light("Light", -100), Regular("Regular", 0), Medium("Medium", 100) }

enum class IconStyle(val label: String) { Outline("Outline"), Filled("Filled") }

enum class CellShape(val label: String, val corner: Float) { Rounded("Rounded", 0.3f), Circle("Circle", 0.5f), Square("Square", 0.1f) }

/** Today's progress UI (v0.11.0). Stored by name: never rename. */
enum class ProgressUi(val label: String) { Grid("Day grid"), Wheel("Date wheel") }

/** Date wheel tile shape (v0.13.0). Stored by name: never rename. */
enum class WheelTile(val label: String) { Rounded("Rounded square"), Pill("Pill"), Circle("Circle") }

enum class WeekStart(val label: String) { Monday("Monday"), Sunday("Sunday") }

enum class TabLabels(val label: String) { All("Icons and labels"), Selected("Selected label"), None("Icons only") }

enum class Speed(val label: String, val factor: Float) { Relaxed("Relaxed", 0.8f), Normal("Normal", 1f), Brisk("Brisk", 1.3f) }

/** v0.44.1: Paper Plane slow motion (the whole effect plays [slow] times slower, to check every step). Stored by name. */
enum class PaperPlaneSlowMo(val label: String, val slow: Float) { Normal("Normal", 1f), X2("2\u00d7 slower", 2f), X4("4\u00d7 slower", 4f), X10("10\u00d7 slower", 10f) }

/** Since v0.5.0 the syllabus tick size (circle dp); constant names kept for storage. `width` is unused legacy. */
enum class GridCell(val label: String, val width: Int, val tick: Int) { Narrow("Small", 44, 24), Regular("Regular", 50, 26), Wide("Large", 58, 28) }

enum class NameColumn(val label: String, val fraction: Float) { Narrow("Narrow", 0.36f), Regular("Regular", 0.42f), Wide("Wide", 0.5f) }

/**
 * Look of everything that floats over content (tab bar and its +, top-bar buttons, menus, sheets, dialogs, toasts):
 * Mochi's iOS solid surfaces or Mochi's Liquid Glass in one of its styles (v0.6.0). Stored by name.
 */
enum class SurfaceStyle(val label: String) {
    Solid("Solid"), Glass("Liquid Glass"), Thick("Thick glass"), Frosted("Frosted glass"), Tinted("Tinted glass")
}

enum class MenuStyle(val label: String) { Wrap("Grow from button"), Detach("Drop below button") }

enum class MenuTrigger(val label: String) { Press("Press"), LongPress("Long press") }

/** Accent colours (light, dark). Index 0 was the default until v0.13.0 (indigo); v0.14.0 first installs get Blue. */
val AccentChoices: List<Triple<String, Long, Long>> = listOf(
    Triple("Indigo", 0xFF5856D6, 0xFF5E5CE6),
    Triple("Purple", 0xFFAF52DE, 0xFFBF5AF2),
    Triple("Pink", 0xFFFF2D55, 0xFFFF375F),
    Triple("Red", 0xFFFF3B30, 0xFFFF453A),
    Triple("Orange", 0xFFFF9500, 0xFFFF9F0A),
    Triple("Green", 0xFF34C759, 0xFF30D158),
    Triple("Mint", 0xFF00C7BE, 0xFF63E6E2),
    Triple("Teal", 0xFF30B0C7, 0xFF40CBE0),
    Triple("Blue", 0xFF007AFF, 0xFF0A84FF),
    Triple("Graphite", 0xFF8E8E93, 0xFF98989D),
)

/** Index of Blue in [AccentChoices] (the v0.14.0 first-install accent). */
const val AccentBlue = 8

/**
 * Every user setting. Defaults are the first-install look. Persisted in Preferences DataStore ("settings"); enums are
 * stored by name, so never rename a constant. A default only applies while its key has never been written, so
 * changing a default (v0.14.0 did) never changes an existing user's choice: SettingsRepository.update writes every
 * key, so anyone who ever changed a setting keeps all of theirs.
 * v0.14.0 first-install defaults: Liquid Glass, Date wheel, Blue accent, Shrink while scrolling on, Medium weight,
 * 32 pt cards and sheet, in-app sounds on (ignoring phone settings), vibration off.
 */
@Immutable
data class AppSettings(
    val theme: ThemeMode = ThemeMode.System,
    val style: SurfaceStyle = SurfaceStyle.Glass,
    val glassAdaptive: Boolean = true,
    val accent: Int = AccentBlue,
    val size: UiSize = UiSize.Regular,
    val textScale: Int = 100,
    val fullSystemText: Boolean = false,
    val rows: RowDensity = RowDensity.Regular,
    val weight: WeightStyle = WeightStyle.Medium,
    val icons: IconStyle = IconStyle.Outline,
    val cardRadius: Int = 32,
    val sheetRadius: Int = 32,
    val blur: Boolean = true,
    val progressiveBlur: Boolean = true,
    val blurStrength: Int = 60,
    val speed: Speed = Speed.Normal,
    val reduceMotion: Boolean = false,
    val confetti: Boolean = true,
    val confettiAmount: Int = 100,
    val progressFish: Boolean = true,
    /** v0.17.0: ticks play the badge award (lift, spin, cloth press, shine). Off = a quick fill. */
    val tickBadge: Boolean = true,
    /** v0.22.0: the first open of a new day turns the date wheel (day grid) over to today. */
    val dayTurn: Boolean = true,
    /** v0.23.0: opening a chapter, its badges and name fly from the row into the page (and home again on back). */
    val badgesTravel: Boolean = true,
    /** v0.24.0: a chapter's last tick sends a koi leaping along its row into the counter. */
    val fishLeap: Boolean = true,
    /** v0.25.0: the home-screen widget's circles morph into the badge in the launcher the moment they are tapped (Android 12+). */
    val widgetBadge: Boolean = true,
    /** v0.28.0: each tick on Today plays the next note of the day's melody; the day's last tick resolves it. */
    val dayMelody: Boolean = true,
    /**
     * v0.44.0: deleting a task, list or subtask turns it into a paper plane that crumples into a glass bin; Undo flies
     * it back (paperplane/PaperPlane.kt). Replaces v0.43.0's Fold Away (its stored `foldAway` key is never read).
     */
    val paperPlane: Boolean = true,
    /** v0.44.1: Settings > Paper Plane speed (slow motion for the whole effect; Normal = as v0.44.0). */
    val paperPlaneSlowMo: PaperPlaneSlowMo = PaperPlaneSlowMo.Normal,
    /** v0.45.0: changing Light/Dark, Style or accent spreads the new look out from the tap like ink (ui/components/InkReveal.kt). */
    val inkTheme: Boolean = true,
    /** v0.46.0: changing subject in Syllabus swaps the pond's school (one swims out, the next in) and sloshes the water. */
    val fishSwitch: Boolean = true,
    /** v0.47.0: ticking a task or subtask strikes its title through with a hand-drawn ink line (ui/components/InkStrike.kt). */
    val inkStrike: Boolean = true,
    /** v0.49.0: Effects rows' icons are tiny live previews of their effect (ui/settings/LivingIcons.kt); off = static SF icons. */
    val livingIcons: Boolean = true,
    /** v0.50.0: Tickfish naps in an empty Today; tap wakes it and it nudges the + (ui/today/SleepingTickfish.kt). */
    val sleepingFish: Boolean = true,
    /** v0.29.0: chapter names in the Syllabus fade along a forgetting curve; a tick or "Revised Today" re-inks them. */
    val inkFade: Boolean = true,
    /** v0.29.0: the Syllabus pond holds one koi per finished chapter (up to 10); finishing one hatches a new koi. */
    val koiHatch: Boolean = true,
    /** v0.30.0: a moon in Today's bar, full on [examDay]. */
    val examMoon: Boolean = true,
    /** Legacy (v0.4.0..v0.13.0) haptics switch. Kept stored but no longer read: [vibration] replaced it in v0.14.0. */
    val haptics: Boolean = true,
    val hapticStrength: Int = 100,
    /** v0.13.0: in-app sounds (the wheel click) ignore silent mode, Touch sounds and the ringer. */
    val soundsIgnorePhone: Boolean = true,
    /** v0.13.0: every haptic goes straight to the Vibrator, ignoring the phone's touch-vibration setting. */
    val hapticsIgnorePhone: Boolean = true,
    /** v0.14.0: in-app sounds (Mochi's interface sounds + the wheel click). On by default. */
    val sounds: Boolean = true,
    /**
     * v0.14.0: the only switch that lets the app vibrate. Off by default (and for everyone updating: a new key), so
     * no code path vibrates unless the user turns it on. Strength = [hapticStrength], "ignore phone settings" =
     * [hapticsIgnorePhone].
     */
    val vibration: Boolean = false,
    /** v0.14.0: a notification at a task's time. */
    val reminders: Boolean = true,
    val tabLabels: TabLabels = TabLabels.All,
    val tabCollapse: Boolean = true,
    val menuStyle: MenuStyle = MenuStyle.Wrap,
    val menuTrigger: MenuTrigger = MenuTrigger.Press,
    val showStreak: Boolean = true,
    val showGraph: Boolean = true,
    val showCompleted: Boolean = true,
    val graphWeeks: Int = 0,
    val cellShape: CellShape = CellShape.Rounded,
    val weekStart: WeekStart = WeekStart.Monday,
    /** v0.11.0: the day grid (default) or the 3D date wheel at the top of Today. */
    val progressUi: ProgressUi = ProgressUi.Wheel,
    /** v0.13.0: the date wheel's day tiles (rounded square with continuous corners by default). */
    val wheelTile: WheelTile = WheelTile.Rounded,
    /** v0.21.0: Large by default (was Regular). See [tickSizeOnRead] for users who never picked one. */
    val gridCell: GridCell = GridCell.Wide,
    val nameColumn: NameColumn = NameColumn.Regular,
    val classHeaders: Boolean = true,
    val syllabusPercent: Boolean = false,
    /** Launcher icon key (`AppIcon.key`, v0.8.0). Mirrors the enabled activity-alias; the alias wins at launch. */
    val appIcon: String = "classic",
    /** 100 % celebration (v0.9.0): the big moment when a subject or the whole syllabus is complete. */
    val celebrate: Boolean = true,
    /** v0.18.0: look for a new version on GitHub Releases when the app starts (at most every 12 h). */
    val autoUpdate: Boolean = true,
    // ---- Guide and tips state (v0.9.0). Not "look" settings: Reset all settings keeps them (see [keepState]).
    /** The first-run guide was finished or skipped. */
    val guideDone: Boolean = false,
    /** Local epoch day the guide ended (no contextual tip that same day). */
    val guideDay: Int = 0,
    /** Retired contextual tips, one bit per [com.finnish.app.ui.guide.Tip] (shown once or the gesture was used). */
    val tipsDone: Int = 0,
    /** Local epoch day the last tip was shown (at most one tip a day). */
    val tipDay: Int = 0,
    /** Which 100 % moments were already celebrated: bit = subject ordinal, bit 6 = whole syllabus. -1 = not set yet. */
    val celebrated: Int = -1,
    /** v0.22.0: epoch day Today was last shown on (0 = never: first install, or first run of v0.22). State, kept by Reset. */
    val lastSeenDay: Int = 0,
    /** v0.30.0: the exam day (local epoch day) the moon is full on. State, kept by Reset.
     *  v0.38.1: default is Sunday 2 May 2027 (NTA: NEET (UG) 2027 on the first Sunday of May); was Tuesday 4 May. */
    val examDay: Int = 20940,
) {
    /** Reset all settings resets the look only: the launcher icon, guide / tips progress and celebrations stay. */
    fun keepState(): AppSettings = AppSettings(
        appIcon = appIcon, guideDone = guideDone, guideDay = guideDay, tipsDone = tipsDone, tipDay = tipDay, celebrated = celebrated, lastSeenDay = lastSeenDay, examDay = examDay,
    )

    /** Effective font scale: the system scale softened (1.3 -> 1.15) unless the user follows it fully, times the app's own text size. */
    fun fontScale(system: Float): Float {
        val base = if (fullSystemText) system else 1f + (system - 1f) * 0.5f
        return base * textScale / 100f
    }
}

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(context: Context) {
    private val store = context.applicationContext.settingsStore

    val settings: Flow<AppSettings> = store.data
        .catch { emit(emptyPreferences()) }
        .map { it.toSettings() }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { prefs ->
            val next = transform(prefs.toSettings())
            prefs.clear()
            next.writeTo(prefs)
        }
    }

    /**
     * Resets the look; keeps the app icon (that is launcher state, and Reset must not move the home screen icon) and
     * the guide / tips / celebration progress (v0.9.0: not look settings; "Reset tips" and "Replay guide" reset those).
     */
    suspend fun reset() = store.edit { prefs ->
        val kept = prefs.toSettings().keepState()
        prefs.clear()
        kept.writeTo(prefs)
    }
}

/** v0.21.0: written with every save from v0.21.0 on, so a stored tick size from then on is the user's own choice. */
internal const val TickMarkerKey = "tickV21"

/**
 * v0.21.0 tick size default = Large. Before v0.21.0 the app wrote every key (Regular included) the first time ANY
 * setting changed, so a stored Regular from then cannot be told apart from a real choice: it equals the old default
 * and was never set explicitly as far as the app can know, so it becomes Large once. Small or Large stay. Anything
 * saved since v0.21.0 ([writtenSinceV21]) is kept exactly, so picking Regular again sticks.
 */
/** v0.27.0: written with every save from v0.27.0 on, once [celebrated] uses the six-subject bit layout. */
internal const val CelebratedMarkerKey = "celebratedV27"

/**
 * v0.27.0 celebrated mask. The old four-subject bits cannot be remapped safely: a branch (say Organic) could
 * already have been 100 % inside an unfinished Chemistry, so its completion was never recorded and a remap
 * would celebrate it on first open. A pre-v0.27 mask therefore reads as -1 (never set): the celebration
 * watcher's existing stored < 0 path baselines the current six-subject mask silently. No replay, and no
 * branch celebration is suppressed. Masks written from v0.27.0 on (marker present) pass through untouched.
 */
internal fun celebratedOnRead(stored: Int, migrated: Boolean): Int = if (migrated) stored else -1

internal fun tickSizeOnRead(stored: GridCell?, writtenSinceV21: Boolean): GridCell = when {
    stored == null -> AppSettings().gridCell
    !writtenSinceV21 && stored == GridCell.Regular -> GridCell.Wide
    else -> stored
}

private inline fun <reified E : Enum<E>> Preferences.enum(key: String, default: E): E =
    this[stringPreferencesKey(key)]?.let { v -> enumValues<E>().firstOrNull { it.name == v } } ?: default

private fun Preferences.int(key: String, default: Int) = this[intPreferencesKey(key)] ?: default
private fun Preferences.bool(key: String, default: Boolean) = this[booleanPreferencesKey(key)] ?: default

internal fun Preferences.toSettings(): AppSettings {
    val d = AppSettings()
    return AppSettings(
        theme = enum("theme", d.theme),
        style = enum("style", d.style),
        glassAdaptive = bool("glassAdaptive", d.glassAdaptive),
        accent = int("accent", d.accent).coerceIn(0, AccentChoices.lastIndex),
        size = enum("size", d.size),
        textScale = int("textScale", d.textScale).coerceIn(80, 130),
        fullSystemText = bool("fullSystemText", d.fullSystemText),
        rows = enum("rows", d.rows),
        weight = enum("weight", d.weight),
        icons = enum("icons", d.icons),
        cardRadius = int("cardRadius", d.cardRadius).coerceIn(8, 32),
        sheetRadius = int("sheetRadius", d.sheetRadius).coerceIn(12, 44),
        blur = bool("blur", d.blur),
        progressiveBlur = bool("progressiveBlur", d.progressiveBlur),
        blurStrength = int("blurStrength", d.blurStrength).coerceIn(10, 100),
        speed = enum("speed", d.speed),
        reduceMotion = bool("reduceMotion", d.reduceMotion),
        confetti = bool("confetti", d.confetti),
        confettiAmount = int("confettiAmount", d.confettiAmount).coerceIn(25, 200),
        progressFish = bool("progressFish", d.progressFish),
        tickBadge = bool("tickBadge", d.tickBadge),
        dayTurn = bool("dayTurn", d.dayTurn),
        badgesTravel = bool("badgesTravel", d.badgesTravel),
        fishLeap = bool("fishLeap", d.fishLeap),
        dayMelody = bool("dayMelody", d.dayMelody),
        paperPlane = bool("paperPlane", d.paperPlane),
        paperPlaneSlowMo = enum("paperPlaneSlowMo", d.paperPlaneSlowMo),
        inkTheme = bool("inkTheme", d.inkTheme),
        fishSwitch = bool("fishSwitch", d.fishSwitch),
        inkStrike = bool("inkStrike", d.inkStrike),
        livingIcons = bool("livingIcons", d.livingIcons),
        sleepingFish = bool("sleepingFish", d.sleepingFish),
        inkFade = bool("inkFade", d.inkFade),
        koiHatch = bool("koiHatch", d.koiHatch),
        examMoon = bool("examMoon", d.examMoon),
        widgetBadge = bool("widgetBadge", d.widgetBadge),
        haptics = bool("haptics", d.haptics),
        hapticStrength = int("hapticStrength", d.hapticStrength).coerceIn(20, 150),
        soundsIgnorePhone = bool("soundsIgnorePhone", d.soundsIgnorePhone),
        hapticsIgnorePhone = bool("hapticsIgnorePhone", d.hapticsIgnorePhone),
        sounds = bool("sounds", d.sounds),
        vibration = bool("vibration", d.vibration),
        reminders = bool("reminders", d.reminders),
        tabLabels = enum("tabLabels", d.tabLabels),
        tabCollapse = bool("tabCollapse", d.tabCollapse),
        menuStyle = enum("menuStyle", d.menuStyle),
        menuTrigger = enum("menuTrigger", d.menuTrigger),
        showStreak = bool("showStreak", d.showStreak),
        showGraph = bool("showGraph", d.showGraph),
        showCompleted = bool("showCompleted", d.showCompleted),
        graphWeeks = int("graphWeeks", d.graphWeeks).let { if (it == 0) 0 else it.coerceIn(8, 26) },
        cellShape = enum("cellShape", d.cellShape),
        weekStart = enum("weekStart", d.weekStart),
        progressUi = enum("progressUi", d.progressUi),
        wheelTile = enum("wheelTile", d.wheelTile),
        gridCell = tickSizeOnRead(
            stored = this[stringPreferencesKey("gridCell")]?.let { v -> GridCell.entries.firstOrNull { it.name == v } },
            writtenSinceV21 = this[booleanPreferencesKey(TickMarkerKey)] == true,
        ),
        nameColumn = enum("nameColumn", d.nameColumn),
        classHeaders = bool("classHeaders", d.classHeaders),
        syllabusPercent = bool("syllabusPercent", d.syllabusPercent),
        appIcon = this[stringPreferencesKey("appIcon")] ?: d.appIcon,
        celebrate = bool("celebrate", d.celebrate),
        autoUpdate = bool("autoUpdate", d.autoUpdate),
        guideDone = bool("guideDone", d.guideDone),
        guideDay = int("guideDay", d.guideDay),
        tipsDone = int("tipsDone", d.tipsDone),
        tipDay = int("tipDay", d.tipDay),
        celebrated = celebratedOnRead(
            stored = int("celebrated", d.celebrated),
            migrated = this[booleanPreferencesKey(CelebratedMarkerKey)] == true,
        ),
        lastSeenDay = int("lastSeenDay", d.lastSeenDay),
        examDay = int("examDay", d.examDay).let {
            // v0.38.1 one-time fix: the old default (4 May 2027 = 20942) moves to 2 May (20940). Once any save writes
            // the marker, a 4 May the user picks on purpose stays.
            if (it == 20942 && this[booleanPreferencesKey(ExamDayFixKey)] != true) 20940 else it
        },
    )
}

internal fun AppSettings.writeTo(p: androidx.datastore.preferences.core.MutablePreferences) {
    p[stringPreferencesKey("theme")] = theme.name
    p[stringPreferencesKey("style")] = style.name
    p[booleanPreferencesKey("glassAdaptive")] = glassAdaptive
    p[intPreferencesKey("accent")] = accent
    p[stringPreferencesKey("size")] = size.name
    p[intPreferencesKey("textScale")] = textScale
    p[booleanPreferencesKey("fullSystemText")] = fullSystemText
    p[stringPreferencesKey("rows")] = rows.name
    p[stringPreferencesKey("weight")] = weight.name
    p[stringPreferencesKey("icons")] = icons.name
    p[intPreferencesKey("cardRadius")] = cardRadius
    p[intPreferencesKey("sheetRadius")] = sheetRadius
    p[booleanPreferencesKey("blur")] = blur
    p[booleanPreferencesKey("progressiveBlur")] = progressiveBlur
    p[intPreferencesKey("blurStrength")] = blurStrength
    p[stringPreferencesKey("speed")] = speed.name
    p[booleanPreferencesKey("reduceMotion")] = reduceMotion
    p[booleanPreferencesKey("confetti")] = confetti
    p[intPreferencesKey("confettiAmount")] = confettiAmount
    p[booleanPreferencesKey("progressFish")] = progressFish
    p[booleanPreferencesKey("tickBadge")] = tickBadge
    p[booleanPreferencesKey("dayTurn")] = dayTurn
    p[booleanPreferencesKey("badgesTravel")] = badgesTravel
    p[booleanPreferencesKey("fishLeap")] = fishLeap
    p[booleanPreferencesKey("dayMelody")] = dayMelody
    p[booleanPreferencesKey("paperPlane")] = paperPlane
    p[stringPreferencesKey("paperPlaneSlowMo")] = paperPlaneSlowMo.name
    p[booleanPreferencesKey("inkTheme")] = inkTheme
    p[booleanPreferencesKey("fishSwitch")] = fishSwitch
    p[booleanPreferencesKey("inkStrike")] = inkStrike
    p[booleanPreferencesKey("livingIcons")] = livingIcons
    p[booleanPreferencesKey("sleepingFish")] = sleepingFish
    p[booleanPreferencesKey("inkFade")] = inkFade
    p[booleanPreferencesKey("koiHatch")] = koiHatch
    p[booleanPreferencesKey("examMoon")] = examMoon
    p[booleanPreferencesKey("widgetBadge")] = widgetBadge
    p[booleanPreferencesKey("haptics")] = haptics
    p[intPreferencesKey("hapticStrength")] = hapticStrength
    p[booleanPreferencesKey("soundsIgnorePhone")] = soundsIgnorePhone
    p[booleanPreferencesKey("hapticsIgnorePhone")] = hapticsIgnorePhone
    p[booleanPreferencesKey("sounds")] = sounds
    p[booleanPreferencesKey("vibration")] = vibration
    p[booleanPreferencesKey("reminders")] = reminders
    p[stringPreferencesKey("tabLabels")] = tabLabels.name
    p[booleanPreferencesKey("tabCollapse")] = tabCollapse
    p[stringPreferencesKey("menuStyle")] = menuStyle.name
    p[stringPreferencesKey("menuTrigger")] = menuTrigger.name
    p[booleanPreferencesKey("showStreak")] = showStreak
    p[booleanPreferencesKey("showGraph")] = showGraph
    p[booleanPreferencesKey("showCompleted")] = showCompleted
    p[intPreferencesKey("graphWeeks")] = graphWeeks
    p[stringPreferencesKey("cellShape")] = cellShape.name
    p[stringPreferencesKey("weekStart")] = weekStart.name
    p[stringPreferencesKey("progressUi")] = progressUi.name
    p[stringPreferencesKey("wheelTile")] = wheelTile.name
    p[stringPreferencesKey("gridCell")] = gridCell.name
    p[booleanPreferencesKey(TickMarkerKey)] = true
    p[stringPreferencesKey("nameColumn")] = nameColumn.name
    p[booleanPreferencesKey("classHeaders")] = classHeaders
    p[booleanPreferencesKey("syllabusPercent")] = syllabusPercent
    p[stringPreferencesKey("appIcon")] = appIcon
    p[booleanPreferencesKey("celebrate")] = celebrate
    p[booleanPreferencesKey("autoUpdate")] = autoUpdate
    p[booleanPreferencesKey("guideDone")] = guideDone
    p[intPreferencesKey("guideDay")] = guideDay
    p[intPreferencesKey("tipsDone")] = tipsDone
    p[intPreferencesKey("tipDay")] = tipDay
    p[intPreferencesKey("celebrated")] = celebrated
    p[booleanPreferencesKey(CelebratedMarkerKey)] = true
    p[intPreferencesKey("lastSeenDay")] = lastSeenDay
    p[intPreferencesKey("examDay")] = examDay
    p[booleanPreferencesKey(ExamDayFixKey)] = true
}

/**
 * The single in-memory owner of the settings while the app runs: changes apply on the next frame (sliders stay live)
 * and are written to DataStore 250 ms after the last change. Starts from the stored value read once at launch.
 */
class SettingsController(private val repo: SettingsRepository, initial: AppSettings) {
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    private var pending: kotlinx.coroutines.Job? = null

    var current by androidx.compose.runtime.mutableStateOf(initial)
        private set

    /**
     * v0.45.0 Ink Theme Change: when set, a change that alters the look (Light/Dark, Style, accent) is handed to it
     * first. It returns true when it takes the change and applies it itself a frame or two later (after taking a
     * picture of the old screen), by calling the given apply. See ui/components/InkReveal.kt.
     */
    var lookChangeHook: ((old: AppSettings, next: AppSettings, apply: () -> Unit) -> Boolean)? = null

    fun set(transform: (AppSettings) -> AppSettings) {
        val next = transform(current)
        if (next == current) return
        val hook = lookChangeHook
        if (hook != null && hook(current, next) { commit(transform(current)) }) return
        commit(next)
    }

    private fun commit(next: AppSettings) {
        if (next == current) return
        current = next
        pending?.cancel()
        pending = scope.launch {
            kotlinx.coroutines.delay(250)
            repo.update { next }
        }
    }

    /** Write the current settings now (no 250 ms wait): used for the app icon, which the launcher already applied. */
    fun saveNow() {
        pending?.cancel()
        val next = current
        pending = scope.launch { repo.update { next } }
    }

    fun reset() {
        pending?.cancel()
        val next = current.keepState()
        val hook = lookChangeHook
        if (hook != null && hook(current, next) { current = current.keepState() }) {
            scope.launch { repo.reset() }
            return
        }
        current = next
        scope.launch { repo.reset() }
    }
}

/** v0.38.1: set on the first save after the 4 May to 2 May 2027 exam-day fix. */
private const val ExamDayFixKey = "examDayFix2027"
