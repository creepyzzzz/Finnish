package com.basharat.neet.ui.components

import androidx.compose.runtime.Immutable
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.tan

/**
 * "The pond keeps time" (v0.30.0, creative moment #10). The Syllabus pond's light follows the sun: a pink blush around
 * sunrise, warm gold in the hour before sunset, deep blue with the moon's reflection at night, and from midnight to
 * 4:30 the koi slow right down (resting), a quiet hint that it is time to sleep.
 *
 * Sun times without location: the standard sunrise equation for latitude [Lat] (30 N, the middle of India) and the
 * day of the year, with solar noon taken from the phone's UTC offset (longitude = offset x 15 deg, so IST = 82.5 E).
 * Good to about half an hour across India, which is all a tint needs.
 */
@Immutable
data class PondLight(
    /** 0..1 pink blush, peaks at sunrise. */
    val dawn: Float = 0f,
    /** 0..1 warm gold, the hour before sunset. */
    val golden: Float = 0f,
    /** 0..1 night blue (and the moon). */
    val night: Float = 0f,
    /** 0..1 how sleepy the koi are (midnight to 4:30, easing in and out). */
    val sleepy: Float = 0f,
) {
    companion object { val Day = PondLight() }
}

object PondClock {
    private const val Lat = 30.0

    fun light(now: LocalDateTime = LocalDateTime.now()): PondLight {
        val n = now.dayOfYear
        val decl = -23.44 * cos(2 * PI * (n + 10) / 365.0) * PI / 180.0
        val phi = Lat * PI / 180.0
        val cosH = (-tan(phi) * tan(decl)).coerceIn(-1.0, 1.0)
        val dayHours = 2 * acos(cosH) * 180.0 / PI / 15.0
        val offsetH = ZoneId.systemDefault().rules.getOffset(now).totalSeconds / 3600.0
        // Solar noon: 12:00 at the zone's own meridian, plus the equation of time's rough mean (~0).
        val zoneMeridian = Math.round(offsetH).toDouble() * 15.0
        val lon = offsetH * 15.0
        val noon = 12.0 + (zoneMeridian - lon) / 15.0
        val sunrise = (noon - dayHours / 2) * 60.0
        val sunset = (noon + dayHours / 2) * 60.0
        val m = now.hour * 60.0 + now.minute + now.second / 60.0

        fun bump(center: Double, before: Double, after: Double): Float {
            val d = m - center
            val x = if (d < 0) -d / before else d / after
            return if (x >= 1.0) 0f else (0.5 + 0.5 * cos(PI * x)).toFloat()
        }
        val dawn = bump(sunrise, 50.0, 45.0)
        val golden = bump(sunset - 30.0, 50.0, 40.0)
        // Night: full from 50 min after sunset to 50 min before sunrise, easing over 40 min each side.
        val night = when {
            m >= sunset + 50 || m <= sunrise - 50 -> 1f
            m > sunset + 10 -> ((m - (sunset + 10)) / 40.0).toFloat()
            m < sunrise - 10 -> (((sunrise - 10) - m) / 40.0).toFloat()
            else -> 0f
        }.coerceIn(0f, 1f)
        val sleepy = when {
            m < 20 -> (m / 20.0).toFloat() // eases in after midnight
            m < 250 -> 1f
            m < 270 -> ((270 - m) / 20.0).toFloat() // wakes by 4:30
            else -> 0f
        }.coerceIn(0f, 1f)
        return PondLight(dawn, golden, night, sleepy)
    }
}
