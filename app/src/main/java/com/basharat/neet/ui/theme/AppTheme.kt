package com.basharat.neet.ui.theme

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
import com.basharat.neet.data.Subject
import com.basharat.neet.ui.icons.SFIcons
import ui.feice.mochi.haptic.MochiHapticSpec
import ui.feice.mochi.ios.IosPalette
import ui.feice.mochi.ios.LocalIosPalette
import ui.feice.mochi.ios.iosColorScheme
import ui.feice.mochi.ios.iosControlPalette
import ui.feice.mochi.theme.LocalMochiControlPalette
import ui.feice.mochi.theme.LocalMochiLiquidThumbs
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
    val chemistry: Color,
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
    chemistry = Color(0xFFF2994A),
    botany = Color(0xFF34B36B),
    zoology = Color(0xFFE8618C),
    cellEmpty = Color(0x14787880),
    quietAction = Color(0xFFE5E5EA),
)

private val DarkColors = AppColors(
    accent = Color(0xFF5E5CE6),
    physics = Color(0xFF5AA2FF),
    chemistry = Color(0xFFFFAA5C),
    botany = Color(0xFF4CCB82),
    zoology = Color(0xFFFF7BA3),
    cellEmpty = Color(0x24787880),
    quietAction = Color(0xFF2C2C2E),
)

val LocalAppColors = staticCompositionLocalOf { LightColors }

/**
 * A very light progressive blur under the top bar: Mochi's iOS 26 scroll-edge effect (variable-radius pyramid
 * blur on Android 13+, gradient-masked RenderEffect on 12, solid fade below). Blur strength and the page-colour
 * veil both fade from the top edge down, so scrolled content softens and dissolves instead of hitting a hard line.
 */
// fill = page-colour veil at the top edge (Mochi applies 80 % of it for GradientBlur); high enough that the small
// title and the status bar stay legible even where the blur can't run (API < 31, some GPUs), still fading downward.
private val SubtleEdge = MochiScrollEdge.of(MochiTopBarStyle.GradientBlur).copy(blur = 8.dp, fill = 0.9f, fillDark = 0.86f)
private val AppMaterials = MochiMaterials(scrollEdge = SubtleEdge)

/** Test build only (BuildConfig.DEMO_SEED): lets an emulator run compare top-bar styles. Null = the shipped style. */
val DebugEdgeStyle = androidx.compose.runtime.mutableStateOf<MochiTopBarStyle?>(null)

/** MochiIosTheme with the app's accent, SF type and the progressive top-bar blur. Solid bars, no liquid glass. */
@Composable
fun AppTheme(isDark: Boolean, content: @Composable () -> Unit) {
    val app = if (isDark) DarkColors else LightColors
    val palette: IosPalette = IosPalette.of(isDark).copy(tint = app.accent, indigo = app.accent)
    val scheme = iosColorScheme(isDark).copy(primary = app.accent, tertiary = app.accent)
    CompositionLocalProvider(
        LocalMochiLiquidThumbs provides true,
        LocalMochiControlPalette provides iosControlPalette(isDark),
        LocalIosPalette provides palette,
        LocalAppColors provides app,
    ) {
        MochiTheme(
            colors = scheme,
            textStyles = SfTextStyles,
            materials = DebugEdgeStyle.value?.let { MochiMaterials(scrollEdge = MochiScrollEdge.of(it)) } ?: AppMaterials,
            hapticSpec = MochiHapticSpec.Default,
            content = content,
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
        Subject.CHEMISTRY -> c.chemistry
        Subject.BOTANY -> c.botany
        Subject.ZOOLOGY -> c.zoology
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
