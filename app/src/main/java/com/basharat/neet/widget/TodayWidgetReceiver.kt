package com.basharat.neet.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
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
