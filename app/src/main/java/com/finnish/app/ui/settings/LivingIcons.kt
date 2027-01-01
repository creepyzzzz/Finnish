package com.finnish.app.ui.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ui.feice.mochi.shape.MochiRoundedRectangle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * v0.49.0 Living Icons: each Effects row's tile is a tiny live miniature of its effect (round-3 idea #7).
 *
 * Performance contract (Tariq reported hangs before): ONE Animatable per tile, read ONLY inside the draw lambda, so a
 * frame redraws the 28 dp tile and never recomposes; no graphicsLayer / offscreen layer, no clipPath (HWUI clip masks are slow; shapes are cut with Path.op); no infinite clock (a tile
 * plays one ~1.1 s run and then rests on its last frame, which costs nothing). A run starts when the row is at least
 * 90 % on screen for the first time (Modifier.onVisibilityChanged), on a tap on the tile, and when its switch is
 * turned on; a tile that leaves the screen stops at once. Off = the tile fades to grey and freezes on its rest frame.
 * Reduce Motion = rest frames only. Every kind's rest frame is its p = 1 frame.
 */
enum class LivingKind {
    TickBadge, InkStrike, Melody, BadgesTravel, FishLeap, WidgetTicks, PaperPlane, InkTheme, DayTurn, ExamMoon,
    Confetti, FishInBar, Koi, FishSwitch, InkFades, Celebrate, Living, Nap,
}

private class LivingHolder {
    var on = true
    var reduce = false
    var seen = false
}

private const val PLAY = 1
private const val STOP = 0
private const val RUN_MS = 1100

@Composable
fun LivingTile(kind: LivingKind, color: Color, grey: Color, on: Boolean, reduceMotion: Boolean, size: Dp) {
    val t = remember { Animatable(1f) }
    val onA = remember { Animatable(if (on) 1f else 0f) }
    val h = remember { LivingHolder() }
    val cmds = remember { Channel<Int>(Channel.CONFLATED) }
    SideEffect {
        h.on = on
        h.reduce = reduceMotion
    }
    LaunchedEffect(Unit) {
        var job: Job? = null
        for (c in cmds) {
            job?.cancel()
            if (c == PLAY && h.on && !h.reduce) {
                job = launch {
                    t.snapTo(0f)
                    t.animateTo(1f, tween(RUN_MS, easing = LinearEasing))
                }
            } else {
                t.snapTo(1f)
            }
        }
    }
    val first = remember { booleanArrayOf(true) }
    LaunchedEffect(on, reduceMotion) {
        if (first[0]) {
            first[0] = false
            onA.snapTo(if (on) 1f else 0f)
            return@LaunchedEffect
        }
        if (reduceMotion) {
            onA.snapTo(if (on) 1f else 0f)
            cmds.trySend(STOP)
        } else if (on) {
            cmds.trySend(PLAY)
            onA.animateTo(1f, tween(260))
        } else {
            cmds.trySend(STOP)
            onA.animateTo(0f, tween(360))
        }
    }
    val shape = remember(size) { MochiRoundedRectangle(size * 0.2237f) }
    Box(
        Modifier
            .size(size)
            .onVisibilityChanged(minDurationMs = 120, minFractionVisible = 0.9f) { visible ->
                if (visible) {
                    if (!h.seen) {
                        h.seen = true
                        cmds.trySend(PLAY)
                    }
                } else {
                    cmds.trySend(STOP)
                }
            }
            .pointerInput(Unit) { detectTapGestures { cmds.trySend(PLAY) } }
            .drawWithCache {
                val outline = shape.createOutline(this.size, layoutDirection, this)
                val tilePath = Path().apply { addOutline(outline) }
                val u = this.size.minDimension * (19f / 28f) / 24f
                val ox = (this.size.width - 24f * u) / 2f
                val oy = (this.size.height - 24f * u) / 2f
                val pen = Pen()
                onDrawBehind {
                    val f = onA.value
                    val tile = lerp(grey, color, f)
                    drawPath(tilePath, tile)
                    // Rect clip only (cheap); the 24-unit glyph box sits inside the tile's rounded corners.
                    withTransform({
                        translate(ox, oy)
                        scale(u, u, Offset.Zero)
                        clipRect(0f, 0f, 24f, 24f)
                    }) {
                        pen.tile = tile
                        pen.drawKind(this, kind, t.value)
                    }
                }
            },
    )
}

// ---- drawing (24 x 24 unit space, white on the tile) -------------------------------------------------------------

private val W = Color.White

private fun seg(p: Float, a: Float, b: Float) = ((p - a) / (b - a)).coerceIn(0f, 1f)
private fun out3(x: Float) = 1f - (1f - x) * (1f - x) * (1f - x)
private fun inOut(x: Float) = if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).let { it * it * it } / 2f
private fun outBack(x: Float): Float { val c1 = 1.70158f; val c3 = c1 + 1f; val y = x - 1f; return 1f + c3 * y * y * y + c1 * y * y }
private fun hump(x: Float) = sin(PI.toFloat() * x.coerceIn(0f, 1f))
private fun mix(a: Float, b: Float, x: Float) = a + (b - a) * x

private class Pen {
    val path = Path()
    val path2 = Path()
    val path3 = Path()
    var tile: Color = Color.Gray

    fun drawKind(d: DrawScope, k: LivingKind, p: Float) = with(d) {
        when (k) {
            LivingKind.TickBadge -> tickBadge(p)
            LivingKind.InkStrike -> inkStrike(p)
            LivingKind.Melody -> melody(p)
            LivingKind.BadgesTravel -> badgesTravel(p)
            LivingKind.FishLeap -> fishLeap(p)
            LivingKind.WidgetTicks -> widgetTicks(p)
            LivingKind.PaperPlane -> paperPlane(p)
            LivingKind.InkTheme -> inkTheme(p)
            LivingKind.DayTurn -> dayTurn(p)
            LivingKind.ExamMoon -> examMoon(p)
            LivingKind.Confetti -> confetti(p)
            LivingKind.FishInBar -> fishInBar(p)
            LivingKind.Koi -> koi(p)
            LivingKind.FishSwitch -> fishSwitch(p)
            LivingKind.InkFades -> inkFades(p)
            LivingKind.Celebrate -> celebrate(p)
            LivingKind.Living -> living(p)
            LivingKind.Nap -> nap(p)
        }
    }

    private fun stroke(w: Float) = Stroke(width = w, cap = StrokeCap.Round, join = StrokeJoin.Round)

    /** Mochi's 7-sided cookie; m = 0 circle, 1 cookie. */
    private fun cookie(path: Path, cx: Float, cy: Float, r: Float, m: Float, rot: Float) {
        path.reset()
        val n = 70
        for (i in 0..n) {
            val th = (i.toFloat() / n) * 2f * PI.toFloat()
            val rr = r * (1f + m * 0.085f * cos(7f * (th + rot)))
            val x = cx + rr * cos(th)
            val y = cy + rr * sin(th)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }

    /** A check mark from (a) through (b) to (c), drawn to [k] of its length. */
    private fun DrawScope.check(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, k: Float, color: Color, w: Float) {
        if (k <= 0f) return
        val l1 = dist(ax, ay, bx, by)
        val l2 = dist(bx, by, cx, cy)
        val len = (l1 + l2) * k
        path3.reset()
        path3.moveTo(ax, ay)
        if (len <= l1) {
            val f = len / l1
            path3.lineTo(mix(ax, bx, f), mix(ay, by, f))
        } else {
            path3.lineTo(bx, by)
            val f = (len - l1) / l2
            path3.lineTo(mix(bx, cx, f), mix(by, cy, f))
        }
        drawPath(path3, color, style = stroke(w))
    }

    private fun dist(ax: Float, ay: Float, bx: Float, by: Float) = sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay))

    /** A little fish facing +x, centred on (0,0), [len] long; [wag] swings the tail; eye in the tile colour. */
    private fun DrawScope.fish(cx: Float, cy: Float, len: Float, angleDeg: Float, wag: Float, alpha: Float = 1f, fat: Float = 1f, asleep: Float = 0f) {
        if (alpha <= 0f) return
        val L = len
        val path = path2
        path.reset()
        path.moveTo(0.5f * L, 0f)
        path.cubicTo(0.32f * L, -0.25f * L * fat, -0.18f * L, -0.22f * L * fat, -0.3f * L, 0f + wag * 0.1f * L)
        path.cubicTo(-0.18f * L, 0.22f * L * fat, 0.32f * L, 0.25f * L * fat, 0.5f * L, 0f)
        path.close()
        // tail
        path.moveTo(-0.24f * L, wag * 0.08f * L)
        path.lineTo(-0.54f * L, -0.22f * L + wag * 0.22f * L)
        path.quadraticTo(-0.46f * L, wag * 0.2f * L, -0.54f * L, 0.22f * L + wag * 0.22f * L)
        path.close()
        withTransform({
            translate(cx, cy)
            rotate(angleDeg, Offset.Zero)
        }) {
            drawPath(path, W.copy(alpha = alpha))
            if (asleep < 1f) drawCircle(tile.copy(alpha = alpha * (1f - asleep)), radius = 0.055f * L * (1f - asleep), center = Offset(0.27f * L, -0.05f * L))
            if (asleep > 0f) {
                // v0.50.0: a closed eye, a soft arc.
                path3.reset()
                path3.moveTo(0.2f * L, -0.065f * L)
                path3.quadraticTo(0.27f * L, 0.005f * L, 0.34f * L, -0.065f * L)
                drawPath(path3, tile.copy(alpha = alpha * asleep), style = stroke(0.055f * L))
            }
        }
    }

    private fun sparkle(path: Path, cx: Float, cy: Float, r: Float) {
        path.reset()
        path.moveTo(cx, cy - r)
        path.quadraticTo(cx, cy, cx + r, cy)
        path.quadraticTo(cx, cy, cx, cy + r)
        path.quadraticTo(cx, cy, cx - r, cy)
        path.quadraticTo(cx, cy, cx, cy - r)
        path.close()
    }

    // 1. Tick Badges: the circle becomes the cookie, lifts and turns while the tick draws, presses back, one shine.
    private fun DrawScope.tickBadge(p: Float) {
        val m = out3(seg(p, 0.05f, 0.35f))
        val lift = hump(seg(p, 0.25f, 0.85f)) * 0.14f
        val press = hump(seg(p, 0.78f, 0.95f)) * 0.05f
        val rot = (1f - out3(seg(p, 0.25f, 0.8f))) * -0.5f * m
        val s = 1f + lift - press
        withTransform({ scale(s, s, Offset(12f, 12f)) }) {
            cookie(path, 12f, 12f, 8.6f, m, rot)
            if (m < 1f) drawPath(path, W, style = stroke(1.7f))
            drawPath(path, W.copy(alpha = m))
            check(8.2f, 12.3f, 10.9f, 15f, 16f, 9.2f, inOut(seg(p, 0.35f, 0.72f)), tile, 2f)
        }
        val sh = seg(p, 0.8f, 1f)
        if (sh > 0f && sh < 1f) drawCircle(W.copy(alpha = 0.7f * (1f - sh)), 9f + 2.6f * out3(sh), Offset(12f, 12f), style = stroke(1.1f))
    }

    private fun DrawScope.tapered(x0: Float, x1: Float, y: Float, k: Float, wide: Float) {
        if (k <= 0f) return
        val end = mix(x0, x1, k)
        val n = 24
        path.reset()
        // upper edge then lower edge back
        for (i in 0..n) {
            val x = mix(x0, end, i / n.toFloat())
            val u = (x - x0) / (x1 - x0)
            val w = wide * (0.35f + 0.65f * sin(PI.toFloat() * u.coerceIn(0.04f, 0.96f)))
            val yy = y + 0.55f * sin(x * 0.95f) - 0.6f * u
            if (i == 0) path.moveTo(x, yy - w / 2f) else path.lineTo(x, yy - w / 2f)
        }
        for (i in n downTo 0) {
            val x = mix(x0, end, i / n.toFloat())
            val u = (x - x0) / (x1 - x0)
            val w = wide * (0.35f + 0.65f * sin(PI.toFloat() * u.coerceIn(0.04f, 0.96f)))
            val yy = y + 0.55f * sin(x * 0.95f) - 0.6f * u
            path.lineTo(x, yy + w / 2f)
        }
        path.close()
        drawPath(path, W)
    }

    // 2. Ink Strike: three lines of text; a tapered, slightly wobbly ink stroke strikes the middle one.
    private fun DrawScope.inkStrike(p: Float) {
        val k = inOut(seg(p, 0.12f, 0.72f))
        drawLine(W.copy(alpha = 0.55f), Offset(4f, 6.5f), Offset(20f, 6.5f), 1.8f, StrokeCap.Round)
        drawLine(W.copy(alpha = mix(0.95f, 0.5f, k)), Offset(4f, 12f), Offset(18f, 12f), 1.8f, StrokeCap.Round)
        drawLine(W.copy(alpha = 0.55f), Offset(4f, 17.5f), Offset(13f, 17.5f), 1.8f, StrokeCap.Round)
        tapered(2.5f, 20f, 12.3f, k, 2.4f)
        if (k > 0f && k < 1f) {
            val x = mix(2.5f, 20f, k)
            drawCircle(W, 1.1f, Offset(x, 12.3f + 0.55f * sin(x * 0.95f) - 0.6f * k))
        }
    }

    private fun DrawScope.note(x: Float, y: Float, stemTop: Float, alpha: Float = 1f) {
        withTransform({ rotate(-22f, Offset(x, y)) }) {
            drawOval(W.copy(alpha = alpha), Offset(x - 2.3f, y - 1.6f), Size(4.6f, 3.2f))
        }
        drawLine(W.copy(alpha = alpha), Offset(x + 1.9f, y - 0.6f), Offset(x + 1.9f, stemTop), 1.5f, StrokeCap.Round)
    }

    // 3. Day Melody: a beamed pair of notes hops one after the other; a little note rises off the top and fades.
    private fun DrawScope.melody(p: Float) {
        val a = hump(seg(p, 0.05f, 0.42f)) * 2.6f
        val b = hump(seg(p, 0.3f, 0.68f)) * 2.6f
        val x1 = 6.5f; val y1 = 17.5f - a
        val x2 = 15.5f; val y2 = 15.5f - b
        note(x1, y1, 6.5f - a)
        note(x2, y2, 4.5f - b)
        path.reset()
        path.moveTo(x1 + 1.9f, 6.5f - a)
        path.lineTo(x2 + 1.9f, 4.5f - b)
        path.lineTo(x2 + 1.9f, 7.2f - b)
        path.lineTo(x1 + 1.9f, 9.2f - a)
        path.close()
        drawPath(path, W)
        val r = seg(p, 0.55f, 1f)
        if (r > 0f && r < 1f) {
            val al = hump(r)
            drawCircle(W.copy(alpha = al * 0.9f), 1.2f, Offset(20.5f + 0.8f * sin(r * 7f), 14f - 9f * out3(r)))
        }
    }

    // 4. Badges Travel: three badges fly on arcs from the row into the page, one after another.
    private fun DrawScope.badgesTravel(p: Float) {
        drawRoundRect(W, Offset(4.5f, 2.5f), Size(15f, 12f), CornerRadius(2.4f), style = stroke(1.6f))
        for (i in 0..2) {
            val fx = 7f + 5f * i
            val tx = 8.5f + 3.5f * i
            drawCircle(W.copy(alpha = 0.4f), 1.9f, Offset(fx, 20f), style = stroke(1.1f))
            val k = inOut(seg(p, 0.08f + i * 0.14f, 0.55f + i * 0.14f))
            val x = mix(fx, tx, k)
            val y = mix(20f, 9.5f, k) - hump(k) * 4f
            drawCircle(W, mix(1.9f, 1.45f, k), Offset(x, y))
        }
        drawLine(W.copy(alpha = 0.55f), Offset(8f, 5.8f), Offset(14f, 5.8f), 1.3f, StrokeCap.Round)
    }

    // 5. Fish Leap: a little fish skips along the row of ticks, each dips and fills as it passes.
    private fun DrawScope.fishLeap(p: Float) {
        val q = inOut(seg(p, 0.02f, 0.92f))
        val fx = mix(1.5f, 21f, q)
        for (i in 0..2) {
            val cx = 6f + 6f * i
            val passed = seg(fx, cx - 1f, cx + 1.5f)
            val dip = hump(seg(fx, cx - 2.5f, cx + 3.5f)) * 1.4f
            drawCircle(W, 2.3f, Offset(cx, 18.5f + dip), style = stroke(1.5f))
            drawCircle(W.copy(alpha = passed), 2.3f, Offset(cx, 18.5f + dip))
        }
        val ph = (fx - 3f) / 6f
        val hy = abs(sin(PI.toFloat() * ph))
        val y = 13f - hy * 5f
        val slope = cos(PI.toFloat() * ph) * (if (sin(PI.toFloat() * ph) >= 0f) 1f else -1f)
        fish(fx, y, 8f, -slope * 32f, sin(p * 30f) * 0.6f)
    }

    // 6. Widget Ticks: on the widget, the second row's circle turns into the badge and draws its tick.
    private fun DrawScope.widgetTicks(p: Float) {
        drawRoundRect(W, Offset(2.5f, 2.5f), Size(19f, 19f), CornerRadius(4.6f), style = stroke(1.6f))
        cookie(path, 8f, 9f, 2.7f, 1f, 0f)
        drawPath(path, W)
        check(6.8f, 9.1f, 7.7f, 10f, 9.4f, 8f, 1f, tile, 1.1f)
        drawLine(W.copy(alpha = 0.55f), Offset(12.5f, 9f), Offset(18f, 9f), 1.6f, StrokeCap.Round)
        val m = out3(seg(p, 0.15f, 0.5f))
        val s = 1f + hump(seg(p, 0.3f, 0.85f)) * 0.22f
        withTransform({ scale(s, s, Offset(8f, 15.5f)) }) {
            cookie(path, 8f, 15.5f, 2.7f, m, (1f - m) * 0.4f)
            if (m < 1f) drawPath(path, W, style = stroke(1.3f))
            drawPath(path, W.copy(alpha = m))
            check(6.8f, 15.6f, 7.7f, 16.5f, 9.4f, 14.5f, inOut(seg(p, 0.45f, 0.8f)), tile, 1.1f)
        }
        drawLine(W.copy(alpha = mix(0.95f, 0.55f, seg(p, 0.5f, 0.9f))), Offset(12.5f, 15.5f), Offset(17f, 15.5f), 1.6f, StrokeCap.Round)
    }

    // 7. Paper Plane: a sheet folds into a plane, arcs into the glass bin, lands crumpled; a fresh plane is ready.
    private fun DrawScope.paperPlane(p: Float) {
        // bin (glass)
        path.reset()
        path.moveTo(15f, 14.5f); path.lineTo(22f, 14.5f); path.lineTo(21f, 21.5f); path.lineTo(16f, 21.5f); path.close()
        drawPath(path, W.copy(alpha = 0.22f))
        drawPath(path, W.copy(alpha = 0.85f), style = stroke(1.3f))
        // crumpled ball
        val drop = seg(p, 0.72f, 0.9f)
        if (drop > 0f) {
            val by = mix(12f, 19f, drop * drop) - hump(seg(p, 0.9f, 1f)) * 0.8f
            cookie(path2, 18.5f, by, 1.7f, 1f, 1.3f)
            drawPath(path2, W)
        }
        val fold = inOut(seg(p, 0.02f, 0.28f))
        val fly = seg(p, 0.3f, 0.74f)
        val ready = out3(seg(p, 0.86f, 1f))
        // the flying plane
        if (fly < 1f) {
            val q = inOut(fly)
            val mt = 1f - q
            val x = mt * mt * 7.5f + 2f * mt * q * 16f + q * q * 18.5f
            val y = mt * mt * 9f + 2f * mt * q * -1f + q * q * 15f
            val dx = 2f * mt * (16f - 7.5f) + 2f * q * (18.5f - 16f)
            val dy = 2f * mt * (-1f - 9f) + 2f * q * (15f - -1f)
            val ang = Math.toDegrees(kotlin.math.atan2(dy, dx).toDouble()).toFloat()
            val s = mix(1f, 0.35f, q * q)
            planeOrSheet(x, y, if (fly > 0f) ang else mix(0f, -12f, fold), s, fold, 1f)
        }
        if (ready > 0f) planeOrSheet(7.5f, 9f, -12f, ready, 1f, ready)
    }

    /** Sheet (f = 0) -> plane (f = 1), centred on (cx, cy). */
    private fun DrawScope.planeOrSheet(cx: Float, cy: Float, ang: Float, s: Float, f: Float, alpha: Float) {
        // corners TL, TR, BR, BL of a sheet -> W1, N, W2, notch of a dart
        val sx = floatArrayOf(-4f, 4f, 4f, -4f); val sy = floatArrayOf(-4.5f, -4.5f, 4.5f, 4.5f)
        val px = floatArrayOf(-5f, 6f, -5f, -2.2f); val py = floatArrayOf(-4.2f, 0f, 4.2f, 0f)
        path.reset()
        for (i in 0..3) {
            val x = mix(sx[i], px[i], f); val y = mix(sy[i], py[i], f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        withTransform({ translate(cx, cy); rotate(ang, Offset.Zero); scale(s, s, Offset.Zero) }) {
            drawPath(path, W.copy(alpha = alpha))
            if (f > 0.3f) drawLine(tile.copy(alpha = alpha * seg(f, 0.3f, 1f)), Offset(mix(-4f, -2.2f, f), 0f), Offset(mix(4f, 6f, f) - 1.2f, 0f), 0.9f, StrokeCap.Round)
            if (f < 0.9f) drawLine(tile.copy(alpha = alpha * (1f - f) * 0.6f), Offset(-2.5f, -1.5f), Offset(2.5f, -1.5f), 0.9f, StrokeCap.Round)
        }
    }

    // 8. Ink Theme Change: a blot of ink drops on the disc and spreads out from that spot with a wobbly edge.
    private fun DrawScope.inkTheme(p: Float) {
        path2.reset()
        path2.addOval(androidx.compose.ui.geometry.Rect(4f, 4f, 20f, 20f))
        val g = out3(seg(p, 0.06f, 0.88f))
        val cx = 16.5f; val cy = 9f
        val R = mix(1.3f, 9.5f, g)
        val calm = 1f - 0.6f * g
        path.reset()
        val n = 56
        for (i in 0..n) {
            val th = i / n.toFloat() * 2f * PI.toFloat()
            val wob = 1f + (0.13f * sin(5f * th + p * 5f) + 0.08f * sin(9f * th - p * 7f) + 0.05f * sin(13f * th + 1.3f)) * calm
            val x = cx + R * wob * cos(th); val y = cy + R * wob * sin(th)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        // the old look under it: a faint disc; the ink is the blob cut to the disc (Path.op, no clip mask)
        drawCircle(W.copy(alpha = 0.26f), 8f, Offset(12f, 12f))
        path3.reset(); path3.op(path, path2, PathOperation.Intersect)
        drawPath(path3, W)
        drawCircle(W, 8f, Offset(12f, 12f), style = stroke(1.6f))
        val d = seg(p, 0.55f, 0.9f)
        drawCircle(W.copy(alpha = d), 1.15f, Offset(21f, 3.6f))
        drawCircle(W.copy(alpha = 0.75f * d), 0.75f, Offset(18.6f, 2.4f))
    }

    // 9. Day Turns Over: the sun rises over the horizon and its rays open.
    private fun DrawScope.dayTurn(p: Float) {
        val r = out3(seg(p, 0.05f, 0.6f))
        val sy = mix(22.5f, 16.5f, r)
        clipRect(0f, 0f, 24f, 16.5f) { drawCircle(W, 4.8f, Offset(12f, sy)) }
        drawLine(W, Offset(2.5f, 17.8f), Offset(21.5f, 17.8f), 1.7f, StrokeCap.Round)
        drawLine(W.copy(alpha = 0.55f), Offset(7f, 21f), Offset(17f, 21f), 1.5f, StrokeCap.Round)
        val k = seg(p, 0.45f, 0.95f)
        for (i in 0..4) {
            val a = PI.toFloat() * (0.1f + 0.2f * i)
            val kk = outBack(seg(k, i * 0.08f, 0.6f + i * 0.08f))
            if (kk <= 0f) continue
            val r0 = 6.6f; val r1 = 6.6f + 2.6f * kk
            drawLine(W, Offset(12f - r0 * cos(a), 16.5f - r0 * sin(a)), Offset(12f - r1 * cos(a), 16.5f - r1 * sin(a)), 1.6f, StrokeCap.Round)
        }
    }

    // 10. Exam Moon: the crescent waxes to full, glows once, and wanes back.
    private fun DrawScope.examMoon(p: Float) {
        val wax = inOut(seg(p, 0.05f, 0.5f)) * (1f - inOut(seg(p, 0.72f, 1f)))
        val off = mix(5.2f, 17f, wax)
        path.reset(); path.addOval(androidx.compose.ui.geometry.Rect(4f, 4f, 20f, 20f))
        path2.reset(); path2.addOval(androidx.compose.ui.geometry.Rect(4f + off, 4f - off * 0.55f, 20f + off, 20f - off * 0.55f))
        path3.reset(); path3.op(path, path2, PathOperation.Difference)
        drawPath(path3, W)
        val gl = seg(p, 0.45f, 0.8f)
        if (gl > 0f && gl < 1f) drawCircle(W.copy(alpha = 0.6f * (1f - gl)), 8f + 3.5f * out3(gl), Offset(12f, 12f), style = stroke(1.2f))
        val tw = 0.55f + 0.45f * hump(seg(p, 0.2f, 0.6f))
        sparkle(path, 19.5f, 5f, 1.6f * tw); drawPath(path, W.copy(alpha = 0.85f))
    }

    // 11. Confetti: a pop, then pieces burst out with a little fall and spin, and settle as a burst.
    private fun DrawScope.confetti(p: Float) {
        val pop = seg(p, 0f, 0.22f)
        if (pop < 1f) drawCircle(W.copy(alpha = 1f - pop), 1.5f + 5f * pop, Offset(12f, 12f), style = stroke(1.2f))
        val k = outBack(seg(p, 0.05f, 0.75f))
        val fall = hump(seg(p, 0.3f, 1f)) * 1.8f
        for (i in 0 until 10) {
            val a = i / 10f * 2f * PI.toFloat() + 0.3f
            val rr = (if (i % 2 == 0) 8.2f else 5.8f) * k
            val x = 12f + rr * cos(a)
            val y = 12f + rr * sin(a) + fall * (0.6f + 0.4f * (i % 3))
            val spin = Math.toDegrees(a.toDouble()).toFloat() + (1f - seg(p, 0.05f, 1f)) * 540f * (if (i % 2 == 0) 1f else -1f)
            val al = if (i % 3 == 0) 0.75f else 1f
            if (i % 2 == 0) {
                withTransform({ rotate(spin, Offset(x, y)) }) { drawRoundRect(W.copy(alpha = al), Offset(x - 1.9f, y - 0.95f), Size(3.8f, 1.9f), CornerRadius(0.6f)) }
            } else {
                drawCircle(W.copy(alpha = al), 1.3f, Offset(x, y))
            }
        }
    }

    // 12. Fish in Bar: a fish swims across the water in the bar; the surface rocks.
    private fun DrawScope.fishInBar(p: Float) {
        path2.reset()
        path2.addRoundRect(androidx.compose.ui.geometry.RoundRect(2f, 6.5f, 22f, 17.5f, CornerRadius(5.5f)))
        path.reset()
        path.moveTo(2f, 24f)
        for (i in 0..20) {
            val x = 2f + i
            path.lineTo(x, 10f + 0.7f * sin(x * 0.7f + p * 9f))
        }
        path.lineTo(22f, 24f); path.close()
        path3.reset(); path3.op(path, path2, PathOperation.Intersect)
        drawPath(path3, W.copy(alpha = 0.3f))
        val q = inOut(seg(p, 0f, 1f))
        clipRect(3f, 7f, 21f, 17f) {
            fish(mix(2.5f, 14f, q), 12.8f + 0.5f * sin(p * 8f), 9f, -6f * cos(p * 8f), sin(p * 34f) * 0.7f)
        }
        drawPath(path2, W, style = stroke(1.6f))
    }

    // 13. A Koi per Chapter: the koi swims a lazy curve; an egg beside it hatches a second little koi.
    private fun DrawScope.koi(p: Float) {
        val a = p * 2f * PI.toFloat()
        val kx = 10f + 2f * sin(a); val ky = 9.5f + 1.2f * sin(2f * a)
        fish(kx, ky, 15.5f, 8f * cos(a) - 8f, sin(p * 26f) * 0.8f)
        // spots
        val h = out3(seg(p, 0.45f, 0.9f))
        if (h < 1f) drawCircle(W.copy(alpha = 1f - h), 1.7f * (1f + hump(seg(p, 0.3f, 0.5f)) * 0.3f), Offset(16.5f, 18f))
        if (h > 0f) fish(mix(17f, 15f, h), 18.2f, 8.5f * h, 190f, sin(p * 40f) * 0.8f, alpha = h)
    }

    // 14. Fish Switch: one fish swims out, the next one swims in, the water sloshes to its new level.
    private fun DrawScope.fishSwitch(p: Float) {
        val lvl = mix(14f, 10.5f, inOut(seg(p, 0.35f, 0.75f)))
        val slosh = sin(seg(p, 0.35f, 1f) * 3f * PI.toFloat()) * (1f - seg(p, 0.35f, 1f)) * 1.8f
        path.reset()
        path.moveTo(0f, 24f)
        for (i in 0..24) path.lineTo(i.toFloat(), lvl + slosh * (i - 12f) / 12f + 0.4f * sin(i * 0.8f + p * 8f))
        path.lineTo(24f, 24f); path.close()
        drawPath(path, W.copy(alpha = 0.3f))
        val outK = inOut(seg(p, 0f, 0.45f))
        fish(mix(12f, 30f, outK), 17f, 10f, 0f, sin(p * 36f) * 0.7f, alpha = 1f - seg(p, 0.35f, 0.45f))
        val inK = out3(seg(p, 0.3f, 0.85f))
        fish(mix(-7f, 12f, inK), mix(17f, 15.5f, inK), 11f, 0f, sin(p * 30f + 1f) * 0.7f, fat = 1.25f)
    }

    // 15. Ink Fades: the lines fade, then a pen passes and brings the ink back.
    private fun DrawScope.inkFades(p: Float) {
        val ys = floatArrayOf(6.5f, 12f, 17.5f); val xe = floatArrayOf(20f, 17f, 13f)
        val pen = inOut(seg(p, 0.45f, 0.92f))
        val penX = mix(3f, 21f, pen)
        for (i in 0..2) {
            val fade = 1f - 0.75f * out3(seg(p, 0.02f + i * 0.06f, 0.35f + i * 0.06f))
            val faded = if (p >= 0.92f) 1f else fade
            drawLine(W.copy(alpha = faded), Offset(4f, ys[i]), Offset(xe[i], ys[i]), 1.9f, StrokeCap.Round)
            if (pen > 0f && p < 0.92f) {
                val x = minOf(penX, xe[i])
                if (x > 4f) drawLine(W, Offset(4f, ys[i]), Offset(x, ys[i]), 1.9f, StrokeCap.Round)
            }
        }
        if (pen > 0f && pen < 1f) {
            val al = hump(pen)
            drawLine(W.copy(alpha = al), Offset(penX, 19.5f), Offset(penX + 3f, 14.5f), 1.6f, StrokeCap.Round)
        }
    }

    // 16. Celebrate: the bar fills to 100 % and sparkles pop above it.
    private fun DrawScope.celebrate(p: Float) {
        val f = inOut(seg(p, 0.02f, 0.45f))
        drawRoundRect(W, Offset(3f, 14.5f), Size(18f, 5.5f), CornerRadius(2.75f), style = stroke(1.5f))
        drawRoundRect(W, Offset(3f, 14.5f), Size(mix(6f, 18f, f), 5.5f), CornerRadius(2.75f))
        val xs = floatArrayOf(7f, 13f, 18.5f); val ys = floatArrayOf(8f, 4.5f, 8.5f); val rs = floatArrayOf(2.6f, 3.4f, 2.2f)
        for (i in 0..2) {
            val k = outBack(seg(p, 0.42f + i * 0.1f, 0.72f + i * 0.1f))
            if (k <= 0f) continue
            sparkle(path, xs[i], ys[i], rs[i] * k)
            drawPath(path, W)
        }
    }

    // 17. Living Icons: three sparkles twinkle in turn.
    private fun DrawScope.living(p: Float) {
        val xs = floatArrayOf(10f, 17.5f, 17f); val ys = floatArrayOf(13f, 6f, 18f); val rs = floatArrayOf(7f, 3.4f, 2.4f)
        for (i in 0..2) {
            val k = hump(seg(p, i * 0.2f, 0.45f + i * 0.2f))
            withTransform({ rotate(k * 25f, Offset(xs[i], ys[i])) }) {
                sparkle(path, xs[i], ys[i], rs[i] * (1f - 0.35f * k))
                drawPath(path, W)
            }
        }
    }

    // 18. Sleeping Tickfish: the fish dozes and breathes; a bubble rises and a little "z" floats up.
    private fun DrawScope.nap(p: Float) {
        val br = sin(p * 2f * PI.toFloat())
        val fy = 15.2f + 0.45f * br
        // eyes: a peek open in the middle, closed again at rest
        val peek = hump(seg(p, 0.42f, 0.66f))
        fish(10.8f, fy, 15.5f * (1f + 0.02f * br), -8f, 0.25f * sin(p * 6f * PI.toFloat()) * peek + 0.08f * br, asleep = 1f - peek)
        // small bubbles from the mouth
        for (i in 0..1) {
            val q = seg(p, 0.02f + i * 0.2f, 0.55f + i * 0.2f)
            if (q <= 0f || q >= 1f) continue
            val a = hump(q)
            drawCircle(W.copy(alpha = a), 0.9f + 0.5f * q, Offset(18.6f + 0.9f * sin(q * 5f + i), mix(13.2f, 5.5f, out3(q))), style = stroke(0.75f))
        }
        // the z: grows in and floats to its rest spot top right
        val z = out3(seg(p, 0.3f, 0.95f))
        if (z > 0f) {
            val zs = 2.6f * (0.5f + 0.5f * outBack(seg(p, 0.3f, 0.8f)))
            val zx = mix(18.2f, 19.4f, z); val zy = mix(10.5f, 6.2f, z)
            path.reset()
            path.moveTo(zx - zs * 0.6f, zy - zs * 0.55f)
            path.lineTo(zx + zs * 0.6f, zy - zs * 0.55f)
            path.lineTo(zx - zs * 0.6f, zy + zs * 0.55f)
            path.lineTo(zx + zs * 0.6f, zy + zs * 0.55f)
            drawPath(path, W.copy(alpha = z), style = stroke(1.35f))
        }
    }
}
