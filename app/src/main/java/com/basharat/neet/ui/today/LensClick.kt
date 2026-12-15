package com.basharat.neet.ui.today

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.SystemClock
import android.provider.Settings
import com.basharat.neet.R
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

/**
 * The date wheel's lens-ring click (v0.11.0): three single detents trimmed from a real film-camera aperture ring
 * (Freesound #516482 by khenshom, CC0 1.0: freesound.org/people/khenshom/sounds/516482), 22 ms each, 48 kHz mono,
 * in res/raw/lens_tick_0..2.wav. Played through one SoundPool (sonification), round-robin without repeats.
 *
 * Rules: at most one click per 28 ms (faster crossings merge into a buzz), quieter and slightly lower at speed,
 * every other crossing above 25 days/s. Silent when the ringer is not Normal, Do Not Disturb is on, or the system
 * "Touch sounds" switch is off (all re-read at most every 250 ms). Haptics are separate (Mochi's wheel tick).
 */
internal object LensClick {
    private var pool: SoundPool? = null
    private val ids = IntArray(3)
    private val ready = BooleanArray(3)
    private var app: Context? = null
    private var last = -1
    private var lastPlayMs = 0L
    private var skip = false
    private var gateCheckedMs = 0L
    private var gateOpen = true

    /** Load early (when the wheel first shows) so the first click is not dropped. */
    fun preload(context: Context) {
        if (pool != null) return
        val c = context.applicationContext
        app = c
        val p = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .build()
        p.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) ids.indexOf(sampleId).takeIf { it >= 0 }?.let { ready[it] = true }
        }
        ids[0] = p.load(c, R.raw.lens_tick_0, 1)
        ids[1] = p.load(c, R.raw.lens_tick_1, 1)
        ids[2] = p.load(c, R.raw.lens_tick_2, 1)
        pool = p
    }

    private fun gate(): Boolean {
        val now = SystemClock.uptimeMillis()
        if (now - gateCheckedMs < 250) return gateOpen
        gateCheckedMs = now
        val c = app ?: return false
        gateOpen = try {
            val audio = c.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            val touch = Settings.System.getInt(c.contentResolver, Settings.System.SOUND_EFFECTS_ENABLED, 1) != 0
            touch && audio?.ringerMode == AudioManager.RINGER_MODE_NORMAL &&
                (nm == null || nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL)
        } catch (_: Throwable) {
            false
        }
        return gateOpen
    }

    /** One detent. [daysPerSec] = how fast the wheel is turning. */
    fun play(daysPerSec: Float) {
        val p = pool ?: return
        val now = SystemClock.uptimeMillis()
        if (now - lastPlayMs < 28) return
        val w = if (daysPerSec.isFinite()) daysPerSec.coerceAtLeast(0f) else 0f
        if (w > 25f) {
            skip = !skip
            if (skip) return
        }
        if (!gate()) return
        var i = Random.nextInt(3)
        if (i == last) i = (i + 1) % 3
        if (!ready[i]) return
        last = i
        lastPlayMs = now
        val falloff = (1f / (1f + (w / 14f).pow(1.15f))).coerceAtLeast(0.35f)
        val vol = 0.55f * falloff
        val rate = (1f - 0.04f * min(w / 20f, 1f) + (Random.nextFloat() - 0.5f) * 0.06f).coerceIn(0.5f, 2f)
        p.play(ids[i], vol, vol, 1, 0, rate)
    }
}
