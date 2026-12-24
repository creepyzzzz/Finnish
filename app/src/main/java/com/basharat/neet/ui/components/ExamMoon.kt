package com.basharat.neet.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import ui.feice.mochi.theme.MochiTheme

/**
 * "The exam moon" (v0.30.0, creative moment #11). A small moon in Today's bar that moves through real-looking phases,
 * timed so that it is full on the exam day (Settings > Effects > Exam). Each lunar month before the exam ends on a full
 * moon, so the count of full moons left is a calm countdown; tapping it says the days and moons left.
 *
 * Phase: lit fraction p = 1 - ((days left) mod 29.53) / 29.53 (1 = full on the exam day and every 29.53 days before
 * it, ~0 the day after each). Waxing light on the right, the terminator an ellipse. Hidden after the exam day.
 */
object ExamMoonMath {
    const val Lunation = 29.530588

    fun daysLeft(exam: Long, today: LocalDate = LocalDate.now()): Long = exam - today.toEpochDay()

    /** Lit fraction 0..1 (1 = full). */
    fun lit(daysLeft: Long): Float {
        if (daysLeft <= 0) return 1f
        val r = daysLeft % Lunation
        return (1.0 - r / Lunation).toFloat().coerceIn(0f, 1f)
    }

    /** Full moons from today up to and including the exam day's. */
    fun fullMoonsLeft(daysLeft: Long): Int = if (daysLeft <= 0) 1 else ceil(daysLeft / Lunation).toInt().coerceAtLeast(1)

    private val Long = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault())

    fun toastTitle(daysLeft: Long): String = when {
        daysLeft == 0L -> "Today's the day"
        daysLeft == 1L -> "Your exam is tomorrow"
        else -> "$daysLeft days to your exam"
    }

    fun toastSubtitle(exam: Long, daysLeft: Long): String {
        val date = LocalDate.ofEpochDay(exam).format(Long)
        if (daysLeft == 0L) return "Full moon. You've got this."
        val moons = fullMoonsLeft(daysLeft)
        return if (moons <= 1) "$date · the moon is full that night" else "$date · $moons full moons to go"
    }
}

@Composable
fun ExamMoon(exam: Long, onTap: (title: String, subtitle: String) -> Unit, modifier: Modifier = Modifier) {
    val today = LocalDate.now()
    val left = ExamMoonMath.daysLeft(exam, today)
    if (left < 0) return
    val lit = ExamMoonMath.lit(left)
    val dark = MochiTheme.colorScheme.isDark
    val shadow = if (dark) Color(0x33FFFFFF) else Color(0x1F000000)
    val title = ExamMoonMath.toastTitle(left)
    val subtitle = ExamMoonMath.toastSubtitle(exam, left)
    Box(
        modifier
            .size(44.dp)
            .semantics { contentDescription = "$title. $subtitle" }
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { onTap(title, subtitle) },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(20.dp)) {
            val r = size.minDimension / 2f
            val c = Offset(size.width / 2f, size.height / 2f)
            // Glow, stronger as it fills (a full moon on the exam day glows most).
            drawCircle(
                Brush.radialGradient(listOf(Color(0xFFFFF1C9).copy(alpha = 0.45f * lit * lit), Color.Transparent), c, r * 1.9f),
                r * 1.9f,
                c,
            )
            drawCircle(shadow, r, c)
            val disc = Path().apply { addOval(Rect(c, r)) }
            // Right half (waxing light) and the terminator ellipse.
            val half = Path().apply { addArc(Rect(c, r), -90f, 180f); close() }
            val ew = r * abs(1f - 2f * lit)
            val ellipse = Path().apply { addOval(Rect(c.x - ew, c.y - r, c.x + ew, c.y + r)) }
            val litPath = Path()
            if (lit < 0.5f) litPath.op(half, ellipse, PathOperation.Difference) else litPath.op(half, ellipse, PathOperation.Union)
            val clipped = Path().apply { op(litPath, disc, PathOperation.Intersect) }
            drawPath(clipped, Brush.linearGradient(listOf(Color(0xFFFFF6DE), Color(0xFFF1DFAE)), Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r)))
            // Two faint maria so it reads as the moon, only where it is lit.
            if (lit > 0.35f) {
                clipPath(clipped) {
                    drawCircle(Color(0x22806A3A), r * 0.22f, Offset(c.x + r * 0.28f, c.y - r * 0.2f))
                    drawCircle(Color(0x1A806A3A), r * 0.16f, Offset(c.x + r * 0.05f, c.y + r * 0.35f))
                }
            }
        }
    }
}
