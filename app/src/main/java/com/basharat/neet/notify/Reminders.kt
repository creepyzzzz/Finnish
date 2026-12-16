package com.basharat.neet.notify

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.basharat.neet.AppGraph
import java.time.LocalDate
import java.time.ZoneId

/**
 * v0.14.0: a reminder at the time of each open task that has one (TaskEntity.dueMinute).
 *
 * Kept deliberately simple and reliable:
 * - [sync] re-arms every reminder from Room after any task write (debounced with the widget redraw), after boot,
 *   app update, clock or time-zone change. It cancels alarms for tasks that no longer need one (done, deleted,
 *   time removed) using the ids it armed last time (SharedPreferences).
 * - Exact alarm (`setExactAndAllowWhileIdle`) only when the system allows it (`canScheduleExactAlarms`); otherwise
 *   `setAndAllowWhileIdle`, which the system may deliver a few minutes late in deep sleep. The app never sends the
 *   user to the "Alarms & reminders" settings page.
 * - Notification permission (Android 13+) is asked in the add sheet the first time a time is set, never before.
 *   Without it the alarm still fires but nothing shows (Android drops the notification).
 * - Settings > Today > "Remind at task time" off = nothing is armed.
 */
object Reminders {
    private const val TAG = "NeetReminders"
    const val CHANNEL = "task_reminders"
    private const val PREFS = "reminders"
    private const val KEY_IDS = "armed"

    /** Millis when [day] at [minute] starts in the device zone. */
    fun atMillis(day: Long, minute: Int, zone: ZoneId = ZoneId.systemDefault()): Long =
        LocalDate.ofEpochDay(day).atStartOfDay(zone).plusMinutes(minute.toLong()).toInstant().toEpochMilli()

    fun notificationsAllowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Task reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "A reminder at the time you set on a task"
            },
        )
    }

    private fun pending(context: Context, id: Long, create: Boolean): PendingIntent? {
        val intent = Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_FIRE).putExtra(ReminderReceiver.EXTRA_ID, id)
        val flags = PendingIntent.FLAG_IMMUTABLE or if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE
        return PendingIntent.getBroadcast(context, requestCode(id), intent, flags)
    }

    private fun requestCode(id: Long): Int = (id xor (id ushr 32)).toInt() and 0x3FFFFFFF

    /** Re-arms every reminder from the database. Safe to call often; cheap (a few rows). */
    suspend fun sync(context: Context) {
        val app = context.applicationContext
        runCatching {
            val graph = AppGraph.get(app)
            val on = graph.settingsController.current.reminders
            val am = app.getSystemService(AlarmManager::class.java) ?: return
            val now = System.currentTimeMillis()
            val today = LocalDate.now().toEpochDay()
            val tasks = if (on) graph.db.tasks().timedOpenFrom(today) else emptyList()
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val before = prefs.getStringSet(KEY_IDS, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
            val armed = HashSet<Long>()
            val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
            for (t in tasks) {
                val minute = t.dueMinute ?: continue
                val at = atMillis(t.dueEpochDay, minute)
                if (at <= now - 30_000L) continue
                val pi = pending(app, t.id, create = true) ?: continue
                runCatching {
                    if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                    else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                    armed += t.id
                }.onFailure { e ->
                    // SecurityException if exact alarms were revoked between the check and the call.
                    runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi); armed += t.id }
                    Log.w(TAG, "exact alarm refused, inexact used", e)
                }
            }
            for (id in before - armed) pending(app, id, create = false)?.let { am.cancel(it); it.cancel() }
            prefs.edit().putStringSet(KEY_IDS, armed.map { it.toString() }.toSet()).apply()
        }.onFailure { Log.e(TAG, "sync failed", it) }
    }
}
