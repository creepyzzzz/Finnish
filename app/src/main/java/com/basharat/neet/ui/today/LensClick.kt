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
 *
 * v0.13.0 "In-app sounds: ignore phone settings" ([ignorePhone], on by default): the ringer, Do Not Disturb and Touch
 * sounds are not read. It uses the sonification stream when that stream is audible (not muted, volume > 0); when it is muted (silent / vibrate mode) it plays through a second SoundPool on the media stream
 * at a low volume (35 % of the usual level, scaled by the media volume), which Android does not mute in silent mode.
 * Off = the old rules above.
 */
internal object LensClick {
    private var pool: SoundPool? = null
    private val ids = IntArray(3)
    private val ready = BooleanArray(3)
    private var mediaPool: SoundPool? = null
    private val mediaIds = IntArray(3)
    private val mediaReady = BooleanArray(3)
    /** v0.13.0 "In-app sounds: ignore phone settings". */
    @Volatile var ignorePhone = true
    /** v0.14.0 Settings > "In-app sounds". */
    @Volatile var enabled = true
    private var useMedia = false
    private var app: Context? = null
    private var last = -1
    private var lastPlayMs = 0L
    private var skip = false
    private var gateCheckedMs = 0L
    private var gateOpen = true
    private var lastMode = true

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
        // Fallback for silent mode: same clicks on the media stream (loaded up front so the first one is not dropped).
        val m = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .build()
        m.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) mediaIds.indexOf(sampleId).takeIf { it >= 0 }?.let { mediaReady[it] = true }
        }
        mediaIds[0] = m.load(c, R.raw.lens_tick_0, 1)
        mediaIds[1] = m.load(c, R.raw.lens_tick_1, 1)
        mediaIds[2] = m.load(c, R.raw.lens_tick_2, 1)
        mediaPool = m
    }

    private fun gate(): Boolean {
        val now = SystemClock.uptimeMillis()
        if (now - gateCheckedMs < 250) return gateOpen
        gateCheckedMs = now
        val c = app ?: return false
        if (ignorePhone) {
            // Always on: Touch sounds, ringer mode and DND are not read. Only the sonification stream's own volume
            // picks the route: muted (silent mode mutes it) -> the media stream, quietly.
            gateOpen = true
            useMedia = try {
                val audio = c.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                audio == null || audio.isStreamMute(AudioManager.STREAM_SYSTEM) ||
                    audio.getStreamVolume(AudioManager.STREAM_SYSTEM) <= 0
            } catch (_: Throwable) {
                true
            }
            return true
        }
        useMedia = false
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
        if (!enabled) return
        val p = pool ?: return
        val now = SystemClock.uptimeMillis()
        if (now - lastPlayMs < 28) return
        val w = if (daysPerSec.isFinite()) daysPerSec.coerceAtLeast(0f) else 0f
        if (w > 25f) {
            skip = !skip
            if (skip) return
        }
        // A toggle flip takes effect on the next click, not 250 ms later.
        if (ignorePhone != lastMode) { lastMode = ignorePhone; gateCheckedMs = 0L }
        if (!gate()) return
        val media = useMedia
        val target = if (media) mediaPool ?: return else p
        var i = Random.nextInt(3)
        if (i == last) i = (i + 1) % 3
        if (!(if (media) mediaReady[i] else ready[i])) return
        last = i
        lastPlayMs = now
        val falloff = (1f / (1f + (w / 14f).pow(1.15f))).coerceAtLeast(0.35f)
        val vol = 0.55f * falloff * (if (media) 0.35f else 1f)
        val rate = (1f - 0.04f * min(w / 20f, 1f) + (Random.nextFloat() - 0.5f) * 0.06f).coerceIn(0.5f, 2f)
        target.play(if (media) mediaIds[i] else ids[i], vol, vol, 1, 0, rate)
    }
}
