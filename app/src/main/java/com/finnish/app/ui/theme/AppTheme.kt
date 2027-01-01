package com.finnish.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.finnish.app.data.Subject
import com.finnish.app.data.settings.AccentChoices
import com.finnish.app.data.settings.AppSettings
import androidx.compose.ui.unit.Dp
import ui.feice.mochi.theme.MochiMotionScheme
import ui.feice.mochi.theme.defaultMotionScheme
import com.finnish.app.ui.icons.SFIcons
import ui.feice.mochi.haptic.MochiHapticSpec
import ui.feice.mochi.ios.IosPalette
import ui.feice.mochi.ios.LocalIosPalette
import ui.feice.mochi.ios.iosColorScheme
import ui.feice.mochi.ios.iosControlPalette
import ui.feice.mochi.theme.LocalMochiControlPalette
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiMaterials
import ui.feice.mochi.theme.MochiScrollEdge
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.MochiTopBarStyle

/*
 * The app palette. The ONLY hex values of the UI live here (plus the widget's WidgetColors and res/values*).
 *
 * Surfaces are the iOS system ones (Mochi's IosPalette, iOS 26.5 values): light = white cards on grouped grey
 * #F2F2F7, dark = #1C1C1E cards on true black #000000. No paper or beige tones, no gradients.
 *
 * Accent: iOS system indigo (#5856D6 light, #5E5CE6 dark). Blue is taken by Physics, so a blue accent would make
 * every button look like a Physics control; indigo is the nearest calm iOS hue that is distinct from all four
 * subject colours, keeps white text above 4.5:1 contrast, and reads as "focus" rather than "warning".
 */
@Immutable
data class AppColors(
    val accent: Color,
    val physics: Color,
    val physical: Color,
    val inorganic: Color,
    val organic: Color,
    val botany: Color,
    val zoology: Color,
    /** Empty contribution-graph cell. */
    val cellEmpty: Color,
    /** Grey capsule behind quiet swipe actions (Delete, Subtask). */
    val quietAction: Color,
)

private val LightColors = AppColors(
    accent = Color(0xFF5856D6),
    physics = Color(0xFF3D8BF2),
    physical = Color(0xFFE8833A),
    inorganic = Color(0xFFC98A2D),
    organic = Color(0xFFD95D39),
    botany = Color(0xFF34B36B),
    zoology = Color(0xFFE8618C),
    cellEmpty = Color(0x14787880),
    quietAction = Color(0xFFE5E5EA),
)

private val DarkColors = AppColors(
    accent = Color(0xFF5E5CE6),
    physics = Color(0xFF5AA2FF),
    physical = Color(0xFFFF9F5A),
    inorganic = Color(0xFFE3B341),
    organic = Color(0xFFFF7A59),
    botany = Color(0xFF4CCB82),
    zoology = Color(0xFFFF7BA3),
    cellEmpty = Color(0x24787880),
    quietAction = Color(0xFF2C2C2E),
)

val LocalAppColors = staticCompositionLocalOf { LightColors }

/** The app's settings, provided once at the root (NeetApp) and read anywhere below. */
val LocalSettings = androidx.compose.runtime.compositionLocalOf { AppSettings() }

/** Test build only (BuildConfig.DEMO_SEED): lets an emulator run compare top-bar styles. Null = the shipped style. */
val DebugEdgeStyle = androidx.compose.runtime.mutableStateOf<MochiTopBarStyle?>(null)

/** Blur radius of the top-bar blur at full strength, from the 10..100 setting (default 60 -> ~20 dp). */
fun AppSettings.blurRadius(): Dp = (4f + blurStrength * 0.27f).dp

/** True when the app's own progressive blur (BarBlur.kt) draws under the top bars. Needs Android 12+. */
fun AppSettings.ownProgressiveBlur(): Boolean =
    blur && progressiveBlur && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S

/*
 * Top-bar scroll edge, from the settings:
 * - progressive blur (default): the app's own variable blur (BarBlur.kt, stacked RenderEffect levels with gradient
 *   masks) does the blur; Mochi only lays a light translucent page-colour veil that fades out at the bar's edge,
 *   so the small title stays legible. (Mochi's GradientBlur AGSL pyramid did not blur on the test emulator and its
 *   90 % veil read as a plain fade, which is what the owner saw.)
 * - blur without progressive: Mochi's even frosted bar (iOS 27).
 * - blur off, or Android 11 and below: solid page colour fading out under the bar.
 */
private fun scrollEdgeFor(s: AppSettings): MochiScrollEdge = when {
    s.ownProgressiveBlur() -> MochiScrollEdge.of(MochiTopBarStyle.TranslucentFade).copy(fill = 0.5f, fillDark = 0.45f, extent = 10.dp)
    s.blur && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S ->
        MochiScrollEdge.of(MochiTopBarStyle.Frosted).copy(blur = s.blurRadius() * 0.9f)
    else -> MochiScrollEdge.of(MochiTopBarStyle.SolidFade)
}

/**
 * Settings > Appearance > Style -> Mochi's Liquid Glass ([ui.feice.mochi.theme.MochiGlass]) or null for solid.
 * Mochi draws it with AGSL on Android 13+, system blur + colour matrix on Android 12, and its opaque fallback colour
 * on Android 11 and below, so every style has a safe fallback without extra code here.
 */
fun glassFor(s: AppSettings, accent: Color): ui.feice.mochi.theme.MochiGlass? {
    val adaptive = s.glassAdaptive
    return when (s.style) {
        com.finnish.app.data.settings.SurfaceStyle.Solid -> null
        com.finnish.app.data.settings.SurfaceStyle.Glass -> ui.feice.mochi.theme.MochiGlass(adaptive = adaptive)
        com.finnish.app.data.settings.SurfaceStyle.Thick ->
            ui.feice.mochi.theme.MochiGlass(style = ui.feice.mochi.theme.MochiGlassStyle.Thick, adaptive = adaptive)
        com.finnish.app.data.settings.SurfaceStyle.Frosted ->
            ui.feice.mochi.theme.MochiGlass(style = ui.feice.mochi.theme.MochiGlassStyle.Frosted, adaptive = adaptive)
        com.finnish.app.data.settings.SurfaceStyle.Tinted -> ui.feice.mochi.theme.MochiGlass(tint = accent.copy(alpha = 0.22f), adaptive = adaptive)
    }
}

private fun scaled(base: Float, damping: Float, speed: Float) =
    androidx.compose.animation.core.spring<Float>(dampingRatio = damping, stiffness = base * speed * speed)

/** Mochi's motion tokens with the stiffness scaled by the animation-speed setting (k ~ speed^2 keeps the shape). */
private fun motionFor(speed: Float): MochiMotionScheme = if (speed == 1f) defaultMotionScheme() else MochiMotionScheme(
    fastSpatial = scaled(800f, 0.6f, speed),
    defaultSpatial = scaled(380f, 0.8f, speed),
    slowSpatial = scaled(200f, 0.8f, speed),
    fastEffects = scaled(3800f, 1f, speed),
    defaultEffects = scaled(1600f, 1f, speed),
    slowEffects = scaled(800f, 1f, speed),
)

/** MochiIosTheme with the app's accent, SF type, the top-bar blur and the Style (solid or Liquid Glass), all following [settings]. */
@Composable
fun AppTheme(isDark: Boolean, settings: AppSettings = AppSettings(), content: @Composable () -> Unit) {
    val base = if (isDark) DarkColors else LightColors
    val choice = AccentChoices[settings.accent.coerceIn(0, AccentChoices.lastIndex)]
    val app = if (settings.accent == 0) base else base.copy(accent = Color(if (isDark) choice.third else choice.second))
    val palette: IosPalette = IosPalette.of(isDark).copy(tint = app.accent, indigo = app.accent)
    val scheme = iosColorScheme(isDark).copy(primary = app.accent, tertiary = app.accent)
    val materials = androidx.compose.runtime.remember(
        settings.blur, settings.progressiveBlur, settings.blurStrength, settings.style, settings.glassAdaptive, app.accent, DebugEdgeStyle.value,
    ) {
        val edge = DebugEdgeStyle.value?.let { MochiScrollEdge.of(it) } ?: scrollEdgeFor(settings)
        glassFor(settings, app.accent)?.let { glass ->
            // Bars, bar buttons and sheets use the chosen glass; menus and alerts the more solid Thick glass, as iOS
            // does (Frosted keeps Frosted everywhere, Mochi's own rule in mochiGlassMaterials).
            ui.feice.mochi.theme.mochiGlassMaterials(glass, scrollEdge = edge)
        } ?: MochiMaterials(scrollEdge = edge)
    }
    // v0.14.0: vibration is off unless Settings > Vibration is on (off by default). Off = Mochi's haptic profile Off,
    // so no Mochi control, menu, sheet or slider vibrates; AppHaptics stays off too, and NeetApp silences
    // LocalHapticFeedback and the window's view haptics. Sounds are separate (LocalMochiSoundSpec in NeetApp).
    val haptics = androidx.compose.runtime.remember(settings.vibration, settings.hapticStrength, settings.hapticsIgnorePhone) {
        when {
            !settings.vibration -> MochiHapticSpec(profile = ui.feice.mochi.utils.MochiHapticProfile.Off)
            // "Vibration: ignore phone settings": Mochi's own haptics go through the Vibrator (composition
            // primitives, else waveform / predefined), never the view's haptic feedback or OEM routes, ignore the
            // system touch-vibration switch, and are 30 % stronger.
            settings.hapticsIgnorePhone -> MochiHapticSpec(
                intensityScale = (settings.hapticStrength / 100f * 1.3f).coerceAtMost(1.5f),
                backendPolicy = ui.feice.mochi.haptic.MochiHapticBackend.AndroidComposition,
                respectSystemSettings = false,
            )
            else -> MochiHapticSpec(intensityScale = settings.hapticStrength / 100f)
        }
    }
    com.finnish.app.ui.components.AppHaptics.configure(
        androidx.compose.ui.platform.LocalContext.current,
        on = settings.vibration && settings.hapticsIgnorePhone,
        strength = settings.hapticStrength / 100f,
    )
    com.finnish.app.ui.today.LensClick.ignorePhone = settings.soundsIgnorePhone
    com.finnish.app.ui.today.LensClick.enabled = settings.sounds
    com.finnish.app.ui.components.DayMelody.enabled = settings.sounds
    com.finnish.app.ui.components.DayMelody.ignorePhone = settings.soundsIgnorePhone
    com.finnish.app.ui.components.DayMelody.melodyOn = settings.dayMelody
    val motion = androidx.compose.runtime.remember(settings.speed) { motionFor(settings.speed.factor) }
    // v0.41.0: Mochi 0.7.1 dropped LocalMochiLiquidThumbs (its controls draw their own thumbs) and the theme's
    // haptic spec: the old haptic system lives in the app (ui.feice.mochi.haptic), so the spec is provided here.
    CompositionLocalProvider(
        ui.feice.mochi.haptic.LocalMochiHapticSpec provides haptics,
        LocalMochiControlPalette provides iosControlPalette(isDark),
        LocalIosPalette provides palette,
        LocalAppColors provides app,
        ui.feice.mochi.anim.LocalMochiReduceMotion provides (if (settings.reduceMotion) true else null),
    ) {
        MochiTheme(
            colors = scheme,
            textStyles = sfTextStyles(settings.weight.shift),
            motionScheme = motion,
            materials = materials,
            content = {
                // v0.45.0: while an ink theme change runs, the bar icons keep the old shade until the ink reaches them.
                com.finnish.app.ui.components.InkBarsGuard(isDark)
                content()
            },
        )
    }
}

/** One soft colour per subject, tuned for light and dark. */
@Composable
@ReadOnlyComposable
fun subjectColor(subject: Subject): Color {
    val c = LocalAppColors.current
    return when (subject) {
        Subject.PHYSICS -> c.physics
        Subject.PHYSICAL -> c.physical
        Subject.INORGANIC -> c.inorganic
        Subject.ORGANIC -> c.organic
        Subject.ZOOLOGY -> c.zoology
        Subject.BOTANY -> c.botany
    }
}

/** Page background colour (iOS grouped background). Scaffolds get it as their background. */
val LocalPageVeil = staticCompositionLocalOf { Color(0xFFF2F2F7) }

/** Provides [LocalPageVeil] for everything below. Call once at the root, inside [AppTheme]. */
@Composable
fun ProvideBackdrop(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPageVeil provides MochiDefaults.groupedBackground(), content = content)
}

/** A full opaque page in the grouped background (pushed pages stay opaque during the nav morph). */
@Composable
fun NeetPage(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.fillMaxSize().background(LocalPageVeil.current), content = content)
}

/** SF-style icon for a progress column, chosen from its name. */
fun columnIcon(name: String): ImageVector {
    val n = name.lowercase()
    return when {
        "ncert" in n || "read" in n || "book" in n -> SFIcons.Book
        "note" in n -> SFIcons.SquarePencil
        "pyq" in n || "question" in n || "paper" in n -> SFIcons.DocText
        "rev" in n && ("2" in n || "ii" in n) -> SFIcons.Arrow2Circlepath
        "rev" in n -> SFIcons.ArrowCounterclockwise
        "mock" in n || "test" in n -> SFIcons.Stopwatch
        else -> SFIcons.CheckmarkSeal
    }
}
