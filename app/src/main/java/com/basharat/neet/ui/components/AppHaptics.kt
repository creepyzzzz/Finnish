package com.basharat.neet.ui.components

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * v0.14.0: only active when Settings > Vibration is on (off by default) AND "Vibration: ignore phone settings" is on.
 * v0.13.0 "Haptics: ignore phone settings" (Settings > Motion & Haptics, on by default): the app's own key haptics
 * sent straight to the Vibrator, so they fire on silent and do not depend on the system touch-vibration switch or the
 * view's haptic-feedback setting (ColorOS made Mochi's view / O-Haptics routes weak or absent).
 * Effects, clearly felt: [Kind.Tick] / [Kind.Click] / [Kind.Heavy] = composition primitive TICK / CLICK / THUD-like
 * double CLICK when the motor supports it, else the predefined EFFECT_TICK / EFFECT_CLICK / EFFECT_HEAVY_CLICK, else an
 * amplitude one-shot (8 / 14 / 24 ms). Android 13+: VibrationAttributes USAGE_HARDWARE_FEEDBACK; below: plain vibrate.
 * The Haptics switch and Strength apply. [on] false = callers use Mochi's feedback as before.
 * Mochi's own controls are covered by the haptic spec in AppTheme (AndroidComposition backend, system settings ignored).
 */
object AppHaptics {
    enum class Kind { Tick, Click, Heavy }

    @Volatile var on = false
        private set
    private var strength = 1f
    private var app: Context? = null
    private var vibrator: Vibrator? = null
    private var probed = false
    private var prim = BooleanArray(3)
    private var lastMs = 0L

    /** v0.14.0: the matching sound, played with each vibration (set by NeetApp; Mochi's cues). */
    @Volatile var sound: ((Kind) -> Unit)? = null

    fun configure(context: Context, on: Boolean, strength: Float) {
        this.on = on
        this.strength = strength.coerceIn(0.2f, 1.5f)
        if (app == null) app = context.applicationContext
    }

    private fun vib(): Vibrator? {
        if (probed) return vibrator
        val c = app ?: return null
        probed = true
        vibrator = runCatching {
            if (Build.VERSION.SDK_INT >= 31) {
                (c.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                c.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }.getOrNull()?.takeIf { runCatching { it.hasVibrator() }.getOrDefault(false) }
        val v = vibrator
        if (v != null && Build.VERSION.SDK_INT >= 30) {
            prim[0] = runCatching { v.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK) }.getOrDefault(false)
            prim[1] = runCatching { v.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK) }.getOrDefault(false)
            prim[2] = prim[1]
        }
        return vibrator
    }

    /** Plays [kind] at [scale] (0..1, times Strength). Returns false when off (the caller then uses Mochi). */
    fun play(kind: Kind, scale: Float = 1f, withSound: Boolean = true): Boolean {
        if (!on) return false
        val now = SystemClock.uptimeMillis()
        if (kind == Kind.Tick && now - lastMs < 22) return true
        lastMs = now
        // v0.24.0: [withSound] = false when the caller plays its own note (the fish leap's rising run).
        if (withSound) sound?.invoke(kind)
        val v = vib() ?: return true
        val s = (scale * strength).coerceIn(0.1f, 1f)
        val effect: VibrationEffect = runCatching {
            when {
                Build.VERSION.SDK_INT >= 30 && prim[kind.ordinal] -> when (kind) {
                    Kind.Tick -> VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, s).compose()
                    Kind.Click -> VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, s).compose()
                    Kind.Heavy -> VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, s * 0.6f, 60)
                        .compose()
                }
                Build.VERSION.SDK_INT >= 29 -> VibrationEffect.createPredefined(
                    when (kind) {
                        Kind.Tick -> VibrationEffect.EFFECT_TICK
                        Kind.Click -> VibrationEffect.EFFECT_CLICK
                        Kind.Heavy -> VibrationEffect.EFFECT_HEAVY_CLICK
                    },
                )
                else -> VibrationEffect.createOneShot(
                    when (kind) { Kind.Tick -> 8L; Kind.Click -> 14L; Kind.Heavy -> 24L },
                    (255 * s).toInt().coerceIn(1, 255),
                )
            }
        }.getOrNull() ?: return true
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK))
            } else {
                v.vibrate(effect)
            }
        }
        return true
    }
}
