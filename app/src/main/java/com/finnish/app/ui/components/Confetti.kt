package com.finnish.app.ui.components

import ui.feice.mochi.theme.haptic
import android.animation.ValueAnimator
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotateRad
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** How big a celebration is: a subtask, a task, or a whole list / the whole day. */
enum class Burst { Small, Normal, Strong }

/**
 * A tiny physics confetti engine. Bursts come from a point in root coordinates (a checkbox's centre);
 * particles are plain objects stepped on the frame clock while any are alive, and drawn in one Canvas at
 * the shell, above everything, so lists never recompose or re-layout for them. Shapes: thin rounded ribbons
 * that flutter in 3D (their width follows a cosine, the back face slightly darker), small discs and tiny
 * squircles. Gravity, air drag (ribbons float, discs drop), a slight wind with per-piece sway, and a fade
 * over the last third of a 0.95 to 1.35 s life. Off when the system removes animations.
 */
@Stable
class ConfettiState {
    internal val particles = ArrayList<Particle>(128)
    internal var palette: List<Color> = emptyList()
    internal var density = 1f
    internal var origin = Offset.Zero
    internal var view: View? = null
    /** Mochi's adaptive haptics (O-Haptics on OPPO); falls back to the view's CONFIRM when null. */
    internal var haptic: ui.feice.mochi.haptic.MochiHaptic? = null
    /** v0.14.0: the tick's sound (Mochi's cues, governed by Settings > In-app sounds); plays with or without vibration. */
    internal var sound: ui.feice.mochi.sound.MochiSound? = null
    /** Settings: confetti on/off, amount (1 = shipped), and whether the tick haptic plays. */
    var enabled = true
    var amount = 1f
    var hapticsOn = true
    internal var frame by mutableLongStateOf(0L)
    internal var generation by mutableIntStateOf(0)

    /** Celebrate at [rootPosition]. Plays the crisp confirm haptic as well. */
    /**
     * [note] (v0.28.0): a Day Melody note (0..7, [DayMelody]) to play instead of the tick's cue; -1 = the cue. Falls back
     * to the cue when the melody is off or the note can't play.
     */
    fun burst(rootPosition: Offset, kind: Burst = Burst.Normal, tickSound: Boolean = false, withParticles: Boolean = true, note: Int = -1) {
        val v = view
        val h = haptic
        val cue = when (kind) {
            Burst.Strong -> ui.feice.mochi.sound.MochiSoundCue.Success
            Burst.Normal -> ui.feice.mochi.sound.MochiSoundCue.ToggleOn
            else -> ui.feice.mochi.sound.MochiSoundCue.SoftTick
        }
        // v0.17.0: a tick's sound plays when its badge draws the tick (TickSound); celebrations play at once.
        val s = sound
        val play: () -> Unit = if (note >= 0 && DayMelody.active) {
            { if (!DayMelody.play(note)) s?.play(cue) }
        } else {
            { s?.play(cue) }
        }
        if (tickSound) TickSound.defer(play) else play()
        when {
            !hapticsOn -> Unit
            // v0.13.0: straight to the Vibrator, clearly felt (heavy click for the day's last tick).
            AppHaptics.on -> AppHaptics.play(
                when (kind) { Burst.Strong -> AppHaptics.Kind.Heavy; Burst.Normal -> AppHaptics.Kind.Click; else -> AppHaptics.Kind.Tick },
            )
            h == null -> v?.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            kind == Burst.Strong -> h.success()
            kind == Burst.Normal -> h.confirm()
            else -> h.tick()
        }
        if (!withParticles || !enabled || !ValueAnimator.areAnimatorsEnabled() || palette.isEmpty() || rootPosition == Offset.Unspecified) return
        val local = rootPosition - origin
        val d = density
        val count: Int
        val spreadDeg: Float
        val minSpeed: Float
        val maxSpeed: Float
        when (kind) {
            Burst.Small -> { count = 22; spreadDeg = 50f; minSpeed = 360f; maxSpeed = 800f }
            Burst.Normal -> { count = 44; spreadDeg = 60f; minSpeed = 480f; maxSpeed = 1150f }
            Burst.Strong -> { count = 64; spreadDeg = 78f; minSpeed = 520f; maxSpeed = 1500f }
        }
        repeat((count * amount).toInt().coerceIn(4, 160)) {
            val p = Particle()
            // Normal-ish spread around straight up.
            val g = (Random.nextFloat() + Random.nextFloat() + Random.nextFloat() - 1.5f) / 1.5f
            val angle = (-90f + g * spreadDeg * 1.25f).coerceIn(-90f - spreadDeg - 15f, -90f + spreadDeg + 15f) * (PI.toFloat() / 180f)
            val speed = (minSpeed + (maxSpeed - minSpeed) * Random.nextFloat().pow(0.7f)) * d
            p.x = local.x + (Random.nextFloat() - 0.5f) * 10f * d
            p.y = local.y + (Random.nextFloat() - 0.5f) * 10f * d
            p.vx = cos(angle) * speed
            p.vy = sin(angle) * speed
            val r = Random.nextFloat()
            p.shape = when {
                r < 0.55f -> SHAPE_RIBBON
                r < 0.8f -> SHAPE_DISC
                else -> SHAPE_SQUIRCLE
            }
            when (p.shape) {
                SHAPE_RIBBON -> {
                    p.w = (3.0f + Random.nextFloat() * 1.2f) * d
                    p.h = (10f + Random.nextFloat() * 5f) * d
                    p.drag = 2.9f + Random.nextFloat() * 0.8f
                    p.swayAmp = (160f + Random.nextFloat() * 140f) * d
                    p.flipSpeed = (7f + Random.nextFloat() * 7f)
                }
                SHAPE_DISC -> {
                    val s = (4.8f + Random.nextFloat() * 2.4f) * d
                    p.w = s; p.h = s
                    p.drag = 1.5f + Random.nextFloat() * 0.5f
                    p.swayAmp = 50f * d
                    p.flipSpeed = 0f
                }
                else -> {
                    val s = (6f + Random.nextFloat() * 2f) * d
                    p.w = s; p.h = s
                    p.drag = 2.3f + Random.nextFloat() * 0.5f
                    p.swayAmp = 90f * d
                    p.flipSpeed = (4f + Random.nextFloat() * 5f)
                }
            }
            p.rot = Random.nextFloat() * 2f * PI.toFloat()
            p.vrot = (if (Random.nextBoolean()) 1f else -1f) * (3f + Random.nextFloat() * 7f)
            p.flip = Random.nextFloat() * 2f * PI.toFloat()
            p.swayFreq = 4f + Random.nextFloat() * 4f
            p.swayPhase = Random.nextFloat() * 2f * PI.toFloat()
            p.life = when (kind) {
                Burst.Strong -> 1.05f + Random.nextFloat() * 0.3f
                else -> 0.95f + Random.nextFloat() * 0.25f
            }
            val c = palette[Random.nextInt(palette.size)]
            p.front = c
            p.back = lerp(c, Color.Black, 0.18f)
            particles += p
        }
        generation++
    }
}

internal const val SHAPE_RIBBON = 0
internal const val SHAPE_DISC = 1
internal const val SHAPE_SQUIRCLE = 2

internal class Particle {
    var x = 0f; var y = 0f; var vx = 0f; var vy = 0f
    var rot = 0f; var vrot = 0f; var flip = 0f; var flipSpeed = 0f
    var w = 0f; var h = 0f; var shape = 0; var drag = 2f
    var swayAmp = 0f; var swayFreq = 0f; var swayPhase = 0f
    var age = 0f; var life = 1f
    var front = Color.White; var back = Color.White
}

val LocalConfetti = staticCompositionLocalOf<ConfettiState?> { null }

/** Draws [state]'s particles over the whole window. Place it last in the shell; it takes no touches. */
@Composable
fun ConfettiOverlay(state: ConfettiState, palette: List<Color>, modifier: Modifier = Modifier) {
    val density = LocalDensity.current.density
    val view = LocalView.current
    val haptic = ui.feice.mochi.theme.MochiTheme.haptic
    val sound = ui.feice.mochi.sound.rememberMochiSound()
    SideEffect {
        state.palette = palette
        state.density = density
        state.view = view
        state.haptic = haptic
        state.sound = sound
    }
    LaunchedEffect(state.generation) {
        if (state.particles.isEmpty()) return@LaunchedEffect
        var last = -1L
        val gravity = 1500f * density
        val wind = 36f * density
        while (state.particles.isNotEmpty()) {
            withFrameNanos { now ->
                val dt = if (last < 0) 0f else ((now - last) / 1e9f).coerceAtMost(1f / 30f)
                last = now
                val it = state.particles.iterator()
                while (it.hasNext()) {
                    val p = it.next()
                    p.age += dt
                    if (p.age >= p.life) { it.remove(); continue }
                    val damp = exp(-p.drag * dt)
                    val sway = sin(p.age * p.swayFreq + p.swayPhase) * p.swayAmp
                    p.vx = (p.vx + (wind + sway) * dt) * damp
                    p.vy = (p.vy + gravity * dt) * damp
                    p.x += p.vx * dt
                    p.y += p.vy * dt
                    p.rot += p.vrot * dt
                    p.vrot *= exp(-0.6f * dt)
                    p.flip += p.flipSpeed * dt
                }
                state.frame = now
            }
        }
        state.frame = 0L
    }
    Canvas(modifier.fillMaxSize().onPlaced { state.origin = it.positionInRoot() }) {
        if (state.frame == 0L && state.particles.isEmpty()) return@Canvas
        for (p in state.particles) {
            val t = p.age / p.life
            val alpha = if (t < 0.62f) 1f else (1f - (t - 0.62f) / 0.38f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
            val grow = (p.age / 0.07f).coerceAtMost(1f).let { 0.35f + 0.65f * (1f - (1f - it) * (1f - it)) }
            if (alpha <= 0f) continue
            val flip = cos(p.flip)
            val color = if (flip < 0f) p.back else p.front
            translate(p.x, p.y) {
                rotateRad(p.rot, pivot = Offset.Zero) {
                    when (p.shape) {
                        SHAPE_DISC -> drawCircle(color, radius = p.w / 2f * grow, center = Offset.Zero, alpha = alpha)
                        SHAPE_RIBBON -> scale(scaleX = grow * abs(flip).coerceAtLeast(0.12f), scaleY = grow, pivot = Offset.Zero) {
                            drawRoundRect(color, Offset(-p.w / 2f, -p.h / 2f), Size(p.w, p.h), CornerRadius(p.w / 2f), alpha = alpha)
                        }
                        else -> scale(scaleX = grow, scaleY = grow * abs(flip).coerceAtLeast(0.15f), pivot = Offset.Zero) {
                            drawRoundRect(color, Offset(-p.w / 2f, -p.h / 2f), Size(p.w, p.h), CornerRadius(p.w * 0.32f), alpha = alpha)
                        }
                    }
                }
            }
        }
    }
}
