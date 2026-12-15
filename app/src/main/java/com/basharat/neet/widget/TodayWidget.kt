package com.basharat.neet.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.compose.ui.graphics.Color
import androidx.glance.color.ColorProvider
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.ToggleableStateKey
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.basharat.neet.AppGraph
import com.basharat.neet.MainActivity
import com.basharat.neet.R
import com.basharat.neet.data.db.TaskEntity

val TaskIdKey = ActionParameters.Key<Long>("taskId")
val QuickAddKey = ActionParameters.Key<Boolean>(MainActivity.EXTRA_QUICK_ADD)

/**
 * Home-screen widget content: today's open tasks with real checkboxes, task lists shown as a header with
 * their open subtasks (tickable) under it, a done count, and a + that opens quick add.
 *
 * This GlanceAppWidget is used only as a renderer: [WidgetRenderer] composes it in-process with
 * `runComposition` and pushes the RemoteViews itself. No Glance session, no WorkManager job, so ColorOS
 * freezing the app after a broadcast can't leave the widget stuck on its loading layout.
 */
class TodayWidget(private val tasks: List<TaskEntity>) : GlanceAppWidget(errorUiLayout = R.layout.widget_fallback) {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { GlanceTheme { TodayWidgetContent(WidgetModel.from(tasks)) } }
    }
}

/** What the widget shows, flattened into rows. */
/** [done] is subtask-weighted since v0.11.0 ("1.5 of 3"), see DayProgress. */
internal data class WidgetModel(val rows: List<WidgetRow>, val done: Float, val total: Int) {
    companion object {
        fun from(tasks: List<TaskEntity>): WidgetModel {
            val top = tasks.filter { it.parentId == null }
            val subs = tasks.filter { it.parentId != null }.groupBy { it.parentId }
            val rows = ArrayList<WidgetRow>()
            for (t in top) {
                if (t.completedAt != null) continue
                val children = subs[t.id].orEmpty()
                if (children.isEmpty()) {
                    rows += WidgetRow.Plain(t)
                } else {
                    rows += WidgetRow.Header(t, children.count { it.completedAt != null }, children.size)
                    children.filter { it.completedAt == null }.forEach { rows += WidgetRow.Sub(it) }
                }
            }
            return WidgetModel(rows, done = com.basharat.neet.data.DayProgress.units(tasks), total = top.size)
        }
    }
}

internal sealed interface WidgetRow {
    val id: Long

    data class Plain(val task: TaskEntity) : WidgetRow {
        override val id: Long get() = task.id
    }

    data class Header(val task: TaskEntity, val done: Int, val total: Int) : WidgetRow {
        override val id: Long get() = task.id
    }

    data class Sub(val task: TaskEntity) : WidgetRow {
        override val id: Long get() = task.id
    }
}

/** The app palette (ui/theme/AppTheme.kt), light / dark: iOS card, label, secondary label, indigo accent, open ring. */
private object WidgetColors {
    val surface = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF1C1C1E))
    val label = ColorProvider(day = Color(0xFF000000), night = Color(0xFFFFFFFF))
    val secondary = ColorProvider(day = Color(0x993C3C43), night = Color(0x99EBEBF5))
    val primary = ColorProvider(day = Color(0xFF5856D6), night = Color(0xFF5E5CE6))
    val box = ColorProvider(day = Color(0x593C3C43), night = Color(0x59EBEBF5))
    val onPrimary = ColorProvider(day = Color.White, night = Color.White)
}

@Composable
private fun TodayWidgetContent(model: WidgetModel) {
    val context = LocalContext.current
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(WidgetColors.surface)
            .cornerRadius(R.dimen.widget_radius)
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = GlanceModifier.defaultWeight().clickable(actionStartActivity<MainActivity>()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = context.getString(R.string.widget_title),
                    style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 18.sp, color = WidgetColors.label),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.size(8.dp))
                if (model.total > 0) {
                    Text(
                        text = context.getString(R.string.widget_count, com.basharat.neet.data.DayProgress.format(model.done), model.total),
                        style = TextStyle(fontSize = 14.sp, color = WidgetColors.secondary),
                        maxLines = 1,
                    )
                }
            }
            Box(
                modifier = GlanceModifier
                    .size(40.dp)
                    .cornerRadius(20.dp)
                    .clickable(actionStartActivity<MainActivity>(actionParametersOf(QuickAddKey to true))),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = GlanceModifier.size(34.dp).cornerRadius(17.dp).background(WidgetColors.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_plus),
                        contentDescription = context.getString(R.string.add_task),
                        colorFilter = ColorFilter.tint(WidgetColors.onPrimary),
                        modifier = GlanceModifier.size(20.dp),
                    )
                }
            }
        }
        Spacer(GlanceModifier.height(4.dp))
        if (model.rows.isEmpty()) {
            Box(
                modifier = GlanceModifier.fillMaxSize().clickable(actionStartActivity<MainActivity>()),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = context.getString(if (model.total == 0) R.string.widget_empty else R.string.widget_all_done),
                    style = TextStyle(fontSize = 15.sp, color = WidgetColors.secondary),
                    maxLines = 2,
                )
            }
        } else {
            LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                items(model.rows, itemId = { it.id }) { row ->
                    when (row) {
                        is WidgetRow.Plain -> TaskCheck(row.task, indent = false)
                        is WidgetRow.Sub -> TaskCheck(row.task, indent = true)
                        is WidgetRow.Header -> ListHeader(row)
                    }
                }
            }
        }
    }
}

/** An open task: the iOS round check and its title. Tapping the row ticks it (ToggleTaskAction). */
@Composable
private fun TaskCheck(task: TaskEntity, indent: Boolean) {
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .cornerRadius(12.dp)
            .clickable(actionRunCallback<ToggleTaskAction>(actionParametersOf(TaskIdKey to task.id)))
            .padding(start = if (indent) 26.dp else 2.dp, top = 7.dp, bottom = 7.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            provider = ImageProvider(R.drawable.ic_widget_circle),
            contentDescription = null,
            colorFilter = ColorFilter.tint(WidgetColors.box),
            modifier = GlanceModifier.size(if (indent) 20.dp else 22.dp),
        )
        Spacer(GlanceModifier.size(12.dp))
        Text(
            text = task.title,
            style = TextStyle(fontSize = 15.sp, color = WidgetColors.label),
            maxLines = 2,
            modifier = GlanceModifier.defaultWeight(),
        )
    }
}

/** A task list's title with its progress; tapping it opens the app. Its open subtasks follow, indented. */
@Composable
private fun ListHeader(row: WidgetRow.Header) {
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .padding(start = 4.dp, top = 8.dp, bottom = 2.dp, end = 8.dp)
            .clickable(actionStartActivity<MainActivity>()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = row.task.title,
            style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium, color = WidgetColors.label),
            maxLines = 2,
            modifier = GlanceModifier.defaultWeight(),
        )
        Spacer(GlanceModifier.size(8.dp))
        Text(
            text = "${row.done}/${row.total}",
            style = TextStyle(fontSize = 13.sp, color = WidgetColors.secondary),
            maxLines = 1,
        )
    }
}

/**
 * Checkbox tap on the widget: write to Room, then redraw every widget right here, inside the broadcast
 * (the app may be frozen again as soon as this returns).
 */
class ToggleTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[TaskIdKey] ?: return
        val checked = parameters[ToggleableStateKey] ?: true
        AppGraph.get(context).tasks.setDone(id, checked)
        WidgetRenderer.renderAll(context)
    }
}
