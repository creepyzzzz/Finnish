package com.basharat.neet.notify

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.basharat.neet.AppGraph
import com.basharat.neet.MainActivity
import com.basharat.neet.R
import com.basharat.neet.widget.WidgetRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** v0.14.0: fires a task's reminder (ACTION_FIRE) and handles its "Done" button (ACTION_DONE). */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, -1L)
        if (id < 0) return
        val pending = goAsync()
        scope.launch {
            try {
                when (intent.action) {
                    ACTION_FIRE -> fire(context.applicationContext, id)
                    ACTION_DONE -> {
                        context.getSystemService(NotificationManager::class.java)?.cancel(notificationId(id))
                        AppGraph.get(context).tasks.setDone(id, true)
                        WidgetRenderer.renderAll(context)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun fire(context: Context, id: Long) {
        val graph = AppGraph.get(context)
        val task = graph.db.tasks().byId(id) ?: return
        if (task.completedAt != null || task.parentId != null || !graph.settingsController.current.reminders) return
        if (!Reminders.notificationsAllowed(context)) return
        Reminders.ensureChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val time = task.dueMinute?.let { LocalTime.of(it / 60, it % 60).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)) }
        val open = PendingIntent.getActivity(
            context,
            notificationId(id),
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(MainActivity.EXTRA_OPEN_TASK, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val done = PendingIntent.getBroadcast(
            context,
            notificationId(id),
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_DONE).putExtra(EXTRA_ID, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        @Suppress("DEPRECATION")
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(context, Reminders.CHANNEL) else Notification.Builder(context)
        val accent = graph.settingsController.current.accent.let {
            val c = com.basharat.neet.data.settings.AccentChoices[it.coerceIn(0, com.basharat.neet.data.settings.AccentChoices.lastIndex)]
            c.second.toInt()
        }
        val n = builder
            .setSmallIcon(R.drawable.ic_notify_tick)
            .setColor(accent)
            .setContentTitle(task.title)
            .setContentText(if (time != null) "Due at $time" else "Due now")
            .setCategory(Notification.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?, "Done", done).build())
            .build()
        runCatching { nm.notify(notificationId(id), n) }
    }

    companion object {
        const val ACTION_FIRE = "com.basharat.neet.REMINDER_FIRE"
        const val ACTION_DONE = "com.basharat.neet.REMINDER_DONE"
        const val EXTRA_ID = "taskId"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        fun notificationId(id: Long): Int = 0x4000_0000 or ((id xor (id ushr 32)).toInt() and 0x3FFFFFFF)
    }
}
