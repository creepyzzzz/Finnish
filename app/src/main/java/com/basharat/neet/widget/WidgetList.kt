package com.basharat.neet.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import androidx.compose.ui.graphics.toArgb
import com.basharat.neet.AppGraph
import com.basharat.neet.R
import com.basharat.neet.data.db.TaskEntity
import com.basharat.neet.data.settings.ThemeMode
import kotlinx.coroutines.runBlocking

/** v0.26.1: the widget palette as day / night ARGB pairs, for the list rows (plain RemoteViews, not Glance). */
internal class WidgetInk(
    val label: Pair<Int, Int>,
    val secondary: Pair<Int, Int>,
    val primary: Pair<Int, Int>,
    val box: Pair<Int, Int>,
    val onPrimary: Pair<Int, Int>,
    val badge: Boolean,
    /** null = follow the phone; true / false = the app's fixed Dark / Light. */
    val forceNight: Boolean?,
) {
    companion object {
        fun of(look: WidgetLook): WidgetInk {
            fun p(day: Int, night: Int): Pair<Int, Int> = when (look.theme) {
                ThemeMode.System -> day to night
                ThemeMode.Light -> day to day
                ThemeMode.Dark -> night to night
            }
            return WidgetInk(
                label = p(0xFF000000.toInt(), 0xFFFFFFFF.toInt()),
                secondary = p(0x993C3C43.toInt(), 0x99EBEBF5.toInt()),
                primary = p(look.accentDay.toArgb(), look.accentNight.toArgb()),
                box = p(0x593C3C43, 0x59EBEBF5),
                onPrimary = 0xFFFFFFFF.toInt() to 0xFFFFFFFF.toInt(),
                badge = look.badge,
                forceNight = when (look.theme) {
                    ThemeMode.System -> null
                    ThemeMode.Light -> false
                    ThemeMode.Dark -> true
                },
            )
        }
    }
}

/**
 * v0.26.1: the widget's task list as a real launcher collection (a ListView), so it scrolls and every task and subtask
 * is reachable. Glance's LazyColumn is not used: its collection template is an activity (ActionTrampolineActivity), so
 * every tick flashed the app. Here the template is a broadcast PendingIntent to [TodayWidgetReceiver]; each row's
 * fill-in intent says what was tapped (tick or open) and which task. Android 12+: rows come with the widget
 * (RemoteCollectionItems). Android 11 and older: [WidgetListService] builds the same rows.
 *
 * Every row is its own RemoteViews and sets its own circle tint and checked state, so every row shows its circle.
 */
internal object WidgetList {
    const val ACTION_ROW = "com.basharat.neet.widget.ROW"
    const val EXTRA_KIND = "neet.widget.kind"
    const val EXTRA_TASK = "neet.widget.task"
    /** Image circle: the state the tap sets (true = done). Absent on a badge CheckBox (the launcher adds EXTRA_CHECKED). */
    const val EXTRA_SET = "neet.widget.set"
    const val EXTRA_SMALL = "neet.widget.small"
    const val KIND_TICK = 1
    const val KIND_OPEN = 2
    const val ViewTypes = 3

    val listIds = intArrayOf(R.id.widget_list_a, R.id.widget_list_b)

    /** The list's click template: a MUTABLE broadcast (the launcher fills in the row's extras). Never an activity. */
    fun template(context: Context, appWidgetId: Int): PendingIntent {
        val intent = Intent(context, TodayWidgetReceiver::class.java).setAction(ACTION_ROW)
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(context, appWidgetId, intent, mutable or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun openFill(taskId: Long): Intent = Intent().putExtra(EXTRA_KIND, KIND_OPEN).putExtra(EXTRA_TASK, taskId)

    fun tickFill(taskId: Long, set: Boolean?): Intent =
        Intent().putExtra(EXTRA_KIND, KIND_TICK).putExtra(EXTRA_TASK, taskId).also { if (set != null) it.putExtra(EXTRA_SET, set) }

    fun stableId(row: WidgetRow): Long = row.id * 3 + when (row) {
        is WidgetRow.Header -> 0
        is WidgetRow.Plain -> 1
        is WidgetRow.Sub -> 2
    }

    fun isNight(context: Context, ink: WidgetInk): Boolean = ink.forceNight
        ?: ((context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES)

    fun listId(gen: Int): Int = if (gen % 2 == 0) R.id.widget_list_a else R.id.widget_list_b

    /**
     * The list part of the widget: only the ListView (placed by Glance with AndroidRemoteViews, i.e. a NESTED
     * RemoteViews). [gen] (WidgetRowsGen) picks list a or b, so a new row order gets fresh rows.
     *
     * v0.26.2: no adapter and no click template here. setRemoteAdapter on a nested RemoteViews fails on some launchers
     * (platform bug 214288099; seen on ColorOS 15: header drawn, list blank). [attach] puts both on the root instead.
     */
    fun views(context: Context, appWidgetId: Int, model: WidgetModel, ink: WidgetInk, small: Boolean, gen: Int): RemoteViews =
        RemoteViews(context.packageName, if (gen % 2 == 0) R.layout.widget_list_a else R.layout.widget_list_b)

    /**
     * v0.26.2: gives the list its rows and its click template, as actions on [root]: the top-level RemoteViews handed
     * to AppWidgetManager (one per size, before any size mapping). They run after Glance's addView put the ListView
     * in, and find it by id from the root.
     */
    fun attach(root: RemoteViews, context: Context, appWidgetId: Int, model: WidgetModel, ink: WidgetInk, small: Boolean, gen: Int) {
        val listId = listId(gen)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val b = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(ViewTypes)
            for (row in model.rows) b.addItem(stableId(row), row(context, row, ink, small))
            root.setRemoteAdapter(listId, b.build())
        } else {
            val intent = Intent(context, WidgetListService::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                .putExtra(EXTRA_SMALL, small)
            intent.data = Uri.parse(intent.toUri(Intent.URI_INTENT_SCHEME))
            @Suppress("DEPRECATION")
            root.setRemoteAdapter(listId, intent)
        }
        root.setPendingIntentTemplate(listId, template(context, appWidgetId))
    }

    fun row(context: Context, row: WidgetRow, ink: WidgetInk, small: Boolean): RemoteViews {
        val night = isNight(context, ink)
        return when (row) {
            is WidgetRow.Header -> header(context, row, ink, night)
            is WidgetRow.Plain -> task(context, row.task, indent = false, small, ink, night)
            is WidgetRow.Sub -> task(context, row.task, indent = true, small, ink, night)
        }
    }

    private fun RemoteViews.ink(id: Int, method: String, c: Pair<Int, Int>, night: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Api31.color(this, id, method, c) else setInt(id, method, if (night) c.second else c.first)
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
    private object Api31 {
        fun color(rv: RemoteViews, id: Int, method: String, c: Pair<Int, Int>) = rv.setColorInt(id, method, c.first, c.second)

        fun badge(rv: RemoteViews, taskId: Long, title: String, done: Boolean, ink: WidgetInk) {
            rv.setCompoundButtonChecked(R.id.widget_row_box, done)
            val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
            rv.setColorStateList(
                R.id.widget_row_box, "setButtonTintList",
                ColorStateList(states, intArrayOf(ink.primary.first, ink.box.first)),
                ColorStateList(states, intArrayOf(ink.primary.second, ink.box.second)),
            )
            rv.setOnCheckedChangeResponse(R.id.widget_row_box, RemoteViews.RemoteResponse.fromFillInIntent(tickFill(taskId, null)))
            rv.setContentDescription(R.id.widget_row_box, title)
        }
    }

    private fun px(context: Context, dp: Int): Int = (dp * context.resources.displayMetrics.density + 0.5f).toInt()

    private fun formatTime(minute: Int): String = java.time.LocalTime.of(minute / 60, minute % 60)
        .format(java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT))

    private fun task(context: Context, task: TaskEntity, indent: Boolean, small: Boolean, ink: WidgetInk, night: Boolean): RemoteViews {
        val done = task.completedAt != null
        val badge = ink.badge && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val rv = RemoteViews(context.packageName, if (badge) R.layout.widget_row_badge else R.layout.widget_row_task)
        rv.setViewPadding(R.id.widget_row, if (indent) px(context, 18) else 0, 0, px(context, 8), 0)
        rv.setOnClickFillInIntent(R.id.widget_row, openFill(task.id))
        if (badge && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // The launcher flips it and plays the badge AVD; the tap reaches TodayWidgetReceiver as a broadcast.
            Api31.badge(rv, task.id, task.title, done, ink)
        } else {
            rv.setOnClickFillInIntent(R.id.widget_row_check, tickFill(task.id, !done))
            rv.setImageViewResource(R.id.widget_row_circle, if (done) R.drawable.ic_widget_check else R.drawable.ic_widget_circle)
            rv.ink(R.id.widget_row_circle, "setColorFilter", if (done) ink.primary else ink.box, night)
            rv.setViewVisibility(R.id.widget_row_tick, if (done) View.VISIBLE else View.GONE)
            rv.ink(R.id.widget_row_tick, "setColorFilter", ink.onPrimary, night)
            // Subtask circles are 20 dp, task circles 22 dp (as before).
            val inset = if (indent) px(context, 1) else 0
            rv.setViewPadding(R.id.widget_row_circle, inset, inset, inset, inset)
            rv.setViewPadding(R.id.widget_row_tick, inset, inset, inset, inset)
            rv.setContentDescription(
                R.id.widget_row_check,
                context.getString(if (done) R.string.widget_mark_open else R.string.widget_mark_done, task.title),
            )
        }
        rv.setTextViewText(R.id.widget_row_title, task.title)
        rv.setTextViewTextSize(R.id.widget_row_title, android.util.TypedValue.COMPLEX_UNIT_SP, if (small) 14f else 15f)
        rv.ink(R.id.widget_row_title, "setTextColor", if (done) ink.secondary else ink.label, night)
        val minute = task.dueMinute
        if (badge) {
            // Same structure ticked or not (the time stays, emptied), so a redraw never cuts the badge animation.
            rv.setViewVisibility(R.id.widget_row_time, if (minute != null) View.VISIBLE else View.GONE)
            rv.setTextViewText(R.id.widget_row_time, if (minute != null && !done) formatTime(minute) else "")
        } else {
            rv.setViewVisibility(R.id.widget_row_time, if (minute != null && !done) View.VISIBLE else View.GONE)
            rv.setTextViewText(R.id.widget_row_time, if (minute != null) formatTime(minute) else "")
        }
        rv.ink(R.id.widget_row_time, "setTextColor", ink.secondary, night)
        return rv
    }

    private fun header(context: Context, row: WidgetRow.Header, ink: WidgetInk, night: Boolean): RemoteViews {
        val done = row.task.completedAt != null
        val rv = RemoteViews(context.packageName, R.layout.widget_row_header)
        rv.setOnClickFillInIntent(R.id.widget_row, openFill(row.task.id))
        rv.setTextViewText(R.id.widget_row_title, row.task.title)
        rv.ink(R.id.widget_row_title, "setTextColor", if (done) ink.secondary else ink.label, night)
        rv.setTextViewText(R.id.widget_row_count, "${row.done}/${row.total}")
        rv.ink(R.id.widget_row_count, "setTextColor", if (done) ink.primary else ink.secondary, night)
        return rv
    }
}

/** v0.26.2: filled by TodayWidget's content when it places the list; read by [WidgetRenderer] (one per size). */
internal class WidgetListSlot {
    class Spec(val model: WidgetModel, val ink: WidgetInk, val small: Boolean, val gen: Int)

    @Volatile var spec: Spec? = null
}

/** v0.26.1: Android 11 and older: builds the widget list's rows (same rows as Android 12+). */
class WidgetListService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        Factory(applicationContext, intent.getBooleanExtra(WidgetList.EXTRA_SMALL, false))

    private class Factory(private val context: Context, private val small: Boolean) : RemoteViewsFactory {
        @Volatile private var rows: List<WidgetRow> = emptyList()
        @Volatile private var ink: WidgetInk = WidgetInk.of(WidgetLook.Default)

        override fun onCreate() = Unit
        override fun onDestroy() = Unit

        override fun onDataSetChanged() {
            val graph = runCatching { AppGraph.get(context) }.getOrNull() ?: return
            val tasks = runCatching { runBlocking { graph.tasks.todayOnce() } }.getOrNull() ?: return
            ink = WidgetInk.of(runCatching { WidgetLook.from(graph.settingsController.current) }.getOrDefault(WidgetLook.Default))
            rows = WidgetModel.from(tasks).rows
        }

        override fun getCount(): Int = rows.size
        override fun getViewAt(position: Int): RemoteViews? = rows.getOrNull(position)?.let { WidgetList.row(context, it, ink, small) }
        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount(): Int = WidgetList.ViewTypes
        override fun getItemId(position: Int): Long = rows.getOrNull(position)?.let { WidgetList.stableId(it) } ?: position.toLong()
        override fun hasStableIds(): Boolean = true
    }
}
