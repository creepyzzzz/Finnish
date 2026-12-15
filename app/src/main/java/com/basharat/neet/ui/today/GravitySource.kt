package com.basharat.neet.ui.today

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.tan

/**
 * One shared, ref-counted gravity reading for the date wheel's liquid (v0.11.0). Registered only while a wheel is
 * on screen, the app is resumed and Reduce motion is off; unregistered on the last release. Prefers the fused
 * TYPE_GRAVITY sensor, falls back to the accelerometer with a low-pass filter (alpha 0.85, about 0.12 s).
 * Values are plain @Volatile fields, never Compose state, so sensor events never recompose anything; the wheel's
 * frame loop reads [slope] and is woken through [listeners] only when the tilt really moved.
 */
internal object GravitySource : SensorEventListener {
    private var refs = 0
    private var manager: SensorManager? = null
    private var windowManager: WindowManager? = null
    private var lowPass = false

    @Volatile private var gx = 0f
    @Volatile private var gy = 9.81f
    @Volatile private var hasData = false
    @Volatile private var lastNotified = 0f

    /** Called (sensor thread = main) when the target slope changed by more than 0.01. */
    val listeners = java.util.concurrent.CopyOnWriteArraySet<() -> Unit>()

    /**
     * Where a world-level liquid surface sits in screen terms: dy/dx in screen pixels (y down). Positive = the right
     * side is lower. Phone held upright = 0; phone flat on a table = fades to 0 (no clear "down" in the screen plane).
     */
    fun slope(): Float {
        if (!hasData) return 0f
        val x = gx
        val y = gy
        val planar = hypot(x, y)
        if (planar < 1.5f) return 0f
        // Angle of "up" in the screen plane; the surface is perpendicular to it.
        val phi = atan2(-x, y).coerceIn(-0.62f, 0.62f) // about ±35°
        val s = -tan(phi)
        val weight = ((planar - 1.5f) / 3.5f).coerceIn(0f, 1f) // smooth fade as the phone lies flat
        return (s * weight).coerceIn(-0.7f, 0.7f)
    }

    fun acquire(context: Context) {
        refs++
        if (refs > 1) return
        val app = context.applicationContext
        val sm = app.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        manager = sm
        windowManager = app.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        val gravity = sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
        val sensor = gravity ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        lowPass = gravity == null
        hasData = false
        sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    fun release() {
        refs = (refs - 1).coerceAtLeast(0)
        if (refs > 0) return
        manager?.unregisterListener(this)
        manager = null
        hasData = false
    }

    @Suppress("DEPRECATION")
    private fun rotation(): Int = try {
        windowManager?.defaultDisplay?.rotation ?: Surface.ROTATION_0
    } catch (_: Throwable) {
        Surface.ROTATION_0
    }

    override fun onSensorChanged(event: SensorEvent) {
        val vx = event.values[0]
        val vy = event.values[1]
        // Device axes -> screen axes for the current display rotation.
        val (sx, sy) = when (rotation()) {
            Surface.ROTATION_90 -> -vy to vx
            Surface.ROTATION_180 -> -vx to -vy
            Surface.ROTATION_270 -> vy to -vx
            else -> vx to vy
        }
        if (lowPass && hasData) {
            gx = 0.85f * gx + 0.15f * sx
            gy = 0.85f * gy + 0.15f * sy
        } else {
            gx = sx
            gy = sy
        }
        hasData = true
        val s = slope()
        if (abs(s - lastNotified) > 0.01f) {
            lastNotified = s
            listeners.forEach { it() }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
