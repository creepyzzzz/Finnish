package com.finnish.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.SizeF
import android.widget.RemoteViews
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.runComposition
import com.finnish.app.AppGraph
import com.finnish.app.MainActivity
import com.finnish.app.R
import com.finnish.app.data.db.TaskEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

/**
 * Draws the Today widget and hands it to the launcher, synchronously, in this process.
 *
 * Why not `GlanceAppWidget.update()`: Glance runs each widget in a session that is a WorkManager job. On ColorOS
 * the app is frozen right after a broadcast or once it leaves the screen, so that job often never runs and the
 * widget stays on its loading layout ("not working at all"). Here the widget is composed with Glance's
 * `runComposition` (same Glance UI, no session, no job) and pushed with AppWidgetManager.updateAppWidget while
 * the caller still holds the process (inside goAsync, an ActionCallback, or the app).
 *
 * If anything fails, a static fallback layout is pushed instead, so the widget is never blank.
 */
object WidgetRenderer {
    private const val TAG = "NeetWidget"
    private val lock = Mutex()

    suspend fun renderAll(context: Context) {
        val app = context.applicationContext
        runCatching { DaysWidget.renderAll(app, force = false) } // v0.34.0; v0.44.4: skips unchanged Days widgets
        val manager = AppWidgetManager.getInstance(app) ?: return
        val provider = ComponentName(app, TodayWidgetReceiver::class.java)
        val ids = manager.getAppWidgetIds(provider)
        if (ids.isEmpty()) return
        lock.withLock {
            val tasks = try {
                AppGraph.get(app).tasks.todayOnce()
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                Log.e(TAG, "Could not read tasks", t)
                null
            }
            // v0.14.0: the widget follows the app's Theme and Accent.
            val look = runCatching { WidgetLook.from(AppGraph.get(app).settingsController.current) }.getOrDefault(WidgetLook.Default)
            // v0.25.0: rows ticked on the widget a moment ago stay in place while their badge plays (WidgetTicks).
            val held = if (look.badge) WidgetTicks.holds() else emptyMap()
            for (id in ids) {
                val views = if (tasks == null) fallback(app) else compose(app, manager, provider, id, tasks, look, held)
                runCatching { manager.updateAppWidget(id, views) }.onFailure { Log.e(TAG, "updateAppWidget failed", it) }
            }
            // v0.26.1: Android 11 and older build the list's rows in WidgetListService; tell it the tasks changed.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                for (listId in WidgetList.listIds) {
                    @Suppress("DEPRECATION")
                    runCatching { manager.notifyAppWidgetViewDataChanged(ids, listId) }
                }
            }
        }
    }

    @OptIn(ExperimentalGlanceApi::class)
    private suspend fun compose(
        context: Context,
        manager: AppWidgetManager,
        provider: ComponentName,
        appWidgetId: Int,
        tasks: List<TaskEntity>,
        look: WidgetLook,
        held: Map<Long, Boolean>,
    ): RemoteViews = try {
        withTimeout(6_000) {
            val glanceId = GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId)
            val options = manager.getAppWidgetOptions(appWidgetId) ?: Bundle()
            // v0.26.0: a new row order = a new row structure (WidgetRowsGen), so no slot replays another task's tick.
            val gen = WidgetRowsGen.next(context, appWidgetId, WidgetRowsGen.signature(WidgetModel.from(tasks, held).rows))
            composeViews(context, glanceId, options, sizesOf(options), tasks, look, held, gen, appWidgetId, provider)
        }
    } catch (t: TimeoutCancellationException) {
        Log.e(TAG, "Widget composition timed out", t)
        fallback(context)
    } catch (c: CancellationException) {
        throw c
    } catch (t: Throwable) {
        Log.e(TAG, "Widget composition failed", t)
        fallback(context)
    }

    /**
     * v0.26.2: composes the widget one size at a time, gives each size's list its adapter and click template on that
     * size's ROOT RemoteViews ([WidgetList.attach]), then combines the sizes the way Glance does (a size map on
     * Android 12+, landscape / portrait below). Actions can't be added to a size-mapped RemoteViews, and on a nested
     * RemoteViews (where Glance's AndroidRemoteViews puts our ListView) setRemoteAdapter fails on some launchers
     * (ColorOS 15 showed a blank list), so each per-size root carries them.
     */
    @OptIn(ExperimentalGlanceApi::class)
    internal suspend fun composeViews(
        context: Context,
        glanceId: androidx.glance.GlanceId,
        options: Bundle,
        sizes: List<DpSize>,
        tasks: List<TaskEntity>,
        look: WidgetLook,
        held: Map<Long, Boolean>,
        gen: Int,
        appWidgetId: Int,
        provider: ComponentName,
    ): RemoteViews {
        val ink = WidgetInk.of(look)
        val perSize = sizes.distinct().ifEmpty { listOf(DefaultSize) }.map { size ->
            val slot = WidgetListSlot()
            val rv = TodayWidget(tasks, look, held, gen, appWidgetId, slot).runComposition(
                context = context,
                id = glanceId,
                options = options,
                sizes = listOf(size),
                state = null,
                lambdaReceiver = provider,
            ).first()
            slot.spec?.let { WidgetList.attach(rv, context, appWidgetId, it.model, ink, it.small, it.gen) }
            size to rv
        }
        if (perSize.size == 1) return perSize.single().second
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RemoteViews(perSize.take(16).associate { (size, rv) -> SizeF(size.width.value, size.height.value) to rv })
        } else {
            val landscape = perSize.maxBy { it.first.width.value }
            val portrait = perSize.first { it !== landscape }
            RemoteViews(landscape.second, portrait.second)
        }
    }

    /** The sizes the launcher reports for this widget (Android 12+ gives a list; older gives min/max). */
    private fun sizesOf(options: Bundle): List<DpSize> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            @Suppress("DEPRECATION")
            val list = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
            if (!list.isNullOrEmpty()) return list.take(4).map { DpSize(it.width.dp, it.height.dp) }
        }
        val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        val maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0)
        val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
        if (minW <= 0 || minH <= 0) return listOf(DefaultSize)
        // Portrait uses min width x max height, landscape max width x min height.
        return listOf(DpSize(minW.dp, maxH.coerceAtLeast(minH).dp), DpSize(maxW.coerceAtLeast(minW).dp, minH.dp)).distinct()
    }

    private val DefaultSize = DpSize(250.dp, 180.dp)

    /** Static "open the app" widget: shown if composing ever fails, so the widget is never blank or stuck. */
    fun fallback(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_fallback)
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        views.setOnClickPendingIntent(R.id.widget_fallback_root, open)
        return views
    }
}
