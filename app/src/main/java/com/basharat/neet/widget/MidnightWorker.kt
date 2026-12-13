package com.basharat.neet.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.basharat.neet.AppGraph
import java.util.concurrent.TimeUnit

/** Refreshes the widget just after local midnight (new day = new list), then schedules the next one. */
class MidnightWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        TodayWidget().updateAll(applicationContext)
        schedule(applicationContext)
        return Result.success()
    }

    companion object {
        private const val NAME = "neet-midnight-refresh"

        fun schedule(context: Context) {
            val delay = AppGraph.get(context).clock.millisUntilNextMidnight() + 2_000L
            val request = OneTimeWorkRequestBuilder<MidnightWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}

/** Clock or time-zone changed: the day may have changed, so redraw now and re-aim the midnight refresh. */
class TimeChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AppGraph.get(context).widgetSync.request()
        MidnightWorker.schedule(context)
    }
}
