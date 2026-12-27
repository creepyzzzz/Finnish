package com.finnish.app.ui.components.paperplane

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * v0.44.0 Paper Plane: the crumple (pure Kotlin, no Android).
 *
 * A dense grid over the sheet (texture coordinates = sheet px). Each vertex rides its fold piece while c = 0 (so the
 * first crumpled frame is exactly the folded dart) and collapses toward its place on a lumpy, faceted ball as c -> 1.
 * Like paper crushed in a hand: the collapse starts at a seeded "grip" point and spreads across the sheet (per-vertex
 * delay), the ball's surface is the folded dart's own shape pushed onto a sphere with low-frequency noise (coherent
 * folds), a few random great-circle grooves (the big creases) and a little per-vertex jitter (crinkle), and while it
 * is in motion transient wrinkles run across it (strongest half way, gone at both ends). The same function run
 * backwards (c 1 -> 0) uncrumples it. Ball shape and every random number are fixed per delete (seeded).
 */
internal class CrumpleMesh(val model: FoldModel, rnd: PaperRandom, val nu: Int, val nv: Int) {
    val vertexCount = nu * nv
    /** Sheet position of each vertex (model px, centred). */
    val gx = FloatArray(vertexCount)
    val gy = FloatArray(vertexCount)
    /** Texture coordinate (sheet px from the top-left). */
    val tu = FloatArray(vertexCount)
    val tv = FloatArray(vertexCount)
    private val piece = IntArray(vertexCount)
    private val bx = FloatArray(vertexCount)
    private val by = FloatArray(vertexCount)
    private val bz = FloatArray(vertexCount)
    private val delay = FloatArray(vertexCount)
    private val wrinkle = FloatArray(vertexCount)

    val triCount = 2 * (nu - 1) * (nv - 1)
    /** Grid vertex indices of each triangle (3 per triangle). */
    val tri = IntArray(triCount * 3)
    /** v0.44.3: true where the triangle's index order winds against the sheet's (for consistent vertex normals). */
    val flip = BooleanArray(triCount)

    private val wdx: Float
    private val wdy: Float
    private val wdz: Float
    private val wf1: Float
    private val wf2: Float
    private val wp1: Float
    private val wp2: Float

    init {
        val w = model.w
        val h = model.h
        val noise = PaperNoise(rnd)
        for (j in 0 until nv) for (i in 0 until nu) {
            val k = j * nu + i
            val u = i / (nu - 1f)
            val v = j / (nv - 1f)
            // Keep vertices a hair inside the sheet so each finds its piece.
            gx[k] = (u - 0.5f) * w * 0.9998f
            gy[k] = (v - 0.5f) * h * 0.9998f
            tu[k] = u * w
            tv[k] = v * h
            var pc = model.pieceAt(gx[k], gy[k])
            if (pc < 0) pc = nearestPiece(gx[k], gy[k])
            piece[k] = pc
        }
        // The ball: the finished dart's vertices pushed onto a lumpy sphere around its centroid.
        val angles = FloatArray(model.stepCount) { if (model.used[it]) model.folded[it] else 0f }
        val tr = FloatArray(model.pieceCount * 12)
        model.eval(angles, tr)
        val r = model.ballR
        val grooves = 6
        val gn = FloatArray(grooves * 3)
        val go = FloatArray(grooves)
        for (g in 0 until grooves) {
            var x = rnd.signed(); var y = rnd.signed(); var z = rnd.signed()
            val l = sqrt(x * x + y * y + z * z).coerceAtLeast(1e-3f)
            x /= l; y /= l; z /= l
            gn[g * 3] = x; gn[g * 3 + 1] = y; gn[g * 3 + 2] = z
            go[g] = rnd.signed() * 0.5f
        }
        var maxR = 1f
        val fx = FloatArray(vertexCount)
        val fy = FloatArray(vertexCount)
        val fz = FloatArray(vertexCount)
        for (k in 0 until vertexCount) {
            val o = piece[k] * 12
            val x = gx[k]; val y = gy[k]
            fx[k] = tr[o] * x + tr[o + 1] * y + tr[o + 3] - model.planeCx
            fy[k] = tr[o + 4] * x + tr[o + 5] * y + tr[o + 7] - model.planeCy
            fz[k] = tr[o + 8] * x + tr[o + 9] * y + tr[o + 11] - model.planeCz
            maxR = max(maxR, sqrt(fx[k] * fx[k] + fy[k] * fy[k] + fz[k] * fz[k]))
        }
        val gripU = rnd.next()
        val gripV = rnd.next()
        var maxD = 1e-3f
        for (k in 0 until vertexCount) {
            val u = tu[k] / w; val v = tv[k] / h
            // Direction: the dart's own shape (keeps neighbours together), coherent noise, a little crinkle.
            val f = 2.3f
            var dx = fx[k] / maxR * 0.75f + noise.fbm(u * f, v * f) * 0.55f + rnd.signed() * 0.10f
            var dy = fy[k] / maxR * 0.75f + noise.fbm(u * f + 31.7f, v * f - 12.2f) * 0.55f + rnd.signed() * 0.10f
            var dz = fz[k] / maxR * 0.75f + noise.fbm(u * f - 7.9f, v * f + 44.1f) * 0.55f + rnd.signed() * 0.10f
            val l = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-4f)
            dx /= l; dy /= l; dz /= l
            var rad = r * (0.80f + 0.20f * noise.fbm(u * 3.1f + 5f, v * 3.1f + 9f))
            for (g in 0 until grooves) {
                val dd = dx * gn[g * 3] + dy * gn[g * 3 + 1] + dz * gn[g * 3 + 2] - go[g]
                rad *= 1f - 0.12f * max(0f, 1f - abs(dd) / 0.14f)
            }
            bx[k] = model.planeCx + dx * rad
            by[k] = model.planeCy + dy * rad
            bz[k] = model.planeCz + dz * rad
            val du = u - gripU; val dv = (v - gripV) * (h / w)
            delay[k] = sqrt(du * du + dv * dv)
            maxD = max(maxD, delay[k])
            wrinkle[k] = noise.at(u * 9f, v * 9f)
        }
        for (k in 0 until vertexCount) delay[k] = 0.38f * delay[k] / maxD
        var t = 0
        for (j in 0 until nv - 1) for (i in 0 until nu - 1) {
            val a = j * nu + i
            val b = a + 1
            val c = a + nu + 1
            val d = a + nu
            if ((i + j) % 2 == 0) {
                tri[t * 3] = a; tri[t * 3 + 1] = b; tri[t * 3 + 2] = c; t++
                tri[t * 3] = a; tri[t * 3 + 1] = c; tri[t * 3 + 2] = d; t++
            } else {
                tri[t * 3] = a; tri[t * 3 + 1] = b; tri[t * 3 + 2] = d; t++
                tri[t * 3] = b; tri[t * 3 + 1] = c; tri[t * 3 + 2] = d; t++
            }
        }
        // Winding against the sheet (+z normal for (+x, +y) edges) from the flat grid.
        for (i in 0 until triCount) {
            val a0 = tri[i * 3]; val a1 = tri[i * 3 + 1]; val a2 = tri[i * 3 + 2]
            val cr = (gx[a1] - gx[a0]) * (gy[a2] - gy[a0]) - (gy[a1] - gy[a0]) * (gx[a2] - gx[a0])
            flip[i] = cr < 0f
        }
        var x = rnd.signed(); var y = rnd.signed(); var z = rnd.signed()
        val l = sqrt(x * x + y * y + z * z).coerceAtLeast(1e-3f)
        wdx = x / l; wdy = y / l; wdz = z / l
        wf1 = 0.05f + rnd.next() * 0.05f
        wf2 = 0.05f + rnd.next() * 0.05f
        wp1 = rnd.next() * 6.28f
        wp2 = rnd.next() * 6.28f
    }

    private fun nearestPiece(x: Float, y: Float): Int {
        var best = 0
        var bd = Float.MAX_VALUE
        for (i in 0 until model.pieceCount) {
            val o = model.polyStart[i]
            val n = (model.polyStart[i + 1] - o) / 2
            var cx = 0f; var cy = 0f
            for (a in 0 until n) { cx += model.poly[o + 2 * a]; cy += model.poly[o + 2 * a + 1] }
            cx /= n; cy /= n
            val dd = (cx - x) * (cx - x) + (cy - y) * (cy - y)
            if (dd < bd) { bd = dd; best = i }
        }
        return best
    }

    /**
     * Vertex positions (model space, after folding) at crumple [c] for the pieces' current transforms [pieceTr]
     * ([FoldModel.eval]), written as xyz into [out] (3 per vertex). Allocation-free.
     */
    fun eval(pieceTr: FloatArray, c: Float, out: FloatArray) {
        val amp = model.ballR * 0.16f
        // v0.44.3: the ball forms around the plane's origin (the point the physics flies and collides), not around the
        // dart's centroid. Before, the drawn ball sat S * R * centroid (up to ~25 dp, swinging with the spin) away from
        // the simulated one: on the phone it visibly hit the rim while the simulated ball went in. The whole mesh
        // drifts onto the origin as it crushes (0 at c = 0, so the first crumpled frame is still the folded dart).
        val cc = clamp01(c)
        val shift = cc * cc * (3f - 2f * cc)
        val ox = model.planeCx * shift; val oy = model.planeCy * shift; val oz = model.planeCz * shift
        for (k in 0 until vertexCount) {
            val o = piece[k] * 12
            val x = gx[k]; val y = gy[k]
            val px = pieceTr[o] * x + pieceTr[o + 1] * y + pieceTr[o + 3]
            val py = pieceTr[o + 4] * x + pieceTr[o + 5] * y + pieceTr[o + 7]
            val pz = pieceTr[o + 8] * x + pieceTr[o + 9] * y + pieceTr[o + 11]
            val dl = delay[k]
            val ck = clamp01((c - dl) / (1f - dl))
            val e = ck * ck * (3f - 2f * ck)
            val wr = 4f * ck * (1f - ck) * amp * (wrinkle[k] + 0.6f * sin(x * wf1 + wp1) * sin(y * wf2 + wp2))
            out[k * 3] = px + (bx[k] - px) * e + wdx * wr - ox
            out[k * 3 + 1] = py + (by[k] - py) * e + wdy * wr - oy
            out[k * 3 + 2] = pz + (bz[k] - pz) * e + wdz * wr - oz
        }
    }

    companion object {
        /**
         * Painter's order: sorts triangle indices [order] (n entries) by [depth] descending (far first). Insertion
         * sort, so last frame's order (nearly sorted) costs almost nothing. Allocation-free.
         */
        fun sortFarFirst(depth: FloatArray, order: IntArray, n: Int) {
            for (i in 1 until n) {
                val v = order[i]
                val dv = depth[v]
                var j = i - 1
                while (j >= 0 && depth[order[j]] < dv) {
                    order[j + 1] = order[j]
                    j--
                }
                order[j + 1] = v
            }
        }
    }
}
