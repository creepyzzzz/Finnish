package com.finnish.app.ui.components.paperplane

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * v0.44.0 Paper Plane: small allocation-free math shared by the fold model, the crumple mesh and the physics.
 * Pure Kotlin (no Android), so it is unit-testable on the JVM. 3x3 matrices are row-major FloatArray(9) slices,
 * 3x4 rigid transforms are FloatArray(12) slices (rows: r00 r01 r02 tx | r10 r11 r12 ty | r20 r21 r22 tz).
 */

internal const val PI_F = PI.toFloat()

internal fun clamp01(x: Float) = if (x < 0f) 0f else if (x > 1f) 1f else x

internal fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

internal fun smoothstep(e0: Float, e1: Float, x: Float): Float {
    val t = clamp01((x - e0) / (e1 - e0))
    return t * t * (3f - 2f * t)
}

/** Angular frequency of a spring whose undamped period is [response] seconds (Apple's "response"). */
internal fun omegaOf(response: Float) = 2f * PI_F / response

/**
 * Exact step of a damped linear spring x'' = -w^2 (x - target) - 2 z w x' over [h] seconds (closed form, so it is
 * exact for any step and stable at any stiffness). Reads and writes s[ix] (position) and s[iv] (velocity).
 */
internal fun springStep(s: FloatArray, ix: Int, iv: Int, target: Float, w: Float, z: Float, h: Float) {
    val y0 = s[ix] - target
    val v0 = s[iv]
    if (y0 == 0f && v0 == 0f) return
    val y: Float
    val v: Float
    if (z < 0.999f) {
        val wd = w * sqrt(1f - z * z)
        val e = exp(-z * w * h)
        val c = cos(wd * h)
        val sn = sin(wd * h)
        y = e * (y0 * c + (v0 + z * w * y0) / wd * sn)
        v = e * (v0 * c - (z * w * v0 + w * w * y0) / wd * sn)
    } else if (z <= 1.001f) {
        val e = exp(-w * h)
        val b = v0 + w * y0
        y = (y0 + b * h) * e
        v = (v0 - w * b * h) * e
    } else {
        val q = sqrt(z * z - 1f)
        val r1 = -w * (z - q)
        val r2 = -w * (z + q)
        val c1 = (v0 - r2 * y0) / (r1 - r2)
        val c2 = y0 - c1
        val e1 = exp(r1 * h)
        val e2 = exp(r2 * h)
        y = c1 * e1 + c2 * e2
        v = c1 * r1 * e1 + c2 * r2 * e2
    }
    s[ix] = target + y
    s[iv] = v
}

/** Writes the rotation by [angle] about unit axis (ax, ay, az) into m[o..o+8] (Rodrigues). */
internal fun rotation(m: FloatArray, o: Int, ax: Float, ay: Float, az: Float, angle: Float) {
    val c = cos(angle)
    val s = sin(angle)
    val t = 1f - c
    m[o] = t * ax * ax + c; m[o + 1] = t * ax * ay - s * az; m[o + 2] = t * ax * az + s * ay
    m[o + 3] = t * ax * ay + s * az; m[o + 4] = t * ay * ay + c; m[o + 5] = t * ay * az - s * ax
    m[o + 6] = t * ax * az - s * ay; m[o + 7] = t * ay * az + s * ax; m[o + 8] = t * az * az + c
}

internal fun setIdentity3(m: FloatArray, o: Int) {
    for (i in 0 until 9) m[o + i] = 0f
    m[o] = 1f; m[o + 4] = 1f; m[o + 8] = 1f
}

internal fun setIdentity34(m: FloatArray, o: Int) {
    for (i in 0 until 12) m[o + i] = 0f
    m[o] = 1f; m[o + 5] = 1f; m[o + 10] = 1f
}

/** out = a * b (3x3, row-major); out must not alias a or b. */
internal fun mul3(a: FloatArray, ao: Int, b: FloatArray, bo: Int, out: FloatArray, oo: Int) {
    for (r in 0 until 3) for (c in 0 until 3) {
        out[oo + r * 3 + c] = a[ao + r * 3] * b[bo + c] + a[ao + r * 3 + 1] * b[bo + 3 + c] + a[ao + r * 3 + 2] * b[bo + 6 + c]
    }
}

/**
 * Re-orthonormalises the rotation m[o..o+8] (Gram-Schmidt on its rows), so an integrated attitude never drifts
 * into a shear.
 */
internal fun orthonormalize(m: FloatArray, o: Int) {
    var l = sqrt(m[o] * m[o] + m[o + 1] * m[o + 1] + m[o + 2] * m[o + 2])
    m[o] /= l; m[o + 1] /= l; m[o + 2] /= l
    val d = m[o] * m[o + 3] + m[o + 1] * m[o + 4] + m[o + 2] * m[o + 5]
    m[o + 3] -= d * m[o]; m[o + 4] -= d * m[o + 1]; m[o + 5] -= d * m[o + 2]
    l = sqrt(m[o + 3] * m[o + 3] + m[o + 4] * m[o + 4] + m[o + 5] * m[o + 5])
    m[o + 3] /= l; m[o + 4] /= l; m[o + 5] /= l
    m[o + 6] = m[o + 1] * m[o + 5] - m[o + 2] * m[o + 4]
    m[o + 7] = m[o + 2] * m[o + 3] - m[o] * m[o + 5]
    m[o + 8] = m[o] * m[o + 4] - m[o + 1] * m[o + 3]
}

/**
 * Axis-angle of the rotation that takes [r] to [t] (E = T * R^T), written as axis * angle into out[0..2].
 * Used for orientation springs: the torque points along it.
 */
internal fun rotationError(t: FloatArray, to: Int, r: FloatArray, ro: Int, scratch: FloatArray, out: FloatArray) {
    // scratch = T * R^T
    for (i in 0 until 3) for (j in 0 until 3) {
        scratch[i * 3 + j] = t[to + i * 3] * r[ro + j * 3] + t[to + i * 3 + 1] * r[ro + j * 3 + 1] + t[to + i * 3 + 2] * r[ro + j * 3 + 2]
    }
    val tr = scratch[0] + scratch[4] + scratch[8]
    val cosA = ((tr - 1f) * 0.5f).coerceIn(-1f, 1f)
    val angle = acos(cosA)
    var x = scratch[7] - scratch[5]
    var y = scratch[2] - scratch[6]
    var z = scratch[3] - scratch[1]
    val len = sqrt(x * x + y * y + z * z)
    if (angle < 1e-5f) {
        out[0] = 0f; out[1] = 0f; out[2] = 0f
        return
    }
    if (len < 1e-6f) {
        // ~180 degrees: take the axis from the diagonal.
        x = sqrt(((scratch[0] + 1f) * 0.5f).coerceAtLeast(0f))
        y = sqrt(((scratch[4] + 1f) * 0.5f).coerceAtLeast(0f))
        z = sqrt(((scratch[8] + 1f) * 0.5f).coerceAtLeast(0f))
        val l2 = sqrt(x * x + y * y + z * z).coerceAtLeast(1e-6f)
        out[0] = x / l2 * angle; out[1] = y / l2 * angle; out[2] = z / l2 * angle
        return
    }
    out[0] = x / len * angle; out[1] = y / len * angle; out[2] = z / len * angle
}

/** Deterministic per-delete randomness (xorshift32), so every delete differs but a run is reproducible. */
internal class PaperRandom(seed: Int) {
    private var s = if (seed == 0) 0x2545F491 else seed

    fun nextInt(): Int {
        var x = s
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        s = x
        return x
    }

    /** Uniform in [0, 1). */
    fun next(): Float = (nextInt() ushr 8) / 16777216f

    /** Uniform in [-1, 1). */
    fun signed(): Float = next() * 2f - 1f
}

/** Smooth value noise on a lattice with per-delete random gradients, in [-1, 1]. Cheap, allocation-free. */
internal class PaperNoise(rnd: PaperRandom) {
    private val g = FloatArray(512) { rnd.signed() }

    private fun h(ix: Int, iy: Int): Float = g[((ix * 73856093) xor (iy * 19349663)) and 511]

    fun at(x: Float, y: Float): Float {
        val fx = kotlin.math.floor(x)
        val fy = kotlin.math.floor(y)
        val ix = fx.toInt()
        val iy = fy.toInt()
        val tx = x - fx
        val ty = y - fy
        val sx = tx * tx * (3f - 2f * tx)
        val sy = ty * ty * (3f - 2f * ty)
        val a = mix(h(ix, iy), h(ix + 1, iy), sx)
        val b = mix(h(ix, iy + 1), h(ix + 1, iy + 1), sx)
        return mix(a, b, sy)
    }

    /** Two octaves. */
    fun fbm(x: Float, y: Float): Float = at(x, y) * 0.68f + at(x * 2.13f + 17.1f, y * 2.13f - 9.3f) * 0.32f
}

internal fun absf(x: Float) = abs(x)

/** C2 ease 6u^5 - 15u^4 + 10u^3 (zero velocity AND acceleration at both ends): jerk-limited hand-offs. */
internal fun smootherstep(u: Float): Float {
    val t = clamp01(u)
    return t * t * t * (t * (t * 6f - 15f) + 10f)
}

/**
 * v0.44.2 jerk-limited tracking spring. The raw [target] (which may jump: a new stage, a new place) first runs
 * through a critically damped pre-filter (f[fi] position, f[fvi] velocity, angular frequency [wf]); the value then
 * follows that moving filtered target with a damped spring:
 *   x'' = w^2 (fp - x) - 2 z w x'.
 * Two cascaded second-order stages: a step in the target gives a continuous acceleration (no kink in the velocity, no
 * acceleration step) and, critically damped, no overshoot. [seedTrack] places the filter so that the spring's force
 * equals the value's current acceleration: a hand-off to a new controller adds no force step. Semi-implicit Euler over [n] sub-steps (w * h / n stays below 0.2 for every response used, so it is stable).
 */
internal fun trackStep(
    x: FloatArray, ix: Int, iv: Int, f: FloatArray, fi: Int, fvi: Int,
    target: Float, w: Float, z: Float, wf: Float, h: Float, n: Int = 4,
) {
    val dt = h / n
    var fp = f[fi]; var fv = f[fvi]
    var p = x[ix]; var v = x[iv]
    val w2 = w * w; val wf2 = wf * wf; val zw2 = 2f * z * w; val wf2d = 2f * wf
    for (k in 0 until n) {
        fv += (wf2 * (target - fp) - wf2d * fv) * dt
        fp += fv * dt
        v += (w2 * (fp - p) - zw2 * v) * dt
        p += v * dt
    }
    f[fi] = fp; f[fvi] = fv
    x[ix] = p; x[iv] = v
}

/**
 * Starts a tracker's filter where the value's own motion is: fp is placed so that w^2 (fp - x) - 2 z w v equals the
 * value's acceleration [a0] now (w, z of the tracker that takes over), fv = v. The hand-off adds no force step.
 */
internal fun seedTrack(x: FloatArray, ix: Int, iv: Int, f: FloatArray, fi: Int, fvi: Int, w: Float = 0f, z: Float = 1f, a0: Float = 0f) {
    val v = x[iv]
    f[fi] = if (w > 0f) x[ix] + (a0 + 2f * z * w * v) / (w * w) else x[ix]
    f[fvi] = v
}
