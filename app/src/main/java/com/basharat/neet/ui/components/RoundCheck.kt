package com.basharat.neet.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.ios.LocalIosPalette
import ui.feice.mochi.theme.MochiTheme

/**
 * The iOS Reminders round check: a hairline ring that fills with [color] from the centre while a white tick
 * draws itself in, with a small spring pop. Unticking empties it without the pop. Draw-phase only (the
 * animated values are read inside the Canvas), so ticking never recomposes the row. Snaps under reduce motion.
 */
@Composable
fun RoundCheck(
    checked: Boolean,
    modifier: Modifier = Modifier,
    color: Color = MochiTheme.colorScheme.primary,
    size: Dp = 22.dp,
) {
    val ring = LocalIosPalette.current.tertiaryLabel
    val reduce = mochiReduceMotion()
    val fill = animateFloatAsState(
        if (checked) 1f else 0f,
        if (reduce) snap() else spring(dampingRatio = 1f, stiffness = 520f),
        label = "checkFill",
    )
    val draw = animateFloatAsState(
        if (checked) 1f else 0f,
        if (reduce) snap() else spring(dampingRatio = 1f, stiffness = if (checked) 220f else 900f),
        label = "checkDraw",
    )
    val pop = remember { Animatable(1f) }
    LaunchedEffect(checked) {
        if (checked && !reduce && fill.value < 0.5f) {
            pop.snapTo(0.8f)
            pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
        }
    }
    val path = remember { Path() }
    val measure = remember { PathMeasure() }
    val segment = remember { Path() }
    Canvas(
        modifier
            .size(size)
            .graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
            },
    ) {
        val r = this.size.minDimension / 2f
        val c = Offset(r, r)
        val f = fill.value.coerceIn(0f, 1f)
        val strokeW = 1.5.dp.toPx()
        if (f < 1f) drawCircle(ring.copy(alpha = ring.alpha * (1f - f)), radius = r - strokeW / 2f, center = c, style = Stroke(strokeW))
        if (f > 0f) drawCircle(color.copy(alpha = color.alpha * minOf(1f, f * 1.6f)), radius = r * (0.55f + 0.45f * f), center = c)
        val d = draw.value.coerceIn(0f, 1f)
        if (d > 0.01f) {
            val w = this.size.width
            path.reset()
            path.moveTo(w * 0.29f, w * 0.52f)
            path.lineTo(w * 0.44f, w * 0.665f)
            path.lineTo(w * 0.72f, w * 0.36f)
            measure.setPath(path, false)
            segment.reset()
            measure.getSegment(0f, measure.length * d, segment, true)
            drawPath(segment, Color.White, style = Stroke(width = w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
