package com.basharat.neet.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews
import com.basharat.neet.MainActivity
import android.os.Bundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The widget provider. A plain AppWidgetProvider (not GlanceAppWidgetReceiver): every update draws the widget
 * right here inside goAsync via [WidgetRenderer], instead of queueing a Glance session on WorkManager.
 */
class TodayWidgetReceiver : AppWidgetProvider() {

    /**
     * v0.26.1: taps in the widget's list arrive here as broadcasts (the list's click template, see [WidgetList]):
     * a tick is stored and redrawn with no activity at all; a tap on a row's text opens the app on Today.
     */
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != WidgetList.ACTION_ROW) {
            super.onReceive(context, intent)
            return
        }
        val id = intent.getLongExtra(WidgetList.EXTRA_TASK, -1L)
        when (intent.getIntExtra(WidgetList.EXTRA_KIND, 0)) {
            WidgetList.KIND_OPEN -> runCatching {
                context.startActivity(
                    Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(MainActivity.EXTRA_OPEN_TASK, id.coerceAtLeast(0L)),
                )
            }
            WidgetList.KIND_TICK -> {
                if (id < 0) return
                val explicit = if (intent.hasExtra(WidgetList.EXTRA_SET)) intent.getBooleanExtra(WidgetList.EXTRA_SET, false) else null
                val checked = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) intent.getBooleanExtra(RemoteViews.EXTRA_CHECKED, true) else true
                val pending = goAsync()
                scope.launch {
                    try {
                        widgetToggle(context.applicationContext, id, explicit, checked)
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        renderAsync(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        renderAsync(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        WidgetRowsGen.forget(context, appWidgetIds)
    }

    override fun onEnabled(context: Context) {
        DayChangeReceiver.scheduleMidnight(context)
    }

    private fun renderAsync(context: Context) {
        val pending = goAsync()
        scope.launch {
            try {
                WidgetRenderer.renderAll(context)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
