package com.basharat.neet.ui.components

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.SystemClock
import android.provider.Settings
import com.basharat.neet.R
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * "Your day is a melody" (v0.28.0, creative moment #7). Every tick on Today plays the next note of the day's phrase
 * instead of the plain tick click; the tick that finishes the day resolves it on the high tonic (C6). Each weekday has
 * its own eight-note phrase in C major pentatonic, so any order of notes sounds good and a full day sounds finished.
 *
 * Notes: eight pitched water-drop tones G4..C6 (res/raw/melody_0..7.ogg, made by scripts/gen_melody_notes.py: a short
 * upward glide at the onset, sine body, soft octave, faint glassy partial, ~0.75 s decay). Note 7 (C6) is only ever
 * the resolution; the phrases never use it.
 *
 * Which note: [noteFor] (k = ticks already done today, tasks and subtasks of open lists). The phrase repeats after
 * eight ticks. Unticking simply lowers k, so the next tick replays that note.
 *
 * Sound rules = [com.basharat.neet.ui.today.LensClick]'s: Settings > In-app sounds ([enabled]); "ignore phone
 * settings" ([ignorePhone]) = always audible, the media stream at a lower level when the system stream is muted;
 * off = silent unless the ringer is Normal, DND is off and Touch sounds is on. Effects > Ticks > Day Melody
 * ([melodyOn]) off = the old tick sounds.
 */
object DayMelody {
    /** Settings > In-app sounds. */
    @Volatile var enabled = true
    /** Settings > In-app sounds > Ignore phone settings. */
    @Volatile var ignorePhone = true
    /** Effects > Ticks > Day Melody. */
    @Volatile var melodyOn = true

    /** The resolution note (C6). */
    const val Resolve = 7

    /** Eight-note phrases, Monday first. Indices into G4 A4 C5 D5 E5 G5 A5 (0..6). */
    private val Phrases = arrayOf(
        intArrayOf(2, 4, 5, 4, 3, 5, 6, 4), // Mon: rising, open
        intArrayOf(4, 3, 2, 3, 4, 5, 4, 6), // Tue
        intArrayOf(5, 4, 3, 4, 6, 5, 3, 4), // Wed
        intArrayOf(2, 3, 4, 6, 5, 4, 5, 6), // Thu
        intArrayOf(4, 5, 6, 5, 4, 3, 4, 5), // Fri
        intArrayOf(3, 4, 5, 6, 5, 6, 4, 5), // Sat
        intArrayOf(5, 6, 5, 4, 3, 4, 5, 6), // Sun
    )

    /** True when ticks should play notes (the setting, and in-app sounds on). */
    val active: Boolean get() = melodyOn && enabled

    /**
     * The note for the tick after [k] ticks today ([k] = 0 for the first). [finishesDay] = this tick completes the day
     * -> the resolution.
     */
    fun noteFor(k: Int, finishesDay: Boolean, day: LocalDate = LocalDate.now()): Int {
        if (finishesDay) return Resolve
        val phrase = Phrases[day.dayOfWeek.value - DayOfWeek.MONDAY.value]
        return phrase[Math.floorMod(k, phrase.size)]
    }

    private val raws = intArrayOf(
        R.raw.melody_0, R.raw.melody_1, R.raw.melody_2, R.raw.melody_3,
        R.raw.melody_4, R.raw.melody_5, R.raw.melody_6, R.raw.melody_7,
    )
    private var pool: SoundPool? = null
    private val ids = IntArray(8)
    private val ready = BooleanArray(8)
    private var mediaPool: SoundPool? = null
    private val mediaIds = IntArray(8)
    private val mediaReady = BooleanArray(8)
    private var app: Context? = null
    private var useMedia = false
    private var gateCheckedMs = 0L
    private var gateOpen = true
    private var lastMode = true

    /** Load once (Today calls it when it first shows) so the first note is never dropped. */
    fun preload(context: Context) {
        if (pool != null) return
        val c = context.applicationContext
        app = c
        pool = build(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION, ids, ready, c)
        mediaPool = build(AudioAttributes.USAGE_MEDIA, mediaIds, mediaReady, c)
    }

    private fun build(usage: Int, into: IntArray, readyFlags: BooleanArray, c: Context): SoundPool {
        val p = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(usage)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .build()
        p.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) into.indexOf(sampleId).takeIf { it >= 0 }?.let { readyFlags[it] = true }
        }
        for (i in raws.indices) into[i] = p.load(c, raws[i], 1)
        return p
    }

    private fun gate(): Boolean {
        val now = SystemClock.uptimeMillis()
        if (now - gateCheckedMs < 250) return gateOpen
        gateCheckedMs = now
        val c = app ?: return false
        if (ignorePhone) {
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

    /** Plays note [index] (0..7). Returns false when it could not (sound off, not loaded yet). */
    fun play(index: Int): Boolean {
        if (!enabled) return false
        val i = index.coerceIn(0, 7)
        if (ignorePhone != lastMode) { lastMode = ignorePhone; gateCheckedMs = 0L }
        if (!gate()) return false
        val media = useMedia
        val target = (if (media) mediaPool else pool) ?: return false
        if (!(if (media) mediaReady[i] else ready[i])) return false
        // The resolution a little louder; the media fallback quieter, as LensClick does.
        val vol = (if (i == Resolve) 0.62f else 0.5f) * (if (media) 0.4f else 1f)
        return target.play(if (media) mediaIds[i] else ids[i], vol, vol, 1, 0, 1f) != 0
    }
}
