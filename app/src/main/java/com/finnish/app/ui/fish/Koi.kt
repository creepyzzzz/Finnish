/*
 * Procedural koi: spine of circle nodes, Catmull-Rom outline, runtime triangulation drawn with Canvas.drawVertices,
 * phase-delayed undulation and AGSL fBm skin textures. Adapted for Finnish (v0.10.0) from KoiPondEffect.kt in
 * Android-AGSL-Shader-Playground (https://github.com/mejdi14/Android-AGSL-Shader-Playground), MIT License:
 *
 * MIT License
 *
 * Copyright (c) 2025 Mejdi Hafiene
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 *
 * Changes for Finnish: the spine is posed analytically (head point + heading + undulation + turn + a "tick" bend)
 * so one fish can swim in a progress bar, line up in the celebration or bend into the Tickfish checkmark; paired fins
 * are drawn UNDER the body with a broad root buried inside it (no visible joint while they flap); marking colour,
 * tail-first reveal and eye scale are uniforms; a Path fallback replaces AGSL below Android 13.
 */
package com.finnish.app.ui.fish

import android.graphics.Canvas as NativeCanvas
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Koi varieties (the shader's pattern switch). */
enum class KoiVariety(internal val code: Float) {
    /** White with red hi markings. */
    Kohaku(0f),
    /** White, red markings and ink-black sumi spots. */
    TaishoSanke(1f),
    /** Black and white marbled base with red patches. */
    Showa(2f),
    /** Platinum white with golden markings. */
    YamabukiOgon(3f),
    /** Pearl white with one red crown spot on the head. */
    Tancho(4f),
}

/** Process-wide switches. [forceFallback] is set only by the test build (`--ez koiFallback true`). */
object KoiRender {
    @Volatile var forceFallback = false
    val agsl: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !forceFallback
}

/**
 * One koi. Pose it every frame with [pose] (pixels or any unit the caller's transform uses), then [draw].
 * [hi] = colour of the markings (null = natural koi red / gold). Nothing is allocated per frame.
 */
class KoiFish(
    var variety: KoiVariety,
    seed: Int,
    var hi: Color? = null,
) {
    private val seedX = 11.7f + seed * 23.4f + (seed * 7 % 5)
    private val seedY = 5.3f + seed * 17.9f + (seed * 3 % 7)

    val nodeX = FloatArray(NODE_COUNT)
    val nodeY = FloatArray(NODE_COUNT)
    private val splineX = FloatArray(BODY_SLICES + 1)
    private val splineY = FloatArray(BODY_SLICES + 1)
    private val splineNx = FloatArray(BODY_SLICES + 1)
    private val splineNy = FloatArray(BODY_SLICES + 1)
    private val splineTx = FloatArray(BODY_SLICES + 1)
    private val splineTy = FloatArray(BODY_SLICES + 1)
    private val splineRadius = FloatArray(BODY_SLICES + 1)
    private val verts = FloatArray(VERTEX_FLOATS)
    private var phase = 0f
    private var turnK = 0f
    private var baseR = 1f
    /** v0.46.0: body fullness (1 = the usual koi; < 1 slimmer, > 1 rounder). Each Syllabus subject has its own. */
    var girth = 1f
    /** Body length of the last pose, for callers that place things along the fish. */
    var length = 0f
        private set

    /**
     * Poses the spine. [heading] = where the head points (radians, screen coords). [swim] 0..1 = undulation strength,
     * [phase] advances with swimming, [turn] = body curvature for a turn (radians per segment, + bends like a + bend),
     * [tick] 0..1 bends the body at the waist into the Tickfish checkmark ([tickSign] picks the side), [wag] = extra
     * tail angle.
     */
    fun pose(
        headX: Float,
        headY: Float,
        heading: Float,
        length: Float,
        phase: Float,
        swim: Float = 1f,
        turn: Float = 0f,
        tick: Float = 0f,
        tickSign: Float = 1f,
        wag: Float = 0f,
    ) {
        this.length = length
        this.phase = phase
        turnK = turn
        val segLen = length / LENGTH_IN_SEGMENTS
        baseR = segLen * 1.24f * girth
        val calm = 1f - 0.85f * tick.coerceIn(0f, 1f)
        var dir = heading + PI.toFloat() + swim * calm * 0.05f * sin(phase + 0.9f) // head yaws against the tail
        nodeX[0] = headX
        nodeY[0] = headY
        for (i in 1 until NODE_COUNT) {
            val t = i.toFloat() / (NODE_COUNT - 1)
            val env = t * t * (0.22f + 0.26f * t)
            var bend = sin(phase - i * 0.58f) * env * 0.34f * swim * calm
            bend += turn * (if (i < 8) 1f else 0.55f)
            bend += tick * TICK_BEND * TICK_WEIGHTS[i] * tickSign
            if (i >= 9) bend += wag * 0.33f
            dir += bend
            val spacing = if (i >= 9) segLen * 1.12f else segLen
            nodeX[i] = nodeX[i - 1] + cos(dir) * spacing
            nodeY[i] = nodeY[i - 1] + sin(dir) * spacing
        }
        triangulate(heading)
    }

    private fun triangulate(heading: Float) {
        val last = NODE_COUNT - 1
        for (s in 0..BODY_SLICES) {
            val scaled = s.toFloat() / BODY_SLICES * last
            val i1 = scaled.toInt().coerceIn(0, last)
            val f = scaled - i1
            val i0 = (i1 - 1).coerceAtLeast(0)
            val i2 = (i1 + 1).coerceAtMost(last)
            val i3 = (i1 + 2).coerceAtMost(last)
            splineX[s] = cr(nodeX[i0], nodeX[i1], nodeX[i2], nodeX[i3], f)
            splineY[s] = cr(nodeY[i0], nodeY[i1], nodeY[i2], nodeY[i3], f)
            splineRadius[s] = cr(NODE_RADII[i0], NODE_RADII[i1], NODE_RADII[i2], NODE_RADII[i3], f).coerceAtLeast(0.12f) * baseR
        }
        for (s in 0..BODY_SLICES) {
            val a = (s - 1).coerceAtLeast(0)
            val b = (s + 1).coerceAtMost(BODY_SLICES)
            var tx = splineX[b] - splineX[a]
            var ty = splineY[b] - splineY[a]
            val len = hypot(tx, ty)
            if (len > 1e-4f) { tx /= len; ty /= len } else { tx = -cos(heading); ty = -sin(heading) }
            splineTx[s] = tx; splineTy[s] = ty
            splineNx[s] = -ty; splineNy[s] = tx
        }
        val snoutLead = baseR * 0.35f
        for (s in 0..BODY_SLICES) {
            val u = s.toFloat() / BODY_SLICES
            val lead = if (s == 0) -snoutLead else if (s == 1) -snoutLead * 0.35f else 0f
            val cx = splineX[s] + splineTx[s] * lead
            val cy = splineY[s] + splineTy[s] * lead
            val rad = splineRadius[s]
            val sway = if (u > 0.72f) { val k = (u - 0.72f) / 0.28f; sin(phase * 1.15f - u * 6.5f) * baseR * 0.14f * k * k } else 0f
            val row = s * BODY_ROW
            for (c in 0..BODY_COLS) {
                val side = (c.toFloat() / BODY_COLS - 0.5f) * 2f
                val o = (row + c) * 2
                verts[o] = cx + splineNx[s] * (side * rad + sway)
                verts[o + 1] = cy + splineNy[s] * (side * rad + sway)
            }
        }
        val pec = sin(phase - 0.6f) * 0.18f
        finPaired(BODY_VERTS, 6, -1f, baseR * 1.5f, baseR * 0.8f, 0.92f + pec - turnK * 1.6f)
        finPaired(BODY_VERTS + FIN_VERTS, 6, 1f, baseR * 1.5f, baseR * 0.8f, 0.92f - pec + turnK * 1.6f)
        val ven = sin(phase - 1.7f) * 0.14f
        finPaired(BODY_VERTS + 2 * FIN_VERTS, 13, -1f, baseR * 0.95f, baseR * 0.52f, 1.05f + ven)
        finPaired(BODY_VERTS + 3 * FIN_VERTS, 13, 1f, baseR * 0.95f, baseR * 0.52f, 1.05f - ven)
        finDorsal(BODY_VERTS + 4 * FIN_VERTS, 8, 18, baseR * 0.52f)
    }

    /**
     * A paired fin. v0.10.0 seam fix: its root is wide (not a point) and buried at 30 % of the body radius, and the
     * fins are drawn before the body, so the body always covers the joint however the fin sweeps.
     */
    private fun finPaired(start: Int, slice: Int, sideSign: Float, finLen: Float, finW: Float, sweep: Float) {
        val tx = splineTx[slice]; val ty = splineTy[slice]
        val nx = splineNx[slice] * sideSign; val ny = splineNy[slice] * sideSign
        val bodyR = splineRadius[slice] * 0.3f
        val rootX = splineX[slice] + nx * bodyR
        val rootY = splineY[slice] + ny * bodyR
        val ca = cos(sweep); val sa = sin(sweep)
        val dx = nx * sa + tx * ca; val dy = ny * sa + ty * ca
        val px = -tx * sa + nx * ca; val py = -ty * sa + ny * ca
        val reachLen = finLen * 1.12f // the buried part of the root does not count toward what shows
        for (i in 0..FIN_SEGS) {
            val u = i.toFloat() / FIN_SEGS
            val reach = sin(u * PI.toFloat() * 0.5f) * reachLen
            val spread = (sin(u * PI.toFloat()) + 0.55f * (1f - u) * (1f - u)) * finW
            val flutter = sin(phase - u * 2.4f) * finW * 0.14f * u
            val cx = rootX + dx * reach + px * flutter
            val cy = rootY + dy * reach + py * flutter
            val o = (start + i * 2) * 2
            verts[o] = cx + px * (spread * 0.55f) - tx * (finW * 0.18f * u)
            verts[o + 1] = cy + py * (spread * 0.55f) - ty * (finW * 0.18f * u)
            verts[o + 2] = cx - px * (spread * 0.65f) + tx * (finW * 0.28f * u)
            verts[o + 3] = cy - py * (spread * 0.65f) + ty * (finW * 0.28f * u)
        }
    }

    private fun finDorsal(start: Int, from: Int, to: Int, crest: Float) {
        for (i in 0..FIN_SEGS) {
            val t = i.toFloat() / FIN_SEGS
            val sf = from + t * (to - from)
            val s0 = sf.toInt().coerceIn(0, BODY_SLICES - 1)
            val s1 = (s0 + 1).coerceAtMost(BODY_SLICES)
            val f = sf - s0
            val bx = splineX[s0] + (splineX[s1] - splineX[s0]) * f
            val by = splineY[s0] + (splineY[s1] - splineY[s0]) * f
            val nx = splineNx[s0] + (splineNx[s1] - splineNx[s0]) * f
            val ny = splineNy[s0] + (splineNy[s1] - splineNy[s0]) * f
            val tx = splineTx[s0] + (splineTx[s1] - splineTx[s0]) * f
            val ty = splineTy[s0] + (splineTy[s1] - splineTy[s0]) * f
            val arch = sin(t * PI.toFloat())
            val sway = (sin(phase - t * 3.2f) * 0.45f + turnK * 4f) * crest * arch
            val o = (start + i * 2) * 2
            verts[o] = bx; verts[o + 1] = by
            verts[o + 2] = bx + nx * sway + tx * (crest * 0.35f * arch)
            verts[o + 3] = by + ny * sway + ty * (crest * 0.35f * arch)
        }
    }

    /**
     * v0.19.0: the posed body's centre line and half-width per slice (snout first), in the pose's units:
     * [out] gets x, y, radius for each of the [SPINE_POINTS] slices (the tick -> fish handoff morphs to these).
     */
    fun spine(out: FloatArray) {
        for (s in 0..BODY_SLICES) {
            out[s * 3] = splineX[s]
            out[s * 3 + 1] = splineY[s]
            out[s * 3 + 2] = splineRadius[s]
        }
    }

    /** A point on the posed body: [u] 0 = snout .. 1 = tail tip, [side] -1..1 across it. */
    fun bodyPoint(u: Float, side: Float = 0f): Offset {
        val sf = (u.coerceIn(0f, 1f) * BODY_SLICES)
        val s0 = sf.toInt().coerceAtMost(BODY_SLICES - 1)
        val f = sf - s0
        val c = ((side + 1f) / 2f * BODY_COLS).coerceIn(0f, BODY_COLS.toFloat())
        val c0 = c.toInt().coerceAtMost(BODY_COLS - 1)
        val g = c - c0
        fun at(s: Int, cc: Int, k: Int) = verts[(s * BODY_ROW + cc) * 2 + k]
        fun p(k: Int): Float {
            val a = at(s0, c0, k) + (at(s0, c0 + 1, k) - at(s0, c0, k)) * g
            val b = at(s0 + 1, c0, k) + (at(s0 + 1, c0 + 1, k) - at(s0 + 1, c0, k)) * g
            return a + (b - a) * f
        }
        return Offset(p(0), p(1))
    }

    /**
     * Draws the posed fish. [water] = colour of what it swims in (a faint tint on the skin), [reveal] 0..1 draws it in
     * tail first, [eye] scales the eyes (0 = none), [shadow] = offset of a soft shadow underneath (null = none).
     */
    fun draw(
        scope: DrawScope,
        water: Color,
        alpha: Float = 1f,
        reveal: Float = 1f,
        eye: Float = 1f,
        shadow: Offset? = null,
        shadowAlpha: Float = 0.22f,
    ) {
        if (alpha <= 0.004f || reveal <= 0.004f || length <= 0.5f) return
        if (KoiRender.agsl) drawAgsl(scope, water, alpha, reveal, eye, shadow, shadowAlpha)
        else drawFallback(scope, water, alpha, reveal, eye, shadow, shadowAlpha)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun drawAgsl(scope: DrawScope, water: Color, alpha: Float, reveal: Float, eye: Float, shadow: Offset?, shadowAlpha: Float) {
        val sh = KoiShaders.get()
        scope.drawIntoCanvas { cc ->
            val nc = cc.nativeCanvas
            if (shadow != null) {
                sh.shadow.setFloatUniform("uShadowAlpha", shadowAlpha * reveal)
                sh.shadowPaint.shader = sh.shadow
                sh.shadowPaint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
                nc.save()
                nc.translate(shadow.x, shadow.y)
                nc.drawVertices(NativeCanvas.VertexMode.TRIANGLES, VERTEX_FLOATS, verts, 0, TEXS, 0, null, 0, INDICES, 0, INDEX_COUNT, sh.shadowPaint)
                nc.restore()
            }
            val m = hi
            sh.fish.setFloatUniform("uSeed", seedX, seedY)
            sh.fish.setFloatUniform("uVariety", variety.code)
            sh.fish.setFloatUniform("uWaterTint", water.red, water.green, water.blue)
            if (m != null) sh.fish.setFloatUniform("uHi", m.red, m.green, m.blue) else sh.fish.setFloatUniform("uHi", 0.91f, 0.26f, 0.12f)
            sh.fish.setFloatUniform("uHiMix", if (m != null) 1f else 0f)
            sh.fish.setFloatUniform("uReveal", reveal.coerceIn(0f, 1f))
            sh.fish.setFloatUniform("uEye", eye.coerceIn(0f, 2f))
            sh.fishPaint.shader = sh.fish
            sh.fishPaint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
            nc.drawVertices(NativeCanvas.VertexMode.TRIANGLES, VERTEX_FLOATS, verts, 0, TEXS, 0, null, 0, INDICES, 0, INDEX_COUNT, sh.fishPaint)
        }
    }

    // ---- Fallback (Android 12 and below, or forced in the test build): Paths with flat colours and blob markings.
    private val fbBody = Path()
    private val fbFin = Path()

    private fun buildOutline(path: Path, toSlice: Int) {
        path.rewind()
        for (s in 0..toSlice) {
            val o = (s * BODY_ROW) * 2
            if (s == 0) path.moveTo(verts[o], verts[o + 1]) else path.lineTo(verts[o], verts[o + 1])
        }
        for (s in toSlice downTo 0) {
            val o = (s * BODY_ROW + BODY_COLS) * 2
            path.lineTo(verts[o], verts[o + 1])
        }
        path.close()
    }

    private fun buildFin(path: Path, start: Int) {
        path.rewind()
        for (i in 0..FIN_SEGS) {
            val o = (start + i * 2) * 2
            if (i == 0) path.moveTo(verts[o], verts[o + 1]) else path.lineTo(verts[o], verts[o + 1])
        }
        for (i in FIN_SEGS downTo 0) {
            val o = (start + i * 2) * 2 + 2
            path.lineTo(verts[o], verts[o + 1])
        }
        path.close()
    }

    private fun drawFallback(scope: DrawScope, water: Color, alpha: Float, reveal: Float, eye: Float, shadow: Offset?, shadowAlpha: Float) = with(scope) {
        val a = alpha * reveal
        val ivory = lerp(Color(0xFFF7F2E8), water, 0.1f)
        val red = hi ?: Color(0xFFE8421F)
        val gold = hi ?: Color(0xFFF0A624)
        val sumi = Color(0xFF1C2128)
        val fin = lerp(ivory, water, 0.25f)
        buildOutline(fbBody, BODY_SLICES)
        if (shadow != null) translate(shadow.x, shadow.y) { drawPath(fbBody, Color(0xFF23546B), alpha = a * shadowAlpha * 0.8f) }
        for (k in 0 until 4) { buildFin(fbFin, BODY_VERTS + k * FIN_VERTS); drawPath(fbFin, fin, alpha = a * 0.6f) }
        drawPath(fbBody, ivory, alpha = a)
        clipPath(fbBody) {
            val r = baseR
            when (variety) {
                KoiVariety.Kohaku, KoiVariety.TaishoSanke, KoiVariety.Showa -> {
                    for (k in 0 until 3) {
                        val u = 0.12f + k * 0.2f + ((seedX * (k + 1)) % 1f) * 0.06f
                        drawCircle(red, r * (0.85f - k * 0.12f), bodyPoint(u, ((seedY * (k + 2)) % 1f - 0.5f) * 0.6f), alpha = a)
                    }
                    if (variety != KoiVariety.Kohaku) for (k in 0 until 3) {
                        val u = 0.22f + k * 0.17f
                        drawCircle(sumi, r * (if (variety == KoiVariety.Showa) 0.6f else 0.3f), bodyPoint(u, if (k % 2 == 0) 0.55f else -0.5f), alpha = a)
                    }
                }
                KoiVariety.YamabukiOgon -> drawPath(fbBody, gold, alpha = a * 0.75f)
                KoiVariety.Tancho -> drawCircle(red, r * 0.55f, bodyPoint(0.11f), alpha = a)
            }
        }
        buildFin(fbFin, BODY_VERTS + 4 * FIN_VERTS)
        drawPath(fbFin, fin, alpha = a * 0.5f)
        if (eye > 0.01f) {
            val er = baseR * 0.16f * eye
            drawCircle(sumi, er, bodyPoint(0.07f, -0.62f), alpha = a)
            drawCircle(sumi, er, bodyPoint(0.07f, 0.62f), alpha = a)
        }
    }

    companion object {
        const val NODE_COUNT = 12
        /** Slices of [spine] (BODY_SLICES + 1). */
        const val SPINE_POINTS = 29
        private const val BODY_SLICES = 28
        private const val BODY_COLS = 4
        private const val BODY_ROW = BODY_COLS + 1
        private const val FIN_SEGS = 6
        private const val BODY_VERTS = (BODY_SLICES + 1) * BODY_ROW
        private const val FIN_VERTS = (FIN_SEGS + 1) * 2
        private const val TOTAL_VERTS = BODY_VERTS + 5 * FIN_VERTS
        private const val VERTEX_FLOATS = TOTAL_VERTS * 2
        private const val INDEX_COUNT = (BODY_SLICES * BODY_COLS * 2 + 5 * FIN_SEGS * 2) * 3
        /** Snout lead + 8 segments + 3 longer tail segments, in segment lengths. */
        const val LENGTH_IN_SEGMENTS = 11.8f
        /** The checkmark: the spine turns this far (radians) at the waist (from the app icon's two strokes). */
        const val TICK_BEND = 1.826f
        private val TICK_WEIGHTS = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0.05f, 0.25f, 0.45f, 0.25f, 0f, 0f, 0f)

        private val NODE_RADII = floatArrayOf(0.36f, 0.78f, 0.98f, 1.00f, 0.91f, 0.78f, 0.63f, 0.46f, 0.30f, 0.24f, 0.58f, 0.92f)

        private val TEXS = FloatArray(VERTEX_FLOATS)
        private val INDICES = ShortArray(INDEX_COUNT)

        init {
            for (s in 0..BODY_SLICES) for (c in 0..BODY_COLS) {
                val o = (s * BODY_ROW + c) * 2
                TEXS[o] = s.toFloat() / BODY_SLICES * 100f
                TEXS[o + 1] = c.toFloat() / BODY_COLS * 100f
            }
            for (fin in 0 until 5) {
                val base = BODY_VERTS + fin * FIN_VERTS
                val u0 = if (fin < 4) 200f else 400f
                for (i in 0..FIN_SEGS) {
                    val o = (base + i * 2) * 2
                    TEXS[o] = u0 + i.toFloat() / FIN_SEGS * 100f; TEXS[o + 1] = 0f
                    TEXS[o + 2] = u0 + i.toFloat() / FIN_SEGS * 100f; TEXS[o + 3] = 100f
                }
            }
            var k = 0
            fun quad(a: Int, b: Int, c: Int, d: Int) {
                INDICES[k++] = a.toShort(); INDICES[k++] = c.toShort(); INDICES[k++] = b.toShort()
                INDICES[k++] = b.toShort(); INDICES[k++] = c.toShort(); INDICES[k++] = d.toShort()
            }
            // Draw order = index order: paired fins first (under the body), then the body, then the dorsal ribbon.
            for (fin in 0 until 4) {
                val base = BODY_VERTS + fin * FIN_VERTS
                for (i in 0 until FIN_SEGS) quad(base + i * 2, base + i * 2 + 1, base + (i + 1) * 2, base + (i + 1) * 2 + 1)
            }
            for (s in 0 until BODY_SLICES) {
                val r0 = s * BODY_ROW; val r1 = (s + 1) * BODY_ROW
                for (c in 0 until BODY_COLS) quad(r0 + c, r0 + c + 1, r1 + c, r1 + c + 1)
            }
            val dor = BODY_VERTS + 4 * FIN_VERTS
            for (i in 0 until FIN_SEGS) quad(dor + i * 2, dor + i * 2 + 1, dor + (i + 1) * 2, dor + (i + 1) * 2 + 1)
        }

        private fun cr(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
            val t2 = t * t; val t3 = t2 * t
            return 0.5f * ((2f * p1) + (-p0 + p2) * t + (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 + (-p0 + 3f * p1 - 3f * p2 + p3) * t3)
        }
    }
}

/**
 * The two shaders, compiled once per process and shared by every fish: a draw records the uniforms it was given
 * (RuntimeShader makes a fresh native shader after each uniform change), so one instance serves many fish a frame.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class KoiShaders private constructor() {
    val fish = RuntimeShader(KOI_FISH_SHADER)
    val fishPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    val shadow = RuntimeShader(KOI_SHADOW_SHADER)
    val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    companion object {
        @Volatile private var instance: KoiShaders? = null
        fun get(): KoiShaders = instance ?: synchronized(this) { instance ?: KoiShaders().also { instance = it } }
    }
}

private const val KOI_FISH_SHADER = """
    uniform float2 uSeed;
    uniform float uVariety;
    uniform float3 uWaterTint;
    uniform float3 uHi;
    uniform float uHiMix;
    uniform float uReveal;
    uniform float uEye;

    float hash21(float2 p) {
        float3 p3 = fract(float3(p.xyx) * 0.1031);
        p3 += dot(p3, p3.yzx + 33.33);
        return fract((p3.x + p3.y) * p3.z);
    }
    float valueNoise(float2 p) {
        float2 i = floor(p);
        float2 f = fract(p);
        float2 u = f * f * (3.0 - 2.0 * f);
        float a = hash21(i);
        float b = hash21(i + float2(1.0, 0.0));
        float c = hash21(i + float2(0.0, 1.0));
        float d = hash21(i + float2(1.0, 1.0));
        return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
    }
    float fbm(float2 p) {
        float v = 0.0;
        float amp = 0.5;
        float2 shift = float2(37.2, 19.8);
        for (int i = 0; i < 3; i++) {
            v += amp * valueNoise(p);
            p = p * 2.03 + shift;
            amp *= 0.5;
        }
        return v;
    }

    half4 main(float2 coord) {
        float finIn = smoothstep(0.55, 0.92, uReveal);
        float3 hiNatural = float3(0.92, 0.36, 0.18);
        float3 hiTone = mix(hiNatural, uHi, uHiMix);
        // Paired pectoral and ventral fins (drawn under the body; opaque at the buried root, so no joint shows).
        if (coord.x >= 150.0 && coord.x < 350.0) {
            float u = clamp((coord.x - 200.0) * 0.01, 0.0, 1.0);
            float v = clamp(coord.y * 0.01, 0.0, 1.0);
            float tipMask = smoothstep(1.0, 0.72, u);
            float sideMask = smoothstep(0.0, 0.16, v) * smoothstep(1.0, 0.8, v);
            float rays = 0.8 + 0.2 * sin(v * 38.0 + u * 6.0);
            float alpha = tipMask * mix(1.0, sideMask, smoothstep(0.0, 0.35, u)) * (0.74 - 0.34 * u) * rays * finIn;
            float3 finColor = mix(float3(0.98, 0.95, 0.91), uWaterTint + float3(0.35, 0.38, 0.40), 0.26 * u);
            // A hint of the marking colour so fins still read on a light page (v0.10.0).
            finColor = mix(finColor, hiTone, 0.22);
            if (uVariety > 2.5 && uVariety < 3.5) {
                finColor = mix(finColor, mix(float3(0.98, 0.82, 0.36), uHi, uHiMix), 0.45 * (1.0 - u));
            }
            return half4(half3(finColor * alpha), half(alpha));
        }
        // Dorsal fin ribbon.
        if (coord.x >= 350.0) {
            float u = clamp((coord.x - 400.0) * 0.01, 0.0, 1.0);
            float v = clamp(coord.y * 0.01, 0.0, 1.0);
            float endMask = smoothstep(0.0, 0.14, u) * smoothstep(1.0, 0.84, u);
            float crestMask = smoothstep(1.0, 0.55, v);
            float rays = 0.80 + 0.20 * sin(u * 44.0);
            float alpha = endMask * crestMask * 0.58 * rays * finIn;
            float3 dorsalCol = mix(float3(0.96, 0.93, 0.89), hiTone, 0.25 * (1.0 - v));
            return half4(half3(dorsalCol * alpha), half(alpha));
        }
        float u = clamp(coord.x * 0.01, 0.0, 1.0);
        float v = clamp(coord.y * 0.01, 0.0, 1.0);
        // Tail-first reveal (the celebration and the guide's welcome draw Tickfish in).
        float thr = 1.0 - uReveal * 1.14;
        float revealMask = smoothstep(thr, thr + 0.12, u);
        float distFromSpine = abs(v - 0.5) * 2.0;
        float snoutCap = 1.0;
        if (u < 0.09) {
            float nu = (0.09 - u) / 0.09;
            float maxLat = sqrt(max(0.0, 1.0 - nu * nu));
            snoutCap = 1.0 - smoothstep(maxLat - 0.14, maxLat + 0.02, distFromSpine);
        }
        float edgeAA = (1.0 - smoothstep(0.86, 1.0, distFromSpine)) * snoutCap * revealMask;
        if (edgeAA <= 0.001) {
            return half4(0.0);
        }
        if (u > 0.72) {
            float tu = (u - 0.72) / 0.28;
            float notchWidth = smoothstep(0.32, 1.0, tu) * 0.54;
            float lobeOuter = 1.0 - 0.18 * tu * tu;
            float inNotch = smoothstep(notchWidth + 0.12, max(0.0, notchWidth - 0.04), distFromSpine);
            float outerTrim = 1.0 - smoothstep(lobeOuter - 0.12, lobeOuter, distFromSpine);
            float tipFade = 1.0 - smoothstep(0.75, 1.0, tu);
            float rayPattern = 0.76 + 0.24 * sin(distFromSpine * 46.0 - tu * 8.0);
            float tailAlpha = edgeAA * (1.0 - inNotch) * outerTrim * (0.85 - 0.55 * tu) * (0.4 + 0.6 * tipFade) * rayPattern;
            float3 tailBase = float3(0.97, 0.94, 0.90);
            if (uVariety > 2.5 && uVariety < 3.5) {
                tailBase = mix(tailBase, mix(float3(0.96, 0.78, 0.28), uHi, uHiMix), 0.55 * (1.0 - tu));
            } else {
                tailBase = mix(tailBase, hiTone, 0.30 * (1.0 - tu));
            }
            float3 tailCol = mix(tailBase, uWaterTint + float3(0.2, 0.25, 0.28), 0.22);
            return half4(half3(tailCol * tailAlpha), half(tailAlpha));
        }
        float uBody = u / 0.72;
        float2 pNoise = float2(uBody * 4.4, v * 2.4) + uSeed;
        float2 warp = float2(fbm(pNoise + float2(1.7, 9.2)), fbm(pNoise + float2(8.3, 2.8)));
        float nPrimary = fbm(pNoise + (warp - 0.5) * 1.35);
        float nSecondary = fbm(pNoise * 1.65 - warp * 0.9 + float2(14.2, 6.7));
        float3 ivoryWhite = float3(0.97, 0.95, 0.91);
        float3 vermilion = mix(mix(float3(0.91, 0.26, 0.12), float3(0.96, 0.43, 0.15), warp.x), uHi * (0.88 + 0.24 * warp.x), uHiMix);
        float3 sumiBlack = float3(0.11, 0.13, 0.16);
        float3 yamabukiGold = mix(mix(float3(0.94, 0.65, 0.14), float3(0.98, 0.82, 0.28), warp.y), uHi * (0.9 + 0.2 * warp.y), uHiMix);
        float3 skinColor = ivoryWhite;
        if (uVariety < 0.5) {
            float hiMask = smoothstep(0.47, 0.51, nPrimary + 0.08 * (1.0 - distFromSpine));
            skinColor = mix(ivoryWhite, vermilion, hiMask);
        } else if (uVariety < 1.5) {
            float hiMask = smoothstep(0.48, 0.52, nPrimary + 0.06 * (1.0 - distFromSpine));
            float sumiMask = smoothstep(0.61, 0.65, nSecondary);
            skinColor = mix(ivoryWhite, vermilion, hiMask);
            skinColor = mix(skinColor, sumiBlack, sumiMask);
        } else if (uVariety < 2.5) {
            float hiMask = smoothstep(0.50, 0.54, nPrimary);
            float sumiMask = smoothstep(0.46, 0.50, nSecondary);
            skinColor = mix(ivoryWhite, vermilion, hiMask);
            skinColor = mix(skinColor, sumiBlack, sumiMask * (1.0 - 0.35 * hiMask));
        } else if (uVariety < 3.5) {
            float goldMask = smoothstep(0.44, 0.49, nPrimary + 0.12 * (1.0 - distFromSpine));
            skinColor = mix(ivoryWhite, yamabukiGold, goldMask);
        } else {
            float2 crownDelta = float2((uBody - 0.15) * 2.5, (v - 0.5) * 1.45);
            float crownDist = length(crownDelta) + (nPrimary - 0.5) * 0.08;
            float crownMask = 1.0 - smoothstep(0.21, 0.25, crownDist);
            skinColor = mix(ivoryWhite, mix(float3(0.89, 0.18, 0.12), uHi, uHiMix), crownMask);
        }
        if (uBody > 0.20) {
            float headBlend = smoothstep(0.20, 0.28, uBody);
            float2 scaleUV = float2(uBody * 26.0, (v - 0.5) * 14.0);
            float row = floor(scaleUV.y);
            scaleUV.x += fract(row * 0.5);
            float2 cell = fract(scaleUV) - 0.5;
            float scaleRim = smoothstep(0.36, 0.48, length(cell));
            skinColor *= 1.0 - 0.055 * scaleRim * headBlend * (1.0 - 0.5 * distFromSpine);
        }
        if (uEye > 0.01) {
            float2 eyeDelta = float2((uBody - 0.12) * 3.6, (distFromSpine - 0.68) * 1.9);
            float eyeDist = length(eyeDelta) / uEye;
            if (eyeDist < 0.14) {
                float iris = 1.0 - smoothstep(0.09, 0.13, eyeDist);
                float pupil = 1.0 - smoothstep(0.055, 0.085, eyeDist);
                skinColor = mix(skinColor, float3(0.85, 0.68, 0.25), iris);
                skinColor = mix(skinColor, float3(0.06, 0.07, 0.09), pupil);
            }
        }
        float cylinderNz = sqrt(max(0.0, 1.0 - distFromSpine * distFromSpine));
        float dorsalRidge = exp(-distFromSpine * distFromSpine * 7.5);
        float lighting = 0.74 + 0.28 * cylinderNz + 0.09 * dorsalRidge;
        skinColor *= lighting;
        float causticGlint = valueNoise(float2(uBody * 6.0, v * 4.0) + uSeed * 0.25);
        skinColor += float3(0.05, 0.07, 0.07) * smoothstep(0.62, 0.88, causticGlint) * cylinderNz;
        skinColor = mix(skinColor, uWaterTint + float3(0.18, 0.26, 0.28), 0.12);
        float tailRootFade = 1.0 - 0.15 * smoothstep(0.85, 1.0, uBody);
        float finalAlpha = edgeAA * tailRootFade;
        return half4(half3(skinColor * finalAlpha), half(finalAlpha));
    }
"""

private const val KOI_SHADOW_SHADER = """
    uniform float uShadowAlpha;
    half4 main(float2 coord) {
        if (coord.x >= 150.0 && coord.x < 350.0) {
            float u = clamp((coord.x - 200.0) * 0.01, 0.0, 1.0);
            float v = clamp(coord.y * 0.01, 0.0, 1.0);
            float mask = smoothstep(1.0, 0.5, u) * smoothstep(0.0, 0.25, v) * smoothstep(1.0, 0.75, v);
            float a = mask * uShadowAlpha * 0.45;
            return half4(half3(0.14, 0.36, 0.48) * half(a), half(a));
        }
        if (coord.x >= 350.0) {
            return half4(0.0);
        }
        float u = clamp(coord.x * 0.01, 0.0, 1.0);
        float v = clamp(coord.y * 0.01, 0.0, 1.0);
        float distFromSpine = abs(v - 0.5) * 2.0;
        float softEdge = 1.0 - smoothstep(0.25, 1.0, distFromSpine);
        float snoutFade = smoothstep(0.0, 0.08, u);
        float tailFade = 1.0 - 0.65 * smoothstep(0.68, 1.0, u);
        float a = softEdge * snoutFade * tailFade * uShadowAlpha;
        return half4(half3(0.14, 0.36, 0.48) * half(a), half(a));
    }
"""
