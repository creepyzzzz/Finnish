package com.finnish.app.ui.components.paperplane

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * v0.44.0 Paper Plane: the sheet and its creases, folded as rigid panels (pure Kotlin, no Android).
 *
 * Model space: the flat sheet lies in z = 0, centred on the origin, x right, y down, z AWAY from the viewer (the
 * viewer looks along +z). Its front (the row's own pixels) faces the viewer: normal (0, 0, -1).
 *
 * The sheet is the row's block (the band, exactly the row's size) plus a margin above and below it that starts
 * folded flat behind the band (a letter folded in three), so frame 0 is exactly the row. Then, crease by crease, the
 * classic dart (research: Stengel, "Paper Airplane Simulation", Princeton; NASA Glenn "glider"):
 *   M1, M2  the margins swing out from behind the band (unfold, pi -> 0)
 *   M3, M4  a margin taller than the band is z-folded: its outer panel swings out after (a letter's last fold)
 *   A, B    the two nose corners folded to the centre line (toward the viewer)
 *   C, D    the new slanted edges folded to the centre line again (22.5 degree creases)
 *   E1, E2  folded in half on the centre line (valley: both halves come toward the viewer, flaps inside)
 *   W1, W2  the wings folded back out (away again, a little less than E: a few degrees of dihedral)
 *
 * Rigid-panel kinematics: every crease line is known in the flat state it is folded in. The pieces (convex
 * polygons of the original sheet) are found once by cutting the sheet with each crease in turn, in the folded
 * flat frame of that moment (mapped back to the sheet), so a fold through several layers cuts every layer it
 * crosses, like real paper. A piece's 3D pose is a product of rotations about the crease lines it lies beyond:
 *   world = R_E(e) . R_W(w) . R_D(d) . R_C(c) . R_B(b) . R_A(a) . R_M(m) (p)
 * Flat folds compose outermost-last (each crease is drawn in the frame where the earlier folds are complete); the
 * keel and wing hinges form a chain on the finished flat dart (wing first, then the keel half it hangs from), so
 * any mix of keel and wing angles is a physically consistent pose.
 */
internal class FoldModel(
    /** Sheet width and height (model px = the row's px at scale 1). */
    val w: Float,
    val h: Float,
    /** Margin above and below the band (0 = the band is the whole sheet). */
    val margin: Float,
) {
    val stepCount = 12

    // Steps, in model space (z = 0 lines).
    val qx = FloatArray(stepCount)
    val qy = FloatArray(stepCount)
    val dx = FloatArray(stepCount)
    val dy = FloatArray(stepCount)
    /** +1 / -1: rotation sense that sends the moving side where the step wants it. */
    val sense = FloatArray(stepCount)
    /** Rest angle (where the step starts) and folded angle (its target), radians, >= 0. */
    val rest = FloatArray(stepCount)
    val folded = FloatArray(stepCount)
    /** True for steps whose fold is flat (180 degrees): the paper cannot go past flat. */
    val flat = BooleanArray(stepCount)
    /** Whether the step exists for this sheet (no margins = M1 / M2 unused). */
    val used = BooleanArray(stepCount)

    /** Order rotations are applied to a point (innermost first). */
    val composeOrder = intArrayOf(M3, M4, M1, M2, A, B, C, D, W1, W2, E1, E2)

    // Pieces.
    var pieceCount = 0
        private set
    /** Polygon of piece i: xy pairs in [polyStart[i], polyStart[i + 1]) of [poly] (original sheet, model px). */
    lateinit var polyStart: IntArray
        private set
    lateinit var poly: FloatArray
        private set
    /** Bit k set = the piece is on the moving side of step k. */
    lateinit var member: IntArray
        private set
    /** Draw-order bias: how many flat folds lie under it (higher = on top of coplanar layers). */
    lateinit var bias: FloatArray
        private set
    /** The piece that holds the band at rest (the row's pixels): the band pieces, by flag. */
    lateinit var inBand: BooleanArray
        private set

    /** Plane axes in model space at rest (unit, z = 0): nose direction and the long size [length]. */
    var noseX = 1f
        private set
    var noseY = 0f
        private set
    var length = 0f
        private set
    var span = 0f
        private set
    /** Radius of the crumpled ball (model px): 0.165 sqrt(area): a loosely crushed A4 (624 cm2) is ~8 cm across. */
    val ballR: Float
    /** Centroid of the finished plane (model space), the crumple's centre. */
    val planeCx: Float
    val planeCy: Float
    val planeCz: Float

    private val rot = FloatArray(stepCount * 12)
    private val testX = FloatArray(stepCount)
    private val testY = FloatArray(stepCount)

    init {
        val tall = h > w
        val a = if (tall) h else w
        val b = if (tall) w else h
        length = a
        span = b
        val halfA = a / 2f
        val halfB = b / 2f
        // Canonical (nose at +x') -> model. Tall sheets fold along their height (nose pointing down).
        fun mx(x: Float, y: Float) = if (tall) -y else x
        fun my(x: Float, y: Float) = if (tall) x else y
        noseX = mx(1f, 0f); noseY = my(1f, 0f)
        val c225 = cos(PI_F / 8f)
        val s225 = sin(PI_F / 8f)
        val s45 = sqrt(0.5f)
        val keel = 0.47f * PI_F
        val dihedral = 0.045f * PI_F
        // set(step, qx', qy', dx', dy', testx', testy', towardViewer, target, flat)
        fun set(k: Int, cqx: Float, cqy: Float, cdx: Float, cdy: Float, tx: Float, ty: Float, toward: Boolean, target: Float, isFlat: Boolean, restAngle: Float = 0f, canonical: Boolean = true) {
            val q0 = if (canonical) mx(cqx, cqy) else cqx
            val q1 = if (canonical) my(cqx, cqy) else cqy
            var d0 = if (canonical) mx(cdx, cdy) else cdx
            var d1 = if (canonical) my(cdx, cdy) else cdy
            val l = sqrt(d0 * d0 + d1 * d1)
            d0 /= l; d1 /= l
            val t0 = if (canonical) mx(tx, ty) else tx
            val t1 = if (canonical) my(tx, ty) else ty
            qx[k] = q0; qy[k] = q1; dx[k] = d0; dy[k] = d1
            testX[k] = t0; testY[k] = t1
            val side = d0 * (t1 - q1) - d1 * (t0 - q0)
            val wantZ = if (toward) -1f else 1f
            sense[k] = wantZ * (if (side >= 0f) 1f else -1f)
            folded[k] = target
            rest[k] = restAngle
            flat[k] = isFlat
            used[k] = true
        }
        val hasMargins = !tall && margin > 0.5f
        if (hasMargins) {
            // The margins start folded flat behind the band and swing out (model coords, not canonical).
            set(M1, 0f, -h / 2f + margin, 1f, 0f, 0f, -h / 2f, toward = false, target = 0f, isFlat = true, restAngle = PI_F, canonical = false)
            set(M2, 0f, h / 2f - margin, 1f, 0f, 0f, h / 2f, toward = false, target = 0f, isFlat = true, restAngle = PI_F, canonical = false)
            // Taller than the band: the outer part is folded once more (behind its inner panel), so at rest the whole
            // margin still hides exactly behind the band.
            val band = h - 2f * margin
            if (margin > band + 0.5f) {
                val outer = margin - band
                set(M3, 0f, -h / 2f + outer, 1f, 0f, 0f, -h / 2f, toward = false, target = 0f, isFlat = true, restAngle = PI_F, canonical = false)
                set(M4, 0f, h / 2f - outer, 1f, 0f, 0f, h / 2f, toward = false, target = 0f, isFlat = true, restAngle = PI_F, canonical = false)
            }
        }
        set(A, halfA, 0f, -s45, -s45, halfA, -halfB, true, PI_F, true)
        set(B, halfA, 0f, -s45, s45, halfA, halfB, true, PI_F, true)
        set(C, halfA, 0f, -c225, -s225, halfA - 0.5f * halfB, -10f * b, true, PI_F, true)
        set(D, halfA, 0f, -c225, s225, halfA - 0.5f * halfB, 10f * b, true, PI_F, true)
        set(E1, 0f, 0f, 1f, 0f, 0f, -halfB, true, keel, false)
        set(E2, 0f, 0f, 1f, 0f, 0f, halfB, true, keel, false)
        // Wing creases: nearly parallel to the centre, the keel deeper at the tail (as hand-folded darts are).
        val wnx = halfA - 0.10f * a
        set(W1, wnx, -0.03f * b, -halfA - wnx, -0.12f * b, 0f, -10f * b, false, keel - dihedral, false)
        set(W2, wnx, 0.03f * b, -halfA - wnx, 0.12f * b, 0f, 10f * b, false, keel - dihedral, false)
        buildPieces(hasMargins)
        ballR = 0.165f * sqrt(w * h)
        // Centroid of the finished plane (area-weighted over pieces).
        val angles = FloatArray(stepCount) { if (used[it]) folded[it] else 0f }
        val m = FloatArray(pieceCount * 12)
        eval(angles, m)
        var sx = 0f; var sy = 0f; var sz = 0f; var sa = 0f
        for (i in 0 until pieceCount) {
            val area = polygonArea(i)
            var px = 0f; var py = 0f
            val n = (polyStart[i + 1] - polyStart[i]) / 2
            for (j in 0 until n) { px += poly[polyStart[i] + 2 * j]; py += poly[polyStart[i] + 2 * j + 1] }
            px /= n; py /= n
            val o = i * 12
            sx += area * (m[o] * px + m[o + 1] * py + m[o + 3])
            sy += area * (m[o + 4] * px + m[o + 5] * py + m[o + 7])
            sz += area * (m[o + 8] * px + m[o + 9] * py + m[o + 11])
            sa += area
        }
        planeCx = sx / sa; planeCy = sy / sa; planeCz = sz / sa
    }

    private fun buildPieces(hasMargins: Boolean) {
        // Pieces as growable lists while building (once per delete, off the frame path).
        val polys = ArrayList<FloatArray>()
        val members = ArrayList<Int>()
        // Placement of each piece: original -> current flat frame, 2D affine (a b c / d e f).
        val places = ArrayList<FloatArray>()
        polys += floatArrayOf(-w / 2f, -h / 2f, w / 2f, -h / 2f, w / 2f, h / 2f, -w / 2f, h / 2f)
        members += 0
        places += floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f)
        val splitOrder = intArrayOf(M1, M2, M3, M4, A, B, C, D, E1, E2, W1, W2)
        for (k in splitOrder) {
            if (!used[k]) continue
            val n0 = polys.size
            for (i in 0 until n0) {
                val p = polys[i]
                val pl = places[i]
                val (front, back) = clip(p, pl, k)
                if (front == null || back == null) {
                    // Wholly on one side.
                    if (back == null) { members[i] = members[i] or (1 shl k); reflectIfFlat(k, pl) }
                    continue
                }
                // back = stays, front = moves.
                polys[i] = back
                polys += front
                members += members[i] or (1 shl k)
                val npl = pl.copyOf()
                reflectIfFlat(k, npl)
                places += npl
            }
        }
        pieceCount = polys.size
        polyStart = IntArray(pieceCount + 1)
        var total = 0
        for (i in 0 until pieceCount) { polyStart[i] = total; total += polys[i].size }
        polyStart[pieceCount] = total
        poly = FloatArray(total)
        member = IntArray(pieceCount)
        bias = FloatArray(pieceCount)
        inBand = BooleanArray(pieceCount)
        for (i in 0 until pieceCount) {
            polys[i].copyInto(poly, polyStart[i])
            member[i] = members[i]
            var b = 0f
            for (k in intArrayOf(A, B, C, D)) if (members[i] and (1 shl k) != 0) b += 1f
            if (members[i] and MarginBits != 0) b -= 1f
            bias[i] = b
            inBand[i] = !hasMargins || members[i] and MarginBits == 0
        }
    }

    /** Only flat folds (A..D) change the flat frame later creases are drawn in; margins end unfolded (identity). */
    private fun reflectIfFlat(k: Int, pl: FloatArray) {
        if (k != A && k != B && k != C && k != D) return
        // Reflect across the line (q, d) in the current flat frame: p' = q + 2 (d.(p-q)) d - (p-q).
        val qx0 = qx[k]; val qy0 = qy[k]; val d0 = dx[k]; val d1 = dy[k]
        // Linear part L = 2 d d^T - I, translation t = q - L q.
        val l00 = 2f * d0 * d0 - 1f; val l01 = 2f * d0 * d1; val l10 = l01; val l11 = 2f * d1 * d1 - 1f
        val tx = qx0 - (l00 * qx0 + l01 * qy0)
        val ty = qy0 - (l10 * qx0 + l11 * qy0)
        val a = pl[0]; val b = pl[1]; val c = pl[2]; val d = pl[3]; val e = pl[4]; val f = pl[5]
        pl[0] = l00 * a + l01 * d; pl[1] = l00 * b + l01 * e; pl[2] = l00 * c + l01 * f + tx
        pl[3] = l10 * a + l11 * d; pl[4] = l10 * b + l11 * e; pl[5] = l10 * c + l11 * f + ty
    }

    /** Cuts polygon [p] (original coords, placement [pl]) by step [k]'s line: (moving part, staying part). */
    private fun clip(p: FloatArray, pl: FloatArray, k: Int): Pair<FloatArray?, FloatArray?> {
        val n = p.size / 2
        val sv = FloatArray(n)
        val testSide = dx[k] * (testY[k] - qy[k]) - dy[k] * (testX[k] - qx[k])
        val sgn = if (testSide >= 0f) 1f else -1f
        var pos = 0
        var neg = 0
        for (i in 0 until n) {
            val x = p[2 * i]; val y = p[2 * i + 1]
            val fx = pl[0] * x + pl[1] * y + pl[2]
            val fy = pl[3] * x + pl[4] * y + pl[5]
            val s = (dx[k] * (fy - qy[k]) - dy[k] * (fx - qx[k])) * sgn
            sv[i] = s
            if (s > EPS) pos++ else if (s < -EPS) neg++
        }
        if (neg == 0 && pos > 0) return onlyMoving(p)
        if (pos == 0) return Pair(null, p)
        val mv = ArrayList<Float>(2 * n + 4)
        val st = ArrayList<Float>(2 * n + 4)
        for (i in 0 until n) {
            val j = (i + 1) % n
            val xi = p[2 * i]; val yi = p[2 * i + 1]
            val si = sv[i]; val sj = sv[j]
            if (si >= -EPS) { mv += xi; mv += yi }
            if (si <= EPS) { st += xi; st += yi }
            if ((si > EPS && sj < -EPS) || (si < -EPS && sj > EPS)) {
                val t = si / (si - sj)
                val x = xi + (p[2 * j] - xi) * t
                val y = yi + (p[2 * j + 1] - yi) * t
                mv += x; mv += y; st += x; st += y
            }
        }
        val a = if (mv.size >= 6 && area(mv) > 0.5f) mv.toFloatArray() else null
        val b = if (st.size >= 6 && area(st) > 0.5f) st.toFloatArray() else null
        if (a == null) return Pair(null, p)
        if (b == null) return onlyMoving(p)
        return Pair(a, b)
    }

    /** Marker for "the whole polygon moves": (p, null) is read as all-moving by the caller. */
    private fun onlyMoving(p: FloatArray): Pair<FloatArray?, FloatArray?> = Pair(p, null)

    private fun area(l: List<Float>): Float {
        var s = 0f
        val n = l.size / 2
        for (i in 0 until n) {
            val j = (i + 1) % n
            s += l[2 * i] * l[2 * j + 1] - l[2 * j] * l[2 * i + 1]
        }
        return kotlin.math.abs(s) / 2f
    }

    fun polygonArea(i: Int): Float {
        var s = 0f
        val o = polyStart[i]
        val n = (polyStart[i + 1] - o) / 2
        for (a in 0 until n) {
            val b = (a + 1) % n
            s += poly[o + 2 * a] * poly[o + 2 * b + 1] - poly[o + 2 * b] * poly[o + 2 * a + 1]
        }
        return kotlin.math.abs(s) / 2f
    }

    /**
     * Each piece's rigid transform (3x4, model -> folded model) for the step [angles] (radians, rest = [rest]),
     * written into out[i * 12 ..]. Allocation-free.
     */
    fun eval(angles: FloatArray, out: FloatArray) {
        for (k in 0 until stepCount) {
            val o = k * 12
            if (!used[k] || angles[k] == 0f) { setIdentity34(rot, o); continue }
            // R about the axis (dx, dy, 0) through (qx, qy, 0): [R | q - R q].
            val ang = sense[k] * angles[k]
            val c = cos(ang)
            val s = sin(ang)
            val ax = dx[k]; val ay = dy[k]
            val t = 1f - c
            val r00 = t * ax * ax + c; val r01 = t * ax * ay; val r02 = s * ay
            val r10 = t * ax * ay; val r11 = t * ay * ay + c; val r12 = -s * ax
            val r20 = -s * ay; val r21 = s * ax; val r22 = c
            val q0 = qx[k]; val q1 = qy[k]
            rot[o] = r00; rot[o + 1] = r01; rot[o + 2] = r02; rot[o + 3] = q0 - (r00 * q0 + r01 * q1)
            rot[o + 4] = r10; rot[o + 5] = r11; rot[o + 6] = r12; rot[o + 7] = q1 - (r10 * q0 + r11 * q1)
            rot[o + 8] = r20; rot[o + 9] = r21; rot[o + 10] = r22; rot[o + 11] = -(r20 * q0 + r21 * q1)
        }
        for (i in 0 until pieceCount) {
            val o = i * 12
            setIdentity34(out, o)
            val mem = member[i]
            for (k in composeOrder) {
                if (mem and (1 shl k) == 0 || !used[k] || angles[k] == 0f) continue
                compose(rot, k * 12, out, o)
            }
        }
    }

    /** m[mo] = r[ro] . m[mo] for 3x4 rigid transforms. */
    private fun compose(r: FloatArray, ro: Int, m: FloatArray, mo: Int) {
        for (col in 0 until 4) {
            val a0 = m[mo + col]; val a1 = m[mo + 4 + col]; val a2 = m[mo + 8 + col]
            val add = if (col == 3) 1f else 0f
            m[mo + col] = r[ro] * a0 + r[ro + 1] * a1 + r[ro + 2] * a2 + r[ro + 3] * add
            m[mo + 4 + col] = r[ro + 4] * a0 + r[ro + 5] * a1 + r[ro + 6] * a2 + r[ro + 7] * add
            m[mo + 8 + col] = r[ro + 8] * a0 + r[ro + 9] * a1 + r[ro + 10] * a2 + r[ro + 11] * add
        }
    }

    /** The piece holding sheet point (x, y) (model px), or -1. */
    fun pieceAt(x: Float, y: Float): Int {
        for (i in 0 until pieceCount) {
            val o = polyStart[i]
            val n = (polyStart[i + 1] - o) / 2
            var inside = true
            var sign = 0f
            for (a in 0 until n) {
                val b = (a + 1) % n
                val cx = (poly[o + 2 * b] - poly[o + 2 * a]) * (y - poly[o + 2 * a + 1]) - (poly[o + 2 * b + 1] - poly[o + 2 * a + 1]) * (x - poly[o + 2 * a])
                if (kotlin.math.abs(cx) < 1e-3f) continue
                if (sign == 0f) sign = if (cx > 0f) 1f else -1f else if (cx * sign < 0f) { inside = false; break }
            }
            if (inside) return i
        }
        return -1
    }

    companion object {
        const val M1 = 0
        const val M2 = 1
        const val A = 2
        const val B = 3
        const val C = 4
        const val D = 5
        const val E1 = 6
        const val E2 = 7
        const val W1 = 8
        const val W2 = 9
        const val M3 = 10
        const val M4 = 11
        const val MarginBits = (1 shl M1) or (1 shl M2) or (1 shl M3) or (1 shl M4)

        fun isMargin(k: Int) = k == M1 || k == M2 || k == M3 || k == M4
        private const val EPS = 1e-3f
    }
}
