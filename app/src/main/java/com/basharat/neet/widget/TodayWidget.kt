package com.basharat.neet.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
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
import androidx.glance.appwidget.CheckBox
import androidx.glance.appwidget.CheckboxDefaults
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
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

/** Home-screen widget: today's open tasks with real checkboxes, a done count, and a + that opens quick add. */
class TodayWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(
        setOf(DpSize(140.dp, 110.dp), DpSize(250.dp, 110.dp), DpSize(250.dp, 260.dp)),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = AppGraph.get(context).tasks
        val initial = repo.todayOnce() // read before composition, so there is no loading flash
        provideContent {
            val tasks by repo.today().collectAsState(initial)
            GlanceTheme { TodayWidgetContent(tasks) }
        }
    }
}

@Composable
private fun TodayWidgetContent(tasks: List<TaskEntity>) {
    val context = LocalContext.current
    val open = tasks.filter { it.completedAt == null }
    val done = tasks.size - open.size
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(android.R.dimen.system_app_widget_background_radius)
            .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 8.dp),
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
                    style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 17.sp, color = GlanceTheme.colors.onSurface),
                )
                Spacer(GlanceModifier.size(8.dp))
                if (tasks.isNotEmpty()) {
                    Text(
                        text = context.getString(R.string.widget_count, done, tasks.size),
                        style = TextStyle(fontSize = 14.sp, color = GlanceTheme.colors.onSurfaceVariant),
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
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_plus),
                    contentDescription = context.getString(R.string.add_task),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                    modifier = GlanceModifier.size(24.dp),
                )
            }
        }
        Spacer(GlanceModifier.height(4.dp))
        if (open.isEmpty()) {
            Box(
                modifier = GlanceModifier.fillMaxSize().clickable(actionStartActivity<MainActivity>()),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = context.getString(if (tasks.isEmpty()) R.string.widget_empty else R.string.widget_all_done),
                    style = TextStyle(fontSize = 15.sp, color = GlanceTheme.colors.onSurfaceVariant),
                )
            }
        } else {
            LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                items(open, itemId = { it.id }) { task ->
                    CheckBox(
                        checked = false,
                        onCheckedChange = actionRunCallback<ToggleTaskAction>(actionParametersOf(TaskIdKey to task.id)),
                        text = task.title,
                        maxLines = 2,
                        style = TextStyle(fontSize = 15.sp, color = GlanceTheme.colors.onSurface),
                        colors = CheckboxDefaults.colors(
                            checkedColor = GlanceTheme.colors.primary,
                            uncheckedColor = GlanceTheme.colors.outline,
                        ),
                        modifier = GlanceModifier.fillMaxWidth().padding(vertical = 2.dp),
                    )
                }
            }
        }
    }
}

/** Checkbox tap on the widget: write to Room first, then redraw this widget. */
class ToggleTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[TaskIdKey] ?: return
        val checked = parameters[ToggleableStateKey] ?: true
        AppGraph.get(context).tasks.setDone(id, checked)
        TodayWidget().update(context, glanceId)
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        MidnightWorker.schedule(context)
    }
}

