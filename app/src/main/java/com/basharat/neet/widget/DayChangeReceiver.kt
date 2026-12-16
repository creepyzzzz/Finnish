package com.basharat.neet.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.basharat.neet.AppGraph
import kotlinx.coroutines.launch

/**
 * New day = new list. Redraws the widget just after local midnight (an inexact alarm, re-armed each time),
 * after a clock or time-zone change, and after a reboot. Replaces v0.1.0's WorkManager midnight job.
 */
class DayChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        TodayWidgetReceiver.scope.launch {
            try {
                scheduleMidnight(context)
                WidgetRenderer.renderAll(context)
                // v0.14.0: reminders are lost on reboot and must follow a clock / zone change.
                com.basharat.neet.notify.Reminders.sync(context)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val ACTION_MIDNIGHT = "com.basharat.neet.action.MIDNIGHT"

        fun scheduleMidnight(context: Context) {
            val app = context.applicationContext
            val alarm = app.getSystemService(AlarmManager::class.java) ?: return
            val at = System.currentTimeMillis() + AppGraph.get(app).clock.millisUntilNextMidnight() + 2_000L
            val intent = Intent(app, DayChangeReceiver::class.java).setAction(ACTION_MIDNIGHT)
            val pi = PendingIntent.getBroadcast(
                app,
                1,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            // Inexact on purpose: no exact-alarm permission, and a few minutes late is fine for a to-do list.
            alarm.set(AlarmManager.RTC, at, pi)
        }
    }
}
