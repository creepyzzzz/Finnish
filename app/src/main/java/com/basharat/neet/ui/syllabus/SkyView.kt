package com.basharat.neet.ui.syllabus

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basharat.neet.ui.theme.subjectColor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * "Pinch to the sky" (v0.31.0, creative moment #13). Pinch in on the Syllabus and the grid sinks back while the page
 * turns to night: every chapter lifts into the sky as a star, each subject a constellation joined in its study order.
 * Finished chapters burn bright with a halo of the subject colour, chapters in progress glow by how far along they
 * are, untouched ones are faint. Tap a constellation to go to that subject; pinch out, back, or tap the hint to
 * come down again.
 *
 * Driven by one value, [SkyState.p] (0 = the grid, 1 = the sky): fingers move it directly, release springs it to the
 * nearer end (past 35 % opens, past 65 % stays open). Also ··· > Night Sky. Effects > Syllabus > Pinch to the Sky.
 * Reduce Motion: the release snaps. The frame clock (twinkle) runs only while the sky shows.
 */
@Stable
class SkyState {
    internal val anim = Animatable(0f)
    val p: Float get() = anim.value
    var reduce = false
    var onOpened: () -> Unit = {}

    suspend fun settle(open: Boolean) {
        val target = if (open) 1f else 0f
        if (reduce) anim.snapTo(target) else anim.animateTo(target, spring(dampingRatio = 0.86f, stiffness = 140f))
    }
}

@Composable
fun rememberSkyState(): SkyState = remember { SkyState() }

/** The two-finger pinch that drives the sky; single-finger touches (scrolling, ticking) pass straight through. */
fun Modifier.skyPinch(sky: SkyState, scope: CoroutineScope, enabled: Boolean): Modifier = if (!enabled) this else pointerInput(sky) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var startDist = 0f
        var startP = sky.p
        var active = false
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            val pressed = e.changes.filter { it.pressed }
            if (pressed.isEmpty()) break
            if (pressed.size >= 2) {
                val a = pressed[0].position
                val b = pressed[1].position
                val d = sqrt((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y))
                if (startDist == 0f) { startDist = d; startP = sky.p }
                val scale = d / max(startDist, 1f)
                if (!active && (scale < 0.93f || scale > 1.07f)) active = true
                if (active) {
                    // Pinch in raises p, spread lowers it; about half the finger distance covers the whole way.
                    val next = (startP + (1f - scale) / 0.5f).coerceIn(0f, 1f)
                    scope.launch { sky.anim.snapTo(next) }
                    e.changes.forEach { it.consume() }
                }
            } else if (active) {
                e.changes.forEach { it.consume() }
            }
        }
        if (active) {
            val wasOpen = startP > 0.5f
            val open = if (wasOpen) sky.p > 0.65f else sky.p > 0.35f
            scope.launch {
                sky.settle(open)
                if (open && !wasOpen) sky.onOpened()
            }
        }
    }
}

/** One subject's progress, for the sky. */
class SkySubject(val subject: com.basharat.neet.data.Subject, val percents: FloatArray, val done: Int)

@Composable
fun SkyOverlay(
    sky: SkyState,
    subjects: List<SkySubject>,
    top: Dp,
    bottom: Dp,
    onPick: (Int) -> Unit,
) {
    val p = sky.p
    if (p <= 0.001f) return
    val scope = rememberCoroutineScope()
    BackHandler(enabled = p > 0.5f) { scope.launch { sky.settle(false) } }
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(sky) {
        while (true) {
            snapshotFlow { sky.p > 0.001f }.first { it }
            var prev = 0L
            while (sky.p > 0.001f) {
                withFrameNanos { now ->
                    if (prev != 0L) time = (time + (now - prev) / 1e9f) % 3600f
                    prev = now
                }
            }
        }
    }
    val measurer = rememberTextMeasurer()
    val colors = subjects.map { subjectColor(it.subject) }
    val layout = remember(subjects.map { it.percents.size }) { SkyLayout(subjects.map { it.percents.size }) }
    val dust = remember { Dust() }
    val describe = remember(subjects) {
        "Night sky. " + subjects.joinToString(". ") { "${it.subject.title}, ${it.done} of ${it.percents.size} chapters done" } +
            ". Tap a subject to open it."
    }
    Canvas(
        Modifier
            .fillMaxSize()
            .semantics { contentDescription = describe }
            .pointerInput(subjects.size) {
                detectTapGestures { pos ->
                    if (sky.p < 0.9f) return@detectTapGestures
                    val cell = layout.cellAt(pos, size.width.toFloat(), size.height.toFloat(), top.toPx(), bottom.toPx())
                    scope.launch {
                        if (cell >= 0) onPick(cell)
                        sky.settle(false)
                    }
                }
            },
    ) {
        val w = size.width
        val h = size.height
        val topPx = top.toPx()
        val bottomPx = bottom.toPx()
        val ease = p * p * (3f - 2f * p)
        // Night, deepening with p.
        drawRect(Brush.verticalGradient(listOf(Color(0xFF040A1C), Color(0xFF0B1836), Color(0xFF14254A))), alpha = ease)
        dust.draw(this, time, ease)
        val labelAlpha = ((p - 0.6f) / 0.4f).coerceIn(0f, 1f)
        subjects.forEachIndexed { si, s ->
            val cell = layout.cell(si, w, h, topPx, bottomPx)
            val stars = layout.stars(si, cell)
            val color = colors[si]
            val n = stars.size
            // Lines in study order, drawn in once the stars have landed.
            val lineP = ((p - 0.55f) / 0.45f).coerceIn(0f, 1f)
            if (lineP > 0f && n > 1) {
                val segs = (n - 1) * lineP
                for (k in 0 until n - 1) {
                    val part = (segs - k).coerceIn(0f, 1f)
                    if (part <= 0f) break
                    val a = stars[k]
                    val b = stars[k + 1]
                    val bothLit = s.percents[k] > 0f && s.percents[k + 1] > 0f
                    drawLine(
                        lerp(Color.White, color, 0.5f),
                        a,
                        Offset(a.x + (b.x - a.x) * part, a.y + (b.y - a.y) * part),
                        strokeWidth = 0.8.dp.toPx(),
                        cap = StrokeCap.Round,
                        alpha = (if (bothLit) 0.45f else 0.16f) * lineP,
                    )
                }
            }
            for (i in 0 until n) {
                // Each star lifts from below into place, in study order.
                val local = ((p - 0.08f - 0.35f * i / max(1, n)) / 0.5f).coerceIn(0f, 1f)
                if (local <= 0f) continue
                val lift = 1f - (1f - local) * (1f - local) * (1f - local)
                val target = stars[i]
                val pos = Offset(target.x, target.y + (1f - lift) * (h - target.y + 40.dp.toPx()) * 0.6f)
                val pc = s.percents[i]
                val tw = 0.82f + 0.18f * sin(time * (1.3f + (i % 5) * 0.37f) + i * 1.7f + si)
                val bright = (0.16f + 0.84f * pc) * tw * local
                val r = (1.1f + 2.0f * pc).dp.toPx()
                if (pc >= 1f) {
                    drawCircle(
                        Brush.radialGradient(listOf(color.copy(alpha = 0.55f * bright), Color.Transparent), pos, r * 4.5f),
                        r * 4.5f,
                        pos,
                    )
                }
                drawCircle(lerp(Color.White, color, if (pc >= 1f) 0.25f else 0.1f), r, pos, alpha = bright.coerceIn(0f, 1f))
            }
            if (labelAlpha > 0f) {
                val name = measurer.measure(s.subject.title, TextStyle(color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold))
                val count = measurer.measure("${s.done}/${s.percents.size}", TextStyle(color = color, fontSize = 12.sp))
                val y = cell.bottom - name.size.height - count.size.height - 2.dp.toPx()
                drawText(name, topLeft = Offset(cell.center.x - name.size.width / 2f, y), alpha = labelAlpha * 0.92f)
                drawText(count, topLeft = Offset(cell.center.x - count.size.width / 2f, y + name.size.height), alpha = labelAlpha * 0.9f)
            }
        }
        if (labelAlpha > 0f) {
            val hint = measurer.measure("Tap a subject · pinch out to come down", TextStyle(color = Color.White, fontSize = 12.sp))
            drawText(hint, topLeft = Offset((w - hint.size.width) / 2f, topPx + 6.dp.toPx()), alpha = labelAlpha * 0.55f)
        }
    }
}

/** Where each subject's constellation sits (2 x 3 cells) and its stars inside the cell, stable per chapter count. */
private class SkyLayout(private val counts: List<Int>) {
    private val shapes: List<Array<Offset>> = counts.mapIndexed { si, n -> shape(si, n) }

    fun cell(i: Int, w: Float, h: Float, top: Float, bottom: Float): Rect {
        val cols = 2
        val rows = (counts.size + 1) / 2
        val areaTop = top + 28f * densityGuess(w)
        val cw = w / cols
        val ch = (h - areaTop - bottom) / max(1, rows)
        val c = i % cols
        val r = i / cols
        return Rect(c * cw, areaTop + r * ch, (c + 1) * cw, areaTop + (r + 1) * ch)
    }

    fun cellAt(pos: Offset, w: Float, h: Float, top: Float, bottom: Float): Int {
        for (i in counts.indices) if (cell(i, w, h, top, bottom).contains(pos)) return i
        return -1
    }

    /** Stars in screen coordinates for subject [si] inside [cell] (room left at the bottom for the label). */
    fun stars(si: Int, cell: Rect): Array<Offset> {
        val s = shapes[si]
        val padX = cell.width * 0.14f
        val padTop = cell.height * 0.1f
        val labelRoom = min(cell.height * 0.28f, 44f * densityGuess(cell.width * 2f))
        val bw = cell.width - padX * 2f
        val bh = cell.height - padTop - labelRoom
        return Array(s.size) { k -> Offset(cell.left + padX + s[k].x * bw, cell.top + padTop + s[k].y * bh) }
    }

    // ~ px per dp from the width (a phone is ~360-420 dp wide); only used for small offsets.
    private fun densityGuess(w: Float): Float = (w / 392f).coerceIn(1.5f, 4f)

    /** A wandering chain of [n] stars, normalised to 0..1 both ways (seeded per subject, so it never changes). */
    private fun shape(si: Int, n: Int): Array<Offset> {
        if (n <= 0) return emptyArray()
        val rnd = Random(si * 7919 + n * 31 + 5)
        val xs = FloatArray(n)
        val ys = FloatArray(n)
        var x = 0f
        var y = 0f
        var a = rnd.nextFloat() * 2f * PI.toFloat()
        for (k in 0 until n) {
            xs[k] = x; ys[k] = y
            a += (rnd.nextFloat() - 0.5f) * 1.9f
            val step = 0.7f + rnd.nextFloat() * 0.6f
            x += cos(a) * step
            y += sin(a) * step * 0.8f
            // Keep the chain compact: steer back towards the middle when it strays.
            val d = sqrt(x * x + y * y)
            if (d > 2.6f) a = kotlin.math.atan2(-y, -x) + (rnd.nextFloat() - 0.5f) * 0.8f
        }
        var minX = xs.min(); var maxX = xs.max(); var minY = ys.min(); var maxY = ys.max()
        if (maxX - minX < 1e-3f) { minX -= 0.5f; maxX += 0.5f }
        if (maxY - minY < 1e-3f) { minY -= 0.5f; maxY += 0.5f }
        return Array(n) { k -> Offset((xs[k] - minX) / (maxX - minX), (ys[k] - minY) / (maxY - minY)) }
    }
}

/** Faint background stars. */
private class Dust {
    private val rnd = Random(11)
    private val x = FloatArray(110) { rnd.nextFloat() }
    private val y = FloatArray(110) { rnd.nextFloat() }
    private val r = FloatArray(110) { 0.4f + rnd.nextFloat() * 0.8f }
    private val ph = FloatArray(110) { rnd.nextFloat() * 6.28f }

    fun draw(scope: androidx.compose.ui.graphics.drawscope.DrawScope, time: Float, alpha: Float) = with(scope) {
        for (i in x.indices) {
            val tw = 0.5f + 0.5f * sin(time * (0.8f + (i % 7) * 0.21f) + ph[i])
            drawCircle(Color.White, r[i].dp.toPx(), Offset(x[i] * size.width, y[i] * size.height), alpha = alpha * (0.12f + 0.28f * tw))
        }
    }
}
