package com.basharat.neet.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.basharat.neet.R
import ui.feice.mochi.theme.MochiTextStyles
import ui.feice.mochi.theme.defaultTextStyles

/**
 * Apple's SF Pro, subset to Latin (res/font, about 0.85 MB for all 17 cuts). PERSONAL USE ONLY: the fonts come
 * from developer.apple.com/fonts and Apple's licence allows them only in mock-ups for Apple platforms, so this
 * build must never be published or shared. Like iOS: text under 20sp uses the Text cut, 20sp and up Display.
 */
object SF {
    val Text = FontFamily(
        Font(R.font.sf_text_light, FontWeight.Light),
        Font(R.font.sf_text_regular, FontWeight.Normal),
        Font(R.font.sf_text_medium, FontWeight.Medium),
        Font(R.font.sf_text_semibold, FontWeight.SemiBold),
        Font(R.font.sf_text_bold, FontWeight.Bold),
    )

    val Display = FontFamily(
        Font(R.font.sf_display_ultralight, FontWeight.ExtraLight),
        Font(R.font.sf_display_thin, FontWeight.Thin),
        Font(R.font.sf_display_light, FontWeight.Light),
        Font(R.font.sf_display_regular, FontWeight.Normal),
        Font(R.font.sf_display_medium, FontWeight.Medium),
        Font(R.font.sf_display_semibold, FontWeight.SemiBold),
        Font(R.font.sf_display_bold, FontWeight.Bold),
    )

    /** SF Pro Rounded: counters, small numbers. */
    val Rounded = FontFamily(
        Font(R.font.sf_rounded_light, FontWeight.Light),
        Font(R.font.sf_rounded_regular, FontWeight.Normal),
        Font(R.font.sf_rounded_medium, FontWeight.Medium),
        Font(R.font.sf_rounded_semibold, FontWeight.SemiBold),
        Font(R.font.sf_rounded_bold, FontWeight.Bold),
    )

    /** Tabular figures, so counters do not jiggle while they roll. */
    const val TabularNums = "tnum"
}

/**
 * Apple's tracking table for SF Pro (iOS text styles) as em, so it scales with the user's font size:
 * Text tightens as it grows, Display (20sp and up) opens slightly.
 */
internal fun appleTracking(sizeSp: Float): TextUnit {
    val pt = when {
        sizeSp >= 48f -> 0f
        sizeSp >= 34f -> 0.40f
        sizeSp >= 28f -> 0.38f
        sizeSp >= 22f -> 0.35f
        sizeSp >= 20f -> 0.38f
        sizeSp >= 17f -> -0.43f
        sizeSp >= 16f -> -0.31f
        sizeSp >= 15f -> -0.23f
        sizeSp >= 14f -> -0.15f
        sizeSp >= 13f -> -0.08f
        sizeSp >= 12f -> 0f
        sizeSp >= 11f -> 0.06f
        else -> 0.12f
    }
    return (pt / sizeSp).em
}

private fun TextStyle.sfBase(): TextStyle {
    val size = fontSize.value
    return copy(
        fontFamily = if (size >= 20f) SF.Display else SF.Text,
        letterSpacing = appleTracking(size),
        // Large font: break long words with a hyphen instead of splitting them anywhere.
        hyphens = Hyphens.Auto,
        lineBreak = LineBreak.Paragraph,
    )
}

/** Mochi's type ramp (iOS sizes, weights and line boxes) set in SF Pro. Passed to MochiTheme, so every Mochi part uses it. */
val SfTextStyles: MochiTextStyles by lazy(LazyThreadSafetyMode.PUBLICATION) { buildSf(0) }

private val sfCache = java.util.concurrent.ConcurrentHashMap<Int, MochiTextStyles>()

/** The SF ramp with every weight moved by [shift] (the "Font weight" setting: -100 lighter, +100 heavier). */
fun sfTextStyles(shift: Int): MochiTextStyles = if (shift == 0) SfTextStyles else sfCache.getOrPut(shift) { buildSf(shift) }

private fun TextStyle.shifted(shift: Int): TextStyle {
    if (shift == 0) return this
    val w = (fontWeight ?: FontWeight.Normal).weight
    return copy(fontWeight = FontWeight((w + shift).coerceIn(200, 800)))
}

private fun buildSf(shift: Int): MochiTextStyles {
    val d = defaultTextStyles()
    fun TextStyle.sf(): TextStyle = this.sfBase().shifted(shift)
    return MochiTextStyles(
        displayLarge = d.displayLarge.sf(),
        displayMedium = d.displayMedium.sf(),
        displaySmall = d.displaySmall.sf(),
        headlineLarge = d.headlineLarge.sf(),
        headlineMedium = d.headlineMedium.sf(),
        headlineSmall = d.headlineSmall.sf(),
        titleLarge = d.titleLarge.sf(),
        titleMedium = d.titleMedium.sf(),
        titleSmall = d.titleSmall.sf(),
        bodyLarge = d.bodyLarge.sf(),
        bodyMedium = d.bodyMedium.sf(),
        bodySmall = d.bodySmall.sf(),
        labelLarge = d.labelLarge.sf(),
        labelMedium = d.labelMedium.sf(),
        labelSmall = d.labelSmall.sf(),
        largeTitle = d.largeTitle.sf(),
        navTitle = d.navTitle.sf(),
        body = d.body.sf(),
        subhead = d.subhead.sf(),
        footnote = d.footnote.sf(),
    )
}

/** The app's own typographic accents, all SF. */
object AppType {
    /** A small SF Rounded counter ("3/5", "12 / 168"). */
    fun rounded(size: TextUnit, weight: FontWeight = FontWeight.Medium): TextStyle = TextStyle(
        fontFamily = SF.Rounded,
        fontWeight = weight,
        fontSize = size,
        lineHeight = (size.value * 1.25f).sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = SF.TabularNums,
    )

    /** Large thin / ultralight Display numerals. */
    fun numeral(size: TextUnit, weight: FontWeight = FontWeight.Thin): TextStyle = TextStyle(
        fontFamily = SF.Display,
        fontWeight = weight,
        fontSize = size,
        lineHeight = 1.05.em,
        letterSpacing = (-0.02).em,
        fontFeatureSettings = SF.TabularNums,
        textMotion = TextMotion.Animated,
    )
}
