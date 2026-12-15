package com.basharat.neet.ui.guide

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Tickfish, the app's mascot, drawn in code (v0.9.0): a checkmark whose long stroke is a fish body (round head, eye)
 * and whose short stroke ends in a forked tail, the same silhouette as the launcher icon, flat (no gloss).
 *
 * Built in a 100 x 100 unit box from one centre line (tail base -> rounded vertex -> head tip) with a width profile,
 * so it can draw itself like a pen ([Pose.draw] 0..1, tail first), swim (a travelling body wave, strongest at the
 * tail), wag its tail, blink and pop its eye. One instance per drawer: paths are reused, nothing is allocated per frame.
 */
class TickfishRenderer {
    /** Everything that can move. All defaults = the still icon pose. */
    class Pose {
        var draw = 1f // 0..1 how much of the body is drawn, tail first
        var swim = 0f // 0..1 body wave amplitude
        var phase = 0f // radians, advances with swimming
        var wag = 0f // extra tail angle, radians
        var blink = 0f // 0 open .. 1 closed
        var eyePop = 1f // eye scale (springs in after the draw)
        var squash = 0f // -1..1 stretch along the body (jelly)
    }

    private val body = Path()
    private val fin = Path()
    private val xs = FloatArray(N)
    private val ys = FloatArray(N)
    private val nx = FloatArray(N)
    private val ny = FloatArray(N)
    private val us = FloatArray(N)
    private val lx = FloatArray(N)
    private val ly = FloatArray(N)
    private val rx = FloatArray(N)
    private val ry = FloatArray(N)

    init {
        // Centre line: tail base A -> P1, a soft corner at V, P2 -> head tip H (units).
        val ax = 25f; val ay = 57f
        val vx = 42f; val vy = 78f
        val hx = 81f; val hy = 25f
        val p1x = vx + (ax - vx) * 0.38f; val p1y = vy + (ay - vy) * 0.38f
        val p2x = vx + (hx - vx) * 0.18f; val p2y = vy + (hy - vy) * 0.18f
        // Dense polyline first, then resample by arc length.
        val m = 400
        val px = FloatArray(m); val py = FloatArray(m)
        val l1 = dist(ax, ay, p1x, p1y)
        val lc = 9f
        val l3 = dist(p2x, p2y, hx, hy)
        val total = l1 + lc + l3
        for (i in 0 until m) {
            val s = i / (m - 1f) * total
            when {
                s <= l1 -> { val t = s / l1; px[i] = ax + (p1x - ax) * t; py[i] = ay + (p1y - ay) * t }
                s <= l1 + lc -> {
                    val t = (s - l1) / lc
                    val a = (1 - t) * (1 - t); val b = 2 * (1 - t) * t; val c = t * t
                    px[i] = a * p1x + b * vx + c * p2x; py[i] = a * p1y + b * vy + c * p2y
                }
                else -> { val t = (s - l1 - lc) / l3; px[i] = p2x + (hx - p2x) * t; py[i] = p2y + (hy - p2y) * t }
            }
        }
        val acc = FloatArray(m)
        for (i in 1 until m) acc[i] = acc[i - 1] + dist(px[i - 1], py[i - 1], px[i], py[i])
        var j = 0
        for (k in 0 until N) {
            // Denser near the head, where the outline curves.
            val u = 1f - (1f - k / (N - 1f)).pow(1.25f)
            val target = u * acc[m - 1]
            while (j < m - 2 && acc[j + 1] < target) j++
            val f = ((target - acc[j]) / max(1e-4f, acc[j + 1] - acc[j])).coerceIn(0f, 1f)
            xs[k] = px[j] + (px[j + 1] - px[j]) * f
            ys[k] = py[j] + (py[j + 1] - py[j]) * f
            us[k] = u
        }
        for (k in 0 until N) {
            val a = max(0, k - 1); val b = min(N - 1, k + 1)
            val dx = xs[b] - xs[a]; val dy = ys[b] - ys[a]
            val l = max(1e-4f, sqrt(dx * dx + dy * dy))
            // Normal pointing to the lower / outer side of the stroke.
            nx[k] = -dy / l; ny[k] = dx / l
        }
    }

    /** Full width of the body at [u] (units): slim tail stalk, fuller long stroke, round head. */
    private fun width(u: Float): Float = when {
        u < 0.28f -> 8.5f + (14f - 8.5f) * smooth(u / 0.28f)
        u < 0.8f -> 14f + (19f - 14f) * smooth((u - 0.28f) / 0.52f)
        else -> { val t = ((u - 0.8f) / 0.2f).coerceIn(0f, 1f); 19f * sqrt(max(0f, 1f - t * t)) }
    }

    /**
     * Draws the fish centred on [center], [size] px across (the 100-unit box), rotated [rotation] degrees.
     * [eye] is the eye colour (a dark dot; on a dark fish pass a light one).
     */
    fun draw(
        scope: DrawScope,
        center: Offset,
        size: Float,
        color: Color,
        eye: Color,
        pose: Pose,
        rotation: Float = 0f,
        alpha: Float = 1f,
        flipX: Boolean = false,
    ) {
        if (alpha <= 0.001f || size <= 0.5f || pose.draw <= 0.001f) return
        val s = size / 100f
        val stretch = 1f + pose.squash * 0.08f
        scope.withTransform({
            translate(center.x, center.y)
            rotate(rotation, Offset.Zero)
            scale(if (flipX) -s * stretch else s * stretch, s / stretch, Offset.Zero)
            translate(-50f, -50f)
        }) {
            buildBody(pose)
            drawPath(body, color, alpha = alpha)
            if (pose.draw > 0.02f) {
                buildFin(pose)
                drawPath(fin, color, alpha = alpha * smooth((pose.draw / 0.12f).coerceIn(0f, 1f)))
            }
            // Eye: appears once the head is drawn, pops in on [Pose.eyePop], squashes shut on a blink.
            val eyeIn = ((pose.draw - 0.94f) / 0.06f).coerceIn(0f, 1f) * pose.eyePop
            if (eyeIn > 0.01f) {
                val k = idx(0.885f)
                val ex = xs[k] + offX(k, pose) - nx[k] * 2.6f
                val ey = ys[k] + offY(k, pose) - ny[k] * 2.6f
                val r = 2.5f * eyeIn
                val shut = (1f - pose.blink).coerceIn(0.12f, 1f)
                withTransform({ scale(1f, shut, Offset(ex, ey)) }) {
                    drawCircle(eye, radius = r, center = Offset(ex, ey), alpha = alpha)
                }
            }
        }
    }

    private fun idx(u: Float): Int {
        var k = 0
        while (k < N - 1 && us[k] < u) k++
        return k
    }

    // Travelling body wave, strongest toward the tail (u = 0).
    private fun wave(k: Int, pose: Pose): Float {
        if (pose.swim <= 0.001f) return 0f
        val u = us[k]
        return pose.swim * 3.2f * sin(pose.phase - u * 2f * PI.toFloat() * 0.9f) * (1f - u).pow(1.6f)
    }

    private fun offX(k: Int, pose: Pose) = nx[k] * wave(k, pose)
    private fun offY(k: Int, pose: Pose) = ny[k] * wave(k, pose)

    private fun buildBody(pose: Pose) {
        body.reset()
        val end = pose.draw.coerceIn(0f, 1f)
        var last = 0
        for (k in 0 until N) {
            if (us[k] > end && k > 0) break
            val w = width(us[k]) / 2f
            val cx = xs[k] + offX(k, pose)
            val cy = ys[k] + offY(k, pose)
            lx[k] = cx + nx[k] * w; ly[k] = cy + ny[k] * w
            rx[k] = cx - nx[k] * w; ry[k] = cy - ny[k] * w
            last = k
        }
        if (last < 1) return
        body.moveTo(lx[0], ly[0])
        for (k in 1..last) body.lineTo(lx[k], ly[k])
        if (end < 0.999f) {
            // Pen-like round cap on the leading end while drawing.
            val w = width(us[last]) / 2f
            val cx = xs[last] + offX(last, pose); val cy = ys[last] + offY(last, pose)
            val tx = ny[last]; val ty = -nx[last]
            val steps = 8
            for (i in 1 until steps) {
                val a = PI.toFloat() * i / steps
                val c = cos(a); val sn = sin(a)
                body.lineTo(cx + (nx[last] * c + tx * sn) * w, cy + (ny[last] * c + ty * sn) * w)
            }
        }
        for (k in last downTo 0) body.lineTo(rx[k], ry[k])
        body.close()
    }

    private fun buildFin(pose: Pose) {
        fin.reset()
        // Fin in units around the tail base (25, 57); the whole fin turns about the base for the wag.
        val bx = xs[0] + offX(0, pose); val by = ys[0] + offY(0, pose)
        val swimWag = if (pose.swim > 0f) pose.swim * 0.42f * sin(pose.phase + 0.6f) else 0f
        val a = pose.wag + swimWag
        val c = cos(a); val sn = sin(a)
        fun rx(x: Float, y: Float): Float = bx + (x - 25f) * c - (y - 57f) * sn
        fun ry(x: Float, y: Float): Float = by + (x - 25f) * sn + (y - 57f) * c
        val n0x = nx[0]; val n0y = ny[0]
        val e1x = 25f - n0x * 4.2f; val e1y = 57f - n0y * 4.2f
        val e2x = 25f + n0x * 4.2f; val e2y = 57f + n0y * 4.2f
        fin.moveTo(rx(e1x, e1y), ry(e1x, e1y))
        fin.quadraticTo(rx(25.5f, 47f), ry(25.5f, 47f), rx(21.5f, 40.5f), ry(21.5f, 40.5f))
        fin.quadraticTo(rx(19.8f, 47f), ry(19.8f, 47f), rx(19.4f, 51.6f), ry(19.4f, 51.6f))
        fin.quadraticTo(rx(14f, 52f), ry(14f, 52f), rx(7.5f, 57.5f), ry(7.5f, 57.5f))
        fin.quadraticTo(rx(15f, 61.5f), ry(15f, 61.5f), rx(e2x, e2y), ry(e2x, e2y))
        fin.close()
    }

    /** A point on the (still) centre line, in units, for things that follow the fish (bubbles, sparkles). */
    fun pointAt(u: Float): Offset { val k = idx(u); return Offset(xs[k], ys[k]) }

    private companion object {
        const val N = 72
        fun dist(ax: Float, ay: Float, bx: Float, by: Float): Float { val dx = bx - ax; val dy = by - ay; return sqrt(dx * dx + dy * dy) }
        fun smooth(t: Float): Float { val x = t.coerceIn(0f, 1f); return x * x * (3f - 2f * x) }
    }
}

/** The heading of the Tickfish's head in its own box (from the vertex to the head tip), in degrees. */
const val TickfishHeading = -53.6f
