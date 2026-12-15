// Copyright 2026, mochi-compose contributors
// SPDX-License-Identifier: Apache-2.0
//
// Adapted for Finnish (v0.11.0) from Mochi Compose `picker/WheelGeometry.kt` (feice11/mochi-compose b22d6a5,
// Apache License 2.0): the drum is turned sideways (days run left to right), not cyclic, and projected with a
// pinhole camera instead of rotationX, plus a centre bulge. snap / hapticIndex / rubberBand are Mochi's.

package com.basharat.neet.ui.today

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin

/**
 * Geometry of the date wheel. The scroll position `offset` (px) = centre day index x [itemPx]; scrolling to later
 * days makes it bigger. Day i sits on a vertical cylinder of radius R at the angle θ = (i·w − offset) / R, seen by a
 * pinhole camera D in front of the drum's front face.
 */
internal object DayWheelGeometry {
    /** Angle of the outermost visible day (80°: edge cards become thin slivers, nicer than a hard 90°). */
    const val ThetaMax = 1.396f

    /** Camera distance in drum radii (smaller = stronger perspective). */
    const val CameraRadii = 3f

    /** Centre bulge: +14 % at the centre, Gaussian in day units (σ 3), so there is no kink as days pass through. */
    const val Bulge = 0.14f
    private const val BulgeSigma = 3f

    private const val HapticHysteresis = 0.56f

    fun centerIndex(offset: Float, itemPx: Float): Int = if (itemPx <= 0f) 0 else (offset / itemPx).roundToInt()

    fun maxOffset(count: Int, itemPx: Float): Float = if (itemPx <= 0f) 0f else (count - 1).coerceAtLeast(0) * itemPx

    fun snap(target: Float, itemPx: Float, count: Int): Float {
        if (itemPx <= 0f || count <= 0) return 0f
        return (target / itemPx).roundToInt().coerceIn(0, count - 1) * itemPx
    }

    /** Mochi's tick index: clamped to real days (no fake ticks in the rubber band) with 0.56 hysteresis. */
    fun hapticIndex(offset: Float, itemPx: Float, count: Int, previous: Int): Int {
        if (count <= 0 || itemPx <= 0f) return 0
        val pos = (offset / itemPx).coerceIn(0f, (count - 1).toFloat())
        val nearest = pos.roundToInt()
        if (previous == Int.MIN_VALUE) return nearest
        return if (nearest != previous && abs(pos - previous) >= HapticHysteresis) nearest else previous
    }

    /** iOS rubber band past the ends (c = 0.55), Mochi's. */
    fun rubberBand(raw: Float, min: Float, max: Float, extentPx: Float): Float = when {
        raw < min -> min - band(min - raw, extentPx)
        raw > max -> max + band(raw - max, extentPx)
        else -> raw
    }

    private fun band(over: Float, extent: Float): Float {
        if (extent <= 0f) return 0f
        return (1f - 1f / (over * 0.55f / extent + 1f)) * extent
    }

    /**
     * Sizes for a viewport [widthPx] wide showing [visible] days (odd): returns (radius, itemPx) so the outermost
     * visible day's centre lands at the viewport edge after perspective.
     */
    fun layout(widthPx: Float, visible: Int): Pair<Float, Float> {
        val k = ((visible - 1) / 2).coerceAtLeast(1)
        val alpha = ThetaMax / k
        val p = CameraRadii / (CameraRadii + 1f - cos(ThetaMax))
        val radius = (widthPx / 2f) / (sin(ThetaMax) * p)
        return radius to alpha * radius
    }

    /** Bulge factor for a day [delta] px from the centre. [relax] 0..1 flattens it during a fast spin. */
    fun bulge(delta: Float, itemPx: Float, relax: Float): Float {
        val u = delta / itemPx
        return 1f + Bulge * (1f - relax) * exp(-u * u * BulgeSigma)
    }

    /** Sideways push so the bulged centre card does not overlap its neighbours. */
    fun push(delta: Float, itemPx: Float, cardPx: Float, relax: Float): Float {
        val u = delta / itemPx
        return sign(delta) * Bulge * (1f - relax) * cardPx * 0.5f * (1f - exp(-u * u * BulgeSigma))
    }

    /**
     * Projects a point of a card tangent to the drum. The card's centre is at angle [theta]; [along] is the distance
     * along the card's width from its centre (px), [y] the height from the centre line. Writes screen (x, y) relative
     * to the viewport centre into [out] at [at].
     */
    fun project(theta: Float, radius: Float, along: Float, y: Float, out: FloatArray, at: Int) {
        val c = cos(theta)
        val s = sin(theta)
        val x3 = radius * s + along * c
        val z3 = radius * (1f - c) + along * s
        val d = CameraRadii * radius
        val p = d / (d + z3).coerceAtLeast(d * 0.2f)
        out[at] = x3 * p
        out[at + 1] = y * p
    }

    /** Screen x (from the viewport centre) of the centre of the day at [delta]. */
    fun centerX(delta: Float, radius: Float, itemPx: Float, cardPx: Float, relax: Float): Float {
        val theta = delta / radius
        val c = cos(theta)
        val d = CameraRadii * radius
        val p = d / (d + radius * (1f - c))
        return radius * sin(theta) * p + push(delta, itemPx, cardPx, relax)
    }

    /** Which day a tap at [xFromCenter] hits: the visible day whose projected centre is nearest. */
    fun tapDelta(xFromCenter: Float, offset: Float, radius: Float, itemPx: Float, cardPx: Float): Int {
        if (radius <= 0f || itemPx <= 0f) return 0
        val c = (offset / itemPx).roundToInt()
        var best = 0
        var bestDist = Float.MAX_VALUE
        for (k in -6..6) {
            val delta = (c + k) * itemPx - offset
            if (abs(delta / radius) >= ThetaMax) continue
            val d = abs(centerX(delta, radius, itemPx, cardPx, 0f) - xFromCenter)
            if (d < bestDist) {
                bestDist = d
                best = c + k
            }
        }
        return best - c
    }
}
